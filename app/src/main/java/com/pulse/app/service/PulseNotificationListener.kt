package com.pulse.app.service

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.pulse.app.PulseApp
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Android calls onNotificationPosted for EVERY app's notifications once the user grants
 * "Notification access". We do almost nothing here: hand the text to CaptureRepository,
 * which applies the allow-list and privacy filter before anything is stored.
 */
class PulseNotificationListener : NotificationListenerService() {

    // One bad message must never stop reading. The log names the error only, never the message.
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> Log.w("Memora", "Capture failed: ${e.javaClass.simpleName}") },
    )
    private val seen = SeenMessages()
    private val prefs by lazy { getSharedPreferences("listener", MODE_PRIVATE) }

    override fun onNotificationPosted(sbn: StatusBarNotification) = read(sbn)

    /** Android can stop this service to save battery. Whatever is still in the tray gets read on the way back. */
    override fun onListenerConnected() {
        val since = prefs.getLong(LAST_READ, 0) - MARGIN_MS
        runCatching { activeNotifications }.getOrNull().orEmpty()
            .filter { it.postTime > since }
            .sortedBy { it.postTime }
            .forEach(::read)
    }

    override fun onListenerDisconnected() {
        runCatching { requestRebind(ComponentName(this, PulseNotificationListener::class.java)) }
    }

    private fun read(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val n = sbn.notification
        if (n.flags and IGNORED_FLAGS != 0 || n.category in IGNORED_CATEGORIES) return
        // A summary repeats the messages under it, but some apps post a summary and nothing else.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0 && hasChildren(sbn)) return

        val lastRead = prefs.getLong(LAST_READ, 0)
        if (sbn.postTime > lastRead) prefs.edit().putLong(LAST_READ, sbn.postTime).apply()

        val messages = NotificationReader.read(n, sbn.postTime)
        val newest = messages.maxOf { it.at }
        val repo = (application as PulseApp).graph.captureRepository
        messages
            // A stack repeats older messages. The newest always counts, since an SMS can arrive long after it was sent.
            .filter { (it.at > lastRead - MARGIN_MS || it.at == newest) && seen.firstTime(sbn.packageName, it) }
            .forEach { message -> scope.launch { repo.capture(sbn.packageName, message.title, message.text, message.at) } }
    }

    private fun hasChildren(sbn: StatusBarNotification): Boolean = runCatching {
        activeNotifications.any { it.packageName == sbn.packageName && it.groupKey == sbn.groupKey && it.key != sbn.key }
    }.getOrDefault(true)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val LAST_READ = "last_read"

        // Older messages than this are assumed read already. Payments would be merged anyway if they weren't.
        const val MARGIN_MS = 30L * 60 * 1000

        // Downloads, backups, music and calls aren't messages.
        const val IGNORED_FLAGS = Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE
        val IGNORED_CATEGORIES = setOf(
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_CALL,
        )
    }
}
