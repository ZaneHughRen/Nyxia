package dev.nyxia.app.view.main

import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.widget.doAfterTextChanged
import androidx.preference.PreferenceManager
import dev.nyxia.app.view.spoof.DeviceSpoofingActivity
import top.niunaijun.blackbox.fake.device.DeviceSpoofManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.viewpager2.widget.ViewPager2
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.input.input
import com.google.android.material.bottomsheet.BottomSheetDialog
import top.niunaijun.blackbox.BlackBoxCore
import dev.nyxia.app.R
import dev.nyxia.app.app.App
import dev.nyxia.app.app.AppFreezeManager
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.databinding.ActivityMainBinding
import dev.nyxia.app.databinding.DialogSpaceSheetBinding
import dev.nyxia.app.databinding.ItemSpaceRowBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.apps.AppsFragment
import dev.nyxia.app.view.base.LoadingActivity
import dev.nyxia.app.view.base.SmoothCardDrawable
import dev.nyxia.app.view.base.StickyHeaderHost
import dev.nyxia.app.view.base.StickyHeaderLayout
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nxTick
import dev.nyxia.app.view.base.styledHome
import dev.nyxia.app.view.list.ListActivity
import dev.nyxia.app.view.setting.SettingActivity
import kotlin.math.abs
import kotlin.math.min

class MainActivity : LoadingActivity(), StickyHeaderHost {

    private val viewBinding: ActivityMainBinding by inflate()

    private lateinit var mViewPagerAdapter: ViewPagerAdapter

    private val fragmentList = mutableListOf<AppsFragment>()

    private var currentUser = 0

    private var searchOpen = false
    private val density: Float get() = resources.displayMetrics.density
    private val dotViews = mutableListOf<View>()
    private val dotWidthAnimators = mutableListOf<ValueAnimator>()
    private var homeCollapse = 0
    private var expandedSlotHeight = 0
    private var homeCollapseAnimator: ValueAnimator? = null

    companion object {
        private const val TAG = "MainActivity"
        private const val STORAGE_PERMISSION_REQUEST_CODE = 1001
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
            initViewPager()
            initFab()
            initFreezeFab()
            initHeader()
            if (styledHome) {
                NativeHome.apply(viewBinding)
                updateSpace()
            }
            expandedSlotHeight = viewBinding.homeHeroSlot.layoutParams.height
            applyHomeCollapse(0)

            
            checkStoragePermission()

            
            checkVpnPermission()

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

    override fun onResume() {
        super.onResume()
        try {
            updateFreezeFabState()
            updateSpace()
        } catch (e: Exception) {
            Log.e(TAG, "Error refreshing freeze FAB state: ${e.message}")
        }
    }

    private fun checkStoragePermission() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                
                if (!android.os.Environment.isExternalStorageManager()) {
                    Log.w(TAG, "MANAGE_EXTERNAL_STORAGE permission not granted")
                    showStoragePermissionDialog()
                }
            } else {
                
                if (androidx.core.content.ContextCompat.checkSelfPermission(
                                this,
                                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ) != android.content.pm.PackageManager.PERMISSION_GRANTED ||
                                androidx.core.content.ContextCompat.checkSelfPermission(
                                        this,
                                        android.Manifest.permission.READ_EXTERNAL_STORAGE
                                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    Log.w(
                            TAG,
                            "Storage permissions not granted on Android ${android.os.Build.VERSION.SDK_INT}"
                    )
                    requestLegacyStoragePermission()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error checking storage permission: ${e.message}")
        }
    }

    private fun requestLegacyStoragePermission() {
        try {
            androidx.core.app.ActivityCompat.requestPermissions(
                    this,
                    arrayOf(
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ),
                    STORAGE_PERMISSION_REQUEST_CODE
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error requesting storage permission: ${e.message}")
        }
    }

    override fun onRequestPermissionsResult(
            requestCode: Int,
            permissions: Array<out String>,
            grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == STORAGE_PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() &&
                            grantResults.all {
                                it == android.content.pm.PackageManager.PERMISSION_GRANTED
                            }
            ) {
                Log.d(TAG, "Storage permissions granted")
            } else {
                Log.w(TAG, "Storage permissions denied")
            }
        }
    }

    private fun showStoragePermissionDialog() {
        try {
            MaterialDialog(this).show {
                title(res = R.string.storage_permission_title)
                message(res = R.string.storage_permission_message)
                positiveButton(res = R.string.grant_permission) { openAllFilesAccessSettings() }
                negativeButton(res = R.string.later) { Log.w(TAG, "User postponed storage permission") }
                cancelable(false)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error showing storage permission dialog: ${e.message}")
        }
    }

    private fun openAllFilesAccessSettings() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val intent =
                        Intent(
                                android.provider.Settings
                                        .ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
                        )
                intent.data = Uri.parse("package:$packageName")
                storagePermissionResult.launch(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error opening storage settings: ${e.message}")
            
            try {
                val intent =
                        Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                storagePermissionResult.launch(intent)
            } catch (e2: Exception) {
                Log.e(TAG, "Error opening fallback storage settings: ${e2.message}")
            }
        }
    }

    private val storagePermissionResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                        if (android.os.Environment.isExternalStorageManager()) {
                            Log.d(TAG, "Storage permission granted!")
                        } else {
                            Log.w(TAG, "Storage permission still not granted")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling storage permission result: ${e.message}")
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

    private val vpnPermissionResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                try {
                    if (result.resultCode == RESULT_OK) {
                        Log.d(TAG, "VPN permission granted!")
                        
                    } else {
                        Log.w(TAG, "VPN permission denied by user")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling VPN permission result: ${e.message}")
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
        homeDevice.setOnClickListener { it.nxTick(); DeviceSpoofingActivity.start(this@MainActivity, currentUser) }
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
        attachPressFeedback(homeFreeze, 0.96f)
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
            val duration = 220L
            if (opening) {
                val fresh = homeQuery.visibility != View.VISIBLE
                homeQuery.visibility = View.VISIBLE
                if (fresh) {
                    homeQuery.alpha = 0f
                    homeQuery.translationX = 16f * density
                }
                homeQuery.animate().alpha(1f).translationX(0f)
                    .setDuration(duration).setInterpolator(DecelerateInterpolator()).start()
                homeSectionTitle.animate().alpha(0f)
                    .setDuration(duration / 2).setInterpolator(AccelerateInterpolator())
                    .withEndAction { if (searchOpen) homeSectionTitle.visibility = View.GONE }
                    .start()
            } else {
                val titleWasGone = homeSectionTitle.visibility != View.VISIBLE
                homeSectionTitle.visibility = View.VISIBLE
                if (titleWasGone) homeSectionTitle.alpha = 0f
                homeSectionTitle.animate().alpha(1f)
                    .setDuration(duration).setInterpolator(DecelerateInterpolator()).start()
                homeQuery.animate().alpha(0f).translationX(16f * density)
                    .setDuration(duration / 2).setInterpolator(AccelerateInterpolator())
                    .withEndAction {
                        if (!searchOpen) {
                            homeQuery.visibility = View.GONE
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
        }

        if (opening) {
            homeQuery.requestFocus()
            homeQuery.post { if (searchOpen) keyboard.showSoftInput(homeQuery, InputMethodManager.SHOW_IMPLICIT) }
        } else {
            keyboard.hideSoftInputFromWindow(homeQuery.windowToken, 0)
            homeQuery.text.clear()
        }
    }

    /** True unless the system "animator duration scale" is off (Remove animations / developer 0x). */
    private fun animationsEnabled(): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ValueAnimator.areAnimatorsEnabled()
            } else {
                Settings.Global.getFloat(
                    contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
                ) != 0f
            }
        } catch (e: Exception) {
            true
        }
    }

    /** Subtle press feedback: dip on touch down, ease back with a gentle overshoot on release. */
    private fun attachPressFeedback(target: View, pressedScale: Float = 0.96f) {
        val scale = if (styledHome) 0.97f else pressedScale
        target.setOnTouchListener { v, event ->
            if (animationsEnabled()) {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().cancel()
                        v.animate().scaleX(scale).scaleY(scale).alpha(if (styledHome) 0.7f else 1f)
                            .setDuration(90L).setInterpolator(DecelerateInterpolator()).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().cancel()
                        v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(200L).setInterpolator(OvershootInterpolator(1.2f)).start()
                    }
                }
            }
            false
        }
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
            fragmentList.forEachIndexed { index, fragment ->
                val uid = fragment.userID
                val isNew = index == fragmentList.lastIndex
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
                    row.spaceRowName.typeface = if (active) android.graphics.Typeface.create("sans-serif-medium", 0) else android.graphics.Typeface.DEFAULT
                    row.spaceRowSub.textSize = 15f
                    if (active) row.spaceRowSub.setTextColor(gold)
                }
                row.spaceRowName.setTextColor(if (active && !styledHome) gold else ink)
                val iconColor = if (active) gold else if (styledHome) nxColor(R.attr.nxSecondary) else ink
                row.spaceRowIcon.imageTintList = ColorStateList.valueOf(iconColor)
                row.root.setOnClickListener {
                    it.nxTick()
                    dialog.dismiss()
                    if (index in fragmentList.indices) {
                        viewBinding.viewPager.setCurrentItem(index, true)
                    }
                }
                list.addView(row.root)
            }

            sheet.spaceActionRename.setOnClickListener {
                dialog.dismiss()
                renameSpace(currentUser)
            }
            sheet.spaceActionDevice.setOnClickListener {
                it.nxTick()
                dialog.dismiss()
                DeviceSpoofingActivity.start(this, currentUser)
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
        val user = fragmentList.getOrNull(index)?.userID ?: return@with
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
        if (dotViews.size != fragmentList.size) buildDots()
        animateDots(index, animationsEnabled())
        if (spaceChanged) pulseHeroMeta()
    }

    /** The active page pill lives inside a per-page dot; both widths animate so it slides. */
    private fun buildDots() = with(viewBinding) {
        homeDots.removeAllViews()
        dotViews.clear()
        cancelDotAnimators()
        val gap = (3 * density).toInt()
        val size = (6 * density).toInt()
        val color = nxColor(if (styledHome) R.attr.nxTint else R.attr.nxInk)
        fragmentList.indices.forEach {
            val dot = View(this@MainActivity)
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = size / 2f
                setColor(color)
            }
            val lp = android.widget.LinearLayout.LayoutParams(size, size)
            lp.setMargins(gap, 0, gap, 0)
            homeDots.addView(dot, lp)
            dotViews.add(dot)
        }
    }

    private fun animateDots(activeIndex: Int, animate: Boolean) {
        if (dotViews.size != fragmentList.size) buildDots()
        cancelDotAnimators()
        val size = (6 * density).toInt()
        val activeWidth = (18 * density).toInt()
        dotViews.forEachIndexed { i, dot ->
            val isActive = i == activeIndex
            val targetWidth = if (isActive) activeWidth else size
            val targetAlpha = if (isActive) 1f else 0.23f
            val lp = dot.layoutParams as android.widget.LinearLayout.LayoutParams
            dot.animate().cancel()
            if (animate && dot.isAttachedToWindow && lp.width != targetWidth) {
                dotWidthAnimators.add(ValueAnimator.ofInt(lp.width, targetWidth).apply {
                    duration = 240L
                    interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                    addUpdateListener {
                        lp.width = it.animatedValue as Int
                        dot.requestLayout()
                    }
                    start()
                })
                dot.animate().alpha(targetAlpha)
                    .setDuration(240L).setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f)).start()
            } else {
                lp.width = targetWidth
                dot.requestLayout()
                dot.alpha = targetAlpha
            }
        }
    }

    private fun cancelDotAnimators() {
        dotWidthAnimators.forEach { it.cancel() }
        dotWidthAnimators.clear()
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
        val target = if (current >= range * 0.35f) range else 0
        homeCollapseAnimator?.cancel()
        if (!animationsEnabled()) {
            applyHomeCollapse(target)
            return
        }
        homeCollapseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380L
            interpolator = PathInterpolator(0.32f, 0.72f, 0f, 1f)
            addUpdateListener {
                val fraction = it.animatedValue as Float
                applyHomeCollapse((current + (target - current) * fraction).toInt())
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (target == range) settleCapsule()
                }
            })
            start()
        }
    }

    private fun settleCapsule() {
        if (!animationsEnabled()) return
        val capsule = viewBinding.homeContext
        capsule.animate().cancel()
        capsule.scaleX = 0.95f
        capsule.scaleY = 0.95f
        capsule.animate().scaleX(1f).scaleY(1f)
            .setDuration(260L).setInterpolator(OvershootInterpolator(0.9f)).start()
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
        if (!styledHome) {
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
                    if (animationsEnabled()) {
                        v.animate().cancel()
                        v.animate().scaleX(pressedScale).scaleY(pressedScale)
                            .alpha(if (styledHome) 0.7f else 1f)
                            .setDuration(90L).setInterpolator(DecelerateInterpolator()).start()
                    }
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
                    v.animate().cancel()
                    v.animate().scaleX(1f).scaleY(1f).alpha(1f)
                        .setDuration(200L).setInterpolator(OvershootInterpolator(1.2f)).start()
                    if (dragging) {
                        snapHomeCollapse()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                }
            }
            true
        }
    }

    private fun initViewPager() {
        try {
            val userList = BlackBoxCore.get().users
            userList.forEach { fragmentList.add(AppsFragment.newInstance(it.id)) }

            currentUser = userList.firstOrNull()?.id ?: 0
            fragmentList.add(AppsFragment.newInstance((userList.maxOfOrNull { it.id } ?: -1) + 1))

            mViewPagerAdapter = ViewPagerAdapter(this)
            mViewPagerAdapter.replaceData(fragmentList)
            viewBinding.viewPager.adapter = mViewPagerAdapter
            viewBinding.viewPager.offscreenPageLimit = 1
            viewBinding.viewPager.setPageTransformer { page, position ->
                val absPos = kotlin.math.abs(position)
                val scale = 0.94f + ((1f - absPos.coerceAtMost(1f)) * 0.06f)
                page.scaleX = scale
                page.scaleY = scale
                page.alpha = 0.75f + ((1f - absPos.coerceAtMost(1f)) * 0.25f)
                page.translationX = -position * 22f
            }
            viewBinding.viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    homeCollapseAnimator?.cancel()
                    applyHomeCollapse(0)
                    updateSpace()
                }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Error in initViewPager", e)
        }
    }

    private fun initFab() {
        try {
            viewBinding.homeAdd.setOnClickListener {
                it.nxTick()
                try {
                    val userId = currentUser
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

    private fun initFreezeFab() {
        try {
            updateFreezeFabState()
            viewBinding.homeFreeze.setOnClickListener {
                it.nxTick()
                try {
                    if (AppFreezeManager.isGlobalAutoFreezeEnabled()) {
                        AppFreezeManager.setGlobalAutoFreezeEnabled(false)
                        updateFreezeFabState()
                        toast(R.string.auto_freeze_master_disabled)
                    } else {
                        AlertDialog.Builder(this)
                                .setTitle(R.string.auto_freeze_toggle_title)
                                .setMessage(R.string.auto_freeze_toggle_message)
                                .setPositiveButton(R.string.enable) { _, _ ->
                                    AppFreezeManager.setGlobalAutoFreezeEnabled(true)
                                    updateFreezeFabState()
                                    toast(R.string.auto_freeze_master_enabled)
                                }
                                .setNegativeButton(R.string.cancel, null)
                                .show()
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error toggling auto-freeze: ${e.message}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in initFreezeFab: ${e.message}")
        }
    }

    private fun updateFreezeFabState() {
        val enabled = AppFreezeManager.isGlobalAutoFreezeEnabled()
        val color = nxColor(if (enabled) R.attr.nxTint else R.attr.nxSecondary)
        viewBinding.homeFreezeIcon.imageTintList = ColorStateList.valueOf(color)
        viewBinding.homeFreezeLabel.setTextColor(color)
        viewBinding.homeFreezeDot.visibility = if (enabled) View.VISIBLE else View.GONE
        viewBinding.homeFreeze.contentDescription = getString(if (enabled) R.string.auto_freeze_toggle_on else R.string.auto_freeze_toggle_off)
    }

    fun scanUser() {
        try {
            val userList = BlackBoxCore.get().users

            if (fragmentList.size == userList.size) {
                fragmentList.add(AppsFragment.newInstance((userList.maxOfOrNull { it.id } ?: -1) + 1))
            } else if (fragmentList.size > userList.size + 1) {
                fragmentList.removeLast()
            }

            mViewPagerAdapter.notifyDataSetChanged()
            updateSpace()
        } catch (e: Exception) {
            Log.e(TAG, "Error in scanUser: ${e.message}")
        }
    }

    private val apkPathResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                try {
                    if (it.resultCode == RESULT_OK) {
                        it.data?.let { data ->
                            val userId = data.getIntExtra("userID", 0)
                            val source = data.getStringExtra("source")
                            if (source.isNullOrBlank()) {
                                toast(R.string.apk_install_import_empty)
                                return@let
                            }
                            val targetFragment = supportFragmentManager.fragments.filterIsInstance<AppsFragment>()
                                    .firstOrNull { f -> f.isAdded && f.userID == userId }
                            if (targetFragment != null) {
                                targetFragment.installApk(source)
                            } else {
                                Log.w(TAG, "No fragment found for userId=$userId; dropping install result")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error handling APK path result: ${e.message}")
                }
            }

}
