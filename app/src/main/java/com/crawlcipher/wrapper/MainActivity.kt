package com.crawlcipher.wrapper

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.MotionEvent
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
    private lateinit var bottomControls: View
    private lateinit var dpad: View
    private lateinit var topRightControls: View
    private var uiState = ""
    private var corePhase = 0

    companion object {
        private val PLAY_BUTTONS = intArrayOf(
            R.id.controlSpace, R.id.controlF, R.id.controlI
        )
        private val INVENTORY_ONLY_BUTTONS = intArrayOf(
            R.id.controlClose, R.id.controlU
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
        bottomControls = findViewById(R.id.bottomControls)
        dpad = findViewById(R.id.dpad)
        topRightControls = findViewById(R.id.topRightControls)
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

        val escButton = findViewById<Button>(R.id.controlEsc)
        escButton.setOnClickListener { sendControl("\u001B") }

        if (BuildConfig.DEBUG) {
            debugLogPanel = findViewById(R.id.debugLogPanel)
            debugLogScroll = findViewById(R.id.debugLogScroll)
            debugLogView = findViewById(R.id.debugLogView)
            escButton.setOnLongClickListener {
                val show = debugLogPanel.visibility != View.VISIBLE
                debugLogPanel.visibility = if (show) View.VISIBLE else View.GONE
                debugLogScroll.removeCallbacks(refreshLog)
                if (show) refreshLog.run()
                refocusTerminal()
                true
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
        findViewById<Button>(R.id.controlP).setOnClickListener { sendControl("p") }
        findViewById<Button>(R.id.controlI).setOnClickListener { sendControl("i") }
        findViewById<Button>(R.id.controlClose).setOnClickListener { sendControl("i") }
        findViewById<Button>(R.id.controlU).setOnClickListener { sendControl("u") }
        findViewById<Button>(R.id.controlRestart).setOnClickListener { sendControl("r") }
        findViewById<Button>(R.id.controlSelect).setOnClickListener { sendControl("\r") }
        findViewById<Button>(R.id.controlM).setOnClickListener { sendControl("m") }
        setupFocusStrip()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupFocusStrip() {
        val strip = findViewById<View>(R.id.focusStrip)
        val stepPx = 18f * resources.displayMetrics.density
        var lastX = 0f
        var accumulated = 0f
        var dragged = false
        var held = false
        var holdSide = 0
        val holdRunnable = Runnable {
            held = true
            sendControl(if (holdSide > 0) "A" else "Z")
        }

        strip.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    accumulated = 0f
                    dragged = false
                    held = false
                    holdSide = if (event.x >= view.width / 2f) 1 else -1
                    view.postDelayed(holdRunnable, 450L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - lastX
                    if (kotlin.math.abs(dx) > 4f) {
                        view.removeCallbacks(holdRunnable)
                        dragged = true
                    }
                    accumulated += dx
                    while (kotlin.math.abs(accumulated) >= stepPx) {
                        val sign = if (accumulated > 0) 1 else -1
                        sendControl(if (sign > 0) "a" else "z")
                        accumulated -= sign * stepPx
                    }
                    lastX = event.x
                    true
                }
                MotionEvent.ACTION_UP -> {
                    view.removeCallbacks(holdRunnable)
                    if (!dragged && !held) {
                        sendControl(if (event.x >= view.width / 2f) "a" else "z")
                    }
                    refocusTerminal()
                    true
                }
                else -> {
                    view.removeCallbacks(holdRunnable)
                    true
                }
            }
        }
    }

    private fun applyControlMode() {
        val visible = uiState != "splash"
        bottomControls.visibility = if (visible) View.VISIBLE else View.GONE
        dpad.visibility = if (visible) View.VISIBLE else View.GONE
        val inventory = uiState == "inventory"
        val playing = corePhase == 1 && !inventory
        val ended = corePhase == 2 || corePhase == 3
        for (id in PLAY_BUTTONS) {
            findViewById<View>(id).visibility = if (playing) View.VISIBLE else View.GONE
        }
        findViewById<View>(R.id.controlP).visibility = if (playing) View.VISIBLE else View.GONE
        for (id in INVENTORY_ONLY_BUTTONS) {
            findViewById<View>(id).visibility = if (inventory) View.VISIBLE else View.GONE
        }
        val select = findViewById<Button>(R.id.controlSelect)
        val showSelect = inventory || corePhase == 0
        select.visibility = if (showSelect) View.VISIBLE else View.GONE
        select.text = if (inventory) "EQUIP" else "ENTER"
        topRightControls.visibility = if (visible && !inventory) View.VISIBLE else View.GONE
        findViewById<View>(R.id.controlRestart).visibility =
            if (corePhase == 2) View.VISIBLE else View.GONE
        findViewById<View>(R.id.controlM).visibility =
            if (ended) View.VISIBLE else View.GONE
        findViewById<View>(R.id.focusStrip).visibility =
            if (playing || inventory) View.VISIBLE else View.INVISIBLE
        val esc = findViewById<Button>(R.id.controlEsc)
        esc.text = when (corePhase) {
            1 -> "PAUSE"
            2 -> "RESUME"
            else -> "ESC"
        }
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
