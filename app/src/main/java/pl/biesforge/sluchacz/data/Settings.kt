package pl.biesforge.sluchacz.data

import android.content.Context

object Settings {
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Maksymalny rozmiar cache w MB (zmiana działa po ponownym uruchomieniu aplikacji). */
    fun cacheSizeMb(ctx: Context): Long = prefs(ctx).getLong("cacheMb", 4096)
    fun setCacheSizeMb(ctx: Context, mb: Long) = prefs(ctx).edit().putLong("cacheMb", mb.coerceAtLeast(100)).apply()

    fun speed(ctx: Context): Float = prefs(ctx).getFloat("speed", 1.0f)
    fun setSpeed(ctx: Context, s: Float) = prefs(ctx).edit().putFloat("speed", s).apply()
}
