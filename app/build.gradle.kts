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

    buildFeatures {
        buildConfig = true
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

    sourceSets {
        getByName("main") {
            java.srcDir(rootProject.projectDir.resolve("vendor/termux/terminal-emulator/src/main/java"))
            java.srcDir(rootProject.projectDir.resolve("vendor/termux/terminal-view/src/main/java"))
            res.srcDir(rootProject.projectDir.resolve("vendor/termux/terminal-view/src/main/res"))
        }
    }

}

val verifyCrawlCipherLibraries by tasks.registering {
    group = "verification"
    description = "Checks that the developer-provided CrawlCipher ARM64 libraries are present."
    val rust = rustLibrary
    val csharp = nativeLibraryDir.resolve("libCrawlCipher.Core.so")
    inputs.files(rust, csharp)

    doLast {
        check(rust.isFile) {
            "Missing ${rust.absolutePath}. Build CrawlCipher's Android libraries and copy libcrawlcipher_runtime.so into app/src/main/jniLibs/arm64-v8a/."
        }
        check(csharp.isFile) {
            "Missing ${csharp.absolutePath}. Build CrawlCipher's Android libraries and copy libCrawlCipher.Core.so into app/src/main/jniLibs/arm64-v8a/."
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
    val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
    val csharpTmp = layout.buildDirectory.file("tmp/verifyDebugNativeRuntime/libCrawlCipher.Core.so").get().asFile
    val ptyTmp = layout.buildDirectory.file("tmp/verifyDebugNativeRuntime/libcrawlcipher_pty.so").get().asFile
    val rustLib = rustLibrary
    val rootDirPath = rootProject.projectDir.absolutePath

    doLast {
        val rustLibraryPath = "lib/arm64-v8a/libcrawlcipher_runtime.so"
        val ptyLibraryPath = "lib/arm64-v8a/libcrawlcipher_pty.so"
        val csharpLibraryPath = "lib/arm64-v8a/libCrawlCipher.Core.so"

        ZipFile(apkFile).use { apk ->
            val rustEntry = checkNotNull(apk.getEntry(rustLibraryPath)) {
                "APK is missing $rustLibraryPath"
            }
            val ptyEntry = checkNotNull(apk.getEntry(ptyLibraryPath)) {
                "APK is missing $ptyLibraryPath"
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

            csharpTmp.parentFile.mkdirs()
            apk.getInputStream(csharpEntry).use { input ->
                csharpTmp.outputStream().use(input::copyTo)
            }
            try {
                val csharpElfHeader = csharpTmp.inputStream().use { it.readNBytes(20) }
                check(
                    csharpElfHeader.size == 20 &&
                        csharpElfHeader.sliceArray(0..3).contentEquals(byteArrayOf(0x7f, 0x45, 0x4c, 0x46)) &&
                        (csharpElfHeader[18].toInt() and 0xff) == 183 &&
                        (csharpElfHeader[19].toInt() and 0xff) == 0
                ) {
                    "C# runtime is not an AArch64 ELF shared library"
                }

                val nm = ProcessBuilder("nm", "-D", "--defined-only", csharpTmp.absolutePath)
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
                check(csharpTmp.delete()) { "Could not remove temporary C# verification file: $csharpTmp" }
            }

            ptyTmp.parentFile.mkdirs()
            apk.getInputStream(ptyEntry).use { input ->
                ptyTmp.outputStream().use(input::copyTo)
            }
            try {
                val readelf = ProcessBuilder("readelf", "-d", ptyTmp.absolutePath)
                    .redirectErrorStream(true)
                    .start()
                val dynamicSection = readelf.inputStream.bufferedReader().use { it.readText() }
                check(readelf.waitFor() == 0) { "Could not inspect PTY library dependencies: $dynamicSection" }
                check(dynamicSection.contains("Shared library: [libcrawlcipher_runtime.so]")) {
                    "PTY library must depend on the packaged Rust library by SONAME: $dynamicSection"
                }
                check(!dynamicSection.contains(rootDirPath)) {
                    "PTY library contains a build-machine path in its dependencies"
                }
            } finally {
                check(ptyTmp.delete()) { "Could not remove temporary PTY verification file: $ptyTmp" }
            }
        }

        val nm = ProcessBuilder("nm", "-D", rustLib.absolutePath)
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
