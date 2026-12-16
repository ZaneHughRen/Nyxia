package dev.nyxia.app.view.setting

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceViewHolder
import dev.nyxia.app.R

/**
 * Settings group rendered as one rounded card (R.drawable.nx_group, no
 * padding). Child rows get a thin divider except the last visible one.
 */
class SettingCategory(
    context: android.content.Context,
    attrs: android.util.AttributeSet?
) : PreferenceCategory(context, attrs) {

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val view = holder.itemView
        if (view is ViewGroup) {
            view.clipToOutline = true
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = context.resources.displayMetrics.density * 19f
                setColor(context.getColor(R.color.surface))
            }
        }
        var lastVisible = -1
        for (i in 0 until preferenceCount) {
            if (getPreference(i).isVisible) lastVisible = i
        }
        for (i in 0 until preferenceCount) {
            val child = getPreference(i) as? SettingPreference ?: continue
            val isLast = i == lastVisible
            child.onBound = { rowHolder ->
                rowHolder.itemView.findViewById<View>(R.id.setting_divider)?.visibility =
                    if (isLast) View.GONE else View.VISIBLE
            }
        }
    }
}
