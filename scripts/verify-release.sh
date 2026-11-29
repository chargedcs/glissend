#!/usr/bin/env bash
set -euo pipefail

apk=${1:-app/build/outputs/apk/release/app-release-unsigned.apk}
license="$(dirname -- "${BASH_SOURCE[0]}")/../UNLICENSE"
"${ANDROID_HOME:?Use the repository Nix shell}/cmdline-tools/23.0/bin/apkanalyzer" manifest print "$apk" |
  python3 -I -c '
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

namespace = "{http://schemas.android.com/apk/res/android}"
manifest = ET.parse(sys.stdin).getroot()
app = manifest.find("application")
package = manifest.get("package")
assert package == "dev.glissend", f"Unexpected APK package: {package}"
assert app.get(namespace + "debuggable", "false") == "false", "Release is debuggable"
assert app.get(namespace + "allowBackup") == "false" and app.get(namespace + "dataExtractionRules"), "Missing backup exclusions"

permissions = {
    element.get(namespace + "name")
    for element in manifest
    if element.tag in {"uses-permission", "uses-permission-sdk-23"}
}
expected_permissions = {"android.permission." + name for name in (
    "READ_SMS", "SEND_SMS", "RECEIVE_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH",
    "READ_CONTACTS", "READ_PHONE_NUMBERS", "POST_NOTIFICATIONS",
)}
expected_permissions.add(package + ".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
assert permissions == expected_permissions, f"Unexpected permission set: {permissions ^ expected_permissions}"

exported = {
    element.get(namespace + "name"): element.get(namespace + "permission")
    for element in app
    if element.get(namespace + "exported") == "true"
}
expected_exported = {
    package + ".MainActivity": None,
    package + ".sms.IncomingSmsReceiver": "android.permission.BROADCAST_SMS",
    package + ".sms.IncomingMmsReceiver": "android.permission.BROADCAST_WAP_PUSH",
    package + ".sms.RespondViaMessageService": "android.permission.SEND_RESPOND_VIA_MESSAGE",
    "androidx.profileinstaller.ProfileInstallReceiver": "android.permission.DUMP",
}
assert exported == expected_exported, f"Unexpected exports: {exported}"

private_components = {
    package + ".OpenNotification",
    *(package + ".sms." + name for name in (
        "MmsPayloadProvider", "MmsDownloadReceiver", "MmsSentReceiver",
        "SentReceiver", "SmsRoleReceiver",
    )),
}
private = {
    element.get(namespace + "name")
    for element in app
    if element.get(namespace + "exported") == "false"
}
assert private_components <= private, f"Missing private components: {private_components - private}"

with zipfile.ZipFile(sys.argv[1]) as apk:
    project_license = Path(sys.argv[2]).read_bytes()
    assert project_license, "The repository Unlicense is empty"
    assert "assets/licenses/Unlicense.txt" in apk.namelist(), "Missing packaged Unlicense"
    assert apk.read("assets/licenses/Unlicense.txt") == project_license, "Packaged Unlicense differs from the repository"
    for name in ("Inter-OFL.txt", "Apache-2.0.txt", "Third-party.txt"):
        assert apk.getinfo("assets/licenses/" + name).file_size > 0, f"Empty license file: {name}"
print("Verified release component protection, permission allowlist, backup settings, and packaged license notices.")
' "$apk" "$license"
