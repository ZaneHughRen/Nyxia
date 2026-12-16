package dev.nyxia.app.view.setting

import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.os.Build
import androidx.core.content.FileProvider
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroupAdapter
import top.niunaijun.blackbox.BlackBoxCore
import dev.nyxia.app.R
import dev.nyxia.app.app.AppFreezeManager
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.util.toast
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingFragment : PreferenceFragmentCompat() {

    private lateinit var vpnPref: SettingPreference

    private val vpnPermissionResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (!::vpnPref.isInitialized) {
                    return@registerForActivityResult
                }
                if (result.resultCode == android.app.Activity.RESULT_OK) {
                    AppManager.mBlackBoxLoader.invalidUseVpnNetwork(true)
                    vpnPref.setSwitchChecked(true)
                    toast(R.string.restart_module)
                } else {
                    AppManager.mBlackBoxLoader.invalidUseVpnNetwork(false)
                    vpnPref.setSwitchChecked(false)
                    toast(R.string.vpn_denied)
                }
            }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.setting, rootKey)

        initClipboardShare()
        initDarkMode()

        initHostSigningFallback()
        initInstantFreezeButton()

        if (Build.VERSION.SDK_INT >= 34) {
            val vpnPref = findPreference<SettingPreference>("use_vpn_network")
            if (vpnPref != null) {
                try {
                    AppManager.mBlackBoxLoader.invalidUseVpnNetwork(false)
                } catch (_: Exception) {
                }
                vpnPref.setSwitchChecked(false, false)
                vpnPref.isEnabled = false
                vpnPref.summary = getString(R.string.vpn_not_supported_android14)
            }
        }

        bindEngineSwitch("root_hide") { AppManager.mBlackBoxLoader.hideRoot() }
        bindEngineSwitch("daemon_enable") { AppManager.mBlackBoxLoader.daemonEnable() }
        bindEngineSwitch("use_vpn_network") { AppManager.mBlackBoxLoader.useVpnNetwork() }
        bindEngineSwitch("disable_flag_secure") { AppManager.mBlackBoxLoader.disableFlagSecure() }

        initSendLogs()
        initAboutLinks()
    }

    /**
     * Mirrors an engine switch into its row. Turning it on asks for confirmation
     * first, so every toggle goes through [SettingPreference.onSwitchClick].
     */
    private fun bindEngineSwitch(
            key: String,
            readValue: () -> Boolean
    ) {
        val pref = findPreference<SettingPreference>(key) ?: return
        val checked = runCatching { readValue() }.getOrDefault(false)
        pref.makeSwitchRow()
        pref.setSwitchChecked(checked, false)

        pref.onSwitchClick = {
            val wasChecked = pref.switchChecked
            if (wasChecked) {
                when (key) {
                    "use_vpn_network" -> AppManager.mBlackBoxLoader.invalidUseVpnNetwork(false)
                    "disable_flag_secure" -> AppManager.mBlackBoxLoader.invalidDisableFlagSecure(false)
                    "root_hide" -> AppManager.mBlackBoxLoader.invalidHideRoot(false)
                    "daemon_enable" -> AppManager.mBlackBoxLoader.invalidDaemonEnable(false)
                }
                pref.setSwitchChecked(false)
                toast(R.string.restart_module)
            } else {
                confirmEnable(key, pref)
            }
        }
    }

    /** Asks before a switch is turned on; only after confirmation is it applied. */
    private fun confirmEnable(key: String, pref: SettingPreference) {
        if (key == "use_vpn_network") {
            if (Build.VERSION.SDK_INT >= 34) {
                toast(R.string.vpn_not_supported_android14)
                pref.setSwitchChecked(false)
                return
            }
            val vpnIntent = VpnService.prepare(requireContext())
            if (vpnIntent == null) {
                AppManager.mBlackBoxLoader.invalidUseVpnNetwork(true)
                pref.setSwitchChecked(true)
                toast(R.string.restart_module)
            } else {
                vpnPref = pref
                vpnPermissionResult.launch(vpnIntent)
            }
            return
        }
        if (key == "host_signing_fallback" || key == "freeze_app_instantly") {
            // These rows confirm inside their own preference change listener.
            pref.setSwitchChecked(false)
            return
        }
        val titleRes: Int
        val messageRes: Int
        when (key) {
            "disable_flag_secure" -> {
                titleRes = R.string.disable_flag_secure
                messageRes = R.string.disable_flag_secure_summary
            }
            "root_hide" -> {
                titleRes = R.string.hide_root
                messageRes = R.string.root_hide_confirm
            }
            "daemon_enable" -> {
                titleRes = R.string.daemon_enable
                messageRes = R.string.daemon_enable_confirm
            }
            else -> return
        }
        AlertDialog.Builder(requireContext())
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setPositiveButton(R.string.enable) { _, _ ->
                    applySwitch(key, true)
                    pref.setSwitchChecked(true)
                    toast(R.string.restart_module)
                }
                .setNegativeButton(R.string.cancel) { _, _ ->
                    pref.setSwitchChecked(false)
                }
                .show()
    }

    private fun applySwitch(key: String, value: Boolean) {
        when (key) {
            "root_hide" -> AppManager.mBlackBoxLoader.invalidHideRoot(value)
            "daemon_enable" -> AppManager.mBlackBoxLoader.invalidDaemonEnable(value)
            "disable_flag_secure" -> AppManager.mBlackBoxLoader.invalidDisableFlagSecure(value)
        }
    }

    private fun initInstantFreezeButton() {
        val pref = findPreference<SettingPreference>("freeze_app_instantly") ?: return
        pref.makeSwitchRow()
        pref.setSwitchChecked(AppFreezeManager.isInstantFreezeButtonEnabled(), false)
        pref.onSwitchClick = {
            val wasChecked = pref.switchChecked
            if (wasChecked) {
                AppFreezeManager.setInstantFreezeButtonEnabled(false)
                pref.setSwitchChecked(false)
            } else {
                confirmEnable("freeze_app_instantly", pref)
            }
        }
    }

    private fun initHostSigningFallback() {
        val pref = findPreference<SettingPreference>("host_signing_fallback") ?: return
        val sp = PreferenceManager.getDefaultSharedPreferences(requireContext())
        pref.makeSwitchRow()
        pref.setSwitchChecked(sp.getBoolean(pref.key, false), false)
        pref.onSwitchClick = {
            val wasChecked = pref.switchChecked
            if (wasChecked) {
                PreferenceManager.getDefaultSharedPreferences(requireContext())
                        .edit().putBoolean(pref.key, false).apply()
                pref.setSwitchChecked(false)
                toast(R.string.restart_module)
            } else {
                confirmEnable("host_signing_fallback", pref)
            }
        }
    }

    private fun initClipboardShare() {
        val pref = findPreference<SettingPreference>("allow_share_clipboard") ?: return
        var checked = true
        try {
            val sp = requireContext().getSharedPreferences(
                "CompatRules", android.content.Context.MODE_PRIVATE)
            checked = sp.getBoolean("allow_share_clipboard", true)
        } catch (_: Exception) {
        }
        pref.makeSwitchRow()
        pref.setSwitchChecked(checked, false)
        pref.onSwitchClick = {
            val next = !pref.switchChecked
            try {
                val sp = requireContext().getSharedPreferences(
                    "CompatRules", android.content.Context.MODE_MULTI_PROCESS)
                sp.edit().putBoolean("allow_share_clipboard", next).apply()
            } catch (_: Exception) {
            }
            pref.setSwitchChecked(next)
        }
    }

    private fun initDarkMode() {
        val darkModePref = findPreference<SettingPreference>("dark_mode") ?: return

        // Ensure UI reflects persisted preference (in case delegate was changed elsewhere).
        var checked = false
        try {
            val sp = PreferenceManager.getDefaultSharedPreferences(requireContext())
            checked = sp.getBoolean("dark_mode", false)
        } catch (_: Exception) {
        }
        darkModePref.makeSwitchRow()
        darkModePref.setSwitchChecked(checked, false)
        darkModePref.onSwitchClick = {
            val enabled = !darkModePref.switchChecked
            darkModePref.setSwitchChecked(enabled)
            AppCompatDelegate.setDefaultNightMode(
                if (enabled) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
            // Apply immediately.
            activity?.recreate()
        }
    }

    private fun initSendLogs() {
        val sendLogsPreference: Preference? = findPreference("send_logs")
        sendLogsPreference?.setOnPreferenceClickListener {
            it.isEnabled = false
            toast(R.string.share_logs_preparing)
            Thread {
                try {
                    val logFile = buildShareableLogFile()
                    activity?.runOnUiThread {
                        sendLogsPreference.isEnabled = true
                        shareLogFile(logFile)
                    }
                } catch (_: Exception) {
                    activity?.runOnUiThread {
                        sendLogsPreference.isEnabled = true
                        toast(R.string.share_logs_failed)
                    }
                }
            }.start()
            true
        }
    }

    private fun initAboutLinks() {
        val linkMap = mapOf(
            "about_owner" to "https://github.com/ZaneHughRen",
            "about_newblackbox" to "https://github.com/ALEX5402/NewBlackbox",
            "about_virtualapp" to "https://github.com/asLody/VirtualApp",
            "about_virtualapk" to "https://github.com/didi/VirtualAPK",
            "about_dobby" to "https://github.com/jmpews/Dobby",
            "about_xdl" to "https://github.com/hexhacking/xDL",
            "about_blackreflection" to "https://github.com/CodingGay/BlackReflection",
            "about_freereflection" to "https://github.com/tiann/FreeReflection"
        )

        for ((key, url) in linkMap) {
            findPreference<Preference>(key)?.setOnPreferenceClickListener {
                openLink(url)
                true
            }
        }

        findPreference<SettingPreference>("about_ai_note")?.apply {
            isSelectable = false
            showArrow = false
        }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            toast(R.string.share_logs_failed)
        }
    }

    private fun buildShareableLogFile(): File {
        val context = requireContext()
        val outDir = File(context.cacheDir, "shared_logs")
        if (!outDir.exists()) {
            outDir.mkdirs()
        }

        val fileName = "nyxia_log_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.txt"
        val outFile = File(outDir, fileName)
        FileOutputStream(outFile).use { fos ->
            val header = buildString {
                append("Caption: Manual Log Share from Settings\n\n")
                append(getDeviceInfoString())
                runCatching {
                    appendLine("Nyxia: ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}")
                    if (Build.VERSION.SDK_INT >= 26) {
                        val provider = android.webkit.WebView.getCurrentWebViewPackage()
                        appendLine("WebView: ${provider?.packageName} ${provider?.versionName}")
                    }
                    if (Build.VERSION.SDK_INT >= 23) {
                        val cm = requireNotNull(context.getSystemService(android.net.ConnectivityManager::class.java))
                        val net = cm.activeNetwork
                        val caps = net?.let { cm.getNetworkCapabilities(it) }
                        val link = net?.let { cm.getLinkProperties(it) }
                        appendLine("Host network at export: active=${net != null}, validated=${caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)}, dnsCount=${link?.dnsServers?.size}, proxy=${link?.httpProxy != null}")
                    }
                }.onFailure { appendLine("Network snapshot unavailable: ${it.javaClass.simpleName}") }
                append("\n\n--- LOGCAT ---\n")
            }
            fos.write(header.toByteArray(StandardCharsets.UTF_8))

            val process = Runtime.getRuntime().exec("logcat -d -v threadtime")
            process.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val len = input.read(buffer)
                    if (len <= 0) break
                    fos.write(buffer, 0, len)
                }
            }
        }
        return outFile
    }

    private fun shareLogFile(file: File) {
        val context = requireContext()
        val authority = context.packageName + ".fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.debug_logs_subject))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(sendIntent, getString(R.string.share_logs_chooser_title)))
    }

    private fun getDeviceInfoString(): String {
        return buildString {
            append("DEVICE INFORMATION\n")
            append("------------------\n")
            append("Android Version: ").append(Build.VERSION.RELEASE).append("\n")
            append("SDK Level: ").append(Build.VERSION.SDK_INT).append("\n")
            append("Build ID: ").append(Build.ID).append("\n")
            append("Build Display: ").append(Build.DISPLAY).append("\n")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                append("Security Patch: ").append(Build.VERSION.SECURITY_PATCH).append("\n")
            }
            append("Manufacturer: ").append(Build.MANUFACTURER).append("\n")
            append("Brand: ").append(Build.BRAND).append("\n")
            append("Model: ").append(Build.MODEL).append("\n")
            append("Device: ").append(Build.DEVICE).append("\n")
            append("Product: ").append(Build.PRODUCT).append("\n")
            append("Board: ").append(Build.BOARD).append("\n")
            append("Hardware: ").append(Build.HARDWARE).append("\n")
            append("Supported ABIs: ").append(Build.SUPPORTED_ABIS.joinToString()).append("\n")
        }
    }
}
