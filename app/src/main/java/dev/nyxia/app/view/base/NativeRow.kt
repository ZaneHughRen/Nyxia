package dev.nyxia.app.view.base

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.R

/** Clip the rim at shared edges so adjacent rows read as one panel. */
internal fun View.nativeRowBackground(first: Boolean, last: Boolean): RippleDrawable {
    val radius = resources.getDimension(R.dimen.native_panel)
    val top = if (first) radius else 0f
    val bottom = if (last) radius else 0f
    val hairline = resources.getDimensionPixelSize(R.dimen.native_rim_width)
    val glass = GradientDrawable().apply {
        cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
        setColor(context.nxColor(R.attr.nxGlass))
        setStroke(hairline, ContextCompat.getColor(context, R.color.native_rim))
    }
    val fill = InsetDrawable(glass, 0, if (first) 0 else -hairline, 0, if (last) 0 else -hairline)
    val ripple = ColorUtils.setAlphaComponent(context.nxColor(R.attr.nxInk), 0x12)
    return RippleDrawable(ColorStateList.valueOf(ripple), fill, null)
}
