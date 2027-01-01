package dev.nyxia.app.view.files

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import dev.nyxia.app.R
import dev.nyxia.app.app.AppManager
import dev.nyxia.app.view.base.BaseActivity
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nxTick
import top.niunaijun.blackbox.files.SpaceFileStore
import top.niunaijun.blackbox.files.SpaceFileStore.Category
import top.niunaijun.blackbox.files.SpaceFileStore.Entry
import top.niunaijun.blackbox.files.SpaceFileStore.SortOrder
import java.text.DateFormat
import java.util.Date
import java.util.concurrent.Executors

class SpaceFilesActivity : BaseActivity() {
    companion object {
        private const val MAX_ANIMATED_ROWS = 400

        fun start(context: Context, userId: Int, appPackage: String? = null, appLabel: String? = null) {
            context.startActivity(Intent(context, SpaceFilesActivity::class.java).apply {
                putExtra("userID", userId)
                putExtra("app_package", appPackage)
                putExtra("app_label", appLabel)
            })
        }
    }

    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val userId by lazy { currentUserID() }
    private val store by lazy { SpaceFileStore.forUser(userId) }
    private lateinit var toolbar: Toolbar
    private lateinit var search: EditText
    private lateinit var categories: LinearLayout
    private lateinit var list: RecyclerView
    private val rows = FileAdapter()
    private var spaceName = ""
    private var appPackage: String? = null
    private var category = Category.ALL
    private var order = SortOrder.RECENT
    private var directory: String? = null
    private var entries = emptyList<Entry>()
    private var visible = emptyList<Entry>()
    private var selecting = false
    private val selected = linkedSetOf<String>()
    private var exporting: String? = null
    private var generation = 0
    private var loading = false
    private var sorting = false
    private var busy = false
    private var pickerMode = Picker.NONE
    private var deleteDialog: AlertDialog? = null
    private val pending = ArrayDeque<() -> Unit>()

    private enum class Picker { NONE, IMPORT, EXPORT }

    private val openFiles = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        pickerMode = Picker.NONE
        if (uris.isNotEmpty()) {
            val target = directory ?: "Download"
            batch(uris, importedTo = target) { uri ->
                require(uri.scheme == "content")
                val name = displayName(uri)
                checkNotNull(contentResolver.openInputStream(uri)).use { store.importFile(target, name, it) }
            }
        } else {
            updateControls()
        }
    }

    private val createFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        pickerMode = Picker.NONE
        val path = exporting
        exporting = null
        val uri = result.data?.data
        if (result.resultCode == RESULT_OK && path != null && uri != null) {
            transfer({
                require(uri.scheme == "content" && uri.authority != "$packageName.fileprovider")
                check(store.resolve(path).isFile)
                checkNotNull(contentResolver.openOutputStream(uri)).use { store.copyTo(path, it) }
            }) {
                toast(getString(R.string.space_files_exported))
                setSelection(false)
            }
        } else {
            updateControls()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        directory = savedInstanceState?.getString("dir")
        category = Category.values()[savedInstanceState?.getInt("category") ?: 0]
        order = SortOrder.values()[savedInstanceState?.getInt("sort") ?: 0]
        exporting = savedInstanceState?.getString("export")
        pickerMode = Picker.values().getOrElse(savedInstanceState?.getInt("picker") ?: 0) { Picker.NONE }
        if (pickerMode == Picker.EXPORT && exporting == null) pickerMode = Picker.NONE
        selecting = savedInstanceState?.getBoolean("selecting") == true
        savedInstanceState?.getStringArrayList("selected")?.let { selected.addAll(it) }
        if (selecting && selected.isEmpty()) selecting = false
        setContentView(layoutInflater.inflate(R.layout.activity_space_files, null))
        toolbar = findViewById(R.id.toolbar)
        initToolbar(toolbar, R.string.space_files_menu, true)
        toolbar.setNavigationOnClickListener { goBack() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        if (savedInstanceState == null) {
            appPackage = intent.getStringExtra("app_package")?.takeIf { it.isNotBlank() }
        } else appPackage = savedInstanceState.getString("appPackage")
        findViewById<View>(R.id.files_hint).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            showSpace()
            navigate(null)
        }
        if (appPackage != null) {
            findViewById<View>(R.id.files_hint).isVisible = true
            toolbar.title = getString(R.string.space_files_title,
                intent.getStringExtra("app_label")?.takeIf { it.isNotBlank() } ?: appPackage)
        }
        spaceName = if (userId == 0) getString(R.string.detail_space_personal)
            else getString(R.string.detail_space_number, userId)
        executor.execute {
            runCatching { SpaceFileTransfer.prune(this) }
            val remark = runCatching { AppManager.mRemarkSharedPreferences.getString("Remark$userId", null) }.getOrNull()
            if (!remark.isNullOrBlank()) onMain {
                spaceName = remark
                updateControls()
            }
        }
        search = findViewById(R.id.files_search)
        categories = findViewById(R.id.files_categories)
        val labels = resources.getStringArray(R.array.space_files_categories)
        Category.values().forEach { value ->
            categories.addView(TextView(this, null, 0, R.style.SpaceFilesControl).apply {
                text = labels[value.ordinal]
                setOnClickListener {
                    if (isNativeStyle) it.nxTick()
                    category = value
                    navigate(null)
                }
            })
        }
        list = findViewById<RecyclerView>(R.id.files_list).apply {
            layoutManager = LinearLayoutManager(this@SpaceFilesActivity)
            (itemAnimator as? SimpleItemAnimator)?.apply {
                moveDuration = 220L
                supportsChangeAnimations = false
            }
            adapter = rows
        }
        search.doAfterTextChanged { filter() }
        findViewById<View>(R.id.files_folder).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            showSpace()
            navigate("")
        }
        findViewById<View>(R.id.files_sort).setOnClickListener {
            if (busy) return@setOnClickListener
            if (isNativeStyle) it.nxTick()
            val orders = SortOrder.values()
            order = orders[(order.ordinal + 1) % orders.size]
            refresh(animateSort = true)
        }
        findViewById<View>(R.id.files_select).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            setSelection(!selecting)
        }
        findViewById<View>(R.id.files_all).setOnClickListener {
            if (busy || loading) return@setOnClickListener
            if (isNativeStyle) it.nxTick()
            visible.filterNot { it.directory }.mapTo(selected) { it.relativePath }
            setSelection(true)
        }
        findViewById<View>(R.id.files_import).setOnClickListener {
            if (blocked()) return@setOnClickListener
            if (isNativeStyle) it.nxTick()
            pickerMode = Picker.IMPORT
            updateControls()
            try {
                openFiles.launch(arrayOf("*/*"))
            } catch (_: Exception) {
                pickerMode = Picker.NONE
                updateControls()
                failed()
            }
        }
        findViewById<View>(R.id.files_export).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            export()
        }
        findViewById<View>(R.id.files_share).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            share()
        }
        findViewById<View>(R.id.files_delete).setOnClickListener {
            if (isNativeStyle) it.nxTick()
            confirmDelete()
        }
        refresh()
    }

    private fun showSpace() {
        appPackage = null
        toolbar.setTitle(R.string.space_files_menu)
        findViewById<View>(R.id.files_hint).isVisible = false
        category = Category.ALL
    }

    private fun goBack() {
        val dir = directory
        when {
            selecting -> setSelection(false)
            !dir.isNullOrEmpty() -> navigate(dir.substringBeforeLast('/', ""))
            else -> finish()
        }
    }

    private fun navigate(dir: String?) {
        directory = dir
        search.text.clear()
        setSelection(false)
        refresh()
    }

    private fun refresh(animateSort: Boolean = false) {
        val request = ++generation
        val dir = directory
        val sort = order
        val group = category
        val pkg = appPackage
        loading = true
        sorting = animateSort && list.isVisible && visible.isNotEmpty()
        if (!sorting) {
            settleAnimations()
            list.isVisible = false
        }
        updateControls()
        executor.execute {
            if (request != generation) return@execute
            val result = runCatching {
                val files = if (dir == null) store.query(group, "", sort, 0) else {
                    store.listDirectory(dir).sortedWith(compareByDescending<Entry> { it.directory }.thenByDescending {
                        when (sort) {
                            SortOrder.SIZE -> it.size
                            SortOrder.RECENT -> it.modified
                            SortOrder.NAME -> 0L
                        }
                    })
                }
                if (pkg == null) files else files.filter { SpaceFileStore.relatesToApp(it.relativePath, pkg) }
            }
            onMain {
                if (request != generation) return@onMain
                loading = false
                val smooth = sorting
                sorting = false
                list.isVisible = true
                if (result.isSuccess) {
                    entries = result.getOrThrow()
                    filter(animate = smooth)
                } else {
                    failed()
                    entries = emptyList()
                    filter()
                }
            }
        }
    }

    private fun filter(animate: Boolean = false) {
        val term = search.text.toString().trim()
        val next = if (term.isEmpty()) entries else entries.filter { it.relativePath.contains(term, true) }
        if (!loading && selected.isNotEmpty()) selected.retainAll(next.map { it.relativePath }.toSet())
        settleAnimations()
        val old = visible
        visible = next
        // Bound the cost of move detection for large, arbitrarily reordered folders.
        if (animate && maxOf(old.size, next.size) <= MAX_ANIMATED_ROWS && animationsEnabled()) {
            DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = old.size
                override fun getNewListSize() = next.size
                override fun areItemsTheSame(i: Int, j: Int) = old[i].relativePath == next[j].relativePath
                override fun areContentsTheSame(i: Int, j: Int): Boolean {
                    val a = old[i]
                    val b = next[j]
                    return a.directory == b.directory && a.size == b.size && a.modified == b.modified && a.mimeType == b.mimeType
                }
            }).dispatchUpdatesTo(rows)
        } else {
            rows.notifyDataSetChanged()
        }
        if (!animate) list.scrollToPosition(0)
        updateControls()
    }

    private fun settleAnimations() {
        if (::list.isInitialized) list.itemAnimator?.endAnimations()
    }

    private fun updateControls() {
        toolbar.subtitle = if (selecting) getString(R.string.space_files_selected, selected.size) else spaceName
        for (i in 0 until categories.childCount) {
            val label = categories.getChildAt(i) as TextView
            label.isSelected = directory == null && category.ordinal == i
            label.setTextColor(nxColor(if (label.isSelected) R.attr.nxTint else R.attr.nxSecondary))
            label.paint.isFakeBoldText = label.isSelected
        }
        findViewById<TextView>(R.id.files_folder).text = directory?.let { "/$it" } ?: getString(R.string.space_files_folders)
        findViewById<TextView>(R.id.files_sort).apply {
            text = resources.getStringArray(R.array.space_files_orders)[order.ordinal]
            isVisible = !selecting
            isEnabled = !busy
            alpha = if (busy) 0.4f else 1f
        }
        findViewById<View>(R.id.files_all).apply {
            isVisible = selecting
            isEnabled = !loading
        }
        findViewById<TextView>(R.id.files_select).setText(if (selecting) R.string.space_files_cancel else R.string.space_files_select)
        findViewById<View>(R.id.files_empty).isVisible = !loading && visible.isEmpty() && !busy
        findViewById<View>(R.id.files_loading).isVisible = busy || (loading && !sorting)
        for (id in listOf(R.id.files_import, R.id.files_export, R.id.files_share, R.id.files_delete)) {
            val action = findViewById<View>(id)
            action.isEnabled = !loading && !busy && pickerMode == Picker.NONE &&
                (id == R.id.files_import || selected.isNotEmpty())
            action.alpha = if (action.isEnabled) 1f else 0.4f
        }
    }

    private fun setSelection(active: Boolean) {
        if (!active && !selecting && selected.isEmpty()) return
        selecting = active
        if (!active) selected.clear()
        settleAnimations()
        rows.notifyDataSetChanged()
        updateControls()
    }

    private fun toggle(entry: Entry) {
        if (!selected.add(entry.relativePath)) selected.remove(entry.relativePath)
        if (selecting) {
            val index = visible.indexOfFirst { it.relativePath == entry.relativePath }
            if (index >= 0) rows.notifyItemChanged(index)
            updateControls()
        } else {
            setSelection(true)
        }
    }

    private fun displayName(uri: Uri): String {
        val column = OpenableColumns.DISPLAY_NAME
        return runCatching {
            contentResolver.query(uri, arrayOf(column), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(column)) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "file"
    }

    private fun export() {
        if (blocked() || exporting != null) return
        val path = selected.singleOrNull() ?: return toast(getString(R.string.space_files_single))
        val entry = visible.firstOrNull { it.relativePath == path } ?: return
        exporting = path
        pickerMode = Picker.EXPORT
        updateControls()
        try {
            createFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = entry.mimeType
                putExtra(Intent.EXTRA_TITLE, entry.name)
            })
        } catch (_: Exception) {
            exporting = null
            pickerMode = Picker.NONE
            updateControls()
            failed()
        }
    }

    private fun share() {
        if (blocked()) return
        if (selected.size > SpaceFileTransfer.MAX_SHARE) {
            return toast(getString(R.string.space_files_share_limit, SpaceFileTransfer.MAX_SHARE))
        }
        val paths = selected.toList()
        val mime = visible.filter { it.relativePath in selected }.map { it.mimeType }.distinct().singleOrNull() ?: "*/*"
        transfer({ SpaceFileTransfer.shareUris(this, userId, paths) }) { uris ->
            val send = Intent().apply {
                type = mime
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri(null, uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
                if (uris.size == 1) {
                    action = Intent.ACTION_SEND
                    putExtra(Intent.EXTRA_STREAM, uris.first())
                } else {
                    action = Intent.ACTION_SEND_MULTIPLE
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            startActivity(Intent.createChooser(send, getString(R.string.space_files_share)))
        }
    }

    private fun confirmDelete() {
        if (blocked()) return
        val paths = selected.toList()
        deleteDialog?.dismiss()
        deleteDialog = AlertDialog.Builder(this)
            .setMessage(getString(R.string.space_files_confirm, paths.size))
            .setNegativeButton(R.string.space_files_cancel, null)
            .setPositiveButton(R.string.space_files_delete) { _, _ -> batch(paths) { store.delete(it) } }
            .show()
    }

    private fun <T> batch(items: List<T>, importedTo: String? = null, perform: (T) -> Unit) {
        transfer({
            var success = 0
            for (item in items) {
                if (Thread.currentThread().isInterrupted) break
                if (runCatching { perform(item) }.isSuccess) success++
            }
            success
        }) { count ->
            toast(getString(R.string.space_files_result, count, items.size - count))
            if (importedTo != null && count > 0) {
                showSpace()
                order = SortOrder.RECENT
                navigate(importedTo)
            } else {
                setSelection(false)
                refresh()
            }
        }
    }

    private fun blocked() = busy || loading || pickerMode != Picker.NONE

    private fun <T> transfer(work: () -> T, done: (T) -> Unit) {
        if (busy) {
            // A picker result can arrive while another transfer is still running.
            pending.addLast { transfer(work, done) }
            return
        }
        busy = true
        updateControls()
        executor.execute {
            val result = runCatching(work)
            onMain {
                busy = false
                updateControls()
                attempt { done(result.getOrThrow()) }
                drainPending()
            }
        }
    }

    private fun drainPending() {
        while (!busy && pending.isNotEmpty()) {
            pending.removeFirst().invoke()
        }
    }

    private fun onMain(action: () -> Unit) {
        main.post { if (!isFinishing && !isDestroyed) action() }
    }

    private fun attempt(action: () -> Unit) {
        try { action() } catch (_: Exception) { failed() }
    }

    private fun failed() = toast(getString(R.string.space_files_failed))
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("dir", directory)
        outState.putInt("category", category.ordinal)
        outState.putInt("sort", order.ordinal)
        outState.putString("export", exporting)
        outState.putInt("picker", pickerMode.ordinal)
        outState.putString("appPackage", appPackage)
        if (selected.size <= 200 && selected.sumOf { it.length } <= 32000) {
            outState.putBoolean("selecting", selecting)
            outState.putStringArrayList("selected", ArrayList(selected))
        }
    }

    override fun onDestroy() {
        deleteDialog?.dismiss()
        deleteDialog = null
        pending.clear()
        settleAnimations()
        executor.shutdownNow()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private class FileRow(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.files_name)
        val meta: TextView = view.findViewById(R.id.files_meta)
        val icon: ImageView = view.findViewById(R.id.files_icon)
        val checked: CheckBox = view.findViewById(R.id.files_checked)
    }

    private inner class FileAdapter : RecyclerView.Adapter<FileRow>() {
        private val dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        override fun getItemCount() = visible.size
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            FileRow(layoutInflater.inflate(R.layout.item_space_file, parent, false))

        override fun onBindViewHolder(holder: FileRow, position: Int) {
            val entry = visible[position]
            holder.name.text = entry.name
            holder.meta.text = buildString {
                if (!entry.directory) append(Formatter.formatFileSize(this@SpaceFilesActivity, entry.size)).append(" · ")
                append(dates.format(Date(entry.modified)))
                if (directory == null && '/' in entry.relativePath) append("\n").append(entry.relativePath.substringBeforeLast('/'))
            }
            holder.icon.setImageResource(when {
                entry.directory -> R.drawable.nx_folder
                entry.mimeType.startsWith("image/") -> R.drawable.nx_image
                entry.mimeType.startsWith("video/") -> R.drawable.nx_cam
                entry.mimeType.startsWith("audio/") -> R.drawable.nx_mic
                entry.name.endsWith(".apk", true) -> R.drawable.nx_grid
                entry.mimeType.startsWith("text/") || entry.mimeType == "application/pdf" -> R.drawable.nx_copy
                else -> R.drawable.nx_box
            })
            holder.checked.isVisible = selecting && !entry.directory
            holder.checked.isChecked = entry.relativePath in selected
            holder.itemView.setOnClickListener {
                if (isNativeStyle) it.nxTick()
                when {
                    entry.directory -> navigate(entry.relativePath)
                    selecting -> toggle(entry)
                    else -> attempt { SpaceFilePreviewActivity.start(this@SpaceFilesActivity, userId, entry.relativePath) }
                }
            }
            holder.itemView.setOnLongClickListener {
                if (entry.directory) return@setOnLongClickListener false
                if (isNativeStyle) it.nxTick()
                toggle(entry)
                true
            }
        }
    }
}
