# CocoaPods spec for WCCS iOS.
# SPDX-License-Identifier: Apache-2.0
#
# The :http source points at a Release zip produced by
# tools/build_xcframework.sh. That zip contains WccsC.xcframework (device
# arm64 + simulator arm64/x86_64, static library) plus the Swift wrapper, so
# `pod trunk push` needs no local build artefacts.
Pod::Spec.new do |s|
  s.name                  = 'Wccs'
  s.version               = '1.0.3'
  s.summary               = 'Weighted Credit-Cooldown Sampler C core for iOS'
  s.description           = <<-DESC
    WCCS exposes a single C99 core (Fenwick tree, Q32 fixed point, cooldown
    window, PCG64). This pod ships a static XCFramework plus a thin Swift
    wrapper. All sampling and randomness live in the C core; Swift only
    manages the opaque handle.
  DESC
  s.homepage              = 'https://github.com/Yuanyuan5510/WCCS'
  s.license               = { :type => 'Apache-2.0',
                              :file => 'LICENSE' }
  s.author                = { 'Yuanyuan5510' => 'https://github.com/Yuanyuan5510' }
  s.source                = { :http => 'https://github.com/Yuanyuan5510/WCCS/releases/download/v1.0.3/Wccs-pod.zip' }
  s.platforms             = { :ios => '13.0' }
  s.swift_versions        = ['5.9']
  s.vendored_frameworks   = 'WccsC.xcframework'
  s.source_files          = 'Sources/Wccs/*.swift'
  s.requires_arc          = true
  s.pod_target_xcconfig   = { 'SWIFT_VERSION' => '5.0' }
end
