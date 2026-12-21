package dev.nyxia.app.view.base

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils


open class BaseActivity : AppCompatActivity() {
    var isNativeStyle = false
        private set
    var isTaperStyle = false
        private set

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        isNativeStyle = nativeStyle
        isTaperStyle = taperStyle
        if (isNativeStyle) setTheme(dev.nyxia.app.R.style.Theme_Nyxia_Native)
        else if (isTaperStyle) setTheme(dev.nyxia.app.R.style.Theme_Nyxia_Taper)
        super.onCreate(savedInstanceState)
    }

    override fun setContentView(view: View) {
        val hasHomeHero = view.findViewById<View>(dev.nyxia.app.R.id.home_hero) != null
        if (isNativeStyle || isTaperStyle) {
            view.background = if (isTaperStyle) TaperBackdrop(this)
            else NativeBackdrop(this, hasHomeHero)
            if (isNativeStyle && !hasHomeHero) {
                val canvas = ContextCompat.getColor(this, dev.nyxia.app.R.color.native_canvas)
                val mist = ContextCompat.getColor(this, dev.nyxia.app.R.color.native_mist)
                window.statusBarColor = ColorUtils.compositeColors(
                    ColorUtils.setAlphaComponent(mist, 230), canvas
                )
            }
        }
        super.setContentView(view)
        if ((isNativeStyle || isTaperStyle) && !hasHomeHero) {
            view.alpha = 1f
            view.translationY = 8f * resources.displayMetrics.density
            view.animate().translationY(0f)
                .setDuration(resources.getInteger(dev.nyxia.app.R.integer.native_panel_duration).toLong())
                .setInterpolator(android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start()
        }
    }

    private var boostedRate = 0f
    private val releaseBoost = Runnable {
        val params = window.attributes
        if (boostedRate > 0f && params.preferredRefreshRate == boostedRate) {
            params.preferredRefreshRate = 0f
            window.attributes = params
        }
        boostedRate = 0f
    }

    override fun onResume() {
        super.onResume()
        if ((isNativeStyle || isTaperStyle) != styledHome
            || (isTaperStyle != taperStyle)) {
            recreate()
            return
        }
        if (Build.VERSION.SDK_INT >= 35) {
            val params = window.attributes
            val boost = params.preferredDisplayModeId == 0 && params.preferredRefreshRate == 0f &&
                getSystemService(PowerManager::class.java)?.isPowerSaveMode == false
            window.frameRateBoostOnTouchEnabled = boost
            findViewById<View>(android.R.id.content)?.requestedFrameRate =
                if (boost) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (Build.VERSION.SDK_INT in 23..34) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    window.decorView.removeCallbacks(releaseBoost)
                    if (boostedRate == 0f) requestInteractionRate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    // Keep the request during the initial fling, then return control to Android.
                    if (boostedRate > 0f) window.decorView.postDelayed(releaseBoost, 1200L)
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    @androidx.annotation.RequiresApi(23)
    private fun requestInteractionRate() {
        val params = window.attributes
        if (params.preferredDisplayModeId != 0 || params.preferredRefreshRate != 0f) return
        if ((getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode) return
        val display = window.decorView.display ?: return
        val current = display.mode
        var peak = current.refreshRate
        for (mode in display.supportedModes) {
            if (mode.physicalWidth == current.physicalWidth && mode.physicalHeight == current.physicalHeight) {
                peak = maxOf(peak, mode.refreshRate)
            }
        }
        if (peak < 70f || peak <= display.refreshRate) return
        boostedRate = peak
        params.preferredRefreshRate = peak
        window.attributes = params
    }

    override fun onPause() {
        if (boostedRate > 0f) {
            window.decorView.removeCallbacks(releaseBoost)
            releaseBoost.run()
        }
        super.onPause()
    }

    protected fun initToolbar(toolbar: Toolbar,title:Int, showBack: Boolean = false, onBack: (() -> Unit)? = null) {
        setSupportActionBar(toolbar)
        toolbar.setTitle(title)
        if (showBack) {
            supportActionBar?.let {
                it.setDisplayHomeAsUpEnabled(true)
                toolbar.setNavigationOnClickListener {
                    if (onBack != null) {
                        onBack()
                    }
                    finish()
                }
            }
        }
    }

    protected fun currentUserID():Int{
        return intent.getIntExtra("userID", 0)
    }
}