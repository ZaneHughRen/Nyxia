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
import kotlin.math.sqrt

/** Only the outgoing frame and search state survive AppCompat's night-mode recreation. */
class HomeThemeTransition : ViewModel() {
    var searchQuery: String? = null
    private var frame: Bitmap? = null
    private var oldStatus = 0
    private var oldNavigation = 0

    fun capture(root: View, window: Window, ready: () -> Unit) {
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
            try {
                PixelCopy.request(window, area, bitmap, { result ->
                    if (root.isAttachedToWindow) {
                        if (result == PixelCopy.SUCCESS) frame = bitmap
                        ready()
                    }
                }, root.handler)
            } catch (_: Exception) {
                ready()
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
        val bitmap = frame
        if (bitmap == null) {
            button.alpha = 1f
            button.rotation = 0f
            button.isClickable = true
            return
        }
        frame = null
        val status = window.statusBarColor
        val navigation = window.navigationBarColor
        val previous = BitmapDrawable(root.resources, bitmap).apply { setFilterBitmap(true) }
        val angle = if (dark) -38f else 38f
        button.isClickable = false
        window.statusBarColor = oldStatus
        window.navigationBarColor = oldNavigation
        root.doOnPreDraw {
            previous.setBounds(0, 0, root.width, root.height)
            root.overlay.add(previous)
            val fade = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 360
                interpolator = PathInterpolator(0.32f, 0f, 0.16f, 1f)
                addUpdateListener {
                    val t = it.animatedValue as Float
                    previous.alpha = ((1f - t) * 255).toInt()
                    val icon = ((t - 0.72f) / 0.28f).coerceIn(0f, 1f)
                    button.alpha = icon
                    button.rotation = angle * (1f - icon)
                    window.statusBarColor = ColorUtils.blendARGB(oldStatus, status, t)
                    window.navigationBarColor = ColorUtils.blendARGB(oldNavigation, navigation, t)
                }
            }
            val cleanup = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) = fade.cancel()
            }
            root.addOnAttachStateChangeListener(cleanup)
            fade.doOnEnd {
                root.removeOnAttachStateChangeListener(cleanup)
                root.overlay.remove(previous)
                button.rotation = 0f
                button.alpha = 1f
                button.isClickable = true
                window.statusBarColor = status
                window.navigationBarColor = navigation
            }
            fade.start()
        }
    }
}
