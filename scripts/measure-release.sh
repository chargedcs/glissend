#!/usr/bin/env bash
set -euo pipefail

source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"
apk=${2:?Pass the locally signed release APK}
echo "APK bytes: $(wc -c < "$apk")"
device "$primary" install --no-incremental -r "$apk"
! device "$primary" shell run-as "$app" id
previous_role=$(device "$primary" shell dumpsys role | sed -n '/name=android.app.role.SMS/,/}/s/.*holders=//p')
[[ $previous_role =~ ^[a-zA-Z0-9_.]+$ ]]
trap 'device "$primary" shell cmd role add-role-holder --user 0 "$role" "$previous_role"' EXIT
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell wm dismiss-keyguard

launch() { device "$primary" shell am start -S -W -n "$app/.MainActivity"; }
launch >/dev/null
wait_for_text "$primary" 'New message'
device "$primary" shell am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE \
  -n "$app/androidx.profileinstaller.ProfileInstallReceiver"
device "$primary" shell cmd package compile -m speed-profile -f "$app"

for _ in {1..5}; do
  launch | sed -n '/^TotalTime:/p'
  sleep 1
done
wait_for_text "$primary" 'New message'
read -r width height < <(device "$primary" shell wm size | tail -1 | awk -F '[: x]+' '{print $(NF-1),$NF}')
[[ $width =~ ^[1-9][0-9]*$ && $height =~ ^[1-9][0-9]*$ ]]
x=$((width / 2))
top=$((height * 26 / 100))
bottom=$((height * 78 / 100))

frames() {
  device "$primary" shell dumpsys gfxinfo "$app" | awk '
    /Total frames rendered:/ { rendered = $NF }
    /Total frames rendered:|Janky frames:|90th percentile:|95th percentile:|99th percentile:/ {print}
    END { if (rendered < 1) exit 1 }
  '
}

device "$primary" shell dumpsys gfxinfo "$app" reset >/dev/null
for _ in {1..4}; do
  device "$primary" shell input swipe "$x" "$bottom" "$x" "$top" 350
  device "$primary" shell input swipe "$x" "$top" "$x" "$bottom" 350
done
sleep 1
echo 'Inbox scroll'
frames

# The dock stays in the lower right in the default portrait layout.
compose_x=$((width * 76 / 100))
compose_y=$((height * 91 / 100))
device "$primary" shell input tap "$compose_x" "$compose_y"
wait_for_text "$primary" 'Recipient number'
device "$primary" shell input keyevent KEYCODE_BACK
wait_for_text "$primary" 'New message'
device "$primary" shell dumpsys gfxinfo "$app" reset >/dev/null
for _ in {1..4}; do
  device "$primary" shell input tap "$compose_x" "$compose_y"
  sleep 1
  device "$primary" shell input keyevent KEYCODE_BACK
  sleep 1
done
echo 'Open and close composer'
frames
wait_for_text "$primary" 'New message'
