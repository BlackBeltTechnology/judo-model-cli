#!/usr/bin/env bash
# Give one test runner its own copy of the demo model (never share a model between runners:
# one model = one daemon session = one writer). Copies ~/demo (source ESM + derived models)
# to ~/demo-runs/<name>/ and prints the MODEL_PATH to use.
# Usage: clone-demo.sh <name>          e.g. clone-demo.sh 400-queries, clone-demo.sh 1300-merge-a
#        clone-demo.sh --clean         stop the daemons of all copies and delete ~/demo-runs
set -euo pipefail
SRC=$HOME/demo
RUNS=$HOME/demo-runs
REPO=$(cd "$(dirname "$0")/../../../.." && pwd)
CLI_JAR="$REPO/target/judo-model-cli-1.1.0-SNAPSHOT-standalone.jar"
stop() { [ -f "$1/model/demo.model" ] && java -jar "$CLI_JAR" -m "$1/model/demo.model" server stop --force >/dev/null 2>&1 || true; }
if [ "${1:-}" = "--clean" ]; then
  for d in "$RUNS"/*/; do [ -d "$d" ] && stop "${d%/}"; done
  rm -rf "$RUNS"; echo "removed $RUNS"; exit 0
fi
NAME=${1:?usage: clone-demo.sh <name> | --clean}
[ -f "$SRC/model/demo.model" ] || { echo "error $SRC/model/demo.model missing; run prepare-demo-model.sh first"; exit 1; }
DST="$RUNS/$NAME"
stop "$DST"; rm -rf "$DST"; mkdir -p "$RUNS"
cp -cR "$SRC" "$DST" 2>/dev/null || cp -R "$SRC" "$DST"   # APFS clone when available
rm -f "$DST/.redact"
echo "$DST/model/demo.model"
