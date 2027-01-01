package dev.nyxia.app.view.spoof

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import dev.nyxia.app.R
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.databinding.ActivityDeviceSpoofingBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.BaseActivity
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.nxTick
import top.niunaijun.blackbox.fake.device.DeviceSpoofManager
import top.niunaijun.blackbox.fake.device.DeviceSpoofProfile

class DeviceSpoofingActivity : BaseActivity() {
    private val viewBinding: ActivityDeviceSpoofingBinding by inflate()
    private var excluded = emptySet<String>()
    private var resetDialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(viewBinding.root)
        initToolbar(viewBinding.toolbarLayout.toolbar, R.string.device_spoofing, true)
        viewBinding.spaceName.text = spaceName()
        bindCurrentProfile()
        savedInstanceState?.getStringArrayList("excluded")?.let { setExclusions(it.toSet()) }
        initActions()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putStringArrayList("excluded", ArrayList(excluded))
        super.onSaveInstanceState(outState)
    }

    private fun spaceName(): String {
        val remark = runCatching {
            AppManager.mRemarkSharedPreferences.getString("Remark${currentUserID()}", null)
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (remark != null) return remark
        return if (currentUserID() == 0) getString(R.string.detail_space_personal)
        else getString(R.string.detail_space_number, currentUserID())
    }

    private fun bindCurrentProfile() {
        try {
            val user = currentUserID()
            fillFields(DeviceSpoofManager.getProfile(user))
            viewBinding.wechatTablet.isChecked = DeviceSpoofManager.isTabletEnabled(user)
            setExclusions(DeviceSpoofManager.getExcludedApps(user))
        } catch (_: Exception) {
            toast(R.string.device_spoofing_load_failed)
            viewBinding.acceptChangeButton.isEnabled = false
        }
    }

    private fun setExclusions(packages: Set<String>) {
        excluded = packages
        viewBinding.exclusionsCount.text = resources.getQuantityString(
            R.plurals.detail_spoof_excluded_count, packages.size, packages.size)
        if (DeviceSpoofManager.WECHAT in packages) viewBinding.wechatTablet.isChecked = false
    }

    private fun initActions() = with(viewBinding) {
        exclusionsButton.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            ExcludedAppsDialog.show(this@DeviceSpoofingActivity, currentUserID(), excluded, ::setExclusions)
        }
        wechatTablet.setOnCheckedChangeListener { _, enabled ->
            if (enabled && DeviceSpoofManager.WECHAT in excluded) {
                setExclusions(excluded - DeviceSpoofManager.WECHAT)
            }
        }
        wechatTabletRow.setOnClickListener { wechatTablet.toggle() }
        if (isNativeStyle) {
            listOf(exclusionsButton, wechatTabletRow, presetButton, randomizeButton,
                acceptChangeButton, resetDefaultsButton).forEach {
                attachPress(it)
            }
        }
        fun select(preset: Preset, randomizeId: Boolean = false) {
            deviceManufacturerEdit.setText(preset.manufacturer)
            deviceModelEdit.setText(preset.model)
            if (randomizeId) androidIdEdit.setText(DeviceSpoofManager.randomAndroidId())
            if (animationsEnabled()) {
                val fields = listOfNotNull(deviceManufacturerEdit, deviceModelEdit, androidIdEdit.takeIf { randomizeId })
                fields.forEach { field ->
                    field.animate().cancel()
                    field.alpha = 0.45f
                    field.translationY = 4f * resources.displayMetrics.density
                    field.animate().alpha(1f).translationY(0f).setDuration(180).start()
                }
            }
        }
        randomizeButton.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            select(presets.filterNot { it.model == deviceModelEdit.text.toString().trim() }.random(), randomizeId = true)
        }
        supportFragmentManager.setFragmentResultListener(DevicePresetSheet.RESULT, this@DeviceSpoofingActivity) { _, result ->
            val preset = presets.firstOrNull { it.model == result.getString("model") } ?: return@setFragmentResultListener
            select(preset)
            toast(R.string.device_preset_loaded)
        }
        presetButton.setOnClickListener {
            if (supportFragmentManager.findFragmentByTag(DevicePresetSheet.RESULT) != null) return@setOnClickListener
            if (isNativeStyle) it.nxTick()
            WindowInsetsControllerCompat(window, root).hide(WindowInsetsCompat.Type.ime())
            currentFocus?.clearFocus()
            DevicePresetSheet().apply {
                arguments = bundleOf(
                    "manufacturer" to deviceManufacturerEdit.text.toString().trim(),
                    "model" to deviceModelEdit.text.toString().trim()
                )
            }.showNow(supportFragmentManager, DevicePresetSheet.RESULT)
        }
        acceptChangeButton.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            val manufacturer = deviceManufacturerEdit.text.toString().trim()
            val model = deviceModelEdit.text.toString().trim()
            val input = androidIdEdit.text.toString().trim()
            val androidId = if (input.equals("random", true)) DeviceSpoofManager.randomAndroidId() else input
            if (manufacturer.isBlank() || model.isBlank()) {
                toast(R.string.device_spoofing_fill_required)
                return@setOnClickListener
            }
            if (!DeviceSpoofManager.isValidAndroidId(androidId)) {
                toast(R.string.device_spoofing_invalid_android_id)
                return@setOnClickListener
            }
            persist(R.string.device_spoofing_saved) {
                DeviceSpoofManager.saveUserProfile(currentUserID(), manufacturer, model, androidId,
                    excluded, wechatTablet.isChecked)
            }
        }
        resetDefaultsButton.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            resetDialog?.dismiss()
            resetDialog = AlertDialog.Builder(this@DeviceSpoofingActivity)
                .setMessage(R.string.spoof_reset_confirm)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.device_spoofing_reset_to_default) { _, _ ->
                    persist(R.string.device_spoofing_reset) { DeviceSpoofManager.resetToDefaults(currentUserID()) }
                }.show()
        }
    }

    override fun onDestroy() {
        resetDialog?.dismiss()
        resetDialog = null
        super.onDestroy()
    }

    private fun attachPress(target: View) {
        if (!animationsEnabled()) return
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
                }
            }
            false
        }
    }

    private fun persist(success: Int, save: () -> Boolean) {
        if (runCatching(save).getOrDefault(false)) {
            bindCurrentProfile()
            toast(success)
        } else toast(R.string.device_spoofing_save_failed)
    }

    private fun fillFields(profile: DeviceSpoofProfile) {
        viewBinding.deviceManufacturerEdit.setText(profile.manufacturer)
        viewBinding.deviceModelEdit.setText(profile.model)
        viewBinding.androidIdEdit.setText(profile.androidId)
    }

    internal class Preset(val label: String, val manufacturer: String, val model: String)

    companion object {
        internal val presets = listOf(
            Preset("Xiaomi 15", "Xiaomi", "24129PN74C"),
            Preset("Xiaomi 14", "Xiaomi", "23127PN0CC"),
            Preset("Xiaomi 14 Ultra", "Xiaomi", "24031PN0DC"),
            Preset("Redmi K70", "Xiaomi", "23113RKC6C"),
            Preset("Redmi K70 Pro", "Xiaomi", "23117RK66C"),
            Preset("Redmi Note 12 Turbo", "Xiaomi", "23049RAD8C"),
            Preset("HUAWEI Mate 60 Pro", "HUAWEI", "ALN-AL00"),
            Preset("HUAWEI Mate 60", "HUAWEI", "BRA-AL00"),
            Preset("HUAWEI P60 Pro", "HUAWEI", "MNA-AL00"),
            Preset("HONOR Magic6 Pro", "HONOR", "BVL-AN16"),
            Preset("HONOR Magic5 Pro", "HONOR", "PGT-AN10"),
            Preset("HONOR 90", "HONOR", "REA-AN00"),
            Preset("vivo X100", "vivo", "V2309A"),
            Preset("vivo X100 Pro", "vivo", "V2324A"),
            Preset("vivo X100 Ultra", "vivo", "V2366GA"),
            Preset("iQOO 12", "vivo", "V2307A"),
            Preset("iQOO 12 Pro", "vivo", "V2329A"),
            Preset("iQOO 13", "vivo", "V2408A"),
            Preset("OPPO Find X7", "OPPO", "PHZ110"),
            Preset("OPPO Find X7 Ultra", "OPPO", "PHY110"),
            Preset("OPPO Find X6 Pro", "OPPO", "PGEM10"),
            Preset("OnePlus 13", "OnePlus", "PJZ110"),
            Preset("OnePlus 12", "OnePlus", "CPH2581"),
            Preset("OnePlus 11", "OnePlus", "PHB110"),
            Preset("Samsung Galaxy S26+", "Samsung", "Galaxy S26+"),
            Preset("Samsung Galaxy S25 Ultra", "samsung", "SM-S938B"),
            Preset("Samsung Galaxy S24 Ultra", "samsung", "SM-S928B"),
            Preset("Samsung Galaxy S23", "samsung", "SM-S9110"),
            Preset("Google Pixel 10 Pro", "Google", "Pixel 10 Pro"),
            Preset("Google Pixel 9 Pro", "Google", "Pixel 9 Pro"),
            Preset("Google Pixel 8", "Google", "Pixel 8"),
            Preset("Google Pixel 6", "Google", "Pixel 6")
        )

        fun start(context: Context, userId: Int) {
            val intent = Intent(context, DeviceSpoofingActivity::class.java)
            intent.putExtra("userID", userId)
            context.startActivity(intent)
        }
    }
}
