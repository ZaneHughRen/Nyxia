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
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.TextViewCompat
import dev.nyxia.app.R
import dev.nyxia.app.databinding.ActivityMainBinding
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.taperStyle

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
        val taper = context.taperStyle
        homeContextName.maxWidth = dp((res.configuration.screenWidthDp - 216).coerceIn(68, 200))
        val side = res.getDimensionPixelSize(if (res.configuration.screenWidthDp <= 375) R.dimen.native_page else R.dimen.native_margin)
        val shadow = if (res.getBoolean(R.bool.nyxia_light_bars)) dp(4).toFloat() else 0f
        homeBar.setPadding(side, 0, side, 0)
        homeContext.elevation = if (taper) dp(3).toFloat() else shadow
        homeContext.setBackgroundResource(if (taper) R.drawable.taper_pill else R.drawable.native_home_dock)
        (homeContext.layoutParams as ConstraintLayout.LayoutParams).marginStart = side
        val glyphPad = (circle - res.getDimensionPixelSize(R.dimen.native_toolbar_glyph)) / 2
        listOf(homeTheme, homeSettings, homeSearch).forEach { button ->
            button.layoutParams = button.layoutParams.apply { width = circle; height = circle }
            button.setBackgroundResource(if (taper) R.drawable.taper_circle else R.drawable.native_circle)
            button.setPadding(glyphPad, glyphPad, glyphPad, glyphPad)
            button.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            button.elevation = shadow
        }
        (homeTheme.layoutParams as ViewGroup.MarginLayoutParams).marginEnd = dp(8)
        homeHeroArt.visibility = View.GONE
        homeHero.setCardBackgroundColor(Color.TRANSPARENT)
        homeHero.radius = 0f
        homeHero.cardElevation = 0f
        homeHero.strokeWidth = 0
        homeHero.rippleColor = ColorStateList.valueOf(Color.TRANSPARENT)
        homeHero.setContentPadding(0, 0, 0, 0)
        homeHeroSlot.layoutParams = (homeHeroSlot.layoutParams as ConstraintLayout.LayoutParams).apply {
            height = dp(256)
            marginStart = side
            marginEnd = side
        }
        homeHero.layoutParams = (homeHero.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = dp(248)
            topMargin = dp(8)
            marginStart = 0
            marginEnd = 0
        }
        homeSpaceMeta.setPadding(0, dp(12), 0, 0)
        homeSpaceMeta.removeView(homeSpaceCount)
        homeSpaceMeta.addView(homeSpaceCount, 1)
        homeSpaceIndex.apply {
            textSize = 17f
            letterSpacing = 0f
            typeface = medium
            setTextColor(secondary)
        }
        homeSpaceCount.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(50).toFloat())
            includeFontPadding = false
            letterSpacing = -0.02f
            typeface = medium
            fontFeatureSettings = "tnum"
            setTextColor(ink)
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(2)
        }
        homeSpaceName.apply {
            textSize = 18f
            maxWidth = (res.displayMetrics.widthPixels - 2 * side).coerceAtLeast(dp(100))
            typeface = medium
            setTextColor(ink)
        }
        homeSpaceDown.visibility = View.GONE
        homeSpaceModel.maxWidth = (res.displayMetrics.widthPixels - 2 * side - dp(60)).coerceAtLeast(dp(90))
        homeSection.layoutParams = (homeSection.layoutParams as ConstraintLayout.LayoutParams).apply {
            marginStart = side
            marginEnd = side
        }
        homeQuery.layoutParams = (homeQuery.layoutParams as android.widget.FrameLayout.LayoutParams).apply {
            height = circle
            marginEnd = dp(8)
        }
        homeQuery.textSize = 17f
        homeDeviceIcon.imageTintList = muted
        homeSpaceModel.textSize = 15f
        homeSpaceModel.setTextColor(secondary)
        homeDeviceGo.imageTintList = muted
        homeSectionTitle.textSize = 20f
        homeSectionTitle.typeface = medium
        homeQuery.setBackgroundResource(if (taper) R.drawable.taper_pill else R.drawable.native_home_dock)
        homeQuery.setHintTextColor(secondary)
        val dockSize = res.getDimensionPixelSize(R.dimen.native_dock)
        homeDock.background = null
        homeDock.elevation = 0f
        homeDock.clipChildren = false
        homeDock.clipToPadding = false
        homeDock.setPadding(0, 0, 0, 0)
        homeDock.layoutParams = (homeDock.layoutParams as ConstraintLayout.LayoutParams).apply {
            bottomMargin = dp(20)
            width = 0
            matchConstraintMaxWidth = dp(368)
            marginStart = dp(20)
            marginEnd = dp(20)
        }
        homeFreeze.setBackgroundResource(if (taper) R.drawable.taper_pill else R.drawable.native_home_dock)
        homeFreeze.elevation = shadow
        homeFreeze.gravity = Gravity.CENTER
        homeFreeze.layoutParams = LinearLayout.LayoutParams(0, dockSize, 1f)
        homeFreezeLabel.typeface = medium
        homeFreezeLabel.ellipsize = android.text.TextUtils.TruncateAt.END
        homeFreezeLabel.maxWidth = (res.displayMetrics.widthPixels - dp(200)).coerceAtLeast(dp(86))
        homeAdd.apply {
            contentDescription = text
            if (android.os.Build.VERSION.SDK_INT >= 26) tooltipText = text
            text = ""
            layoutParams = LinearLayout.LayoutParams(dockSize, dockSize).apply { marginStart = dp(10) }
            setBackgroundResource(if (taper) R.drawable.taper_action else R.drawable.native_home_primary)
            elevation = 0f
            clipToOutline = true
            compoundDrawablePadding = 0
            val inset = (dockSize - (compoundDrawablesRelative[0]?.intrinsicWidth ?: dp(24))) / 2
            setPaddingRelative(inset, 0, inset, 0)
            TextViewCompat.setCompoundDrawableTintList(this, ColorStateList.valueOf(context.nxColor(R.attr.nxOnAction)))
        }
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
                duration = view.resources.getInteger(R.integer.native_count_duration).toLong()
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
