package dev.nyxia.app.view.main

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.widget.doAfterTextChanged
import androidx.preference.PreferenceManager
import dev.nyxia.app.view.spoof.DeviceSpoofingActivity
import top.niunaijun.blackbox.fake.device.DeviceSpoofManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.viewpager2.widget.ViewPager2
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.input.input
import top.niunaijun.blackbox.BlackBoxCore
import dev.nyxia.app.R
import dev.nyxia.app.app.App
import dev.nyxia.app.app.AppFreezeManager
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.databinding.ActivityMainBinding
import dev.nyxia.app.util.inflate
import dev.nyxia.app.util.toast
import dev.nyxia.app.view.apps.AppsFragment
import dev.nyxia.app.view.base.LoadingActivity
import dev.nyxia.app.view.list.ListActivity
import dev.nyxia.app.view.setting.SettingActivity

class MainActivity : LoadingActivity() {

    private val viewBinding: ActivityMainBinding by inflate()

    private lateinit var mViewPagerAdapter: ViewPagerAdapter

    private val fragmentList = mutableListOf<AppsFragment>()

    private var currentUser = 0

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
            initViewPager()
            initFab()
            initFreezeFab()
            initHeader()

            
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
    val isSearchOpen: Boolean get() = viewBinding.homeQuery.visibility == View.VISIBLE

    private fun initHeader() = with(viewBinding) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(this@MainActivity)
        val dark = preferences.getBoolean("dark_mode", false)
        homeTheme.setImageResource(if (dark) R.drawable.nx_sun else R.drawable.nx_moon)
        homeTheme.setOnClickListener {
            preferences.edit { putBoolean("dark_mode", !dark) }
            AppCompatDelegate.setDefaultNightMode(if (dark) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES)
        }
        homeSettings.setOnClickListener { SettingActivity.start(this@MainActivity) }
        homeHero.setOnClickListener { showSpaces() }
        homeDevice.setOnClickListener { DeviceSpoofingActivity.start(this@MainActivity, currentUser) }
        homeSectionTitle.setOnClickListener { showSpaces() }
        if (resources.configuration.screenHeightDp < 500) {
            homeHero.visibility = View.GONE
            homeDots.visibility = View.GONE
        }
        val keyboard = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        homeSearch.setOnClickListener {
            val opening = homeQuery.visibility != View.VISIBLE
            homeQuery.visibility = if (opening) View.VISIBLE else View.GONE
            homeSectionTitle.visibility = if (opening) View.GONE else View.VISIBLE
            homeSearch.setImageResource(if (opening) R.drawable.nx_close else R.drawable.nx_search)
            homeSearch.contentDescription = getString(if (opening) R.string.cancel else R.string.home_search_title)
            if (opening) {
                homeQuery.requestFocus()
                homeQuery.post { keyboard.showSoftInput(homeQuery, InputMethodManager.SHOW_IMPLICIT) }
            } else {
                keyboard.hideSoftInputFromWindow(homeQuery.windowToken, 0)
                homeQuery.text.clear()
            }
        }
        homeQuery.doAfterTextChanged { text ->
            supportFragmentManager.fragments.filterIsInstance<AppsFragment>()
                .filter { it.view != null }.forEach { it.filterApps(text.toString()) }
        }
        updateSpace()
    }

    private fun spaceName(id: Int): String = AppManager.mRemarkSharedPreferences
        .getString("Remark$id", null)?.takeIf { it.isNotBlank() }
        ?: if (id == 0) getString(R.string.detail_space_personal) else getString(R.string.detail_space_number, id)

    private fun showSpaces() {
        val labels = fragmentList.map { spaceName(it.userID) } +
            listOf(getString(R.string.home_space_rename), getString(R.string.device_spoofing))
        AlertDialog.Builder(this).setTitle(R.string.home_search_pick_space)
            .setItems(labels.toTypedArray()) { _, index ->
                when (index) {
                    fragmentList.size -> renameSpace(currentUser)
                    fragmentList.size + 1 -> DeviceSpoofingActivity.start(this, currentUser)
                    else -> viewBinding.viewPager.setCurrentItem(index, true)
                }
            }.setNegativeButton(R.string.cancel, null).show()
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
        if (userId == currentUser) viewBinding.homeSpaceCount.text = resources.getQuantityString(R.plurals.home_space_apps, count, count)
    }

    private fun updateSpace() = with(viewBinding) {
        val index = viewPager.currentItem
        currentUser = fragmentList.getOrNull(index)?.userID ?: return@with
        homeSpaceIndex.text = getString(R.string.home_space_index, index + 1)
        homeSpaceName.text = spaceName(currentUser)
        homeSpaceModel.text = DeviceSpoofManager.getProfile(currentUser).model
        val count = appCounts[currentUser]
        homeSpaceCount.text = if (count == null) "" else resources.getQuantityString(R.plurals.home_space_apps, count, count)
        homeSectionTitle.text = if (homeHero.visibility == View.GONE) spaceName(currentUser) else getString(R.string.home_all_apps)
        homeDots.removeAllViews()
        val gap = (3 * resources.displayMetrics.density).toInt()
        fragmentList.indices.forEach { i ->
            val dot = View(this@MainActivity)
            dot.setBackgroundResource(if (i == index) R.drawable.home_dot_active else R.drawable.home_dot_inactive)
            dot.alpha = if (i == index) 1f else 0.23f
            val lp = android.widget.LinearLayout.LayoutParams(-2, -2)
            lp.setMargins(gap, 0, gap, 0)
            homeDots.addView(dot, lp)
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
                override fun onPageSelected(position: Int) { updateSpace() }
            })
        } catch (e: Exception) {
            Log.e(TAG, "Error in initViewPager", e)
        }
    }

    private fun initFab() {
        try {
            viewBinding.homeAdd.setOnClickListener {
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
        val color = ContextCompat.getColor(this, if (enabled) R.color.nyxia_gold else R.color.secondary_text)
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
                            val targetFragment = supportFragmentManager.fragments.filterIsInstance<AppsFragment>()
                                    .firstOrNull { f -> f.isAdded && f.userID == userId }
                            if (targetFragment != null) {
                                targetFragment.installApk(source.orEmpty())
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
