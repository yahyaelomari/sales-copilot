#!/usr/bin/env bash
# Downloads the MITRE CWE catalogue into the gitignored library folder.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=library/sources/cwe
mkdir -p "$ROOT"
curl -fsSL -m 180 -A 'presales-copilot-local/0.1 (personal study tool)' -o "$ROOT/cwec.xml.zip" https://cwe.mitre.org/data/xml/cwec_latest.xml.zip
unzip -o -q "$ROOT/cwec.xml.zip" -d "$ROOT"
rm "$ROOT/cwec.xml.zip"
mv -f "$ROOT"/cwec_v*.xml "$ROOT/cwec.xml"
date -I > "$ROOT/FETCHED_ON"
ls -la "$ROOT/cwec.xml"
