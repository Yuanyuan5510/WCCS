# WCCS — Weighted Credit-Cooldown Sampler

**WCCS** is a deterministic constraint-sampling algorithm: weighted sampling
with short-term cooldown, long-term frequency correction, and parallel
reproducibility on top of a high-quality random source.

This repository is a concrete implementation of the WCCS design manual —
[`work.md`](work.md) is the condensed English edition, and the original
Chinese long-form manual is kept as [`work.zh.md`](work.zh.md). It follows the
manual's central rule: **one C core, six thin bindings**. Algorithm logic is
written exactly once; every language only translates types, ownership and
errors.

```
                 include/wccs.h  (versioned C ABI, ABI 1)
                          |
                   src/wccs.c    (the only source of truth)
                          |
   +----------+----------+----------+----------+----------+----------+
   | C / C++  |  Rust    | Python   |   C#     | Node.js  |  WASM    |
   +----------+----------+----------+----------+----------+----------+
```

## Features

- **Weighted** sampling with a Fenwick tree over integer weights.
- **Short-term cooldown**: the last `L` picks are suppressed (`beta_q=0`) or
  softly dampened (`beta_q>0`).
- **Long-term credit correction**: every `R` samples, actual counts are
  pulled back towards their target frequencies.
- **Unbiased** bounded randomness (Lemire, no `% n` on the random value).
- **L2 reproducibility**: same `seed` + `stream_id` → byte-identical index
  sequence on every language and platform. No floating point anywhere.
- **Stable C ABI**: opaque handle, append-only error codes, no exceptions
  across the boundary.
- **Batch draws**: `wccs_sample_batch` (1.0.3) fills N indices in one ABI
  call — one FFM/JNI/FFI boundary crossing for Java, Android, Swift and Dart.

## Algorithm

All state is integer / Q32 fixed point. [`docs/ABI.md`](docs/ABI.md) defines
the surface; [`docs/CONTRACT.md`](docs/CONTRACT.md) is the authoritative ruling
for every case the manual leaves undefined (cooldown release, fixed-point
reduction, `total == 0`, parallel streams).

```
v_i = max(0, w_i + ((alpha_q * credit_i) >> 64)) * cooldown_i >> 32
      # floor to 1 when base > 0 and 0 < cooldown_i < 2^32   (CONTRACT §3)

sample:
  if total == 0:                           # every element is cooled
      reset cooldown/cool_count/Fenwick
      exclude last_index from this draw    # no repeat across a round boundary
  r = random_below(total)                  # Lemire, unbiased
  i = fenwick_find_by_cumulative(r)
  actual[i]++, step++, last_index = i
  if window full: release oldest slot j    # CONTRACT §2
      cool_count[j]--
      if cool_count[j] == 0: restore cooldown[j] and its weight
  cooldown[i] = beta_q                     # 0 = strict, 2^32 = off
  cool_count[i]++
  push i into the length-L ring buffer
  if step % R == 0: rebuild_credit()

rebuild_credit:
  target_i = (w_i * step) / W_total
  credit_i = (target_i - actual_i) << 32   # Q32
```

| Config | Behaviour |
|---|---|
| `L=0, alpha_q=0` | pure weighted random, repeats allowed |
| `L=1, beta_q=0` | no consecutive repeats |
| `L>=n, beta_q=0`, equal weights | random permutation every `n` draws |
| `beta_q>0` | soft cooldown; a cooled index keeps a non-zero floor |
| `total=0` | release the window, exclude the previous index, rebuild |

The reference PRNG is **PCG RXS-M-XS 64/64** (64-bit state, 64-bit output),
built into the core and exposed as `wccs_pcg64_*`.

## Build

```bash
cmake -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --config Release --parallel
ctest --test-dir build -C Release --output-on-failure
```

On Windows with MinGW use `-G "MinGW Makefiles"`. CMake produces:

- `libwccs.so` / `.dylib` / `wccs.dll` — shared C ABI library
- `libwccs_static.a` / `wccs_static.lib` — static library
- `wccs.pc` + `wccs-config.cmake` — pkg-config / `find_package(wccs)`

Install with `cmake -B build -DCMAKE_INSTALL_PREFIX=<dir> && cmake --install
build` (set the prefix at **configure** time — `wccs.pc` embeds it).

> Linking the **static** library requires `-DWCCS_STATIC` (the CMake target
> `wccs::wccs_static` propagates it automatically).

## Platforms

| Target | Native library | Source |
|---|---|---|
| `linux-x86_64`, `linux-aarch64` | `.so` | CMake / manylinux wheel |
| `linux-i686` | `.so` | `-m32` multilib, `manylinux_*_i686` wheel |
| `win32-x64` | `.dll` | CMake (MSVC or MinGW) |
| `win32-ia32` | `.dll` | MinGW i686 cross-build, `win32` wheel |
| `darwin-arm64` | `.dylib` | CMake / macOS wheel |
| `wasm32` | `.wasm` | Emscripten fallback |

32-bit targets are first-class: on `size_t == 32` the constructor rejects an
`n` whose `n * sizeof(uint64_t)` would wrap, returning `WCCS_E_NOMEM` instead
of under-allocating. The L2 fixed vector is identical on 32-bit and 64-bit;
CI asserts it with `gcc -m32` (i686) and MSVC `-A Win32` (x86).

### JVM and mobile (1.0.3)

| Target | Mechanism | Package |
|---|---|---|
| Java desktop / JVM (JDK 22+) | Panama FFM downcalls | `bindings/java` (Maven) |
| Android (ART / NDK) | JNI + **Prefab AAR** | `bindings/android` |
| iOS / macOS | static C archive → **XCFramework** | `bindings/apple` (SPM / CocoaPods) |
| Flutter (Android + iOS) | `dart:ffi` | `bindings/flutter` (pub) |

All four call `wccs_new_default`, so the RNG stays in the C core and the
pinned L2 vector is reproduced on each. Android libraries are linked with
`-Wl,-z,max-page-size=16384` for Android 15+ 16 KB pages. See
[`docs/JAVA_MOBILE.md`](docs/JAVA_MOBILE.md) for the full matrix, review
checklist and KMP/RN follow-up routes.

## Quick start by language

### Install from package registries

```bash
dotnet add package Wccs --version 1.0.3
cargo add wccs
npm i @yuanyuan5510/wccs
pip install wccs
```

Java, Android, iOS and Flutter are **source-distributed** in 1.0.3: build
them from `bindings/java`, `bindings/android`, `bindings/apple` and
`bindings/flutter`. Publishing to Maven Central / pub.dev needs credentials
and is a documented manual step ([`docs/JAVA_MOBILE.md`](docs/JAVA_MOBILE.md) §12).

<details open>
<summary>C</summary>

```c
#include "wccs.h"
uint64_t w[4] = {1, 2, 3, 4};
int32_t err = 0;
wccs_ctx *c = wccs_new_default(4, w, 3, 0, 0, 1000, 42, 0, &err);
for (int i = 0; i < 10; i++) printf("%d\n", wccs_sample(c, &err));
wccs_free(c);
```
</details>

<details>
<summary>C++ (header-only RAII)</summary>

```cpp
#include "wccs.hpp"
wccs::Sampler s({1, 2, 3, 4}, /*L=*/3, 0, 0, /*R=*/1000, /*seed=*/42);
int idx = s.sample();          // throws wccs::Error on failure
```
</details>

<details>
<summary>Rust</summary>

```rust
use wccs::Sampler;
let w = [1u64, 2, 3, 4];
let mut s = Sampler::new(&w, 3, 0, 0, 1000, 42, 0)?;
let idx = s.sample()?;
```
`cargo test --manifest-path bindings/rust/Cargo.toml`
</details>

<details>
<summary>Python (ctypes)</summary>

```python
from wccs import Sampler
with Sampler([1, 2, 3, 4], L=3, R=1000, seed=42) as s:
    print(s.sample())
```
`pip install ./bindings/python` — set `WCCS_LIBRARY_PATH` if the native
library is not in `build/`.
</details>

<details>
<summary>C# (P/Invoke, Native AOT friendly)</summary>

```csharp
using Wccs;
using var s = new Sampler(new ulong[] {1, 2, 3, 4}, L: 3, R: 1000, seed: 42);
int idx = s.Sample();
```
`dotnet run --project bindings/csharp/Wccs.Tests -c Release`
</details>

<details>
<summary>Node.js (CJS + ESM)</summary>

```js
const { Sampler } = require('@yuanyuan5510/wccs');  // CJS
// import { Sampler } from '@yuanyuan5510/wccs';   // ESM
const s = new Sampler([1, 2, 3, 4], { L: 3, R: 1000, seed: 42 });
const idx = s.sample();
s.close();
```
`cd bindings/node && npm ci && npm test`. Node/Bun use the native library
through `koffi`; Deno/Edge/browser use the WASM fallback in `wasm/`.
</details>

<details>
<summary>Java (JDK 22+, Panama FFM)</summary>

```java
long[] w = {1, 2, 3, 4};
try (Wccs c = new Wccs(w, /*L=*/3, /*betaQ=*/0, /*alphaQ=*/0,
                        /*R=*/1000, /*seed=*/42, /*streamId=*/0)) {
    int idx = c.sample();
    int[] batch = new int[64];
    c.sampleBatch(batch);          // one FFM boundary crossing
}
```

`cd bindings/java && mvn test` with `WCCS_LIBRARY_PATH` pointing at the shared
library. `tools/jextract_java.sh` is the official ABI generator.
</details>

<details>
<summary>Kotlin / Java (Android)</summary>

```kotlin
Wccs(longArrayOf(1, 2, 3, 4), /*L=*/3, /*betaQ=*/0, /*alphaQ=*/0,
     /*R=*/1000, /*seed=*/42, /*streamId=*/0).use { c ->
    val idx = c.sample()
    val batch = IntArray(64).also { c.sampleBatch(it) }
}
```

The AAR is **Prefab**: downstream CMake does
`find_package(wccs REQUIRED CONFIG); target_link_libraries(app wccs::wccs)`.
</details>

<details>
<summary>Swift (iOS / macOS)</summary>

```swift
let c = try Wccs(weights: [1, 2, 3, 4], L: 3, betaQ: 0, alphaQ: 0,
                 R: 1000, seed: 42, streamId: 0)
defer { c.close() }
let idx = try c.sample()
let batch = try c.sampleBatch(64)
```
</details>

<details>
<summary>Dart (Flutter)</summary>

```dart
final c = Wccs(weights: [1, 2, 3, 4], L: 3, R: 1000, seed: 42);
try {
  final idx = c.sample();
  final batch = c.sampleBatch(64);
} finally {
  c.dispose();
}
```
</details>

> None of these bindings expose `wccs_new` (RNG injection): the JVM, Android,
> Swift and Dart layers must not own the PRNG, otherwise L2 is lost.

### Random source injection

`wccs_new` accepts a `wccs_rng_t { void *ctx; uint64_t (*next_u64)(void*) }`.
All bindings expose it (Python `rng=`, C# `rng:`, Node `rng`, Rust/C++ via
the raw ABI). Use `wccs_new_default` unless you deliberately want to supply
your own engine — see the reproducibility section below.

## Reproducibility

| Level | Guarantee | How |
|---|---|---|
| L0 | same language, same platform | fixed seed + host RNG |
| L1 | same language, cross-platform | integer/Q32 + unbiased mapping |
| **L2** | **cross-language, cross-platform** | L1 + one shared deterministic PRNG + zero float |

**This repository targets L2 by default** via `wccs_new_default`. Injecting a
custom RNG with `wccs_new` downgrades to L0/L1 unless every language injects
the identical engine; document such a downgrade explicitly.

Verified locally on Windows with **two different C compilers** (MinGW GCC 8.1
for the shared library, MSVC via Rust's `cc` crate for the static library) —
both produce the same sequence.

## Tests

C core test matrix (`work.md` §5.1), 49 012 assertions, 0 failures:

- reproducibility (2 000 draws × 2 contexts)
- cooldown violation (`L=1`, 20 000 draws)
- full coverage (`L=n`, 50 rounds)
- unbiased mapping (`n=3,5,7`, 10⁶ draws each, ±5%)
- weighted frequency (10⁶ draws, ±2%)
- boundaries (`n=1`, `L=0`, `L>n`, `total=0`, `beta_q=2^32`)
- error codes, credit-rebuild determinism, helpers
- stream-conflict detector (duplicate key, serial reuse, distinct keys)
- `wccs_sample_batch` equals N single draws and advances `step` by N
- 32-bit capacity guard (`size_t` overflow rejected, not truncated)

Cross-language fixed vector (`work.md` §5.2):

```text
seed=42, stream_id=0, n=10, w=all 1, L=3, beta_q=0, alpha_q=0, R=1000
SHA256(first 100 indices as 100 uint8 bytes) =
  30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68
```

```bash
python tests/run_cross_lang.py
```

| Entry point | Result |
|---|---|
| C (`ctest`) | ✅ matches |
| C++ | ✅ matches |
| Rust | ✅ matches |
| Python | ✅ matches |
| C# | ✅ matches |
| Node CJS | ✅ matches |
| Node ESM | ✅ matches |
| Java (FFM) | ✅ matches — `bindings/java`, CI `java` job |
| Android (JNI) | ✅ matches — `python tools/verify_android_jni.py` |
| Swift | ✅ matches — `bindings/apple`, CI `apple` job |
| Dart (Flutter) | ✅ matches — `bindings/flutter`, CI `flutter` job |

Per-language suites: `ctest`, `cargo test`, `python -m unittest discover -s
bindings/python/tests`, `dotnet run --project bindings/csharp/Wccs.Tests`,
`npm test`, `mvn test` (Java), `swift test` (Apple), `flutter test` (Dart).

## CI & release

`.github/workflows/ci.yml` runs a version gate plus these jobs:

0. **version gate** — [`VERSION`](VERSION) is the single source of truth.
   CI checks that `bindings/python/pyproject.toml`,
   `bindings/rust/Cargo.toml`, `bindings/node/package.json`,
   `bindings/java/pom.xml`, `bindings/android/build.gradle.kts` and
   `bindings/flutter/pubspec.yaml` all match it.
   On a tag it additionally requires `v<tag> == VERSION`; if they disagree the
   job fails and **nothing is built or published**. (`CMakeLists.txt` reads
   `VERSION` directly, so the C/C++ SDK cannot drift.)
1. **core** — Ubuntu 22.04 / macOS 15 / Windows 2022, CMake + `ctest`
2. **core32** — i686 Linux (`-m32` with multilib) and x86 Windows (`-A Win32`);
   the same `ctest` matrix runs on 32-bit and must match the L2 vector
3. **bindings** — same 64-bit matrix, all six languages + `run_cross_lang.py`
4. **java** — `tools/check_java_ffi.py` (FFM table vs `wccs.h`) and
   `mvn test` on JDK 22, asserting the L2 vector
5. **android** — host-JVM JNI vector via `tools/verify_android_jni.py`, then
   an NDK cross-build for `arm64-v8a` / `x86_64` / `armeabi-v7a` with
   `readelf -lW` rejecting any non-16 KB `LOAD` alignment
6. **apple** — macOS 15: `swift test` plus `tools/build_xcframework.sh`
   (device arm64 + simulator arm64/x86_64, static)
7. **flutter** — Flutter stable: `flutter test` against a host `libwccs.so`
8. **wasm** — Emscripten build of the C core, uploaded as an artifact
9. **package** — only on a matching `v*` tag or a manual run. Builds:
   - C/C++ SDK (`cmake --install` layout: lib, headers, `wccs.pc`, CMake config)
   - Python wheel with the native library bundled next to `wccs/__init__.py`
   - npm root tarball plus one platform package per OS
     (`@yuanyuan5510/wccs-win32-x64`, `-win32-ia32`, `-linux-x64-gnu`,
     `-linux-ia32`, `-darwin-arm64`)
   - C# assembly plus its native dependency
   - self-contained Rust crate (C source vendored under `vendor/`)
10. **package-32bit** — Windows x86 and Linux i686 libraries built on Ubuntu
    (MinGW cross-compile + `-m32`), with their `win32` / `manylinux_i686`
    wheels, npm `ia32` packages and NuGet `win-x86` / `linux-x86` runtimes
11. **release** — on a matching `v*` tag, publishes every platform bundle,
    the WASM output, `wccs-java.jar`, the Android AAR,
    `WccsC.xcframework.zip`, `Wccs-pod.zip` and the Flutter sources.
12. **publish** — four idempotent jobs (PyPI, npm, NuGet, crates.io) run on
    the same tag and read their tokens from the `release` environment.

A plain push to `main` stops after the tests, so day-to-day commits stay fast.

Cut a release with:

```bash
# 1. bump VERSION and every package manifest to the same value
# 2. commit, then tag with that exact version
git tag -a v1.0.3 -m "WCCS 1.0.3 (C ABI 1, Java + mobile)"
git push origin main v1.0.3
```

Registry publication is automated but idempotent: every publish job skips a
version that already exists, so a tag can be re-run safely.

Two registry behaviours are worth knowing before deleting a published release:

- **PyPI** permanently reserves a filename once it has been uploaded. If a
  release is deleted, re-uploading the same wheel fails with `400 This filename
  was previously used`. Bump `VERSION`, or pass `WHEEL_BUILD=1` to `package` to
  emit `wccs-<version>-1-<tag>.whl`.
- **npm** blocks the name of a deleted package for 24 hours, regardless of
  version. Platform packages therefore use scoped names, which are also exempt
  from npm's "name too similar" rule that rejects unscoped `wccs`.

## Repository layout

```
VERSION                     single source of truth for the release version
include/wccs.h              versioned C ABI
src/wccs.c                  the only algorithm implementation
CMakeLists.txt              core + C++ test + install/packaging
tests/                      C test matrix, SHA-256 tool, cross-language runner
tests/vectors/v1.txt        pinned reference vector
bindings/cpp/               header-only RAII
bindings/rust/              FFI + safe wrapper (builds C from source)
bindings/python/            ctypes package
bindings/csharp/            [LibraryImport] P/Invoke
bindings/node/              koffi FFI (CJS+ESM) + WASM fallback
bindings/java/              Panama FFM binding (JDK 22+)
bindings/android/           Prefab AAR + JNI bridge
bindings/apple/             XCFramework + SPM/CocoaPods + Swift wrapper
bindings/flutter/           dart:ffi plugin (Android + iOS)
docs/                       ABI, behaviour contract, Java/mobile guide, checklist
single_header/              amalgamated single-header build (no build system)
single_source/              amalgamated single-source build (no build system)
tools/                      amalgamation, vendored-source sync, FFM/JNI checks
work.md                     design manual (English, condensed)
work.zh.md                  original Chinese manual (long form, reference)
work1.md                    Java/mobile brief (source of docs/JAVA_MOBILE.md)
```

## Single-file drop-in

Two amalgamated builds are checked in for embedding and for review. Both are
generated from `include/wccs.h` + `src/wccs.c` by `python tools/amalgamate.py`
and behave identically to the CMake build.

```c
/* header-only: define the macro in exactly one translation unit */
#define WCCS_IMPLEMENTATION
#include "single_header/wccs.h"
```

```bash
# or compile the self-contained translation unit
cc -O2 single_source/wccs.c your_app.c
```

No CMake, generated headers, or dependencies beyond the C standard library.

## Constraints

- One `wccs_ctx` is **not thread-safe**; use one per thread with a distinct
  `stream_id`. `wccs_stream_check(2)` turns duplicate live keys into
  `WCCS_E_STREAM_CONFLICT` (off by default).
- `Σ w_i` and `Σ v_i` must fit in `uint64` (`WCCS_E_OVERFLOW`).
- WASM fallback requires Emscripten; generated files are CI artifacts.
- Rulings that resolve `work.md` ambiguities live in
  [`docs/CONTRACT.md`](docs/CONTRACT.md), together with the known limitations
  (strict-cooldown frequency shift, periodic credit rebuild, Q32 quantisation).

## License

Apache-2.0. See [`LICENSE`](LICENSE).
