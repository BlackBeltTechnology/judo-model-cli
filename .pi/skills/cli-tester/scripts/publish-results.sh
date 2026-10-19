#!/usr/bin/env bash
# Publish a finished test report as <repo>/TEST-RESULTS.md (the latest run).
# The previous TEST-RESULTS.md is moved to results/archive/<date>-test-results.md.
# Refuses a report that still names the real model (see ~/demo/.redact).
# Usage: publish-results.sh <report.md>
set -euo pipefail
NEW=${1:?usage: publish-results.sh <report.md>}
SKILL=$(cd "$(dirname "$0")/.." && pwd)
ROOT=$(cd "$SKILL/../../.." && pwd)
ARCHIVE="$SKILL/results/archive"
LATEST="$ROOT/TEST-RESULTS.md"
for n in $(cat "$HOME/demo/.redact" 2>/dev/null); do
  if grep -qi "$n" "$NEW"; then echo "error report names the real model '$n'; anonymize to demo"; exit 1; fi
done
mkdir -p "$ARCHIVE"
if [ -f "$LATEST" ]; then
  d=$(grep -m1 -oE '[0-9]{4}-[0-9]{2}-[0-9]{2}' "$LATEST" || date -r "$LATEST" +%F)
  t="$ARCHIVE/$d-test-results.md"; i=2
  while [ -e "$t" ]; do t="$ARCHIVE/$d-test-results-$i.md"; i=$((i+1)); done
  mv "$LATEST" "$t"; echo "archived $t"
fi
cp "$NEW" "$LATEST"; echo "published $LATEST"
