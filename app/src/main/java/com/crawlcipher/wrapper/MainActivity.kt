package com.crawlcipher.wrapper

import android.os.Bundle
import android.text.method.ScrollingMovementMethod
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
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
        terminalClients = TerminalClients(terminalView) { updateScaleLabel() }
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
        terminalView.requestFocus()

        terminalHost = TerminalHost(object : TerminalHost.Listener {
            override fun onOutput(bytes: ByteArray) {
                terminalSession.onOutput(bytes, bytes.size)
            }

            override fun onStatus(text: String) {
                runOnUiThread {
                    terminalStatus.text = text
                    terminalStatus.visibility = if (text.isBlank()) View.GONE else View.VISIBLE
                }
            }
        })

        settingsPanel = findViewById(R.id.settingsPanel)
        scaleLabel = findViewById(R.id.scaleLabel)
        debugLogView = findViewById(R.id.debugLogView)
        debugLogView.movementMethod = ScrollingMovementMethod()
        updateScaleLabel()

        findViewById<Button>(R.id.menuButton).setOnClickListener {
            settingsPanel.visibility =
                if (settingsPanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            terminalView.requestFocus()
        }
        findViewById<Button>(R.id.scaleDown).setOnClickListener { changeScale(-2f) }
        findViewById<Button>(R.id.scaleUp).setOnClickListener { changeScale(2f) }
        findViewById<Button>(R.id.showLog).setOnClickListener {
            debugLogView.text = terminalHost.dumpDebugLog()
            debugLogView.visibility =
                if (debugLogView.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            terminalView.requestFocus()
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
        findViewById<Button>(R.id.controlSelect).setOnClickListener { sendControl("\r") }
        findViewById<Button>(R.id.controlEsc).setOnClickListener { sendControl("\u001B") }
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
        terminalHost.stop()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            terminalView.requestFocus()
        }
    }

    private fun changeScale(delta: Float) {
        terminalClients.setFontSizeSp(terminalClients.fontSizeSp + delta)
        terminalView.requestFocus()
    }

    private fun updateScaleLabel() {
        if (::scaleLabel.isInitialized) {
            scaleLabel.text = "Terminal ölçeği: ${terminalClients.fontSizeSp.toInt()}sp"
        }
    }

    private fun sendControl(payload: String) {
        terminalHost.send(payload)
        terminalView.requestFocus()
    }

    private fun hideSystemBars() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}
