#!/usr/bin/env bash
# Run only on a disposable emulator with the synthetic test clinic already set up.
set -euo pipefail
serial=${ANDROID_SERIAL:?Set ANDROID_SERIAL to a disposable emulator}
[[ $serial = emulator-* ]]
device() { adb -s "$serial" "$@"; }
[[ $(device shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]]
[[ $(device shell settings get global airplane_mode_on | tr -d '\r') = 1 ]]
app=com.datazone.tooth.debug
run_id=$(python3 -c 'from uuid import uuid4; print(uuid4().hex)')
fixture() {
    device shell am instrument -w -e class com.datazone.tooth.ProcessRecoveryTest \
        -e interruptFixture "$1" -e runId "$run_id" "$app.test/androidx.test.runner.AndroidJUnitRunner"
}
fixture prepare &
runner=$!
deadline=$((SECONDS+600))
until device shell run-as "$app" ls "files/qa-$run_id.ready" >/dev/null 2>&1; do
    kill -0 "$runner" || { echo "Fixture preparation failed"; exit 1; }
    (( SECONDS < deadline )) || exit 1
    sleep 2
done
device shell am force-stop "$app"
wait "$runner" || true
result=$(fixture check)
printf '%s\n' "$result"
grep -Fq 'OK (1 test)' <<< "$result"
