package dev.nyxia.app.view.spoof

import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import dev.nyxia.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore

object ExcludedAppsDialog {
    fun show(activity: AppCompatActivity, userId: Int, selected: Set<String>, onConfirm: (Set<String>) -> Unit) {
        val chosen = selected.toMutableSet()
        val search = AppCompatEditText(activity).apply {
            setHint(R.string.spoof_exclusions_search_hint)
            setSingleLine()
        }
        val status = TextView(activity)
        val list = ListView(activity).apply { choiceMode = ListView.CHOICE_MODE_MULTIPLE }
        val metrics = activity.resources.displayMetrics
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val margin = (20 * metrics.density).toInt()
            setPadding(margin, 0, margin, 0)
            addView(search)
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
                list.adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_multiple_choice,
                    matches.map { it.second })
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
        dialog.setOnDismissListener { job.cancel() }
    }
}
