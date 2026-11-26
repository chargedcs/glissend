#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
tap_text "$primary" 'New message'
tap_text "$primary" 'Recipient number'
device "$primary" shell input text 2025550109
tap_text "$primary" 'Text message'
draft="GlissendDraft$(date +%s)"
device "$primary" shell input text "$draft"
tap_text "$primary" Back
tap_text "$primary" 'New message'
ui=$(window "$primary")
[[ $ui == *'2025550109'* && $ui == *"$draft"* ]] || {
  printf '%s\n' 'Draft did not survive going back to the inbox.' >&2
  exit 1
}
start "$primary"
tap_text "$primary" 'New message'
ui=$(window "$primary")
[[ $ui == *'2025550109'* && $ui == *"$draft"* ]]
tap_text "$primary" 'Send text message'
wait_for_text "$primary" "$draft"
wait_for_text "$primary" ' · Sent'
tap_text "$primary" Back
tap_text "$primary" 'New message'
ui=$(window "$primary")
[[ $ui != *'2025550109'* && $ui != *"$draft"* ]]
tap_text "$primary" Back

tap_text "$primary" '2025550109'
tap_text "$primary" 'Text message'
reply="GlissendReply$(date +%s)"
device "$primary" shell input text "$reply"
tap_text "$primary" Back
start "$primary"
tap_text "$primary" '2025550109'
wait_for_text "$primary" "$reply"
tap_text "$primary" 'Send text message'
wait_for_text "$primary" "$reply"
tap_text "$primary" Back
device "$primary" shell cmd role remove-role-holder --user 0 "$role" "$app"
printf '%s\n' 'Verified local new-message and reply drafts survive process restart, and a sent draft is cleared.'
