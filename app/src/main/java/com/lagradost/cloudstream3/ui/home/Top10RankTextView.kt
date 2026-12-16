package com.lagradost.cloudstream3.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView

/**
 * Netflix-style hollow outlined rank numeral (1..10) drawn at the bottom-left
 * corner of Top 10 poster cards.
 */
class Top10RankTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatTextView(context, attrs, defStyleAttr) {

    private val strokeWidthPx = 2.5f * resources.displayMetrics.density
    private val strokeColor = Color.parseColor("#E6E6E6")
    private val fillColor = Color.parseColor("#111111")

    override fun onDraw(canvas: Canvas) {
        val textLayout = layout
        if (textLayout == null) {
            super.onDraw(canvas)
            return
        }

        val textPaint = paint
        val originalStyle = textPaint.style
        val originalStrokeWidth = textPaint.strokeWidth
        val originalJoin = textPaint.strokeJoin
        val originalCap = textPaint.strokeCap
        val originalColor = textPaint.color

        canvas.save()
        canvas.translate(compoundPaddingLeft.toFloat(), extendedPaddingTop.toFloat())

        // Outer light-gray border
        textPaint.style = Paint.Style.STROKE
        textPaint.strokeWidth = strokeWidthPx
        textPaint.strokeJoin = Paint.Join.ROUND
        textPaint.strokeCap = Paint.Cap.ROUND
        textPaint.color = strokeColor
        textLayout.draw(canvas)

        // Dark OLED interior fill
        textPaint.style = Paint.Style.FILL
        textPaint.color = fillColor
        textLayout.draw(canvas)

        canvas.restore()

        textPaint.style = originalStyle
        textPaint.strokeWidth = originalStrokeWidth
        textPaint.strokeJoin = originalJoin
        textPaint.strokeCap = originalCap
        textPaint.color = originalColor
    }
}
