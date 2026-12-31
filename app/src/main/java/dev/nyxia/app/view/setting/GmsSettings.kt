package dev.nyxia.app.view.setting

import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import dev.nyxia.app.R
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.util.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import java.util.concurrent.atomic.AtomicBoolean

private val gmsBusy = AtomicBoolean(false)

internal fun SettingFragment.showGmsSettings() {
    val core = BlackBoxCore.get()
    val row = requireNotNull(findPreference<Preference>("gms_manager"))
    viewLifecycleOwner.lifecycleScope.launch {
        row.isEnabled = false
        val spaces = try {
            withContext(Dispatchers.IO) {
                val supported = core.isSupportGms()
                core.users.mapNotNull { user ->
                    val installed = core.isInstallGms(user.id)
                    if (!supported && !installed) return@mapNotNull null
                    user.id to installed
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            toast(R.string.error_title)
            return@launch
        } finally {
            row.isEnabled = true
        }
        if (spaces.isEmpty()) {
            toast(R.string.no_gms)
            return@launch
        }
        val names = spaces.map { (id, _) ->
            AppManager.mRemarkSharedPreferences.getString("Remark$id", null)?.takeIf { it.isNotBlank() }
                ?: if (id == 0) getString(R.string.detail_space_personal) else getString(R.string.detail_space_number, id)
        }
        val labels = spaces.mapIndexed { index, (_, installed) ->
            val status = if (installed) R.string.setting_switch_on else R.string.setting_switch_off
            "${names[index]} · ${getString(status)}"
        }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.gms_manager)
            .setItems(labels.toTypedArray()) { _, index ->
                val (id, installed) = spaces[index]
                val action = if (installed) R.string.disable_gms else R.string.enable_gms
                val warning = if (installed) getString(R.string.disable_gms_hint)
                    else getString(R.string.enable_gms_hint) + "\n\n" + getString(R.string.enable_gms_warning)
                AlertDialog.Builder(requireContext())
                    .setTitle("${names[index]} · ${getString(action)}")
                    .setMessage(warning)
                    .setPositiveButton(action) { _, _ -> changeGms(row, id, !installed) }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}

private fun SettingFragment.changeGms(row: Preference, id: Int, enable: Boolean) {
    viewLifecycleOwner.lifecycleScope.launch {
        if (!gmsBusy.compareAndSet(false, true)) return@launch
        row.isEnabled = false
        val failure = if (enable) R.string.install_fail_no_msg else R.string.uninstall_fail
        try {
            val result = withContext(Dispatchers.IO) {
                val core = BlackBoxCore.get()
                when {
                    core.isInstallGms(id) == enable -> R.string.gms_manager
                    enable -> if (core.installGms(id).success) R.string.install_success else failure
                    core.uninstallGms(id) -> R.string.uninstall_success
                    else -> failure
                }
            }
            toast(result)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            toast(failure)
        } finally {
            gmsBusy.set(false)
            row.isEnabled = true
        }
    }
}
