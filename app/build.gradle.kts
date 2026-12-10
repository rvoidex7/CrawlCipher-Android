import org.gradle.api.tasks.Exec
import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val rustProjectDir = rootProject.file("../CrawlCipher/CrawlCipher.Tui")
val rustLibraryOutput = rustProjectDir.resolve("target/aarch64-linux-android/release/libcrawlcipher_runtime.so")
val generatedRustJniRoot = layout.buildDirectory.dir("generated/rustJniLibs")
val generatedRustJniDir = generatedRustJniRoot.map { it.dir("arm64-v8a") }
val generatedRustLibrary = generatedRustJniDir.map { it.file("libcrawlcipher_runtime.so") }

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
                arguments += "-DRUST_RUNTIME_LIBRARY=${generatedRustLibrary.get().asFile.absolutePath}"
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

    sourceSets.getByName("main").jniLibs.srcDir(generatedRustJniRoot)
}

val buildRustAndroidRuntime by tasks.registering(Exec::class) {
    val ndkRoot = android.sdkDirectory.resolve("ndk/${android.ndkVersion}")
    val androidClang = ndkRoot.resolve(
        "toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android26-clang"
    )
    inputs.file(rustProjectDir.resolve("Cargo.toml"))
    inputs.file(rustProjectDir.resolve("Cargo.lock"))
    inputs.dir(rustProjectDir.resolve("src"))
    inputs.dir(rustProjectDir.resolve("assets"))
    outputs.file(generatedRustLibrary)

    environment("CC_aarch64_linux_android", androidClang.absolutePath)
    environment("CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER", androidClang.absolutePath)
    environment(
        "CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS",
        "-C link-arg=-Wl,-soname,libcrawlcipher_runtime.so"
    )
    commandLine(
        "cargo",
        "build",
        "--manifest-path",
        rustProjectDir.resolve("Cargo.toml").absolutePath,
        "--release",
        "--target",
        "aarch64-linux-android"
    )
    doLast {
        val destination = generatedRustLibrary.get().asFile
        destination.parentFile.mkdirs()
        rustLibraryOutput.copyTo(destination, overwrite = true)
    }
}

tasks.named("preBuild").configure {
    dependsOn(buildRustAndroidRuntime)
}

val verifyDebugNativeRuntime by tasks.registering {
    group = "verification"
    description = "Checks the APK contains the ARM64 PTY and Rust runtime libraries with required exports."
    dependsOn("assembleDebug")

    doLast {
        val apkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk").get().asFile
        val rustLibraryPath = "lib/arm64-v8a/libcrawlcipher_runtime.so"
        val ptyLibraryPath = "lib/arm64-v8a/libcrawlcipher_pty.so"

        ZipFile(apkFile).use { apk ->
            val rustEntry = checkNotNull(apk.getEntry(rustLibraryPath)) {
                "APK is missing $rustLibraryPath"
            }
            val ptyEntry = checkNotNull(apk.getEntry(ptyLibraryPath)) {
                "APK is missing $ptyLibraryPath"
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
                check(!dynamicSection.contains(rustProjectDir.absolutePath)) {
                    "PTY library contains a build-machine path in its dependencies"
                }
            } finally {
                check(ptyFile.delete()) { "Could not remove temporary PTY verification file: $ptyFile" }
            }
        }

        val rustLibrary = generatedRustLibrary.get().asFile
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
