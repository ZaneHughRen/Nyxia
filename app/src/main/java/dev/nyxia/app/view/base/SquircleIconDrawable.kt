package dev.nyxia.app.view.base

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.Drawable
import kotlin.math.min

/** Clips app artwork to the soft square used by iOS-style icons. */
class SquircleIconDrawable(
    private val source: Drawable,
    private val radiusFraction: Float = 0.22f
) : Drawable(), Drawable.Callback {
    private val clipPath = Path()
    init {
        source.callback = this
    }

    override fun onBoundsChange(bounds: Rect) {
        source.bounds = bounds
        clipPath.reset()
        val radius = min(bounds.width(), bounds.height()) * radiusFraction
        clipPath.addRoundRect(
            bounds.left.toFloat(), bounds.top.toFloat(),
            bounds.right.toFloat(), bounds.bottom.toFloat(),
            radius, radius, Path.Direction.CW
        )
    }

    override fun draw(canvas: Canvas) {
        val save = canvas.save()
        canvas.clipPath(clipPath)
        source.draw(canvas)
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) { source.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { source.colorFilter = colorFilter; invalidateSelf() }
    override fun getOpacity(): Int = source.opacity
    override fun getIntrinsicWidth(): Int = source.intrinsicWidth
    override fun getIntrinsicHeight(): Int = source.intrinsicHeight
    override fun getPadding(padding: Rect): Boolean = source.getPadding(padding)

    override fun invalidateDrawable(who: Drawable) = invalidateSelf()
    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) = scheduleSelf(what, `when`)
    override fun unscheduleDrawable(who: Drawable, what: Runnable) = unscheduleSelf(what)
}
