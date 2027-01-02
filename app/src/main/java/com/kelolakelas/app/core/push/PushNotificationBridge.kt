package com.kelolakelas.app.core.push

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.ui.MainActivity

/**
 * Build-safe FCM bridge that activates without requiring `google-services.json` at compile time.
 * Once Firebase is configured, forward `FirebaseMessagingService.onNewToken` and `onMessageReceived`
 * to these methods.
 */
object PushNotificationBridge {
    @Volatile
    private var sessionManager: SessionManager? = null

    fun attach(manager: SessionManager) {
        sessionManager = manager
    }

    suspend fun onNewFcmToken(token: String) {
        val manager = sessionManager ?: return
        manager.pushManager.onNewToken(token, isAuthenticated = manager.isAuthenticated())
    }

    fun onNotificationTapped(data: Map<String, String>): Boolean {
        val manager = sessionManager ?: return false
        val target = ChatController.routeFromPushPayload(data) ?: return false
        manager.handlePushTarget(target)
        return true
    }

    fun postLocalNotification(
        context: Context,
        title: String,
        body: String,
        data: Map<String, String>,
        notificationId: Int = (System.currentTimeMillis() and 0x7fffffff).toInt(),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        NotificationChannels.ensureCreated(context)
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            data.forEach { (key, value) -> putExtra(key, value) }
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(context, notificationId, launchIntent, pendingFlags)
        val channelId = if (data.containsKey("conversation_id")) {
            NotificationChannels.CHANNEL_CHAT
        } else {
            NotificationChannels.CHANNEL_UPDATES
        }
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        }
    }
}
