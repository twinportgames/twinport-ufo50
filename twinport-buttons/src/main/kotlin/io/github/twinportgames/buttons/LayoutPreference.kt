package io.github.twinportgames.buttons

import android.content.Context
import android.content.SharedPreferences

/** Persists the Button layout setting (Auto / Xbox / Nintendo). Default AUTO. */
class LayoutPreference(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("twinport_buttons", Context.MODE_PRIVATE))

    var setting: LayoutSetting
        get() = prefs.getString(KEY, null)?.let { n -> LayoutSetting.values().firstOrNull { it.name == n } } ?: LayoutSetting.AUTO
        set(v) { prefs.edit().putString(KEY, v.name).apply() }

    private companion object { const val KEY = "layout_setting" }
}
