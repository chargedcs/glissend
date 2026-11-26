#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

device "$primary" shell wm dismiss-keyguard
fixture="GlissendContact$(date +%s)"
device "$primary" shell am force-stop com.android.contacts
device "$primary" shell am start -a android.intent.action.INSERT -t vnd.android.cursor.dir/contact --es name "$fixture" --es phone 2025550189
ui=$(window "$primary")
if [[ $ui == *'ADD ACCOUNT'* ]]; then tap_text "$primary" CANCEL; fi
wait_for_text "$primary" "$fixture"
tap_text "$primary" SAVE
wait_for_text "$primary" "Add to favorites"
device "$primary" shell am force-stop com.android.contacts

device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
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
