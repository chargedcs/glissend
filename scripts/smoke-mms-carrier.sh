#!/usr/bin/env bash
set -euo pipefail

script_dir=$(dirname "${BASH_SOURCE[0]}")
source "$script_dir/emulator-sms-common.sh"
mode=${2:-stock}
case $mode in
  stock|--notice|--notice-tap|--download|--role-loss|--send|--send-reject|--send-photo|--send-photo-only|--reply|--incoming-group|--incoming-group-download-only|--incoming-group-manual|--incoming-group-conflict|--incoming-direct|--delete-download) ;;
  *) exit 2 ;;
esac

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
expected=("$marker" "$recipient_one" "$recipient_two")
if [[ $mode == --send-photo-only ]]; then expected=("$recipient_one"); fi
GLISSEND_MMS_TEST_GATE="$scratch/allow-response" python3 "$script_dir/mms-test-server.py" "$mode" "$confirmation" "$inbound" "$inbound_text" "${expected[@]}" > "$server_log" 2>&1 &
server_pid=$!
local_mmsc=
test_photo=
rotation=
restore_rotation() {
  case $rotation in
    free) device "$primary" shell wm user-rotation free ;;
    'lock '[0-3]) device "$primary" shell wm user-rotation lock "${rotation#lock }" ;;
  esac
  rotation=
}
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
  if [[ $mode == --incoming-group* ]]; then
    device "$primary" shell pm revoke "$app" android.permission.READ_PHONE_NUMBERS || status=1
  fi
  if [[ -n $rotation ]]; then restore_rotation || status=1; fi
  if [[ -n $test_photo ]]; then
    device "$primary" shell rm -f "$test_photo" || status=1
    device "$primary" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$test_photo" >/dev/null || status=1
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

pick_fixture_photo() {
  tap_text "$primary" 'Attach photo'
  wait_for_text "$primary" 'Photo taken on'
  if [[ ${1:-} == rotate ]]; then
    rotation=$(device "$primary" shell wm user-rotation)
    [[ $rotation == free || $rotation == 'lock '[0-3] ]]
    device "$primary" shell wm user-rotation lock 1
  fi
  label=$(window "$primary" | python3 -c '
import sys
import xml.etree.ElementTree as ET
for node in ET.parse(sys.stdin).iter("node"):
    label = node.get("content-desc", "")
    if label.startswith("Photo taken on"):
        print(label)
        break
else:
    raise SystemExit("The disposable emulator picker does not show the test photo.")
')
  tap_text "$primary" "$label"
  wait_for_text "$primary" 'Selected photo'
  if [[ -n $rotation ]]; then restore_rotation; fi
}

if [[ $mode == --send || $mode == --send-reject || $mode == --send-photo || $mode == --send-photo-only ]]; then
  device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
  device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
  start "$primary"
  if [[ $mode == --send ]]; then
    device "$primary" shell am start -p "$app" -a android.intent.action.SENDTO \
      -d "mmsto:$recipient_one,$recipient_two" --es sms_body "$marker"
    wait_for_text "$primary" "$marker"
    settlement='MMS · Sent'
  elif [[ $mode == --send-photo || $mode == --send-photo-only ]]; then
    test_photo="/sdcard/Pictures/${scratch##*/}.png"
    python3 "$script_dir/mms-test-server.py" --fixture-image > "$scratch/photo.png"
    device "$primary" push "$scratch/photo.png" "$test_photo"
    device "$primary" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$test_photo"
    tap_text "$primary" 'New message'
    tap_text "$primary" 'Recipient number'
    device "$primary" shell input text "$recipient_one"
    if [[ $mode == --send-photo ]]; then
      tap_text "$primary" 'Add another recipient'
      device "$primary" shell input text "$recipient_two"
      tap_text "$primary" 'Text message'
      device "$primary" shell input text "$marker"
      pick_fixture_photo
      tap_text "$primary" 'Remove photo'
      ui=$(window "$primary")
      [[ $ui != *'Photo attached'* ]]
      pick_fixture_photo
    else
      pick_fixture_photo rotate
    fi
    start "$primary"
    tap_text "$primary" 'New message'
    wait_for_text "$primary" 'Selected photo'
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
  if [[ $mode == --send-photo-only ]]; then
    tap_text "$primary" 'Send MMS'
  else
    wait_for_text "$primary" 'Group MMS'
    tap_text "$primary" 'Send group MMS'
  fi
  wait_for_text "$primary" "$settlement"
  start "$primary"
  if [[ $mode == --send-photo ]]; then
    tap_text "$primary" "$recipient_one, $recipient_two"
    wait_for_text "$primary" "$marker"
  elif [[ $mode == --send-photo-only ]]; then
    tap_text "$primary" "$recipient_one"
    wait_for_text "$primary" 'Send text message'
  else
    tap_text "$primary" "$marker"
  fi
  wait_for_text "$primary" "$settlement"
  if [[ $mode != --send-reject ]]; then
    sent=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id)
    [[ $sent == *"m_id=$confirmation"* ]]
    grep -Fq 'Accepted synthetic group MMS' "$server_log"
    echo 'Verified Glissend submitted group MMS and persisted the correlated carrier confirmation.'
    if [[ $mode == --send-photo || $mode == --send-photo-only ]]; then
      checksum=$(sed -n 's/^Photo checksum //p' "$server_log")
      [[ $checksum =~ ^[a-f0-9]{64}$ ]]
      stored=$(device "$primary" shell su 0 sqlite3 \
        /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT part._data FROM part JOIN pdu ON pdu._id = part.mid
WHERE pdu.m_id = '$confirmation' AND part.ct = 'image/jpeg';
SQL
      )
      [[ $stored == /data/*/app_parts/* ]]
      [[ $(device "$primary" shell su 0 sha256sum "$stored") == "$checksum "* ]]
      wait_for_text "$primary" 'Open image attachment'
      tap_text "$primary" 'Open image attachment'
      wait_for_text "$primary" 'MMS image attachment'
      if [[ $mode == --send-photo-only ]]; then
        echo 'Verified image-only MMS, picker rotation, and the one-recipient reply composer.'
      else
        echo 'Verified photo picking and removal, draft restoration, and matching carrier and Sent image bytes.'
      fi
    fi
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

if [[ $mode == --reply ]]; then
  reply="Reply$marker"
  device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
  device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
  start "$primary"
  tap_text "$primary" "$marker"
  wait_for_text "$primary" 'Text message'
  tap_text "$primary" 'Text message'
  device "$primary" shell input text "$reply"
  tap_text "$primary" Back
  start "$primary"
  tap_text "$primary" "$marker"
  wait_for_text "$primary" "$reply"
  tap_text "$primary" 'Send group MMS'
  for _ in {1..15}; do
    sent=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id)
    if [[ $sent == *"m_id=$confirmation-reply"* ]]; then break; fi
    sleep 1
  done
  [[ $sent == *"m_id=$confirmation-reply"* ]]
  start "$primary"
  tap_text "$primary" "$reply"
  wait_for_text "$primary" "$marker"
  wait_for_text "$primary" 'MMS · Sent'
  [[ $(grep -Fc 'Accepted synthetic group MMS' "$server_log") == 2 ]]
  same_thread=$(device "$primary" shell su 0 sqlite3 \
    /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT COUNT(DISTINCT thread_id) FROM pdu WHERE msg_box = 2
  AND m_id IN ('$confirmation', '$confirmation-reply');
SQL
  )
  [[ $same_thread == 1 ]]
  rows=$(device "$primary" shell su 0 sqlite3 \
    /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT a.address FROM addr a JOIN pdu p ON a.msg_id = p._id
WHERE p.m_id = '$confirmation-reply' AND a.type = 151 ORDER BY a.address;
SQL
  )
  [[ $rows == "$(printf '%s\n%s' "$recipient_two" "$recipient_one")" ]]
  echo 'Verified the group reply draft after restart, both carrier recipients, and the same Sent conversation.'
  exit 0
fi

subscription=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id:sub_id |
  sed -nE "s/^.*m_id=$confirmation, sub_id=([0-9]+)$/\1/p")
[[ $subscription =~ ^[0-9]+$ ]]
device "$primary" push "$scratch/inject.jar" "$injector"
device "$primary" shell chmod 444 "$injector"
notification=$(python3 "$script_dir/mms-test-server.py" --notification "$port" "$inbound" "$mode")
if [[ $mode != stock ]]; then
  device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
  device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
  if [[ $mode == --incoming-group* ]]; then
    device "$primary" shell am force-stop "$app"
    device "$primary" shell pm revoke "$app" android.permission.READ_PHONE_NUMBERS
    device "$primary" shell dumpsys package "$app" | grep -F 'android.permission.READ_PHONE_NUMBERS: granted=false'
    device "$primary" shell su 0 rm -f "/data/user/0/$app/shared_prefs/mms_choices.xml"
  fi
  start "$primary"
fi
if [[ $mode == --notice-tap ]]; then device "$primary" shell input keyevent KEYCODE_HOME; fi
device "$primary" shell su 0 env "CLASSPATH=$injector" app_process /system/bin InjectMmsFixture "$notification" "$subscription"

if [[ $mode == --notice-tap ]]; then
  device "$primary" shell cmd statusbar expand-notifications
  wait_for_text "$primary" 'New multimedia message'
  ui=$(window "$primary")
  [[ $ui != *'2025550193'* && $ui != *"$inbound_text"* ]]
  tap_text "$primary" 'New multimedia message'
  wait_for_text "$primary" 'MMS · Download pending'
  wait_for_text "$primary" 'Download MMS'
  ! grep -Fq 'GET /retrieve/' "$server_log"
  echo 'Verified a private MMS notification opens the pending download without contacting the carrier.'
  exit 0
fi

if [[ $mode != stock ]]; then
  wait_for_text "$primary" 'Multimedia message available'
  sleep 1
  notification=$(python3 "$script_dir/mms-test-server.py" --notification "$port" "$inbound" "$mode")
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
  if [[ $mode == --incoming-group* ]]; then wait_for_text "$primary" 'Enable group MMS replies?'; fi
  ui=$(window "$primary")
  if [[ $ui == *'Enable group MMS replies?'* ]]; then
    if [[ $mode == --incoming-group || $mode == --incoming-group-conflict ]]; then
      tap_text "$primary" 'Enable group replies'
      allow=com.android.permissioncontroller:id/permission_allow_button
      wait_for_text "$primary" "$allow"
      tap_text "$primary" "$allow"
      device "$primary" shell dumpsys package "$app" | grep -F 'android.permission.READ_PHONE_NUMBERS: granted=true'
    else
      tap_text "$primary" 'Download only'
    fi
  fi
  if [[ $mode == --download ]]; then
    wait_for_text "$primary" 'MMS · Download failed'
    grep -Fq 'Served one invalid MMS response' "$server_log"
    tap_text "$primary" 'Download MMS'
  elif [[ $mode == --role-loss ]]; then
    for _ in {1..15}; do
      if grep -Fq 'Waiting for synthetic SMS role change' "$server_log"; then break; fi
      sleep 0.3
    done
    grep -Fq 'Waiting for synthetic SMS role change' "$server_log"
    device "$primary" shell cmd role add-role-holder --user 0 "$role" "$stock"
    touch "$scratch/allow-response"
    for _ in {1..15}; do
      if device "$primary" shell su 0 cat "/data/user/0/$app/shared_prefs/mms_downloads.xml" 2>/dev/null | grep -Fq '|ready'; then break; fi
      sleep 0.3
    done
    device "$primary" shell su 0 cat "/data/user/0/$app/shared_prefs/mms_downloads.xml" | grep -Fq '|ready'
    device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
    start "$primary"
    tap_text "$primary" 'Multimedia message available'
    tap_text "$primary" 'Download MMS'
  fi
  if [[ $mode == --incoming-group-manual ]]; then
    wait_for_text "$primary" "$inbound_text"
    start "$primary"
    tap_text "$primary" 2025550177
    wait_for_text "$primary" "$inbound_text"
    tap_text "$primary" 'Set up group replies'
    wait_for_text "$primary" 'Which number is yours?'
    tap_text "$primary" Cancel
    ui=$(window "$primary")
    [[ $ui != *'Send group MMS'* && $ui != *'Send MMS'* && $ui != *'Send text message'* ]]
    tap_text "$primary" 'Set up group replies'
    tap_text "$primary" '+15551234567'
    wait_for_text "$primary" '2025550177, 2025550187, 2025550188'
    tap_text "$primary" 'Open group'
    device "$primary" shell dumpsys package "$app" | grep -F 'android.permission.READ_PHONE_NUMBERS: granted=false'
  fi
  if [[ $mode == --incoming-group || $mode == --incoming-group-manual || $mode == --incoming-direct ]]; then
    for _ in {1..15}; do
      if grep -Fq 'Accepted MMS retrieval acknowledgement' "$server_log"; then break; fi
      sleep 1
    done
    grep -Fq 'Accepted MMS retrieval acknowledgement' "$server_log"
    wait_for_text "$primary" "$inbound_text"
    send_label='Send group MMS'
    if [[ $mode == --incoming-direct ]]; then send_label='Send MMS to sender'; fi
    wait_for_text "$primary" "$send_label"
    tap_text "$primary" 'Text message'
    device "$primary" shell input text "Reply$marker"
    tap_text "$primary" "$send_label"
    for _ in {1..15}; do
      sent=$(device "$primary" shell su 0 content query --uri content://mms/sent --projection m_id)
      if [[ $sent == *"m_id=$confirmation-reply"* ]]; then break; fi
      sleep 1
    done
    [[ $sent == *"m_id=$confirmation-reply"* ]]
    same_thread=$(device "$primary" shell su 0 sqlite3 \
      /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT COUNT(DISTINCT thread_id) || ':' || COUNT(DISTINCT sub_id) || ':' || COUNT(*) FROM pdu
WHERE m_id IN ('$inbound', '$confirmation-reply');
SQL
    )
    [[ $same_thread == 1:1:2 ]]
    start "$primary"
    tap_text "$primary" "Reply$marker"
    wait_for_text "$primary" "$inbound_text"
    wait_for_text "$primary" "$send_label"
    if [[ $mode == --incoming-direct ]]; then
      echo 'Verified direct MMS reply went only to the sender and reopened in the same conversation.'
    else
      echo 'Verified the incoming group and exact reply recipients, with the receiving SIM excluded.'
    fi
  elif [[ $mode == --incoming-group-download-only || $mode == --incoming-group-conflict ]]; then
    wait_for_text "$primary" "$inbound_text"
    ui=$(window "$primary")
    [[ $ui != *'Send group MMS'* && $ui != *'Send MMS'* && $ui != *'Send text message'* ]]
    if [[ $mode == --incoming-group-conflict ]]; then
      [[ $ui != *'Set up group replies'* ]]
      echo 'Verified a conflicting sender leaves the download readable with no routable group.'
    else
      device "$primary" shell dumpsys package "$app" | grep -F 'android.permission.READ_PHONE_NUMBERS: granted=false'
      echo 'Verified an incoming group downloads in the sender thread when SIM-number access is declined.'
    fi
  else
    wait_for_text "$primary" "$inbound_text"
    wait_for_text "$primary" '1 attachment'
    start "$primary"
    sender=2025550193
    if [[ $mode == --delete-download ]]; then sender=2025550175; fi
    tap_text "$primary" "$sender"
    wait_for_text "$primary" "$inbound_text"
  fi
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
        if [[ $mode == --incoming-group* ]]; then
          addresses=$(device "$primary" shell su 0 sqlite3 \
            /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT type, address FROM addr WHERE msg_id = $row ORDER BY type, address;
SQL
          )
          if [[ $mode == --incoming-group-conflict ]]; then
            [[ $addresses == '137|2025550176' ]]
          else
            sender=2025550193
            if [[ $mode == --incoming-group-download-only ]]; then sender=2025550179; fi
            if [[ $mode == --incoming-group-manual ]]; then sender=2025550177; fi
            [[ $addresses == "$(printf '130|2025550187\n137|%s\n151|+15551234567\n151|2025550188' "$sender")" ]]
          fi
        fi
        if [[ $mode == --role-loss ]]; then
          [[ $(grep -Fc 'GET /retrieve/' "$server_log") == 1 ]]
          echo 'Verified the saved MMS download was recovered after role loss without another carrier request.'
        fi
        echo 'Verified Glissend MMS download, carrier acknowledgement, and stored text and image bytes.'
        if [[ $mode == --delete-download ]]; then
          tap_text "$primary" 'Delete conversation'
          wait_for_text "$primary" 'Delete this conversation?'
          tap_text "$primary" Delete
          wait_for_text "$primary" Messages
          remaining=$(device "$primary" shell su 0 sqlite3 \
            /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT (SELECT count(*) FROM pdu WHERE m_id = '$inbound') || ':' ||
       (SELECT count(*) FROM part WHERE mid = $row);
SQL
          )
          [[ $remaining == 0:0 ]]
          ! device "$primary" shell su 0 test -e "$synced"
          echo 'Verified deletion removed the downloaded MMS image file and its provider rows.'
        fi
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
