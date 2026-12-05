package com.pulse.app.domain

import com.pulse.app.domain.RecordType.EXPENSE
import com.pulse.app.domain.RecordType.INCOME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Reminder wordings are written by hand. Payment and delivery messages are in the style of real alerts. */
class FollowUpsTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun item(text: String, origin: String = "", source: String = "manual", id: Long = 1, isTodo: Boolean = false, at: Long = now + day) =
        OpenItem(id, isTodo, text, origin, source, at)

    private fun sent(text: String, name: String?, rupees: Long, origin: String = "") =
        FollowUps.forPayment(listOf(item(text, origin)), EXPENSE, rupees * 100, name, now)

    private fun received(text: String, name: String?, rupees: Long, origin: String = "") =
        FollowUps.forPayment(listOf(item(text, origin)), INCOME, rupees * 100, name, now)

    @Test
    fun `paying someone is matched to the reminder about them`() {
        val wrong = listOf(
            Triple("Pay Rahul 500", "Rahul Kumar", 500L),
            Triple("pay rahul", "RAHUL K", 200L),
            Triple("Send 500 to Rahul", "Rahul", 500L),
            Triple("Give Rahul 200 rupees", "Rahul", 200L),
            Triple("Return 300 to Rahul", "RAHULKUMAR", 300L),
            Triple("I owe Rahul 300", "Rahul", 300L),
            Triple("Repay Rahul", "rahul", 100L),
            Triple("I will pay Rahul tomorrow", "Rahul", 100L),
        ).filter { (text, name, rupees) -> sent(text, name, rupees) == null }
        assertEquals(emptyList<Triple<String, String, Long>>(), wrong)
    }

    @Test
    fun `paying a bill is matched by who it goes to or by the exact amount`() {
        val wrong = listOf(
            Triple("Pay electricity bill", "BESCOM", 1240L),
            Triple("Electricity bill due", "Electricity Bill", 1240L),
            Triple("Your electricity bill of Rs 1,240 is due on 12 Nov", "Some Payee", 1240L),
            Triple("Phone recharge tomorrow", "Jio Prepaid", 299L),
            Triple("Pay rent 15000", "Ramesh Kumar", 15000L),
            Triple("Pay hostel rent", "Hostel Office", 5000L),
            Triple("Renew insurance", "LIC India", 3000L),
            Triple("Pay 500", "Swiggy", 500L),
        ).filter { (text, name, rupees) -> sent(text, name, rupees) == null }
        assertEquals(emptyList<Triple<String, String, Long>>(), wrong)
    }

    @Test
    fun `a payment with no readable name still matches the exact amount`() {
        assertEquals("Did you make this payment?", sent("Pay Rahul 500", null, 500)?.question)
    }

    @Test
    fun `who sent the message counts as who to pay`() {
        assertEquals("Did you pay Rahul Kumar?", sent("please pay the 500 by friday", "Rahul Kumar", 500, origin = "Rahul")?.question)
        assertEquals("Did you pay Rahul?", sent("pay me 500 by friday", "Rahul", 500, origin = "Rahul")?.question)
    }

    @Test
    fun `an unrelated payment doesn't ask`() {
        assertNull("not about money", sent("Call Rahul", "Rahul", 500))
        assertNull("sending a report isn't paying", sent("Send the report to Rahul", "Rahul", 100))
        assertNull("the same amount to someone else is a coincidence", sent("Pay Rahul 500", "Swiggy", 500))
        assertNull(sent("Pay Rahul", "Suresh", 100))
        assertNull("a date isn't an amount", sent("Pay rent on 5 Dec", "Tea Shop", 5))
        assertNull("a shared surname isn't the same person", sent("Pay Anil Kumar", "Rahul Kumar", 100))
        assertNull("you're owed this, so paying them doesn't finish it", sent("Collect 500 from Rahul", "Rahul", 500))
    }

    @Test
    fun `a very old reminder doesn't ask`() {
        val old = item("Pay Rahul", at = now - 61 * day)
        assertNull(FollowUps.forPayment(listOf(old), EXPENSE, 50000, "Rahul", now))
    }

    @Test
    fun `money coming in is matched to what you're waiting for`() {
        val wrong = listOf(
            "Collect 500 from Rahul",
            "Rahul owes me 500",
            "Get money back from Rahul",
            "Rahul will pay me",
            "Remind Rahul to pay",
            "Get 500 from Rahul",
            "Take money from Rahul",
        ).filter { received(it, "Rahul Kumar", 500) == null }
        assertEquals(emptyList<String>(), wrong)
        assertEquals("Did Rahul pay you?", received("I will pay you tomorrow", "Rahul", 500, origin = "Rahul")?.question)
    }

    @Test
    fun `money coming in doesn't finish something you have to pay`() {
        assertNull(received("Pay Rahul", "Rahul", 500))
    }

    @Test
    fun `the question says what happened`() {
        val paid = sent("Pay Rahul 500", "Rahul Kumar", 500)
        assertEquals("Did you pay Rahul Kumar?", paid?.question)
        assertEquals("₹500 sent to Rahul Kumar", paid?.evidence)

        val got = received("Collect 500 from Rahul", "Rahul Kumar", 500)
        assertEquals("Did Rahul Kumar pay you?", got?.question)
        assertEquals("₹500 received from Rahul Kumar", got?.evidence)

        assertEquals("₹500 sent", sent("Pay Rahul 500", null, 500)?.evidence)
    }

    @Test
    fun `when several could match, the best one is asked about`() {
        val pick = { items: List<OpenItem> -> FollowUps.forPayment(items, EXPENSE, 50000, "Rahul", now)?.item?.id }
        assertEquals("the same amount wins", 2L, pick(listOf(item("Pay Rahul", id = 1), item("Pay Rahul 500", id = 2))))
        assertEquals("the sooner one wins", 2L, pick(listOf(item("Pay Rahul", id = 1, at = now + 9 * day), item("Pay Rahul back", id = 2, at = now + day))))
        assertEquals("a reminder beats a to-do", 2L, pick(listOf(item("Pay Rahul", id = 1, isTodo = true), item("Pay Rahul", id = 2))))
    }

    private fun message(text: String, title: String, body: String, source: String = "manual", pkg: String = "amazon") =
        FollowUps.forMessage(listOf(item(text, source = source)), pkg, title, body, now)

    @Test
    fun `a delivered message asks about the delivery reminder`() {
        assertEquals("Has this arrived?", message("Amazon delivery tomorrow", "Amazon", "Your Amazon order was delivered")?.question)
        assertEquals("the same app counts", "Has this arrived?", message("Delivery tomorrow 9 AM", "Shop", "Delivered: Your item", source = "amazon")?.question)
        assertEquals("a general reminder counts", "Has this arrived?", message("Package arriving tomorrow", "Shop", "Your order has been delivered")?.question)
    }

    @Test
    fun `a delivery that hasn't happened yet doesn't ask`() {
        val notYet = listOf(
            "Your order will be delivered today",
            "Your order is out for delivery",
            "Your order could not be delivered",
            "Your order is expected to be delivered tomorrow",
            "Your order will be delivered by 8 PM",
            "Your order gets delivered by tomorrow",
        ).filter { message("Package arriving tomorrow", "Shop", it) != null }
        assertEquals(emptyList<String>(), notYet)
    }

    @Test
    fun `another shop's delivery doesn't ask`() {
        assertNull(message("Amazon delivery tomorrow", "Flipkart", "Your Flipkart order was delivered"))
    }

    @Test
    fun `submitted, booked and paid messages ask about the right kind of reminder`() {
        assertEquals("Did you submit this?", message("Assignment due Friday", "Classroom", "Your assignment has been submitted")?.question)
        assertEquals("Did you book this?", message("Book train ticket", "IRCTC", "Your ticket is confirmed")?.question)
        assertEquals("Did you pay this?", message("Pay electricity bill", "BESCOM", "Thank you for your payment towards your electricity bill")?.question)
    }

    @Test
    fun `the wrong kind of reminder or a future event doesn't ask`() {
        assertNull(message("Call Rahul", "Classroom", "Your assignment has been submitted"))
        assertNull(message("Assignment due Friday", "Classroom", "Your assignment must be submitted by Friday"))
        assertNull(message("Submit lab record", "Classroom", "Your assignment was submitted"))
    }

    @Test
    fun `an ordinary message doesn't ask`() {
        assertNull(message("Package arriving tomorrow", "Shop", "Big sale this weekend"))
    }

    @Test
    fun `long numbers are masked in what's kept`() {
        val ask = message("Package arriving tomorrow", "Shop", "Order 123456789012 was delivered")
        assertEquals("Order ••••9012 was delivered", ask?.evidence)
    }
}
