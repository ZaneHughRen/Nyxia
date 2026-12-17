package dev.nyxia.app.view.setting

import android.content.Context
import android.util.AttributeSet
import androidx.preference.PreferenceCategory
import dev.nyxia.app.R

class SettingCategory(context: Context, attrs: AttributeSet) : PreferenceCategory(context, attrs) {
    init {
        layoutResource = R.layout.setting_category
    }
}
