plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "dev.stonedmodder.colosseum"
    compileSdk = 34
    ndkVersion = "29.0.14206865"

    defaultConfig {
        // The game core is 32-bit by necessity: the decomp's structures are ILP32 (its own host
        // target is x86_64-linux-gnux32) and a 0x4C-byte layout assert breaks under arm64. A
        // 64-bit process cannot dlopen a 32-bit library at all, which is why Play died with
        // "libsms_port.so was not loaded" while the instrumented test — an armv7 process — ran it
        // happily. Declaring the app 32-bit is what makes the two agree.
        ndk { abiFilters += listOf("armeabi-v7a") }
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }

        applicationId = "dev.stonedmodder.colosseum"
        minSdk = 30
        targetSdk = 34
        versionCode = 1
        versionName = "0.0.1"
        resourceConfigurations += listOf("en")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    composeOptions {
        // Pinned to Kotlin 1.9.24; must move with the Kotlin version, not the BOM.
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Sideload-only build. A published APK is signed with a release key supplied through
            // the environment (ORRE_KEYSTORE, ORRE_KEYSTORE_PASSWORD, ORRE_KEY_ALIAS,
            // ORRE_KEY_PASSWORD); with none set — a fresh clone, CI without secrets — it falls
            // back to the debug key so `assembleRelease` still gives an installable APK.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (System.getenv("ORRE_KEYSTORE") != null)
                signingConfigs.create("release") {
                    storeFile = file(System.getenv("ORRE_KEYSTORE"))
                    storePassword = System.getenv("ORRE_KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("ORRE_KEY_ALIAS") ?: "orre"
                    keyPassword = System.getenv("ORRE_KEY_PASSWORD")
                }
            else signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-Xjvm-default=all")
    }

    packaging {
        jniLibs.keepDebugSymbols += "**/libsms_port.so"
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.kotlin_module",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE*",
                "META-INF/NOTICE*"
            )
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.window:window:1.3.0")
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
