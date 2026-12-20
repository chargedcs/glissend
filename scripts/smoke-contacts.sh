#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"
mode=${2:-picker}
[[ $mode == picker || $mode == --names || $mode == --search ]]

device "$primary" shell wm dismiss-keyguard
fixture="GlissendContact$(date +%s)"
number=2025550189
if [[ $mode != picker ]]; then
  fixture=GlissendLocalFixture
  number=2025550144
fi
fixture_id() {
  device "$primary" shell su 0 content query --uri "content://com.android.contacts/phone_lookup/$number" --projection _id:display_name |
    sed -nE "s/^Row: [0-9]+ _id=([0-9]+), display_name=$fixture(,.*)?$/\1/p" | sort -u
}
if [[ $mode == picker || -z $(fixture_id) ]]; then
  device "$primary" shell am force-stop com.android.contacts
  device "$primary" shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact --es name "$fixture" --es phone "$number"
  ui=$(window "$primary")
  if [[ $ui == *'ADD ACCOUNT'* ]]; then tap_text "$primary" CANCEL; fi
  wait_for_text "$primary" "$fixture"
  tap_text "$primary" SAVE
  wait_for_text "$primary" "Add to favorites"
  device "$primary" shell am force-stop com.android.contacts
fi

device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
if [[ $mode != picker ]]; then
  contact_id=$(fixture_id)
  [[ $contact_id =~ ^[1-9][0-9]*$ ]]
  renamed="${fixture}Updated"
  restore_name=false
  seed=
  database=/data/user/0/com.android.providers.telephony/databases/mmssms.db
  sql() { device "$primary" shell su 0 sqlite3 "$database"; }
  rename_fixture() {
    device "$primary" shell "su 0 content update --uri content://com.android.contacts/data \
      --bind data1:s:$2 --bind data2:s:$2 \
      --where \"contact_id=$contact_id AND mimetype='vnd.android.cursor.item/name' AND data1='$1'\""
  }
  cleanup_names() {
    local status=$?
    if $restore_name; then rename_fixture "$renamed" "$fixture" || status=1; fi
    if [[ -n $seed ]]; then
      sql <<SQL || status=1
.timeout 2500
BEGIN IMMEDIATE;
CREATE TEMP TABLE fixture_threads AS
  SELECT DISTINCT thread_id AS id FROM sms WHERE body = '$seed'
  UNION SELECT thread_id FROM pdu WHERE m_id = '$seed';
DELETE FROM sms WHERE body = '$seed';
DELETE FROM pdu WHERE m_id = '$seed';
DELETE FROM threads WHERE _id IN (SELECT id FROM fixture_threads)
  AND _id NOT IN (SELECT thread_id FROM sms UNION SELECT thread_id FROM pdu);
DELETE FROM canonical_addresses WHERE address LIKE '$seed%';
COMMIT;
SQL
    fi
    device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging || status=1
    exit "$status"
  }
  trap cleanup_names EXIT
  body="GlissendName$(date +%s)"
  device "$primary" shell pm grant "$app" android.permission.READ_CONTACTS
  device "$primary" shell dumpsys package "$app" | grep -F 'android.permission.READ_CONTACTS: granted=true'
  device "$primary" shell am force-stop "$app"
  device "$primary" shell run-as "$app" rm -f shared_prefs/contact_names.xml
  start "$primary"
  device "$primary" emu sms send "$number" "$body" | tr -d '\r' | grep -qx OK
  wait_for_text "$primary" "$body"
  ui=$(window "$primary")
  [[ $ui == *"$number"* && $ui != *"$fixture"* ]]
  tap_text "$primary" Settings
  tap_text "$primary" 'Contact names'
  tap_text "$primary" Conversations
  allow=com.android.permissioncontroller:id/permission_allow_button
  wait_for_text "$primary" "$fixture"
  if [[ $mode == --search ]]; then
    seed="GlissendSearch$(date +%s)"
    groupBody="Group$seed"
    seeded=$(sql <<SQL
.timeout 2500
BEGIN IMMEDIATE;
WITH RECURSIVE numbers(n) AS (VALUES(1) UNION ALL SELECT n + 1 FROM numbers WHERE n < 62)
INSERT INTO canonical_addresses (address) SELECT '$seed' || n FROM numbers;
INSERT INTO threads (recipient_ids)
SELECT CAST(_id AS TEXT) FROM canonical_addresses WHERE address LIKE '$seed%';
INSERT INTO sms (thread_id, address, body, type, date, read, seen)
SELECT threads._id, ca.address, '$seed', 1, (SELECT date + 1000 FROM sms WHERE body = '$body'), 1, 1
FROM threads JOIN canonical_addresses ca ON threads.recipient_ids = CAST(ca._id AS TEXT)
WHERE ca.address LIKE '$seed%';
INSERT INTO canonical_addresses (address)
SELECT '+12025550144' WHERE NOT EXISTS (SELECT 1 FROM canonical_addresses WHERE address = '+12025550144');
INSERT INTO canonical_addresses (address)
SELECT '2025550145' WHERE NOT EXISTS (SELECT 1 FROM canonical_addresses WHERE address = '2025550145');
INSERT INTO threads (recipient_ids)
SELECT group_concat(_id, ' ') FROM
  (SELECT DISTINCT _id FROM canonical_addresses WHERE address IN ('+12025550144', '2025550145') ORDER BY _id);
INSERT INTO pdu (thread_id, msg_box, m_type, m_id, date, read, seen)
VALUES (last_insert_rowid(), 1, 132, '$seed', (SELECT date / 1000 FROM sms WHERE body = '$body') - 1, 1, 1);
INSERT INTO part (mid, ct, text, seq) VALUES (last_insert_rowid(), 'text/plain', '$groupBody', 0);
COMMIT;
SELECT COUNT(*) FROM sms WHERE body = '$seed';
SQL
    )
    [[ $seeded == 62 ]]
    start "$primary"
    ui=$(window "$primary")
    [[ $ui != *"$body"* && $ui != *"$groupBody"* ]]
    search() {
      tap_text "$primary" Search
      tap_text "$primary" 'Search conversations'
      device "$primary" shell input text "$1"
    }
    search glissendlocalfix
    wait_for_text "$primary" "$body"
    wait_for_text "$primary" "$groupBody"
    tap_text "$primary" 'Close search'
    tap_text "$primary" Settings
    tap_text "$primary" 'Contact names'
    tap_text "$primary" Conversations
    search glissendlocalfix
    wait_for_text "$primary" 'No matching conversations'
    ui=$(window "$primary")
    [[ $ui != *"$body"* && $ui != *"$groupBody"* ]]
    tap_text "$primary" 'Close search'
    search "$body"
    wait_for_text "$primary" "$body"
    tap_text "$primary" 'Close search'
    search "$number"
    wait_for_text "$primary" "$body"
    printf '%s\n' 'Verified opt-in contact search finds an older SMS thread and an MMS group, and text and number search work with names off.'
    exit 0
  fi
  tap_text "$primary" "$body"
  wait_for_text "$primary" "$fixture"
  wait_for_text "$primary" "$number"
  restore_name=true
  rename_fixture "$fixture" "$renamed"
  wait_for_text "$primary" "$renamed"
  rename_fixture "$renamed" "$fixture"
  restore_name=false
  wait_for_text "$primary" "$fixture"
  tap_text "$primary" Back
  start "$primary"
  wait_for_text "$primary" "$fixture"
  device "$primary" shell pm revoke "$app" android.permission.READ_CONTACTS
  start "$primary"
  ui=$(window "$primary")
  [[ $ui == *"$number"* && $ui != *"$fixture"* ]]
  tap_text "$primary" Settings
  tap_text "$primary" 'Contact names'
  wait_for_text "$primary" "$allow"
  tap_text "$primary" "$allow"
  tap_text "$primary" Conversations
  wait_for_text "$primary" "$fixture"
  tap_text "$primary" Settings
  tap_text "$primary" 'Contact names'
  tap_text "$primary" Conversations
  wait_for_text "$primary" "$number"
  start "$primary"
  ui=$(window "$primary")
  [[ $ui == *"$number"* && $ui != *"$fixture"* ]]
  echo 'Verified contact names are off by default, refresh after rename, and follow opt-in, system permission revocation, and opt-out across restart.'
  exit 0
fi
tap_text "$primary" 'New message'
tap_text "$primary" 'Choose recipient from contacts'
wait_for_text "$primary" "$fixture"
device "$primary" shell input keyevent KEYCODE_BACK
wait_for_text "$primary" 'Recipient number'

tap_text "$primary" 'Choose recipient from contacts'
wait_for_text "$primary" "$fixture"
tap_text "$primary" "$fixture"
wait_for_text "$primary" '2025550189'
tap_text "$primary" 'Recipient number'
device "$primary" shell input keyevent KEYCODE_MOVE_END KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL KEYCODE_DEL
tap_text "$primary" Back
device "$primary" shell cmd role remove-role-holder --user 0 "$role" "$app"
printf '%s\n' 'Verified contact cancellation and picking only the chosen phone number.'
