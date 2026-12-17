package dev.nyxia.app.view.main

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.TextViewCompat
import dev.nyxia.app.R
import dev.nyxia.app.databinding.ActivityMainBinding
import dev.nyxia.app.view.base.nxColor

internal object NativeHome {
    fun apply(b: ActivityMainBinding) = with(b) {
        val context = root.context
        val res = root.resources
        val density = res.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val ink = context.nxColor(R.attr.nxInk)
        val secondary = context.nxColor(R.attr.nxSecondary)
        val muted = ColorStateList.valueOf(secondary)
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val circle = res.getDimensionPixelSize(R.dimen.native_circle)
        homeBrand.visibility = View.GONE
        homeTitle.visibility = View.GONE
        homeBarSpacer.visibility = View.VISIBLE
        homeContext.visibility = View.VISIBLE
        homeContextName.maxWidth = dp((res.configuration.screenWidthDp - 216).coerceIn(68, 200))
        homeBar.setPadding(dp(16), 0, dp(16), 0)
        listOf(homeTheme, homeSettings, homeSearch).forEach { button ->
            button.layoutParams = button.layoutParams.apply { width = circle; height = circle }
            button.setBackgroundResource(R.drawable.native_circle)
        }
        (homeTheme.layoutParams as ViewGroup.MarginLayoutParams).marginEnd = dp(8)
        homeHeroArt.visibility = View.GONE
        homeHero.setCardBackgroundColor(Color.TRANSPARENT)
        homeHero.radius = 0f
        homeHero.cardElevation = 0f
        homeHero.strokeWidth = 0
        homeHero.rippleColor = ColorStateList.valueOf(Color.TRANSPARENT)
        homeHero.setContentPadding(0, 0, 0, 0)
        homeHero.layoutParams = (homeHero.layoutParams as ConstraintLayout.LayoutParams).apply {
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            topMargin = dp(8)
        }
        homeSpaceMeta.setPadding(0, dp(12), 0, 0)
        homeSpaceMeta.removeView(homeSpaceCount)
        homeSpaceMeta.addView(homeSpaceCount, 1)
        homeSpaceIndex.apply {
            textSize = 15f
            letterSpacing = 0f
            typeface = medium
            setTextColor(secondary)
        }
        homeSpaceCount.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, res.getDimension(R.dimen.native_figure))
            letterSpacing = -0.02f
            typeface = medium
            fontFeatureSettings = "tnum"
            setTextColor(ink)
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(2)
        }
        homeSpaceName.apply {
            textSize = 20f
            maxWidth = dp(res.configuration.screenWidthDp - 58)
            typeface = medium
            setTextColor(ink)
        }
        homeSpaceDown.visibility = View.GONE
        homeDeviceIcon.imageTintList = muted
        homeSpaceModel.textSize = 15f
        homeSpaceModel.setTextColor(secondary)
        homeDeviceGo.imageTintList = muted
        homeSectionTitle.textSize = 22f
        homeSectionTitle.typeface = medium
        homeQuery.setBackgroundResource(R.drawable.native_home_dock)
        homeQuery.setHintTextColor(secondary)
        homeDock.setBackgroundResource(R.drawable.native_home_dock)
        homeDock.elevation = if (res.getBoolean(R.bool.nyxia_light_bars)) dp(5).toFloat() else 0f
        homeDock.setPadding(dp(5), dp(5), dp(5), dp(5))
        (homeDock.layoutParams as ConstraintLayout.LayoutParams).bottomMargin = dp(20)
        homeFreezeLabel.typeface = medium
        homeAdd.setBackgroundResource(R.drawable.native_home_primary)
        homeAdd.typeface = medium
        TextViewCompat.setCompoundDrawableTintList(homeAdd, ColorStateList.valueOf(context.nxColor(R.attr.nxOnAction)))
        homeFreezeDot.backgroundTintList = ColorStateList.valueOf(context.nxColor(R.attr.nxTint))
    }

    fun setCount(view: TextView, count: Int?, native: Boolean, animate: Boolean) {
        if (view.tag == count && count != null) return
        val previous = view.tag as? Int
        view.tag = count
        fun display(value: Int) {
            val text = view.resources.getQuantityString(R.plurals.home_space_apps, value, value)
            val unit = text.indexOfLast { it.isDigit() } + 1
            view.text = if (!native || unit == 0) text else SpannableString(text).apply {
                setSpan(RelativeSizeSpan(.4f), unit, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(view.context.nxColor(R.attr.nxSecondary)), unit, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        (view.getTag(R.id.home_space_count) as? ValueAnimator)?.cancel()
        view.setTag(R.id.home_space_count, null)
        if (count == null) view.text = ""
        else if (native && animate && count > 0 && view.isAttachedToWindow) {
            val animator = ValueAnimator.ofInt(previous ?: 0, count).apply {
                duration = 400
                var shown = -1
                addUpdateListener {
                    val next = it.animatedValue as Int
                    if (next != shown) { display(next); shown = next }
                }
            }
            view.setTag(R.id.home_space_count, animator)
            animator.start()
        } else display(count)
    }
}
