package dev.nyxia.app.view.base

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.preference.PreferenceManager
import dev.nyxia.app.R

val Context.nyxiaStyle: String
    get() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        return prefs.getString("ui_theme", null)
            ?: if (prefs.getBoolean("native_style", false)) "native" else "classic"
    }

val Context.nativeStyle: Boolean
    get() = nyxiaStyle == "native"

val Context.taperStyle: Boolean
    get() = nyxiaStyle == "taper"

val Context.styledHome: Boolean
    get() = nativeStyle || taperStyle

@ColorInt
fun Context.nxColor(@AttrRes attr: Int): Int {
    val value = TypedValue()
    check(theme.resolveAttribute(attr, value, true)) { "Unresolved Nyxia color $attr" }
    return value.data
}

fun View.nxTick() {
    performHapticFeedback(if (Build.VERSION.SDK_INT >= 27) HapticFeedbackConstants.CLOCK_TICK
        else HapticFeedbackConstants.VIRTUAL_KEY)
}

internal class NativeBackdrop(context: Context, private val scenic: Boolean) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val canvasColor = ContextCompat.getColor(context, R.color.native_canvas)
    private val mist = ContextCompat.getColor(context, R.color.native_mist)
    private val glow = ContextCompat.getColor(context, R.color.native_glow)
    private val sky = Paint(Paint.DITHER_FLAG)
    private val light = Paint(Paint.DITHER_FLAG)
    private val dusk = ContextCompat.getColor(context, R.color.native_dusk)
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val day = context.resources.getBoolean(R.bool.nyxia_light_bars)
    private var alpha = 255

    override fun onBoundsChange(bounds: Rect) {
        if (scenic) {
            sky.shader = LinearGradient(0f, 0f, 0f, 580 * density, intArrayOf(mist, dusk, canvasColor),
                floatArrayOf(0f, .56f, .82f), Shader.TileMode.CLAMP)
            val x = bounds.width() * .8f
            val y = 175 * density
            light.shader = RadialGradient(x, y, (bounds.width() / 2f).coerceAtLeast(1f),
                intArrayOf(ColorUtils.setAlphaComponent(glow, if (day) 140 else 62),
                    ColorUtils.setAlphaComponent(glow, if (day) 41 else 18), ColorUtils.setAlphaComponent(glow, 0)),
                floatArrayOf(0f, .33f, 1f), Shader.TileMode.CLAMP)
            disc.shader = RadialGradient(x, y, 17 * density, intArrayOf(0xfffffbf0.toInt(), 0xfffffbf0.toInt(), 0x00fffbf0),
                floatArrayOf(0f, .82f, 1f), Shader.TileMode.CLAMP)
        } else {
            sky.shader = LinearGradient(0f, 0f, 0f, 330 * density, ColorUtils.setAlphaComponent(mist, 230),
                ColorUtils.setAlphaComponent(mist, 0), Shader.TileMode.CLAMP)
            light.shader = RadialGradient(bounds.width() * .92f, 85 * density, 250 * density,
                ColorUtils.setAlphaComponent(glow, if (day) 87 else 34), ColorUtils.setAlphaComponent(glow, 0), Shader.TileMode.CLAMP)
        }
    }

    override fun draw(canvas: Canvas) {
        if (alpha <= 0) return
        canvas.drawColor(ColorUtils.setAlphaComponent(canvasColor, alpha))
        canvas.drawRect(bounds, sky)
        canvas.drawRect(bounds, light)
        if (scenic && day && bounds.height() > 500 * density) {
            canvas.drawCircle(bounds.width() * .8f, 175 * density, 17 * density, disc)
        }
    }

    override fun setAlpha(alpha: Int) {
        this.alpha = alpha
        sky.alpha = alpha
        light.alpha = alpha
        disc.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        sky.colorFilter = filter
        light.colorFilter = filter
        disc.colorFilter = filter
        invalidateSelf()
    }

    override fun getOpacity() = PixelFormat.OPAQUE
}
