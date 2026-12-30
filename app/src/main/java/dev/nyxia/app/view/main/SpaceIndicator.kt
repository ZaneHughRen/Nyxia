package dev.nyxia.app.view.main

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import dev.nyxia.app.R
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.styledHome
import kotlin.math.abs
import kotlin.math.roundToInt

/** The two adjacent dots share one pill's extra width throughout a swipe. */
class SpaceIndicator(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val radius = 3f * resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.nxColor(if (context.styledHome) R.attr.nxTint else R.attr.nxInk)
    }
    var pageCount = 0
        set(value) {
            if (field == value) return
            field = value
            requestLayout()
            invalidate()
        }
    var position = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = ((pageCount + 1) * 4f * radius).roundToInt()
        // ConstraintLayout measures a fully collapsed 0dp child with an AT_MOST spec.
        setMeasuredDimension(resolveSize(width, widthMeasureSpec), resolveSize(0, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        if (pageCount == 0) return
        if (layoutDirection == LAYOUT_DIRECTION_RTL) canvas.scale(-1f, 1f, width / 2f, 0f)
        val active = position.coerceIn(0f, (pageCount - 1).toFloat())
        val center = height / 2f
        var left = radius
        for (i in 0 until pageCount) {
            val weight = (1f - abs(i - active)).coerceAtLeast(0f)
            val right = left + radius * (2f + 4f * weight)
            paint.alpha = (59f + 196f * weight).roundToInt()
            canvas.drawRoundRect(left, center - radius, right, center + radius, radius, radius, paint)
            left = right + 2f * radius
        }
    }
}
