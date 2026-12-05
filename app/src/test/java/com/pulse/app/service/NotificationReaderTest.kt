package com.pulse.app.service

import android.app.Notification
import android.app.Person
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Real Notification objects built by Android's own classes, the same way an app builds them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationReaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val posted = 5_000L

    private fun builder(title: String? = "Google Pay") =
        Notification.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_info).setWhen(4_000).setContentTitle(title)

    private fun read(builder: Notification.Builder) = NotificationReader.read(builder.build(), posted)

    @Test
    fun `plain text is read`() {
        val message = read(builder().setContentText("₹500 paid to Rahul")).single()
        assertEquals("Google Pay", message.title)
        assertEquals("₹500 paid to Rahul", message.text)
        assertEquals(posted, message.at)
    }

    @Test
    fun `the full text replaces a shortened copy`() {
        val full = "Rs.500.00 debited from A/c XX1234 on 05-11-26 to RAHUL KUMAR."
        val notification = builder().setContentText("Rs.500.00 debited from A/c XX...").setStyle(Notification.BigTextStyle().bigText(full))
        assertEquals(full, read(notification).single().text)
    }

    @Test
    fun `a payment in the short text isn't lost when the big text is something else`() {
        val notification = builder().setContentText("₹500 paid to Rahul").setStyle(Notification.BigTextStyle().bigText("Tap to see your rewards"))
        val text = read(notification).single().text
        assertTrue(text, "₹500 paid to Rahul" in text)
    }

    @Test
    fun `empty big text falls back to the short text`() {
        val notification = builder().setContentText("₹500 paid to Rahul").setStyle(Notification.BigTextStyle().bigText(""))
        assertEquals("₹500 paid to Rahul", read(notification).single().text)
    }

    @Test
    fun `an old-style ticker is used when there's nothing else`() {
        assertEquals("₹500 paid to Rahul", read(builder().setTicker("₹500 paid to Rahul")).single().text)
    }

    @Test
    fun `a title with no text still comes through, so it can be read`() {
        val message = read(builder("₹500 received from Rahul")).single()
        assertEquals("₹500 received from Rahul", message.title)
        assertEquals("", message.text)
    }

    @Test
    fun `each line of an inbox list is its own message`() {
        val notification = builder("Messages").setContentText("2 new messages")
            .setStyle(Notification.InboxStyle().addLine("Rs 500 debited from A/c XX1").addLine("Rs 200 credited to A/c XX1"))
        assertEquals(listOf("Rs 500 debited from A/c XX1", "Rs 200 credited to A/c XX1"), read(notification).map { it.text })
    }

    private val me = Person.Builder().setName("Me").build()
    private val bank = Person.Builder().setName("AD-HDFCBK").build()

    @Test
    fun `every message in a stack of SMS is read, with its own time`() {
        val style = Notification.MessagingStyle(me)
            .addMessage("Rs 500 debited from A/c XX1", 1_000, bank)
            .addMessage("Rs 200 credited to A/c XX1", 2_000, bank)
        val messages = read(builder("AD-HDFCBK").setContentText("2 new messages").setStyle(style))
        assertEquals(listOf("Rs 500 debited from A/c XX1", "Rs 200 credited to A/c XX1"), messages.map { it.text })
        assertEquals(listOf(1_000L, 2_000L), messages.map { it.at })
        assertEquals("AD-HDFCBK", messages.first().title)
    }

    @Test
    fun `your own reply in a stack isn't read as incoming`() {
        val style = Notification.MessagingStyle(me)
            .addMessage("Can you pay me 500?", 1_000, bank)
            .addMessage("I paid 500 already", 2_000, null as Person?)
        assertEquals(listOf("Can you pay me 500?"), read(builder("Rahul").setStyle(style)).map { it.text })
    }

    @Test
    fun `a repost counts once, but a new message with the same words counts again`() {
        val seen = SeenMessages()
        val first = ReadMessage("Google Pay", "₹100 paid to Rahul", 1, stamp = 1)
        assertTrue(seen.firstTime("gpay", first))
        assertFalse(seen.firstTime("gpay", first.copy(at = 99)))
        assertTrue(seen.firstTime("gpay", first.copy(stamp = 2)))
        assertTrue("another app's report isn't a repost", seen.firstTime("sms", first))
    }

    @Test
    fun `the memory of seen messages can't grow forever`() {
        val seen = SeenMessages(max = 2)
        val message = { stamp: Long -> ReadMessage("t", "x", 1, stamp) }
        seen.firstTime("a", message(1))
        seen.firstTime("a", message(2))
        seen.firstTime("a", message(3))
        assertTrue("the oldest was forgotten", seen.firstTime("a", message(1)))
    }
}
