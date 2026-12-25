import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val nativeLibraryDir = file("src/main/jniLibs/arm64-v8a")
val rustLibrary = nativeLibraryDir.resolve("libcrawlcipher_runtime.so")

android {
    namespace = "com.crawlcipher.wrapper"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.crawlcipher.wrapper"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        ndk {
            abiFilters += "arm64-v8a"
        }

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += "-DRUST_RUNTIME_LIBRARY=${rustLibrary.absolutePath}"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

}

val verifyCrawlCipherLibraries by tasks.registering {
    group = "verification"
    description = "Checks that the developer-provided CrawlCipher ARM64 libraries are present."

    inputs.files(
        rustLibrary,
        nativeLibraryDir.resolve("libCrawlCipher.Core.so")
    )

    doLast {
        check(rustLibrary.isFile) {
            "Missing ${rustLibrary.absolutePath}. Build CrawlCipher's Android libraries and copy libcrawlcipher_runtime.so into app/src/main/jniLibs/arm64-v8a/."
        }
        val csharpLibrary = nativeLibraryDir.resolve("libCrawlCipher.Core.so")
        check(csharpLibrary.isFile) {
            "Missing ${csharpLibrary.absolutePath}. Build CrawlCipher's Android libraries and copy libCrawlCipher.Core.so into app/src/main/jniLibs/arm64-v8a/."
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(verifyCrawlCipherLibraries)
}

val verifyDebugNativeRuntime by tasks.registering {
    group = "verification"
    description = "Checks the APK contains the ARM64 PTY and Rust runtime libraries with required exports."
    dependsOn("assembleDebug")

    doLast {
        val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
        val rustLibraryPath = "lib/arm64-v8a/libcrawlcipher_runtime.so"
        val ptyLibraryPath = "lib/arm64-v8a/libcrawlcipher_pty.so"
        val termLibraryPath = "lib/arm64-v8a/libcrawlcipher_term.so"
        val csharpLibraryPath = "lib/arm64-v8a/libCrawlCipher.Core.so"

        ZipFile(apkFile).use { apk ->
            val rustEntry = checkNotNull(apk.getEntry(rustLibraryPath)) {
                "APK is missing $rustLibraryPath"
            }
            val ptyEntry = checkNotNull(apk.getEntry(ptyLibraryPath)) {
                "APK is missing $ptyLibraryPath"
            }
            val termEntry = checkNotNull(apk.getEntry(termLibraryPath)) {
                "APK is missing $termLibraryPath"
            }
            val termElfHeader = apk.getInputStream(termEntry).use { it.readNBytes(20) }
            check(
                termElfHeader.size == 20 &&
                    termElfHeader.sliceArray(0..3).contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46)) &&
                    (termElfHeader[18].toInt() and 0xff) == 183 &&
                    (termElfHeader[19].toInt() and 0xff) == 0
            ) {
                "Terminal library is not an AArch64 ELF shared library"
            }
            val csharpEntry = checkNotNull(apk.getEntry(csharpLibraryPath)) {
                "APK is missing $csharpLibraryPath"
            }

            val elfHeader = apk.getInputStream(rustEntry).use { it.readNBytes(20) }
            check(
                elfHeader.size == 20 &&
                    elfHeader.sliceArray(0..3).contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46)) &&
                    (elfHeader[18].toInt() and 0xff) == 183 &&
                    (elfHeader[19].toInt() and 0xff) == 0
            ) {
                "Rust runtime is not an AArch64 ELF shared library"
            }

            val csharpFile = layout.buildDirectory.file("tmp/verifyDebugNativeRuntime/libCrawlCipher.Core.so").get().asFile
            csharpFile.parentFile.mkdirs()
            apk.getInputStream(csharpEntry).use { input ->
                csharpFile.outputStream().use(input::copyTo)
            }
            try {
                val csharpElfHeader = csharpFile.inputStream().use { it.readNBytes(20) }
                check(
                    csharpElfHeader.size == 20 &&
                        csharpElfHeader.sliceArray(0..3).contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46)) &&
                        (csharpElfHeader[18].toInt() and 0xff) == 183 &&
                        (csharpElfHeader[19].toInt() and 0xff) == 0
                ) {
                    "C# runtime is not an AArch64 ELF shared library"
                }

                val nm = ProcessBuilder("nm", "-D", "--defined-only", csharpFile.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val csharpSymbols = nm.inputStream.bufferedReader().use { it.readText() }
                check(nm.waitFor() == 0) {
                    "Could not inspect C# runtime exports with nm: $csharpSymbols"
                }
                listOf(
                    "CreateGame",
                    "DestroyGame",
                    "Update",
                    "GetSimulationState",
                    "ProcessInput",
                    "GetPlayerState",
                    "GetGridCells",
                    "GetBackpack",
                    "EquipItemFFI",
                    "UnequipItemFFI",
                    "GetReplayHash",
                    "SetGameModeFFI"
                ).forEach { symbol ->
                    check(csharpSymbols.lineSequence().any {
                        it.substringAfterLast(' ').substringBefore("@@") == symbol
                    }) {
                        "C# runtime is missing required Rust FFI export: $symbol"
                    }
                }
            } finally {
                check(csharpFile.delete()) { "Could not remove temporary C# verification file: $csharpFile" }
            }

            val ptyFile = layout.buildDirectory.file("tmp/verifyDebugNativeRuntime/libcrawlcipher_pty.so").get().asFile
            ptyFile.parentFile.mkdirs()
            apk.getInputStream(ptyEntry).use { input ->
                ptyFile.outputStream().use(input::copyTo)
            }
            try {
                val readelf = ProcessBuilder("readelf", "-d", ptyFile.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val dynamicSection = readelf.inputStream.bufferedReader().use { it.readText() }
                check(readelf.waitFor() == 0) { "Could not inspect PTY library dependencies: $dynamicSection" }
                check(dynamicSection.contains("Shared library: [libcrawlcipher_runtime.so]")) {
                    "PTY library must depend on the packaged Rust library by SONAME: $dynamicSection"
                }
                check(!dynamicSection.contains(rootProject.projectDir.absolutePath)) {
                    "PTY library contains a build-machine path in its dependencies"
                }
            } finally {
                check(ptyFile.delete()) { "Could not remove temporary PTY verification file: $ptyFile" }
            }
        }

        val nm = ProcessBuilder("nm", "-D", rustLibrary.absolutePath)
            .redirectErrorStream(true)
            .start()
        val symbols = nm.inputStream.bufferedReader().use { it.readText() }
        check(nm.waitFor() == 0) { "Could not inspect Rust runtime exports with nm: $symbols" }

        listOf("crawlcipher_run", "crawlcipher_request_stop", "crawlcipher_reset_stop")
            .forEach { symbol ->
                check(symbols.lineSequence().any { it.substringAfterLast(' ').trim() == symbol }) {
                    "Rust runtime is missing required JNI bridge export: $symbol"
                }
            }
    }
}

tasks.matching { it.name == "testDebugUnitTest" }.configureEach {
    dependsOn(verifyDebugNativeRuntime)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.constraintlayout)

    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}
