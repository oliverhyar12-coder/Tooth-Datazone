#!/usr/bin/env bash
# Validate the packaged manifest, not only the source manifest.
set -euo pipefail
cd "$(dirname "$0")/.."
apk=${1:-app/build/outputs/apk/release/app-release-unsigned.apk}
flags=()
if [[ ${TDZ_OTA:-0} == 1 ]]; then flags+=(--ota); fi
exec python3 scripts/verify-package.py release "$apk" "${flags[@]}"
