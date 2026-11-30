#!/usr/bin/env python3
"""Re-emit the useful part of a CI log as a GitHub Actions error annotation.

Public-repo job logs need authentication to download, but annotations do not,
so a failing step can surface its own diagnostics through the API.

Usage:
  python3 tools/ci_tail.py <logfile> [lines=60]
  python3 tools/ci_tail.py <logfile> --marker "What went wrong:"

The --marker form prints the last block that starts at the marker and stops at
"* Try:" / "BUILD FAILED", which is where Gradle puts the actual cause instead
of the stack trace.

SPDX-License-Identifier: Apache-2.0
"""
from __future__ import annotations

import pathlib
import sys

LIMIT = 60000  # annotation messages are capped at 65535 characters
STOP_PREFIXES = ("* Try:", "BUILD FAILED", "BUILD SUCCESSFUL")


def escape(lines: list[str]) -> str:
    return "%0A".join(line.replace("%", "%25").replace("\r", "")
                      for line in lines)


def tail_lines(path: pathlib.Path, body: str, count: int) -> list[str]:
    return body.splitlines()[-count:]


def marker_block(body: str, marker: str) -> list[str]:
    pos = body.rfind(marker)
    if pos < 0:
        return body.splitlines()[-120:]
    out: list[str] = []
    for line in body[pos:].splitlines():
        out.append(line)
        if len(out) > 1 and line.startswith(STOP_PREFIXES):
            break
        if len(out) >= 150:
            break
    return out


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: ci_tail.py <logfile> [lines] | [--marker TEXT]",
              file=sys.stderr)
        return 2

    path = pathlib.Path(sys.argv[1])
    if not path.exists():
        print(f"::error::log file not found: {path}")
        return 0

    body = path.read_text(errors="replace")
    if "--marker" in sys.argv:
        marker = sys.argv[sys.argv.index("--marker") + 1]
        lines = marker_block(body, marker)
    else:
        count = int(sys.argv[2]) if len(sys.argv) > 2 and not sys.argv[2].startswith("-") else 60
        lines = tail_lines(path, body, count)

    print("::error::" + escape(lines)[:LIMIT])
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
