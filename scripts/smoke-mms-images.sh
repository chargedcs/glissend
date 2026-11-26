#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

[[ $(device "$primary" shell getprop ro.build.version.sdk) == 33 ]]
fixture=$(device "$primary" shell su 0 content query --uri content://mms/part --projection text --sort "'_id DESC'" |
    sed -nE 's/^.*text=(ReceivedGlissendCarrier[0-9]+)$/\1/p' | sed -n '1p')
[[ -n $fixture ]] || { echo 'Run the Glissend MMS download control first.' >&2; exit 1; }
trap 'device "$primary" shell cmd role add-role-holder --user 0 "$role" com.android.messaging' EXIT

device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
tap_text "$primary" Search
tap_text "$primary" 'Search conversations'
device "$primary" shell input text "$fixture"
wait_for_text "$primary" "$fixture"
tap_text "$primary" '2025550193'
wait_for_text "$primary" 'Open image attachment'
tap_text "$primary" 'Open image attachment'
wait_for_text "$primary" 'MMS image attachment'
tap_text "$primary" 'Close image'
wait_for_text "$primary" "$fixture"
printf '%s\n' 'Verified MMS thumbnail, local image viewer, and return to the conversation.'
