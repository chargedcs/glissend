#!/usr/bin/env bash
set -euo pipefail
script_dir=$(dirname "${BASH_SOURCE[0]}")
source "$script_dir/emulator-sms-common.sh"

db=/data/user/0/com.android.providers.telephony/databases/mmssms.db
sql() { device "$primary" shell su 0 sqlite3 "$db"; }
contact() { device "$primary" shell su 0 content "$@"; }
token=GlissendAvatar$(date +%s)
number=2025550146
member=2025550147
photo="/sdcard/Pictures/$token.png"
scratch=$(mktemp -d)
raw=
single=
group=
avatar_key=
restore() {
  if [[ -n $avatar_key ]]; then
    device "$primary" shell run-as "$app" rm -f "files/group-photos/$avatar_key.png"
  fi
  if [[ -n $raw ]]; then contact delete --uri "content://com.android.contacts/raw_contacts/$raw" >/dev/null; fi
  if [[ -n $single && -n $group ]]; then
    sql <<< "DELETE FROM part WHERE mid IN (SELECT _id FROM pdu WHERE m_id='$token'); DELETE FROM pdu WHERE m_id='$token'; DELETE FROM sms WHERE thread_id=$single; DELETE FROM threads WHERE _id IN ($single, $group);"
  fi
  device "$primary" shell rm -f "$photo"
  device "$primary" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$photo" >/dev/null
  device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging
  rm -f "$scratch/photo.png"
  rmdir "$scratch"
}
trap restore EXIT
device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
device "$primary" shell pm grant "$app" android.permission.READ_CONTACTS
device "$primary" shell am force-stop "$app"
device "$primary" shell run-as "$app" rm -f shared_prefs/contact_names.xml

contact insert --uri content://com.android.contacts/raw_contacts --bind "sourceid:s:$token" >/dev/null
raw=$(contact query --uri content://com.android.contacts/raw_contacts --projection _id --where "sourceid=\'$token\'" |
  sed -nE 's/^Row: [0-9]+ _id=([0-9]+)$/\1/p')
[[ $raw =~ ^[1-9][0-9]*$ ]]
for mime in name phone_v2; do
  value=$token
  if [[ $mime == phone_v2 ]]; then value=$number; fi
  contact insert --uri content://com.android.contacts/data --bind "raw_contact_id:i:$raw" \
    --bind "mimetype:s:vnd.android.cursor.item/$mime" --bind "data1:s:$value" >/dev/null
done
cp "$script_dir/../docs/media/glissend-logo.png" "$scratch/photo.png"
device "$primary" push "$scratch/photo.png" "$photo"
device "$primary" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file://$photo" >/dev/null
contact insert --uri content://com.android.contacts/data --bind "raw_contact_id:i:$raw" \
  --bind mimetype:s:vnd.android.cursor.item/photo >/dev/null
contact_db=/data/user/0/com.android.providers.contacts/databases/contacts2.db
hex=$(python3 -c 'import sys; print(open(sys.argv[1], "rb").read().hex())' "$scratch/photo.png")
device "$primary" shell su 0 sqlite3 "$contact_db" <<SQL
.timeout 2500
UPDATE data SET data15=X'$hex' WHERE raw_contact_id=$raw
  AND mimetype_id=(SELECT _id FROM mimetypes WHERE mimetype='vnd.android.cursor.item/photo');
UPDATE contacts SET photo_id=(SELECT _id FROM data WHERE raw_contact_id=$raw
  AND mimetype_id=(SELECT _id FROM mimetypes WHERE mimetype='vnd.android.cursor.item/photo'))
WHERE _id=(SELECT contact_id FROM raw_contacts WHERE _id=$raw);
SQL
contact query --uri "content://com.android.contacts/phone_lookup/$number" --projection photo_thumb_uri |
  grep -F 'photo_thumb_uri=content://com.android.contacts/'
now=$(date +%s)

read -r single group < <(sql <<SQL
.timeout 2500
BEGIN IMMEDIATE;
CREATE TEMP TABLE fixture(single, group_id);
INSERT INTO threads (recipient_ids) VALUES ('$token');
INSERT INTO fixture(single) VALUES (last_insert_rowid());
INSERT INTO canonical_addresses(address)
SELECT '$number' WHERE NOT EXISTS (SELECT 1 FROM canonical_addresses WHERE address='$number');
INSERT INTO canonical_addresses(address)
SELECT '$member' WHERE NOT EXISTS (SELECT 1 FROM canonical_addresses WHERE address='$member');
INSERT INTO threads (recipient_ids)
SELECT group_concat(id, ' ') FROM (
  SELECT MIN(_id) AS id FROM canonical_addresses WHERE address IN ('$number', '$member') GROUP BY address ORDER BY id
);
UPDATE fixture SET group_id=last_insert_rowid();
INSERT INTO sms(thread_id,address,date,type,body,read,seen)
SELECT single,'$number',$now*1000,1,'${token}Direct',1,1 FROM fixture;
INSERT INTO pdu(thread_id,msg_box,m_type,m_id,date,read,seen)
SELECT group_id,1,132,'$token',$now-1,1,1 FROM fixture;
INSERT INTO part (mid,ct,text,seq) VALUES (last_insert_rowid(),'text/plain','${token}Group',0);
COMMIT;
SELECT single || ' ' || group_id FROM fixture;
SQL
)
[[ $single =~ ^[1-9][0-9]*$ && $group =~ ^[1-9][0-9]*$ ]]
avatar_key=$(printf '%s' "$group:$number,$member" | sha256sum | cut -d ' ' -f 1)
avatar="files/group-photos/$avatar_key.png"
check_group_photo() {
  window "$primary" | python3 -c '
import sys
import xml.etree.ElementTree as ET
assert any("Group photo" in node.get("content-desc", "").split(", ")
           for node in ET.parse(sys.stdin).iter("node"))
'
}
start "$primary"
wait_for_text "$primary" 'Contact photo'
wait_for_text "$primary" "$token"
tap_text "$primary" "${token}Direct"
wait_for_text "$primary" 'Contact photo'
wait_for_text "$primary" "$token"
wait_for_text "$primary" "$number"
tap_text "$primary" Back
tap_text "$primary" Settings
tap_text "$primary" 'Hide contact photos'
tap_text "$primary" Conversations
ui=$(window "$primary")
[[ $ui != *'Contact photo'* ]]
tap_text "$primary" Settings
tap_text "$primary" 'Hide contact photos'
tap_text "$primary" Conversations
wait_for_text "$primary" 'Contact photo'

tap_text "$primary" "${token}Group"
tap_text "$primary" 'Conversation details'
tap_text "$primary" 'Group photo options'
tap_text "$primary" 'Add group photo'
wait_for_text "$primary" 'Photo taken on'
label=$(window "$primary" | python3 -c '
import sys, xml.etree.ElementTree as ET
print(next(node.attrib["content-desc"] for node in ET.parse(sys.stdin).iter("node")
           if node.get("content-desc", "").startswith("Photo taken on")))
')
tap_text "$primary" "$label"
wait_for_text "$primary" 'Group photo"'
check_group_photo
device "$primary" exec-out run-as "$app" cat "$avatar" | python3 -c '
import struct
import sys
image = sys.stdin.buffer.read()
assert image.startswith(b"\x89PNG\r\n\x1a\n")
assert struct.unpack_from(">II", image, 16) == (384, 384)
'
tap_text "$primary" Back
tap_text "$primary" Back
wait_for_text "$primary" 'Group photo"'
check_group_photo
start "$primary"
tap_text "$primary" "${token}Group"
tap_text "$primary" 'Conversation details'
tap_text "$primary" 'Group photo options'
wait_for_text "$primary" 'Change group photo'
tap_text "$primary" 'Remove group photo'
tap_text "$primary" 'Group photo options'
wait_for_text "$primary" 'Add group photo'
! device "$primary" shell run-as "$app" test -f "$avatar"
printf '%s\n' 'Verified default-on Android contact photos and names, Hide contact photos toggle, and app-private group photo persistence and removal.'
