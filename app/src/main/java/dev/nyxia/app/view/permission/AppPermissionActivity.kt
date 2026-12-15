package dev.nyxia.app.view.permission

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import dev.nyxia.app.R
import dev.nyxia.app.view.base.BaseActivity
import org.json.JSONObject
import top.niunaijun.blackbox.entity.pm.AppPermissionStore

/**
 * 单个访客应用的权限开关页。
 *
 * 简单滚动列表 + 系统原生 Switch，没有第三方依赖。
 * 开关一改即写 AppPermissionStore，访客进程下次 check 自动生效。
 */
class AppPermissionActivity : BaseActivity() {

    companion object {
        const val EXTRA_PACKAGE = "packageName"
        const val EXTRA_LABEL = "label"
        const val EXTRA_USER_ID = "userId"
    }

    private lateinit var packageName: String

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        packageName = intent.getStringExtra(EXTRA_PACKAGE) ?: run { finish(); return }
        val label = intent.getStringExtra(EXTRA_LABEL) ?: packageName

        val scroll = android.widget.ScrollView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }

        val title = TextView(this).apply {
            text = label
            textSize = 20f
            setPadding(0, dp(8), 0, dp(16))
        }
        root.addView(title)

        val saved = AppPermissionStore.getForPackage(packageName) ?: JSONObject()

        val userId = intent.getIntExtra(EXTRA_USER_ID, 0)
        val mediaKey = AppPermissionStore.deviceMediaKey(userId)
        val groups = arrayOf(
            AppPermissionStore.LOCATION to getString(R.string.perm_group_location),
            AppPermissionStore.CAMERA to getString(R.string.perm_group_camera),
            AppPermissionStore.MICROPHONE to getString(R.string.perm_group_microphone),
            mediaKey to getString(R.string.perm_group_media),
            AppPermissionStore.NOTIFICATION to getString(R.string.perm_group_notification),
            AppPermissionStore.STORAGE_WRITE to getString(R.string.perm_group_storage_write),
            AppPermissionStore.CLIPBOARD to getString(R.string.perm_group_clipboard),
        )

        for ((key, name) in groups) {
            val allowed = if (key == mediaKey) AppPermissionStore.canReadDeviceMedia(packageName, userId)
                else saved.optBoolean(key, true)
            root.addView(makeRow(name, key, allowed, key == mediaKey))
            if (key == mediaKey) {
                root.addView(TextView(this).apply {
                    setText(R.string.perm_media_hint)
                    textSize = 12f
                    setPadding(0, 0, 0, dp(10))
                })
            }
            root.addView(makeDivider())
        }

        val hint = TextView(this).apply {
            text = getString(R.string.perm_hint)
            textSize = 12f
            setPadding(0, dp(12), 0, 0)
        }
        root.addView(hint)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun makeRow(name: String, key: String, allowed: Boolean, isolation: Boolean): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        val text = TextView(this).apply {
            text = name
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val sw = Switch(this).apply {
            isChecked = if (isolation) !allowed else allowed
            setOnCheckedChangeListener { _, checked ->
                AppPermissionStore.setAllowed(packageName, key, if (isolation) !checked else checked)
            }
        }
        row.addView(text)
        row.addView(sw)
        return row
    }

    private fun makeDivider(): android.view.View {
        return android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
            setBackgroundColor(0x33888888)
        }
    }

    private fun dp(v: Int): Int =
        (v * resources.displayMetrics.density).toInt()
}
