#!/usr/bin/env python3
"""Check the packaged manifest, public components, permissions and native alignment."""

from pathlib import Path
from subprocess import check_output
import argparse
import os
import re
import struct
import sys
import zipfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("variant", choices=("release", "debug", "evaluation"))
parser.add_argument("apk", type=Path)
parser.add_argument("--ota", action="store_true", help="Verify the release manifest with WorkManager and OTA permissions")
args = parser.parse_args()
if args.ota and args.variant != "release":
    parser.error("--ota requires a release build")
variant, apk = args.variant, args.apk
tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"
aapt = tools / "aapt"
check_output([tools / "zipalign", "-c", "-P", "16", "4", apk])
package_name = "com.datazone.tooth" + ("" if variant == "release" else "." + variant)
version = dict(line.split('=', 1) for line in Path('version.properties').read_text().splitlines() if '=' in line)
code, name = version['versionCode'], version['versionName']
if not re.fullmatch(r'[1-9][0-9]*', code) or not re.fullmatch(r'\d+\.\d+\.\d+(?:-rc\.[1-9][0-9]*)?', name):
    sys.exit("Invalid version metadata")
badging = check_output([aapt, 'dump', 'badging', apk], text=True)
expected = f"package: name='{package_name}' versionCode='{code}' versionName='{name}'"
if not badging.startswith(expected) or "sdkVersion:'26'" not in badging or "targetSdkVersion:'36'" not in badging:
    sys.exit("Unexpected package, version or API range")
if "testOnly" in badging or ("application-debuggable" in badging) != (variant != "release"):
    sys.exit("Unexpected debug or instrumentation-only package flags")
allowed = {'android.permission.USE_BIOMETRIC', 'android.permission.USE_FINGERPRINT',
           'android.permission.POST_NOTIFICATIONS', 'android.permission.RECEIVE_BOOT_COMPLETED',
           package_name + '.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'}
if args.ota:
    allowed |= {"android.permission.INTERNET", "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.ACCESS_NETWORK_STATE", "android.permission.WAKE_LOCK"}
actual = set(re.findall(r"uses-permission[^:]*: name='([^']+)'", badging))
if actual != allowed:
    sys.exit("Unexpected permission change: " + repr(actual ^ allowed))
tree = check_output([aapt, 'dump', 'xmltree', apk, 'AndroidManifest.xml'], text=True)
for prop in ('allowBackup', 'usesCleartextTraffic', 'fullBackupContent'):
    if not re.search(r'android:' + prop + r'\(.*?\)=\(type 0x12\)0x0\s', tree):
        sys.exit('Manifest must explicitly disable ' + prop)
for prop in (('debuggable', 'testOnly') if variant == 'release' else ('testOnly',)):
    if re.search(r'android:' + prop + r'\(.*?\)=\(type 0x12\)0xffffffff', tree):
        sys.exit('Unexpected manifest attribute ' + prop)
# Check each manifest component independently so an indirect export also stops distribution.
public = {}
component = re.compile(r'^\s*E: (activity-alias|activity|service|receiver|provider) .*?\n((?:[ \t]*A: .*?\n)+)', re.M)
for kind, attrs in component.findall(tree):
    match = re.search(r'android:name\(.*?\)="([^"]+)"', attrs)
    if not match or 'android:exported(' not in attrs:
        sys.exit('Review component with implicit visibility')
    if re.search(r'android:exported\(.*?\)=\(type 0x12\)0xffffffff', attrs):
        permission = re.search(r'android:permission\(.*?\)="([^"]+)"', attrs)
        public[(kind, match.group(1))] = permission.group(1) if permission else None
expected_public = {('activity', 'com.datazone.tooth.MainActivity'): None,
              ('receiver', 'androidx.profileinstaller.ProfileInstallReceiver'): 'android.permission.DUMP'}
if args.ota:
    expected_public['service', 'androidx.work.impl.background.systemjob.SystemJobService'] = 'android.permission.BIND_JOB_SERVICE'
if public != expected_public:
    sys.exit('Review exported manifest components')

# zipalign checks ZIP offsets. ELF program headers govern memory mapping on the device.
PT_LOAD, PT_GNU_STACK, PT_GNU_RELRO = 1, 0x6474E551, 0x6474E552
PF_X, PF_W = 1, 2
abis = {"armeabi-v7a": (1, 40), "arm64-v8a": (2, 183), "x86": (1, 3), "x86_64": (2, 62)}


def verify_library(path, data):
    abi = path.split("/")[1]
    if abi not in abis or data[:4] != b'\x7fELF' or data[5] != 1:
        sys.exit("Review native library format in " + path)
    if (data[4], struct.unpack_from("<H", data, 18)[0]) != abis[abi]:
        sys.exit("Unexpected native library architecture in " + path)
    is64 = data[4] == 2
    offset, = struct.unpack_from("<Q" if is64 else "<I", data, 32 if is64 else 28)
    size, count = struct.unpack_from("<HH", data, 54 if is64 else 42)
    kinds = set()
    for index in range(count):
        start = offset + index * size
        if is64:
            kind, flags, pos, addr, _, _, _, align = struct.unpack_from("<IIQQQQQQ", data, start)
        else:
            kind, pos, addr, _, _, _, flags, align = struct.unpack_from("<8I", data, start)
        kinds.add(kind)
        if kind == PT_GNU_STACK and flags & PF_X:
            sys.exit("Executable native stack in " + path)
        if kind == PT_LOAD:
            if flags & PF_W and flags & PF_X:
                sys.exit("Writable executable segment in " + path)
            if is64 and (align < 16384 or (pos - addr) % 16384):
                sys.exit("Native library is missing 16 KiB alignment in " + path)
    if not {PT_LOAD, PT_GNU_STACK, PT_GNU_RELRO}.issubset(kinds):
        sys.exit("Missing native load, stack or RELRO header in " + path)


with zipfile.ZipFile(apk) as package:
    native = [path for path in package.namelist() if path.startswith("lib/") and path.endswith(".so")]
    for abi in abis:
        if f"lib/{abi}/libsqlcipher.so" not in native:
            sys.exit("Missing SQLCipher for " + abi)
    for path in native:
        verify_library(path, package.read(path))
print(f"{variant} {name} ({code}) passed. {len(actual)} allowed permissions and "
      f"{len(native)} native libraries. No broad storage access." + (" OTA manifest verified." if args.ota else " No network access."))
