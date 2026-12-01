#!/usr/bin/env bash
# Compile and run VarHandleExperiment.
#
#   ./run.sh [variant] [threads] [n]           variant: plain | sync | atomic | atomic-own | atomic-own-pad   (default: atomic 5 1000000)
#   ./run.sh jit [variant] [threads]           adds -XX:+PrintCompilation, filtered to our classes + run lines
#   JAVA_OPTS="-Xint" ./run.sh sync 5          JVM flags go in JAVA_OPTS, program args go after the script
#   TIMER="/usr/bin/time -v" ./run.sh sync 5   wraps ONLY the java process, so javac is not measured
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/out"          # out/ is gitignored

javac -d "$OUT" "$ROOT"/src/varhandle/*.java

# TIMER and JAVA_OPTS are left unquoted on purpose: "-Xint -Xmx1g" must split into separate flags.
# shellcheck disable=SC2086
if [[ "${1:-}" == "jit" ]]; then
    shift
    ${TIMER:-} java -XX:+PrintCompilation ${JAVA_OPTS:-} -cp "$OUT" varhandle.VarHandleExperiment "$@" \
        | grep -E 'varhandle|run=|variant='
else
    ${TIMER:-} java ${JAVA_OPTS:-} -cp "$OUT" varhandle.VarHandleExperiment "$@"
fi
