package dev.nyxia.app.view.spoof

import android.text.TextUtils
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import dev.nyxia.app.R
import dev.nyxia.app.view.base.nxColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore

object ExcludedAppsDialog {
    fun show(activity: AppCompatActivity, userId: Int, selected: Set<String>, onConfirm: (Set<String>) -> Unit) {
        val chosen = selected.toMutableSet()
        val metrics = activity.resources.displayMetrics
        val ink = activity.nxColor(R.attr.nxInk)
        val secondary = activity.nxColor(R.attr.nxSecondary)
        val search = AppCompatEditText(activity).apply {
            setHint(R.string.spoof_exclusions_search_hint)
            setSingleLine()
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(0)
            setTextColor(ink)
            setHintTextColor(secondary)
        }
        val searchBox = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val side = (14 * metrics.density).toInt()
            setPadding(side, 0, side, 0)
            setBackgroundResource(R.drawable.detail_field_bg)
            addView(search, LinearLayout.LayoutParams(0, (48 * metrics.density).toInt(), 1f))
        }
        val status = TextView(activity).apply {
            setTextColor(secondary)
            textSize = 13f
            setPadding(0, (8 * metrics.density).toInt(), 0, 0)
            text = activity.getString(R.string.spoof_exclusions_selected_count, chosen.size)
        }
        val list = ListView(activity).apply { choiceMode = ListView.CHOICE_MODE_MULTIPLE }
        val textColor = ink
        val adapter = object : ArrayAdapter<String>(activity, android.R.layout.simple_list_item_multiple_choice) {
            override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
                val view = super.getView(position, convertView, parent)
                (view as? TextView)?.let {
                    it.setTextColor(textColor)
                    it.maxLines = 3
                    it.ellipsize = TextUtils.TruncateAt.END
                }
                return view
            }
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val margin = (20 * metrics.density).toInt()
            setPadding(margin, 0, margin, 0)
            addView(searchBox)
            addView(status)
            addView(list, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                minOf((360 * metrics.density).toInt(), metrics.heightPixels / 2)))
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.spoof_exclusions_title)
            .setView(content)
            .setNegativeButton(R.string.spoof_exclusions_cancel, null)
            .setPositiveButton(R.string.spoof_exclusions_confirm) { _, _ -> onConfirm(chosen.toSet()) }
            .show()
        val job = activity.lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                val pm = BlackBoxCore.getPackageManager()
                val installed = try {
                    BlackBoxCore.get().getInstalledApplications(0, userId)
                } catch (_: Exception) {
                    return@withContext null
                }
                installed?.associate { info ->
                    val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(info.packageName)
                    info.packageName to "$label\n${info.packageName}"
                }?.toList()?.sortedBy { it.second }
            } ?: run {
                status.setText(R.string.device_spoofing_load_failed)
                return@launch
            }
            // Keep stale exclusions visible so they can be removed after uninstall.
            val entries = apps + (selected - apps.map { it.first }.toSet()).map { it to it }
            fun updateCount() {
                status.text = activity.getString(R.string.spoof_exclusions_selected_count, chosen.size)
            }
            fun render() {
                val query = search.text.toString().trim()
                val matches = entries.filter { it.second.contains(query, ignoreCase = true) }
                list.clearChoices()
                adapter.clear()
                adapter.addAll(matches.map { it.second })
                list.adapter = adapter
                matches.forEachIndexed { i, item -> list.setItemChecked(i, item.first in chosen) }
                list.setOnItemClickListener { _, _, i, _ ->
                    val pkg = matches[i].first
                    if (list.isItemChecked(i)) chosen.add(pkg) else chosen.remove(pkg)
                    updateCount()
                }
                when {
                    entries.isEmpty() -> status.setText(R.string.spoof_exclusions_empty)
                    matches.isEmpty() -> status.setText(R.string.spoof_exclusions_no_match)
                    else -> updateCount()
                }
            }
            search.doAfterTextChanged { render() }
            render()
        }
        var destroying = false
        val destroyObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) {
                destroying = true
                if (dialog.isShowing) dialog.dismiss()
            }
        }
        activity.lifecycle.addObserver(destroyObserver)
        dialog.setOnDismissListener {
            if (!destroying) activity.lifecycle.removeObserver(destroyObserver)
            job.cancel()
        }
    }
}
