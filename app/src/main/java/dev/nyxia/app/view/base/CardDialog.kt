package dev.nyxia.app.view.base

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.view.animation.PathInterpolator
import dev.nyxia.app.R

internal fun Context.cardDialog(content: View, widthDp: Int, radiusDp: Int): Dialog {
    val density = resources.displayMetrics.density
    val maxWidth = (resources.configuration.screenWidthDp - 40).coerceAtLeast(1)
    if (nativeStyle) content.setBackgroundResource(R.drawable.native_panel)
    else content.background = SmoothCardDrawable(nxColor(R.attr.nxSurface), radiusDp * density)
    return Dialog(this).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(content)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((minOf(widthDp, maxWidth) * density).toInt(), WRAP_CONTENT)
            setDimAmount(0.32f)
            setWindowAnimations(0)
        }
        content.alpha = 0f
        content.scaleX = 0.94f
        content.scaleY = 0.94f
        content.translationY = 10f * density
        setOnShowListener {
            content.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(235).setInterpolator(PathInterpolator(0.18f, 0.8f, 0.2f, 1f)).start()
        }
    }
}
