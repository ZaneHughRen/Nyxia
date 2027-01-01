package dev.nyxia.app.view.main

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.widget.doAfterTextChanged
import androidx.preference.PreferenceManager
import dev.nyxia.app.view.files.SpaceFilesActivity
import dev.nyxia.app.view.spoof.DeviceSpoofingActivity
import top.niunaijun.blackbox.fake.device.DeviceSpoofManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.edit
import androidx.viewpager2.widget.ViewPager2
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.input.input
import com.google.android.material.bottomsheet.BottomSheetDialog
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.fake.frameworks.BUserManager
import dev.nyxia.app.R
import dev.nyxia.app.app.App
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.databinding.ActivityMainBinding
import dev.nyxia.app.databinding.DialogSpaceSheetBinding
import dev.nyxia.app.databinding.ItemSpaceRowBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.apps.AppsFragment
import dev.nyxia.app.view.base.LoadingActivity
import dev.nyxia.app.view.base.NyxiaMotion
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.SmoothCardDrawable
import dev.nyxia.app.view.base.StickyHeaderHost
import dev.nyxia.app.view.base.StickyHeaderLayout
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nxTick
import dev.nyxia.app.view.base.styledHome
import dev.nyxia.app.view.list.ListActivity
import dev.nyxia.app.view.setting.SettingActivity
import dev.nyxia.app.view.storage.StoragePermission
import kotlin.math.abs
import kotlin.math.min

class MainActivity : LoadingActivity(), StickyHeaderHost {

    private val viewBinding: ActivityMainBinding by inflate()

    private lateinit var mViewPagerAdapter: ViewPagerAdapter

    /** Page ids: the real spaces in order, followed by the trailing "new space" page. */
    private val spaceIds = mutableListOf<Int>()

    private var currentUser = NO_SPACE_ID

    private var pendingInstallSpaceId = NO_SPACE_ID
    private var pendingInstallSource: String? = null
    private var pendingInstallAttempts = 0

    private var searchOpen = false
    private val density: Float get() = resources.displayMetrics.density
    private var pageMotion = true
    private var homeCollapse = 0
    private val headerCollapsed get() = homeCollapseRange > 0 && homeCollapse >= homeCollapseRange * 0.35f
    private val styledHeader get() = isNativeStyle || isTaperStyle
    private var expandedSlotHeight = 0
    private var homeCollapseAnimator: ValueAnimator? = null
    private var destroyed = false

    companion object {
        private const val TAG = "MainActivity"
        private const val NO_SPACE_ID = -1
        private const val KEY_SELECTED_SPACE = "selectedSpace"
        private const val KEY_PENDING_INSTALL_SPACE = "pendingInstallSpace"
        private const val KEY_PENDING_INSTALL_SOURCE = "pendingInstallSource"
        private const val PENDING_INSTALL_MAX_ATTEMPTS = 20
        private const val PENDING_INSTALL_RETRY_MS = 100L
        private const val VPN_PERMISSION_REQUEST_CODE = 1002

        fun start(context: Context) {
            val intent = Intent(context, MainActivity::class.java)
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            super.onCreate(savedInstanceState)

            try {
                BlackBoxCore.get().onBeforeMainActivityOnCreate(this)
            } catch (e: Exception) {
                Log.e(TAG, "Error in onBeforeMainActivityOnCreate: ${e.message}")
            }

            setContentView(viewBinding.root)
            (viewBinding.root as? StickyHeaderLayout)?.stickyHost = this
            savedInstanceState?.let { state ->
                pendingInstallSpaceId = state.getInt(KEY_PENDING_INSTALL_SPACE, NO_SPACE_ID)
                pendingInstallSource = state.getString(KEY_PENDING_INSTALL_SOURCE)
            }
            initViewPager()
            initFab()
            initHeader()
            if (styledHome) {
                NativeHome.apply(viewBinding)
                updateSpace()
            }
            expandedSlotHeight = viewBinding.homeHeroSlot.layoutParams.height
            applyHomeCollapse(if (savedInstanceState?.getBoolean("headerCollapsed") == true) homeCollapseRange else 0)

            
            checkVpnPermission()

            checkStoragePermission()

            
            try {
                BlackBoxCore.get().onAfterMainActivityOnCreate(this)
            } catch (e: Exception) {
                Log.e(TAG, "Error in onAfterMainActivityOnCreate: ${e.message}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Critical error in onCreate: ${e.message}")
            
            showErrorDialog(getString(R.string.init_failed, e.message.orEmpty()))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("headerCollapsed", headerCollapsed)
        outState.putInt(KEY_SELECTED_SPACE, selectedSpaceId() ?: NO_SPACE_ID)
        if (pendingInstallSpaceId != NO_SPACE_ID && pendingInstallSource != null) {
            outState.putInt(KEY_PENDING_INSTALL_SPACE, pendingInstallSpaceId)
            outState.putString(KEY_PENDING_INSTALL_SOURCE, pendingInstallSource)
        }
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (savedInstanceState.containsKey(KEY_SELECTED_SPACE)) {
            restoreSelectedSpace(savedInstanceState.getInt(KEY_SELECTED_SPACE, NO_SPACE_ID))
        }
    }

    private fun restoreSelectedSpace(savedSpaceId: Int) {
        if (spaceIds.isEmpty()) return
        val savedIndex = spaceIds.indexOf(savedSpaceId)
        val fallback = viewBinding.viewPager.currentItem.coerceIn(0, spaceIds.lastIndex)
        val targetIndex = if (savedIndex >= 0) savedIndex else fallback
        if (viewBinding.viewPager.currentItem != targetIndex) {
            viewBinding.viewPager.setCurrentItem(targetIndex, false)
        }
        updateSpace()
    }

    override fun onDestroy() {
        destroyed = true
        homeCollapseAnimator?.cancel()
        homeCollapseAnimator = null
        try {
            viewBinding.viewPager.removeCallbacks(pendingInstallRetry)
        } catch (ignored: Exception) {
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        storagePermission.endAuthorization()
        try {
            updateSpace()
            if (pendingInstallSpaceId != NO_SPACE_ID && pendingInstallSource != null) {
                beginPendingInstall()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error refreshing freeze FAB state: ${e.message}")
        }
    }

    private fun checkStoragePermission() {
        try {
            if (storagePermission.isGranted()) {
                Log.d(TAG, "Storage permission already granted")
                return
            }
            if (!storagePermission.shouldAutoExplain()) {
                Log.d(TAG, "Storage permission missing; one-time explanation already shown")
                return
            }
            storagePermission.onAutoExplanationShown()
            Log.w(TAG, "Storage permission not granted on Android ${Build.VERSION.SDK_INT}")
            showStoragePermissionDialog()
        } catch (e: Exception) {
            Log.e(TAG, "Error checking storage permission: ${e.message}")
        }
    }

    private fun showStoragePermissionDialog() {
        try {
            MaterialDialog(this).show {
                title(res = R.string.storage_permission_title)
                message(res = R.string.storage_permission_message)
                positiveButton(res = R.string.grant_permission) {
                    val permanentlyDenied = storagePermission.isLegacyPermanentlyDenied { permission ->
                        shouldShowRequestPermissionRationale(permission)
                    }
                    if (permanentlyDenied) {
                        storagePermission.openAppDetails(storageSettingsResult)
                    } else {
                        storagePermission.beginAuthorization(storageSettingsResult, storageLegacyResult)
                    }
                }
                negativeButton(res = R.string.storage_permission_not_now) {
                    Log.w(TAG, "User postponed storage permission")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing storage permission dialog: ${e.message}")
        }
    }

    private val storagePermission by lazy { StoragePermission(this) }

    private val storageSettingsResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                storagePermission.endAuthorization()
                Log.d(TAG, "Storage permission granted: ${storagePermission.isGranted()}")
            }

    private val storageLegacyResult =
            registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
                storagePermission.endAuthorization()
                if (storagePermission.isGranted()) {
                    Log.d(TAG, "Storage permissions granted")
                } else {
                    Log.w(TAG, "Storage permissions denied")
                }
            }

    
    private fun checkVpnPermission() {
        try {
            val vpnEnabled = try {
                AppManager.mBlackBoxLoader.useVpnNetwork()
            } catch (e: Exception) {
                Log.e(TAG, "Error reading VPN setting: ${e.message}")
                false
            }

            if (android.os.Build.VERSION.SDK_INT >= 34) {
                if (vpnEnabled) {
                    Log.w(TAG, "VPN setting enabled on SDK>=34; forcing disable (unsupported)")
                    try {
                        AppManager.mBlackBoxLoader.invalidUseVpnNetwork(false)
                    } catch (e: Exception) {
                        Log.e(TAG, "Error disabling VPN setting: ${e.message}")
                    }
                }
                return
            }

            if (!vpnEnabled) {
                Log.d(TAG, "VPN setting disabled; skipping VPN permission")
                return
            }

            val vpnIntent = VpnService.prepare(this)
            if (vpnIntent != null) {
                // Per UX requirement: only prompt for VPN permission when user explicitly
                // enables the toggle in Settings. If permission is missing at startup,
                // disable the toggle and let the user re-enable it to trigger the prompt.
                Log.w(TAG, "VPN setting enabled but permission missing; disabling setting")
                try {
                    AppManager.mBlackBoxLoader.invalidUseVpnNetwork(false)
                } catch (e: Exception) {
                    Log.e(TAG, "Error disabling VPN setting: ${e.message}")
                }
            } else {
                
                Log.d(TAG, "VPN permission already granted")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking VPN permission: ${e.message}")
        }
    }

    private fun showErrorDialog(message: String) {
        try {
            MaterialDialog(this).show {
                title(res = R.string.error_title)
                message(text = message)
                positiveButton(res = R.string.done) { finish() }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing error dialog: ${e.message}")
            finish()
        }
    }

    private val appCounts = mutableMapOf<Int, Int>()
    val homeQuery: String get() = viewBinding.homeQuery.text.toString()
    val isSearchOpen: Boolean get() = searchOpen

    private fun initHeader() = with(viewBinding) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(this@MainActivity)
        val transition = androidx.lifecycle.ViewModelProvider(this@MainActivity)[HomeThemeTransition::class.java]
        val dark = preferences.getBoolean("dark_mode", false)
        homeTheme.setImageResource(if (dark) R.drawable.nx_sun else R.drawable.nx_moon)
        homeTheme.setOnClickListener {
            it.nxTick()
            homeTheme.isClickable = false
            val enabled = !preferences.getBoolean("dark_mode", false)
            fun changeMode() {
                transition.searchQuery = homeQuery.text.toString().takeIf { searchOpen }
                preferences.edit { putBoolean("dark_mode", enabled) }
                AppCompatDelegate.setDefaultNightMode(if (enabled) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
            }
            if (animationsEnabled()) transition.capture(root, window, ::changeMode) else changeMode()
        }
        transition.reveal(root, homeTheme, window, dark)
        homeSettings.setOnClickListener { it.nxTick(); SettingActivity.start(this@MainActivity) }
        homeHero.setOnClickListener { it.nxTick(); showSpaces() }
        homeDevice.setOnClickListener {
            it.nxTick()
            selectedSpaceId()?.let { spaceId -> DeviceSpoofingActivity.start(this@MainActivity, spaceId) }
        }
        homeSectionTitle.setOnClickListener { it.nxTick(); showSpaces() }
        if (resources.configuration.screenHeightDp < 500) {
            homeHeroSlot.visibility = View.GONE
            homeDots.visibility = View.GONE
            homeContext.visibility = View.GONE
        }
        homeContext.contentDescription = getString(R.string.home_manage_spaces)
        homeContext.setOnClickListener { it.nxTick(); showSpaces() }
        if (styledHome) {
            homeSpaceNameRow.setOnClickListener { homeDevice.performClick() }
        }
        attachPressFeedback(homeContext)
        attachPressFeedback(homeTheme, 0.90f)
        attachPressFeedback(homeSettings, 0.90f)
        attachPressFeedback(homeSearch, 0.90f)
        attachHeroInteraction()
        attachPressFeedback(homeAdd, 0.96f)
        wireSearch()
        transition.searchQuery?.let { query ->
            transition.searchQuery = null
            searchOpen = true
            homeSectionTitle.visibility = View.GONE
            homeQuery.visibility = View.VISIBLE
            homeQuery.setText(query)
            homeQuery.setSelection(query.length)
            homeSearch.setImageResource(R.drawable.nx_close)
            homeSearch.contentDescription = getString(R.string.cancel)
        }
        homeQuery.doAfterTextChanged { text ->
            supportFragmentManager.fragments.filterIsInstance<AppsFragment>()
                .filter { it.view != null }.forEach { it.filterApps(text.toString()) }
        }
        updateSpace()
    }

    private fun wireSearch() = with(viewBinding) {
        val keyboard = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        homeSearch.setOnClickListener { it.nxTick(); setSearchOpen(!searchOpen, keyboard) }
    }

    /**
     * Reveals or hides the search field with a smooth, interruptible cross-fade: both the
     * title and the field share one slot, so they can swap without a layout jump and a second
     * tap mid-animation simply retargets the same ViewPropertyAnimators.
     */
    private fun setSearchOpen(opening: Boolean, keyboard: InputMethodManager) = with(viewBinding) {
        searchOpen = opening
        homeSearch.setImageResource(if (opening) R.drawable.nx_close else R.drawable.nx_search)
        homeSearch.contentDescription = getString(if (opening) R.string.cancel else R.string.home_search_title)

        homeQuery.animate().cancel()
        homeSectionTitle.animate().cancel()

        if (animationsEnabled()) {
            val duration = 200L
            if (opening) {
                val fresh = homeQuery.visibility != View.VISIBLE
                homeQuery.visibility = View.VISIBLE
                if (fresh) {
                    homeQuery.alpha = 0f
                    homeQuery.translationX = 16f * density
                }
                homeQuery.animate().alpha(1f).translationX(0f)
                    .setDuration(duration).setInterpolator(NyxiaMotion.settle).start()
                homeSectionTitle.animate().alpha(0f)
                    .setDuration(duration / 2).setInterpolator(AccelerateInterpolator())
                    .withEndAction { if (searchOpen) homeSectionTitle.visibility = View.GONE }
                    .start()
            } else {
                val titleWasGone = homeSectionTitle.visibility != View.VISIBLE
                homeSectionTitle.visibility = View.VISIBLE
                if (titleWasGone) homeSectionTitle.alpha = 0f
                homeSectionTitle.animate().alpha(1f)
                    .setDuration(duration).setInterpolator(NyxiaMotion.settle).start()
                homeQuery.animate().alpha(0f).translationX(16f * density)
                    .setDuration(duration / 2).setInterpolator(AccelerateInterpolator())
                    .withEndAction {
                        if (!searchOpen) {
                            homeQuery.visibility = View.GONE
                            homeQuery.text.clear()
                            homeQuery.alpha = 1f
                            homeQuery.translationX = 0f
                        }
                    }.start()
            }
        } else {
            homeQuery.visibility = if (opening) View.VISIBLE else View.GONE
            homeSectionTitle.visibility = if (opening) View.GONE else View.VISIBLE
            homeQuery.alpha = 1f
            homeQuery.translationX = 0f
            homeSectionTitle.alpha = 1f
            if (!opening) homeQuery.text.clear()
        }

        if (opening) {
            homeQuery.requestFocus()
            homeQuery.post { if (searchOpen) keyboard.showSoftInput(homeQuery, InputMethodManager.SHOW_IMPLICIT) }
        } else {
            keyboard.hideSoftInputFromWindow(homeQuery.windowToken, 0)
        }
    }

    private fun attachPressFeedback(target: View, pressedScale: Float = 0.96f) {
        val scale = if (styledHeader) 0.97f else pressedScale
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> press(v, scale)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> press(v, 1f)
            }
            false
        }
    }

    private fun press(view: View, scale: Float) {
        if (!animationsEnabled()) return
        val down = scale < 1f
        view.animate().cancel()
        view.animate().scaleX(scale).scaleY(scale).alpha(if (down && styledHeader) 0.82f else 1f)
            .setDuration(if (down) 85L else 225L)
            .setInterpolator(if (down) NyxiaMotion.settle else NyxiaMotion.rebound).start()
    }

    private fun spaceName(id: Int): String = AppManager.mRemarkSharedPreferences
        .getString("Remark$id", null)?.takeIf { it.isNotBlank() }
        ?: if (id == 0) getString(R.string.detail_space_personal) else getString(R.string.detail_space_number, id)

    /**
     * Expands the current space into a native bottom sheet: a scrollable list of every space
     * (the active one checked), then rename / device actions. Selection keeps the original
     * behaviour - tapping a row pages the ViewPager to it, and the trailing "new space" page is
     * just another row. Material's own slide is the only entrance animation, so the system
     * "remove animations" setting is respected without extra work.
     */
    private fun showSpaces() {
        try {
            val sheet = DialogSpaceSheetBinding.inflate(layoutInflater)

            sheet.root.background = SmoothCardDrawable(
                nxColor(R.attr.nxSurface), if (styledHome) resources.getDimension(R.dimen.native_hero) else 26f * density, true
            )

            val dialog = BottomSheetDialog(this, R.style.ThemeOverlay_Nyxia_GridSheet).apply {
                setContentView(sheet.root)
                setCanceledOnTouchOutside(true)
            }

            val ink = nxColor(R.attr.nxInk)
            val gold = nxColor(R.attr.nxTint)
            val list = sheet.spaceSheetList
            list.removeAllViews()
            spaceIds.forEachIndexed { index, uid ->
                val isNew = index == spaceIds.lastIndex
                val active = uid == currentUser
                val row = ItemSpaceRowBinding.inflate(layoutInflater, list, false)
                if (isNew) {
                    row.spaceRowName.text = getString(R.string.home_space_new)
                    row.spaceRowSub.visibility = View.GONE
                    row.spaceRowIcon.setImageResource(R.drawable.nx_plus)
                } else {
                    row.spaceRowName.text = spaceName(uid)
                    val label = getString(R.string.home_space_index, index + 1)
                    val count = appCounts[uid]
                    row.spaceRowSub.text = if (count != null)
                        "$label · " + resources.getQuantityString(R.plurals.home_space_apps, count, count)
                    else label
                }
                row.spaceRowCheck.visibility = if (active) View.VISIBLE else View.GONE
                if (styledHome) {
                    row.root.minimumHeight = resources.getDimensionPixelSize(if (isNew) R.dimen.native_row else R.dimen.native_two_line)
                    row.spaceRowName.textSize = 17f
                    row.spaceRowName.typeface = if (active) android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL) else android.graphics.Typeface.DEFAULT
                    row.spaceRowSub.textSize = 15f
                    if (active) row.spaceRowSub.setTextColor(gold)
                }
                row.spaceRowName.setTextColor(if (active && !styledHome) gold else ink)
                val iconColor = if (active) gold else if (styledHome) nxColor(R.attr.nxSecondary) else ink
                row.spaceRowIcon.imageTintList = ColorStateList.valueOf(iconColor)
                row.root.setOnClickListener {
                    it.nxTick()
                    dialog.dismiss()
                    val targetIndex = spaceIds.indexOf(uid).takeIf { it >= 0 } ?: index
                    if (targetIndex in spaceIds.indices) {
                        viewBinding.viewPager.setCurrentItem(targetIndex, animationsEnabled())
                    }
                }
                list.addView(row.root)
            }

            sheet.spaceActionRename.setOnClickListener {
                dialog.dismiss()
                selectedSpaceId()?.let { renameSpace(it) }
            }
            sheet.spaceActionDevice.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                selectedSpaceId()?.let { spaceId -> DeviceSpoofingActivity.start(this, spaceId) }
            }
            sheet.spaceActionFiles.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                selectedSpaceId()?.let { spaceId -> SpaceFilesActivity.start(this, spaceId) }
            }
            sheet.spaceSheetCancel.setOnClickListener { dialog.dismiss() }

            dialog.show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing space sheet: ${e.message}")
        }
    }

    private fun renameSpace(id: Int) {
        MaterialDialog(this).show {
            title(res = R.string.home_space_rename)
            input(hintRes = R.string.userRemark, prefill = spaceName(id)) { _, input ->
                AppManager.mRemarkSharedPreferences.edit { putString("Remark$id", input.toString().trim()) }
                updateSpace()
            }
            positiveButton(res = R.string.done)
            negativeButton(res = R.string.cancel)
        }
    }

    fun updateAppCount(userId: Int, count: Int) {
        appCounts[userId] = count
        if (userId == currentUser) NativeHome.setCount(viewBinding.homeSpaceCount, count, styledHome, styledHome && animationsEnabled())
    }

    private fun updateSpace() = with(viewBinding) {
        val index = viewPager.currentItem
        val user = spaceIds.getOrNull(index) ?: return@with
        val spaceChanged = user != currentUser
        currentUser = user
        val profile = DeviceSpoofManager.getProfile(user)
        val name = spaceName(user)
        homeContextName.text = name
        if (styledHome) {
            homeSpaceIndex.text = getString(R.string.detail_space_number, index + 1)
            val preset = DeviceSpoofingActivity.presets.firstOrNull {
                it.manufacturer.equals(profile.manufacturer, true) && it.model.equals(profile.model, true)
            }
            homeSpaceName.text = preset?.label ?: profile.manufacturer
        } else {
            homeSpaceIndex.text = getString(R.string.home_space_index, index + 1)
            homeSpaceName.text = name
        }
        homeSpaceModel.text = profile.model
        val count = appCounts[user]
        NativeHome.setCount(homeSpaceCount, count, styledHome, styledHome && animationsEnabled())
        homeSectionTitle.text = if (homeHeroSlot.visibility == View.GONE) spaceName(user) else getString(R.string.home_all_apps)
        homeDots.pageCount = spaceIds.size
        if (viewPager.scrollState == ViewPager2.SCROLL_STATE_IDLE || !pageMotion) {
            homeDots.position = index.toFloat()
        }
        if (spaceChanged) pulseHeroMeta()
    }

    /** Gentle content fade when the visible space actually changes, so text swaps don't snap. */
    private fun pulseHeroMeta() {
        if (!animationsEnabled()) return
        val meta = viewBinding.homeSpaceMeta
        meta.animate().cancel()
        meta.alpha = 0.2f
        meta.animate().alpha(1f)
            .setDuration(280L).setInterpolator(DecelerateInterpolator()).start()
    }

    private val headerSlotHeight: Int
        get() = if (expandedSlotHeight > 0) expandedSlotHeight
            else ((if (styledHome) 256 else 180) * density).toInt()

    private val headerDotsHeight: Int
        get() = (34f * density).toInt()

    private val homeCollapseRange: Int
        get() = if (viewBinding.homeHeroSlot.visibility != View.VISIBLE) 0
            else headerSlotHeight + headerDotsHeight

    override fun consumeStickyScroll(dy: Int, target: View): Int {
        val range = homeCollapseRange
        if (range <= 0) return 0
        val current = homeCollapse
        val consumed = when {
            dy > 0 && current < range -> min(dy, range - current)
            dy < 0 && current > 0 && !target.canScrollVertically(-1) -> -min(-dy, current)
            else -> 0
        }
        if (consumed != 0) {
            homeCollapseAnimator?.cancel()
            applyHomeCollapse(current + consumed)
        }
        return consumed
    }

    override fun onStickyScrollStopped() {
        snapHomeCollapse()
    }

    private fun snapHomeCollapse() {
        val range = homeCollapseRange
        if (range <= 0) return
        val current = homeCollapse
        if (current <= 0 || current >= range) return
        if (homeCollapseAnimator?.isRunning == true) return
        val target = if (headerCollapsed) range else 0
        if (!animationsEnabled()) {
            applyHomeCollapse(target)
            return
        }
        homeCollapseAnimator = ValueAnimator.ofInt(current, target).apply {
            val remaining = abs(target - current) / range.toFloat()
            duration = (150L + 160L * remaining).toLong()
            interpolator = NyxiaMotion.settle
            addUpdateListener {
                val offset = it.animatedValue as Int
                if (!destroyed && offset != homeCollapse) applyHomeCollapse(offset)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (destroyed || target != range || homeCollapse != range) return
                    val capsule = viewBinding.homeContext
                    capsule.scaleX = 0.95f
                    capsule.scaleY = 0.95f
                    capsule.animate().scaleX(1f).scaleY(1f)
                        .setDuration(225L).setInterpolator(NyxiaMotion.rebound).start()
                }
            })
            start()
        }
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun applyHomeCollapse(offset: Int) {
        val slotTotal = headerSlotHeight
        val dotsTotal = headerDotsHeight
        val range = homeCollapseRange
        val value = if (range <= 0) 0 else offset.coerceIn(0, range)
        if (homeCollapse == range && value < range) viewBinding.homeContext.animate().cancel()
        homeCollapse = value
        val slotShrink = value.coerceAtMost(slotTotal)
        val dotsShrink = (value - slotTotal).coerceIn(0, dotsTotal)

        val slotParams = viewBinding.homeHeroSlot.layoutParams
        val slotHeight = slotTotal - slotShrink
        if (slotParams.height != slotHeight) {
            slotParams.height = slotHeight
            viewBinding.homeHeroSlot.layoutParams = slotParams
        }
        viewBinding.homeHero.translationY = -slotShrink.toFloat()

        val dotsParams = viewBinding.homeDots.layoutParams
        val dotsHeight = dotsTotal - dotsShrink
        if (dotsParams.height != dotsHeight) {
            dotsParams.height = dotsHeight
            viewBinding.homeDots.layoutParams = dotsParams
        }
        viewBinding.homeDots.alpha = if (dotsTotal > 0) {
            (1f - dotsShrink / dotsTotal.toFloat()).coerceIn(0f, 1f)
        } else 0f

        val progress = if (range > 0) value / range.toFloat() else 0f
        val capsuleProgress = smoothStep(0.45f, 0.9f, progress)
        val capsule = viewBinding.homeContext
        if (capsule.visibility != View.GONE) {
            val targetVisibility = if (capsuleProgress <= 0.001f) View.INVISIBLE else View.VISIBLE
            if (capsule.visibility != targetVisibility) capsule.visibility = targetVisibility
        }
        capsule.alpha = capsuleProgress
        val capsuleScale = 0.88f + 0.12f * capsuleProgress
        capsule.scaleX = capsuleScale
        capsule.scaleY = capsuleScale
        capsule.translationY = (1f - capsuleProgress) * 8f * density
        capsule.translationX = (1f - capsuleProgress) * -8f * density
        capsule.elevation = if (capsuleProgress > 0.02f) 4f * density else 0f
        if (!styledHeader) {
            val brandAlpha = 1f - capsuleProgress
            viewBinding.homeBrand.alpha = brandAlpha
            viewBinding.homeTitle.alpha = brandAlpha
        }
    }

    private fun attachHeroInteraction() {
        val target = viewBinding.homeHero
        val pressedScale = 0.985f
        var downY = 0f
        var startCollapse = 0
        var dragging = false
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.rawY
                    startCollapse = homeCollapse
                    dragging = false
                    homeCollapseAnimator?.cancel()
                    press(v, pressedScale)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = downY - event.rawY
                    if (!dragging && abs(dy) > 8f * density) dragging = true
                    if (dragging) {
                        v.animate().cancel()
                        v.scaleX = 1f
                        v.scaleY = 1f
                        v.alpha = 1f
                        if (homeCollapseRange > 0) applyHomeCollapse((startCollapse + dy).toInt())
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging) press(v, 1f)
                    snapHomeCollapse()
                    if (!dragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                }
            }
            true
        }
    }

    private fun initViewPager() {
        try {
            val realIds = BlackBoxCore.get().users.map { it.id }.distinct()
            spaceIds.clear()
            spaceIds.addAll(realIds)
            spaceIds.add(nextSpaceId(realIds))
            currentUser = spaceIds.firstOrNull() ?: NO_SPACE_ID

            mViewPagerAdapter = ViewPagerAdapter(this)
            mViewPagerAdapter.replaceData(spaceIds)
            viewBinding.viewPager.adapter = mViewPagerAdapter
            viewBinding.viewPager.offscreenPageLimit = 1
            pageMotion = animationsEnabled()
            val shift = (if (viewBinding.viewPager.layoutDirection == View.LAYOUT_DIRECTION_RTL) 8f else -8f) * density
            viewBinding.viewPager.setPageTransformer { page, position ->
                val distance = if (pageMotion) position.coerceIn(-1f, 1f) else 0f
                val scale = 1f - 0.04f * abs(distance)
                page.scaleX = scale
                page.scaleY = scale
                page.alpha = 1f - 0.22f * abs(distance)
                page.translationX = distance * shift
            }
            viewBinding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageScrollStateChanged(state: Int) {
                    pageMotion = animationsEnabled()
                    if (state == ViewPager2.SCROLL_STATE_IDLE || !pageMotion) {
                        viewBinding.homeDots.position = viewBinding.viewPager.currentItem.toFloat()
                    }
                }

                override fun onPageScrolled(position: Int, positionOffset: Float, positionOffsetPixels: Int) {
                    if (pageMotion) viewBinding.homeDots.position = position + positionOffset
                }

                override fun onPageSelected(position: Int) {
                    updateSpace()
                    consumePendingInstall()
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Error in initViewPager", e)
        }
    }

    private fun initFab() {
        try {
            viewBinding.homeAdd.styleHomeAdd(viewBinding.viewPager)
            viewBinding.homeAdd.setOnClickListener {
                it.nxTick()
                try {
                    val userId = selectedSpaceId() ?: return@setOnClickListener
                    val intent = Intent(this, ListActivity::class.java)
                    intent.putExtra("userID", userId)
                    apkPathResult.launch(intent)
                } catch (e: Exception) {
                    Log.e(TAG, "Error launching ListActivity: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in initFab: ${e.message}")
        }
    }

    private fun nextSpaceId(realIds: List<Int>): Int {
        var candidate = (realIds.maxOrNull() ?: -1) + 1
        while (candidate in realIds) candidate++
        return candidate
    }

    private fun selectedSpaceId(): Int? =
        spaceIds.getOrNull(viewBinding.viewPager.currentItem)
            ?: currentUser.takeIf { it != NO_SPACE_ID }

    private fun findLiveFragment(userId: Int): AppsFragment? {
        val candidates = supportFragmentManager.fragments
            .filterIsInstance<AppsFragment>()
            .filter { it.userID == userId && !it.isRemoving }
        return candidates.firstOrNull { it.isAdded } ?: candidates.firstOrNull()
    }

    fun scanUser() {
        try {
            val userList = BlackBoxCore.get().users
            if (userList.isEmpty() && !BUserManager.get().isServiceHealthy) {
                Log.w(TAG, "User service unhealthy; keeping current space pages")
                updateSpace()
                return
            }
            val realIds = userList.map { it.id }.distinct()
            val updated = ArrayList<Int>(realIds.size + 1)
            updated.addAll(realIds)
            updated.add(nextSpaceId(realIds))

            if (updated == spaceIds) {
                updateSpace()
                return
            }

            val selected = selectedSpaceId()
            val previousIndex = viewBinding.viewPager.currentItem
            val wasNewPage = previousIndex >= 0 && previousIndex == spaceIds.lastIndex
            spaceIds.clear()
            spaceIds.addAll(updated)
            mViewPagerAdapter.replaceData(spaceIds)

            val targetIndex = when {
                selected != null && selected in realIds -> realIds.indexOf(selected)
                wasNewPage -> updated.lastIndex
                realIds.isNotEmpty() -> previousIndex.coerceIn(0, realIds.size - 1)
                else -> 0
            }
            if (viewBinding.viewPager.currentItem != targetIndex) {
                viewBinding.viewPager.setCurrentItem(targetIndex, false)
            }
            updateSpace()
        } catch (e: Exception) {
            Log.e(TAG, "Error in scanUser: ${e.message}")
        }
    }

    private fun deliverInstallResult(userId: Int, source: String) {
        if (userId == NO_SPACE_ID) {
            Log.w(TAG, "Install result has no target space; failing")
            failPendingInstall()
            return
        }
        val ready = findLiveFragment(userId)?.takeIf { it.isAdded && it.view != null }
        if (ready != null) {
            ready.installApk(source)
            return
        }
        if (spaceIds.indexOf(userId) < 0) {
            Log.w(TAG, "Install target space $userId is not in pages; failing")
            failPendingInstall()
            return
        }
        pendingInstallSpaceId = userId
        pendingInstallSource = source
        beginPendingInstall()
    }

    private fun beginPendingInstall() {
        val spaceId = pendingInstallSpaceId
        if (spaceId == NO_SPACE_ID || pendingInstallSource == null) return
        val pageIndex = spaceIds.indexOf(spaceId)
        if (pageIndex < 0) {
            Log.w(TAG, "Install target space $spaceId is not in pages; failing")
            failPendingInstall()
            return
        }
        if (viewBinding.viewPager.currentItem != pageIndex) {
            viewBinding.viewPager.setCurrentItem(pageIndex, false)
        }
        pendingInstallAttempts = 0
        viewBinding.viewPager.removeCallbacks(pendingInstallRetry)
        if (!consumePendingInstall()) {
            viewBinding.viewPager.postDelayed(pendingInstallRetry, PENDING_INSTALL_RETRY_MS)
        }
    }

    private fun consumePendingInstall(): Boolean {
        val source = pendingInstallSource ?: return false
        val spaceId = pendingInstallSpaceId
        if (spaceId == NO_SPACE_ID) return false
        val target = findLiveFragment(spaceId)?.takeIf { it.isAdded && it.view != null }
            ?: return false
        pendingInstallSpaceId = NO_SPACE_ID
        pendingInstallSource = null
        pendingInstallAttempts = 0
        viewBinding.viewPager.removeCallbacks(pendingInstallRetry)
        target.installApk(source)
        return true
    }

    private val pendingInstallRetry = object : Runnable {
        override fun run() {
            if (consumePendingInstall()) return
            if (pendingInstallSpaceId == NO_SPACE_ID) return
            pendingInstallAttempts++
            if (pendingInstallAttempts >= PENDING_INSTALL_MAX_ATTEMPTS) {
                Log.w(TAG, "Install target fragment for space $pendingInstallSpaceId not ready; failing")
                failPendingInstall()
            } else {
                viewBinding.viewPager.postDelayed(this, PENDING_INSTALL_RETRY_MS)
            }
        }
    }

    private fun failPendingInstall() {
        pendingInstallSpaceId = NO_SPACE_ID
        pendingInstallSource = null
        pendingInstallAttempts = 0
        viewBinding.viewPager.removeCallbacks(pendingInstallRetry)
        toast(R.string.install_fail_no_msg)
    }

    private val apkPathResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                try {
                    if (it.resultCode == RESULT_OK) {
                        it.data?.let { data ->
                            val userId = data.getIntExtra("userID", NO_SPACE_ID)
                            val source = data.getStringExtra("source")
                            if (source.isNullOrBlank()) {
                                toast(R.string.apk_install_import_empty)
                                return@let
                            }
                            deliverInstallResult(userId, source)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling APK path result: ${e.message}")
                }
            }

}
