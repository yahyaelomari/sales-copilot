#!/usr/bin/env bash
# Downloads the public regulatory texts into the gitignored library folder.
# PCI DSS needs a free registration, so it is downloaded by hand: library/PCI-DSS-v4_0_1.pdf
set -euo pipefail
cd "$(dirname "$0")/.."
ROOT=library/sources/compliance
mkdir -p "$ROOT"
get() {
  curl -fsSL -m 120 -A 'presales-copilot-local/0.1 (personal study tool)' -o "$ROOT/$1" "$2"
  echo "$1: $(pdfinfo "$ROOT/$1" | awk '/^Pages/{print $2}') pages"
}
get law-09-08.pdf 'https://adala.justice.gov.ma/api/uploads/2024/04/30/Protection%20des%20personnes%20physiques-1714464099884.pdf'
get law-05-20.pdf 'https://adala.justice.gov.ma/api/uploads/2024/03/20/La%20cybers%C3%A9curit%C3%A9-1710937403606.pdf'
get dnssi.pdf 'https://www.dgssi.gov.ma/sites/default/files/publications/pdf/2023-02/directive_nationale_de_la_securite_si_vf_12012023-3.pdf'
date -I > "$ROOT/FETCHED_ON"
