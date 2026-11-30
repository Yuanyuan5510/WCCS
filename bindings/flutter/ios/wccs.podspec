# CocoaPods spec for the Flutter FFI plugin (iOS).
# SPDX-License-Identifier: Apache-2.0
#
# The C core is compiled straight into the pod, so Dart can resolve the
# symbols through DynamicLibrary.process(). WCCS_API carries
# __attribute__((used)) so the linker keeps them (work1.md section 4.1).
Pod::Spec.new do |s|
  s.name             = 'wccs'
  s.version          = '1.0.3'
  s.summary          = 'WCCS weighted credit-cooldown sampler FFI plugin.'
  s.description      = <<-DESC
    A single C99 core (Fenwick tree, Q32 fixed point, cooldown window, PCG64)
    exposed to Dart through dart:ffi. All sampling and randomness stay in C.
  DESC
  s.homepage         = 'https://github.com/Yuanyuan5510/WCCS'
  s.license          = { :type => 'Apache-2.0' }
  s.author           = { 'Yuanyuan5510' => 'https://github.com/Yuanyuan5510' }
  s.source           = { :path => '.' }
  s.source_files     = 'Classes/**/*.{c,h}'
  s.public_header_files = 'Classes/wccs.h'
  s.dependency 'Flutter'
  s.platform         = :ios, '13.0'
  s.pod_target_xcconfig = { 'DEFINES_MODULE' => 'YES' }
end
