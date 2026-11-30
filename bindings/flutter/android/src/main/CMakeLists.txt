# Builds libwccs.so for the Flutter Android plugin.
# SPDX-License-Identifier: Apache-2.0
cmake_minimum_required(VERSION 3.10)
project(wccs_flutter C)

set(CMAKE_C_STANDARD 99)
set(CMAKE_C_STANDARD_REQUIRED ON)

# android/src/main -> bindings/flutter
add_library(wccs SHARED ../../../src/wccs.c)
target_include_directories(wccs PRIVATE ../../../src)

# Android 15+ uses 16 KB pages; an unaligned .so fails to load.
target_link_options(wccs PRIVATE
    "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384")

set_target_properties(wccs PROPERTIES OUTPUT_NAME wccs)
