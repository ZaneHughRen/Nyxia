package dev.nyxia.app.view.permission

import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import com.google.android.material.switchmaterial.SwitchMaterial
import androidx.lifecycle.lifecycleScope
import dev.nyxia.app.R
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.databinding.DetailActivityPermissionBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.view.base.BaseActivity
import dev.nyxia.app.view.base.animationsEnabled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.entity.pm.AppPermissionStore

/**
 * 单个访客应用的权限页。
 *
 * 「允许访问」组：开关打开 = 放行，直接写 AppPermissionStore，访客进程下次检查自动生效。
 * 「数据隔离」组：开关打开 = 隔离，是 canReadDeviceMedia 的取反（底层默认 false = 隔离）。
 */
class AppPermissionActivity : BaseActivity() {

    companion object {
        const val EXTRA_PACKAGE = "packageName"
        const val EXTRA_LABEL = "label"
        const val EXTRA_USER_ID = "userId"
    }

    private val viewBinding: DetailActivityPermissionBinding by inflate()

    private lateinit var guestPackage: String
    private var userId = 0
    private var awaitingCamera = false
    private val cameraPermission = registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        awaitingCamera = false
        if (::guestPackage.isInitialized) {
            val saved = AppPermissionStore.setAllowed(guestPackage, AppPermissionStore.CAMERA, granted)
            // 回读实际保存的状态，避免保存失败时界面显示未生效的值。
            bindCamera()
            if (!saved) showSaveFailure()
            if (!granted) android.widget.Toast.makeText(this, R.string.camera_permission_needed,
                android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun hasCameraPermission() = androidx.core.content.ContextCompat.checkSelfPermission(
        this, android.Manifest.permission.CAMERA
    ) == android.content.pm.PackageManager.PERMISSION_GRANTED

    override fun onResume() {
        super.onResume()
        if (::guestPackage.isInitialized) bindCamera()
    }

    private fun bindCamera() {
        with(viewBinding.switchCamera) {
            setOnCheckedChangeListener(null)
            isEnabled = !awaitingCamera
            isChecked = hasCameraPermission() && AppPermissionStore.isAllowed(guestPackage, AppPermissionStore.CAMERA)
            setOnCheckedChangeListener { toggle, checked ->
                if (checked && !hasCameraPermission()) {
                    if (awaitingCamera) return@setOnCheckedChangeListener
                    awaitingCamera = true
                    toggle.isEnabled = false
                    try {
                        cameraPermission.launch(android.Manifest.permission.CAMERA)
                    } catch (_: Exception) {
                        awaitingCamera = false
                        bindCamera()
                        showSaveFailure()
                    }
                } else if (!AppPermissionStore.setAllowed(guestPackage, AppPermissionStore.CAMERA, checked)) {
                    toggle.setOnCheckedChangeListener(null)
                    toggle.isChecked = !checked
                    bindCamera()
                    showSaveFailure()
                }
            }
        }
    }

    private val allowRows: List<Pair<String, SwitchMaterial>> by lazy {
        with(viewBinding) {
            listOf(
                AppPermissionStore.LOCATION to switchLocation,
                AppPermissionStore.CAMERA to switchCamera,
                AppPermissionStore.MICROPHONE to switchMicrophone,
                AppPermissionStore.NOTIFICATION to switchNotification,
                AppPermissionStore.CLIPBOARD to switchClipboard,
                AppPermissionStore.STORAGE_WRITE to switchStorageWrite,
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(viewBinding.root)
        initToolbar(viewBinding.toolbarLayout.toolbar, R.string.app_permissions, true)

        guestPackage = intent.getStringExtra(EXTRA_PACKAGE) ?: run { finish(); return }
        userId = intent.getIntExtra(EXTRA_USER_ID, 0)
        bindHeader()
        bindRows()
    }

    private fun bindHeader() = with(viewBinding) {
        val remark = runCatching {
            AppManager.mRemarkSharedPreferences.getString("Remark$userId", null)
        }.getOrNull()?.takeIf { it.isNotBlank() }
        appLabel.text = intent.getStringExtra(EXTRA_LABEL)?.takeIf { it.isNotBlank() } ?: guestPackage
        appPackage.text = guestPackage
        val space = remark ?: if (userId == 0) getString(R.string.detail_space_personal)
            else getString(R.string.detail_space_number, userId)
        spaceName.text = getString(R.string.detail_perm_space, space)
        showIcon(null)
        lifecycleScope.launch {
            val icon = withContext(Dispatchers.IO) { loadIcon() }
            if (!isDestroyed) showIcon(icon)
        }
    }

    // 图标读不到（例如应用不在当前空间）时退回匿匣标记。
    private suspend fun loadIcon(): Drawable? = withContext(Dispatchers.IO) {
        try {
            // 只加载这一个应用的图标，不遍历整个空间。
            val pm = BlackBoxCore.getPackageManager()
            val info = BlackBoxCore.getBPackageManager().getApplicationInfo(guestPackage, 0, userId)
            info?.let { runCatching { it.loadIcon(pm) }.getOrNull() }
        } catch (_: Exception) {
            null
        }
    }

    private fun showIcon(icon: Drawable?) = with(viewBinding) {
        if (icon == null) {
            appIcon.visibility = View.GONE
            appIconFallback.visibility = View.VISIBLE
        } else {
            appIconFallback.visibility = View.GONE
            appIcon.setImageDrawable(icon)
            appIcon.visibility = View.VISIBLE
        }
    }

    private fun bindRows() {
        val saved = try {
            AppPermissionStore.getForPackage(guestPackage) ?: JSONObject()
        } catch (_: Exception) {
            JSONObject()
        }
        for (toggle in allowRows.map { it.second } + viewBinding.switchMedia) {
            val row = toggle.parent as View
            row.setOnClickListener { toggle.performClick() }
        }
        if (isNativeStyle) {
            // The switch itself plays the system tick; rows only animate press.
            for (toggle in allowRows.map { it.second } + viewBinding.switchMedia) {
                attachPress(toggle.parent as View)
            }
        }
        for ((key, toggle) in allowRows) {
            if (key == AppPermissionStore.CAMERA) continue
            toggle.isChecked = saved.optBoolean(key, true)
            bindAllowToggle(key, toggle)
        }
        val isolated = try {
            !AppPermissionStore.canReadDeviceMedia(guestPackage, userId)
        } catch (_: Exception) {
            true
        }
        with(viewBinding) {
            switchMedia.isChecked = isolated
            renderMediaHint(isolated)
        }
        bindMediaToggle()
    }

    private fun bindAllowToggle(key: String, toggle: SwitchMaterial) {
        toggle.setOnCheckedChangeListener { _, checked ->
            if (!AppPermissionStore.setAllowed(guestPackage, key, checked)) {
                toggle.setOnCheckedChangeListener(null)
                toggle.isChecked = !checked
                bindAllowToggle(key, toggle)
                showSaveFailure()
            }
        }
    }

    private fun bindMediaToggle() {
        with(viewBinding.switchMedia) {
            setOnCheckedChangeListener { toggle, on ->
                if (AppPermissionStore.setAllowed(guestPackage, AppPermissionStore.deviceMediaKey(userId), !on)) {
                    renderMediaHint(on)
                } else {
                    toggle.setOnCheckedChangeListener(null)
                    toggle.isChecked = !on
                    bindMediaToggle()
                    renderMediaHint(!on)
                    showSaveFailure()
                }
            }
        }
    }

    private fun showSaveFailure() {
        android.widget.Toast.makeText(this, R.string.error_title, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun attachPress(target: View) {
        if (!animationsEnabled()) return
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate().scaleX(0.985f).scaleY(0.985f).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
                }
            }
            false
        }
    }

    private fun renderMediaHint(isolated: Boolean) = with(viewBinding) {
        mediaHintState.setText(
            if (isolated) R.string.detail_perm_media_on else R.string.detail_perm_media_off
        )
    }
}
