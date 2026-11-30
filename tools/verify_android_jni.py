#!/usr/bin/env python3
"""Build the Android JNI bridge for the HOST JVM and verify the fixed vector.

The same Wccs.java, WccsException.java and wccs_jni.c that ship in the Prefab
AAR are compiled here against the host JDK's jni.h instead of the Android NDK.
That proves the JNI layer is a thin, L2-reproducible bridge without needing an
emulator; ABI packaging and 16 KB page alignment are checked separately in CI.

Requirements: a JDK (JAVA_HOME or `javac` on PATH) and a C99 compiler.

SPDX-License-Identifier: Apache-2.0
"""
from __future__ import annotations

import os
import platform
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
A = ROOT / "bindings" / "android"
CPP = A / "src" / "main" / "cpp"
JAVA_MAIN = A / "src" / "main" / "java" / "io" / "github" / "yuanyuan5510" / "wccs"
JAVA_TEST = A / "src" / "test" / "java" / "io" / "github" / "yuanyuan5510" / "wccs"
EXPECTED = "30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68"

SYSTEM_INCLUDE = {"Windows": "win32", "Linux": "linux", "Darwin": "darwin"}
# System.loadLibrary("wccs") -> wccs.dll on Windows, libwccs.so elsewhere.
LIB_NAME = {"Windows": "wccs.dll", "Linux": "libwccs.so",
            "Darwin": "libwccs.dylib"}


def java_home() -> Path:
    jh = os.environ.get("JAVA_HOME")
    if jh:
        return Path(jh)
    javac = shutil.which("javac")
    if javac:
        return Path(javac).resolve().parent.parent
    raise SystemExit("JAVA_HOME is not set and javac was not found on PATH")


def compiler() -> str:
    for name in ("gcc", "clang", "cc"):
        found = shutil.which(name)
        if found:
            return found
    raise SystemExit("no C99 compiler found (gcc / clang / cc)")


def run(cmd: list[str], *, cwd: Path | None = None) -> str:
    print("+", " ".join(str(x) for x in cmd), flush=True)
    p = subprocess.run([str(x) for x in cmd], cwd=str(cwd) if cwd else None,
                       capture_output=True, text=True)
    if p.stdout:
        print(p.stdout.rstrip())
    if p.returncode != 0:
        print(p.stderr.rstrip(), file=sys.stderr)
        raise SystemExit(f"command failed (exit {p.returncode})")
    return p.stdout


def main() -> int:
    system = platform.system()
    if system not in SYSTEM_INCLUDE:
        raise SystemExit(f"unsupported host: {system}")

    jh = java_home()
    cc = compiler()
    javac = jh / "bin" / ("javac.exe" if system == "Windows" else "javac")
    java = jh / "bin" / ("java.exe" if system == "Windows" else "java")
    for exe in (javac, java):
        if not exe.exists():
            raise SystemExit(f"missing JDK tool: {exe}")

    with tempfile.TemporaryDirectory(prefix="wccs-jni-") as tmp:
        work = Path(tmp)
        lib = work / LIB_NAME[system]
        classes = work / "classes"
        classes.mkdir()

        cmd = [
            cc, "-O2", "-std=c99", "-Wall", "-Wextra", "-fPIC", "-shared",
            "-DWCCS_BUILD_DLL",
            f"-I{CPP / 'vendor' / 'include'}",
            f"-I{jh / 'include'}",
            f"-I{jh / 'include' / SYSTEM_INCLUDE[system]}",
            str(CPP / "vendor" / "src" / "wccs.c"),
            str(CPP / "wccs_jni.c"),
            "-o", str(lib),
        ]
        if system == "Windows":
            cmd.append("-static-libgcc")
        run(cmd)

        sources = sorted(JAVA_MAIN.glob("*.java")) + sorted(JAVA_TEST.glob("*.java"))
        run([str(javac), "-d", str(classes)] + [str(s) for s in sources])

        out = run([str(java), f"-Djava.library.path={work}",
                   "-cp", str(classes),
                   "io.github.yuanyuan5510.wccs.VectorMain"])

        if EXPECTED not in out or "ANDROID_JNI_VECTOR_OK" not in out:
            print("ERROR: host JNI verification did not produce the pinned digest",
                  file=sys.stderr)
            return 1

    print("Android JNI bridge OK: fixed vector matches the C reference (L2)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
