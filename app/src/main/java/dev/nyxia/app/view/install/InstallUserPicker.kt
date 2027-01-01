package dev.nyxia.app.view.install

import android.content.Context
import androidx.appcompat.app.AlertDialog
import dev.nyxia.app.R
import dev.nyxia.app.app.AppManager
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.core.system.user.BUserInfo

object InstallUserPicker {

    fun show(
        context: Context,
        onSelected: (Int) -> Unit,
        onCancelled: (() -> Unit)? = null
    ): AlertDialog? {
        val users = BlackBoxCore.get().users
        if (users.isEmpty()) {
            return null
        }
        val labels = users.map { labelForUser(context, it) }.toTypedArray()
        val dialog = AlertDialog.Builder(context)
            .setTitle(R.string.install_choose_user)
            .setItems(labels) { _, which ->
                users.getOrNull(which)?.let { onSelected(it.id) }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> onCancelled?.invoke() }
            .setOnCancelListener { onCancelled?.invoke() }
            .create()
        dialog.show()
        return dialog
    }

    private fun labelForUser(context: Context, user: BUserInfo): String {
        val remark = AppManager.mRemarkSharedPreferences.getString("Remark${user.id}", null)
            ?.takeIf { it.isNotBlank() }
        val fallbackName = user.name?.takeIf { it.isNotBlank() } ?: context.getString(R.string.default_user, user.id)
        return if (remark != null && remark != fallbackName) {
            "$remark ($fallbackName)"
        } else {
            remark ?: fallbackName
        }
    }
}
