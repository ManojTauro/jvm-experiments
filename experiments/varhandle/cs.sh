#!/usr/bin/env bash
# Context-switch experiment: does a contended lock make threads sleep (park)?
# Runs each case REPS times under GNU time and prints only the context-switch counts.
#
#   ./cs.sh              cases below, 3 reps each
#   REPS=5 ./cs.sh
#   JAVA_OPTS="-Xint" ./cs.sh   JVM flags still pass through to run.sh
set -euo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
REPS="${REPS:-3}"
TIME_BIN="${TIME_BIN:-/usr/bin/time}"   # GNU time; the shell's built-in `time` has no -v

[[ -x "$TIME_BIN" ]] || { echo "GNU time not found at $TIME_BIN: sudo apt install time" >&2; exit 1; }

# "variant threads". atomic 1 is the noise floor: JVM background threads (JIT, GC) switch too.
CASES=("atomic 1" "atomic 5" "sync 5")

printf "%-10s %-4s %12s %14s\n" case rep voluntary involuntary
for c in "${CASES[@]}"; do
    for ((r = 1; r <= REPS; r++)); do
        # GNU time reports on stderr: capture stderr, discard the harness's stdout.
        # $c is unquoted on purpose so "sync 5" splits into two program arguments.
        # shellcheck disable=SC2086
        out=$(TIMER="$TIME_BIN -v" "$DIR/run.sh" $c 2>&1 >/dev/null)
        vol=$(awk -F': ' '/Voluntary context switches/ {print $2}' <<<"$out")
        inv=$(awk -F': ' '/Involuntary context switches/ {print $2}' <<<"$out")
        printf "%-10s %-4s %12s %14s\n" "$c" "$r" "$vol" "$inv"
    done
done
