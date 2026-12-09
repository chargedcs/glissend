#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

address=2025550193
token=GlissendScroll$(date +%s)
db=/data/user/0/com.android.providers.telephony/databases/mmssms.db
sql() { device "$primary" shell "su 0 sqlite3 -cmd '.timeout 5000' '$db'"; }
receive() { device "$primary" emu sms send "$address" "$1" | tr -d '\r' | grep -qx OK; }
restore() {
  local result=0
  sql <<SQL || result=1
DELETE FROM sms WHERE address = '$address' AND body LIKE '$token%';
SQL
  device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging || result=1
  return "$result"
}
trap restore EXIT

above_composer() {
  window "$primary" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
nodes = list(ET.parse(sys.stdin).iter("node"))
def bounds(attr, label):
    node = next((n for n in nodes if n.get(attr) == label), None)
    if node is None:
        raise SystemExit(f"{label} is outside the visible chat")
    return tuple(map(int, re.findall(r"\d+", node.attrib["bounds"])))
bottom = bounds("text", sys.argv[1])[3]
composer = bounds("content-desc", "Text message")[1]
if bottom >= composer:
    raise SystemExit(f"{sys.argv[1]} is behind the composer (ends at {bottom}, composer starts at {composer})")
' "$1"
}

history_position() {
  window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
for node in ET.parse(sys.stdin).iter("node"):
    text = node.get("text", "")
    if text.startswith(sys.argv[1] + "Older"):
        print(text, node.get("bounds"))
' "$token"
}

keyboard_visible() {
  device "$primary" shell dumpsys input_method | grep 'mInputShown=true' >/dev/null
}

sent_labels() {
  window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
texts = [node.get("text", "") for node in ET.parse(sys.stdin).iter("node")]
count = sum(text == "Sent" or text.endswith(" · Sent") for text in texts)
assert count == int(sys.argv[1]), f"Expected {sys.argv[1]} Sent labels, saw {count}"
' "$1"
}

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
receive "${token}Start"
wait_for_text "$primary" "${token}Start"
sql <<SQL
WITH RECURSIVE rows(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM rows WHERE n < 30)
INSERT INTO sms (thread_id, address, date, type, body, read, seen, sub_id)
SELECT thread_id, address, date - n * 60000, 1, '$token' || 'Older' || n, 1, 1, sub_id
FROM sms, rows WHERE address = '$address' AND body = '${token}Start';
SQL
tap_text "$primary" "${token}Start"
wait_for_text "$primary" "${token}Older"
above_composer "${token}Start"

receive "${token}Incoming"
wait_for_text "$primary" "${token}Incoming"
above_composer "${token}Incoming"
tap_text "$primary" 'Text message'
keyboard_visible || { echo 'Expected an open keyboard before sending.' >&2; exit 1; }
device "$primary" shell input text "${token}Outgoing"
tap_text "$primary" 'Send text message'
wait_for_text "$primary" ' · Sent'
above_composer "${token}Outgoing"
keyboard_visible || { echo 'Sending dismissed the keyboard.' >&2; exit 1; }
device "$primary" shell input text "${token}Followup"
tap_text "$primary" 'Send text message'
above_composer "${token}Followup"
keyboard_visible || { echo 'The keyboard closed after the follow-up.' >&2; exit 1; }
sent_labels 1
receive "${token}Response"
wait_for_text "$primary" "${token}Response"
above_composer "${token}Response"
sent_labels 0
device "$primary" shell input keyevent KEYCODE_BACK

read -r width height < <(device "$primary" shell wm size | awk -F '[ x]+' 'END {print $(NF-1), $NF}')
device "$primary" shell input swipe "$((width / 2))" "$((height / 4))" "$((width / 2))" "$((height * 3 / 4))" 300
before=$(history_position)
[[ -n $before && $before != *"${token}Older1 ["* ]]
receive "${token}WhileReading"
for _ in {1..10}; do
  if [[ $(sql <<< "SELECT read FROM sms WHERE address = '$address' AND body = '${token}WhileReading';") == 1 ]]; then break; fi
  sleep 1
done
[[ $(sql <<< "SELECT read FROM sms WHERE address = '$address' AND body = '${token}WhileReading';") == 1 ]]
[[ $(history_position) == "$before" ]]
[[ $(window "$primary") != *"${token}WhileReading"* ]]

device "$primary" shell input swipe "$((width / 2))" "$((height * 3 / 4))" "$((width / 2))" "$((height / 4))" 140
above_composer "${token}WhileReading"
receive "${token}AfterReturn"
wait_for_text "$primary" "${token}AfterReturn"
above_composer "${token}AfterReturn"

tap_text "$primary" Back
tap_text "$primary" 'New message'
tap_text "$primary" 'Recipient number'
device "$primary" shell input text "$address"
tap_text "$primary" 'Text message'
device "$primary" shell input text "${token}NewComposer"
keyboard_visible
tap_text "$primary" 'Send text message'
wait_for_text "$primary" ' · Sent'
above_composer "${token}NewComposer"
keyboard_visible || { echo 'The keyboard closed on opening the sent conversation.' >&2; exit 1; }
echo 'Verified latest-message Sent labels, keyboard continuity, and scroll anchoring.'
