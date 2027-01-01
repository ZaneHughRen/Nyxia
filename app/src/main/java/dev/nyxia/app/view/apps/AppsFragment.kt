package dev.nyxia.app.view.apps

import android.app.Dialog
import android.content.res.ColorStateList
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
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import cbfg.rvadapter.RVAdapter
import com.google.android.material.bottomsheet.BottomSheetDialog
import dev.nyxia.app.R
import dev.nyxia.app.app.AppFreezeManager
import dev.nyxia.app.bean.AppInfo
import dev.nyxia.app.databinding.DialogAppActionBinding
import dev.nyxia.app.databinding.FragmentAppsBinding
import dev.nyxia.app.databinding.GridAppSheetBinding
import dev.nyxia.app.util.InjectionUtil
import dev.nyxia.app.util.ShortcutUtil
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.base.LoadingActivity
import dev.nyxia.app.view.base.SmoothCardDrawable
import dev.nyxia.app.view.base.SquircleIconDrawable
import dev.nyxia.app.view.base.cardDialog
import dev.nyxia.app.view.base.nativeStyle
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nxTick
import dev.nyxia.app.view.base.taperStyle
import dev.nyxia.app.view.files.SpaceFilesActivity
import dev.nyxia.app.view.main.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import java.util.Locale


class AppsFragment : Fragment() {

    /**
     * Space id this page shows. Read straight from [arguments] so it is correct even before the
     * fragment's [onCreate] runs (the host reads it for every page while planning transitions).
     */
    val userID: Int
        get() = arguments?.getInt(KEY_USER_ID, 0) ?: 0

    private var viewModel: AppsViewModel? = null

    private var mAdapter: RVAdapter<AppInfo>? = null

    // Bound to the current view only; cleared in onDestroyView so a recreated view never reuses
    // a binding (or adapter) that points at the old hierarchy.
    private var viewBinding: FragmentAppsBinding? = null

    private var itemTouchHelper: ItemTouchHelper? = null

    // Full ordered list from the ViewModel; the adapter shows a filtered view of it.
    private var allApps: List<AppInfo> = emptyList()
    private var query: String = ""
    private var appSheet: BottomSheetDialog? = null
    private var actionDialog: Dialog? = null
    private val serviceCallback = Runnable {
        viewModel?.getInstalledAppsWithRetry(userID)
    }

    companion object {
        private const val TAG = "AppsFragment"
        private const val KEY_USER_ID = "userID"

        fun newInstance(userID: Int): AppsFragment {
            val fragment = AppsFragment()
            fragment.arguments = bundleOf(KEY_USER_ID to userID)
            return fragment
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        val binding = FragmentAppsBinding.inflate(inflater, container, false)
        try {
            viewBinding = binding
            binding.stateView.showEmpty()
            val context = requireContext()
            val grid = binding.recyclerView
            if (context.nativeStyle && grid.itemDecorationCount == 0) {
                val inset = resources.getDimensionPixelSize(R.dimen.native_page)
                val panel = requireNotNull(androidx.core.content.ContextCompat.getDrawable(context, R.drawable.native_panel))
                grid.setPadding(inset, inset, inset, grid.paddingBottom)
                grid.addItemDecoration(object : RecyclerView.ItemDecoration() {
                    override fun onDraw(canvas: android.graphics.Canvas, parent: RecyclerView, state: RecyclerView.State) {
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
            } else if (context.taperStyle) {
                val inset = resources.getDimensionPixelSize(R.dimen.native_page)
                grid.setPadding(inset, grid.paddingTop, inset, grid.paddingBottom)
            }

            val adapter = RVAdapter<AppInfo>(context, AppsAdapter { info -> isFrozenNow(info) })
            adapter.bind(grid)
            mAdapter = adapter
            grid.adapter = adapter

            val layoutManager = GridLayoutManager(context, 4)
            layoutManager.isItemPrefetchEnabled = true
            layoutManager.initialPrefetchItemCount = 8
            grid.layoutManager = layoutManager

            grid.setItemViewCacheSize(20)
            grid.setHasFixedSize(true)

            val touchCallBack = AppsTouchCallBack(
                canMove = { !isFiltering() },
                onMoveBlock = { from, to ->
                    try {
                        if (isFiltering()) return@AppsTouchCallBack false
                        val moved = onItemMove(from, to)
                        if (moved) viewModel?.updateSortLiveData?.postValue(true)

                        moved
                    } catch (e: Exception) {
                        Log.e(TAG, "Error in touch callback: ${e.message}")
                        false
                    }
                }
            )
            val helper = ItemTouchHelper(touchCallBack)
            helper.attachToRecyclerView(grid)
            itemTouchHelper = helper

            adapter.setItemClickListener { view, data, _ ->
                view?.nxTick()
                launchApp(data)
            }

            setOnLongClick()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreateView: ${e.message}")
            if (viewBinding === binding) viewBinding = null
            return View(requireContext())
        }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        try {
            super.onViewCreated(view, savedInstanceState)
            if (viewBinding != null) initData()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onViewCreated: ${e.message}")
        }
    }

    override fun onResume() {
        super.onResume()
        // Freeze state or the global auto-freeze switch may have changed while away. Only the
        // visible badges are touched instead of rebinding the whole grid.
        try {
            dismissAppSheet()
            refreshVisibleFreezeState()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onResume: ${e.message}")
        }
    }

    private fun refreshVisibleFreezeState() {
        val rv = viewBinding?.recyclerView ?: return
        val adapter = mAdapter ?: return
        if (!rv.isAttachedToWindow) return
        val items = adapter.getItems()
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i) ?: continue
            val position = rv.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION) continue
            val item = items.getOrNull(position) ?: continue
            val holder = rv.getChildViewHolder(child) as? AppsAdapter.AppsVH ?: continue
            holder.refreshFrozen(item)
        }
    }

    override fun onStart() {
        try {
            super.onStart()
            try {
                // Runs the refresh now when the service is ready, otherwise once it becomes ready.
                BlackBoxCore.get().addServiceAvailableCallback(serviceCallback)
            } catch (e: Exception) {
                Log.e(TAG, "Error registering service available callback: ${e.message}")
                viewModel?.getInstalledAppsWithRetry(userID)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStart: ${e.message}")
        }
    }

    private fun isFrozenNow(info: AppInfo): Boolean = try {
        AppFreezeManager.isGlobalAutoFreezeEnabled() &&
                AppFreezeManager.isExcludedFromAutoFreeze(info.packageName, userID)
    } catch (e: Exception) {
        false
    }

    private fun onItemMove(fromPosition: Int, toPosition: Int): Boolean {
        try {
            val adapter = mAdapter ?: return false
            val items = adapter.getItems()
            if (fromPosition < 0 || toPosition < 0 ||
                fromPosition >= items.size || toPosition >= items.size) {
                Log.w(TAG, "Invalid positions for move: from=$fromPosition, to=$toPosition, size=${items.size}")
                return false
            }

            if (fromPosition < toPosition) {
                for (i in fromPosition until toPosition) {
                    try {
                        java.util.Collections.swap(items, i, i + 1)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error swapping items at position $i: ${e.message}")
                        return false
                    }
                }
            } else {
                for (i in fromPosition downTo toPosition + 1) {
                    try {
                        java.util.Collections.swap(items, i, i - 1)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error swapping item at position $i: ${e.message}")
                        return false
                    }
                }
            }

            try {
                adapter.notifyItemMoved(fromPosition, toPosition)
            } catch (e: Exception) {
                Log.e(TAG, "Error notifying item moved: ${e.message}")
                adapter.notifyDataSetChanged()
            }
            return true
        } catch (e: Exception) {
            Log.e(TAG, "Error in onItemMove: ${e.message}")
            return false
        }
    }

    private fun openPermissions(data: AppInfo) {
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
            val vm = viewModel
            if (vm == null) {
                hideLoading()
                return
            }
            showLoading()
            vm.launchApk(data.packageName, userID)
        } catch (e: Exception) {
            Log.e(TAG, "Error launching app: ${e.message}")
            hideLoading()
        }
    }

    private fun setOnLongClick() {
        try {
            mAdapter?.setItemLongClickListener { view, data, _ ->
                view?.let {
                    it.animate().cancel()
                    it.scaleX = 1f
                    it.scaleY = 1f
                }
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
            val next = query.trim()
            val changed = next != this.query
            this.query = next
            val binding = viewBinding ?: return
            val adapter = mAdapter ?: return
            if (isFiltering()) dismissAppSheet()
            applyFilter(adapter, binding)
            if (changed) binding.recyclerView.scrollToPosition(0)
        } catch (e: Exception) {
            Log.e(TAG, "Error filtering apps: ${e.message}")
        }
    }

    private fun applyFilter(adapter: RVAdapter<AppInfo>, binding: FragmentAppsBinding) {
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
            adapter.setItems(list)

            try {
                val columns = columnsFor(list.size)
                val lp = binding.recyclerView.layoutManager as? GridLayoutManager
                if (lp != null && lp.spanCount != columns) {
                    lp.spanCount = columns
                }
            } catch (_: Exception) {
            }

            binding.stateView.showContent()
            with(binding.emptyLayout) {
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
            val sheetRadius = if (ctx.taperStyle) 18f else 28f
            sheet.root.background = SmoothCardDrawable(
                ctx.nxColor(R.attr.nxSurface), sheetRadius * resources.displayMetrics.density, topOnly = true
            )
            sheet.gridSheetName.text = data.name.ifBlank { data.packageName }
            sheet.gridSheetPackage.text = data.packageName

            val excluded = isFrozenNow(data)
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
            sheet.gridActionFiles.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                context?.let { SpaceFilesActivity.start(it, userID, data.packageName, data.name) }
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
                    context?.let { ShortcutUtil.createShortcut(it, userID, data) }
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
        itemTouchHelper?.attachToRecyclerView(null)
        itemTouchHelper = null
        try {
            viewBinding?.recyclerView?.adapter = null
        } catch (_: Exception) {
        }
        mAdapter = null
        viewBinding = null
        super.onDestroyView()
    }

    private fun initData() {
        try {
            val vm = viewModel
            if (vm == null) {
                viewBinding?.stateView?.showEmpty()
                return
            }
            val binding = viewBinding ?: return
            binding.stateView.showLoading()
            // Loading starts in onStart once the service is available; only observe here.
            vm.appsLiveData.observe(viewLifecycleOwner) {
                try {
                    if (it != null) {
                        allApps = it.toMutableList()
                        val main = activity as? MainActivity
                        if (main != null) {
                            main.updateAppCount(userID, allApps.size)
                            // Keep off-screen pages in step with the search field: it may have
                            // been closed while this page had no view.
                            query = if (main.isSearchOpen) main.homeQuery.trim() else ""
                        }
                        val currentBinding = viewBinding ?: return@observe
                        val currentAdapter = mAdapter ?: return@observe
                        applyFilter(currentAdapter, currentBinding)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error observing apps data: ${e.message}")
                }
            }

            vm.resultLiveData.observe(viewLifecycleOwner) {
                try {
                    if (!TextUtils.isEmpty(it)) {
                        dismissAppSheet()
                        hideLoading()
                        context?.toast(it)
                        vm.getInstalledApps(userID)
                        scanUser()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error observing result data: ${e.message}")
                }
            }

            vm.launchLiveData.observe(viewLifecycleOwner) {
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

            vm.updateSortLiveData.observe(viewLifecycleOwner) {
                try {
                    val adapter = mAdapter ?: return@observe
                    vm.updateApkOrder(userID, adapter.getItems())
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
            try {
                BlackBoxCore.get().removeServiceAvailableCallback(serviceCallback)
            } catch (e: Exception) {
                Log.e(TAG, "Error removing service available callback: ${e.message}")
            }
            viewModel?.let { vm ->
                vm.resultLiveData.value = null
                vm.launchLiveData.value = null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStop: ${e.message}")
        }
    }

    private fun confirmAction(info: AppInfo, title: Int, message: Int, execute: () -> Unit) {
        val ctx = context ?: return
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
        viewModel?.unInstall(info.packageName, userID)
    }

    private fun stopApk(info: AppInfo) = confirmAction(info, R.string.app_stop, R.string.app_stop_hint) {
        stopInBackground(info, R.string.is_stop)
    }

    private fun stopInBackground(info: AppInfo, success: Int) {
        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            val stopped = withContext(Dispatchers.IO) {
                runCatching { BlackBoxCore.get().stopPackage(info.packageName, userID) }
            }
            stopped.onSuccess { context?.toast(getString(success, info.name)) }
                .onFailure {
                    Log.e(TAG, "Could not stop app", it)
                    toast(R.string.error_title)
                }
        }
    }

    private fun clearApk(info: AppInfo) = confirmAction(info, R.string.app_clear, R.string.app_clear_hint) {
        showLoading()
        viewModel?.clearApkData(info.packageName, userID)
    }

    private fun showFreezeOptions(info: AppInfo) {
        try {
            val ctx = context ?: return
            val dialog = AlertDialog.Builder(ctx)
                    .setTitle(R.string.app_freeze_options)
                    .setMessage(getString(R.string.app_freeze_options_hint, info.name))
                    .setPositiveButton(R.string.freeze_exclude) { _, _ ->
                        AppFreezeManager.setExcludedFromAutoFreeze(
                                info.packageName,
                                userID,
                                true
                        )
                        context?.toast(getString(R.string.app_excluded_from_auto_freeze_enabled))
                    }
                    .setNegativeButton(R.string.freeze_include) { _, _ ->
                        AppFreezeManager.setExcludedFromAutoFreeze(
                                info.packageName,
                                userID,
                                false
                        )
                        context?.toast(getString(R.string.app_excluded_from_auto_freeze_disabled))
                    }
                    .setNeutralButton(R.string.app_freeze_now) { _, _ ->
                        stopInBackground(info, R.string.app_is_frozen)
                    }
                    .create()
            actionDialog?.dismiss()
            actionDialog = dialog
            dialog.setOnDismissListener {
                if (actionDialog === dialog) actionDialog = null
                // The exclusion switch may have flipped while the dialog was up.
                refreshVisibleFreezeState()
            }
            dialog.show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing freeze options: ${e.message}")
        }
    }

    fun installApk(source: String) {
        try {
            val vm = viewModel
            if (vm == null) {
                hideLoading()
                return
            }
            showLoading()
            vm.install(source, userID)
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
            if (requireActivity() is LoadingActivity) {
                (requireActivity() as LoadingActivity).showLoading()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing loading: ${e.message}")
        }
    }

    private fun hideLoading() {
        try {
            if (requireActivity() is LoadingActivity) {
                (requireActivity() as LoadingActivity).hideLoading()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error hiding loading: ${e.message}")
        }
    }
}
