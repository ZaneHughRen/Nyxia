package dev.nyxia.app.view.storage

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.core.content.ContextCompat

/**
 * Host storage access only: all-files access on Android 11+, legacy read/write below that.
 * Sandbox per-app permissions are handled elsewhere and are not touched here.
 */
class StoragePermission(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(
        StoragePermissionPrompt.PREFS_NAME, Context.MODE_PRIVATE
    )
    private val prompt = StoragePermissionPrompt(
        alreadyExplained = { prefs.getBoolean(StoragePermissionPrompt.KEY_EXPLAINED, false) },
        markExplained = {
            prefs.edit().putBoolean(StoragePermissionPrompt.KEY_EXPLAINED, true).apply()
        }
    )
    private val gate = StoragePermissionGate()

    val isRequestPending: Boolean get() = gate.pending

    fun isGranted(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            isLegacyGranted()
        }
    } catch (e: Exception) {
        Log.w(TAG, "Unable to read storage permission state", e)
        false
    }

    fun shouldAutoExplain(): Boolean = prompt.shouldAutoExplain(isGranted())

    fun onAutoExplanationShown() = prompt.onAutoExplanationShown()

    /**
     * True when a legacy runtime request was already made and the system will no longer show
     * its dialog, so the next explicit user action should open app details instead.
     */
    fun isLegacyPermanentlyDenied(shouldShowRationale: (String) -> Boolean): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            !isLegacyGranted() &&
            prefs.getBoolean(KEY_LEGACY_REQUESTED, false) &&
            !shouldShowRationale(Manifest.permission.READ_EXTERNAL_STORAGE) &&
            !shouldShowRationale(Manifest.permission.WRITE_EXTERNAL_STORAGE)

    /**
     * Opens the system authorization UI once. Returns false when another request is still in
     * flight or the user has not picked a resolver yet.
     */
    fun beginAuthorization(
        settingsLauncher: ActivityResultLauncher<Intent>,
        legacyLauncher: ActivityResultLauncher<Array<String>>,
        blockedByOther: Boolean = false
    ): Boolean {
        if (!gate.tryBegin(blockedByOther)) return false
        val launched = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                launchAllFilesSettings(settingsLauncher)
            } else if (isLegacyGranted()) {
                settingsLauncher.launch(appDetailsIntent())
                true
            } else {
                prefs.edit().putBoolean(KEY_LEGACY_REQUESTED, true).apply()
                legacyLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_EXTERNAL_STORAGE,
                        Manifest.permission.WRITE_EXTERNAL_STORAGE
                    )
                )
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open storage authorization", e)
            false
        }
        if (!launched) gate.end()
        return launched
    }

    fun openAppDetails(
        settingsLauncher: ActivityResultLauncher<Intent>,
        blockedByOther: Boolean = false
    ): Boolean {
        if (!gate.tryBegin(blockedByOther)) return false
        val launched = try {
            settingsLauncher.launch(appDetailsIntent())
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open app details", e)
            false
        }
        if (!launched) gate.end()
        return launched
    }

    fun endAuthorization() = gate.end()

    private fun isLegacyGranted(): Boolean =
        granted(Manifest.permission.READ_EXTERNAL_STORAGE) &&
            granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    private fun launchAllFilesSettings(launcher: ActivityResultLauncher<Intent>): Boolean {
        val specific = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
            .setData(Uri.parse("package:${appContext.packageName}"))
        return try {
            launcher.launch(specific)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Opening app all-files settings failed, trying global page", e)
            try {
                launcher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                true
            } catch (e2: Exception) {
                Log.w(TAG, "Unable to open all-files settings", e2)
                false
            }
        }
    }

    private fun appDetailsIntent(): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${appContext.packageName}"))

    companion object {
        private const val TAG = "StoragePermission"
        private const val KEY_LEGACY_REQUESTED = "legacy_requested"
    }
}
