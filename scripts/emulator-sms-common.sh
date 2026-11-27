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
    if node.get("resource-id") == label or any(
        value == label or value.startswith(label + ",")
        for value in (node.get("text") or "", node.get("content-desc") or "")
    ):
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
