#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

[[ $(device "$primary" shell getprop ro.build.version.sdk) == 33 ]]
[[ $(device "$primary" shell su 0 id -u) == 0 ]]
database=/data/user/0/com.android.providers.telephony/databases/mmssms.db
sql() { device "$primary" shell su 0 sqlite3 "$database"; }
parts=$(device "$primary" shell su 0 content query --uri content://mms/part --projection mid:text --sort "'_id DESC'")
fixture=$(sed -nE 's/^.*mid=([0-9]+), text=(GlissendCarrier[0-9]+)$/\1 \2/p' <<< "$parts" | sed -n '1p')
[[ -n $fixture ]] || { echo 'Run the stock MMS carrier fixture on this emulator first.' >&2; exit 1; }
read -r message marker <<< "$fixture"
header=$(device "$primary" shell su 0 content query --uri "content://mms/$message" --projection thread_id:date:sub_id)
[[ $header =~ thread_id=([0-9]+),\ date=([0-9]+),\ sub_id=([0-9]+) ]]
thread=${BASH_REMATCH[1]}
older=$(( BASH_REMATCH[2] - 2 ))
subscription=${BASH_REMATCH[3]}
incoming="GlissendStoredIncoming$(date +%s)"
seed_id=
restore() {
  local status=$?
  if [[ $seed_id =~ ^[1-9][0-9]*$ ]]; then
    sql <<SQL || status=1
.timeout 2500
DELETE FROM pdu WHERE _id = $seed_id AND m_id = '$incoming';
SQL
  fi
  device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging || status=1
  exit "$status"
}
trap restore EXIT

# The shell cannot write this provider through its app-facing API.
seed_id=$(sql <<SQL
.timeout 2500
BEGIN IMMEDIATE;
INSERT INTO pdu (thread_id, msg_box, m_type, m_id, date, read, seen, sub_id)
VALUES ($thread, 1, 132, '$incoming', $older, 0, 0, $subscription);
INSERT INTO part (mid, ct, text, seq)
SELECT _id, 'text/plain', '$incoming', 0 FROM pdu WHERE m_id = '$incoming';
INSERT INTO part (mid, ct, seq)
SELECT _id, 'image/jpeg', 1 FROM pdu WHERE m_id = '$incoming';
COMMIT;
SELECT _id FROM pdu WHERE m_id = '$incoming';
SQL
)
[[ $seed_id =~ ^[1-9][0-9]*$ ]]

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
wait_for_text "$primary" "$marker"
window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
root = ET.parse(sys.stdin)
for row in root.iter("node"):
    if row.get("clickable") != "true":
        continue
    if any(sys.argv[1] in node.get("text", "") for node in row.iter("node")):
        if any(node.get("content-desc") == "Unread" for node in row.iter("node")):
            break
else:
    raise SystemExit("The group with the older incoming MMS must be marked unread")
' "$marker"

tap_text "$primary" Search
tap_text "$primary" 'Search conversations'
device "$primary" shell input text "$marker"
wait_for_text "$primary" '0188'
preview=$(window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
for row in ET.parse(sys.stdin).iter("node"):
    if row.get("clickable") != "true":
        continue
    children = list(row.iter("node"))
    if not any("0187" in node.get("text", "") and "0188" in node.get("text", "") for node in children):
        continue
    for node in children:
        value = node.get("text", "")
        if sys.argv[1] in value:
            print(value)
            raise SystemExit(0)
raise SystemExit("Missing group search result")
' "$marker")
tap_text "$primary" "$preview"
wait_for_text "$primary" 'MMS · Sent'
wait_for_text "$primary" "$incoming"
ui=$(window "$primary")
[[ $ui == *"$marker"* && $ui == *'0188'* && $ui == *'0187'* && $ui == *'1 attachment'* ]]
[[ $ui != *'Send text message'* ]]
seen=$(device "$primary" shell su 0 content query --uri "content://mms/$seed_id" --projection read:seen)
[[ $seen == *'read=1, seen=1'* ]]
start "$primary"
tap_text "$primary" Search
tap_text "$primary" 'Search conversations'
device "$primary" shell input text "$incoming"
wait_for_text "$primary" "$incoming"
tap_text "$primary" "$incoming"$'\n1 attachment'
wait_for_text "$primary" 'Send group MMS'
printf '%s\n' 'Verified MMS history, search, group recipients, attachment count and unread state.'
