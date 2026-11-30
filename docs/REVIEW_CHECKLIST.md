# Release review checklist (work.md §7)

Status as of this implementation. Re-run before every release.

- [x] C ABI header has a version macro; enums are append-only.
      `include/wccs.h`, `WCCS_ABI_VERSION 1`.
- [x] No panic/exception crosses the C ABI. Pure C core; errors returned via
      `int32_t *err` only. (Rust binding is a consumer, not the core.)
- [x] Core-allocated memory is released only by `wccs_free`; bindings contain
      zero `free` calls on core pointers.
- [x] All bindings inject the same deterministic PRNG by default
      (`wccs_new_default` → core PCG RXS-M-XS 64/64). Custom injection
      downgrades to L0/L1 and is documented in `docs/CONTRACT.md` §7.
- [x] [`docs/CONTRACT.md`](CONTRACT.md) is implemented and covered: cooldown
      reference counting (§2), soft-cooldown floor (§3), `total == 0`
      boundary exclusion (§4), optional stream-conflict detection (§5).
- [x] The `(seed, stream_id)` detector defaults to off, is append-only in the
      ABI (`WCCS_E_STREAM_CONFLICT = 7`), and never fails a valid
      construction just because the registry is full.
- [x] `random_below` (Lemire) lives in the core; no binding generates indices.
- [x] Weights, factors and Fenwick tree are integer / Q32 only; no float.
- [ ] Python wheel passes a `manylinux` audit — **not yet run**; CI builds
      with `maturin`/`auditwheel` are a release-stage task. The pure-`ctypes`
      package is platform-independent, but the native library still needs a
      manylinux build.
- [x] C# Native AOT has no trim/AOT warnings from the P/Invoke layer:
      `[LibraryImport]` (source-generated) is used throughout.
- [x] Node native path is external to any bundle; WASM fallback is loadable
      (`wasm/build.sh` + `wasm/loader.mjs`, built in CI).
- [x] Cross-language fixed vector SHA-256 matches
      (`tests/run_cross_lang.py`, 7/7 entry points).
- [x] Cooldown, coverage, boundary, frequency and unbiased-mapping tests pass
      (`ctest`, 49 012 checks, 0 failures).
- [x] Error codes and exception mappings are consistent across languages.

## Java and mobile (work1.md §8)

- [x] RNG stays in the C core: `wccs_new` (injection) and `wccs_pcg64_*` are
      not exposed by the Java/Android/Swift/Dart bindings; no `SecureRandom`
      or host `Random` on any sampling path.
- [x] Java uses `Arena.ofConfined()`, frees before `arena.close()`, reuses the
      `errSeg` buffer, and `tools/check_java_ffi.py` matches all 11 exports.
- [x] Android AAR is Prefab (`buildFeatures.prefab` + `prefabPublishing`);
      downstream `find_package(wccs REQUIRED CONFIG)` works without copying
      headers or `.so` files.
- [x] Every Android `.so` is linked with `max-page-size=16384` and CI
      verifies the `LOAD` alignment with `readelf -lW`.
- [x] iOS XCFramework contains device arm64 + simulator arm64/x86_64 and is a
      static archive.
- [x] Flutter resolves symbols via `DynamicLibrary.process()` on iOS and
      `WCCS_API` carries `used` so the linker cannot strip them.
- [x] Handles are released explicitly (`AutoCloseable` / `close()` /
      `dispose()` / `deinit`) with a GC finalizer only as a backstop.
- [x] `wccs_sample_batch` is bit-identical to N single draws (tested in C,
      Java, Android, Swift and Dart).
- [ ] KMP (P2) and React Native (P3) are **not implemented** in 1.0.3; the
      constraints are recorded in `docs/JAVA_MOBILE.md` §7.

## Release pipeline status

The CI `package` job now produces, per platform: the C/C++ SDK, a Python wheel
with the native library bundled, an npm tarball, the C# assembly with its
native dependency, and a self-contained Rust crate. A `v*` tag publishes all
of them plus the WASM build to a GitHub Release.

| Item | Status |
|---|---|
| Version gate (`VERSION` == every manifest == `v*` tag) | automated; mismatch fails the run before building |
| GitHub Release with all bundles, WASM, Java JAR, AAR, XCFramework, Flutter sources | automated on a matching `v*` tag |
| PyPI wheels (`win_amd64`, `win32`, `macosx_11_0_arm64`, `manylinux_<glibc>_{x86_64,i686}`) | automated |
| npm root + scoped platform packages (x64, ia32, arm64) | automated, `optionalDependencies` injected at pack time |
| NuGet RID packaging (`runtimes/{rid}/native/`) | automated (win-x64/x86, linux-x64/x86, osx-arm64) |
| crates.io / PyPI / npm / NuGet publication | automated on a tag via the `release` environment secrets |
| Maven Central (Java + AAR), pub.dev, CocoaPods | prepared, **manual**: needs Sonatype/GPG, publisher and trunk credentials |
