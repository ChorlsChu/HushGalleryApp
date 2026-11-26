package com.nomedia.gallery.data

import android.content.Context
import android.content.SharedPreferences

class Settings(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("nomedia_settings", Context.MODE_PRIVATE)

    var sortField: SortField
        get() = prefs.getString(KEY_SORT_FIELD, null)
            ?.let { name -> SortField.entries.firstOrNull { it.name == name } }
            ?: SortField.DATE_MODIFIED
        set(value) = prefs.edit().putString(KEY_SORT_FIELD, value.name).apply()

    var sortAscending: Boolean
        get() = prefs.getBoolean(KEY_SORT_ASCENDING, false)
        set(value) = prefs.edit().putBoolean(KEY_SORT_ASCENDING, value).apply()

    private companion object {
        const val KEY_SORT_FIELD = "sort_field"
        const val KEY_SORT_ASCENDING = "sort_ascending"
    }
}
