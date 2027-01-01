package dev.nyxia.app.view.main

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.ViewModel
import com.google.android.material.card.MaterialCardView
import dev.nyxia.app.R
import dev.nyxia.app.view.base.animationsEnabled
import kotlin.math.sqrt

/** Only the outgoing frame and search state survive AppCompat's night-mode recreation. */
class HomeThemeTransition : ViewModel() {
    var searchQuery: String? = null
    private var frame: Bitmap? = null
    private var oldStatus = 0
    private var oldNavigation = 0

    // Cleanup of the reveal currently running (if any), so a new capture or reveal, or the
    // ViewModel going away, always unwinds the old overlay and status-bar colours first.
    private var active: (() -> Unit)? = null

    private fun cancelActive() {
        val current = active
        active = null
        current?.invoke()
    }

    fun capture(root: View, window: Window, ready: () -> Unit) {
        cancelActive()
        frame = null
        val width = root.width
        val height = root.height
        if (!root.isAttachedToWindow || width == 0 || height == 0) return ready()
        val scale = sqrt(2_097_152f / (width * height)).coerceAtMost(1f)
        oldStatus = window.statusBarColor
        oldNavigation = window.navigationBarColor
        val bitmap = try {
            Bitmap.createBitmap((width * scale).toInt(), (height * scale).toInt(), Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return ready()
        }
        if (Build.VERSION.SDK_INT >= 26) {
            // Read the composited content, including GPU outlines, shadows and the card's rounded mask.
            val pos = IntArray(2)
            root.getLocationInWindow(pos)
            val area = Rect(pos[0], pos[1], pos[0] + width, pos[1] + height)
            var delivered = false
            var listener: View.OnAttachStateChangeListener? = null
            fun finish(result: Int) {
                if (delivered) return
                delivered = true
                listener?.let { root.removeOnAttachStateChangeListener(it) }
                if (root.isAttachedToWindow && result == PixelCopy.SUCCESS) frame = bitmap
                ready()
            }
            val detach = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    // The window went away before the copy landed: drop the frame but still let
                    // the requested theme change go through.
                    finish(PixelCopy.ERROR_UNKNOWN)
                }
            }
            listener = detach
            root.addOnAttachStateChangeListener(detach)
            try {
                PixelCopy.request(window, area, bitmap, { result -> finish(result) }, root.handler)
            } catch (_: IllegalArgumentException) {
                finish(PixelCopy.ERROR_UNKNOWN)
            }
            return
        }
        // Older Android releases ignore clipToOutline on a software canvas.
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        root.background?.draw(canvas)
        val hero = root.findViewById<MaterialCardView>(R.id.home_hero)
        if (hero.isShown && hero.radius > 0f) {
            val heroPos = IntArray(2)
            val rootPos = IntArray(2)
            hero.getLocationInWindow(heroPos)
            root.getLocationInWindow(rootPos)
            val left = (heroPos[0] - rootPos[0]).toFloat()
            val top = (heroPos[1] - rootPos[1]).toFloat()
            val bounds = RectF(left, top, left + hero.width, top + hero.height)
            canvas.clipPath(Path().apply {
                fillType = Path.FillType.EVEN_ODD
                addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
                addRect(bounds, Path.Direction.CW)
                addRoundRect(bounds, hero.radius, hero.radius, Path.Direction.CW)
            })
        }
        root.draw(canvas)
        frame = bitmap
        ready()
    }

    fun reveal(root: View, button: View, window: Window, dark: Boolean) {
        cancelActive()
        val bitmap = frame ?: return
        frame = null
        val status = window.statusBarColor
        val navigation = window.navigationBarColor
        button.rotation = 0f
        button.alpha = 1f
        button.isClickable = true
        if (!root.context.animationsEnabled()) {
            window.statusBarColor = status
            window.navigationBarColor = navigation
            return
        }
        val previous = BitmapDrawable(root.resources, bitmap).apply { setFilterBitmap(true) }
        val angle = if (dark) -38f else 38f
        button.isClickable = false
        window.statusBarColor = oldStatus
        window.navigationBarColor = oldNavigation

        var finished = false
        var fade: ValueAnimator? = null
        var cleanup: (() -> Unit)? = null
        val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                cleanup?.invoke()
            }
        }
        cleanup = {
            if (!finished) {
                finished = true
                active = null
                fade?.let { anim ->
                    anim.removeAllUpdateListeners()
                    anim.removeAllListeners()
                    anim.cancel()
                }
                fade = null
                root.overlay.remove(previous)
                root.removeOnAttachStateChangeListener(detach)
                button.rotation = 0f
                button.alpha = 1f
                button.isClickable = true
                window.statusBarColor = status
                window.navigationBarColor = navigation
            }
        }
        active = { cleanup?.invoke() }
        root.addOnAttachStateChangeListener(detach)

        root.doOnPreDraw {
            if (!finished) {
                if (!root.isAttachedToWindow || root.width == 0 || root.height == 0) {
                    cleanup?.invoke()
                } else {
                    button.alpha = 0f
                    button.rotation = angle
                    previous.setBounds(0, 0, root.width, root.height)
                    root.overlay.add(previous)
                    val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 360
                        interpolator = PathInterpolator(0.32f, 0f, 0.16f, 1f)
                        addUpdateListener {
                            if (!finished) {
                                val t = it.animatedValue as Float
                                previous.alpha = ((1f - t) * 255).toInt()
                                val icon = ((t - 0.72f) / 0.28f).coerceIn(0f, 1f)
                                button.alpha = icon
                                button.rotation = angle * (1f - icon)
                                window.statusBarColor = ColorUtils.blendARGB(oldStatus, status, t)
                                window.navigationBarColor = ColorUtils.blendARGB(oldNavigation, navigation, t)
                            }
                        }
                    }
                    fade = anim
                    anim.doOnEnd {
                        fade = null
                        cleanup?.invoke()
                    }
                    anim.start()
                }
            }
        }
    }

    override fun onCleared() {
        cancelActive()
        frame = null
    }
}
