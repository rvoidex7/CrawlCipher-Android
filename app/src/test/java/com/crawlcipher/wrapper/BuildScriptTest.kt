package com.crawlcipher.wrapper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BuildScriptTest {
    private fun rootFile(name: String): File {
        val local = File("..", name)
        return if (local.isFile) local else File(name)
    }

    @Test
    fun oneHiddenCoreScriptAndOneMergedPublicBuilder() {
        val core = rootFile(".build-core-android.sh")
        val public = rootFile("build-wrapper.sh")
        assertTrue(core.isFile)
        assertTrue(rootFile(".gitignore").readText().contains("/.build-core-android.sh"))
        assertFalse(rootFile(".build-android-local.sh").exists())

        val coreText = core.readText()
        assertTrue(coreText.contains("dotnet publish"))
        assertTrue(coreText.contains("cargo build"))
        assertTrue(coreText.contains("libCrawlCipher.Core.so"))

        val publicText = public.readText()
        assertFalse(publicText.contains("/usr/lib/jvm"))
        assertFalse(publicText.contains("dotnet publish"))
        assertFalse(publicText.contains("cargo build"))
        assertTrue(publicText.contains("libCrawlCipher.Core.so"))
        assertTrue(publicText.contains("libcrawlcipher_runtime.so"))
        assertTrue(publicText.contains(":app:testDebugUnitTest"))
        assertTrue(publicText.contains("Select target"))
    }
}
