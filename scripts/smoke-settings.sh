#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/emulator-sms-common.sh"

selected_accent() {
  window "$primary" | python3 -c '
import sys
import xml.etree.ElementTree as ET
tree = ET.parse(sys.stdin)
labels = {"Glissend green", "Wallpaper theme"}
selected = set()
for node in tree.iter("node"):
    if node.get("checked") == "true" or node.get("selected") == "true":
        selected.update(child.get("text") for child in node.iter("node") if child.get("text") in labels)
assert selected == {sys.argv[1]}, selected
' "$1"
}

device "$primary" shell wm dismiss-keyguard
device "$primary" shell cmd role add-role-holder --user 0 "$role" "$app"
device "$primary" shell pm grant "$app" android.permission.POST_NOTIFICATIONS
start "$primary"
tap_text "$primary" Settings
tap_text "$primary" 'Glissend green'
selected_accent 'Glissend green'
tap_text "$primary" 'Wallpaper theme'
selected_accent 'Wallpaper theme'
tap_text "$primary" Conversations
start "$primary"
tap_text "$primary" Settings
selected_accent 'Wallpaper theme'
tap_text "$primary" 'Glissend green'
tap_text "$primary" Conversations
start "$primary"
tap_text "$primary" Settings
selected_accent 'Glissend green'
tap_text "$primary" Conversations
echo 'Verified both accent choices and persistence across restart.'
