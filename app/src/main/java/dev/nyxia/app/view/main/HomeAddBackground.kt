package dev.nyxia.app.view.main

import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.R
import dev.nyxia.app.view.base.nxColor

internal fun View.styleHomeAdd(pager: View) {
    val density = resources.displayMetrics.density
    val glass = if (Build.VERSION.SDK_INT >= 31) PagerGlass(this, pager) else GradientDrawable()
    glass.cornerRadius = 32f * density
    glass.setColor(ColorUtils.setAlphaComponent(context.nxColor(R.attr.nxAction), 210))
    glass.setStroke((density * 0.7f).toInt().coerceAtLeast(1), 0x55ffffff)
    background = glass
    clipToOutline = true
}

@RequiresApi(31)
private class PagerGlass(private val button: View, private val pager: View) :
    GradientDrawable(), ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private val radius = 10f * button.resources.displayMetrics.density
    private val inset = (radius * 2).toInt()
    private val canvasColor = button.context.nxColor(R.attr.nxCanvas)
    private val content = RenderNode("Home pager content")
    private val layer = RenderNode("Home add backdrop").apply {
        setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
    }

    init {
        button.addOnAttachStateChangeListener(this)
        if (button.isAttachedToWindow) onViewAttachedToWindow(button)
    }

    override fun onViewAttachedToWindow(v: View) {
        v.viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onViewDetachedFromWindow(v: View) {
        v.viewTreeObserver.removeOnPreDrawListener(this)
        layer.discardDisplayList()
        content.discardDisplayList()
    }

    override fun onPreDraw(): Boolean {
        if (!button.isHardwareAccelerated || !button.isShown || button.width == 0 || pager.height == 0) return true
        // ViewPager2 keeps a single RecyclerView child. Its RenderNode updates with the list.
        content.setPosition(0, 0, pager.width, pager.height)
        content.translationX = pager.x - button.x + inset
        content.translationY = pager.y - button.y + inset
        if (!content.hasDisplayList()) {
            val canvas = content.beginRecording()
            try {
                pager.draw(canvas)
            } finally {
                content.endRecording()
            }
        }
        val resized = layer.setPosition(-inset, -inset, button.width + inset, button.height + inset)
        if (resized || !layer.hasDisplayList()) {
            val canvas = layer.beginRecording()
            try {
                canvas.drawColor(canvasColor)
                canvas.drawRenderNode(content)
            } finally {
                layer.endRecording()
            }
        }
        return true
    }

    override fun draw(canvas: Canvas) {
        if (canvas.isHardwareAccelerated && layer.hasDisplayList()) canvas.drawRenderNode(layer)
        super.draw(canvas)
    }
}
