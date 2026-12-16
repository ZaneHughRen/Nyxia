package dev.nyxia.app.view.setting

import android.content.Context
import android.text.TextUtils
import android.util.AttributeSet
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import dev.nyxia.app.R

/**
 * One row of a rounded settings group (R.layout.setting_preference).
 * Switch rows attach a [NyxiaSwitch] into the row's widget frame and call
 * [onSwitchClick] on tap; normal rows keep the Preference click behavior.
 */
class SettingPreference @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : Preference(context, attrs) {

    var iconRes: Int = 0
    var showArrow: Boolean = true
    var isSwitchRow: Boolean = false
    var switchChecked: Boolean = false
        private set
    var onSwitchClick: (() -> Unit)? = null
    /** Optional decoration applied right after a row is bound (group dividers). */
    var onBound: ((PreferenceViewHolder) -> Unit)? = null

    private var boundSwitch: NyxiaSwitch? = null

    init {
        if (attrs != null) {
            val a = context.obtainStyledAttributes(attrs, R.styleable.SettingPreference)
            try {
                iconRes = a.getResourceId(R.styleable.SettingPreference_setting_icon, 0)
                showArrow = a.getBoolean(R.styleable.SettingPreference_setting_arrow, true)
                isSwitchRow = a.getBoolean(R.styleable.SettingPreference_setting_switch, false)
            } finally {
                a.recycle()
            }
        }
        layoutResource = R.layout.setting_preference
    }

    /** Turns the row into a switch row at runtime (keep the switch state). */
    fun makeSwitchRow() {
        if (isSwitchRow) return
        isSwitchRow = true
        notifyChanged()
    }

    fun setSwitchChecked(checked: Boolean, animate: Boolean = true) {
        switchChecked = checked
        boundSwitch?.setChecked(checked, animate)
    }

    fun applyIconRes(res: Int) {
        iconRes = res
        notifyChanged()
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val itemView = holder.itemView
        itemView.findViewById<ImageView>(R.id.setting_icon)?.let {
            if (iconRes != 0) {
                it.setImageResource(iconRes)
                it.visibility = View.VISIBLE
            } else {
                it.visibility = View.GONE
            }
        }
        itemView.findViewById<ImageView>(R.id.setting_arrow)?.visibility =
            if (showArrow && !isSwitchRow) View.VISIBLE else View.GONE
        itemView.findViewById<TextView?>(android.R.id.title)?.visibility =
            if (TextUtils.isEmpty(title)) View.GONE else View.VISIBLE
        itemView.findViewById<TextView?>(android.R.id.summary)?.visibility =
            if (TextUtils.isEmpty(summary)) View.GONE else View.VISIBLE

        val frame = itemView.findViewById<FrameLayout>(android.R.id.widget_frame)
        if (isSwitchRow && frame != null) {
            val sw = (frame.getChildAt(0) as? NyxiaSwitch) ?: NyxiaSwitch(context).also {
                frame.removeAllViews()
                frame.addView(it)
            }
            boundSwitch = sw
            sw.setChecked(switchChecked, false)
            sw.isEnabled = isEnabled
            sw.alpha = if (isEnabled) 1f else 0.45f
        } else {
            boundSwitch = null
            frame?.removeAllViews()
        }
        onBound?.invoke(holder)
    }

    override fun onClick() {
        if (isSwitchRow) onSwitchClick?.invoke() else super.onClick()
    }
}
