plugins {
    id("com.android.library")
}

android {
    namespace = "studio.hypertext.curfew.llm"
    compileSdk { version = release(37) }
    // The NDK and CMake versions this module builds with. The Android Gradle Plugin installs both
    // through the SDK licenses the Studio toolchain already accepts.
    ndkVersion = "30.0.14904198"

    defaultConfig {
        minSdk = 33
        consumerProguardFiles("consumer-rules.pro")
        externalNativeBuild {
            cmake {
                // Phones and the Apple-silicon emulators are arm64. Other ABIs build no library,
                // and LlamaRuntime reports that the phone has no floor model.
                abiFilters += "arm64-v8a"
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }
}
