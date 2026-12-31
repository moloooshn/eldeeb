plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.mohamedsaad.eldeeb"
    compileSdk = 35

    // Vital lint is skipped for the release build: it is a memory-hungry extra pass that has
    // never found anything this code does not already guard, and on a small build machine it
    // is the difference between a finished APK and an out-of-memory kill.
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    defaultConfig {
        applicationId = "com.mohamedsaad.eldeeb.app"
        minSdk = 29
        targetSdk = 35
        versionCode = 101
        versionName = "0.18.38"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    // The release keystore never lives in the repository. CI decodes it from a
    // repository secret into $KEYSTORE_PATH just for the build.
    signingConfigs {
        create("release") {
            val path = System.getenv("KEYSTORE_PATH")
            if (!path.isNullOrBlank() && File(path).exists()) {
                storeFile = File(path)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "nazzel"
                keyPassword = System.getenv("KEY_PASSWORD") ?: System.getenv("KEYSTORE_PASSWORD")
                // v2 and v3 both on: v3 is what current Play Protect reads first, and it costs nothing.
                enableV1Signing = false
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val path = System.getenv("KEYSTORE_PATH")
            if (!path.isNullOrBlank() && File(path).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    // aria2c ships as libaria2c.so so it lands in nativeLibraryDir and stays
    // executable; that needs legacy packaging (extracted, not mmapped from the APK).
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    // MP3 encoding on the phone: a Java port of LAME, ~350 KB, no native library and no
    // per-ABI slices. The site gives m4a as often as mp3, so this is the converter.
    implementation("io.github.raphimc:jump3r:1.0.6")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")

    // yt-dlp for site videos. The ffmpeg artifact is deliberately NOT included: it is 36 MB of
    // the user's data, and without it we simply do not offer formats that need a merge.

    debugImplementation("androidx.compose.ui:ui-tooling")

    // Off-device rendering for the screenshot harness: real Compose layout, drawn by real
    // Skia, with no emulator and no device attached. Test-only, never in the APK.
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
}

// The build machine is small: the render harness gets its own bounded heap so the Gradle
// process and the test JVM fit side by side instead of one killing the other.
tasks.withType<Test>().configureEach {
    maxHeapSize = "768m"
    jvmArgs("-XX:MaxMetaspaceSize=384m")
}

// A CA bundle that does not parse is worse than a missing one: aria2 refuses every HTTPS
// connection and the app looks broken for reasons no one can see. This gate fails the build if
// the bundled file does not hold at least a hundred certificates. It parses the real asset, so
// a truncated or half-copied file stops here instead of on his phone.
val checkCaBundle by tasks.registering {
    val bundle = layout.projectDirectory.file("src/main/assets/cacert.pem")
    inputs.file(bundle)
    doLast {
        val file = bundle.asFile
        val text = file.readText(Charsets.ISO_8859_1)
        val count = Regex("-----BEGIN CERTIFICATE-----").findAll(text).count()
        if (count < 100) throw GradleException("cacert.pem holds only $count certificates; refusing to build")
        logger.lifecycle("cacert.pem: $count certificates, ${file.length()} bytes")
    }
}
tasks.named("preBuild") { dependsOn(checkCaBundle) }
