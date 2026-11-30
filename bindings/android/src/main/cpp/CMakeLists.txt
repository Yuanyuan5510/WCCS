# Gradle / CMake entry point for the Android Prefab AAR.
# SPDX-License-Identifier: Apache-2.0
#
# The C sources under vendor/ are byte-for-byte copies of the repository's
# single source of truth (src/wccs.c + include/wccs.h). They are kept here so
# the published AAR is self-contained. tools/sync_native_sources.py refreshes
# them and CI fails if they drift.
cmake_minimum_required(VERSION 3.22.1)
project(wccs_jni C)

set(CMAKE_C_STANDARD 99)
set(CMAKE_C_STANDARD_REQUIRED ON)

add_library(wccs SHARED
    wccs_jni.c
    vendor/src/wccs.c)

target_include_directories(wccs PRIVATE vendor/include)
target_compile_options(wccs PRIVATE -Wall -Wextra -O2)

# Android 15+ devices use 16 KB memory pages. An unaligned .so fails to load.
# NDK r28+ defaults to 16 KB, but declaring it explicitly keeps older NDKs
# (and future downgrades) safe. work1.md section 3.1.
if (ANDROID)
    target_link_options(wccs PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,-z,common-page-size=16384")
endif()

# wccs.h is published through prefabPublishing in build.gradle.kts, so a
# downstream CMake project can simply use find_package(wccs REQUIRED CONFIG).
set_target_properties(wccs PROPERTIES
    C_VISIBILITY_PRESET default
    OUTPUT_NAME wccs)
