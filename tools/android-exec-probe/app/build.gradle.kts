plugins {
    id("com.android.application")
}

android {
    namespace = "dev.stonedmodder.execprobe"
    compileSdk = 34
    ndkVersion = "26.3.11579264"

    defaultConfig {
        applicationId = "dev.stonedmodder.execprobe"
        minSdk = 29          // 29 is where Android started refusing app-mapped executable memory
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        ndk {
            // x86_64 so the emulator can answer too; the verdict about executing mapped memory is
            // the same policy on both ABIs, but see the report for what each one said.
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}
