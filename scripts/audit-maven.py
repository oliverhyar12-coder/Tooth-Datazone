#!/usr/bin/env python3
"""Offline candidate review of resolved modules against an OSV Maven ecosystem dump."""
import collections
import hashlib
import json
from pathlib import Path
import sys
import zipfile

if len(sys.argv) not in (2, 3):
    sys.exit("Usage: python3 scripts/audit-maven.py PATH_TO_OSV_MAVEN_ZIP [INVENTORY_FILE]")
path = Path(sys.argv[1])
inventory = Path(__file__).resolve().parents[1] / "app/build/reports/release-maven.txt"
if len(sys.argv) == 3:
    inventory = Path(sys.argv[2])
components = collections.defaultdict(set)
for line in inventory.read_text().splitlines():
    name, version = line.rsplit(":", 1)
    components[name].add(version)
if not components:
    sys.exit("Empty inventory")
matches = collections.defaultdict(list)
explicit = set()
with zipfile.ZipFile(path) as corpus:
    if len(corpus.namelist()) < 1000:
        sys.exit("Incomplete Maven corpus")
    for file in corpus.namelist():
        if not file.endswith(".json"):
            continue
        advisory = json.loads(corpus.read(file))
        if advisory.get("withdrawn"):
            continue
        for affected in advisory.get("affected", []):
            module = affected.get("package", {})
            name = module.get("name")
            if module.get("ecosystem") != "Maven" or name not in components:
                continue
            for version in components[name]:
                key = (name, version, advisory["id"])
                matches[key].extend(affected.get("ranges", []))
                if version in affected.get("versions", []):
                    explicit.add(key)
print("OSV Maven SHA-256", hashlib.sha256(path.read_bytes()).hexdigest())
print(sum(map(len, components.values())), "resolved coordinates,", len(matches), "advisory/package pairs to review")
for key, ranges in sorted(matches.items()):
    print(*key, "explicit version match" if key in explicit else "review ranges", json.dumps(ranges))
if explicit:
    sys.exit("An installed version is explicitly listed. Review the advisory.")
print("Review all ranges manually, including advisories that omit explicit version lists.")
print("This check covers only the supplied Maven coordinates, excluding native code inside AARs.")
