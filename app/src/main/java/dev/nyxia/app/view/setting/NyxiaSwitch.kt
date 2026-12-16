package dev.nyxia.app.view.setting

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.R

/** Pill switch for Nyxia settings rows, drawn with the shared Nyxia colors. */
class NyxiaSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val trackWidth = 46f * density
    private val trackHeight = 28f * density
    private val inset = 3f * density
    private val thumbSize = 22f * density
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f
    private var animator: ValueAnimator? = null

    var isChecked = false
        private set

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        updateDescription()
    }

    fun setChecked(checked: Boolean, animate: Boolean = true) {
        val changed = isChecked != checked
        isChecked = checked
        updateDescription()
        animator?.cancel()
        val target = if (checked) 1f else 0f
        if (!animate || !isAttachedToWindow) {
            fraction = target
            invalidate()
        } else {
            animator = ValueAnimator.ofFloat(fraction, target).apply {
                duration = 180
                interpolator = DecelerateInterpolator()
                addUpdateListener { fraction = it.animatedValue as Float; invalidate() }
                start()
            }
        }
        if (changed) sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
    }

    private fun updateDescription() {
        contentDescription = context.getString(
            if (isChecked) R.string.setting_switch_on else R.string.setting_switch_off
        )
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize((trackWidth + 0.5f).toInt(), widthMeasureSpec),
            resolveSize((trackHeight + 0.5f).toInt(), heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val trackOff = context.getColor(R.color.surface_variant)
        val trackOn = context.getColor(R.color.nyxia_gold)
        val thumbOn = context.getColor(R.color.nyxia_on_action)
        val thumbOff = if (night) thumbOn else context.getColor(R.color.surface)

        val radius = trackHeight / 2f
        val left = (width - trackWidth) / 2f
        val top = (height - trackHeight) / 2f
        trackPaint.color = ColorUtils.blendARGB(trackOff, trackOn, fraction)
        canvas.drawRoundRect(left, top, left + trackWidth, top + trackHeight, radius, radius, trackPaint)

        val travel = trackWidth - thumbSize - inset * 2f
        val cx = left + inset + travel * fraction + thumbSize / 2f
        thumbPaint.color = ColorUtils.blendARGB(thumbOff, thumbOn, fraction)
        canvas.drawCircle(cx, top + inset + thumbSize / 2f, thumbSize / 2f, thumbPaint)
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }
}
