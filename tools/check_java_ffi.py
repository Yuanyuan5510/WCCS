#!/usr/bin/env python3
"""Check that the Java FFM downcall table matches include/wccs.h.

ABI 1 is append-only, so the JVM binding must expose exactly the core
exports (minus the two deliberately hidden RNG-injection entry points).
CI runs this on every push; a new C export without a matching downcall
fails the build instead of silently drifting.

SPDX-License-Identifier: Apache-2.0
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
HDR = ROOT / "include" / "wccs.h"
FFI = (ROOT / "bindings" / "java" / "src" / "main" / "java"
       / "io" / "github" / "yuanyuan5510" / "wccs" / "WccsFfi.java")

# work1.md section 5.1: the JVM must never own the RNG. wccs_new (by-value
# wccs_rng_t) and the PCG helpers are intentionally not exposed.
EXCLUDED = {"wccs_new", "wccs_pcg64_init", "wccs_pcg64_next"}

DECL = re.compile(
    r"WCCS_API\s+(?P<ret>[\w ]+\s*\**)\s+(?P<name>wccs_[a-z0-9_]+)\s*"
    r"\((?P<args>[^;]*?)\)\s*;", re.S)
DOWNCALL = re.compile(
    r'downcall\(\s*"(?P<name>wccs_[a-z0-9_]+)"\s*,\s*'
    r"FunctionDescriptor\.(?P<kind>of|ofVoid)\((?P<body>.*?)\)\s*\);", re.S)
LAYOUT = re.compile(r"ValueLayout\.(\w+)")

RET_LAYOUT = {
    "void": None,
    "int32_t": "JAVA_INT",
    "uint64_t": "JAVA_LONG",
}


def strip_comments(s: str) -> str:
    s = re.sub(r"/\*.*?\*/", " ", s, flags=re.S)
    s = re.sub(r"//[^\n]*", " ", s)
    return s


def header_exports() -> dict[str, tuple[str | None, int]]:
    text = strip_comments(HDR.read_text(encoding="utf-8"))
    out: dict[str, tuple[str | None, int]] = {}
    for m in DECL.finditer(text):
        name, ret, args = m.group("name"), m.group("ret"), m.group("args")
        if name in EXCLUDED:
            continue
        r = ret.replace(" ", "")
        if "*" in r:
            layout = "ADDRESS"
        else:
            layout = RET_LAYOUT.get(r)
            if layout is None and r != "void":
                raise SystemExit(f"unmapped C return type for {name}: {ret!r}")
        params = [p.strip() for p in args.split(",") if p.strip()]
        if params == ["void"]:          # C's explicit no-argument spelling
            params = []
        out[name] = (layout, len(params))
    return out


def ffi_table() -> dict[str, tuple[str, str | None, int]]:
    text = FFI.read_text(encoding="utf-8")
    out: dict[str, tuple[str, str | None, int]] = {}
    for m in DOWNCALL.finditer(text):
        body = m.group("body")
        layouts = LAYOUT.findall(body)
        first = layouts[0] if layouts else None
        out[m.group("name")] = (m.group("kind"), first, len(layouts))
    return out


def main() -> int:
    expected = header_exports()
    actual = ffi_table()
    errors: list[str] = []

    missing = sorted(set(expected) - set(actual))
    extra = sorted(set(actual) - set(expected))
    if missing:
        errors.append(f"missing downcall(s): {', '.join(missing)}")
    if extra:
        errors.append(f"unexpected downcall(s): {', '.join(extra)}")

    for name in sorted(set(expected) & set(actual)):
        layout, nparams = expected[name]
        kind, first, nlayouts = actual[name]
        if layout is None:
            if kind != "ofVoid" or nlayouts != nparams:
                errors.append(f"{name}: expected ofVoid with {nparams} arg layouts")
        else:
            if kind != "of" or first != layout or nlayouts != 1 + nparams:
                errors.append(
                    f"{name}: expected of({layout} + {nparams} args), "
                    f"got {kind}({first}, {nlayouts} layouts)")

    if errors:
        for e in errors:
            print("FAIL " + e, file=sys.stderr)
        print("Run tools/jextract_java.sh / update WccsFfi.java, then retry.",
              file=sys.stderr)
        return 1

    print(f"Java FFM table OK: {len(expected)} exports match include/wccs.h "
          f"(hidden: {', '.join(sorted(EXCLUDED))})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
