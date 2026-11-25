#!/usr/bin/env bash
set -euo pipefail

serial=${1:?Pass a disposable Android Emulator serial}
[[ $serial =~ ^emulator-[0-9]+$ ]]
app=dev.glissend
dump=/data/local/tmp/glissend-window.xml
device() { adb -s "$serial" "$@"; }
window() {
  device shell uiautomator dump "$dump" >/dev/null
  device shell cat "$dump"
}
tap_text() {
  local point
  point=$(window | python3 -c '
import re, sys, xml.etree.ElementTree as ET
label = sys.argv[1]
for node in ET.parse(sys.stdin).iter("node"):
    if any(value == label or value.startswith(label + ",") for value in (node.get("text") or "", node.get("content-desc") or "")):
        x, y, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        print((x + right) // 2, (y + bottom) // 2)
        break
else:
    raise SystemExit("Missing control: " + label)
' "$1")
  device shell input tap $point
}

device shell am force-stop "$app"
device shell am start -W -n "$app/.MainActivity" --ez demo true
sleep 5
ui=$(window)
[[ $ui == *'Glissend'* && $ui == *'Mira Chen'* && $ui == *'New message'* ]]
tap_text 'Mira Chen'
ui=$(window)
[[ $ui == *'The blue hour photos are in'* && $ui == *'Send text message'* ]]
tap_text Back
tap_text 'New message'
ui=$(window)
[[ $ui == *'Recipient number'* && $ui == *'Text message'* ]]
tap_text 'Recipient number'
device shell input text 5556
tap_text 'Text message'
device shell input text 'Glissend%semulator%ssmoke'
tap_text 'Send text message'
ui=$(window)
[[ $ui == *'Glissend emulator smoke'* && $ui == *'5556'* ]]
printf '%s\n' 'Verified seeded inbox, thread navigation, accessible compose controls, and local demo send.'
