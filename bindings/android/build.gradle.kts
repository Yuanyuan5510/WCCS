// WCCS Android library: Prefab AAR publishing (work1.md section 3.1).
// SPDX-License-Identifier: Apache-2.0
import org.gradle.api.publish.maven.MavenPublication

plugins {
    id("com.android.library") version "8.6.1"
    `maven-publish`
}

android {
    namespace = "io.github.yuanyuan5510.wccs"
    compileSdk = 35
    ndkVersion = "27.0.12077973"

    defaultConfig {
        minSdk = 23
        ndk { abiFilters += listOf("arm64-v8a", "x86_64", "armeabi-v7a") }
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Prefab exposes a CMake config so downstream native code can use
    // find_package(wccs REQUIRED CONFIG) without copying headers or .so files.
    // AGP 8.x: publishing is a build feature, and the exported module is
    // declared under android.prefab. The old android.prefabPublishing { }
    // block no longer exists in the Kotlin DSL.
    buildFeatures {
        prefab = true
        prefabPublishing = true
    }
    prefab {
        create("wccs") {
            headers = "src/main/cpp/vendor/include"
        }
    }

    externalNativeBuild {
        cmake { path = file("src/main/cpp/CMakeLists.txt") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

dependencies {
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
}

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "io.github.yuanyuan5510"
            artifactId = "wccs-android"
            version = "1.0.3"
            pom {
                name.set("WCCS Android")
                description.set("Prefab AAR for the WCCS weighted credit-cooldown sampler")
                url.set("https://github.com/Yuanyuan5510/WCCS")
                licenses {
                    license {
                        name.set("Apache-2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }
            }
            afterEvaluate { from(components["release"]) }
        }
    }
    repositories {
        maven { url = uri(layout.buildDirectory.dir("repo").get().asFile) }
    }
}
