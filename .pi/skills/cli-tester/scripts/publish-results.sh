#!/usr/bin/env bash
# Publish a finished test report as .pi/skills/cli-tester/results/latest.md (overwrites it).
# Only the latest report is kept; never write test results to the repo root.
# Refuses a report that still names the real model (see ~/demo/.redact).
# Usage: publish-results.sh <report.md> [<name>]   name defaults to latest (usability benchmark: usability-latest)
set -euo pipefail
NEW=${1:?usage: publish-results.sh <report.md> [<name>]}
SKILL=$(cd "$(dirname "$0")/.." && pwd)
LATEST="$SKILL/results/${2:-latest}.md"
for n in $(cat "$HOME/demo/.redact" 2>/dev/null); do
  if grep -qi "$n" "$NEW"; then echo "error report names the real model '$n'; anonymize to demo"; exit 1; fi
done
mkdir -p "$SKILL/results"
[ "$(cd "$(dirname "$NEW")" && pwd)/$(basename "$NEW")" = "$LATEST" ] || cp "$NEW" "$LATEST"
echo "published $LATEST"
