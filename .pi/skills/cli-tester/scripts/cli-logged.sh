#!/usr/bin/env bash
# Logged CLI call for the usability benchmark (reconstruction-test D13).
# usage: cli-logged.sh <calls.jsonl> <judo-cli args...>      e.g. cli-logged.sh run.calls.jsonl -m model.model create -t EntityType ...
# Runs `java -jar <standalone jar> <args...>`, passes stdout/stderr and the exit code through unchanged, and
# appends one JSON line {ts, args, exit, ms, out, err} (out/err heads, 2000 chars) to <calls.jsonl>.
# CLI_JAR overrides the jar. CLI_CALL_BUDGET=<n>: once <calls.jsonl> holds n calls, refuse (exit 3) without running.
set -uo pipefail
LOG="$1"; shift
if [ -n "${CLI_CALL_BUDGET:-}" ] && [ -f "$LOG" ] && [ "$(wc -l < "$LOG")" -ge "$CLI_CALL_BUDGET" ]; then
  echo "error call budget of $CLI_CALL_BUDGET CLI calls reached" >&2
  echo "fix stop now: run no more cli calls and give your final answer with status: budget" >&2
  exit 3
fi
REPO="$(cd "$(dirname "$0")/../../../.." && pwd)"
JAR="${CLI_JAR:-$(ls "$REPO"/target/judo-model-cli-*-standalone.jar 2>/dev/null | head -1)}"
[ -n "$JAR" ] || { echo "error no standalone jar; fix mvn -q package -DskipTests" >&2; exit 2; }
OUT=$(mktemp); ERR=$(mktemp)
START=$(python3 -c 'import time; print(int(time.time()*1000))')
java -jar "$JAR" "$@" >"$OUT" 2>"$ERR"
CODE=$?
END=$(python3 -c 'import time; print(int(time.time()*1000))')
cat "$OUT"; cat "$ERR" >&2
python3 - "$LOG" "$CODE" "$START" "$END" "$OUT" "$ERR" "$@" <<'EOF'
import json, sys, datetime
log, code, start, end, out, err, *args = sys.argv[1:]
rec = {"ts": datetime.datetime.fromtimestamp(int(start) / 1000).isoformat(timespec="seconds"),
       "args": args, "exit": int(code), "ms": int(end) - int(start),
       "out": open(out, errors="replace").read()[:2000], "err": open(err, errors="replace").read()[:2000]}
with open(log, "a") as f:
    f.write(json.dumps(rec, ensure_ascii=False) + "\n")
EOF
rm -f "$OUT" "$ERR"
exit $CODE
