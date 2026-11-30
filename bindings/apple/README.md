# WCCS Apple SDK (iOS / macOS, Swift Package + CocoaPods)

Swift wrapper over the single C core. **All sampling and randomness stay in
C** (`wccs_new_default`); Swift only marshals parameters and owns the handle.
`work1.md` §3.2 / §5.1.

## Layout

```
Package.swift                  development manifest (compiles vendor/src C)
Package.distribution.swift     template for the XCFramework-based manifest
Sources/WccsC/include/wccs.h   } vendored C core (tools/sync_native_sources.py)
Sources/WccsC/wccs.c           }
Sources/WccsC/include/module.modulemap
Sources/Wccs/Wccs.swift        AutoCloseable-equivalent wrapper
Tests/WccsTests/…              fixed-vector + lifecycle tests
Wccs.podspec                   CocoaPods spec (static XCFramework)
```

## Swift Package Manager (development)

```bash
cd bindings/apple
swift test
```

`swift test` compiles the vendored C core as the `WccsC` target, so no
prebuilt binary is needed. Tests pin the shared vector:

```
SHA256(100 x uint8 indices) = 30776469ff25ee678e297c43e0bdaadb352340f6b53fcb0587d091209f08ba68
```

## Swift Package Manager (distribution)

`.binaryTarget` only references an existing XCFramework — it never builds one.
Produce the binary first (macOS + Xcode CLT):

```bash
bash tools/build_xcframework.sh
```

Outputs `dist/apple/WccsC.xcframework` (device arm64 + simulator
arm64/x86_64, **static** library), `WccsC.xcframework.zip`, a filled
`spm/Package.swift`, and `Wccs-pod.zip`. Attach the zip to the GitHub Release;
consumers then use:

```swift
.package(url: "https://github.com/Yuanyuan5510/WCCS", from: "1.0.3")
```

## Usage

```swift
import Wccs

let c = try Wccs(weights: [UInt64](repeating: 1, count: 10),
                 L: 3, betaQ: 0, alphaQ: 0, R: 1000,
                 seed: 42, streamId: 0)
defer { c.close() }

let idx = try c.sample()
let batch = try c.sampleBatch(100)   // one C boundary crossing (1.0.3)
```

`deinit` calls `close()`, which frees the C handle; `close()` is idempotent
and does not depend on ARC timing for correctness. One instance (and one
`streamId`) per thread. `Wccs.setStreamCheck(2)` enables duplicate-key
detection (code 7).

## CocoaPods

```ruby
pod 'Wccs', '1.0.3'
```

`Wccs.podspec` points at the `Wccs-pod.zip` Release asset (static XCFramework
+ Swift sources), so `pod trunk push` needs no local artefacts.

## Notes

- Static library is deliberate: no dylib signing, embedding or runtime lookup.
- Simulator slices are arm64 + x86_64; device is arm64.
- The C core is compiled with `-target …-ios13.0[-simulator]` so each slice
  carries the correct platform load command for `-create-xcframework`.

SPDX-License-Identifier: Apache-2.0
