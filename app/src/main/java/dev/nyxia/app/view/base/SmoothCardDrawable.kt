package dev.nyxia.app.view.base

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable

/** Paired cubics meet symmetrically, with zero curvature where they join the straight edges. */
class SmoothCardDrawable(color: Int, private val radiusPx: Float, private val topOnly: Boolean = false) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private val path = Path()

    override fun onBoundsChange(bounds: Rect) {
        val left = bounds.left.toFloat()
        val top = bounds.top.toFloat()
        val right = bounds.right.toFloat()
        val bottom = bounds.bottom.toFloat()
        val r = minOf(radiusPx * 1.45f, bounds.width() / 2f, bounds.height() / 2f)
        path.rewind()
        path.moveTo(left + r, top)
        fun corner(x: Float, y: Float, dx: Float, dy: Float) {
            // Local axes follow the incoming edge backwards and the outgoing edge forwards.
            fun px(u: Float, v: Float) = x + r * (dx * u + dy * v)
            fun py(u: Float, v: Float) = y + r * (dy * u - dx * v)
            path.lineTo(px(1f, 0f), py(1f, 0f))
            path.cubicTo(px(.64f, 0f), py(.64f, 0f), px(.30f, 0f), py(.30f, 0f), px(.15f, .15f), py(.15f, .15f))
            path.cubicTo(px(0f, .30f), py(0f, .30f), px(0f, .64f), py(0f, .64f), px(0f, 1f), py(0f, 1f))
        }
        corner(right, top, -1f, 0f)
        if (topOnly) {
            path.lineTo(right, bottom)
            path.lineTo(left, bottom)
        } else {
            corner(right, bottom, 0f, -1f)
            corner(left, bottom, 1f, 0f)
        }
        corner(left, top, 0f, 1f)
        path.close()
    }

    override fun draw(canvas: Canvas) = canvas.drawPath(path, paint)
    override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }
}
