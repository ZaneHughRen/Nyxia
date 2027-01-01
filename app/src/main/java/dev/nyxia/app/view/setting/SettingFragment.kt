package dev.nyxia.app.view.setting

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.view.View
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
import dev.nyxia.app.R
import dev.nyxia.app.app.AppFreezeManager
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.NyxiaMotion
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.styledHome
import dev.nyxia.app.view.base.nyxiaStyle
import dev.nyxia.app.view.storage.StoragePermission
import top.niunaijun.blackbox.utils.LogHistory
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SettingFragment : PreferenceFragmentCompat() {

    private var vpnPromptInFlight = false

    private val storagePermission by lazy { StoragePermission(requireContext()) }

    private val vpnPermissionResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        vpnPromptInFlight = false
        val allowed = result.resultCode == android.app.Activity.RESULT_OK && Build.VERSION.SDK_INT < 34
        AppManager.mBlackBoxLoader.invalidUseVpnNetwork(allowed)
        findPreference<SettingPreference>("use_vpn_network")?.updateChecked(allowed)
        toast(if (allowed) R.string.restart_module else R.string.vpn_denied)
    }

    private val storageSettingsResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        storagePermission.endAuthorization()
        refreshStorageAccess()
    }

    private val storageLegacyResult = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        storagePermission.endAuthorization()
        refreshStorageAccess()
    }

    override fun onResume() {
        super.onResume()
        storagePermission.endAuthorization()
        refreshStorageAccess()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        setDivider(null)
        val inset = (16 * resources.displayMetrics.density).toInt()
        listView.apply {
            setPadding(inset, 0, inset, inset * 2)
            clipToPadding = false
            itemAnimator = null
            if (savedInstanceState == null && !context.styledHome && context.animationsEnabled()) {
                alpha = 0f
                translationY = inset * 0.5f
                animate().alpha(1f).translationY(0f).setDuration(220)
                    .setInterpolator(NyxiaMotion.settle).start()
            }
        }
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.setting, rootKey)
        val loader = AppManager.mBlackBoxLoader
        val defaults = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val clipboard = requireContext().getSharedPreferences("CompatRules", android.content.Context.MODE_PRIVATE)

        bindSwitch("dark_mode", defaults.getBoolean("dark_mode", false)) { enabled ->
            defaults.edit().putBoolean("dark_mode", enabled).apply()
            AppCompatDelegate.setDefaultNightMode(
                if (enabled) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
            )
        }
        bindSwitch("allow_share_clipboard", clipboard.getBoolean("allow_share_clipboard", true)) {
            clipboard.edit().putBoolean("allow_share_clipboard", it).apply()
        }
        bindSwitch("freeze_app_instantly", AppFreezeManager.isInstantFreezeButtonEnabled(),
            R.string.freeze_app_instantly_dialog_title, R.string.freeze_app_instantly_dialog_message) {
            AppFreezeManager.setInstantFreezeButtonEnabled(it)
        }
        bindSwitch("auto_freeze", AppFreezeManager.isGlobalAutoFreezeEnabled(),
            R.string.auto_freeze_toggle_title, R.string.auto_freeze_toggle_message) {
            AppFreezeManager.setGlobalAutoFreezeEnabled(it)
            toast(if (it) R.string.auto_freeze_master_enabled else R.string.auto_freeze_master_disabled)
        }
        bindSwitch("host_signing_fallback", defaults.getBoolean("host_signing_fallback", false),
            R.string.host_signing_fallback_dialog_title, R.string.host_signing_fallback_dialog_message, true) {
            defaults.edit().putBoolean("host_signing_fallback", it).apply()
        }
        bindSwitch("root_hide", loader.hideRoot(), R.string.hide_root, R.string.root_hide_confirm,
            true, loader::invalidHideRoot)
        bindSwitch("daemon_enable", loader.daemonEnable(), R.string.daemon_enable, R.string.daemon_enable_confirm,
            true, loader::invalidDaemonEnable)
        bindSwitch("disable_flag_secure", loader.disableFlagSecure(), R.string.disable_flag_secure,
            R.string.disable_flag_secure_summary, true, loader::invalidDisableFlagSecure)

        val vpn = requireNotNull(findPreference<SettingPreference>("use_vpn_network"))
        if (Build.VERSION.SDK_INT >= 34) {
            if (loader.useVpnNetwork()) loader.invalidUseVpnNetwork(false)
            vpn.isEnabled = false
            vpn.summary = getString(R.string.vpn_not_supported_android14)
        } else {
            vpn.updateChecked(loader.useVpnNetwork())
            vpn.onSwitchClick = {
                if (!vpnPromptInFlight && !storagePermission.isRequestPending) {
                    val enable = !vpn.switchChecked
                    val intent = if (enable) VpnService.prepare(requireContext()) else null
                    if (intent != null) {
                        try {
                            vpnPromptInFlight = true
                            vpnPermissionResult.launch(intent)
                        } catch (e: Exception) {
                            vpnPromptInFlight = false
                        }
                    } else {
                        loader.invalidUseVpnNetwork(enable)
                        vpn.updateChecked(enable)
                        toast(R.string.restart_module)
                    }
                }
            }
        }
        findPreference<Preference>("gms_manager")?.setOnPreferenceClickListener {
            showGmsSettings()
            true
        }
        initStorageAccess()
        initStyle()
        initSendLogs()
        initClearLogs()
        initAbout()
    }

    private fun initStorageAccess() {
        val pref = findPreference<SettingPreference>("host_storage_access") ?: return
        pref.setOnPreferenceClickListener {
            val permanentlyDenied = storagePermission.isLegacyPermanentlyDenied { permission ->
                shouldShowRequestPermissionRationale(permission)
            }
            if (permanentlyDenied) {
                storagePermission.openAppDetails(storageSettingsResult, vpnPromptInFlight)
            } else {
                storagePermission.beginAuthorization(
                    storageSettingsResult, storageLegacyResult, vpnPromptInFlight
                )
            }
            refreshStorageAccess()
            true
        }
        refreshStorageAccess()
    }

    private fun refreshStorageAccess() {
        val pref = findPreference<SettingPreference>("host_storage_access") ?: return
        pref.summary = getString(
            if (storagePermission.isGranted()) R.string.host_storage_summary_granted
            else R.string.host_storage_summary_denied
        )
    }

    /** Switches between the classic graphite-gold look and the Native glass look. */
    private fun initStyle() {
        val pref = findPreference<SettingPreference>("app_style") ?: return
        pref.summary = styleName()
        pref.setOnPreferenceClickListener {
            val current = requireContext().nyxiaStyle
            val labels = arrayOf(
                getString(R.string.style_classic),
                getString(R.string.style_native),
                getString(R.string.style_taper)
            )
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.app_style)
                .setSingleChoiceItems(labels, when (current) {
                    "native" -> 1
                    "taper" -> 2
                    else -> 0
                }) { dialog, which ->
                    dialog.dismiss()
                    val selected = when (which) {
                        1 -> "native"
                        2 -> "taper"
                        else -> "classic"
                    }
                    if (selected != current) {
                        PreferenceManager.getDefaultSharedPreferences(requireContext()).edit()
                            .putString("ui_theme", selected)
                            .putBoolean("native_style", selected == "native")
                            .apply()
                        toast(R.string.style_changed)
                        requireActivity().recreate()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            true
        }
    }

    private fun styleName() = when (requireContext().nyxiaStyle) {
        "native" -> getString(R.string.style_native)
        "taper" -> getString(R.string.style_taper)
        else -> getString(R.string.style_classic)
    }

    private fun initAbout() {
        val about = findPreference<SettingPreference>("about_entry") ?: return
        val versionName = runCatching {
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        }.getOrNull()
        if (!versionName.isNullOrBlank()) {
            about.summary = getString(R.string.about_version_format, versionName)
        }
        about.setOnPreferenceClickListener {
            AboutActivity.start(requireContext())
            true
        }
    }

    private fun bindSwitch(
        key: String,
        initial: Boolean,
        title: Int = 0,
        message: Int = 0,
        restart: Boolean = false,
        save: (Boolean) -> Unit
    ) {
        val pref = requireNotNull(findPreference<SettingPreference>(key))
        pref.updateChecked(initial)
        fun commit(enabled: Boolean) {
            save(enabled)
            pref.updateChecked(enabled)
            if (restart) toast(R.string.restart_module)
        }
        pref.onSwitchClick = {
            if (!pref.switchChecked && message != 0) {
                AlertDialog.Builder(requireContext())
                    .setTitle(title)
                    .setMessage(message)
                    .setPositiveButton(R.string.enable) { _, _ -> commit(true) }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            } else {
                commit(!pref.switchChecked)
            }
        }
    }

    private fun initSendLogs() {
        findPreference<Preference>("send_logs")?.setOnPreferenceClickListener { pref ->
            val context = requireContext()
            val dir = File(context.cacheDir, "shared_logs")
            pref.isEnabled = false
            viewLifecycleOwner.lifecycleScope.launch {
                val recent = try {
                    withContext(Dispatchers.IO) { recentLogs(dir).take(3) }
                } finally {
                    pref.isEnabled = true
                }
                if (recent.isEmpty()) {
                    sendLog(pref, dir)
                } else {
                    val date = SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault())
                    val options = listOf(getString(R.string.share_logs_new)) + recent.map {
                        getString(R.string.share_logs_retry, date.format(Date(it.lastModified())),
                            Formatter.formatShortFileSize(context, it.length()))
                    }
                    AlertDialog.Builder(context)
                        .setTitle(R.string.share_logs_chooser_title)
                        .setItems(options.toTypedArray()) { _, index ->
                            sendLog(pref, dir, recent.getOrNull(index - 1))
                        }.show()
                }
            }
            true
        }
    }

    private fun initClearLogs() {
        findPreference<Preference>("clear_logs")?.setOnPreferenceClickListener { pref ->
            AlertDialog.Builder(requireContext())
                .setTitle(R.string.clear_logs_title)
                .setMessage(R.string.clear_logs_message)
                .setPositiveButton(R.string.clear_logs_confirm) { _, _ ->
                    pref.isEnabled = false
                    val context = requireContext().applicationContext
                    viewLifecycleOwner.lifecycleScope.launch {
                        val cleared = withContext(Dispatchers.IO) {
                            val sharedLogs = File(context.cacheDir, "shared_logs")
                            val removedExports = sharedLogs.listFiles().orEmpty()
                                .filter { it.isExportedLog() }
                                .all { it.delete() }
                            LogHistory.clear(context.cacheDir) && removedExports
                        }
                        pref.isEnabled = true
                        toast(if (cleared) R.string.clear_logs_done else R.string.clear_logs_failed)
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            true
        }
    }

    private fun File.isExportedLog(): Boolean = name.startsWith("nyxia_log_") && extension == "txt"

    private fun recentLogs(dir: File): List<File> = dir.listFiles().orEmpty()
        .filter { it.isExportedLog() && it.length() > 0 }
        .sortedByDescending { it.lastModified() }

    private fun sendLog(pref: Preference, dir: File, previous: File? = null) {
        val context = requireContext().applicationContext
        pref.isEnabled = false
        if (previous == null) toast(R.string.share_logs_preparing)
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    previous ?: buildShareableLogFile(context, dir)
                }
                check(file.isFile)
                shareLogFile(file)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("NyxiaLogs", "Log export failed", e)
                toast(R.string.share_logs_failed)
            } finally {
                pref.isEnabled = true
            }
        }
    }

    private fun buildShareableLogFile(context: Context, outDir: File): File {
        outDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val temp = File.createTempFile("nyxia_log_${stamp}_", ".part", outDir)
        val outFile = File(outDir, "${temp.nameWithoutExtension}.txt")
        try {
            val header = buildString {
                append("Caption: Manual Log Share from Settings\n\n")
                append(getDeviceInfoString())
                runCatching {
                    appendLine("Nyxia: ${context.packageManager.getPackageInfo(context.packageName, 0).versionName}")
                    val camera = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA)
                    appendLine("Host camera permission at export: ${camera == android.content.pm.PackageManager.PERMISSION_GRANTED}")
                    runCatching {
                        fun granted(name: String) = androidx.core.content.ContextCompat.checkSelfPermission(context, name) == android.content.pm.PackageManager.PERMISSION_GRANTED
                        val legacy = "write=${granted(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)}, read=${granted(android.Manifest.permission.READ_EXTERNAL_STORAGE)}"
                        val manager = if (Build.VERSION.SDK_INT >= 30) android.os.Environment.isExternalStorageManager().toString() else "unsupported"
                        val media = if (Build.VERSION.SDK_INT >= 33) {
                            "image=${granted(android.Manifest.permission.READ_MEDIA_IMAGES)}, video=${granted(android.Manifest.permission.READ_MEDIA_VIDEO)}, audio=${granted(android.Manifest.permission.READ_MEDIA_AUDIO)}"
                        } else "unsupported"
                        appendLine("Host storage permission at export: legacy($legacy), allFilesAccess=$manager, media($media)")
                    }.onFailure { appendLine("Host storage permission at export: unavailable (${it.javaClass.simpleName})") }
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
                if (Build.VERSION.SDK_INT >= 30) {
                    appendLine("Recent host process exits (last 30 min, up to 10):")
                    runCatching {
                        val manager = requireNotNull(context.getSystemService(android.app.ActivityManager::class.java))
                        val exits = manager.getHistoricalProcessExitReasons(context.packageName, 0, 10)
                        val now = System.currentTimeMillis()
                        val recent = exits.filter { it.timestamp in (now - 30 * 60_000L)..now }
                        if (recent.isEmpty()) appendLine("  none reported")
                        val time = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
                        for (exit in recent) {
                            appendLine("  ${time.format(Date(exit.timestamp))} pid=${exit.pid} reason=${exit.reason} status=${exit.status}")
                        }
                    }.onFailure { appendLine("  unavailable (${it.javaClass.simpleName})") }
                }
                append("\n\n--- LOGCAT ---\n")
            }
            FileOutputStream(temp).use { fos ->
                fos.write(header.toByteArray(StandardCharsets.UTF_8))
                val history = top.niunaijun.blackbox.utils.LogHistory.copyTo(context.cacheDir, fos)
                fos.write("\n\n--- LIVE LOGCAT (may overlap history) ---\n".toByteArray())
                val process = ProcessBuilder("logcat", "-d", "-v", "threadtime")
                    .redirectErrorStream(true).start()
                try {
                    val bytes = process.inputStream.use { it.copyTo(fos) }
                    val status = process.waitFor()
                    if (status != 0 || bytes == 0L) {
                        check(history > 0) { "Logcat dump failed or empty" }
                        fos.write("\nLive logcat unavailable (exit $status)\n".toByteArray())
                    }
                } finally {
                    process.destroy()
                }
            }
            check(temp.renameTo(outFile))
        } finally {
            temp.delete()
        }
        recentLogs(outDir).filterNot { it == outFile }.drop(2).forEach { it.delete() }
        return outFile
    }

    private fun shareLogFile(file: File) {
        val context = requireContext()
        val authority = context.packageName + ".fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            clipData = ClipData.newRawUri(file.name, uri)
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
