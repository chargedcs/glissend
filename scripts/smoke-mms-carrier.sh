#!/usr/bin/env bash
set -euo pipefail

script_dir=$(dirname "${BASH_SOURCE[0]}")
source "$script_dir/emulator-sms-common.sh"
mode=${2:-stock}
[[ $mode == stock || $mode == --notice || $mode == --download || $mode == --role-loss || $mode == --send || $mode == --send-reject ]]

[[ $(device "$primary" shell getprop ro.build.version.sdk) == 33 ]]
[[ $(device "$primary" shell su 0 id -u) == 0 ]]
stock=com.android.messaging
database=/data/user_de/0/com.android.providers.telephony/databases/telephony.db
original_mmsc=http://mms.msg.eng.t-mobile.com/mms/wapenc
apn() {
  device "$primary" shell su 0 content query --uri content://telephony/carriers/preferapn \
    --projection _id:apn:mmsc:mmsproxy:mmsport
}
carrier_enabled() { device "$primary" shell su 0 cmd phone cc get-value enabledMMS; }
replace_mmsc() {
  device "$primary" shell "su 0 sqlite3 $database \"UPDATE carriers SET mmsc = '$2' WHERE _id = 1 AND numeric = '310260' AND mmsc = '$1';\""
}
expected_apn="_id=1, apn=epc.tmobile.com, mmsc=$original_mmsc, mmsproxy=, mmsport="
[[ $(apn) == *"$expected_apn"* ]] || { echo 'Expected the stock Android 13 emulator APN.' >&2; exit 1; }
[[ $(carrier_enabled) == *false* ]] || { echo 'Expected the stock MMS-disabled carrier configuration.' >&2; exit 1; }

device "$primary" shell wm dismiss-keyguard
mkdir -p work
scratch=$(mktemp -d work/mms-carrier-XXXXXX)
server_log=$scratch/carrier.log
android_stub=${ANDROID_HOME:?Use the repository Nix development shell}/platforms/android-37.1/android.jar
javac --release 17 -cp "$android_stub" -d "$scratch" "$script_dir/InjectMmsFixture.java"
"$ANDROID_HOME/build-tools/36.0.0/d8" --min-api 33 --lib "$android_stub" \
  --output "$scratch/inject.jar" "$scratch/InjectMmsFixture.class"
injector=/data/local/tmp/glissend-${scratch##*/}.jar
recipient_one=2025550188
recipient_two=2025550187
marker="GlissendCarrier$(date +%s)"
confirmation="fixture-$marker"
inbound="inbound-${marker#GlissendCarrier}"
inbound_text="Received$marker"
GLISSEND_MMS_TEST_GATE="$scratch/allow-response" python3 "$script_dir/mms-test-server.py" "$mode" "$confirmation" "$inbound" "$inbound_text" "$marker" "$recipient_one" "$recipient_two" > "$server_log" 2>&1 &
server_pid=$!
local_mmsc=
restore() {
  local status=$?
  trap - EXIT
  if [[ -n $local_mmsc ]]; then
    device "$primary" shell su 0 cmd phone cc set-value enabledMMS false >/dev/null || status=1
    replace_mmsc "$local_mmsc" "$original_mmsc" || status=1
    if [[ $(apn) != *"$expected_apn"* || $(carrier_enabled) != *false* ]]; then
      echo 'Could not restore the emulator carrier settings.' >&2
      status=1
    fi
  fi
  if [[ $mode != stock ]]; then
    device "$primary" shell cmd role add-role-holder --user 0 "$role" "$stock" || status=1
  fi
  device "$primary" shell rm -f "$injector" || status=1
  kill "$server_pid" 2>/dev/null || true
  wait "$server_pid" 2>/dev/null || true
  if (( status != 0 )); then printf 'Fixture log: %s\n' "$server_log" >&2; fi
  exit "$status"
}
trap restore EXIT
trap 'exit 130' INT TERM

for _ in {1..30}; do
  port=$(head -n 1 "$server_log")
  if [[ $port =~ ^[0-9]+$ ]]; then break; fi
  sleep 0.1
done
[[ $port =~ ^[0-9]+$ ]]
local_mmsc="http://10.0.2.2:$port/mmsc"
replace_mmsc "$original_mmsc" "$local_mmsc"
[[ $(apn) == *"mmsc=$local_mmsc, mmsproxy=, mmsport="* ]]
device "$primary" shell su 0 cmd phone cc set-value enabledMMS true >/dev/null
[[ $(carrier_enabled) == *true* ]]

if [[ $mode == --send || $mode == --send-reject ]]; then
  device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
  device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
  start "$primary"
  if [[ $mode == --send ]]; then
    device "$primary" shell am start -p "$app" -a android.intent.action.SENDTO \
      -d "mmsto:$recipient_one,$recipient_two" --es sms_body "$marker"
    wait_for_text "$primary" "$marker"
    settlement='MMS · Sent'
  else
    tap_text "$primary" 'New message'
    tap_text "$primary" 'Recipient number'
    device "$primary" shell input text "$recipient_one"
    tap_text "$primary" 'Add another recipient'
    device "$primary" shell input text "$recipient_two"
    tap_text "$primary" 'Text message'
    device "$primary" shell input text "$marker"
    settlement='MMS · Send failed'
  fi
  wait_for_text "$primary" 'Group MMS'
  tap_text "$primary" 'Send group MMS'
  wait_for_text "$primary" "$settlement"
  start "$primary"
  tap_text "$primary" "$marker"
  wait_for_text "$primary" "$settlement"
  if [[ $mode == --send ]]; then
    sent=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id)
    [[ $sent == *"m_id=$confirmation"* ]]
    grep -Fq 'Accepted synthetic group MMS' "$server_log"
    echo 'Verified Glissend submitted group MMS and persisted the correlated carrier confirmation.'
  else
    [[ $(grep -Fc 'Rejected synthetic group MMS' "$server_log") == 1 ]]
    echo 'Verified the group composer and that a carrier rejection remains visible after restart.'
  fi
  exit 0
fi

device "$primary" shell am force-stop "$stock"
device "$primary" shell am start -p "$stock" -a android.intent.action.SENDTO \
  -d "smsto:$recipient_one,$recipient_two" --es sms_body "$marker"
wait_for_text "$primary" "$marker"
ui=$(window "$primary")
[[ $ui == *'text="MMS"'* && $ui == *'package="com.android.messaging"'* ]]
tap_text "$primary" 'Send Message'

for _ in {1..20}; do
  sent=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id)
  if [[ $sent == *"m_id=$confirmation"* ]] && grep -Fq 'Accepted synthetic group MMS' "$server_log"; then
    break
  fi
  sleep 1
done
if [[ $sent != *"m_id=$confirmation"* ]] || ! grep -Fq 'Accepted synthetic group MMS' "$server_log"; then
  echo 'Expected the local MMS confirmation in the Android Sent provider.' >&2
  exit 1
fi
echo 'Verified stock group MMS reached the local carrier fixture and Android persisted its confirmation in Sent.'

subscription=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id:sub_id |
  sed -nE "s/^.*m_id=$confirmation, sub_id=([0-9]+)$/\1/p")
[[ $subscription =~ ^[0-9]+$ ]]
device "$primary" push "$scratch/inject.jar" "$injector"
device "$primary" shell chmod 444 "$injector"
notification=$(python3 "$script_dir/mms-test-server.py" --notification "$port" "$inbound")
if [[ $mode != stock ]]; then
  device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
  device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
  start "$primary"
fi
device "$primary" shell su 0 env "CLASSPATH=$injector" app_process /system/bin InjectMmsFixture "$notification" "$subscription"

if [[ $mode != stock ]]; then
  wait_for_text "$primary" 'Multimedia message available'
  sleep 1
  notification=$(python3 "$script_dir/mms-test-server.py" --notification "$port" "$inbound")
  device "$primary" shell su 0 env "CLASSPATH=$injector" app_process /system/bin InjectMmsFixture "$notification" "$subscription"
  start "$primary"
  tap_text "$primary" 'Multimedia message available'
  wait_for_text "$primary" 'MMS · Download pending'
  # The shell's provider view excludes MMS notification rows.
  matches=$(device "$primary" shell su 0 sqlite3 \
    /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT count(*) FROM pdu WHERE tr_id = '$inbound' AND m_type = 130;
SQL
  )
  [[ $matches == 1 ]]
  ! grep -Fq 'GET /retrieve/' "$server_log"
  echo 'Verified a durable incoming MMS notice, deduplication, and no automatic download.'
  if [[ $mode == --notice ]]; then exit 0; fi

  tap_text "$primary" 'Download MMS'
  if [[ $mode == --download ]]; then
    wait_for_text "$primary" 'MMS · Download failed'
    grep -Fq 'Served one invalid MMS response' "$server_log"
    tap_text "$primary" 'Download MMS'
  else
    for _ in {1..15}; do
      if grep -Fq 'Waiting for synthetic SMS role change' "$server_log"; then break; fi
      sleep 0.3
    done
    grep -Fq 'Waiting for synthetic SMS role change' "$server_log"
    device "$primary" shell cmd role add-role-holder --user 0 "$role" "$stock"
    touch "$scratch/allow-response"
    for _ in {1..15}; do
      if device "$primary" shell run-as "$app" cat shared_prefs/mms_downloads.xml 2>/dev/null | grep -Fq '|ready'; then break; fi
      sleep 0.3
    done
    device "$primary" shell run-as "$app" cat shared_prefs/mms_downloads.xml | grep -Fq '|ready'
    device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
    start "$primary"
    tap_text "$primary" 'Multimedia message available'
    tap_text "$primary" 'Download MMS'
  fi
  wait_for_text "$primary" "$inbound_text"
  wait_for_text "$primary" '1 attachment'
  start "$primary"
  tap_text "$primary" '2025550193'
  wait_for_text "$primary" "$inbound_text"
fi

for _ in {1..25}; do
  inbox=$(device "$primary" shell su 0 content query --uri content://mms/inbox --projection _id:m_id)
  row=$(sed -nE "s/^.*_id=([0-9]+), m_id=$inbound$/\1/p" <<< "$inbox")
  if [[ $row =~ ^[1-9][0-9]*$ ]] && grep -Fq 'Served synthetic incoming MMS' "$server_log"; then
    parts=$(device "$primary" shell su 0 content query --uri "content://mms/$row/part" --projection text)
    if [[ $parts == *"text=$inbound_text"* ]]; then
      if [[ $mode != stock ]]; then
        if ! grep -Fq 'Accepted MMS retrieval acknowledgement' "$server_log"; then
          sleep 1
          continue
        fi
        synced=$(device "$primary" shell su 0 sqlite3 \
          /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT _data FROM part WHERE mid = $row AND ct = 'image/png';
SQL
        )
        [[ $synced == /data/*/app_parts/* ]]
        image_checksum=$(device "$primary" shell su 0 sha256sum "$synced")
        [[ $image_checksum == 8cfffd20ce10a367b108a4f96b2550883e5bc96fea1e4d23b1195531e4cf6175* ]]
        if [[ $mode == --role-loss ]]; then
          [[ $(grep -Fc 'GET /retrieve/' "$server_log") == 1 ]]
          echo 'Verified the saved MMS download was recovered after role loss without another carrier request.'
        fi
        echo 'Verified Glissend MMS download, carrier acknowledgement, and stored text and image bytes.'
      else
        echo 'Verified stock WAP notification, loopback MMS download, and stored incoming text.'
      fi
      exit 0
    fi
  fi
  sleep 1
done
echo 'Expected the downloaded synthetic text in the Android Inbox provider.' >&2
exit 1
