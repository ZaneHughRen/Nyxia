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
import androidx.core.view.isVisible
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
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.nxTick

class ListActivity : BaseActivity() {

    private val viewBinding: ActivityListBinding by inflate()
    private var appList: List<InstalledAppBean> = emptyList()
    private var closing = false
    private var pickerOpen = false

    private val apkPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pickerOpen = false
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
            onChooseApk = { chooseApk() },
            onAppClick = { finishWithResult(it.packageName) }
        )
        viewBinding.recyclerView.adapter = listAdapter
        viewBinding.recyclerView.layoutManager = LinearLayoutManager(this)
        fun applyFilter(query: String) {
            listAdapter.submit(appList, query)
            viewBinding.listSearchClear.isVisible = query.isNotEmpty()
        }
        viewBinding.listSearch.doAfterTextChanged { applyFilter(it.toString()) }
        viewBinding.listSearchClear.setOnClickListener {
            if (isNativeStyle) it.nxTick()
            viewBinding.listSearch.setText("")
        }

        viewBinding.stateView.showLoading()
        val viewModel = ViewModelProvider(this, InjectionUtil.getListFactory())
            .get(ListViewModel::class.java)
        viewModel.loadingLiveData.observe(this) {
            if (it) viewBinding.stateView.showLoading() else viewBinding.stateView.showContent()
        }
        viewModel.appsLiveData.observe(this) { apps ->
            appList = apps.orEmpty()
            applyFilter(viewBinding.listSearch.text?.toString().orEmpty())
            // The APK picker remains available even when there are no installed apps.
            viewBinding.stateView.showContent()
        }
        if (viewModel.appsLiveData.value == null) {
            viewModel.getInstallAppList(intent.getIntExtra("userID", 0))
        }
    }

    private fun chooseApk() {
        if (closing || pickerOpen) return
        pickerOpen = true
        try {
            // APK and APKS providers do not all report the same MIME type.
            apkPicker.launch("*/*")
        } catch (_: ActivityNotFoundException) {
            pickerOpen = false
            toast(R.string.apk_picker_unavailable)
        }
    }

    private fun attachPress(target: View, pressedScale: Float = 0.94f) {
        if (!animationsEnabled()) return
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
        if (closing || isFinishing) return
        closing = true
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
