#!/usr/bin/env bash
# Compile and run VarHandleExperiment.
#
#   ./run.sh                 plain run
#   ./run.sh jit             with -XX:+PrintCompilation, filtered to our classes + run lines
#   ./run.sh -Xint           any other args are passed to java as JVM flags
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="$ROOT/out/script"          # out/ is gitignored

javac -d "$OUT" "$ROOT"/src/varhandle/*.java

if [[ "${1:-}" == "jit" ]]; then
    shift
    java -XX:+PrintCompilation "$@" -cp "$OUT" varhandle.VarHandleExperiment \
        | grep -E 'varhandle|run='
else
    java "$@" -cp "$OUT" varhandle.VarHandleExperiment
fi
