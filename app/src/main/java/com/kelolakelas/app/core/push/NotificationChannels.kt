package com.kelolakelas.app.core.push

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationChannels {
    const val CHANNEL_CHAT = "kelolakelas_chat"
    const val CHANNEL_UPDATES = "kelolakelas_updates"

    fun ensureCreated(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val chat = NotificationChannel(
            CHANNEL_CHAT,
            "Pesan & Chat",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Notifikasi pesan masuk dan pembaruan percakapan KelolaKelas"
        }
        val updates = NotificationChannel(
            CHANNEL_UPDATES,
            "Tagihan & Jadwal",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifikasi status pendaftaran, tagihan, dan jadwal kelas"
        }
        manager.createNotificationChannel(chat)
        manager.createNotificationChannel(updates)
    }
}
