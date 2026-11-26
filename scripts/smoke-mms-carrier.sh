#!/usr/bin/env bash
set -euo pipefail

script_dir=$(dirname "${BASH_SOURCE[0]}")
source "$script_dir/emulator-sms-common.sh"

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
server_log=$(mktemp work/mms-carrier-XXXXXX.log)
recipient_one=2025550188
recipient_two=2025550187
marker="GlissendCarrier$(date +%s)"
confirmation="fixture-$marker"
python3 "$script_dir/mms-test-server.py" "$confirmation" "$marker" "$recipient_one" "$recipient_two" > "$server_log" 2>&1 &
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
    echo 'Verified stock group MMS reached the local carrier fixture and Android persisted its confirmation in Sent.'
    exit 0
  fi
  sleep 1
done
echo 'Expected the local MMS confirmation in the Android Sent provider.' >&2
exit 1
