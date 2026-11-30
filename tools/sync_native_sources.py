#!/usr/bin/env python3
"""Keep every vendored copy of the C core byte-identical to the source of truth.

The repository has ONE algorithm implementation: src/wccs.c + include/wccs.h.
Rust, Android, Apple and Flutter all vendor those two files so their packages
are self-contained. CI runs `python tools/sync_native_sources.py --check` and
fails on drift; run without --check to refresh the copies.

SPDX-License-Identifier: Apache-2.0
"""
from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

# bindings/rust/vendor/ is intentionally absent: it is git-ignored and
# materialised by the release `package` job (a published crate must be
# self-contained). Everything listed here is committed, so CI can verify it.
PAIRS: list[tuple[str, str]] = [
    ("include/wccs.h", "bindings/android/src/main/cpp/vendor/include/wccs.h"),
    ("src/wccs.c",     "bindings/android/src/main/cpp/vendor/src/wccs.c"),
    ("include/wccs.h", "bindings/apple/Sources/WccsC/include/wccs.h"),
    ("src/wccs.c",     "bindings/apple/Sources/WccsC/wccs.c"),
    ("include/wccs.h", "bindings/flutter/src/wccs.h"),
    ("src/wccs.c",     "bindings/flutter/src/wccs.c"),
    # CocoaPods compile source for the Flutter plugin (pod paths are relative
    # to ios/, and podspecs should not reach outside their own directory).
    ("include/wccs.h", "bindings/flutter/ios/Classes/wccs.h"),
    ("src/wccs.c",     "bindings/flutter/ios/Classes/wccs.c"),
]


def main() -> int:
    check = "--check" in sys.argv[1:]
    drift: list[str] = []

    for src_rel, dst_rel in PAIRS:
        src = ROOT / src_rel
        dst = ROOT / dst_rel
        data = src.read_bytes()
        if not dst.exists() or dst.read_bytes() != data:
            drift.append(dst_rel)
            if not check:
                dst.parent.mkdir(parents=True, exist_ok=True)
                dst.write_bytes(data)

    if drift:
        if check:
            for d in drift:
                print(f"STALE {d}", file=sys.stderr)
            print("Run: python tools/sync_native_sources.py", file=sys.stderr)
            return 1
        for d in drift:
            print(f"updated {d}")

    print(f"vendored C core: {len(PAIRS)} files "
          f"{'in sync' if not drift else 'refreshed'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
