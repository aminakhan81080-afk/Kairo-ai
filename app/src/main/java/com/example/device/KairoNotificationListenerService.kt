package com.example.device

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class NotificationDigestEntry(
    val key: String,
    val appPackage: String,
    val title: String,
    val text: String,
    val timestampMs: Long
)

/**
 * Opt-in, local-only Notification Listener for Kairo's Notification Digest.
 * Keeps only the most recent 15 notification headers in volatile memory while
 * the user has enabled Notification Access in Android Settings.
 * Never uploads notifications automatically.
 */
class KairoNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _connected.value = true
        refreshActive()
    }

    override fun onListenerDisconnected() {
        _connected.value = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        if (sbn.packageName == packageName) return

        val entry = NotificationDigestEntry(
            key = sbn.key,
            appPackage = sbn.packageName.orEmpty(),
            title = title.ifBlank { sbn.packageName.orEmpty().substringAfterLast('.') },
            text = body.take(180),
            timestampMs = sbn.postTime
        )
        _recent.value = (listOf(entry) + _recent.value.filterNot { it.key == entry.key }).take(15)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn == null) return
        _recent.value = _recent.value.filterNot { it.key == sbn.key }
    }

    private fun refreshActive() {
        runCatching {
            val active = activeNotifications.orEmpty()
                .filter { it.packageName != packageName }
                .mapNotNull { sbn ->
                    val extras = sbn.notification?.extras ?: return@mapNotNull null
                    val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                    val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                    if (title.isBlank() && body.isBlank()) null
                    else NotificationDigestEntry(
                        key = sbn.key,
                        appPackage = sbn.packageName.orEmpty(),
                        title = title.ifBlank { sbn.packageName.orEmpty().substringAfterLast('.') },
                        text = body.take(180),
                        timestampMs = sbn.postTime
                    )
                }
                .sortedByDescending { it.timestampMs }
                .take(15)
            _recent.value = active
        }
    }

    companion object {
        private val _connected = MutableStateFlow(false)
        val connected: StateFlow<Boolean> = _connected.asStateFlow()

        private val _recent = MutableStateFlow<List<NotificationDigestEntry>>(emptyList())
        val recent: StateFlow<List<NotificationDigestEntry>> = _recent.asStateFlow()

        fun clearDigest() {
            _recent.value = emptyList()
        }
    }
}
