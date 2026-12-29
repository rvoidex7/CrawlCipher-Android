package com.crawlcipher.wrapper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DpadLayoutTest {
    private fun source(path: String): String {
        val local = File(path)
        val file = if (local.isFile) local else File("app", path)
        assertTrue("missing $path", file.isFile)
        return file.readText()
    }

    @Test
    fun dpadIsSingleRootChildAnchoredToBottomStart() {
        val xml = source("src/main/res/layout/activity_main.xml")
        assertEquals(1, xml.split("android:id=\"@+id/dpad\"").size - 1)
        val block = xml.substringAfter("android:id=\"@+id/dpad\"").substringBefore("/>")
        assertTrue(block.contains("android:layout_gravity=\"bottom|start\""))
        assertTrue(block.contains("android:background=\"@drawable/dpad\""))
        assertTrue("dpad must not be nested under bottomControls",
            xml.indexOf("@+id/dpad") < xml.indexOf("@+id/bottomControls"))
    }

    @Test
    fun debugPanelHasAllDpadSliders() {
        val xml = source("src/main/res/layout/activity_main.xml")
        for (id in listOf("dpadSizeSlider", "dpadXSlider", "dpadYSlider",
                "dpadSizeValue", "dpadXValue", "dpadYValue")) {
            assertTrue("missing $id", xml.contains("android:id=\"@+id/$id\""))
        }
    }

    @Test
    fun dpadLayoutDoesNotDependOnLateinitInitializationOrder() {
        val kt = source("src/main/java/com/crawlcipher/wrapper/MainActivity.kt")
        val body = kt.substringAfter("private fun applyDpadLayout").substringBefore("private fun setupDpadSliders")
        assertTrue("resolve the view directly so onCreate order cannot crash",
            body.contains("findViewById<View>(R.id.dpad)"))
    }

    @Test
    fun vectorArtHasNoEmptyBorder() {
        val xml = source("src/main/res/drawable/dpad.xml")
        assertTrue(xml.contains("android:viewportWidth=\"270\""))
        assertTrue(xml.contains("android:viewportHeight=\"270\""))
        val coords = Regex("android:pathData=\"([^\"]+)\"").findAll(xml)
            .flatMap { Regex("-?\\d+(?:\\.\\d+)?").findAll(it.groupValues[1]) }
            .map { it.value.toFloat() }.toList()
        assertTrue("expected pad tips at viewport edges", coords.min()!! <= 3f && coords.max()!! >= 267f)
    }

    @Test
    fun defaultPadPlacementIs214x0x27() {
        val kt = source("src/main/java/com/crawlcipher/wrapper/MainActivity.kt")
        assertTrue(kt.contains("private const val PAD_SIZE_DP = 214"))
        assertTrue(kt.contains("private const val PAD_X_DP = 0"))
        assertTrue(kt.contains("private const val PAD_Y_DP = 27"))
        val xml = source("src/main/res/layout/activity_main.xml")
        val block = xml.substringAfter("android:id=\"@+id/dpad\"").substringBefore("/>")
        assertTrue(block.contains("android:layout_width=\"214dp\""))
        assertTrue(block.contains("android:layout_marginBottom=\"27dp\""))
    }

    @Test
    fun offsetSlidersGrowWithPadSize() {
        val kt = source("src/main/java/com/crawlcipher/wrapper/MainActivity.kt")
        val body = kt.substringAfter("private fun setupDpadSliders").substringBefore("@SuppressLint")
        assertTrue(body.contains("xSlider.max = size"))
        assertTrue(body.contains("ySlider.max = size"))
    }
}
