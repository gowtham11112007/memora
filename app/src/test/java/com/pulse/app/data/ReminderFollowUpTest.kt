package com.pulse.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.pulse.app.domain.CaptureDecision
import com.pulse.app.domain.RecordType
import com.pulse.app.domain.Repeat
import com.pulse.app.service.NotificationActions
import com.pulse.app.service.ReminderPrompt
import com.pulse.app.ui.home.countNeedsAnswer
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The whole path: a notification comes in, Memora asks, and the answer clears the reminder or doesn't. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReminderFollowUpTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val zone = ZoneOffset.UTC
    private val clock = 1_800_000_000_000L
    private val day = 86_400_000L
    private val gpay = "com.google.android.apps.nbu.paisa.user"
    private val phonepe = "com.phonepe.app"
    private val sms = "com.google.android.apps.messaging"
    private val whatsapp = "com.whatsapp"

    private val asked = mutableListOf<Reminder>()
    private val askedTodos = mutableListOf<Todo>()
    private val scheduled = mutableListOf<Reminder>()
    private val cancelled = mutableListOf<Long>()
    private lateinit var db: PulseDatabase
    private lateinit var repo: CaptureRepository
    private lateinit var actions: NotificationActions

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, PulseDatabase::class.java).allowMainThreadQueries().build()
        repo = CaptureRepository(db, zone, onDoneAsked = { asked += it }, onTodoDoneAsked = { askedTodos += it }, now = { clock })
        actions = NotificationActions(db, { scheduled += it }, { cancelled += it }, { _, _ -> }, zone)
        runBlocking { listOf(gpay, phonepe, sms, whatsapp).forEach { db.appPermissionDao().upsert(AppPermission(it, it, true)) } }
    }

    @After
    fun tearDown() = db.close()

    private suspend fun reminder(title: String, repeat: Repeat = Repeat.NONE, dueIn: Long = day): Reminder {
        val r = Reminder(title = title, dueAt = clock + dueIn, confidence = 1.0, confirmed = true, source = "manual", repeat = repeat.name)
        return r.copy(id = db.reminderDao().insert(r))
    }

    private suspend fun stored(id: Long) = db.reminderDao().byId(id)!!

    private suspend fun pay(pkg: String = gpay) =
        repo.capture(pkg, "Google Pay", "Paid ₹500.00 to Rahul Kumar. UPI Ref No. 431234567890", clock)

    @Test
    fun `a payment asks about the reminder and doesn't clear it by itself`() = runBlocking {
        val r = reminder("Pay Rahul 500")
        assertEquals(CaptureDecision.STORE, pay())

        val saved = stored(r.id)
        assertFalse("nothing is cleared until you say yes", saved.done)
        assertTrue(cancelled.isEmpty())
        assertEquals("Did you pay Rahul Kumar?", saved.doneQuestion)
        assertEquals("₹500 sent to Rahul Kumar", saved.doneEvidence)
        assertEquals(gpay, saved.doneFrom)
        assertEquals(listOf(r.id), asked.map { it.id })
        assertEquals("the payment still counts", 1, db.moneyRecordDao().all().size)
    }

    @Test
    fun `yes clears the reminder and stops its alarm`() = runBlocking {
        val r = reminder("Pay Rahul 500")
        pay()
        actions.run(ReminderPrompt.ACTION_ASK_YES, r.id, clock)

        val saved = stored(r.id)
        assertTrue(saved.done)
        assertFalse(saved.isAsking)
        assertEquals(listOf(r.id), cancelled)
    }

    @Test
    fun `no keeps the reminder as it was`() = runBlocking {
        val r = reminder("Pay Rahul 500")
        pay()
        actions.run(ReminderPrompt.ACTION_ASK_NO, r.id, clock)

        assertEquals(r, stored(r.id))
        assertTrue(cancelled.isEmpty())
    }

    @Test
    fun `a later payment can ask again after a no`() = runBlocking {
        val r = reminder("Pay Rahul 500")
        pay()
        actions.run(ReminderPrompt.ACTION_ASK_NO, r.id, clock)
        repo.capture(gpay, "Google Pay", "Paid ₹200.00 to Rahul Kumar. UPI Ref No. 431234567899", clock + 1)
        assertEquals("₹200 sent to Rahul Kumar", stored(r.id).doneEvidence)
    }

    @Test
    fun `one payment reported by several apps asks once`() = runBlocking {
        reminder("Pay Rahul 500")
        pay(gpay)
        assertEquals(CaptureDecision.DUPLICATE, repo.capture(phonepe, "PhonePe", "₹500 paid to Rahul Kumar. UPI Ref 431234567890", clock))
        assertEquals(1, asked.size)
    }

    @Test
    fun `a question already waiting isn't asked again`() = runBlocking {
        reminder("Pay Rahul 500")
        pay()
        repo.capture(gpay, "Google Pay", "Paid ₹200.00 to Rahul Kumar. UPI Ref No. 431234567899", clock + 1)
        assertEquals(1, asked.size)
    }

    @Test
    fun `yes moves a repeating reminder to its next date`() = runBlocking {
        val r = reminder("Pay hostel rent to Rahul", Repeat.MONTHLY, dueIn = 2 * day)
        pay()
        actions.run(ReminderPrompt.ACTION_ASK_YES, r.id, clock)

        val saved = stored(r.id)
        assertFalse("it stays active for next month", saved.done)
        assertEquals(Repeat.MONTHLY.next(r.dueAt, clock, zone), saved.dueAt)
        assertEquals(saved.dueAt, scheduled.single().dueAt)
    }

    @Test
    fun `a repeating reminder that already moved on doesn't skip a month`() = runBlocking {
        val r = reminder("Pay hostel rent to Rahul", Repeat.MONTHLY, dueIn = 25 * day)
        pay()
        actions.run(ReminderPrompt.ACTION_ASK_YES, r.id, clock)
        assertEquals(r.dueAt, stored(r.id).dueAt)
    }

    @Test
    fun `a to-do asks too, and yes ticks it`() = runBlocking {
        val id = db.todoDao().insert(Todo(text = "Pay Rahul", createdAt = clock, source = "manual"))
        pay()
        assertEquals(listOf(id), askedTodos.map { it.id })

        actions.run(ReminderPrompt.ACTION_TODO_ASK_YES, id, clock)
        val saved = db.todoDao().byId(id)!!
        assertTrue(saved.done)
        assertFalse(saved.isAsking)
    }

    @Test
    fun `no on a to-do keeps it open`() = runBlocking {
        val id = db.todoDao().insert(Todo(text = "Pay Rahul", createdAt = clock, source = "manual"))
        pay()
        actions.run(ReminderPrompt.ACTION_TODO_ASK_NO, id, clock)
        val saved = db.todoDao().byId(id)!!
        assertFalse(saved.done)
        assertFalse(saved.isAsking)
    }

    @Test
    fun `money coming in asks about what you were waiting for`() = runBlocking {
        val r = reminder("Collect 500 from Rahul")
        repo.capture(gpay, "Google Pay", "Rahul Kumar paid you ₹500.00", clock)
        assertEquals("Did Rahul Kumar pay you?", stored(r.id).doneQuestion)
    }

    @Test
    fun `a bank SMS finishes a reminder too`() = runBlocking {
        val r = reminder("Pay Rahul 500")
        repo.capture(sms, "AD-HDFCBK", "Sent Rs.500.00 From HDFC Bank A/C *1234 To RAHUL KUMAR On 05/11/26 Ref 431234567890", clock)
        assertEquals("Did you pay RAHUL KUMAR?", stored(r.id).doneQuestion)
    }

    @Test
    fun `a delivered message asks, and it is kept even with nothing else useful in it`() = runBlocking {
        val r = reminder("Package arriving tomorrow")
        assertEquals(CaptureDecision.STORE, repo.capture(gpay, "Shop", "Your order was delivered", clock))
        assertEquals("Has this arrived?", stored(r.id).doneQuestion)
        assertEquals("Your order was delivered", stored(r.id).doneEvidence)
    }

    @Test
    fun `a friend saying it was delivered in a chat doesn't ask`() = runBlocking {
        val r = reminder("Package arriving tomorrow")
        repo.capture(whatsapp, "Priya", "Your order was delivered", clock)
        assertFalse(stored(r.id).isAsking)
    }

    @Test
    fun `a message can't finish the reminder it just created`() = runBlocking {
        repo.capture(gpay, "BESCOM", "Thank you for your payment. Your next bill is due on 20 November 2027", clock)
        val saved = db.reminderDao().all().single()
        assertFalse(saved.isAsking)
    }

    @Test
    fun `the bell says what was asked`() = runBlocking {
        reminder("Pay Rahul 500")
        pay()
        assertEquals("₹500 to Rahul Kumar · Asked: Did you pay Rahul Kumar?", db.activityDao().observeRecent().first().single().detail)
    }

    @Test
    fun `a question waiting counts on Home once, even on an unanswered suggestion`() {
        val base = Reminder(title = "x", dueAt = clock + day, confidence = 1.0, confirmed = false, source = "sms")
        val asking = base.copy(doneQuestion = "Did you pay?")
        val todo = Todo(text = "t", createdAt = clock, source = "manual", doneQuestion = "Did you pay?")
        assertEquals(1, countNeedsAnswer(listOf(asking), emptyList(), clock))
        assertEquals(1, countNeedsAnswer(emptyList(), listOf(todo), clock))
        assertEquals("answered things don't count", 0, countNeedsAnswer(listOf(asking.copy(done = true, confirmed = true)), emptyList(), clock))
    }

    @Test
    fun `the demo's first payment shows the question`() = runBlocking {
        val prefs = MoneyPrefs(context, demo = true)
        DemoData.seedIfEmpty(db, prefs, clock, zone)
        pay()
        assertEquals("Pay Rahul 500 for lunch", asked.single().title)
    }

    // Reading sent and received money, all the way through to what's saved.

    @Test
    fun `a payment with a safety warning is recorded, and the warning isn't kept`() = runBlocking {
        val message = "Rs.500.00 debited from A/c XX1234 on 05-11-26 to RAHUL KUMAR. Never share your OTP/PIN with anyone."
        assertEquals(CaptureDecision.STORE, repo.capture(sms, "AD-HDFCBK", message, clock))
        assertEquals(50000L, db.moneyRecordDao().all().single().amountPaise)
        val kept = db.rawEventDao().observeRecent(5).first().single().text
        assertFalse(kept, "OTP" in kept)
    }

    @Test
    fun `a real code is still dropped, whatever else the message says`() = runBlocking {
        val codes = listOf(
            "482913 is your OTP for payment of Rs 500 to RAHUL. Do not share it with anyone.",
            "Use OTP 482913 to confirm your transaction of Rs.500.00 debited from A/c XX1234. Never share your OTP.",
            "Rs.500.00 debited from A/c XX1234. Do not share this OTP 482913 with anyone.",
        )
        codes.forEach { assertEquals(it, CaptureDecision.DROPPED_SENSITIVE, repo.capture(sms, "AD-HDFCBK", it, clock)) }
        assertTrue(db.moneyRecordDao().all().isEmpty())
        assertTrue(db.rawEventDao().observeRecent(5).first().isEmpty())
    }

    @Test
    fun `a warning alone, with no payment, is still dropped`() = runBlocking {
        val decision = repo.capture(sms, "AD-HDFCBK", "Never share your OTP or PIN with anyone.", clock)
        assertEquals(CaptureDecision.DROPPED_SENSITIVE, decision)
    }

    @Test
    fun `a payment that's only in the title is read`() = runBlocking {
        assertEquals(CaptureDecision.STORE, repo.capture(gpay, "₹500 received from Rahul Kumar", "", clock))
        val record = db.moneyRecordDao().all().single()
        assertEquals(RecordType.INCOME, record.type)
        assertEquals("Rahul Kumar", record.merchant)
    }

    @Test
    fun `a title with no digits and no text is still nothing`() = runBlocking {
        assertEquals(CaptureDecision.DROPPED_EMPTY, repo.capture(gpay, "Rahul", "", clock))
    }

    @Test
    fun `an SMS from a business counts as money without bank words`() = runBlocking {
        assertEquals(CaptureDecision.STORE, repo.capture(sms, "JD-PAYTMB", "You received Rs 500 from Rahul Kumar", clock))
        assertEquals(1, db.moneyRecordDao().all().size)
    }

    @Test
    fun `the same words from a friend's SMS still don't count as money`() = runBlocking {
        repo.capture(sms, "Priya", "I received Rs 500 from Rahul Kumar", clock)
        assertTrue(db.moneyRecordDao().all().isEmpty())
    }

    @Test
    fun `the bell says when money was seen but not recorded, so a miss isn't silent`() = runBlocking {
        assertEquals(CaptureDecision.NOTHING_USEFUL, repo.capture(gpay, "Google Pay", "You could win ₹100 today", clock))
        assertEquals("Mentions money, but wasn't read as a payment", db.activityDao().observeRecent().first().single().detail)
    }

    @Test
    fun `the bell says when Android hid a message`() = runBlocking {
        repo.capture(sms, "AD-HDFCBK", "Sensitive notification content hidden", clock)
        assertEquals("Android hid this message from Memora", db.activityDao().observeRecent().first().single().detail)
    }
}
