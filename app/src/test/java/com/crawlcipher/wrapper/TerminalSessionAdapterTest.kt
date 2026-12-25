package com.crawlcipher.wrapper

import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.StandardCharsets

class TerminalSessionAdapterTest {
    @Test
    fun routesSizeAndInputToInProcessHost() {
        val written = mutableListOf<ByteArray>()
        var resized: Pair<Int, Int>? = null
        val session = TerminalSession(
            object : TerminalSession.Host {
                override fun write(data: ByteArray, offset: Int, count: Int) {
                    written += data.copyOfRange(offset, offset + count)
                }

                override fun resize(columns: Int, rows: Int) {
                    resized = columns to rows
                }
            },
            100,
            object : TerminalSessionClient {
                override fun onTextChanged(changedSession: TerminalSession) = Unit
                override fun onTitleChanged(changedSession: TerminalSession) = Unit
                override fun onSessionFinished(finishedSession: TerminalSession) = Unit
                override fun onCopyTextToClipboard(session: TerminalSession, text: String) = Unit
                override fun onPasteTextFromClipboard(session: TerminalSession) = Unit
                override fun onBell(session: TerminalSession) = Unit
                override fun onColorsChanged(session: TerminalSession) = Unit
                override fun onTerminalCursorStateChange(state: Boolean) = Unit
                override fun getTerminalCursorStyle(): Int? = null
                override fun logError(tag: String, message: String) = Unit
                override fun logWarn(tag: String, message: String) = Unit
                override fun logInfo(tag: String, message: String) = Unit
                override fun logDebug(tag: String, message: String) = Unit
                override fun logVerbose(tag: String, message: String) = Unit
                override fun logStackTraceWithMessage(tag: String, message: String, e: Exception) = Unit
                override fun logStackTrace(tag: String, e: Exception) = Unit
            }
        )

        session.updateSize(80, 24)
        assertEquals(80, session.emulator.mColumns)
        assertEquals(24, session.emulator.mRows)
        assertEquals(80 to 24, resized)
        session.updateSize(40, 12)
        assertEquals(40, session.emulator.mColumns)
        assertEquals(40 to 12, resized)

        session.write("ab".toByteArray(StandardCharsets.UTF_8), 0, 2)
        session.writeCodePoint(false, '✓'.code)
        assertEquals("ab", String(written[0], StandardCharsets.UTF_8))
        assertEquals("✓", String(written[1], StandardCharsets.UTF_8))
    }
}
