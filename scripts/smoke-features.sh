#!/usr/bin/env bash
set -euo pipefail

script_dir=$(dirname "${BASH_SOURCE[0]}")
source "$script_dir/emulator-sms-common.sh"

db=/data/user/0/com.android.providers.telephony/databases/mmssms.db
sql() { device "$primary" shell "su 0 sqlite3 -cmd '.timeout 5000' '$db'"; }
contact() { device "$primary" shell su 0 content "$@"; }

token=GlissendFeat$(date +%s)
direct_num=2025550162
untexted_num=2025550163
group_member=2025550164
raw_direct=
raw_untexted=
group_thread=

cleanup() {
  local status=$?
  if [[ -n $raw_direct ]]; then contact delete --uri "content://com.android.contacts/raw_contacts/$raw_direct" >/dev/null || status=1; fi
  if [[ -n $raw_untexted ]]; then contact delete --uri "content://com.android.contacts/raw_contacts/$raw_untexted" >/dev/null || status=1; fi
  if [[ -n $group_thread ]]; then
    sql <<< "DELETE FROM part WHERE mid IN (SELECT _id FROM pdu WHERE thread_id=$group_thread); DELETE FROM pdu WHERE thread_id=$group_thread; DELETE FROM threads WHERE _id=$group_thread;" || status=1
  fi
  sql <<< "DELETE FROM sms WHERE address IN ('$direct_num', '$untexted_num') AND body LIKE '%$token%';" || status=1
  device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging || status=1
  exit "$status"
}
trap cleanup EXIT

insert_contact() {
  local name=$1 phone=$2 src=$3
  contact insert --uri content://com.android.contacts/raw_contacts --bind "sourceid:s:$src" >/dev/null
  local raw
  raw=$(contact query --uri content://com.android.contacts/raw_contacts --projection _id --where "sourceid=\'$src\'" |
    tr -d '\r' | sed -nE 's/^Row: [0-9]+ _id=([0-9]+)$/\1/p' | head -n 1)
  [[ $raw =~ ^[1-9][0-9]*$ ]]
  contact insert --uri content://com.android.contacts/data --bind "raw_contact_id:i:$raw" \
    --bind "mimetype:s:vnd.android.cursor.item/name" --bind "data1:s:$name" >/dev/null
  contact insert --uri content://com.android.contacts/data --bind "raw_contact_id:i:$raw" \
    --bind "mimetype:s:vnd.android.cursor.item/phone_v2" --bind "data1:s:$phone" >/dev/null
  echo "$raw"
}

long_press_text() {
  local label=$1
  local point
  point=$(window "$primary" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
for node in ET.parse(sys.stdin).iter("node"):
    if node.get("text") == sys.argv[1]:
        x, y, r, b = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        print((x + r) // 2, (y + b) // 2)
        raise SystemExit(0)
raise SystemExit("Missing text to long-press: " + sys.argv[1])
' "$label")
  read -r mx my <<< "$point"
  device "$primary" shell input swipe "$mx" "$my" "$mx" "$my" 700
}

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
device "$primary" shell pm grant "$app" android.permission.READ_CONTACTS

raw_direct=$(insert_contact "FeatDirect$token" "$direct_num" "${token}d")
raw_untexted=$(insert_contact "FeatNew$token" "$untexted_num" "${token}u")

now=$(date +%s)
group_thread=$(sql <<SQL
BEGIN IMMEDIATE;
INSERT INTO canonical_addresses(address) SELECT '$direct_num' WHERE NOT EXISTS (SELECT 1 FROM canonical_addresses WHERE address='$direct_num');
INSERT INTO canonical_addresses(address) SELECT '$group_member' WHERE NOT EXISTS (SELECT 1 FROM canonical_addresses WHERE address='$group_member');
INSERT INTO threads(recipient_ids)
SELECT group_concat(id, ' ') FROM (
  SELECT MIN(_id) AS id FROM canonical_addresses WHERE address IN ('$direct_num', '$group_member') GROUP BY address ORDER BY id
);
INSERT INTO pdu(thread_id, msg_box, m_type, m_id, date, read, seen)
VALUES (last_insert_rowid(), 1, 132, '$token', $now - 30, 1, 1);
INSERT INTO part(mid, ct, text, seq) VALUES (last_insert_rowid(), 'text/plain', 'GroupHello$token', 0);
COMMIT;
SELECT thread_id FROM pdu WHERE m_id='$token';
SQL
)
[[ $group_thread =~ ^[1-9][0-9]*$ ]]

start "$primary"
wait_for_text "$primary" Messages
device "$primary" emu sms send "$direct_num" "Hello $token https://example.org/glissend" | tr -d '\r' | grep -qx OK
wait_for_text "$primary" "Hello $token"

tap_dock() {
  local label=$1
  local point
  point=$(window "$primary" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
for node in ET.parse(sys.stdin).iter("node"):
    if node.get("content-desc") == sys.argv[1]:
        x, y, r, b = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        print((x + r) // 2, (y + b) // 2)
        raise SystemExit(0)
raise SystemExit("Missing dock tab: " + sys.argv[1])
' "$label")
  device "$primary" shell input tap $point
}

# 1. Verify dock tabs: Settings + Wallpaper theme, Contacts tab (new & existing)
tap_dock Settings
wait_for_text "$primary" 'Wallpaper theme'
tap_text "$primary" 'Wallpaper theme'
tap_text "$primary" 'Glissend green'

tap_dock Contacts
wait_for_text "$primary" "FeatNew$token"
tap_text "$primary" "FeatNew$token"
wait_for_text "$primary" 'Text message'
tap_text "$primary" Back

# 2. Direct conversation: Call button present, Reactions, Pinning, Profile tabs
tap_dock Conversations
tap_text "$primary" "Hello $token https://example.org/glissend"
wait_for_text "$primary" Call

long_press_text "Hello $token https://example.org/glissend"
wait_for_text "$primary" 'Pin message'
tap_text "$primary" 'Pin message'
wait_for_text "$primary" Pinned

wait_for_xml_text() {
  local label=$1
  for _ in {1..6}; do
    if window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
needle = sys.argv[1]
for n in ET.parse(sys.stdin).iter("node"):
    if needle in (n.get("text") or "") or needle in (n.get("content-desc") or ""):
        raise SystemExit(0)
raise SystemExit(1)
' "$label"; then
      return 0
    fi
    sleep 1
  done
  printf 'Expected XML screen text not found on %s: %s\n' "$primary" "$label" >&2
  return 1
}

tap_xml_text() {
  local label=$1
  local point
  point=$(window "$primary" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
needle = sys.argv[1]
for n in ET.parse(sys.stdin).iter("node"):
    if (n.get("text") or "") == needle or (n.get("content-desc") or "") == needle:
        x, y, r, b = map(int, re.findall(r"\d+", n.attrib["bounds"]))
        print((x + r) // 2, (y + b) // 2)
        raise SystemExit(0)
raise SystemExit("Missing XML control: " + needle)
' "$label")
  device "$primary" shell input tap $point
}

long_press_text "Hello $token https://example.org/glissend"
wait_for_xml_text 'React 👍'
tap_xml_text 'React 👍'
wait_for_xml_text '👍'

# Incoming reaction fallback parsed as badge (not standalone text)
device "$primary" emu sms send "$direct_num" "Loved \"Hello $token https://example.org/glissend\"" | tr -d '\r' | grep -qx OK
wait_for_xml_text '❤️'

# Profile tabs: Links, Media, Pinned, Wallpaper
tap_text "$primary" 'Conversation details'
wait_for_text "$primary" 'example.org'
tap_text "$primary" Media
wait_for_text "$primary" 'No attachments yet'
tap_text "$primary" Pinned
wait_for_text "$primary" "Hello $token"
tap_text "$primary" Wallpaper
wait_for_text "$primary" Dusk
tap_text "$primary" Dusk
tap_text "$primary" Back
tap_text "$primary" Back

# 3. Group conversation: NO Call button, local rename via Profile
tap_text "$primary" "GroupHello$token"
wait_for_text "$primary" "GroupHello$token"
ui=$(window "$primary")
[[ $ui != *'content-desc="Call"'* ]]
tap_text "$primary" 'Conversation details'
tap_text "$primary" Rename
tap_text "$primary" 'Group name'
device "$primary" shell input text "LocalGroup$token"
tap_text "$primary" Save
wait_for_text "$primary" "LocalGroup$token"
tap_text "$primary" Back
wait_for_text "$primary" "LocalGroup$token"
echo 'Verified dock tabs, contacts navigation, reactions, pinning, wallpaper, call button, and group rename.'
