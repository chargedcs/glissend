#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

db=/data/user/0/com.android.providers.telephony/databases/mmssms.db
sql() { device "$primary" shell su 0 sqlite3 "$db"; }
token=GlissendTime$(date +%s)
address=2025550174
thread=
restore() {
  if [[ -n $thread ]]; then
    sql <<< "DELETE FROM sms WHERE thread_id=$thread; DELETE FROM threads WHERE _id=$thread;"
  fi
  device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging
}
trap restore EXIT

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
minute=$(( ($(date +%s) / 60 - 4) * 60000 ))
thread=$(sql <<SQL
.timeout 2500
BEGIN IMMEDIATE;
INSERT INTO threads(recipient_ids) VALUES ('$token');
CREATE TEMP TABLE target(id);
INSERT INTO target VALUES (last_insert_rowid());
INSERT INTO sms(thread_id,address,date,type,body,read,seen)
SELECT id,'$address',$minute - 25000,1,'${token}Earlier',1,1 FROM target
UNION ALL SELECT id,'$address',$minute + 1000,5,'${token}First',1,1 FROM target
UNION ALL SELECT id,'$address',$minute + 2000,1,'${token}Last',1,1 FROM target;
COMMIT;
SELECT id FROM target;
SQL
)
[[ $thread =~ ^[1-9][0-9]*$ ]]
start "$primary"
tap_text "$primary" Search
tap_text "$primary" 'Search conversations'
device "$primary" shell input text "$token"
device "$primary" shell input keyevent KEYCODE_BACK
wait_for_text "$primary" "${token}Last"
tap_text "$primary" "${token}Last"
wait_for_text "$primary" "${token}Earlier"
window "$primary" | python3 -c '
import sys
import xml.etree.ElementTree as ET
texts = [node.get("text", "") for node in ET.parse(sys.stdin).iter("node")]
assert sum("min. ago" in text for text in texts) == 2, texts
assert "Send failed" in texts, texts
'
printf '%s\n' 'Verified one timestamp per minute and a separate failed-send label.'
