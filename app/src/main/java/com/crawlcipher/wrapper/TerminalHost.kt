package com.crawlcipher.wrapper

import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

class TerminalHost(
    private val listener: Listener
) {
    interface Listener {
        fun onOutput(bytes: ByteArray)
        fun onUiState(state: String)
        fun onCorePhase(phase: Int)
        fun onMoveAvailability(mask: Int, canStrike: Boolean)
        fun onStatus(text: String)
        fun onExit(exitCode: Int)
    }

    private val debugLog = if (BuildConfig.DEBUG) RuntimeDebugLog() else null
    private val signalParser = SessionSignalParser { key, value ->
        when (key) {
            "P" -> {
                debugLog?.add("state", "Core session phase $value")
                listener.onCorePhase(value.toIntOrNull() ?: 0)
            }
            "U" -> {
                debugLog?.add("state", "UI state $value")
                listener.onUiState(value)
            }
            "A" -> {
                val parts = value.split(':')
                val mask = parts[0].toIntOrNull() ?: 0
                val canStrike = parts.getOrNull(1) == "1"
                debugLog?.add("state", "Move availability $mask:$canStrike")
                listener.onMoveAvailability(mask, canStrike)
            }
        }
    }
    private val lock = Any()
    private var session: PtySession? = null

    fun start(rows: Int = 24, cols: Int = 80) {
        synchronized(lock) {
            if (session != null) {
                return
            }
        }

        val launchedSession = try {
            PtySession.start(
                rows = rows,
                cols = cols
            )
        } catch (error: Exception) {
            val message = "Failed to start in-process Rust runtime: ${error.message}"
            listener.onStatus(message)
            debugLog?.add("error", message)
            return
        }

        synchronized(lock) {
            session = launchedSession
        }

        debugLog?.add("runtime", "Started the Rust TUI through the app's native library")

        thread(name = "runtime-output-reader", isDaemon = true) {
            readOutput(launchedSession)
        }
        thread(name = "runtime-exit-waiter", isDaemon = true) {
            val exitCode = launchedSession.waitFor()
            debugLog?.add("exit", "Runtime exited with code $exitCode")
            listener.onExit(exitCode)
            synchronized(lock) {
                if (session == launchedSession) {
                    session = null
                }
            }
            launchedSession.close()
        }
    }

    fun send(text: String) {
        send(text.toByteArray(StandardCharsets.UTF_8))
    }

    fun send(bytes: ByteArray) {
        val activeSession = synchronized(lock) { session } ?: return
        val writeResult = activeSession.write(bytes)
        if (writeResult < 0) {
            listener.onStatus("Failed to send input to runtime")
            debugLog?.add("error", "Input write failed")
        }
    }

    fun resize(rows: Int, cols: Int) {
        val activeSession = synchronized(lock) { session } ?: return
        activeSession.resize(rows, cols)
    }

    fun dumpDebugLog(): String = debugLog?.dump().orEmpty()

    fun stop() {
        val activeSession = synchronized(lock) {
            val current = session
            session = null
            current
        } ?: return

        activeSession.stop()
        debugLog?.add("runtime", "Runtime stop requested")
    }

    private fun readOutput(activeSession: PtySession) {
        val buffer = ByteArray(4096)
        while (true) {
            val readCount = activeSession.read(buffer)
            if (readCount < 0) {
                return
            }
            if (readCount > 0) {
                signalParser.consume(buffer.copyOfRange(0, readCount), listener::onOutput)
            }
        }
    }
}
