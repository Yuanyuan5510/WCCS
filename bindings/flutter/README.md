# WCCS Flutter FFI plugin

`dart:ffi` binding over the single C core. **No sampling logic and no RNG in
Dart** — `wccs_new_default` runs the core's PCG64, so Flutter is L2
reproducible with the other bindings (`work1.md` §4.1 / §5.1).

This is the P1 cross-platform bridge in `work1.md` §4: the shortest path,
because `dart:ffi` calls the C ABI directly with no intermediate language.

## Layout

```
lib/wccs.dart              Wccs + WccsException (dispose + Finalizer)
lib/src/bindings.dart      dart:ffi lookup table (ffigen-style snapshot)
ffigen.yaml                official generator config
src/wccs.c, src/wccs.h     vendored C core (Android CMake)
ios/Classes/wccs.c,.h      vendored C core (CocoaPods compile source)
android/…                  CMake + 16 KB page alignment
ios/wccs.podspec           compiles the C core into the pod
test/wccs_test.dart        fixed-vector + lifecycle tests
```

## Usage

```dart
import 'package:wccs/wccs.dart';

final c = Wccs.uniform(10, L: 3, R: 1000, seed: 42, streamId: 0);
try {
  final idx = c.sample();
  final batch = c.sampleBatch(100);   // one FFI boundary crossing (1.0.3)
} finally {
  c.dispose();                        // explicit; a Finalizer is the backstop
}
```

`dispose()` is idempotent. One instance per isolate (and one `streamId` per
isolate) — a `wccs_ctx` is not thread-safe.

## Platform loading

| Platform | Library |
|---|---|
| Android | `libwccs.so` (built by `android/src/main/CMakeLists.txt`) |
| iOS | `DynamicLibrary.process()` — the C core is linked into the app |
| Linux / macOS / Windows (tests) | `WCCS_LIBRARY_PATH`, else the default name |

`WCCS_API` carries `__attribute__((used))` so the iOS linker cannot strip the
symbols that only Dart looks up at runtime.

## Tests

```bash
# host build of the C core, then:
gcc -O2 -std=c99 -shared -fPIC -Iinclude src/wccs.c -o libwccs.so
WCCS_LIBRARY_PATH="$PWD/libwccs.so" flutter test
```

Expected digest:

```
SHA256(100 x uint8 indices) = 30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68
```

## Regenerating bindings

```bash
dart run ffigen --config ffigen.yaml
```

`lib/src/bindings.dart` is a minimal checked-in equivalent so the package
builds without running the generator; the vector test guarantees it matches
the shipped core.

## Publishing

`pub.dev` publishing requires a verified publisher / token and is a manual
step. The 1.0.3 CI pipeline attaches the Flutter package sources to the
GitHub Release.

SPDX-License-Identifier: Apache-2.0
