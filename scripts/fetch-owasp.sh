#!/usr/bin/env bash
# Downloads the OWASP standards into the gitignored library folder, or updates them.
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=library/sources/owasp
mkdir -p "$ROOT"
for repo in masvs mastg www-project-mobile-top-10 API-Security; do
  if [ -d "$ROOT/$repo/.git" ]; then
    git -C "$ROOT/$repo" pull -q --ff-only
  else
    git clone -q --depth 1 "https://github.com/OWASP/$repo.git" "$ROOT/$repo"
  fi
  echo "$repo: $(git -C "$ROOT/$repo" rev-parse --short HEAD)"
done
date -I > "$ROOT/FETCHED_ON"
