// swift-tools-version:5.9
// WCCS Apple package — development manifest.
// SPDX-License-Identifier: Apache-2.0
//
// This manifest compiles the vendored C core directly so `swift test` works
// with no prebuilt binary. For distribution use Package.distribution.swift,
// which points at the WccsC.xcframework built by tools/build_xcframework.sh.
// SPM's .binaryTarget never generates an XCFramework on its own.
import PackageDescription

let package = Package(
    name: "Wccs",
    platforms: [.iOS(.v13), .macOS(.v11)],
    products: [
        .library(name: "Wccs", targets: ["Wccs"]),
    ],
    targets: [
        .target(
            name: "WccsC",
            path: "Sources/WccsC",
            sources: ["wccs.c"],
            publicHeadersPath: "include",
            cSettings: [.headerSearchPath("include")]
        ),
        .target(name: "Wccs", dependencies: ["WccsC"]),
        .testTarget(name: "WccsTests", dependencies: ["Wccs"]),
    ],
    cLanguageStandard: .c99
)
