package com.crawlcipher.wrapper

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.termux.terminal.TerminalSession
import com.termux.view.TerminalView

class MainActivity : AppCompatActivity() {
    private lateinit var terminalView: TerminalView
    private lateinit var terminalStatus: TextView
    private lateinit var terminalHost: TerminalHost
    private lateinit var terminalClients: TerminalClients
    private lateinit var terminalSession: TerminalSession
    private lateinit var debugLogPanel: View
    private lateinit var debugLogScroll: ScrollView
    private lateinit var debugLogView: TextView
    private lateinit var controlPanel: View
    private lateinit var dpad: View
    private var uiState = ""
    private var corePhase = 0

    companion object {
        private val PLAY_ONLY_BUTTONS = intArrayOf(
            R.id.controlSpace, R.id.controlF, R.id.controlP, R.id.controlR,
            R.id.controlX, R.id.controlC, R.id.controlEsc
        )
    }

    private val refreshLog = object : Runnable {
        override fun run() {
            if (!::debugLogScroll.isInitialized || debugLogPanel.visibility != View.VISIBLE) return
            val text = terminalHost.dumpDebugLog()
            if (debugLogView.text.toString() != text) {
                val atBottom = !debugLogScroll.canScrollVertically(1)
                debugLogView.text = text
                if (atBottom) {
                    debugLogScroll.post { debugLogScroll.fullScroll(View.FOCUS_DOWN) }
                }
            }
            debugLogScroll.postDelayed(this, 250L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        setContentView(R.layout.activity_main)
        hideSoftKeyboard()

        terminalView = findViewById(R.id.terminalView)
        terminalStatus = findViewById(R.id.terminalStatus)
        terminalClients = TerminalClients(terminalView)
        terminalSession = TerminalSession(
            object : TerminalSession.Host {
                override fun write(data: ByteArray, offset: Int, count: Int) {
                    terminalHost.send(data.copyOfRange(offset, offset + count))
                }

                override fun resize(columns: Int, rows: Int) {
                    terminalHost.resize(rows, columns)
                }
            },
            5000,
            terminalClients
        )
        terminalView.setTerminalViewClient(terminalClients)
        terminalView.attachSession(terminalSession)
        terminalClients.setFontSizeSp(12f)
        controlPanel = findViewById(R.id.controlPanel)
        dpad = findViewById(R.id.dpad)
        terminalView.requestFocus()

        terminalHost = TerminalHost(object : TerminalHost.Listener {
            override fun onOutput(bytes: ByteArray) {
                terminalSession.onOutput(bytes, bytes.size)
            }

            override fun onUiState(state: String) {
                runOnUiThread {
                    uiState = state
                    applyControlMode()
                }
            }

            override fun onCorePhase(phase: Int) {
                runOnUiThread {
                    corePhase = phase
                    applyControlMode()
                }
            }

            override fun onStatus(text: String) {
                runOnUiThread { showStatus(text) }
            }

            override fun onExit(exitCode: Int) {
                runOnUiThread {
                    if (exitCode == 0) {
                        finish()
                    } else {
                        showStatus("Runtime exited ($exitCode)")
                    }
                }
            }
        })

        if (BuildConfig.DEBUG) {
            debugLogPanel = findViewById(R.id.debugLogPanel)
            debugLogScroll = findViewById(R.id.debugLogScroll)
            debugLogView = findViewById(R.id.debugLogView)
            findViewById<Button>(R.id.showLog).setOnClickListener {
                val show = debugLogPanel.visibility != View.VISIBLE
                debugLogPanel.visibility = if (show) View.VISIBLE else View.GONE
                debugLogScroll.removeCallbacks(refreshLog)
                if (show) refreshLog.run()
                refocusTerminal()
            }
            findViewById<Button>(R.id.hideLog).setOnClickListener {
                debugLogPanel.visibility = View.GONE
                debugLogScroll.removeCallbacks(refreshLog)
                refocusTerminal()
            }
            findViewById<Button>(R.id.copyLog).setOnClickListener {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                if (clipboard != null) {
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText("CrawlCipher log", terminalHost.dumpDebugLog())
                    )
                    Toast.makeText(this, "Log copied", Toast.LENGTH_SHORT).show()
                }
                refocusTerminal()
            }
        } else {
            findViewById<Button>(R.id.showLog).visibility = View.GONE
        }

        findViewById<Button>(R.id.controlUp).setOnClickListener { sendControl("\u001B[A") }
        findViewById<Button>(R.id.controlDown).setOnClickListener { sendControl("\u001B[B") }
        findViewById<Button>(R.id.controlRight).setOnClickListener { sendControl("\u001B[C") }
        findViewById<Button>(R.id.controlLeft).setOnClickListener { sendControl("\u001B[D") }
        findViewById<Button>(R.id.controlUpLeft).setOnClickListener { sendControl("\u001B[A\u001B[D") }
        findViewById<Button>(R.id.controlUpRight).setOnClickListener { sendControl("\u001B[A\u001B[C") }
        findViewById<Button>(R.id.controlDownLeft).setOnClickListener { sendControl("\u001B[B\u001B[D") }
        findViewById<Button>(R.id.controlDownRight).setOnClickListener { sendControl("\u001B[B\u001B[C") }
        findViewById<Button>(R.id.controlSpace).setOnClickListener { sendControl(" ") }
        findViewById<Button>(R.id.controlF).setOnClickListener { sendControl("f") }
        findViewById<Button>(R.id.controlA).setOnClickListener { sendControl("a") }
        findViewById<Button>(R.id.controlZ).setOnClickListener { sendControl("z") }
        findViewById<Button>(R.id.controlP).setOnClickListener { sendControl("p") }
        findViewById<Button>(R.id.controlI).setOnClickListener { sendControl("i") }
        findViewById<Button>(R.id.controlX).setOnClickListener { sendControl("x") }
        findViewById<Button>(R.id.controlC).setOnClickListener { sendControl("c") }
        findViewById<Button>(R.id.controlU).setOnClickListener { sendControl("u") }
        findViewById<Button>(R.id.controlR).setOnClickListener { sendControl("r") }
        findViewById<Button>(R.id.controlSelect).setOnClickListener { sendControl("\r") }
        findViewById<Button>(R.id.controlEsc).setOnClickListener { sendControl("\u001B") }
        findViewById<Button>(R.id.controlM).setOnClickListener { sendControl("m") }
    }

    private fun applyControlMode() {
        val visible = uiState != "splash"
        controlPanel.visibility = if (visible) View.VISIBLE else View.GONE
        dpad.visibility = if (visible) View.VISIBLE else View.GONE
        val inventory = uiState == "inventory"
        for (id in PLAY_ONLY_BUTTONS) {
            findViewById<View>(id).visibility = if (inventory) View.GONE else View.VISIBLE
        }
        findViewById<Button>(R.id.controlSelect).text = if (inventory) "EQUIP" else "ENTER"
        findViewById<Button>(R.id.controlI).text = if (inventory) "CLOSE" else "I"
        findViewById<Button>(R.id.controlU).text = if (inventory) "UNEQUIP" else "U"
        findViewById<View>(R.id.controlM).visibility =
            if (corePhase == 2 || corePhase == 3) View.VISIBLE else View.GONE
    }

    override fun onStart() {
        super.onStart()
        terminalView.post { startRuntime() }
    }

    private fun startRuntime() {
        terminalView.updateSize()
        val emulator = terminalSession.emulator ?: return
        terminalHost.start(emulator.mRows, emulator.mColumns)
    }

    override fun onDestroy() {
        if (::debugLogScroll.isInitialized) {
            debugLogScroll.removeCallbacks(refreshLog)
        }
        terminalHost.stop()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            refocusTerminal()
        }
    }

    private fun showStatus(text: String) {
        terminalStatus.text = text
        terminalStatus.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
    }

    private fun sendControl(payload: String) {
        terminalHost.send(payload)
        refocusTerminal()
    }

    private fun refocusTerminal() {
        terminalView.requestFocus()
        hideSoftKeyboard()
    }

    private fun hideSoftKeyboard() {
        if (!::terminalView.isInitialized) return
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(terminalView.windowToken, 0)
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
