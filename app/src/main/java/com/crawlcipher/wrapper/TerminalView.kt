package com.crawlcipher.wrapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import kotlin.math.ceil
import kotlin.math.roundToInt

class TerminalView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    var onGridSizeChanged: ((rows: Int, cols: Int) -> Unit)? = null
    var columns: Int = 80
        private set
    var rows: Int = 24
        private set
    var textSizeSp: Float = 13f
        private set

    private var handle: Long = TerminalNative.nativeCreate(columns, rows)
    private val backgroundPaint = Paint()
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
    }
    private var cellWidth = 1
    private var cellHeight = 1
    private val glyph = CharArray(2)

    init {
        setTextSizeSp(textSizeSp)
    }

    fun setTextSizeSp(sp: Float) {
        textSizeSp = sp
        textPaint.textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            sp,
            resources.displayMetrics
        )
        val metrics = textPaint.fontMetrics
        cellWidth = textPaint.measureText("M").roundToInt().coerceAtLeast(1)
        cellHeight = ceil(metrics.descent - metrics.ascent).toInt().coerceAtLeast(1)
        updateGridSize()
        invalidate()
    }

    fun appendOutput(bytes: ByteArray) {
        val active = handle
        if (active != 0L) {
            TerminalNative.nativeAdvance(active, bytes, 0, bytes.size)
            postInvalidate()
        }
    }

    fun destroy() {
        val active = handle
        handle = 0L
        if (active != 0L) {
            TerminalNative.nativeDestroy(active)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateGridSize()
    }

    private fun updateGridSize() {
        if (width <= 0 || height <= 0) return
        val newColumns = (width / cellWidth).coerceAtLeast(1)
        val newRows = (height / cellHeight).coerceAtLeast(1)
        if (newColumns != columns || newRows != rows) {
            columns = newColumns
            rows = newRows
            val active = handle
            if (active != 0L) {
                TerminalNative.nativeResize(active, columns, rows)
            }
            onGridSizeChanged?.invoke(rows, columns)
        }
    }

    override fun onDraw(canvas: Canvas) {
        val active = handle
        val cells = if (active != 0L) TerminalNative.nativeCells(active) else null
        canvas.drawColor(Color.BLACK)
        if (cells == null || columns <= 0) return

        val metrics = textPaint.fontMetrics
        val count = (cells.size / 3).coerceAtMost(columns * rows)
        for (index in 0 until count) {
            val offset = index * 3
            val codePoint = cells[offset]
            val x = (index % columns) * cellWidth
            val y = (index / columns) * cellHeight

            backgroundPaint.color = cells[offset + 2]
            canvas.drawRect(
                x.toFloat(),
                y.toFloat(),
                (x + cellWidth).toFloat(),
                (y + cellHeight).toFloat(),
                backgroundPaint
            )

            if (codePoint != 0 && codePoint != ' '.code) {
                val length = Character.toChars(codePoint, glyph, 0)
                textPaint.color = cells[offset + 1]
                canvas.drawText(glyph, 0, length, x.toFloat(), y - metrics.ascent, textPaint)
            }
        }
    }
}
