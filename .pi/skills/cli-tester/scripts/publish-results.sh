#!/usr/bin/env bash
# Publish a finished test report as <repo>/TEST-RESULTS.md (overwrites the previous one).
# Refuses a report that still names the real model (see ~/demo/.redact).
# Usage: publish-results.sh <report.md>
set -euo pipefail
NEW=${1:?usage: publish-results.sh <report.md>}
SKILL=$(cd "$(dirname "$0")/.." && pwd)
ROOT=$(cd "$SKILL/../../.." && pwd)
for n in $(cat "$HOME/demo/.redact" 2>/dev/null); do
  if grep -qi "$n" "$NEW"; then echo "error report names the real model '$n'; anonymize to demo"; exit 1; fi
done
cp "$NEW" "$ROOT/TEST-RESULTS.md"; echo "published $ROOT/TEST-RESULTS.md"
