#!/usr/bin/env bash
set -euo pipefail

script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
unsigned="$script_dir/../app/build/outputs/apk/release/app-release-unsigned.apk"
out="work/releases/glissend-latest.apk"
install_serial=""

while [[ $# -gt 0 ]]; do
  case "$1" in
    --install)
      install_serial=${2:?Pass an ADB device serial after --install}
      shift 2
      ;;
    -h|--help)
      printf 'Usage: %s [out.apk] [--install <adb-serial>]\n' "$0"
      exit 0
      ;;
    *)
      out=$1
      shift
      ;;
  esac
done

keystore="${GLISSEND_KEYSTORE:-$HOME/.local/share/glissend/signing/glissend-release.p12}"
pass_file="${GLISSEND_KEYSTORE_PASS:-$HOME/.local/share/glissend/signing/password}"
key_alias="${GLISSEND_KEY_ALIAS:-glissend}"
apksigner="${ANDROID_HOME:?Use the repository Nix shell}/build-tools/36.0.0/apksigner"

[[ -f $unsigned ]] || { printf 'Missing unsigned release APK: %s\n' "$unsigned" >&2; exit 1; }
[[ -f $keystore ]] || { printf 'Missing release keystore: %s\n' "$keystore" >&2; exit 1; }
[[ -f $pass_file ]] || { printf 'Missing keystore password file: %s\n' "$pass_file" >&2; exit 1; }

bash "$script_dir/verify-release.sh" "$unsigned"

mkdir -p "$(dirname -- "$out")"
GLISSEND_SIGN_PASS=$(<"$pass_file") \
  "$apksigner" sign \
  --ks "$keystore" \
  --ks-key-alias "$key_alias" \
  --ks-pass env:GLISSEND_SIGN_PASS \
  --key-pass env:GLISSEND_SIGN_PASS \
  --out "$out" \
  "$unsigned"

chmod 600 "$out"
[[ -f "$out.idsig" ]] && chmod 600 "$out.idsig"
"$apksigner" verify --print-certs "$out"
(cd -- "$(dirname -- "$out")" && sha256sum "$(basename -- "$out")") > "$out.sha256"
chmod 644 "$out.sha256"
cat "$out.sha256"

if [[ -n $install_serial ]]; then
  adb -s "$install_serial" install -r "$out"
fi
