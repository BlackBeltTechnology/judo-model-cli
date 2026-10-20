#!/usr/bin/env bash
# Build the anonymized "demo" test model from a real JUDO project.
# Copies <project>/model/<name>.model and its derived models, renames every
# occurrence of <name> (any case) to demo/Demo/DEMO in file names and contents.
# Usage: prepare-demo-model.sh <project-dir> [target-dir=~/demo]
set -euo pipefail
SRC=${1:?usage: prepare-demo-model.sh <project-dir> [target-dir]}
DST=${2:-$HOME/demo}
SRC=$(cd "$SRC" && pwd)
MODEL=$(ls "$SRC"/model/*.model | head -1)
NAME=$(basename "$MODEL" .model)
GEN="$SRC/application/model/target/generated-resources/model"
[ -d "$GEN" ] || { echo "error derived models missing: $GEN (build the project first)"; exit 1; }
if ls "$DST"/model/.demo.dirty* >/dev/null 2>&1; then
  echo "error unsaved CLI edits in $DST/model; run: discard --force"; exit 1
fi
LOWER=$(echo "$NAME" | tr '[:upper:]' '[:lower:]')
CAP="$(echo "${LOWER:0:1}" | tr '[:lower:]' '[:upper:]')${LOWER:1}"
UPPER=$(echo "$NAME" | tr '[:lower:]' '[:upper:]')
rm -rf "$DST"
mkdir -p "$DST/model" "$DST/application/model/target/generated-resources/model"
anon() { sed -e "s/$LOWER/demo/g" -e "s/$CAP/Demo/g" -e "s/$UPPER/DEMO/g" "$1" > "$2"; }
anon "$MODEL" "$DST/model/demo.model"
for f in "$GEN"/*.model; do
  b=$(basename "$f"); anon "$f" "$DST/application/model/target/generated-resources/model/${b/$NAME/demo}"
done
# designer .aird files at the project root (model links become model/demo.model) for merge --aird tests
AIRDS=0
for f in "$SRC"/*.aird; do
  [ -f "$f" ] || continue
  b=$(basename "$f"); anon "$f" "$DST/${b/$NAME/demo}"; AIRDS=$((AIRDS + 1))
done
echo "$LOWER" > "$DST/.redact"   # names publish-results.sh must never let through
echo "created $DST/model/demo.model (from $NAME, $(ls "$DST"/application/model/target/generated-resources/model | wc -l | tr -d ' ') derived models, $AIRDS .aird)"
