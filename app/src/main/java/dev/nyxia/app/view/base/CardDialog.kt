package dev.nyxia.app.view.base

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.WindowManager
import dev.nyxia.app.R

internal fun Context.cardDialog(content: View, widthDp: Int, radiusDp: Int): Dialog {
    val density = resources.displayMetrics.density
    val maxWidth = (resources.configuration.screenWidthDp - 40).coerceAtLeast(1)
    val native = nativeStyle
    if (native) {
        content.setBackgroundResource(R.drawable.native_modal)
        content.clipToOutline = true
    } else content.background = SmoothCardDrawable(nxColor(R.attr.nxSurface), radiusDp * density)
    return Dialog(this).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(content)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((minOf(widthDp, maxWidth) * density).toInt(), WRAP_CONTENT)
            setDimAmount(0.32f)
            setWindowAnimations(0)
            if (native && Build.VERSION.SDK_INT >= 31 && windowManager.isCrossWindowBlurEnabled) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = (24 * density).toInt() }
            }
        }
        if (!context.animationsEnabled()) return@apply
        // Fade only the inner content so text behind the panel never shows through.
        val foreground = if (native && content is android.widget.ScrollView) content.getChildAt(0) else content
        if (!native || foreground !== content) foreground.alpha = 0f
        content.scaleX = if (native) 0.97f else 0.94f
        content.scaleY = content.scaleX
        content.translationY = (if (native) 8 else 10) * density
        setOnShowListener {
            val duration = if (native) content.resources.getInteger(R.integer.native_panel_duration).toLong() else 235L
            if (foreground !== content) foreground.animate().alpha(1f)
                .setDuration(160L).setInterpolator(NyxiaMotion.settle).start()
            content.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(duration).setInterpolator(NyxiaMotion.rebound).start()
        }
    }
}
