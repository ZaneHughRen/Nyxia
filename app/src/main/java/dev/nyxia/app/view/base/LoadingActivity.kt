package dev.nyxia.app.view.base

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import dev.nyxia.app.R

abstract class LoadingActivity : BaseActivity() {
    private var loading: Dialog? = null

    fun showLoading() {
        if (isFinishing || isDestroyed || loading?.isShowing == true) return
        loading = Dialog(this).apply {
            setCancelable(false)
            requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
            setContentView(R.layout.nyxia_loading)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setDimAmount(0.24f)
            show()
        }
    }

    fun hideLoading() {
        loading?.dismiss()
        loading = null
    }

    override fun onDestroy() {
        hideLoading()
        super.onDestroy()
    }
}
