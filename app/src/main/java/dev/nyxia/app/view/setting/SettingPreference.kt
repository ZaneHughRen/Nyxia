package dev.nyxia.app.view.setting

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import android.util.TypedValue
import dev.nyxia.app.view.base.nativeStyle
import dev.nyxia.app.view.base.nativeRowBackground
import androidx.core.graphics.ColorUtils
import dev.nyxia.app.view.base.nxColor
import dev.nyxia.app.view.base.nxTick
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import dev.nyxia.app.R

class SettingPreference(context: Context, attrs: AttributeSet) : Preference(context, attrs) {
    private val iconRes: Int
    private val isSwitchRow: Boolean
    var switchChecked = false
        private set
    var onSwitchClick: (() -> Unit)? = null
    private var boundView: View? = null

    init {
        val a = context.obtainStyledAttributes(attrs, R.styleable.SettingPreference)
        iconRes = a.getResourceId(R.styleable.SettingPreference_setting_icon, 0)
        isSwitchRow = a.getBoolean(R.styleable.SettingPreference_setting_switch, false)
        a.recycle()
        layoutResource = R.layout.setting_preference
    }

    fun updateChecked(checked: Boolean) {
        if (switchChecked == checked) return
        switchChecked = checked
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val row = holder.itemView
        boundView = row
        row.findViewById<ImageView>(R.id.setting_icon).setImageResource(iconRes)
        row.findViewById<View>(R.id.setting_arrow).isVisible = !isSwitchRow
        row.findViewById<NyxiaSwitch>(R.id.setting_switch).apply {
            isVisible = isSwitchRow
            if (isSwitchRow) bind(key, switchChecked)
        }
        row.findViewById<View>(R.id.setting_row).alpha = if (isEnabled) 1f else 0.55f
        val group = requireNotNull(parent)
        val res = context.resources
        val native = context.nativeStyle
        if (native) {
            val inner = row.findViewById<View>(R.id.setting_row)
            val side = res.getDimensionPixelSize(R.dimen.native_inset)
            inner.setPaddingRelative(side, inner.paddingTop, side, inner.paddingBottom)
            inner.minimumHeight = res.getDimensionPixelSize(if (summary.isNullOrBlank()) R.dimen.native_row else R.dimen.native_two_line)
            val column = res.getDimensionPixelSize(R.dimen.native_icon_column)
            val pad = (column - res.getDimensionPixelSize(R.dimen.native_glyph)) / 2
            row.findViewById<ImageView>(R.id.setting_icon).apply {
                background = null
                layoutParams = layoutParams.apply { width = column; height = column }
                setPadding(pad, pad, pad, pad)
                imageTintList = ColorStateList.valueOf(context.nxColor(R.attr.nxSecondary))
            }
            row.findViewById<TextView>(android.R.id.title).setTextSize(TypedValue.COMPLEX_UNIT_PX, res.getDimension(R.dimen.native_title_size))
            row.findViewById<TextView>(android.R.id.summary).setTextSize(TypedValue.COMPLEX_UNIT_PX, res.getDimension(R.dimen.native_note_size))
            row.findViewById<View>(R.id.setting_divider).apply {
                setBackgroundColor(context.nxColor(R.attr.nxHairline))
                layoutParams = (layoutParams as android.view.ViewGroup.MarginLayoutParams).apply {
                    marginStart = res.getDimensionPixelSize(R.dimen.native_label_inset)
                    marginEnd = 0
                }
            }
        }
        val first = group.getPreference(0) === this
        val last = group.getPreference(group.preferenceCount - 1) === this
        row.findViewById<View>(R.id.setting_divider).isVisible = !last
        if (native) {
            row.background = row.nativeRowBackground(first, last)
            row.setPadding(0, 0, 0, 0)
            return
        }
        val radius = 19f * res.displayMetrics.density
        val top = if (first) radius else 0f
        val bottom = if (last) radius else 0f
        val card = GradientDrawable().apply {
            cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            setColor(context.nxColor(R.attr.nxGlass))
        }
        val ripple = ColorUtils.setAlphaComponent(context.nxColor(R.attr.nxTint), 0x24)
        row.background = RippleDrawable(ColorStateList.valueOf(ripple), card, null)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfoCompat) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (isSwitchRow) {
            info.className = android.widget.Switch::class.java.name
            info.isCheckable = true
            info.isChecked = switchChecked
            info.stateDescription = context.getString(
                if (switchChecked) R.string.setting_switch_on else R.string.setting_switch_off
            )
        }
    }

    override fun onClick() {
        boundView?.nxTick()
        if (isSwitchRow) onSwitchClick?.invoke() else super.onClick()
    }
}
