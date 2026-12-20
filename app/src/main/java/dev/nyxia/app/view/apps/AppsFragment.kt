package dev.nyxia.app.view.apps

import android.os.Bundle
import android.text.TextUtils
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import cbfg.rvadapter.RVAdapter
import android.app.Dialog
import android.content.res.ColorStateList
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nativeStyle
import dev.nyxia.app.view.base.nxTick
import dev.nyxia.app.databinding.DialogAppActionBinding
import dev.nyxia.app.view.base.SmoothCardDrawable
import dev.nyxia.app.view.base.SquircleIconDrawable
import dev.nyxia.app.view.base.cardDialog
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



class AppsFragment : Fragment() {

    var userID: Int = 0

    private lateinit var viewModel: AppsViewModel

    private lateinit var mAdapter: RVAdapter<AppInfo>

    private val viewBinding: FragmentAppsBinding by inflate()


    // Full ordered list from the ViewModel; the adapter shows a filtered view of it.
    private var allApps: List<AppInfo> = emptyList()
    private var query: String = ""
    private var baseBottomPadding = 0
    private var expandedViewportHeight = 0
    private var appSheet: BottomSheetDialog? = null
    private var actionDialog: Dialog? = null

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
            val grid = viewBinding.recyclerView
            if (requireContext().nativeStyle && grid.itemDecorationCount == 0) {
                val inset = resources.getDimensionPixelSize(R.dimen.native_page)
                val panel = requireNotNull(androidx.core.content.ContextCompat.getDrawable(requireContext(), R.drawable.native_panel))
                grid.setPadding(inset, inset, inset, grid.paddingBottom)
                grid.addItemDecoration(object : androidx.recyclerview.widget.RecyclerView.ItemDecoration() {
                    override fun onDraw(canvas: android.graphics.Canvas, parent: androidx.recyclerview.widget.RecyclerView,
                                        state: androidx.recyclerview.widget.RecyclerView.State) {
                        if (parent.childCount == 0) return
                        val first = parent.getChildAt(0)
                        val last = parent.getChildAt(parent.childCount - 1)
                        val top = if (parent.getChildAdapterPosition(first) == 0) first.top - inset else -2 * inset
                        val bottom = if (parent.getChildAdapterPosition(last) == state.itemCount - 1) last.bottom + inset
                            else parent.height + 2 * inset
                        panel.setBounds(inset, top, parent.width - inset, bottom)
                        panel.draw(canvas)
                    }
                })
            }

            mAdapter =
                RVAdapter<AppInfo>(requireContext(), AppsAdapter { info ->
                AppFreezeManager.isGlobalAutoFreezeEnabled() &&
                        AppFreezeManager.isExcludedFromAutoFreeze(info.packageName, userID)
            }).bind(viewBinding.recyclerView)

            viewBinding.recyclerView.adapter = mAdapter
            baseBottomPadding = grid.paddingBottom
            grid.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateScrollRoom() }
            
            
            val layoutManager = GridLayoutManager(requireContext(), 4)
            layoutManager.isItemPrefetchEnabled = true
            layoutManager.initialPrefetchItemCount = 8
            viewBinding.recyclerView.layoutManager = layoutManager
            
            
            viewBinding.recyclerView.setItemViewCacheSize(20)
            viewBinding.recyclerView.setHasFixedSize(true)
            viewBinding.recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                    (activity as? MainActivity)?.onAppsScrolled(recyclerView.computeVerticalScrollOffset())
                }

                override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                        (activity as? MainActivity)?.onAppsScrollIdle(recyclerView.computeVerticalScrollOffset())
                    }
                }
            })
            
            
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

            mAdapter.setItemClickListener { view, data, _ ->
                view?.nxTick()
                launchApp(data)
            }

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
            dismissAppSheet()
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
            updateScrollRoom()

            viewBinding.stateView.showContent()
            with(viewBinding.emptyLayout) {
                root.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                if (list.isEmpty()) {
                    if (q.isNotEmpty()) {
                        emptyTitle.setText(R.string.apps_search_empty_title)
                        emptyHint.setText(R.string.apps_search_empty_hint)
                    } else {
                        val lines = getString(R.string.home_empty).split('\n', limit = 2)
                        emptyTitle.text = lines.first()
                        emptyHint.text = if (root.context.nativeStyle) getString(R.string.native_empty_hint) else lines.last()
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error applying filter: ${e.message}")
        }
    }

    /**
     * Keeps enough bottom room for short lists so dragging up always reaches the header
     * collapse range instead of being blocked by a non-scrollable grid.
     */
    private fun updateScrollRoom() {
        val rv = viewBinding.recyclerView
        rv.post {
            if (!isAdded) return@post
            val lm = rv.layoutManager as? GridLayoutManager ?: return@post
            val count = rv.adapter?.itemCount ?: 0
            val base = baseBottomPadding
            if (rv.height > 0 && expandedViewportHeight == 0) expandedViewportHeight = rv.height
            if (count == 0 || expandedViewportHeight == 0) {
                if (rv.paddingBottom != base) {
                    rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, base)
                }
                return@post
            }
            val span = lm.spanCount.coerceAtLeast(1)
            val rows = (count + span - 1) / span
            val first = rv.getChildAt(0)
            val rowHeight = if (first != null) lm.getDecoratedMeasuredHeight(first)
                else resources.getDimensionPixelSize(R.dimen.native_row)
            val contentHeight = rv.paddingTop + rows * rowHeight
            val density = resources.displayMetrics.density
            val collapse = (190f * density).toInt()
            val collapsedGain = (if (requireContext().nativeStyle) 200f else 140f) * density
            val needed = collapse + (expandedViewportHeight + collapsedGain).toInt() - contentHeight
            val target = maxOf(base, needed)
            if (rv.paddingBottom != target) {
                rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, target)
            }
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

            try {
                sheet.gridSheetIcon.setImageDrawable(data.icon?.let { SquircleIconDrawable(it) })
            } catch (_: Exception) {
                sheet.gridSheetIcon.setImageDrawable(null)
            }
            sheet.root.background = SmoothCardDrawable(
                ctx.nxColor(R.attr.nxSurface), 28f * resources.displayMetrics.density, topOnly = true
            )
            sheet.gridSheetName.text = data.name.ifBlank { data.packageName }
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
            appSheet = dialog
            dialog.setOnDismissListener {
                if (appSheet === dialog) appSheet = null
            }

            sheet.gridActionOpen.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                launchApp(data)
            }
            sheet.gridActionPermissions.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                openPermissions(data)
            }
            sheet.gridActionFreeze.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                showFreezeOptions(data)
            }
            sheet.gridActionStop.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                stopApk(data)
            }
            sheet.gridActionShortcut.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                try {
                    ShortcutUtil.createShortcut(requireContext(), userID, data)
                } catch (e: Exception) {
                    Log.e(TAG, "Error creating shortcut: ${e.message}")
                }
            }
            sheet.gridActionClear.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                clearApk(data)
            }
            sheet.gridActionRemove.setOnClickListener {
                it.nxTick()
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
        appSheet?.dismiss()
        appSheet = null
    }

    override fun onDestroyView() {
        dismissAppSheet()
        actionDialog?.dismiss()
        actionDialog = null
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

    private fun confirmAction(info: AppInfo, title: Int, message: Int, execute: () -> Unit) {
        val ctx = requireContext()
        val card = DialogAppActionBinding.inflate(layoutInflater)
        val dialog = ctx.cardDialog(card.root, 340, 28)
        val name = info.name.ifBlank { info.packageName }
        if (info.icon != null) card.actionIcon.setImageDrawable(SquircleIconDrawable(info.icon))
        else card.actionIcon.setImageResource(R.drawable.nyxia_mark)
        card.actionTitle.setText(title)
        card.actionMessage.text = getString(message, name)
        card.actionConfirm.setText(title)
        if (ctx.nativeStyle) {
            val pad = resources.getDimensionPixelSize(R.dimen.native_modal_pad)
            card.root.getChildAt(0).setPadding(pad, pad, pad, pad)
            val size = resources.getDimensionPixelSize(R.dimen.native_modal_icon)
            card.actionIcon.layoutParams = card.actionIcon.layoutParams.apply { width = size; height = size }
            val buttons = listOf(card.actionCancel, card.actionConfirm)
            val height = resources.getDimensionPixelSize(R.dimen.native_control)
            buttons.forEach { button ->
                button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, resources.getDimension(R.dimen.native_title_size))
                button.minHeight = height
                button.cornerRadius = height / 2
            }
            val available = minOf(resources.getDimensionPixelSize(R.dimen.native_modal_width),
                ((resources.configuration.screenWidthDp - 40) * resources.displayMetrics.density).toInt())
            val gap = (card.actionConfirm.layoutParams as ViewGroup.MarginLayoutParams).marginStart
            if (buttons.any { it.paint.measureText(it.text.toString()) + it.paddingStart + it.paddingEnd > (available - 2 * pad - gap) / 2 }) {
                card.actionButtons.orientation = android.widget.LinearLayout.VERTICAL
                buttons.forEach { button ->
                    button.layoutParams = android.widget.LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT).apply { if (button === card.actionConfirm) topMargin = gap }
                }
            }
        } else if (title != R.string.app_stop) {
            card.actionConfirm.backgroundTintList = ColorStateList.valueOf(ctx.nxColor(R.attr.nxDanger))
        }
        card.actionCancel.setOnClickListener { dialog.cancel() }
        card.actionConfirm.setOnClickListener {
            it.nxTick()
            it.isEnabled = false
            dialog.dismiss()
            try {
                execute()
            } catch (e: Exception) {
                hideLoading()
                Log.e(TAG, "App action failed", e)
                toast(R.string.error_title)
            }
        }
        actionDialog?.dismiss()
        actionDialog = dialog
        dialog.setOnDismissListener { if (actionDialog === dialog) actionDialog = null }
        dialog.show()
    }

    private fun unInstallApk(info: AppInfo) = confirmAction(info, R.string.uninstall_app, R.string.uninstall_app_hint) {
        showLoading()
        viewModel.unInstall(info.packageName, userID)
    }

    private fun stopApk(info: AppInfo) = confirmAction(info, R.string.app_stop, R.string.app_stop_hint) {
        stopInBackground(info, R.string.is_stop)
    }

    private fun stopInBackground(info: AppInfo, success: Int) {
        viewLifecycleOwner.lifecycleScope.launch {
            val stopped = withContext(Dispatchers.IO) {
                runCatching { BlackBoxCore.get().stopPackage(info.packageName, userID) }
            }
            stopped.onSuccess { toast(getString(success, info.name)) }
                .onFailure {
                    Log.e(TAG, "Could not stop app", it)
                    toast(R.string.error_title)
                }
        }
    }

    private fun clearApk(info: AppInfo) = confirmAction(info, R.string.app_clear, R.string.app_clear_hint) {
        showLoading()
        viewModel.clearApkData(info.packageName, userID)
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
                        stopInBackground(info, R.string.app_is_frozen)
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
