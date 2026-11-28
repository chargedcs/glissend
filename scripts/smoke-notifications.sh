#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"
trap 'device "$primary" shell cmd role remove-role-holder --user 0 "$role" "$app"' EXIT
device "$primary" shell cmd role remove-role-holder --user 0 "$role" "$app"
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"

token=$(date +%s)
receive() {
  device "$primary" emu sms send "$1" "$2" | tr -d '\r' | grep -qx OK
  device "$primary" shell cmd statusbar expand-notifications
  wait_for_text "$primary" 'New text message'
  ui=$(window "$primary")
  [[ $ui != *"$1"* && $ui != *"$2"* ]]
}

first=2025550146
second=2025550147
third=2025550148
first_body="GlissendNotificationA$token"
second_body="GlissendNotificationB$token"
draft="GlissendNotificationDraft$token"
third_body="GlissendNotificationC$token"
external=$(device "$primary" shell am start -W -n "$app/.OpenNotification" -d glissend-incoming://sms/1/1 2>&1 || true)
[[ $external == *'not exported'* ]]
device "$primary" shell input keyevent KEYCODE_HOME
receive "$first" "$first_body"
device "$primary" shell cmd statusbar collapse
device "$primary" shell am kill "$app"
for _ in {1..10}; do
  if ! device "$primary" shell pidof "$app" >/dev/null; then break; fi
  sleep 1
done
! device "$primary" shell pidof "$app" >/dev/null
device "$primary" shell cmd statusbar expand-notifications
tap_text "$primary" 'New text message'
wait_for_text "$primary" "$first_body"
wait_for_text "$primary" 'Text message'
tap_text "$primary" 'Text message'
device "$primary" shell input text "$draft"
device "$primary" shell input keyevent KEYCODE_HOME
receive "$second" "$second_body"
receive "$third" "$third_body"
for _ in {1..6}; do
  ui=$(window "$primary")
  if [[ $(grep -o 'text="New text message"' <<< "$ui" | wc -l) == 2 ]]; then break; fi
  sleep 1
done
[[ $(grep -o 'text="New text message"' <<< "$ui" | wc -l) == 2 ]]
[[ $ui != *"$second_body"* && $ui != *"$second"* ]]
tap_text "$primary" 'New text message'
wait_for_text "$primary" "$third_body"
wait_for_text "$primary" 'Text message'
device "$primary" shell cmd statusbar expand-notifications
tap_text "$primary" 'New text message'
wait_for_text "$primary" "$second_body"
wait_for_text "$primary" 'Text message'
ui=$(window "$primary")
[[ $ui != *"$first_body"* && $ui != *"$draft"* ]]
tap_text "$primary" Back
tap_text "$primary" "$first_body"
wait_for_text "$primary" "$draft"
echo 'Verified private previews, cold and distinct warm notification routes, external alias denial, and preservation of the previous draft.'
