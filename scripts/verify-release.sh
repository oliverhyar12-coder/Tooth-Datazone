#!/usr/bin/env bash
# Validate the packaged manifest, not only the source manifest.
set -euo pipefail
cd "$(dirname "$0")/.."
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/35.0.0"
apk=${1:-app/build/outputs/apk/release/app-release-unsigned.apk}
"$tools/zipalign" -c -P 16 4 "$apk"
python3 - "$tools/aapt" "$apk" <<'PY'
from pathlib import Path
from subprocess import check_output
import re, struct, sys, zipfile

aapt, apk = sys.argv[1:]
version = dict(line.split('=', 1) for line in Path('version.properties').read_text().splitlines() if '=' in line)
code, name = version['versionCode'], version['versionName']
if not re.fullmatch(r'[1-9][0-9]*', code) or not re.fullmatch(r'\d+\.\d+\.\d+(?:-rc\.[1-9][0-9]*)?', name):
    sys.exit("Invalid version metadata")
badging = check_output([aapt, 'dump', 'badging', apk], text=True)
expected = f"package: name='com.datazone.tooth' versionCode='{code}' versionName='{name}'"
if not badging.startswith(expected) or "sdkVersion:'26'" not in badging or "targetSdkVersion:'36'" not in badging:
    sys.exit("Unexpected release package, version or API range")
if 'application-debuggable' in badging or 'testOnly' in badging:
    sys.exit("Development flags are forbidden in the release")
allowed = {'android.permission.USE_BIOMETRIC', 'android.permission.USE_FINGERPRINT',
           'android.permission.POST_NOTIFICATIONS', 'android.permission.RECEIVE_BOOT_COMPLETED',
           'com.datazone.tooth.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'}
actual = set(re.findall(r"uses-permission[^:]*: name='([^']+)'", badging))
if actual != allowed:
    sys.exit("Unexpected permission change: " + repr(actual ^ allowed))
tree = check_output([aapt, 'dump', 'xmltree', apk, 'AndroidManifest.xml'], text=True)
for prop in ('allowBackup', 'usesCleartextTraffic', 'fullBackupContent'):
    if not re.search(r'android:' + prop + r'\(.*?\)=\(type 0x12\)0x0\s', tree):
        sys.exit('Release must explicitly disable ' + prop)
for prop in ('debuggable', 'testOnly'):
    if re.search(r'android:' + prop + r'\(.*?\)=\(type 0x12\)0xffffffff', tree):
        sys.exit('Unexpected release attribute ' + prop)
# Check each manifest component independently so an indirect export also stops release.
public = {}
component = re.compile(r'^\s*E: (activity-alias|activity|service|receiver|provider) .*?\n((?:[ \t]*A: .*?\n)+)', re.M)
for kind, attrs in component.findall(tree):
    match = re.search(r'android:name\(.*?\)="([^"]+)"', attrs)
    if not match or 'android:exported(' not in attrs:
        sys.exit('Review component with implicit visibility')
    if re.search(r'android:exported\(.*?\)=\(type 0x12\)0xffffffff', attrs):
        permission = re.search(r'android:permission\(.*?\)="([^"]+)"', attrs)
        public[(kind, match.group(1))] = permission.group(1) if permission else None
if public != {('activity', 'com.datazone.tooth.MainActivity'): None,
              ('receiver', 'androidx.profileinstaller.ProfileInstallReceiver'): 'android.permission.DUMP'}:
    sys.exit('Review exported manifest components')
# zipalign checks archive offsets. Also check the loadable segments of 64-bit ELF files.
abis = set()
with zipfile.ZipFile(apk) as package:
    for file in package.namelist():
        if not file.endswith('.so') or not file.startswith(('lib/arm64-v8a/', 'lib/x86_64/')):
            continue
        data = package.read(file)
        if data[:6] != b'\x7fELF\x02\x01':
            sys.exit('Unexpected 64-bit shared library format')
        offset, = struct.unpack_from('<Q', data, 32)
        size, count = struct.unpack_from('<HH', data, 54)
        segments = [struct.unpack_from('<IIQQQQQQ', data, offset + i * size) for i in range(count)]
        loads = [row for row in segments if row[0] == 1]
        if not loads or any(row[7] < 16384 or (row[2] - row[3]) % 16384 for row in loads):
            sys.exit('Native library is missing 16 KiB alignment: ' + file)
        abis.add(file.split('/')[1])
if abis != {'arm64-v8a', 'x86_64'}:
    sys.exit('Missing 64-bit native libraries')
print(f'Release {name} ({code}) checks passed. {len(actual)} allowed permissions. No network or broad storage access.')
PY
