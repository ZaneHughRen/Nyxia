package dev.nyxia.app.view.list

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import dev.nyxia.app.R
import dev.nyxia.app.bean.InstalledAppBean
import dev.nyxia.app.databinding.ActivityListBinding
import dev.nyxia.app.util.InjectionUtil
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.BaseActivity
import dev.nyxia.app.view.base.nxTick

class ListActivity : BaseActivity() {

    private val viewBinding: ActivityListBinding by inflate()
    private var appList: List<InstalledAppBean> = emptyList()

    private val apkPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) finishWithResult(uri.toString(), uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(viewBinding.root)

        viewBinding.listBar.listTitle.setText(R.string.installed_app)
        viewBinding.listBar.listBack.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            finish()
        }
        if (isNativeStyle) {
            attachPress(viewBinding.listBar.listBack)
            attachPress(viewBinding.listBar.listChoose)
            attachPress(viewBinding.listSearchClear)
        }
        viewBinding.listBar.listChoose.visibility = View.GONE

        val listAdapter = ListAdapter(
            onChooseApk = {
                try {
                    // APK and APKS providers do not all report the same MIME type.
                    apkPicker.launch("*/*")
                } catch (_: ActivityNotFoundException) {
                    toast(R.string.apk_picker_unavailable)
                }
            },
            onAppClick = { finishWithResult(it.packageName) }
        )
        viewBinding.recyclerView.adapter = listAdapter
        viewBinding.recyclerView.layoutManager = LinearLayoutManager(this)
        viewBinding.listSearch.doAfterTextChanged { listAdapter.submit(appList, it.toString()) }
        viewBinding.listSearchClear.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            viewBinding.listSearch.setText("")
        }

        val viewModel = ViewModelProvider(this, InjectionUtil.getListFactory())
            .get(ListViewModel::class.java)
        viewModel.loadingLiveData.observe(this) {
            if (it) viewBinding.stateView.showLoading() else viewBinding.stateView.showContent()
        }
        viewModel.appsLiveData.observe(this) { apps ->
            appList = apps.orEmpty()
            listAdapter.submit(appList, viewBinding.listSearch.text.toString())
            // The APK picker remains available even when there are no installed apps.
            viewBinding.stateView.showContent()
            if (appList.isNotEmpty()) viewModel.previewInstalledList()
        }
        viewModel.getInstallAppList(intent.getIntExtra("userID", 0))
    }

    private fun attachPress(target: View, pressedScale: Float = 0.94f) {
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().cancel()
                    v.animate().scaleX(pressedScale).scaleY(pressedScale).setDuration(90L).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
                }
            }
            false
        }
    }

    private fun finishWithResult(source: String, uri: Uri? = null) {
        val result = Intent()
            .putExtra("userID", intent.getIntExtra("userID", 0))
            .putExtra("source", source)
        if (uri?.scheme == "content") {
            result.data = uri
            result.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        setResult(Activity.RESULT_OK, result)
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        window.peekDecorView()?.run { imm.hideSoftInputFromWindow(windowToken, 0) }
        finish()
    }
}
