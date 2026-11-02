#!/usr/bin/env bash
# Builds the whole knowledge base from public sources, plus anything in library/books.yaml.
# The first run takes about 40 minutes, mostly the polite web fetch and the embeddings.
# Running it again only does what changed. PCI DSS needs a free download by hand first:
# https://www.pcisecuritystandards.org/document_library/ -> library/PCI-DSS-v4_0_1.pdf
set -euo pipefail
cd "$(dirname "$0")/.."
scripts/fetch-owasp.sh
scripts/fetch-compliance.sh
scripts/fetch-cwe.sh
scripts/ingest.sh fetch-web
for step in owasp web pdf cwe notes check-mapping; do
  echo "== $step"
  scripts/ingest.sh "$step"
done
