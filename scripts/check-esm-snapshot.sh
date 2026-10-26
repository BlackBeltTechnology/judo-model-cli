#!/usr/bin/env bash
# Fails when the judo-meta-esm snapshot jar in the local Maven repository differs from the one
# recorded in scripts/esm-snapshot.sha256 (change esm-authoring-api-migration, D10).
# usage: scripts/check-esm-snapshot.sh   (M2_REPO overrides ~/.m2/repository)
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
repo="${M2_REPO:-$HOME/.m2/repository}"
status=0
while read -r sum path; do
  [[ -z "$sum" || "$sum" == \#* ]] && continue
  if [[ ! -f "$repo/$path" ]]; then
    echo "error esm snapshot missing: $repo/$path"; status=1; continue
  fi
  actual="$(shasum -a 256 "$repo/$path" | cut -d' ' -f1)"
  if [[ "$actual" != "$sum" ]]; then
    echo "error esm snapshot changed: $path"
    echo "  recorded $sum"
    echo "  actual   $actual"
    echo "fix confirm the new judo-meta-esm build with its commit, then update scripts/esm-snapshot.sha256"
    status=1
  fi
done < "$here/esm-snapshot.sha256"
[[ $status -eq 0 ]] && echo "esm snapshot ok"
exit $status
