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

    /**
     * Smallest width an album card may take, so the grids fit more or fewer albums per row.
     * A smaller number means bigger cards.
     */
    var albumGridDp: Int
        get() = prefs.getInt(KEY_ALBUM_GRID_DP, DEFAULT_ALBUM_GRID_DP)
            .coerceIn(MIN_ALBUM_GRID_DP, MAX_ALBUM_GRID_DP)
        set(value) = prefs.edit()
            .putInt(KEY_ALBUM_GRID_DP, value.coerceIn(MIN_ALBUM_GRID_DP, MAX_ALBUM_GRID_DP))
            .apply()

    companion object {
        /** Two big cards per row on a phone. */
        const val MIN_ALBUM_GRID_DP = 96
        /** One card per row on a phone, a comfortable grid on a tablet. */
        const val MAX_ALBUM_GRID_DP = 280
        const val DEFAULT_ALBUM_GRID_DP = 160

        private const val KEY_SORT_FIELD = "sort_field"
        private const val KEY_SORT_ASCENDING = "sort_ascending"
        private const val KEY_ALBUM_GRID_DP = "album_grid_dp"
    }
}
