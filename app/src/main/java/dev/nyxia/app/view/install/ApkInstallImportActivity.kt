package dev.nyxia.app.view.install

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.ViewModelProvider
import dev.nyxia.app.R
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.LoadingActivity

class ApkInstallImportActivity : LoadingActivity() {

    private lateinit var viewModel: ApkInstallViewModel
    private var pickerDialog: AlertDialog? = null
    private var pickerShown = false
    private var handlingResult = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_apk_install_import)

        val uris = extractApkUris(intent)
        if (uris.isEmpty()) {
            toast(R.string.apk_install_import_empty)
            finish()
            return
        }

        Log.i(TAG, "Received APK install intent: action=${intent.action} type=${intent.type} count=${uris.size}")

        viewModel = ViewModelProvider(this).get(ApkInstallViewModel::class.java)
        viewModel.state.observe(this) { state ->
            when (state) {
                is ApkInstallViewModel.State.Picking -> showPicker(uris)
                is ApkInstallViewModel.State.Installing -> showLoading()
                is ApkInstallViewModel.State.Finished -> {
                    if (!handlingResult) {
                        handlingResult = true
                        hideLoading()
                        val outcome = buildString {
                            if (state.successCount > 0) {
                                append(getString(R.string.apk_install_imported_count, state.successCount))
                            }
                            if (state.total > state.successCount) {
                                if (isNotEmpty()) append(" · ")
                                val message = state.error?.takeIf { it.isNotBlank() }
                                append(if (message == null) getString(R.string.install_fail_no_msg)
                                else getString(R.string.install_fail, message))
                            }
                        }
                        if (outcome.isNotEmpty()) toast(outcome)
                        finish()
                        viewModel.consumeResult()
                    }
                }
                is ApkInstallViewModel.State.Done -> if (!isFinishing) finish()
            }
        }
    }

    private fun showPicker(uris: List<Uri>) {
        if (pickerShown || isFinishing || isDestroyed) return
        pickerShown = true
        pickerDialog?.dismiss()
        val dialog = InstallUserPicker.show(
            context = this,
            onSelected = { userId ->
                pickerDialog = null
                installApks(userId, uris)
            },
            onCancelled = { finish() }
        )
        if (dialog == null) {
            pickerShown = false
            toast(R.string.apk_install_import_failed)
            finish()
        } else {
            pickerDialog = dialog
        }
    }

    private fun installApks(userId: Int, uris: List<Uri>) {
        if (isFinishing || isDestroyed) return
        viewModel.install(userId, uris)
    }

    override fun onDestroy() {
        pickerDialog?.dismiss()
        pickerDialog = null
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun extractApkUris(intent: Intent): List<Uri> {
        val result = linkedSetOf<Uri>()

        intent.data?.let(result::add)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let(result::add)
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)?.forEach(result::add)
        } else {
            (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)?.let(result::add)
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach(result::add)
        }

        val clipData = intent.clipData
        if (clipData != null) {
            for (index in 0 until clipData.itemCount) {
                clipData.getItemAt(index)?.uri?.let(result::add)
            }
        }

        return result.toList()
    }

    companion object {
        private const val TAG = "ApkInstallImport"
    }
}
