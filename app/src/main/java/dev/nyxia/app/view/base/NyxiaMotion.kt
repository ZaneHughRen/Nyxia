package dev.nyxia.app.view.base

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.animation.PathInterpolator

internal object NyxiaMotion {
    val settle = PathInterpolator(0.2f, 0f, 0f, 1f)
    val rebound = PathInterpolator(0.24f, 0.9f, 0.32f, 1.18f)
}

internal fun Context.animationsEnabled(): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) return ValueAnimator.areAnimatorsEnabled()
    return try {
        Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    } catch (_: SecurityException) {
        true
    }
}
