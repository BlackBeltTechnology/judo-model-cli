#!/usr/bin/env bash
# Reconstruction tools. usage:
#   recon.sh seed     <reference.model> <out.model>                 empty start model (root attributes only)
#   recon.sh describe <reference.model> [<scope-prefix>...]          readable element tree (default scope: whole model)
#   recon.sh compare  <reference.model> <rebuilt.model> [--scope p]... [--volatile f] [--limit N (0 = all)]
#                                                                    "score matched=.. missing=.. extra=.. changed=.. of=.." + diffs; exit 0 = identical
#   recon.sh plan     <reference.model> <current.model> [--scope p]...  next wave of CLI commands (JSON lines)
#   recon.sh adopt-ids <reference.model> <rebuilt.model> <out.model>   rebuilt model with the reference's xmi:ids (same path)
# Needs the standalone jar (mvn -q package -DskipTests). Tool classes compile on first use into target/recon-tools.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; REPO="$(cd "$HERE/../../.." && pwd)"
JAR=$(ls "$REPO"/target/judo-model-cli-*-standalone.jar 2>/dev/null | head -1)
[ -n "$JAR" ] || { echo "error no standalone jar; fix: mvn -q package -DskipTests" >&2; exit 2; }
OUT="$REPO/target/recon-tools"
if [ ! -f "$OUT/recon/CompareMain.class" ] || [ -n "$(find "$HERE/java" "$JAR" -newer "$OUT/recon/CompareMain.class" | head -1)" ]; then
  rm -rf "$OUT"; mkdir -p "$OUT"; javac -nowarn -d "$OUT" -cp "$JAR" "$HERE"/java/*.java
fi
cmd="${1:-}"; shift || true
case "$cmd" in
  seed) main=SeedMain ;;
  describe) main=DescribeMain; [ $# -eq 1 ] && set -- "$1" "/" ;;
  compare) main=CompareMain ;;
  plan) main=PlanMain ;;
  adopt-ids) main=AdoptIdsMain ;;
  *) sed -n '2,9p' "$0"; exit 2 ;;
esac
exec java -cp "$OUT:$JAR" "recon.$main" "$@" 2> >(grep -v -E 'SLF4J|^\s*$' >&2)
