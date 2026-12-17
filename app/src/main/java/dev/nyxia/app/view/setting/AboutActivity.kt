package dev.nyxia.app.view.setting

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import dev.nyxia.app.R
import dev.nyxia.app.databinding.ActivityAboutBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.BaseActivity

class AboutActivity : BaseActivity() {

    private val viewBinding: ActivityAboutBinding by inflate()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(viewBinding.root)
        initToolbar(viewBinding.toolbarLayout.toolbar, R.string.about_title, true)

        viewBinding.aboutVersion.text = getString(R.string.about_version_format, installedVersion())

        bindLink(
            viewBinding.rowOwner, R.string.about_owner_title, R.string.about_owner_summary,
            "https://github.com/ZaneHughRen"
        )
        bindLink(
            viewBinding.rowNewblackbox, R.string.about_newblackbox_title, R.string.about_newblackbox_summary,
            "https://github.com/ALEX5402/NewBlackbox"
        )
        bindLink(
            viewBinding.rowVirtualapp, R.string.about_virtualapp_title, R.string.about_virtualapp_summary,
            "https://github.com/asLody/VirtualApp"
        )
        bindLink(
            viewBinding.rowVirtualapk, R.string.about_virtualapk_title, R.string.about_virtualapk_summary,
            "https://github.com/didi/VirtualAPK"
        )
        bindLink(
            viewBinding.rowDobby, R.string.about_dobby_title, R.string.about_dobby_summary,
            "https://github.com/jmpews/Dobby"
        )
        bindLink(
            viewBinding.rowXdl, R.string.about_xdl_title, R.string.about_xdl_summary,
            "https://github.com/hexhacking/xDL"
        )
        bindLink(
            viewBinding.rowBlackreflection, R.string.about_blackreflection_title,
            R.string.about_blackreflection_summary, "https://github.com/CodingGay/BlackReflection"
        )
        bindLink(
            viewBinding.rowFreereflection, R.string.about_freereflection_title,
            R.string.about_freereflection_summary, "https://github.com/tiann/FreeReflection"
        )
    }

    private fun installedVersion(): String {
        return runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull().takeUnless { it.isNullOrBlank() } ?: "-"
    }

    private fun bindLink(row: ViewGroup, titleRes: Int, summaryRes: Int, url: String) {
        row.isFocusable = true
        row.isClickable = true
        row.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        row.contentDescription = "${getString(titleRes)}. ${getString(summaryRes)}"
        row.setOnClickListener { openLink(url) }
    }

    private fun openLink(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            toast(R.string.about_open_link_failed)
        } catch (_: Exception) {
            toast(R.string.about_open_link_failed)
        }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, AboutActivity::class.java))
        }
    }
}
