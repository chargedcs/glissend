#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"
[[ $(device "$primary" shell getprop ro.build.version.sdk) == 33 ]]
[[ $(device "$primary" shell su 0 id -u) == 0 ]]
setting=$(device "$primary" shell settings get global multi_sim_sms)
[[ $setting =~ ^[1-9][0-9]*$ ]]
previous_role=$(device "$primary" shell dumpsys role | sed -n '/name=android.app.role.SMS/,/}/s/.*holders=//p')
[[ $previous_role =~ ^[a-zA-Z0-9_.]+$ ]]
restore() {
  device "$primary" shell settings put global multi_sim_sms "$setting"
  device "$primary" shell cmd role add-role-holder --user 0 "$role" "$previous_role"
}
trap restore EXIT
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
device "$primary" shell settings put global multi_sim_sms -1
[[ $(device "$primary" shell settings get global multi_sim_sms) == -1 ]]
start "$primary"
marker="GlissendNoDefaultSim$(date +%s)"
tap_text "$primary" 'New message'
tap_text "$primary" 'Recipient number'
device "$primary" shell input text 2025550186
tap_text "$primary" 'Text message'
device "$primary" shell input text "$marker"
device "$primary" shell input keyevent KEYCODE_BACK
wait_for_text "$primary" "$marker"
tap_text "$primary" 'Send text message'
wait_for_text "$primary" 'Choose a default SMS SIM in Android Settings.'
match=$(device "$primary" shell su 0 sqlite3 /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT count(*) FROM sms WHERE body = '$marker';
SQL
)
[[ $match == 0 ]]
wait_for_text "$primary" "$marker"
device "$primary" shell settings put global multi_sim_sms "$setting"
# The Android 13 subscription service can cache the raw settings override until reboot.
device "$primary" reboot
timeout 25 adb -s "$primary" wait-for-device
for _ in {1..45}; do
  boot=$(timeout 4 adb -s "$primary" shell getprop sys.boot_completed 2>/dev/null || true)
  if [[ $boot == 1 ]]; then break; fi
  sleep 2
done
[[ $boot == 1 ]]
device "$primary" shell wm dismiss-keyguard
start "$primary"
tap_text "$primary" 'New message'
wait_for_text "$primary" "$marker"
tap_text "$primary" 'Send text message'
wait_for_text "$primary" ' · Sent'
match=$(device "$primary" shell su 0 sqlite3 /data/user/0/com.android.providers.telephony/databases/mmssms.db <<SQL
SELECT count(*) FROM sms WHERE body = '$marker' AND sub_id = $setting AND type = 2;
SQL
)
[[ $match == 1 ]]
echo 'No default SMS subscription preserved the composer with no queued SMS. Restoring subscription sent it once on that subscription.'
