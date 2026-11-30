# Java and mobile support (1.0.3)

Engineering realisation of `work1.md`. Two paths, one non-negotiable rule:
**the RNG stays in the C core**. Every binding calls `wccs_new_default`, so
Java, Android, iOS and Flutter are L2-reproducible against the seven
`tests/run_cross_lang.py` entry points.

## 1. Scope and status

| Path | Status in 1.0.3 | Where |
|---|---|---|
| Java desktop / JVM (JDK 22+, Panama FFM) | **implemented** | `bindings/java` |
| Android native (Prefab AAR + JNI) | **implemented** | `bindings/android` |
| iOS / macOS (XCFramework + SPM + CocoaPods) | **implemented** | `bindings/apple` |
| Flutter (`dart:ffi`, P1 bridge) | **implemented** | `bindings/flutter` |
| KMP (Android JNI + iOS cinterop, P2) | not implemented — see §7 | — |
| React Native (Nitro Modules, P3) | not implemented — see §7 | — |

`work1.md` §4 ranks the framework bridges Flutter → KMP → RN. This release
lands P1 and leaves P2/P3 as explicit follow-ups rather than empty stubs.

## 2. Two paths, one constraint

| Path | Runtime | Mechanism | RNG owner |
|---|---|---|---|
| Java | JDK 22+ | Panama FFM downcalls | C core (`wccs_new_default`) |
| Android | ART / NDK | JNI bridge | C core |
| iOS / macOS | Swift | static C archive | C core |
| Flutter | Dart VM | `dart:ffi` | C core |

Why host-side RNG is forbidden: PCG64 state management, `next_u64` call
timing and integer overflow behave differently per language. Injecting one
would silently break the L2 promise even though every index still "looks"
random. `bindings/java` deliberately does not expose `wccs_new`.

## 3. Java FFM

- `WccsFfi.java` is the only file that describes the C ABI. It is a
  generated-style snapshot; `tools/check_java_ffi.py` compares every export
  and descriptor shape with `include/wccs.h` and fails CI on drift.
- `wccs_new` (by-value `wccs_rng_t`) and `wccs_pcg64_*` are **not** exposed
  (`work1.md` §5.1). Exposed: `wccs_new_default`, `wccs_sample`,
  `wccs_sample_batch`, `wccs_free`, `wccs_abi_version`, `wccs_error_string`,
  `wccs_step`, `wccs_total`, `wccs_last_error`, `wccs_stream_check`,
  `wccs_stream_check_mode`.
- Lifecycle: `Arena.ofConfined()` per instance, `errSeg` allocated once and
  reused, `close()` calls `wccs_free` **then** `arena.close()` and is
  idempotent. Cross-thread access throws `WrongThreadException`.
- `sampleBatch(int[])` crosses the FFM boundary once and fills a native
  buffer; the core loop guarantees identical output.
- Official generator route: `tools/jextract_java.sh` (JDK 22 `jextract`).

## 4. Android

- **Prefab AAR**, not "a zip with .so files": `build.gradle.kts` enables
  `buildFeatures.prefabPublishing` and declares the module under
  `android.prefab` (AGP 8.x DSL), so downstream does
  `find_package(wccs REQUIRED CONFIG)` with no manual header/`.so` copying.
- ABIs: `arm64-v8a`, `x86_64`, `armeabi-v7a`.
- **16 KB page alignment** is passed explicitly:
  `-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384`
  (`bindings/android/src/main/cpp/CMakeLists.txt` and the Flutter CMake).
- `wccs_jni.c` is a thin bridge: it copies the weight array, calls the core,
  maps error codes to `WccsException`, and carries the opaque handle as a
  `jlong`. No algorithm, no RNG, no `SecureRandom` on the hot path.
- `consumer-rules.pro` keeps the native entry points after shrinking.

## 5. iOS / macOS

- SPM ships two manifests: `Package.swift` compiles the vendored C target
  (so `swift test` needs no binary) and `Package.distribution.swift` is the
  `.binaryTarget` template for releases.
- `tools/build_xcframework.sh` compiles device arm64 + simulator
  arm64/x86_64 with `-target …-ios13.0[-simulator]`, archives them as
  **static** libraries and runs `xcodebuild -create-xcframework`. Static is
  deliberate: no dylib signing, embedding or runtime lookup.
- `Wccs.swift` frees in `deinit` and offers explicit `close()`; `sampleBatch`
  maps to the core batch entry.
- CocoaPods: `Wccs.podspec` consumes the `Wccs-pod.zip` Release asset
  (XCFramework + Swift sources), so `pod trunk push` needs no local build.

## 6. Flutter (P1)

- `dart:ffi` direct, no intermediate language. `lib/wccs.dart` owns the
  handle with `dispose()` plus a `Finalizer` backstop.
- Loads `libwccs.so` on Android, `DynamicLibrary.process()` on iOS (C core
  linked into the app image), and `WCCS_LIBRARY_PATH` for host tests.
- `WCCS_API` now carries `__attribute__((used))`; without it the iOS linker
  may strip symbols that only Dart looks up at runtime (`work1.md` §4.1).
- `ffigen.yaml` documents the official generator route; the checked-in
  `lib/src/bindings.dart` is a minimal equivalent, guarded by the vector test.

## 7. KMP and React Native (follow-ups)

Not shipped in 1.0.3. The constraints are already decided:

- **KMP Android** must not use `cinterop` output inside a normal Android app
  module; ship the `.so` plus a JNI bridge (reuse `bindings/android`).
- **KMP iOS** mounts `cinterop` per concrete target
  (`iosX64`/`iosArm64`/`iosSimulatorArm64`), never under the `android` block.
- **RN** waits for Nitro Modules until Flutter and KMP are stable; the C core
  links into the C++ layer and `sample()` calls `wccs_sample` directly.
- A KMP-Android path that generates indices on the Kotlin side is **L1 only**
  and must say so in its README.

## 8. Reproducibility

| Path | Level | Enforced by |
|---|---|---|
| Java FFM | L2 | `WccsReproducibilityTest` (Maven) |
| Android JNI | L2 | `tools/verify_android_jni.py` (host) + instrumented test |
| iOS / macOS | L2 | `Tests/WccsTests/WccsVectorTests.swift` (`swift test`) |
| Flutter | L2 | `test/wccs_test.dart` (`flutter test`) |
| KMP Android (if host RNG) | L1 | must be documented — not shipped |

Pinned digest for all of them:
`30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68`.

## 9. Test matrix

| Check | Java | Android | iOS | Flutter | How |
|---|---|---|---|---|---|
| Fixed vector SHA-256 (L2) | ✅ | ✅ | ✅ | ✅ | per-binding suites |
| `L=1, beta=0` no consecutive repeats | ✅ | ✅ | ✅ | ✅ | per-binding suites |
| `total=0` reset path | ✅ | ✅ | ✅ | ✅ | C core matrix (`ctest`) |
| `close`/`dispose` frees the handle | ✅ | ✅ | ✅ | ✅ | per-binding suites |
| `sampleBatch` == repeated `sample` | ✅ | ✅ | ✅ | ✅ | per-binding suites |
| 16 KB page alignment (Android 15+) | — | ✅ | — | ✅ | CI `readelf -lW` |
| device + simulator slices load (iOS) | — | — | ✅ | — | CI `-create-xcframework` |
| independent `stream_id` per thread | ✅ | ✅ | ✅ | ✅ | `wccs_stream_check(2)` tests |
| error-code mapping | ✅ | ✅ | ✅ | ✅ | per-binding suites |

Java-specific: `--enable-native-access=ALL-UNNAMED` produces no warning on
JDK 22+; `Arena.ofConfined()` rejects cross-thread use (asserted).

## 10. Review checklist

- [ ] RNG in the C core: no `upcallStub` RNG in Java, no `SecureRandom` on the
      JNI hot path, no Kotlin/Dart RNG inside `sample()`.
- [ ] Java uses `Arena.ofConfined()`, frees before `arena.close()`, reuses
      `errSeg`, and `check_java_ffi.py` is clean.
- [ ] Android AAR is Prefab (`prefab.json` / `module.json` present) and every
      `.so` passes the 16 KB alignment check.
- [ ] iOS XCFramework has device arm64 + simulator arm64/x86_64 and is a
      static archive.
- [ ] Flutter resolves symbols through `DynamicLibrary.process()` on iOS and
      the exported symbols survive linking (`used` attribute).
- [ ] Handle lifetime is explicit (`AutoCloseable` / `close()` / `dispose()` /
      `deinit`) and never depends on GC for correctness.
- [ ] One instance and one `stream_id` per thread; the ABI is documented as
      not thread-safe.
- [ ] Every platform reproduces the pinned digest, or declares L1 explicitly.

## 11. CI jobs and artefacts

| Job | Runner | What it proves |
|---|---|---|
| `java` | ubuntu-22.04 (JDK 22) | FFM drift check + `mvn test` (L2) |
| `android` | ubuntu-22.04 | host JNI vector (L2), NDK cross-build, 16 KB `readelf` check |
| `apple` | macos-15 | `swift test` (L2) + `build_xcframework.sh` |
| `flutter` | ubuntu-22.04 (Flutter stable) | `flutter test` against a host `libwccs.so` (L2) |

Tag builds attach `wccs-java.jar`, the AAR, `WccsC.xcframework.zip`,
`Wccs-pod.zip` and the Flutter package sources to the GitHub Release.

## 12. Publishing channels

| Channel | Status | Needs |
|---|---|---|
| Maven Central (`io.github.yuanyuan5510:wccs`, `:wccs-android`) | prepared, manual | Sonatype account + GPG |
| SPM | via Release tag + `WccsC.xcframework.zip` | none beyond the tag |
| CocoaPods | prepared, manual | CocoaPods trunk token |
| pub.dev | prepared, manual | verified publisher + token |

The four existing registries (PyPI, npm, NuGet, crates.io) continue to
publish automatically from the tag and are unaffected by this release.

## 13. Verification commands

```bash
# Java (JDK 22)
python tools/check_java_ffi.py && (cd bindings/java && mvn -q test)

# Android JNI on the host JVM (JDK 8+, any C99 compiler)
python tools/verify_android_jni.py

# Apple (macOS)
(cd bindings/apple && swift test) && bash tools/build_xcframework.sh

# Flutter
gcc -O2 -std=c99 -shared -fPIC -Iinclude src/wccs.c -o libwccs.so
WCCS_LIBRARY_PATH="$PWD/libwccs.so" flutter test bindings/flutter
```

## 14. Version

All manifests are at `1.0.3`: `VERSION`, `pyproject.toml`, `Cargo.toml`,
`Cargo.lock`, `package.json`, `package-lock.json`, `bindings/java/pom.xml`,
`bindings/android/build.gradle.kts`, `bindings/flutter/pubspec.yaml`, and the
Apple podspec. ABI stays 1 (append-only).
