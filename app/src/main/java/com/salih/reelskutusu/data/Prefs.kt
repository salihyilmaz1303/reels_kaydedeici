package com.salih.reelskutusu.data

import android.content.Context

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("reels", Context.MODE_PRIVATE)

    /** Bildirimi gönderilmiş en son kaydın zamanı. */
    fun lastNotified(ctx: Context): Long = sp(ctx).getLong("lastNotified", 0L)
    fun setLastNotified(ctx: Context, v: Long) {
        if (v > lastNotified(ctx)) sp(ctx).edit().putLong("lastNotified", v).apply()
    }

    /** Uygulamanın en son açık olduğu an; bundan sonra arkadaşın eklediği kayıtlar "Yeni" görünür. */
    fun lastSeen(ctx: Context): Long = sp(ctx).getLong("lastSeen", 0L)
    fun setLastSeen(ctx: Context, v: Long) = sp(ctx).edit().putLong("lastSeen", v).apply()
}
