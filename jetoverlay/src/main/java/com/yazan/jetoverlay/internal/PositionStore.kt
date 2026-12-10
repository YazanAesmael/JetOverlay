package com.yazan.jetoverlay.internal

import android.content.Context
import android.content.SharedPreferences

/** A remembered overlay position, with the window area it was saved in, so it can be mapped to another screen. */
internal data class SavedPosition(val position: PixelPosition, val area: PixelArea) {

    fun encode(): String = listOf(position.x, position.y, area.left, area.top, area.right, area.bottom).joinToString(",")

    companion object {
        /** Reads [encode]'s format; anything else (an older format, a damaged file) is null. */
        fun decode(value: String?): SavedPosition? {
            val numbers = value?.split(",")?.map { it.trim().toIntOrNull() ?: return null } ?: return null
            if (numbers.size != 6) return null
            val area = PixelArea(numbers[2], numbers[3], numbers[4], numbers[5])
            if (area.right < area.left || area.bottom < area.top) return null
            return SavedPosition(PixelPosition(numbers[0], numbers[1]), area)
        }
    }
}

/** Overlay positions saved on the device, keyed by overlay id (see OverlayPositionConfig.rememberPositions). */
internal class PositionStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(id: String): SavedPosition? = SavedPosition.decode(prefs.getString(id, null))

    fun save(id: String, saved: SavedPosition) {
        prefs.edit().putString(id, saved.encode()).apply()
    }

    /** Forgets [id]'s position, or every position when [id] is null. */
    fun clear(id: String?) {
        prefs.edit().apply { if (id == null) clear() else remove(id) }.apply()
    }

    private companion object {
        const val PREFS_NAME = "com.yazan.jetoverlay.positions"
    }
}
