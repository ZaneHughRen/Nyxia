package dev.nyxia.app.view.base

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.R

internal class TaperBackdrop(context: Context) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val canvasColor = ContextCompat.getColor(context, R.color.taper_canvas)
    private val top = ContextCompat.getColor(context, R.color.taper_sky_top)
    private val mid = ContextCompat.getColor(context, R.color.taper_sky_mid)
    private val paint = Paint(Paint.DITHER_FLAG)
    private var alpha = 255

    override fun onBoundsChange(bounds: Rect) {
        paint.shader = LinearGradient(
            0f, 0f, 0f, 470f * density,
            intArrayOf(top, mid, canvasColor), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP
        )
    }

    override fun draw(canvas: Canvas) {
        if (alpha <= 0) return
        canvas.drawColor(ColorUtils.setAlphaComponent(canvasColor, alpha))
        canvas.drawRect(bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        this.alpha = alpha
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        paint.colorFilter = filter
        invalidateSelf()
    }

    override fun getOpacity() = PixelFormat.OPAQUE
}
