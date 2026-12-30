package com.crawlcipher.wrapper

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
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
    private var gameplayActive = false
    private var validMovesMask = 0
    private var canStrike = false

    companion object {
        private const val GAP_DP = 3
        private const val PAD_SIZE_DP = 214
        private const val PAD_X_DP = 0
        private const val PAD_Y_DP = 27
        private const val PAD_SIZE_MIN_DP = 180
        private const val PAD_SIZE_MAX_DP = 380
        private const val ACTION_WIDTH_DP = 62
        private const val ACTION_HEIGHT_DP = 40
        private const val TOP_WIDTH_DP = 64
        private val PLAY_BUTTONS = intArrayOf(
            R.id.controlSpace, R.id.controlI
        )
        private val INVENTORY_ONLY_BUTTONS = intArrayOf(
            R.id.controlClose, R.id.controlU
        )
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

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
        buildControls()
        bottomControls = findViewById(R.id.bottomControls)
        dpad = findViewById(R.id.dpad)
        applyDpadLayout(PAD_SIZE_DP, PAD_X_DP, PAD_Y_DP)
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

            override fun onMoveAvailability(mask: Int, strike: Boolean) {
                runOnUiThread {
                    validMovesMask = mask
                    canStrike = strike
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
        if (BuildConfig.DEBUG) {
            debugLogPanel = findViewById(R.id.debugLogPanel)
            debugLogScroll = findViewById(R.id.debugLogScroll)
            debugLogView = findViewById(R.id.debugLogView)
            setupDpadSliders()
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

        setupDpad()
        setupFocusStrip()
    }

    private fun controlButton(id: Int, text: String, payload: String, sizeSp: Float = 10f): Button =
        Button(this).apply {
            this.id = id
            isFocusable = false
            this.text = text
            isAllCaps = false
            textSize = sizeSp
            minWidth = 0
            minHeight = 0
            setPadding(0, 0, 0, 0)
            stateListAnimator = null
            background = GradientDrawable().apply {
                setColor(Color.argb(0x44, 0x77, 0x77, 0x77))
                cornerRadius = dp(4).toFloat()
            }
            setOnClickListener { sendControl(payload) }
        }

    private fun <T : View> LinearLayout.addCell(child: T, width: Int, height: Int, index: Int) {
        val gap = dp(GAP_DP)
        addView(child, LinearLayout.LayoutParams(width, height).apply {
            if (index > 0) {
                if (orientation == LinearLayout.HORIZONTAL) leftMargin = gap else topMargin = gap
            }
        })
    }

    private fun buildControls() {
        val actionW = dp(ACTION_WIDTH_DP)
        val actionH = dp(ACTION_HEIGHT_DP)
        val topW = dp(TOP_WIDTH_DP)
        val wrap = LinearLayout.LayoutParams.WRAP_CONTENT

        val top = findViewById<LinearLayout>(R.id.topRightControls)
        listOf(
            Triple(R.id.controlEsc, "ESC", "\u001B"),
            Triple(R.id.controlRestart, "RESTART", "r"),
            Triple(R.id.controlM, "MENU", "m")
        ).forEachIndexed { i, (id, text, key) ->
            val b = controlButton(id, text, key)
            if (i > 0) b.visibility = View.GONE
            top.addCell(b, topW, actionH, i)
        }

        val panel = findViewById<LinearLayout>(R.id.controlPanel)
        val rows = listOf(
            listOf(
                Triple(R.id.controlSpace, "SPACE", " "),
                Triple(R.id.controlF, "F", "f"),
                Triple(R.id.controlI, "I", "i")
            ),
            listOf(
                Triple(R.id.controlClose, "CLOSE", "i"),
                Triple(R.id.controlU, "UNEQUIP", "u"),
                Triple(R.id.controlSelect, "ENTER", "\r")
            )
        )
        rows.forEachIndexed { r, cells ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
            }
            cells.forEachIndexed { c, (id, text, key) ->
                val b = controlButton(id, text, key)
                if (r == 1) b.visibility = View.GONE
                row.addCell(b, actionW, actionH, c)
            }
            panel.addCell(row, wrap, wrap, r)
        }
    }

    private fun applyDpadLayout(sizeDp: Int, xDp: Int, yDp: Int) {
        findViewById<View>(R.id.dpad).layoutParams = FrameLayout.LayoutParams(
            dp(sizeDp), dp(sizeDp), Gravity.BOTTOM or Gravity.START
        ).apply {
            leftMargin = dp(xDp)
            bottomMargin = dp(yDp)
        }
        val strip = findViewById<View>(R.id.focusStrip)
        val panelWidthDp = ACTION_WIDTH_DP * 3 + GAP_DP * 2 + 16
        val metrics = resources.displayMetrics
        val (leftMarginDp, abovePad) = DpadGeometry.focusStripPlacement(
            metrics.widthPixels / metrics.density, xDp, sizeDp, panelWidthDp
        )
        val lp = strip.layoutParams as LinearLayout.LayoutParams
        lp.leftMargin = dp(leftMarginDp)
        lp.rightMargin = dp(8)
        lp.bottomMargin = if (!abovePad) dp(16) else
            minOf(dp(yDp + sizeDp + 8), metrics.heightPixels - dp(56))
        strip.layoutParams = lp
    }

    private fun setupDpadSliders() {
        val sizeSlider = findViewById<SeekBar>(R.id.dpadSizeSlider)
        val xSlider = findViewById<SeekBar>(R.id.dpadXSlider)
        val ySlider = findViewById<SeekBar>(R.id.dpadYSlider)
        val sizeValue = findViewById<TextView>(R.id.dpadSizeValue)
        val xValue = findViewById<TextView>(R.id.dpadXValue)
        val yValue = findViewById<TextView>(R.id.dpadYValue)
        sizeSlider.max = PAD_SIZE_MAX_DP - PAD_SIZE_MIN_DP
        sizeSlider.progress = PAD_SIZE_DP - PAD_SIZE_MIN_DP
        xSlider.progress = PAD_X_DP
        ySlider.progress = PAD_Y_DP

        fun update() {
            val size = PAD_SIZE_MIN_DP + sizeSlider.progress
            xSlider.max = size
            ySlider.max = size
            val x = xSlider.progress
            val y = ySlider.progress
            sizeValue.text = "Size $size"
            xValue.text = "X $x"
            yValue.text = "Y $y"
            applyDpadLayout(size, x, y)
        }
        listOf(sizeSlider, xSlider, ySlider).forEach { slider ->
            slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) update()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) { refocusTerminal() }
            })
        }
        update()
    }

    private fun directionAllowed(dir: Int): Boolean =
        dir < 0 || !gameplayActive || DpadGeometry.directionAllowed(validMovesMask, dir)

    private fun applyDpadAvailability() {
        val layers = dpad.background as? LayerDrawable ?: return
        for (dir in 0..7) {
            layers.getDrawable(dir).alpha = if (directionAllowed(dir)) 255 else 0
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDpad() {
        var lastDirection = -2
        var pressedCenter = false

        fun directionAt(view: View, x: Float, y: Float) =
            DpadGeometry.directionAt(view.width.toFloat(), view.height.toFloat(), x, y)

        dpad.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val dir = directionAt(view, event.x, event.y)
                    lastDirection = dir
                    pressedCenter = dir == -1
                    if (dir >= 0 && directionAllowed(dir)) sendControl(DpadGeometry.DIRECTIONS[dir])
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dir = directionAt(view, event.x, event.y)
                    if (dir != lastDirection) {
                        lastDirection = dir
                        pressedCenter = false
                        if (dir >= 0 && directionAllowed(dir)) sendControl(DpadGeometry.DIRECTIONS[dir])
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (pressedCenter && gameplayActive) sendControl("p")
                    lastDirection = -2
                    pressedCenter = false
                    refocusTerminal()
                    true
                }
                else -> true
            }
        }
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
        gameplayActive = playing
        val ended = corePhase == 2 || corePhase == 3
        for (id in PLAY_BUTTONS) {
            findViewById<View>(id).visibility = if (playing) View.VISIBLE else View.GONE
        }
        findViewById<View>(R.id.controlF).visibility =
            if (playing && canStrike) View.VISIBLE else View.GONE
        for (id in INVENTORY_ONLY_BUTTONS) {
            findViewById<View>(id).visibility = if (inventory) View.VISIBLE else View.GONE
        }
        val select = findViewById<Button>(R.id.controlSelect)
        val showSelect = inventory || corePhase == 0
        select.visibility = if (showSelect) View.VISIBLE else View.GONE
        select.text = if (inventory) "EQUIP" else "ENTER"
        topRightControls.visibility = if (visible && !inventory) View.VISIBLE else View.GONE
        findViewById<View>(R.id.controlRestart).visibility =
            if (ended) View.VISIBLE else View.GONE
        findViewById<View>(R.id.controlM).visibility =
            if (ended) View.VISIBLE else View.GONE
        findViewById<View>(R.id.controlEsc).visibility =
            if (corePhase == 3) View.GONE else View.VISIBLE
        findViewById<View>(R.id.focusStrip).visibility =
            if (playing || inventory) View.VISIBLE else View.INVISIBLE
        val esc = findViewById<Button>(R.id.controlEsc)
        esc.text = when (corePhase) {
            1 -> "PAUSE"
            2 -> "RESUME"
            else -> "ESC"
        }
        applyDpadAvailability()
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
