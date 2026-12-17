package dev.nyxia.app.view.setting

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.animation.PathInterpolator
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.R

/** The preference row owns touch, keyboard and accessibility actions. */
class NyxiaSwitch(context: Context, attrs: AttributeSet) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackOn = ContextCompat.getColor(context, R.color.nyxia_gold)
    private val thumbOn = ContextCompat.getColor(context, R.color.nyxia_on_action)
    private val thumbOff = ContextCompat.getColor(context, android.R.color.white)
    private val trackOff = ColorUtils.blendARGB(
        ContextCompat.getColor(context, R.color.surface_variant),
        ContextCompat.getColor(context, R.color.primary_text), 0.16f
    )
    private var position = 0f
    private var target = 0f
    private val motion = ValueAnimator().apply {
        duration = 210
        interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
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
        if (tag == key && isShown && isLaidOut) {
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
        paint.color = ColorUtils.blendARGB(trackOff, trackOn, position)
        canvas.drawRoundRect(0f, 0f, w, h, radius, radius, paint)
        val progress = if (layoutDirection == LAYOUT_DIRECTION_RTL) 1f - position else position
        val center = radius + (w - h) * progress
        val r = radius - 3f * resources.displayMetrics.density
        val stretch = r * 0.12f * 4f * position * (1f - position)
        paint.color = ColorUtils.blendARGB(thumbOff, thumbOn, position)
        canvas.drawRoundRect(center - r - stretch, radius - r, center + r + stretch, radius + r, r, r, paint)
    }

    override fun onDetachedFromWindow() {
        motion.cancel()
        position = target
        invalidate()
        super.onDetachedFromWindow()
    }
}
