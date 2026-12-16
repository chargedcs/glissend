#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"
mode=${2:-conversation}
[[ $mode == conversation || $mode == --message ]]
[[ $(device "$primary" shell su 0 id -u) == 0 ]]
database=/data/user/0/com.android.providers.telephony/databases/mmssms.db
sql() { device "$primary" shell su 0 sqlite3 "$database"; }
token=$(date +%s)
target=2025550151
neighbour=2025550152
body="GlissendDelete$token"
kept="GlissendKeep$token"
draft="GlissendDraft$token"
incoming="GlissendMixed$token"
locked="GlissendLocked$token"
late="GlissendLate$token"
restore() {
  local status=$?
  device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging || status=1
  exit "$status"
}
trap restore EXIT

device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
device "$primary" emu sms send "$target" "$body" | tr -d '\r' | grep -qx OK
device "$primary" emu sms send "$neighbour" "$kept" | tr -d '\r' | grep -qx OK
wait_for_text "$primary" "$body"
wait_for_text "$primary" "$kept"
thread=$(sql <<SQL
SELECT thread_id FROM sms WHERE address = '$target' AND body = '$body';
SQL
)
[[ $thread =~ ^[1-9][0-9]*$ ]]
mms_id=$(sql <<SQL
.timeout 2500
BEGIN IMMEDIATE;
INSERT INTO sms (thread_id, address, date, type, body, locked, read, seen, sub_id)
SELECT $thread, '$target', date - 10000, 1, '$locked', 1, 1, 1, sub_id
FROM sms WHERE address = '$target' AND body = '$body';
INSERT INTO pdu (thread_id, msg_box, m_type, m_id, date, read, seen, sub_id)
SELECT $thread, 1, 132, '$incoming', date / 1000 - 5, 0, 0, sub_id
FROM sms WHERE address = '$target' AND body = '$body';
INSERT INTO part (mid, ct, text, seq)
SELECT _id, 'text/plain', '$incoming', 0 FROM pdu WHERE m_id = '$incoming';
COMMIT;
SELECT _id FROM pdu WHERE m_id = '$incoming';
SQL
)
[[ $mms_id =~ ^[1-9][0-9]*$ ]]
cached="cache/mms-payloads/$mms_id-5c820401-e27c-4705-8692-6a983be1ca5c.pdu"
device "$primary" shell run-as "$app" mkdir -p cache/mms-payloads
device "$primary" shell run-as "$app" touch "$cached"
counts() {
  sql <<SQL
SELECT (SELECT COUNT(*) FROM sms WHERE thread_id = $thread AND body = '$body') || ':' ||
       (SELECT COUNT(*) FROM pdu WHERE thread_id = $thread AND m_id = '$incoming') || ':' ||
       (SELECT COUNT(*) FROM part WHERE mid = $mms_id AND text = '$incoming') || ':' ||
       (SELECT COUNT(*) FROM sms WHERE address = '$neighbour' AND body = '$kept') || ':' ||
       (SELECT COUNT(*) FROM sms WHERE thread_id = $thread AND body = '$locked' AND locked = 1) || ':' ||
       (SELECT COUNT(*) FROM sms WHERE thread_id = $thread AND body = '$late');
SQL
}
start "$primary"
tap_text "$primary" "$body"
wait_for_text "$primary" "$incoming"
tap_text "$primary" 'Text message'
device "$primary" shell input text "$draft"
device "$primary" shell input keyevent KEYCODE_BACK
if [[ $mode == --message ]]; then
  wait_for_counts() {
    for _ in {1..12}; do
      if [[ $(counts) == "$1" ]]; then return; fi
      sleep 0.5
    done
    echo "Expected provider row counts $1" >&2
    return 1
  }
  tap_message_options() {
    local point
    point=$(window "$primary" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.stdin)
parents = {child: node for node in root.iter() for child in node}
for bubble in root.iter("node"):
    if bubble.get("text") != sys.argv[1]:
        continue
    node = bubble
    while node in parents:
        node = parents[node]
        options = [child for child in node.iter("node") if child.get("content-desc") == "Message options"]
        if len(options) == 1:
            left, top, right, bottom = map(int, re.findall(r"\d+", options[0].attrib["bounds"]))
            print((left + right) // 2, (top + bottom) // 2)
            raise SystemExit(0)
        if options:
            break
raise SystemExit("Missing options on the selected message")
' "$1")
    device "$primary" shell input tap $point
  }
  tap_message_options "$body"
  tap_text "$primary" 'Delete message'
  wait_for_text "$primary" 'Delete this message?'
  tap_text "$primary" Cancel
  [[ $(counts) == 1:1:1:1:1:0 ]]
  tap_message_options "$body"
  tap_text "$primary" 'Delete message'
  wait_for_text "$primary" 'Delete this message?'
  sql <<SQL
UPDATE sms SET locked = 1 WHERE thread_id = $thread AND body = '$body';
SQL
  tap_text "$primary" Delete
  wait_for_text "$primary" 'Could not remove this message'
  [[ $(counts) == 1:1:1:1:1:0 ]]
  sql <<SQL
UPDATE sms SET locked = 0 WHERE thread_id = $thread AND body = '$body';
SQL
  tap_text "$primary" Cancel
  tap_message_options "$incoming"
  tap_text "$primary" 'Delete message'
  tap_text "$primary" Delete
  wait_for_text "$primary" "$body"
  wait_for_text "$primary" "$draft"
  wait_for_counts 1:0:0:1:1:0
  ! device "$primary" shell run-as "$app" test -f "$cached"
  tap_message_options "$body"
  tap_text "$primary" 'Delete message'
  tap_text "$primary" Delete
  wait_for_text "$primary" "$locked"
  wait_for_text "$primary" "$draft"
  wait_for_counts 0:0:0:1:1:0
  device "$primary" emu sms send "$target" "$late" | tr -d '\r' | grep -qx OK
  wait_for_text "$primary" "$late"
  # A long, already scrolled thread can preserve its position when a new message arrives.
  read -r width height < <(device "$primary" shell wm size | awk -F '[ x]+' 'END {print $(NF-1), $NF}')
  device "$primary" shell input swipe "$((width / 2))" "$((height * 3 / 4))" "$((width / 2))" "$((height / 3))" 240
  tap_message_options "$late"
  tap_text "$primary" 'Delete message'
  wait_for_text "$primary" 'Delete this message?'
  replaced="${late}Replacement"
  replacement=$(sql <<SQL
.timeout 2500
UPDATE sms SET date = date + 1000, body = '$replaced' WHERE thread_id = $thread AND body = '$late';
SELECT _id FROM sms WHERE thread_id = $thread AND body = '$replaced';
SQL
  )
  [[ $replacement =~ ^[1-9][0-9]*$ ]]
  tap_text "$primary" Delete
  wait_for_text "$primary" "$replaced"
  [[ $(sql <<SQL
SELECT COUNT(*) FROM sms WHERE _id = $replacement AND thread_id = $thread AND body = '$replaced';
SQL
  ) == 1 ]]
  start "$primary"
  tap_text "$primary" "$replaced"
  wait_for_text "$primary" "$draft"
  echo 'Verified individual SMS and MMS deletion, cancellation, preservation of locked and neighbouring messages, and the draft after restart.'
  exit 0
fi
tap_text "$primary" 'Delete conversation'
wait_for_text "$primary" 'Delete this conversation?'
tap_text "$primary" Cancel
wait_for_text "$primary" "$draft"
[[ $(counts) == 1:1:1:1:1:0 ]]
device "$primary" shell run-as "$app" test -f "$cached"

tap_text "$primary" 'Delete conversation'
window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
assert any(node.get("text") == "Delete" and node.get("enabled") == "true" for node in ET.parse(sys.stdin).iter("node"))
'
device "$primary" emu sms send "$target" "$late" | tr -d '\r' | grep -qx OK
for _ in {1..10}; do
  if [[ $(counts) == 1:1:1:1:1:1 ]]; then break; fi
  sleep 1
done
[[ $(counts) == 1:1:1:1:1:1 ]]
tap_text "$primary" Delete
wait_for_text "$primary" Messages
wait_for_text "$primary" "$kept"
[[ $(counts) == 0:0:0:1:1:1 ]]
! device "$primary" shell run-as "$app" test -f "$cached"
start "$primary"
wait_for_text "$primary" "$kept"
ui=$(window "$primary")
[[ $ui != *"$body"* && $ui != *"$incoming"* ]]
tap_text "$primary" "$late"
ui=$(window "$primary")
[[ $ui != *"$draft"* ]]
echo 'Verified cancellation, mixed SMS and MMS deletion, draft removal after restart, and preservation of locked, late and unrelated messages.'
