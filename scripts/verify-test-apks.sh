#!/usr/bin/env bash
# Check the actual APKs distributed for testing and package each digest with its file.
set -euo pipefail
cd "$(dirname "$0")/.."
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
name=$(sed -n 's/^versionName=//p' version.properties)

for variant in debug evaluation; do
    folder="app/build/outputs/apk/$variant"
    file="app-$variant.apk"
    apk="$folder/$file"
    "$tools/apksigner" verify "$apk"
    python3 scripts/verify-package.py "$variant" "$apk"
    (cd "$folder" && sha256sum "$file" > SHA256SUMS.txt && sha256sum -c SHA256SUMS.txt)
    if [[ -n ${GITHUB_STEP_SUMMARY:-} ]]; then
        printf '%s  %s  %s\n\n' "$name" "$variant" "$(cut -d' ' -f1 "$folder/SHA256SUMS.txt")" >> "$GITHUB_STEP_SUMMARY"
    fi
done
