#!/usr/bin/env bash
# Official jextract route for the Java FFM binding (work1.md section 2.2).
#
# WCCS keeps a checked-in generated-style snapshot (WccsFfi.java) so that a
# plain JDK 22 + Maven is enough to build and test. This script is the
# authoritative generator: re-run it whenever include/wccs.h gains an export
# (ABI 1 is append-only), then reconcile WccsFfi.java and run
# `python tools/check_java_ffi.py`.
#
# Usage: JEXTRACT=/path/to/jextract bash tools/jextract_java.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JEXTRACT="${JEXTRACT:-jextract}"
OUT="$ROOT/bindings/java/src/main/java"

command -v "$JEXTRACT" >/dev/null 2>&1 || {
  echo "jextract not found; set JEXTRACT to the JDK 22 jextract binary" >&2
  exit 1
}

"$JEXTRACT" --source --output "$OUT" \
  -t wccs.ffi \
  -l wccs \
  "$ROOT/include/wccs.h"

echo "generated wccs.ffi.* under $OUT"
