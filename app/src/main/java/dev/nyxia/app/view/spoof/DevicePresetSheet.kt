package dev.nyxia.app.view.spoof

import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.core.os.bundleOf
import androidx.core.view.doOnLayout
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dev.nyxia.app.R
import dev.nyxia.app.databinding.DialogDevicePresetsBinding
import dev.nyxia.app.databinding.ItemDevicePresetBinding
import dev.nyxia.app.view.base.SmoothCardDrawable
import dev.nyxia.app.view.base.animationsEnabled
import dev.nyxia.app.view.base.nativeStyle
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nxTick

class DevicePresetSheet : BottomSheetDialogFragment() {
    private var maker: String? = null
    private var makerScroll = 0

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("maker", maker)
        outState.putInt("makerScroll", makerScroll)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx, R.style.ThemeOverlay_Nyxia_GridSheet)
        val sheet = DialogDevicePresetsBinding.inflate(requireActivity().layoutInflater)
        val density = resources.displayMetrics.density
        val gap = (10 * density).toInt()
        val native = ctx.nativeStyle
        val accent = ctx.nxColor(R.attr.nxTint)
        val surface = ctx.nxColor(R.attr.nxSurface)
        sheet.root.background = SmoothCardDrawable(surface, 28 * density, true)
        dialog.setContentView(sheet.root)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.presetClose.setOnClickListener { view ->
            if (native) view.nxTick()
            dismiss()
        }

        val groups = DeviceSpoofingActivity.presets.groupBy { it.manufacturer.lowercase() }
        val active = DeviceSpoofingActivity.presets.firstOrNull {
            it.manufacturer.equals(requireArguments().getString("manufacturer"), true) &&
                it.model.equals(requireArguments().getString("model"), true)
        }
        maker = savedInstanceState?.getString("maker")
        makerScroll = savedInstanceState?.getInt("makerScroll") ?: 0
        val rows = sheet.presetRows
        val scroll = sheet.presetScroll
        val columns = if (resources.configuration.screenWidthDp / resources.configuration.fontScale < 350) 1 else 2

        fun addRow(parent: LinearLayout, title: String, detail: String, selected: Boolean, onTap: () -> Unit): View {
            val row = ItemDevicePresetBinding.inflate(requireActivity().layoutInflater, parent, false)
            row.presetName.text = title
            row.presetDetail.text = detail
            if (native) {
                row.root.setBackgroundResource(R.drawable.native_panel)
                row.presetDetail.textSize = 15f
                row.presetDetail.fontFeatureSettings = "tnum"
            }
            if (maker != null) {
                if (!native) row.presetDetail.typeface = Typeface.MONOSPACE
                row.presetIndicator.visibility = if (selected) View.VISIBLE else View.INVISIBLE
                row.presetIndicator.setImageResource(R.drawable.nx_check)
            }
            if (selected) {
                row.root.isSelected = true
                row.presetName.setTextColor(accent)
                row.presetIndicator.imageTintList = ColorStateList.valueOf(accent)
            }
            row.root.setOnClickListener { view ->
                if (native) view.nxTick()
                onTap()
            }
            parent.addView(row.root, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (parent.childCount > 0) marginStart = gap
            })
            return row.root
        }

        fun addLine(): LinearLayout = LinearLayout(ctx).also { line ->
            line.isBaselineAligned = false
            rows.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT).apply { if (rows.childCount > 0) topMargin = gap })
        }

        fun render(key: String?, animate: Boolean) {
            maker = key
            rows.removeAllViews()
            sheet.presetBack.visibility = if (key == null) View.INVISIBLE else View.VISIBLE
            sheet.presetTitle.text = if (key == null) getString(R.string.preset_choose_maker) else makerName(key)
            var selectedLine: View? = null
            if (key == null) {
                groups.keys.chunked(columns).forEach { keys ->
                    val line = addLine()
                    keys.forEach { brand ->
                        val models = groups.getValue(brand)
                        val count = resources.getQuantityString(R.plurals.preset_models, models.size, models.size)
                        addRow(line, makerName(brand), count, active in models) {
                            makerScroll = scroll.scrollY
                            render(brand, true)
                        }
                    }
                }
            } else {
                groups.getValue(key).forEach { preset ->
                    val line = addLine()
                    if (preset == active) selectedLine = line
                    addRow(line, preset.label, preset.model, preset == active) {
                        parentFragmentManager.setFragmentResult(RESULT, bundleOf("model" to preset.model))
                        dismiss()
                    }
                }
            }
            scroll.doOnLayout {
                if (maker != key) return@doOnLayout
                val y = if (key == null) makerScroll else selectedLine?.let { (it.top + it.bottom - scroll.height) / 2 } ?: 0
                scroll.scrollTo(0, y.coerceAtLeast(0))
            }
            if (animate && ctx.animationsEnabled()) {
                rows.animate().cancel()
                rows.alpha = 0.4f
                val forward = (key != null) != (rows.layoutDirection == View.LAYOUT_DIRECTION_RTL)
                rows.translationX = (if (forward) 22f else -22f) * density
                rows.animate().translationX(0f).alpha(1f).setDuration(210)
                    .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f)).start()
            }
        }

        dialog.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (maker == null) dismiss() else render(null, true)
            }
        })
        sheet.presetBack.setOnClickListener { view ->
            if (native) view.nxTick()
            render(null, true)
        }
        render(maker, false)
        return dialog
    }

    private fun makerName(key: String) = when (key) {
        "xiaomi" -> getString(R.string.preset_xiaomi)
        "huawei" -> getString(R.string.preset_huawei)
        "honor" -> getString(R.string.preset_honor)
        "oneplus" -> getString(R.string.preset_oneplus)
        "samsung" -> getString(R.string.preset_samsung)
        "vivo" -> "vivo · iQOO"
        "oppo" -> "OPPO"
        "google" -> "Google"
        else -> key
    }

    companion object {
        const val RESULT = "devicePreset"
    }
}
