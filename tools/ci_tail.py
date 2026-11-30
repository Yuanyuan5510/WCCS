#!/usr/bin/env python3
"""Re-emit the tail of a CI log as a GitHub Actions error annotation.

Public-repo job logs need authentication to download, but annotations do not.
This lets a failing step surface its own diagnostics through the API.

Usage: python3 tools/ci_tail.py <logfile> [lines=60]

SPDX-License-Identifier: Apache-2.0
"""
from __future__ import annotations

import pathlib
import sys

LIMIT = 60000  # annotation messages are capped at 65535 characters


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: ci_tail.py <logfile> [lines]", file=sys.stderr)
        return 2
    path = pathlib.Path(sys.argv[1])
    count = int(sys.argv[2]) if len(sys.argv) > 2 else 60
    if not path.exists():
        print(f"::error::log file not found: {path}")
        return 0

    lines = path.read_text(errors="replace").splitlines()[-count:]
    escaped = (line.replace("%", "%25").replace("\r", "") for line in lines)
    print("::error::" + "%0A".join(escaped)[:LIMIT])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
