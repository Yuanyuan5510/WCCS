# WCCS Android SDK (Prefab AAR)

Native Android binding over the single C core. **JNI is a thin bridge only** —
`wccs_jni.c` contains no sampling logic and no RNG. Every draw goes to
`wccs_new_default()` / `wccs_sample()` / `wccs_sample_batch()` in the C core,
so Android produces the byte-identical L2 sequence as the other bindings
(`work1.md` §5.1).

## Layout

```
src/main/java/io/github/yuanyuan5510/wccs/
    Wccs.java            AutoCloseable wrapper, native methods, sampleBatch
    WccsException.java   stable error codes 0..7
src/main/cpp/
    wccs_jni.c           JNI bridge (no algorithm, no RNG)
    CMakeLists.txt       16 KB page alignment + shared library
    vendor/include/wccs.h   } verbatim copies of the repo's C core,
    vendor/src/wccs.c       } refreshed by tools/sync_native_sources.py
src/test/.../VectorMain.java        host-JVM L2 verification
src/androidTest/.../WccsInstrumentedTest.java  on-device verification
```

## Build the AAR

```bash
cd bindings/android
gradle assembleRelease          # Gradle 8.7+, JDK 17, Android SDK 35, NDK r27
gradle publishReleasePublicationToMavenLocal
```

`build.gradle.kts` enables `buildFeatures.prefabPublishing` and declares the
module under `android.prefab`, so the AAR contains `prefab/prefab.json`,
`prefab/modules/wccs/module.json` and the public header. Downstream native
code simply does:

```cmake
find_package(wccs REQUIRED CONFIG)
target_link_libraries(app wccs::wccs)
```

No manual copying of headers or `.so` files. ABIs: `arm64-v8a`, `x86_64`,
`armeabi-v7a`.

### 16 KB page alignment

Android 15+ uses 16 KB pages. `CMakeLists.txt` passes

```
-Wl,-z,max-page-size=16384
-Wl,-z,common-page-size=16384
```

explicitly (NDK r28+ already defaults to this). CI verifies each ABI with
`readelf -lW` and rejects any `.so` whose `LOAD` segments are not `0x4000`
aligned.

## Usage (Kotlin / Java)

```kotlin
val w = LongArray(10) { 1L }
Wccs(w, /*L=*/3, /*betaQ=*/0, /*alphaQ=*/0, /*R=*/1000,
     /*seed=*/42, /*streamId=*/0).use { c ->
    val idx = c.sample()
    val batch = IntArray(100)
    c.sampleBatch(batch)
}
```

`Wccs.close()` calls `wccs_free` explicitly and is idempotent; C resources are
never left to GC/finalizers. One instance is **not thread-safe** — use one
instance **and one `stream_id`** per thread. `Wccs.setStreamCheck(2)` turns on
the optional duplicate-key detector (error code 7).

## Host-JVM L2 verification (no device required)

```bash
python tools/verify_android_jni.py
```

This compiles `wccs.c` + `wccs_jni.c` against the host JDK's `jni.h`,
compiles the same Java sources with `javac`, and runs `VectorMain`, which
prints the pinned fixed vector and asserts

```
SHA256(100 x uint8 indices) = 30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68
```

It also checks `sampleBatch == repeated sample`, `L=1` cooldown, error mapping
and the stream-conflict detector.

## Publishing

Maven Central coordinates `io.github.yuanyuan5510:wccs-android:1.0.3`
require Sonatype credentials + GPG signing and are a manual step. The 1.0.3
CI pipeline attaches the built AAR to the GitHub Release instead.

SPDX-License-Identifier: Apache-2.0
