#!/usr/bin/env bash
# Loads a set of sources into the knowledge base, then exits. Safe to run again.
# Usage: scripts/ingest.sh owasp | fetch-web | web | pdf | cwe | check-mapping | notes
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/db.sh up
exec mvn -q spring-boot:run -Dspring-boot.run.arguments="--ingest=${1:?what to ingest} --spring.main.web-application-type=none"
