package com.crawlcipher.wrapper

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.StandardCharsets

class SessionSignalParserTest {
    private fun ByteArray.text() = String(this, StandardCharsets.US_ASCII)

    @Test
    fun extractsSignalsAndKeepsTerminalOutputAcrossChunkSplits() {
        val signals = mutableListOf<Pair<String, String>>()
        val output = mutableListOf<ByteArray>()
        val parser = SessionSignalParser { key, value -> signals += key to value }
        val emit: (ByteArray) -> Unit = { output += it }

        val stream = "\u001B]CC;P=0\u0007" +
            "\u001B[?25lhello" +
            "\u001B]CC;U=splash\u0007" +
            "\u001B[A" +
            "\u001B]CC;P=1\u0007" +
            "\u001B]CC;A=219:1\u0007" +
            "\u001B]CC;A=0:0\u0007world"

        for (start in stream.indices step 3) {
            val end = minOf(start + 3, stream.length)
            parser.consume(stream.substring(start, end).toByteArray(StandardCharsets.US_ASCII), emit)
        }

        assertEquals(
            listOf("P" to "0", "U" to "splash", "P" to "1", "A" to "219:1", "A" to "0:0"),
            signals
        )
        assertEquals("\u001B[?25lhello\u001B[Aworld", output.joinToString("") { it.text() })
    }
}
