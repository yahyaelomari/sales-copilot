#!/usr/bin/env bash
# Starts the database if needed, then the app on http://127.0.0.1:8090
set -euo pipefail
cd "$(dirname "$0")"
scripts/db.sh up
exec mvn -q spring-boot:run
