package dev.nyxia.app.view.setting

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import androidx.core.content.ContextCompat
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
        val radius = 19f * context.resources.displayMetrics.density
        val top = if (group.getPreference(0) === this) radius else 0f
        val bottom = if (group.getPreference(group.preferenceCount - 1) === this) radius else 0f
        row.findViewById<View>(R.id.setting_divider).isVisible = bottom == 0f
        val card = GradientDrawable().apply {
            cornerRadii = floatArrayOf(top, top, top, top, bottom, bottom, bottom, bottom)
            setColor(context.nxColor(R.attr.nxSurface))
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
