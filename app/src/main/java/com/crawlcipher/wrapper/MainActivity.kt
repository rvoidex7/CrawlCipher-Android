package com.crawlcipher.wrapper

import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.view.KeyEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {
    private lateinit var terminalView: TerminalView
    private lateinit var terminalStatus: TextView
    private lateinit var terminalHost: TerminalHost
    private lateinit var settingsPanel: LinearLayout
    private lateinit var scaleLabel: TextView
    private lateinit var debugLogView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()
        setContentView(R.layout.activity_main)

        terminalView = findViewById(R.id.terminalView)
        terminalStatus = findViewById(R.id.terminalStatus)
        terminalHost = TerminalHost(object : TerminalHost.Listener {
            override fun onOutput(bytes: ByteArray) {
                terminalView.appendOutput(bytes)
            }

            override fun onStatus(text: String) {
                runOnUiThread {
                    terminalStatus.text = text
                    terminalStatus.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
                }
            }
        })
        terminalView.onGridSizeChanged = { rows, cols ->
            if (::terminalHost.isInitialized) {
                terminalHost.resize(rows, cols)
            }
        }

        settingsPanel = findViewById(R.id.settingsPanel)
        scaleLabel = findViewById(R.id.scaleLabel)
        debugLogView = findViewById(R.id.debugLogView)
        debugLogView.movementMethod = ScrollingMovementMethod()
        updateScaleLabel()

        findViewById<Button>(R.id.menuButton).setOnClickListener {
            settingsPanel.visibility =
                if (settingsPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        findViewById<Button>(R.id.scaleDown).setOnClickListener { changeScale(-2f) }
        findViewById<Button>(R.id.scaleUp).setOnClickListener { changeScale(2f) }
        findViewById<Button>(R.id.showLog).setOnClickListener {
            debugLogView.text = terminalHost.dumpDebugLog()
            debugLogView.visibility =
                if (debugLogView.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        findViewById<Button>(R.id.controlUp).setOnClickListener { sendControl("\u001B[A") }
        findViewById<Button>(R.id.controlDown).setOnClickListener { sendControl("\u001B[B") }
        findViewById<Button>(R.id.controlRight).setOnClickListener { sendControl("\u001B[C") }
        findViewById<Button>(R.id.controlLeft).setOnClickListener { sendControl("\u001B[D") }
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
        findViewById<Button>(R.id.controlSelect).setOnClickListener { sendControl("\n") }
        findViewById<Button>(R.id.controlEsc).setOnClickListener { sendControl("\u001B") }

    }

    override fun onStart() {
        super.onStart()
        terminalHost.start(terminalView.rows, terminalView.columns)
    }

    override fun onDestroy() {
        terminalHost.stop()
        terminalView.destroy()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                sendControl("\u001B[A")
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                sendControl("\u001B[B")
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                sendControl("\u001B[D")
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                sendControl("\u001B[C")
                true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                sendControl("\n")
                true
            }
            else -> {
                val unicode = event?.unicodeChar ?: 0
                if (unicode > 0 && event != null && !event.isCtrlPressed && !event.isAltPressed) {
                    terminalHost.send(String(charArrayOf(unicode.toChar())))
                    true
                } else {
                    super.onKeyDown(keyCode, event)
                }
            }
        }
    }

    private fun changeScale(delta: Float) {
        terminalView.setTextSizeSp((terminalView.textSizeSp + delta).coerceIn(10f, 32f))
        updateScaleLabel()
    }

    private fun updateScaleLabel() {
        scaleLabel.text = "Terminal ölçeği: ${terminalView.textSizeSp.toInt()}sp"
    }

    private fun sendControl(payload: String) {
        terminalHost.send(payload)
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
