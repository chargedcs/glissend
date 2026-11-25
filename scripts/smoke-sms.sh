#!/usr/bin/env bash
set -euo pipefail

primary=${1:?Pass the first disposable Glissend emulator serial}
app=dev.glissend
role=android.app.role.SMS
dump=/data/local/tmp/glissend-sms-window.xml

device() { adb -s "$@"; }

[[ $primary =~ ^emulator-[0-9]+$ ]]
[[ $(device "$primary" shell getprop ro.kernel.qemu) == 1 ]]
[[ $(device "$primary" emu avd name) == glissend-* ]]

window() {
  local result
  for _ in {1..4}; do
    result=$(device "$1" shell uiautomator dump "$dump" 2>&1)
    if [[ $result == *'UI hierchary dumped'* || $result == *'UI hierarchy dumped'* ]]; then
      device "$1" shell cat "$dump"
      return
    fi
    sleep 2
  done
  printf '%s\n' "$result" >&2
  return 1
}

wait_for_text() {
  local ui
  for _ in {1..4}; do
    ui=$(window "$1")
    if [[ $ui == *"$2"* ]]; then return; fi
    sleep 1
  done
  printf 'Expected screen text not found on %s: %s\n' "$1" "$2" >&2
  return 1
}

tap_text() {
  local point
  point=$(window "$1" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
label = sys.argv[1]
for node in ET.parse(sys.stdin).iter("node"):
    if any(value == label or value.startswith(label + ",") for value in (node.get("text") or "", node.get("content-desc") or "")):
        x, y, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        print((x + right) // 2, (y + bottom) // 2)
        break
else:
    raise SystemExit("Missing control: " + label)
' "$2")
  device "$1" shell input tap $point
}

start() {
  device "$1" shell am force-stop "$app"
  device "$1" shell am start -W -n "$app/.MainActivity"
  sleep 4
}

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role remove-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
wait_for_text "$primary" 'Set as default SMS app'
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
start "$primary"
wait_for_text "$primary" 'New message'

token=$(date +%s)
needle="Glissend inbound $token"
device "$primary" emu sms send 2025550160 "$needle" | tr -d '\r' | grep -qx OK
wait_for_text "$primary" "$needle"
start "$primary"
wait_for_text "$primary" "$needle"

tap_text "$primary" '2025550160'
wait_for_text "$primary" "$needle"
device "$primary" shell input keyevent KEYCODE_HOME
background="Glissend background $token"
device "$primary" emu sms send 2025550160 "$background" | tr -d '\r' | grep -qx OK
sleep 4
start "$primary"
wait_for_text "$primary" "$background"
ui=$(window "$primary")
[[ $ui == *'content-desc="Unread"'* ]] || {
  printf '%s\n' 'SMS arriving with a backgrounded thread should remain unread.' >&2
  exit 1
}


tap_text "$primary" Search
tap_text "$primary" 'Search conversations'
device "$primary" shell input text "${needle// /%s}"
wait_for_text "$primary" '2025550160'
tap_text "$primary" 'Close search'

send() {
  local body=$1 recipient=$2
  tap_text "$primary" 'New message'
  tap_text "$primary" 'Recipient number'
  device "$primary" shell input text "$recipient"
  tap_text "$primary" 'Text message'
  device "$primary" shell input text "${body// /%s}"
  tap_text "$primary" 'Send text message'
  wait_for_text "$primary" "$body"
  local ui settled=0
  for _ in {1..4}; do
    ui=$(window "$primary")
    if printf '%s' "$ui" | python3 -c '
import sys, xml.etree.ElementTree as ET
texts = [element.get("text", "") for element in ET.parse(sys.stdin).iter("node")]
body_index = texts.index(sys.argv[1]) if sys.argv[1] in texts else -1
label = next((text for text in texts[body_index + 1:] if text), "")
raise SystemExit(0 if body_index >= 0 and label.endswith(" · Sent") else 1)
' "$body"; then settled=1; break; fi
    sleep 1
  done
  [[ $settled == 1 ]]
  tap_text "$primary" Back
}

send "Glissend outbound $token" 2025550161
multipart="Glissend multipart $token$(printf ' glass%.0s' {1..30})"
send "$multipart" 2025550162

device "$primary" shell cmd role remove-role-holder --user 0 "$role" "$app"
device "$primary" shell am start -W -n "$app/.MainActivity"
wait_for_text "$primary" 'Set as default SMS app'
ui=$(window "$primary")
[[ $ui != *"$needle"* ]]
printf '%s\n' 'Verified role gating and loss, inbound persistence, and virtual-modem acceptance of single-part and multipart SMS.'
