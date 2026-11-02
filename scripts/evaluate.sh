#!/usr/bin/env bash
# Scores the assistant on the test set. Retrieval only is free. "answers" also calls the real model.
# Usage: scripts/evaluate.sh [answers]
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/db.sh up >/dev/null
exec mvn -q spring-boot:run -Dspring-boot.run.arguments="--evaluate=${1:-retrieval} --spring.main.web-application-type=none --logging.level.root=WARN --spring.main.banner-mode=off"
