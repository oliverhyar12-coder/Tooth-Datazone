#!/usr/bin/env python3
"""Build update metadata for the signed stable APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("tag")
parser.add_argument("apk", type=Path)
parser.add_argument("notes", type=Path)
args = parser.parse_args()
version = dict(line.split("=", 1) for line in Path("version.properties").read_text().splitlines() if "=" in line)
name, code = version["versionName"], int(version["versionCode"])
component = r"(?:0|[1-9][0-9]{0,5})"
if not re.fullmatch(rf"{component}\.{component}\.{component}", name):
    parser.error("A stable release requires major.minor.patch")
if args.tag != f"v{name}" or not 0 < code <= 2_100_000_000:
    parser.error("Tag or version code does not match version.properties")
if args.apk.name != f"tooth-data-zone-{name}.apk":
    parser.error("Unexpected release asset name")
size = args.apk.stat().st_size
if not 0 < size <= 200 * 1024 * 1024:
    parser.error("Invalid APK size")
with args.apk.open("rb") as source:
    digest = hashlib.file_digest(source, "sha256").hexdigest()
notes = args.notes.read_text(encoding="utf-8")
notes = "".join(c for c in notes if c in "\n\r\t" or ord(c) >= 32 and not 127 <= ord(c) <= 159)
metadata = {
    "schema": 1, "channel": "stable", "versionCode": code, "versionName": name,
    "packageName": "com.datazone.tooth", "size": size, "sha256": digest,
    "changelog": notes.encode("utf-16-le")[:8000].decode("utf-16-le", errors="ignore").strip(),
}
args.apk.with_name("tdz-update.json").write_text(json.dumps(metadata, ensure_ascii=False) + "\n", encoding="utf-8")
args.apk.with_name("SHA256SUMS.txt").write_text(f"{digest}  {args.apk.name}\n", encoding="utf-8")
