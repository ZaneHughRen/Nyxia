package dev.nyxia.app.view.setting

import android.content.Context
import android.util.AttributeSet
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceViewHolder
import dev.nyxia.app.view.base.nativeStyle
import dev.nyxia.app.R

class SettingCategory(context: Context, attrs: AttributeSet) : PreferenceCategory(context, attrs) {
    init {
        layoutResource = R.layout.setting_category
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        if (context.nativeStyle) {
            val title = holder.itemView as android.widget.TextView
            val inset = context.resources.getDimensionPixelSize(R.dimen.native_inset)
            title.setPaddingRelative(inset, title.paddingTop, inset, title.paddingBottom)
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, context.resources.getDimension(R.dimen.native_note_size))
        }
    }
}
