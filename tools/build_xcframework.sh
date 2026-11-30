#!/usr/bin/env bash
# Build the Apple distribution artefacts for WCCS.
#
#   dist/apple/WccsC.xcframework          device arm64 + simulator arm64/x86_64
#   dist/apple/WccsC.xcframework.zip      SPM .binaryTarget payload
#   dist/apple/spm/Package.swift          filled URL + SHA-256 checksum
#   dist/apple/spm/Sources/Wccs/Wccs.swift
#   dist/apple/Wccs-pod.zip               CocoaPods :http source payload
#
# The C core is a pure C99 static library, so each slice is compiled with
# clang and archived; that is the exact equivalent of an xcodebuild archive
# with MACH_O_TYPE=staticlib (work1.md section 3.2). No Xcode project is
# needed, and a static archive avoids dylib signing / embedding entirely.
#
# Requires macOS with Xcode command line tools.
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APPLE="$ROOT/bindings/apple"
DIST="$ROOT/dist/apple"
SRC="$APPLE/Sources/WccsC/wccs.c"
INC="$APPLE/Sources/WccsC/include"
VERSION="$(tr -d '[:space:]' < "$ROOT/VERSION")"
MIN_IOS="13.0"

command -v xcrun >/dev/null 2>&1 || { echo "xcrun not found (macOS only)" >&2; exit 1; }

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
mkdir -p "$DIST" "$WORK/device" "$WORK/sim" "$WORK/sim-arm64" "$WORK/sim-x86_64"

compile() { # <sdk> <target-triple> <object>
  local sdk="$1" triple="$2" obj="$3" sysroot
  sysroot="$(xcrun --sdk "$sdk" --show-sdk-path)"
  xcrun --sdk "$sdk" clang -O2 -std=c99 -Wall -Wextra \
        -isysroot "$sysroot" -target "$triple" \
        -I"$INC" -c "$SRC" -o "$obj"
}

echo "== compiling slices =="
compile iphoneos        "arm64-apple-ios${MIN_IOS}"             "$WORK/device/wccs.o"
compile iphonesimulator "arm64-apple-ios${MIN_IOS}-simulator"   "$WORK/sim-arm64/wccs.o"
compile iphonesimulator "x86_64-apple-ios${MIN_IOS}-simulator"  "$WORK/sim-x86_64/wccs.o"

echo "== archiving =="
ar -rcs "$WORK/device/libWccsC.a"    "$WORK/device/wccs.o"
ar -rcs "$WORK/sim-arm64/libWccsC.a" "$WORK/sim-arm64/wccs.o"
ar -rcs "$WORK/sim-x86_64/libWccsC.a" "$WORK/sim-x86_64/wccs.o"
xcrun lipo -create "$WORK/sim-arm64/libWccsC.a" "$WORK/sim-x86_64/libWccsC.a" \
     -output "$WORK/sim/libWccsC.a"

echo "== creating XCFramework =="
rm -rf "$DIST/WccsC.xcframework"
xcodebuild -create-xcframework \
  -library "$WORK/device/libWccsC.a" -headers "$INC" \
  -library "$WORK/sim/libWccsC.a"    -headers "$INC" \
  -output "$DIST/WccsC.xcframework"

echo "== zipping SPM binary =="
( cd "$DIST" && zip -q -r -y WccsC.xcframework.zip WccsC.xcframework )
CHECKSUM="$(shasum -a 256 "$DIST/WccsC.xcframework.zip" | awk '{print $1}')"
echo "XCFramework sha256: $CHECKSUM"

echo "== generating SPM distribution manifest =="
mkdir -p "$DIST/spm/Sources/Wccs"
cp "$APPLE/Sources/Wccs/Wccs.swift" "$DIST/spm/Sources/Wccs/"
python3 - "$APPLE/Package.distribution.swift" "$DIST/spm/Package.swift" \
          "$VERSION" "$CHECKSUM" <<'PY'
import sys
src, dst, version, checksum = sys.argv[1:5]
text = open(src, encoding="utf-8").read()
text = text.replace("__WCCS_XCFRAMEWORK_CHECKSUM__", checksum)
text = text.replace("releases/download/v1.0.3/", f"releases/download/v{version}/")
open(dst, "w", encoding="utf-8").write(text)
PY

echo "== zipping CocoaPods payload =="
mkdir -p "$WORK/pod/Sources/Wccs"
cp -R "$DIST/WccsC.xcframework" "$WORK/pod/"
cp "$APPLE/Sources/Wccs/Wccs.swift" "$WORK/pod/Sources/Wccs/"
cp "$APPLE/Wccs.podspec" "$WORK/pod/"
cp "$ROOT/LICENSE" "$WORK/pod/"
rm -f "$DIST/Wccs-pod.zip"
( cd "$WORK/pod" && zip -q -r "$DIST/Wccs-pod.zip" . )

echo "== done =="
ls -l "$DIST"
