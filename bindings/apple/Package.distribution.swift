// swift-tools-version:5.9
// WCCS Apple package — DISTRIBUTION manifest (template).
// SPDX-License-Identifier: Apache-2.0
//
// tools/build_xcframework.sh produces WccsC.xcframework.zip and writes a
// filled copy of this manifest (real URL + SHA-256 checksum) into
// dist/apple/spm/. SPM .binaryTarget references an existing binary; it never
// creates the XCFramework itself.
import PackageDescription

let package = Package(
    name: "Wccs",
    platforms: [.iOS(.v13)],
    products: [
        .library(name: "Wccs", targets: ["Wccs"]),
    ],
    targets: [
        .binaryTarget(
            name: "WccsC",
            url: "https://github.com/Yuanyuan5510/WCCS/releases/download/v1.0.3/WccsC.xcframework.zip",
            checksum: "__WCCS_XCFRAMEWORK_CHECKSUM__"
        ),
        .target(name: "Wccs", dependencies: ["WccsC"],
                path: "Sources/Wccs"),
    ]
)
