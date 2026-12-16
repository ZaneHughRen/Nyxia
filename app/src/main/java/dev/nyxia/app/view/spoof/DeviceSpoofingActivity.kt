package dev.nyxia.app.view.spoof

import android.content.Context
import android.content.Intent
import android.os.Bundle
import dev.nyxia.app.R
import dev.nyxia.app.databinding.ActivityDeviceSpoofingBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.BaseActivity
import top.niunaijun.blackbox.fake.device.DeviceSpoofManager
import top.niunaijun.blackbox.fake.device.DeviceSpoofProfile

/**
 * Per-profile device identity editor (manufacturer / model / Android ID).
 * Saved values are read by DeviceSpoofManager when a guest app process starts
 * in the same profile, so apps started after saving pick them up.
 */
class DeviceSpoofingActivity : BaseActivity() {

    private val viewBinding: ActivityDeviceSpoofingBinding by inflate()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(viewBinding.root)
        initToolbar(viewBinding.toolbarLayout.toolbar, R.string.device_spoofing, true)
        bindCurrentProfile()
        initActions()
    }

    private fun bindCurrentProfile() {
        try {
            fillFields(DeviceSpoofManager.getProfile(currentUserID()))
        } catch (_: Exception) {
            toast(R.string.device_spoofing_load_failed)
        }
    }

    private fun initActions() {
        viewBinding.acceptChangeButton.setOnClickListener {
            val manufacturer = viewBinding.deviceManufacturerEdit.text?.toString().orEmpty().trim()
            val model = viewBinding.deviceModelEdit.text?.toString().orEmpty().trim()
            val androidId = viewBinding.androidIdEdit.text?.toString().orEmpty().trim()

            if (manufacturer.isBlank() || model.isBlank()) {
                toast(R.string.device_spoofing_fill_required)
                return@setOnClickListener
            }
            if (!DeviceSpoofManager.isValidAndroidId(androidId)) {
                toast(R.string.device_spoofing_invalid_android_id)
                return@setOnClickListener
            }

            try {
                DeviceSpoofManager.saveUserProfile(currentUserID(), manufacturer, model, androidId)
                fillFields(DeviceSpoofManager.getProfile(currentUserID()))
                toast(R.string.device_spoofing_saved)
            } catch (_: Exception) {
                toast(R.string.device_spoofing_save_failed)
            }
        }

        viewBinding.resetDefaultsButton.setOnClickListener {
            try {
                DeviceSpoofManager.resetToDefaults(currentUserID())
                fillFields(DeviceSpoofManager.getProfile(currentUserID()))
                toast(R.string.device_spoofing_reset)
            } catch (_: Exception) {
                toast(R.string.device_spoofing_save_failed)
            }
        }

        viewBinding.samsungPresetButton.setOnClickListener {
            try {
                fillFields(DeviceSpoofManager.getSamsungPreset(currentUserID()))
                toast(R.string.device_spoofing_samsung_loaded)
            } catch (_: Exception) {
                toast(R.string.device_spoofing_load_failed)
            }
        }
    }

    private fun fillFields(profile: DeviceSpoofProfile) {
        viewBinding.deviceManufacturerEdit.setText(profile.manufacturer)
        viewBinding.deviceModelEdit.setText(profile.model)
        viewBinding.androidIdEdit.setText(profile.androidId)
    }

    companion object {
        fun start(context: Context, userId: Int) {
            val intent = Intent(context, DeviceSpoofingActivity::class.java)
            intent.putExtra("userID", userId)
            context.startActivity(intent)
        }
    }
}
