#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

selected_choice() {
  local group=$1
  local expected=$2
  window "$primary" | python3 -c '
import sys
import xml.etree.ElementTree as ET
tree = ET.parse(sys.stdin)
groups = {
    "accent": {"Glissend green", "Wallpaper theme"},
    "glass": {"Liquid glass", "Frosted glass"},
}
labels = groups[sys.argv[1]]
selected = set()
for node in tree.iter("node"):
    if node.get("checked") == "true" or node.get("selected") == "true":
        selected.update(child.get("text") for child in node.iter("node") if child.get("text") in labels)
assert selected == {sys.argv[2]}, selected
' "$group" "$expected"
}

scroll_down() {
  device "$primary" shell input swipe 540 1800 540 500 300
  sleep 1
}

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
tap_text "$primary" Settings
tap_text "$primary" 'Glissend green'
selected_choice accent 'Glissend green'
tap_text "$primary" 'Wallpaper theme'
selected_choice accent 'Wallpaper theme'
tap_text "$primary" 'Liquid glass'
selected_choice glass 'Liquid glass'
tap_text "$primary" 'Frosted glass'
selected_choice glass 'Frosted glass'
scroll_down
wait_for_text "$primary" 'About'
wait_for_text "$primary" 'Unlicense'
wait_for_text "$primary" 'Source Code'
wait_for_text "$primary" 'https://worktree.ca/charged/glissend'
wait_for_text "$primary" 'Source Code (Mirror)'
wait_for_text "$primary" 'https://github.com/chargedcs/glissend'
start "$primary"
tap_text "$primary" Settings
selected_choice accent 'Wallpaper theme'
selected_choice glass 'Frosted glass'
tap_text "$primary" 'Glissend green'
selected_choice accent 'Glissend green'
tap_text "$primary" 'Liquid glass'
selected_choice glass 'Liquid glass'
start "$primary"
tap_text "$primary" Settings
selected_choice accent 'Glissend green'
selected_choice glass 'Liquid glass'
tap_text "$primary" Chats
echo 'Verified accent and glass style choices, persistence across restart, and About card.'
