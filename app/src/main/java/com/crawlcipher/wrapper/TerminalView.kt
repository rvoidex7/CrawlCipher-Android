package com.crawlcipher.wrapper

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View

class TerminalView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    var onGridSizeChanged: ((rows: Int, cols: Int) -> Unit)? = null
    var columns: Int = 80
        private set
    var rows: Int = 24
        private set

    private var handle: Long = TerminalNative.nativeCreate(columns, rows)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            13f,
            resources.displayMetrics
        )
    }
    private var cellWidth = 1f
    private var cellHeight = 1f
    private val glyph = CharArray(2)

    init {
        val metrics = paint.fontMetrics
        cellWidth = paint.measureText("M").coerceAtLeast(1f)
        cellHeight = (metrics.descent - metrics.ascent).coerceAtLeast(1f)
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
        if (w <= 0 || h <= 0) return
        val newColumns = (w / cellWidth).toInt().coerceAtLeast(1)
        val newRows = (h / cellHeight).toInt().coerceAtLeast(1)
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

        val metrics = paint.fontMetrics
        val count = (cells.size / 3).coerceAtMost(columns * rows)
        for (index in 0 until count) {
            val offset = index * 3
            val codePoint = cells[offset]
            val x = (index % columns) * cellWidth
            val y = (index / columns) * cellHeight

            paint.color = cells[offset + 2]
            canvas.drawRect(x, y, x + cellWidth, y + cellHeight, paint)

            if (codePoint != 0 && codePoint != ' '.code) {
                val length = Character.toChars(codePoint, glyph, 0)
                paint.color = cells[offset + 1]
                canvas.drawText(glyph, 0, length, x, y - metrics.ascent, paint)
            }
        }
    }
}
