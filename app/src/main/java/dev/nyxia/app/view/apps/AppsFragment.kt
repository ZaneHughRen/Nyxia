package dev.nyxia.app.view.apps

import android.graphics.Point
import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.PopupMenu
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import cbfg.rvadapter.RVAdapter
import com.afollestad.materialdialogs.MaterialDialog
import com.google.android.material.bottomsheet.BottomSheetDialog
import top.niunaijun.blackbox.BlackBoxCore
import dev.nyxia.app.R
import dev.nyxia.app.app.AppFreezeManager
import dev.nyxia.app.bean.AppInfo
import dev.nyxia.app.databinding.FragmentAppsBinding
import dev.nyxia.app.util.InjectionUtil
import dev.nyxia.app.util.ShortcutUtil
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.databinding.GridAppSheetBinding
import dev.nyxia.app.view.base.LoadingActivity
import dev.nyxia.app.view.main.MainActivity
import java.util.*
import kotlin.math.abs



class AppsFragment : Fragment() {

    var userID: Int = 0

    private lateinit var viewModel: AppsViewModel

    private lateinit var mAdapter: RVAdapter<AppInfo>

    private val viewBinding: FragmentAppsBinding by inflate()

    private var popupMenu: PopupMenu? = null

    // Full ordered list from the ViewModel; the adapter shows a filtered view of it.
    private var allApps: List<AppInfo> = emptyList()
    private var query: String = ""
    private var sheetBinding: GridAppSheetBinding? = null
    private var sheetShowing: Boolean = false

    companion object {
        private const val TAG = "AppsFragment"
        
        fun newInstance(userID:Int): AppsFragment {
            val fragment = AppsFragment()
            val bundle = bundleOf("userID" to userID)
            fragment.arguments = bundle
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        userID = arguments?.getInt("userID", 0) ?: 0
        try {
            viewModel =
                ViewModelProvider(this, InjectionUtil.getAppsFactory()).get(AppsViewModel::class.java)
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate (ViewModel init): ${e.message}")
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        try {
            viewBinding.stateView.showEmpty()

            mAdapter =
                RVAdapter<AppInfo>(requireContext(), AppsAdapter { info ->
                AppFreezeManager.isGlobalAutoFreezeEnabled() &&
                        AppFreezeManager.isExcludedFromAutoFreeze(info.packageName, userID)
            }).bind(viewBinding.recyclerView)

            viewBinding.recyclerView.adapter = mAdapter
            
            
            val layoutManager = GridLayoutManager(requireContext(), 4)
            layoutManager.isItemPrefetchEnabled = true
            layoutManager.initialPrefetchItemCount = 8
            viewBinding.recyclerView.layoutManager = layoutManager
            
            
            viewBinding.recyclerView.setItemViewCacheSize(20)
            viewBinding.recyclerView.setHasFixedSize(true)
            
            
            val touchCallBack = AppsTouchCallBack { from, to ->
                try {
                    if (isFiltering()) return@AppsTouchCallBack
                    onItemMove(from, to)
                    viewModel.updateSortLiveData.postValue(true)
                } catch (e: Exception) {
                    Log.e(TAG, "Error in touch callback: ${e.message}")
                }
            }

            val itemTouchHelper = ItemTouchHelper(touchCallBack)
            itemTouchHelper.attachToRecyclerView(viewBinding.recyclerView)

            mAdapter.setItemClickListener { _, data, _ ->
                launchApp(data)
            }

            interceptTouch()
            setOnLongClick()
            return viewBinding.root
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreateView: ${e.message}")
            
            return View(requireContext())
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        try {
            super.onViewCreated(view, savedInstanceState)
            initData()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onViewCreated: ${e.message}")
        }
    }

    override fun onResume() {
        super.onResume()
        // Freeze state or the global auto-freeze switch may have changed while away.
        try {
            if (sheetShowing) dismissAppSheet()
            if (this::mAdapter.isInitialized) mAdapter.notifyDataSetChanged()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onResume: ${e.message}")
        }
    }

    override fun onStart() {
        try {
            super.onStart()
            
            
            try {
                BlackBoxCore.get().addServiceAvailableCallback {
                    Log.d(TAG, "Services became available, refreshing app list")
                    
                    viewModel.getInstalledAppsWithRetry(userID)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error registering service available callback: ${e.message}")
            }
            
            viewModel.getInstalledAppsWithRetry(userID)
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStart: ${e.message}")
        }
    }

    
    private fun interceptTouch() {
        try {
            val point = Point()
            var isScrolling = false
            var scrollStartTime = 0L
            
            viewBinding.recyclerView.setOnTouchListener { _, e ->
                try {
                    when (e.action) {
                        MotionEvent.ACTION_DOWN -> {
                            
                            isScrolling = false
                            scrollStartTime = System.currentTimeMillis()
                            point.set(0, 0)
                        }
                        
                        MotionEvent.ACTION_UP -> {
                            val scrollDuration = System.currentTimeMillis() - scrollStartTime

                            // Close any active menu when user finishes a move/scroll gesture.
                            if (isScrolling || isMove(point, e) || scrollDuration >= 500) {
                                popupMenu?.dismiss()
                                popupMenu = null
                            }
                            point.set(0, 0)
                            isScrolling = false
                        }

                        MotionEvent.ACTION_MOVE -> {
                            if (point.x == 0 && point.y == 0) {
                                point.x = e.rawX.toInt()
                                point.y = e.rawY.toInt()
                            }
                            
                            
                            if (isMove(point, e)) {
                                isScrolling = true
                                popupMenu?.dismiss()
                            }
                            
                            
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error in touch listener: ${e.message}")
                }
                return@setOnTouchListener false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in interceptTouch: ${e.message}")
        }
    }

    private fun isMove(point: Point, e: MotionEvent): Boolean {
        return try {
            val max = 40

            val x = point.x
            val y = point.y

            val xU = abs(x - e.rawX)
            val yU = abs(y - e.rawY)
            xU > max || yU > max
        } catch (e: Exception) {
            Log.e(TAG, "Error in isMove: ${e.message}")
            false
        }
    }

    private fun onItemMove(fromPosition: Int, toPosition: Int) {
        try {
            
            val items = mAdapter.getItems()
            if (fromPosition < 0 || toPosition < 0 || 
                fromPosition >= items.size || toPosition >= items.size) {
                Log.w(TAG, "Invalid positions for move: from=$fromPosition, to=$toPosition, size=${items.size}")
                return
            }
            
            if (fromPosition < toPosition) {
                for (i in fromPosition until toPosition) {
                    try {
                        Collections.swap(items, i, i + 1)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error swapping items at position $i: ${e.message}")
                        return
                    }
                }
            } else {
                for (i in fromPosition downTo toPosition + 1) {
                    try {
                        Collections.swap(items, i, i - 1)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error swapping items at position $i: ${e.message}")
                        return
                    }
                }
            }
            
            try {
                mAdapter.notifyItemMoved(fromPosition, toPosition)
            } catch (e: Exception) {
                Log.e(TAG, "Error notifying item moved: ${e.message}")
                
                mAdapter.notifyDataSetChanged()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onItemMove: ${e.message}")
        }
    }

    private fun openPermissions(data: dev.nyxia.app.bean.AppInfo) {
        try {
            val intent = android.content.Intent(requireContext(),
                dev.nyxia.app.view.permission.AppPermissionActivity::class.java)
            intent.putExtra(dev.nyxia.app.view.permission.AppPermissionActivity.EXTRA_PACKAGE, data.packageName)
            intent.putExtra(dev.nyxia.app.view.permission.AppPermissionActivity.EXTRA_LABEL, data.name)
            intent.putExtra(dev.nyxia.app.view.permission.AppPermissionActivity.EXTRA_USER_ID, userID)
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error opening permissions: ${e.message}")
        }
    }

    private fun launchApp(data: AppInfo) {
        try {
            showLoading()
            viewModel.launchApk(data.packageName, userID)
        } catch (e: Exception) {
            Log.e(TAG, "Error launching app: ${e.message}")
            hideLoading()
        }
    }

    private fun setOnLongClick() {
        try {
            mAdapter.setItemLongClickListener { view, data, _ ->
                showAppSheet(data)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in setOnLongClick: ${e.message}")
        }
    }

    // ---- search / filter -------------------------------------------------

    private fun isFiltering(): Boolean = query.isNotEmpty()

    /**
     * Filters the grid by app name or package name (case-insensitive, trimmed).
     * An empty query restores the original order.
     */
    fun filterApps(query: String) {
        try {
            this.query = query.trim()
            if (!this::mAdapter.isInitialized) return
            if (isFiltering()) dismissAppSheet()
            applyFilter()
        } catch (e: Exception) {
            Log.e(TAG, "Error filtering apps: ${e.message}")
        }
    }

    private fun applyFilter() {
        try {
            val q = query
            val list: List<AppInfo> = if (q.isEmpty()) {
                allApps
            } else {
                val lower = q.lowercase(Locale.getDefault())
                // In filter mode: matches sorted by best match (name prefix, name contains,
                // package prefix, package contains), then name.
                allApps.mapNotNull { app ->
                    val name = (app.name ?: "").lowercase(Locale.getDefault())
                    val pkg = app.packageName.lowercase(Locale.getDefault())
                    val rank = when {
                        name.startsWith(lower) -> 0
                        name.contains(lower) -> 1
                        pkg.startsWith(lower) -> 2
                        pkg.contains(lower) -> 3
                        else -> return@mapNotNull null
                    }
                    rank to app
                }
                    .sortedWith(compareBy<Pair<Int, AppInfo>> { it.first }
                        .thenBy { (it.second.name ?: "").lowercase(Locale.getDefault()) }
                        .thenBy { it.second.packageName })
                    .map { it.second }
            }
            mAdapter.setItems(list)

            // The user may have been dragging an item that is now hidden.
            try {
                val lp = viewBinding.recyclerView.layoutManager as? GridLayoutManager
                if (lp != null && lp.spanCount != columnsFor(list.size)) {
                    lp.spanCount = columnsFor(list.size)
                }
            } catch (_: Exception) {
            }

            if (allApps.isEmpty()) {
                viewBinding.emptyLayout.root.visibility = View.GONE
                viewBinding.stateView.showEmpty()
            } else if (list.isEmpty()) {
                viewBinding.stateView.showContent()
                viewBinding.emptyLayout.root.visibility = View.VISIBLE
            } else {
                viewBinding.emptyLayout.root.visibility = View.GONE
                viewBinding.stateView.showContent()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error applying filter: ${e.message}")
        }
    }

    private fun columnsFor(count: Int): Int = when {
        isFiltering() && count <= 4 -> 2
        count <= 2 -> 2
        else -> 4
    }

    // ---- bottom action sheet ---------------------------------------------

    private fun showAppSheet(data: AppInfo) {
        try {
            dismissAppSheet()
            val ctx = context ?: return
            val sheet = GridAppSheetBinding.inflate(LayoutInflater.from(ctx))
            sheetBinding = sheet

            try {
                sheet.gridSheetIcon.setImageDrawable(data.icon)
            } catch (_: Exception) {
                sheet.gridSheetIcon.setImageDrawable(null)
            }
            sheet.gridSheetName.text = data.name ?: getString(R.string.unknown_app)
            sheet.gridSheetPackage.text = data.packageName

            val excluded = AppFreezeManager.isGlobalAutoFreezeEnabled() &&
                    AppFreezeManager.isExcludedFromAutoFreeze(data.packageName, userID)
            sheet.gridSheetFrozen.visibility = if (excluded) View.VISIBLE else View.GONE

            // Same condition as the old popup menu.
            val showFreeze = AppFreezeManager.isGlobalAutoFreezeEnabled()
            sheet.gridActionFreeze.visibility = if (showFreeze) View.VISIBLE else View.GONE
            sheet.gridDividerFreeze.visibility = if (showFreeze) View.VISIBLE else View.GONE

            val dialog = BottomSheetDialog(ctx, R.style.ThemeOverlay_Nyxia_GridSheet).apply {
                setContentView(sheet.root)
                setCanceledOnTouchOutside(true)
            }
            dialog.setOnDismissListener {
                if (sheetBinding === sheet) sheetBinding = null
            }
            sheetBinding = sheet

            sheet.gridActionOpen.setOnClickListener {
                dialog.dismiss()
                launchApp(data)
            }
            sheet.gridActionPermissions.setOnClickListener {
                dialog.dismiss()
                openPermissions(data)
            }
            sheet.gridActionFreeze.setOnClickListener {
                dialog.dismiss()
                showFreezeOptions(data)
            }
            sheet.gridActionStop.setOnClickListener {
                dialog.dismiss()
                stopApk(data)
            }
            sheet.gridActionShortcut.setOnClickListener {
                dialog.dismiss()
                try {
                    ShortcutUtil.createShortcut(requireContext(), userID, data)
                } catch (e: Exception) {
                    Log.e(TAG, "Error creating shortcut: ${e.message}")
                }
            }
            sheet.gridActionClear.setOnClickListener {
                dialog.dismiss()
                clearApk(data)
            }
            sheet.gridActionRemove.setOnClickListener {
                dialog.dismiss()
                if (data.isXpModule) {
                    toast(R.string.uninstall_module_toast)
                } else {
                    unInstallApk(data)
                }
            }
            sheet.gridSheetCancel.setOnClickListener { dialog.dismiss() }

            dialog.show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing app sheet: ${e.message}")
            dismissAppSheet()
        }
    }

    private fun dismissAppSheet() {
        val sheet = sheetBinding
        sheetBinding = null
        try {
            sheet?.gridSheetCancel?.callOnClick()
        } catch (e: Exception) {
            Log.e(TAG, "Error dismissing app sheet: ${e.message}")
        }
    }

    override fun onDestroyView() {
        try {
            dismissAppSheet()
            popupMenu?.dismiss()
            popupMenu = null
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroyView: ${e.message}")
        }
        super.onDestroyView()
    }

    
    private fun initData() {
        try {
            viewBinding.stateView.showLoading()
            viewModel.getInstalledApps(userID)
            viewModel.appsLiveData.observe(viewLifecycleOwner) {
                try {
                    if (it != null) {
                        allApps = it.toMutableList()
                        (activity as? MainActivity)?.updateAppCount(userID, allApps.size)
                        (activity as? MainActivity)?.let { main -> if (main.isSearchOpen) filterApps(main.homeQuery) }
                        applyFilter()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error observing apps data: ${e.message}")
                }
            }

            viewModel.resultLiveData.observe(viewLifecycleOwner) {
                try {
                    if (!TextUtils.isEmpty(it)) {
                        dismissAppSheet()
                        hideLoading()
                        requireContext().toast(it)
                        viewModel.getInstalledApps(userID)
                        scanUser()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error observing result data: ${e.message}")
                }
            }

            viewModel.launchLiveData.observe(viewLifecycleOwner) {
                try {
                    it?.run {
                        hideLoading()
                        if (!it) {
                            toast(R.string.start_fail)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error observing launch data: ${e.message}")
                }
            }

            viewModel.updateSortLiveData.observe(viewLifecycleOwner) {
                try {
                    if (this::mAdapter.isInitialized) {
                        viewModel.updateApkOrder(userID, mAdapter.getItems())
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error observing sort data: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in initData: ${e.message}")
        }
    }

    override fun onStop() {
        try {
            super.onStop()
            viewModel.resultLiveData.value = null
            viewModel.launchLiveData.value = null
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStop: ${e.message}")
        }
    }

    private fun unInstallApk(info: AppInfo) {
        try {
            MaterialDialog(requireContext()).show {
                title(R.string.uninstall_app)
                message(text = getString(R.string.uninstall_app_hint, info.name))
                positiveButton(R.string.done) {
                    try {
                        showLoading()
                        viewModel.unInstall(info.packageName, userID)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error uninstalling app: ${e.message}")
                        hideLoading()
                    }
                }
                negativeButton(R.string.cancel)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing uninstall dialog: ${e.message}")
        }
    }

    
    private fun stopApk(info: AppInfo) {
        try {
            MaterialDialog(requireContext()).show {
                title(R.string.app_stop)
                message(text = getString(R.string.app_stop_hint,info.name))
                positiveButton(R.string.done) {
                    try {
                        BlackBoxCore.get().stopPackage(info.packageName, userID)
                        toast(getString(R.string.is_stop,info.name))
                    } catch (e: Exception) {
                        Log.e(TAG, "Error stopping app: ${e.message}")
                    }
                }
                negativeButton(R.string.cancel)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing stop dialog: ${e.message}")
        }
    }

    
    private fun clearApk(info: AppInfo) {
        try {
            MaterialDialog(requireContext()).show {
                title(R.string.app_clear)
                message(text = getString(R.string.app_clear_hint,info.name))
                positiveButton(R.string.done) {
                    try {
                        showLoading()
                        viewModel.clearApkData(info.packageName, userID)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error clearing app data: ${e.message}")
                        hideLoading()
                    }
                }
                negativeButton(R.string.cancel)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing clear dialog: ${e.message}")
        }
    }

    private fun showFreezeOptions(info: AppInfo) {
        try {
            AlertDialog.Builder(requireContext())
                    .setTitle(R.string.app_freeze_options)
                    .setMessage(getString(R.string.app_freeze_options_hint, info.name))
                    .setPositiveButton(R.string.freeze_exclude) { _, _ ->
                        AppFreezeManager.setExcludedFromAutoFreeze(
                                info.packageName,
                                userID,
                                true
                        )
                        requireContext().toast(
                                getString(
                                        R.string.app_excluded_from_auto_freeze_enabled
                                )
                        )
                    }
                    .setNegativeButton(R.string.freeze_include) { _, _ ->
                        AppFreezeManager.setExcludedFromAutoFreeze(
                                info.packageName,
                                userID,
                                false
                        )
                        requireContext().toast(
                                getString(R.string.app_excluded_from_auto_freeze_disabled)
                        )
                    }
                    .setNeutralButton(R.string.app_freeze_now) { _, _ ->
                        try {
                            BlackBoxCore.get().stopPackage(info.packageName, userID)
                            requireContext().toast(getString(R.string.app_is_frozen, info.name))
                        } catch (e: Exception) {
                            Log.e(TAG, "Error freezing app: ${e.message}")
                            toast(R.string.start_fail)
                        }
                    }
                    .show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing freeze options: ${e.message}")
        }
    }

    fun installApk(source: String) {
        try {
            showLoading()
            viewModel.install(source, userID)
        } catch (e: Exception) {
            Log.e(TAG, "Error installing APK: ${e.message}")
            hideLoading()
        }
    }

    private fun scanUser() {
        try {
            (requireActivity() as? MainActivity)?.scanUser()
        } catch (e: Exception) {
            Log.e(TAG, "Error scanning user: ${e.message}")
        }
    }

    private fun showLoading() {
        try {
            if(requireActivity() is LoadingActivity){
                (requireActivity() as LoadingActivity).showLoading()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing loading: ${e.message}")
        }
    }

    private fun hideLoading() {
        try {
            if(requireActivity() is LoadingActivity){
                (requireActivity() as LoadingActivity).hideLoading()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error hiding loading: ${e.message}")
        }
    }
}
