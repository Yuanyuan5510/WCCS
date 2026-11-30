# WCCS Java binding (JDK 22+ / Panama FFM)

Thin JVM binding over the single C core. **No sampling logic and no RNG live in
Java** — the constructor always calls `wccs_new_default()`, so the core's PCG64
produces the byte-identical index sequence on every platform (L2).

This is the path described in `work1.md` §2 and is the only Java entry point.
For Android see [`../android`](../android); for iOS/Swift see
[`../apple`](../apple); for Flutter see [`../flutter`](../flutter).

## Prerequisites

| Requirement | Value |
|---|---|
| JDK | **22 or newer** (`java.lang.foreign` is final since JEP 454) |
| Native library | `libwccs.so` / `libwccs.dylib` / `libwccs.dll` built from the repo root |
| JVM flag | `--enable-native-access=ALL-UNNAMED` (already set in `pom.xml` for tests) |
| Build | Maven 3.9+ |

Build the C core first:

```bash
cmake -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build --config Release --parallel 4
export WCCS_LIBRARY_PATH="$PWD/build/libwccs.so"     # or .dylib / .dll
```

## Build & test

```bash
cd bindings/java
mvn -q test
```

`mvn test` runs `WccsReproducibilityTest`, which pins the shared fixed vector:

```
seed=42 stream_id=0 n=10 w=[1]*10 L=3 beta_q=0 alpha_q=0 R=1000
SHA256(100 x uint8 indices) = 30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68
```

To print the vector line used by the cross-language runner:

```bash
mvn -q -DskipTests package
java --enable-native-access=ALL-UNNAMED \
     -cp "target/classes:target/test-classes" \
     io.github.yuanyuan5510.wccs.VectorMain
```

On Windows replace `:` with `;` in the classpath.

## Usage

```java
long[] w = new long[10];
Arrays.fill(w, 1L);
try (Wccs c = new Wccs(w, /*L=*/3, /*betaQ=*/0, /*alphaQ=*/0,
                        /*R=*/1000, /*seed=*/42, /*streamId=*/0)) {
    int idx = c.sample();

    // One FFM boundary crossing for 100 draws (work1.md §2.4).
    int[] batch = new int[100];
    c.sampleBatch(batch);
}
```

`Wccs` implements `AutoCloseable`. `close()` calls `wccs_free` **before**
`arena.close()`, and is idempotent. `Arena.ofConfined()` is single-threaded by
design: a cross-thread call throws `WrongThreadException`. Use one `Wccs`
instance **and one `stream_id`** per thread.

`Wccs.setStreamCheck(2)` enables the optional duplicate-key detector
(`WCCS_E_STREAM_CONFLICT = 7`); it is off by default.

## ABI synchronisation

- `WccsFfi.java` is the only file that describes the C ABI. It is a
  generated-style snapshot; `tools/check_java_ffi.py` compares every exported
  function and descriptor shape against `include/wccs.h`, and CI fails if they
  drift.
- The official generator route is `tools/jextract_java.sh` (uses `jextract`
  from JDK 22):

  ```bash
  JEXTRACT=/path/to/jextract/bin/jextract bash tools/jextract_java.sh
  ```

  It emits `wccs.ffi.*` sources. Re-run it whenever `include/wccs.h` gains a
  new export (ABI 1 is append-only). The high-level `Wccs` class does not need
  to change.
- `wccs_new` (injected RNG) and `wccs_pcg64_*` are deliberately **not**
  exposed. Per `work1.md` §5.1 a Java-side RNG would break L2.

## Publishing

`pom.xml` is ready for Maven Central (`groupId io.github.yuanyuan5510`,
`artifactId wccs`, version tracks `VERSION`). Publishing requires the usual
Sonatype credentials + GPG signing and is intentionally a manual step; the
1.0.3 CI pipeline attaches the built JAR to the GitHub Release instead.

SPDX-License-Identifier: Apache-2.0
