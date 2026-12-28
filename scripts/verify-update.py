#!/usr/bin/env python3
"""Check a downloaded APK against the trusted APK used for an existing install."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import subprocess


def package(apk, tools):
    manifest = subprocess.check_output([tools / "aapt", "dump", "badging", apk], text=True)
    identity = re.match(r"package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'", manifest)
    if identity is None:
        raise ValueError("Could not read APK package and version.")
    name, code, version = identity.groups()
    if name not in {"com.datazone.tooth", "com.datazone.tooth.debug", "com.datazone.tooth.evaluation"}:
        raise ValueError("APK package is outside Tooth Data Zone.")
    return name, int(code), version


def signer(apk, tools):
    proof = subprocess.check_output(
        [tools / "apksigner", "verify", "--verbose", "--print-certs", apk], text=True
    )
    certificates = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", proof, re.M)
    if len(certificates) != 1 or "Number of signers: 1" not in proof.splitlines():
        raise ValueError("Expected one APK signer.")
    if not re.search(r"^Verified using v[23] .*: true$", proof, re.M):
        raise ValueError("APK must verify with signing scheme v2 or v3.")
    return certificates[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path, help="Trusted APK used for the installed version")
    parser.add_argument("candidate", type=Path, help="APK extracted from the intended update archive")
    parser.add_argument("sha256", help="Trusted SHA-256 of the extracted candidate APK")
    args = parser.parse_args()
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools" / "35.0.0"
    expected = args.sha256.lower()
    if not re.fullmatch(r"[0-9a-f]{64}", expected):
        raise ValueError("Provide the independently obtained SHA-256 of the candidate APK.")
    with args.candidate.open("rb") as apk:
        digest = hashlib.file_digest(apk, "sha256").hexdigest()
    if digest != expected:
        raise ValueError("Update SHA-256 does not match.")
    old_pkg, old_code, _ = package(args.original, tools)
    new_pkg, new_code, new_version = package(args.candidate, tools)
    if new_pkg != old_pkg:
        raise ValueError("Package differs. This cannot update the current installation.")
    if new_code <= old_code:
        raise ValueError("The candidate must have a higher Android version code.")
    if signer(args.original, tools) != signer(args.candidate, tools):
        raise ValueError("Signing certificate differs. Preserve the current installation.")
    print(f"Verified {new_pkg} {new_version} ({new_code}) against version code {old_code}.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, KeyError, subprocess.CalledProcessError, ValueError) as error:
        raise SystemExit(f"Update verification failed. {error}")
