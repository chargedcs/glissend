#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"
mode=${2:-picker}
[[ $mode == picker || $mode == --names ]]

device "$primary" shell wm dismiss-keyguard
fixture="GlissendContact$(date +%s)"
number=2025550189
if [[ $mode == --names ]]; then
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
if [[ $mode == --names ]]; then
  contact_id=$(fixture_id)
  [[ $contact_id =~ ^[1-9][0-9]*$ ]]
  renamed="${fixture}Updated"
  restore_name=false
  rename_fixture() {
    device "$primary" shell "su 0 content update --uri content://com.android.contacts/data \
      --bind data1:s:$2 --bind data2:s:$2 \
      --where \"contact_id=$contact_id AND mimetype='vnd.android.cursor.item/name' AND data1='$1'\""
  }
  cleanup_names() {
    local status=$?
    if $restore_name; then rename_fixture "$renamed" "$fixture" || status=1; fi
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
  tap_text "$primary" 'Contact names'
  tap_text "$primary" 'Show contact names'
  allow=com.android.permissioncontroller:id/permission_allow_button
  wait_for_text "$primary" "$fixture"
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
  tap_text "$primary" 'Contact names'
  tap_text "$primary" 'Show contact names'
  wait_for_text "$primary" "$allow"
  tap_text "$primary" "$allow"
  wait_for_text "$primary" "$fixture"
  tap_text "$primary" 'Contact names'
  tap_text "$primary" 'Hide contact names'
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
