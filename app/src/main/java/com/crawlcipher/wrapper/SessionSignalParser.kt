package com.crawlcipher.wrapper

import java.nio.charset.StandardCharsets

/** Strips in-band \x1b]CC;<key>=<value>\x07 signals from PTY output before terminal rendering. */
class SessionSignalParser(
    private val onSignal: (String, String) -> Unit
) {
    private val prefix = "\u001B]CC;".toByteArray(StandardCharsets.US_ASCII)
    private var pendingPrefix = ByteArray(0)
    private var inFrame = false
    private val frame = StringBuilder()

    fun consume(bytes: ByteArray, emitOutput: (ByteArray) -> Unit) {
        val initialMatched = pendingPrefixMatch()
        val data = if (pendingPrefix.isEmpty()) bytes else pendingPrefix + bytes
        pendingPrefix = ByteArray(0)
        var normalStart = 0
        var matched = initialMatched
        var i = 0

        while (i < data.size) {
            if (inFrame) {
                when {
                    data[i] == 0x07.toByte() -> {
                        val text = frame.toString()
                        val eq = text.indexOf('=')
                        if (eq > 0) onSignal(text.substring(0, eq), text.substring(eq + 1))
                        frame.setLength(0)
                        inFrame = false
                        normalStart = i + 1
                    }
                    frame.length < 32 -> frame.append(data[i].toInt().toChar())
                    else -> {
                        frame.setLength(0)
                        inFrame = false
                        normalStart = i
                    }
                }
                i++
                continue
            }

            if (data[i] == prefix[matched]) {
                matched++
                i++
                if (matched == prefix.size) {
                    val frameStart = i - prefix.size
                    if (frameStart > normalStart) emitOutput(data.copyOfRange(normalStart, frameStart))
                    normalStart = maxOf(normalStart, frameStart)
                    inFrame = true
                    matched = 0
                }
                continue
            }

            if (matched > 0) {
                matched = 0
                if (data[i] == prefix[0]) continue
            }
            i++
        }

        if (!inFrame) {
            val normalEnd = data.size - matched
            if (normalEnd > normalStart) emitOutput(data.copyOfRange(normalStart, normalEnd))
            pendingPrefix = data.copyOfRange(normalEnd, data.size)
        }
    }

    private fun pendingPrefixMatch(): Int {
        val count = pendingPrefix.size
        for (i in 0 until count) {
            if (pendingPrefix[i] != prefix[i]) return 0
        }
        return count
    }
}
