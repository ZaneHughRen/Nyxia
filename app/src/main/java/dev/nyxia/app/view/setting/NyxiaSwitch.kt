package dev.nyxia.app.view.setting

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.R
import dev.nyxia.app.view.base.NyxiaMotion
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.nxColor

/** The preference row owns touch, keyboard and accessibility actions. */
class NyxiaSwitch(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackOn = context.nxColor(R.attr.nxTint)
    private val thumbOn = context.nxColor(R.attr.nxOnAction)
    private val thumbOff = ContextCompat.getColor(context, android.R.color.white)
    private val trackOff = ColorUtils.blendARGB(
        context.nxColor(R.attr.nxWell),
        context.nxColor(R.attr.nxInk), 0.16f
    )
    private var position = 0f
    private var target = 0f
    private val motion = ValueAnimator().apply {
        duration = 240
        interpolator = NyxiaMotion.rebound
        addUpdateListener {
            position = it.animatedValue as Float
            invalidate()
        }
    }

    fun bind(key: String, checked: Boolean) {
        val next = if (checked) 1f else 0f
        if (tag == key && target == next) return
        motion.cancel()
        target = next
        if (tag == key && isShown && isLaidOut && context.animationsEnabled()) {
            motion.setFloatValues(position, target)
            motion.start()
        } else {
            position = target
            invalidate()
        }
        tag = key
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val radius = h / 2f
        // Only the thumb's travel can overshoot. Keep color channels and stretch in range.
        val fraction = position.coerceIn(0f, 1f)
        paint.color = ColorUtils.blendARGB(trackOff, trackOn, fraction)
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        val progress = if (layoutDirection == LAYOUT_DIRECTION_RTL) 1f - position else position
        val center = radius + (w - h) * progress
        val r = radius - 3f * resources.displayMetrics.density
        val stretch = r * 0.12f * 4f * fraction * (1f - fraction)
        paint.color = ColorUtils.blendARGB(thumbOff, thumbOn, fraction)
        canvas.drawRoundRect(center - r - stretch, radius - r, center + r + stretch, radius + r, r, r, paint)
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        position = target
        invalidate()
        super.onDetachedFromWindow()
    }
}
