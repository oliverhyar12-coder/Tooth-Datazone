#!/usr/bin/env bash
# Use a trusted release machine. CI and developer builds do not need signing secrets.
set -euo pipefail
set +x
umask 077
cd "$(dirname "$0")/.."
: "${TDZ_KEYSTORE:?Provide an external release keystore}"
: "${TDZ_KEY_ALIAS:?Provide the key alias}"
: "${TDZ_STORE_PASSWORD:?Provide the keystore password through the environment}"
: "${TDZ_KEY_PASSWORD:?Provide the key password through the environment}"
: "${TDZ_CERT_SHA256:?Provide the approved production certificate SHA-256 fingerprint}"
key_path=$(realpath "$TDZ_KEYSTORE")
[[ -f "$key_path" && "$key_path" != "$PWD/"* && "$key_path" != */debug.keystore ]]
expected=$(printf '%s' "$TDZ_CERT_SHA256" | tr -d ':' | tr 'A-F' 'a-f')
[[ $expected =~ ^[a-f0-9]{64}$ && $TDZ_KEY_ALIAS != androiddebugkey ]]
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
source_apk=app/build/outputs/apk/release/app-release-unsigned.apk
# Build and test before invoking this script. Never pass passwords to Gradle.
scripts/verify-release.sh "$source_apk"
actual=$(keytool -exportcert -keystore "$key_path" -alias "$TDZ_KEY_ALIAS" \
    -storepass:env TDZ_STORE_PASSWORD | sha256sum | cut -d' ' -f1)
[[ "$actual" = "$expected" ]] || { echo "Signing certificate mismatch" >&2; exit 1; }
version=$(sed -n 's/^versionName=//p' version.properties)
target="app/build/outputs/apk/release/tooth-data-zone-$version.apk"
[[ ! -e "$target" ]] || { echo "Move the previous signed artifact before continuing." >&2; exit 1; }
work=$(mktemp -d "$(dirname "$target")/sign.XXXXXXXX")
trap 'rm -f "$work/result.apk" "$work/result.apk.idsig"; rmdir "$work"' EXIT
"$tools/apksigner" sign --ks "$key_path" --ks-key-alias "$TDZ_KEY_ALIAS" \
    --ks-pass env:TDZ_STORE_PASSWORD --key-pass env:TDZ_KEY_PASSWORD \
    --v2-signing-enabled true --v3-signing-enabled true --v4-signing-enabled false \
    --out "$work/result.apk" "$source_apk"
unset TDZ_STORE_PASSWORD TDZ_KEY_PASSWORD
proof=$("$tools/apksigner" verify --verbose --print-certs "$work/result.apk")
grep -Fq "Signer #1 certificate SHA-256 digest: $expected" <<< "$proof"
grep -Fxq 'Number of signers: 1' <<< "$proof"
grep -Eq '^Verified using v2 .*: true$' <<< "$proof"
grep -Eq '^Verified using v3 .*: true$' <<< "$proof"
if grep -qi 'CN=Android Debug' <<< "$proof"; then echo "Debug certificate rejected" >&2; exit 1; fi
scripts/verify-release.sh "$work/result.apk"
mv "$work/result.apk" "$target"
sha256sum "$target"
