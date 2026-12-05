package com.pulse.app.service

import android.app.Notification
import android.os.Bundle

/** One thing a notification says. A stack of SMS is several of these. */
data class ReadMessage(
    val title: String?,
    val text: String,
    /** When it was sent, as far as the notification says. */
    val at: Long,
    /** Stays the same when an app reposts this message, so a repost can be spotted. */
    val stamp: Long,
)

/**
 * Apps put their words in different places, and which one depends on the app and on how many messages
 * are waiting. Reading only one place is how a payment gets missed.
 */
object NotificationReader {
    // Android's own names for these, in the bundles it builds for a stack of messages.
    private const val KEY_TEXT = "text"
    private const val KEY_TIME = "time"
    private const val KEY_SENDER = "sender"
    private const val KEY_PERSON = "sender_person"

    // Enough to recognise a shortened copy that ends in "...".
    private const val SAME_START = 20

    fun read(notification: Notification, postedAt: Long): List<ReadMessage> {
        val extras = notification.extras
        val title = text(extras, Notification.EXTRA_TITLE)
            ?: text(extras, Notification.EXTRA_TITLE_BIG)
            ?: text(extras, Notification.EXTRA_CONVERSATION_TITLE)
        stacked(extras, title, postedAt).takeIf { it.isNotEmpty() }?.let { return it }
        lines(extras, title, postedAt).takeIf { it.isNotEmpty() }?.let { return it }
        val stamp = notification.`when`.takeIf { it > 0 } ?: postedAt
        return listOf(ReadMessage(title, single(notification), postedAt, stamp))
    }

    /** A messaging app's stack, one bundle per message. Each keeps the time it was really sent. */
    private fun stacked(extras: Bundle, title: String?, postedAt: Long): List<ReadMessage> {
        @Suppress("DEPRECATION") // The typed version needs Android 13, and Memora supports Android 8.
        val bundles = extras.getParcelableArray(Notification.EXTRA_MESSAGES)?.filterIsInstance<Bundle>().orEmpty()
        // Android marks the user's own replies by having no sender, so they aren't read as incoming.
        val hasSenders = bundles.any(::hasSender)
        return bundles.filter { !hasSenders || hasSender(it) }.mapNotNull { bundle ->
            val body = text(bundle, KEY_TEXT) ?: return@mapNotNull null
            val time = bundle.getLong(KEY_TIME).takeIf { it > 0 } ?: postedAt
            ReadMessage(title, body, time, time)
        }
    }

    private fun hasSender(bundle: Bundle) = bundle.getCharSequence(KEY_SENDER) != null || bundle.containsKey(KEY_PERSON)

    /** An inbox-style list. The main text only says something like "3 new messages". */
    private fun lines(extras: Bundle, title: String?, postedAt: Long): List<ReadMessage> =
        extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty()
            .mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .map { ReadMessage(title, it, postedAt, 0) }

    private fun single(notification: Notification): String {
        val extras = notification.extras
        val big = text(extras, Notification.EXTRA_BIG_TEXT)
        val short = text(extras, Notification.EXTRA_TEXT)
        // The big text is usually the short text in full, but some apps put an advert in one of them.
        val main = when {
            big == null -> short
            short == null || big.contains(short.take(SAME_START), ignoreCase = true) -> big
            else -> "$big\n$short"
        }
        return main
            ?: notification.tickerText?.toString()?.trim()?.takeIf(String::isNotEmpty)
            ?: text(extras, Notification.EXTRA_SUB_TEXT)
            ?: text(extras, Notification.EXTRA_INFO_TEXT)
            ?: text(extras, Notification.EXTRA_SUMMARY_TEXT)
            ?: ""
    }

    private fun text(bundle: Bundle, key: String) = bundle.getCharSequence(key)?.toString()?.trim()?.takeIf(String::isNotEmpty)
}

/** Apps repost the same notification, and a stack repeats older messages. Keeps hashes only, in memory. */
class SeenMessages(private val max: Int = 500) {
    private val seen = object : LinkedHashMap<Int, Unit>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Unit>) = size > max
    }

    @Synchronized
    fun firstTime(pkg: String, message: ReadMessage): Boolean =
        seen.put("$pkg\n${message.title}\n${message.text}\n${message.stamp}".hashCode(), Unit) == null
}
