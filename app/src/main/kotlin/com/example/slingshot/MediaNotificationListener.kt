package com.example.slingshot

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.content.Intent

class MediaNotificationListener : NotificationListenerService() {

    companion object {
        const val ACTION_UPDATE =
            "com.example.slingshot.NOTIFICATIONS_UPDATED"

        @Volatile
        var instance: MediaNotificationListener? = null
            private set
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        notifyUpdate()
    }

    override fun onListenerDisconnected() {
        instance = null
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(
        sbn: StatusBarNotification?
    ) {
        notifyUpdate()
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification?
    ) {
        notifyUpdate()
    }

    fun notifyUpdate() {
        sendBroadcast(
            Intent(ACTION_UPDATE).setPackage(packageName)
        )
    }

    fun getRecentNotifications(): List<StatusBarNotification> {
        return try {
            activeNotifications
                ?.filter { it.packageName != packageName }
                ?.sortedByDescending { it.postTime }
                ?.take(12)
                ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }
}