#!/usr/bin/env bash
set -euo pipefail

serial=${1:?Pass a disposable Android Emulator serial}
[[ $serial =~ ^emulator-[0-9]+$ ]]
app=dev.glissend
dump=/data/local/tmp/glissend-window.xml
device() { adb -s "$serial" "$@"; }
[[ $(device shell getprop ro.kernel.qemu) == 1 ]]
[[ $(device emu avd name) == glissend-* ]]
mode=${2:-default}
[[ $mode == default || $mode == --large-text ]]
if [[ $mode == --large-text ]]; then
  saved_size=$(device shell wm size | sed -n 's/^Override size: //p')
  saved_scale=$(device shell settings get system font_scale)
  restore_display() {
    device shell wm size "${saved_size:-reset}"
    if [[ $saved_scale == null ]]; then
      device shell settings delete system font_scale
    else
      device shell settings put system font_scale "$saved_scale"
    fi
  }
  trap restore_display EXIT
  density=$(device shell wm density | awk 'END {print $NF}')
  device shell wm size "$((320 * density / 160))x$((740 * density / 160))"
  device shell settings put system font_scale 2.0
fi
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
if [[ $mode == --large-text ]]; then
  tap_text Search
  tap_text 'Search conversations'
  device shell input text Emery
  ui=$(window)
  [[ $ui == *'Emery Cole'* && $ui != *'Mira Chen'* ]]
  tap_text 'Close search'
fi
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
