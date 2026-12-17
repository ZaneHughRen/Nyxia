package dev.nyxia.app.view.base

import android.app.Dialog
import dev.nyxia.app.R

abstract class LoadingActivity : BaseActivity() {
    private var loading: Dialog? = null

    fun showLoading() {
        if (isFinishing || isDestroyed || loading?.isShowing == true) return
        val content = layoutInflater.inflate(R.layout.nyxia_loading, null)
        loading = cardDialog(content, 112, 30).apply {
            setCancelable(false)
            window?.setDimAmount(0.22f)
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
