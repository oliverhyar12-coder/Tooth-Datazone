#!/usr/bin/env bash
# Exercise an already installed test pair. Never install, clear, or replace an app here.
set -euo pipefail
serial=${ANDROID_SERIAL:?Select a disposable Android emulator with ANDROID_SERIAL}
[[ $serial =~ ^emulator-[0-9]+$ ]] || { echo "Use a disposable emulator." >&2; exit 2; }
device() { adb -s "$serial" "$@"; }
app=com.datazone.tooth.debug
runner=$app.test/androidx.test.runner.AndroidJUnitRunner
verify_offline() {
    [[ $(device shell getprop ro.kernel.qemu | tr -d '\r') = 1 ]] &&
    [[ $(device shell settings get global airplane_mode_on | tr -d '\r') = 1 ]] &&
    [[ $(device shell settings get global wifi_on | tr -d '\r') = 0 ]] &&
    [[ $(device shell settings get global mobile_data | tr -d '\r') = 0 ]] || {
        echo "Use an emulator with airplane mode on, Wi-Fi and mobile data off." >&2
        exit 2
    }
}

suite() {
    local expected=$1 class=$2 output
    shift 2
    verify_offline
    printf 'Running %s\n' "$class"
    # Only print the class and outcome. Failure output can include record fields.
    output=$(device shell am instrument -w -r -e class "com.datazone.tooth.$class" "$@" "$runner" | tr -d '\r')
    # JUnit can include an assumption failure in an otherwise green summary.
    # Require one explicit success per test, no skips, and a complete runner result.
    if ! awk -v count="$expected" '
        /^INSTRUMENTATION_STATUS_CODE: 0$/ {passed++}
        /^INSTRUMENTATION_STATUS_CODE: -/ {failed++}
        /^INSTRUMENTATION_CODE: -1$/ {finished++}
        END {exit !(passed == count && failed == 0 && finished == 1)}
    ' <<< "$output"; then
        printf 'Incomplete, skipped or failed suite. Expected %d successes in %s.\n' "$expected" "$class" >&2
        exit 1
    fi
    printf 'Passed %d\n' "$expected"
}

case ${1:-} in
    storage)
        suite 3 RecoveryTest
        suite 6 EncryptedUpgradeTest
        ;;
    fresh)
        suite 1 'DeviceSecurityTest#encryptedOfflineRoundTripAndActivityLock'
        ;;
    synthetic-upgrade)
        # Run only after preparing all three documented fictional fixtures.
        suite 1 'DeviceSecurityTest#installedCandidateRetainsFictionalClinic' -e verifyCandidate yes
        suite 1 InstalledUpgradeTest -e fictionalV1 verify -e checkPin yes
        suite 1 InstalledUpgradeTest -e fictionalV2 verify
        suite 1 InstalledUpgradeTest -e fictionalV3 verify -e checkReminders yes
        ;;
    *)
        echo "Choose storage, fresh, or synthetic-upgrade. Use fictional records only." >&2
        exit 2
        ;;
esac
verify_offline
