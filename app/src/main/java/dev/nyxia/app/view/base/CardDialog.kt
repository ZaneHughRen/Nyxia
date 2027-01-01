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
    val taper = taperStyle
    if (native) {
        content.setBackgroundResource(R.drawable.native_modal)
        content.clipToOutline = true
    } else {
        val radius = if (taper) resources.getDimension(R.dimen.taper_card) else radiusDp * density
        val stroke = if (taper) density else 0.5f * density
        content.background = SmoothCardDrawable(
            nxColor(R.attr.nxSurface), radius,
            strokeColor = nxColor(R.attr.nxHairline), strokeWidth = stroke
        )
    }
    val dim = when {
        native -> 0.34f
        taper -> 0.38f
        else -> 0.42f
    }
    val animation = when {
        native -> R.style.NxDialogNative
        taper -> R.style.NxDialogTaper
        else -> R.style.NxDialogClassic
    }
    return CardDialogWindow(this, content, animation).apply {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        setContentView(content)
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((minOf(widthDp, maxWidth) * density).toInt(), WRAP_CONTENT)
            setDimAmount(dim)
            if (native && Build.VERSION.SDK_INT >= 31 && windowManager.isCrossWindowBlurEnabled) {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = (24 * density).toInt() }
            }
        }
    }
}

/**
 * Window animations are applied when the dialog is shown, so toggling system animations between
 * creation and display is respected, and the content is always left at its resting transform.
 */
private class CardDialogWindow(
    context: Context,
    private val content: View,
    private val animation: Int
) : Dialog(context) {
    override fun show() {
        window?.setWindowAnimations(if (context.animationsEnabled()) animation else 0)
        super.show()
    }

    override fun onStart() {
        super.onStart()
        content.animate().cancel()
        content.alpha = 1f
        content.translationX = 0f
        content.translationY = 0f
        content.scaleX = 1f
        content.scaleY = 1f
    }
}
