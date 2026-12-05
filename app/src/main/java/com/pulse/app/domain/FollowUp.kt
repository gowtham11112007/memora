package com.pulse.app.domain

import kotlin.math.abs

/** A reminder or to-do that a new message might have finished. */
data class OpenItem(val id: Long, val isTodo: Boolean, val text: String, val origin: String, val source: String, val at: Long)

/** The question to ask about [item], and what made Memora ask. */
data class DoneAsk(val item: OpenItem, val question: String, val evidence: String)

/**
 * Notices when a message shows that a reminder or to-do is already done. Word rules on the phone, and it
 * only ever asks: nothing is cleared until the user says yes, so a wrong guess costs one tap.
 */
object FollowUps {
    private val ci = RegexOption.IGNORE_CASE
    private const val WINDOW_MS = 60L * 24 * 60 * 60 * 1000

    // Below this a bare number is more likely a date, as in "pay rent on 5 Dec". Small amounts need a ₹ or Rs.
    private const val SMALLEST_BARE_RUPEES = 100
    private const val CLAUSE_CHARS = 30

    private enum class Way { PAY, COLLECT }

    // "Pay me" from someone's message means you pay them. Typed by you, it means they pay you.
    private val payMe = Regex("""\b(?:pay|pays|paying)\s+me\b|\bowes?\s+me\b""", ci)
    private val iWillPay = Regex("""\b(?:i|i'?ll|we)\s+(?:will\s+|have\s+to\s+|need\s+to\s+|must\s+|should\s+)?pay\b""", ci)
    private val collect = Regex(
        """\b(?:collect|recover|receive|get\s+(?:back|money|paid|my\s+money)|take\s+(?:back|money)|(?:money|payment|cash)\s+from|(?:get|take)\s+(?:₹|rs\.?\s*)?\d[\d,]*\s+from|will\s+pay|(?:remind|ask)\b[^.]*\bto\s+(?:pay|return))\b|\bget\b[^.]*\bback\b""",
        ci,
    )
    private val payWords = Regex("""\b(?:pay|paying|repay|repayment|payment|settle|recharge|renew|renewal|owe|emi|rent|fees?|premium|dues|bills?|subscription)\b""", ci)

    // "Send the report to Rahul" isn't a payment, so these need an amount or a money word as well.
    private val moveWords = Regex("""\b(?:send|sending|give|giving|return|returning|transfer|lend)\b""", ci)
    private val moneyWord = Regex("""\b(?:money|cash|amount|rupees?)\b""", ci)

    private fun way(item: OpenItem): Way? {
        val text = item.text
        val fromSomeone = item.origin.isNotBlank()
        return when {
            payMe.containsMatchIn(text) -> if (fromSomeone) Way.PAY else Way.COLLECT
            iWillPay.containsMatchIn(text) -> if (fromSomeone) Way.COLLECT else Way.PAY
            collect.containsMatchIn(text) -> Way.COLLECT
            payWords.containsMatchIn(text) -> Way.PAY
            moveWords.containsMatchIn(text) && (moneyWord.containsMatchIn(text) || amountsIn(text).isNotEmpty()) -> Way.PAY
            else -> null
        }
    }

    private val markedAmount = Regex("""(?:₹|\brs\.?|\binr\.?|\brupees?)\s*([\d,]+(?:\.\d{1,2})?)|\b([\d,]+(?:\.\d{1,2})?)\s*(?:rupees?\b|rs\b|/-)""", ci)
    private val bareAmount = Regex("""(?<![\d.,:/-])\b(\d[\d,]*(?:\.\d{1,2})?)(k?)\b(?![/:-])""", ci)

    /** The amounts in a reminder, in paise. "Pay Rahul 500", "Rs 1,240" and "2k" all count. */
    private fun amountsIn(text: String): Set<Long> {
        val marked = markedAmount.findAll(text).mapNotNull { paise(it.groupValues[1].ifEmpty { it.groupValues[2] }, 1) }
        val bare = bareAmount.findAll(text).mapNotNull { match ->
            paise(match.groupValues[1], if (match.groupValues[2].isEmpty()) 1 else 1000)
        }.filter { it >= SMALLEST_BARE_RUPEES * 100 }
        return (marked + bare).toSet()
    }

    private fun paise(number: String, times: Long): Long? {
        val parts = number.replace(",", "").split(".")
        val rupees = parts[0].toLongOrNull() ?: return null
        return (rupees * 100 + (parts.getOrNull(1)?.padEnd(2, '0')?.toLongOrNull() ?: 0)) * times
    }

    private val word = Regex("""[\p{L}\p{N}]+""")

    // Words that say nothing about who or what a reminder is for.
    private val noise = setOf(
        "pay", "paying", "paid", "repay", "repayment", "payment", "payments", "settle", "recharge", "renew", "renewal", "owe", "owes", "emi", "due", "dues",
        "bill", "bills", "fee", "fees", "send", "sending", "sent", "give", "giving", "return", "returning", "transfer", "lend", "money", "cash", "amount",
        "rupee", "rupees", "the", "for", "and", "from", "with", "your", "you", "his", "her", "him", "them", "back", "today", "tomorrow", "tonight", "morning",
        "evening", "night", "before", "after", "next", "this", "that", "week", "month", "year", "mon", "tue", "wed", "thu", "fri", "sat", "sun", "monday",
        "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday", "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov",
        "dec", "please", "kindly", "remember", "remind", "reminder", "need", "have", "has", "must", "should", "will", "want", "get", "collect", "receive", "take",
        "ask", "upi", "bank", "account", "gpay", "paytm", "phonepe", "bhim", "googlepay", "via", "using", "online", "was", "been", "are", "now", "all",
        "package", "parcel", "order", "delivery", "deliver", "delivered", "courier", "shipment", "shipped", "arriving", "arrive", "arrives", "arrived", "item",
        "india", "pvt", "ltd", "limited", "services", "service", "store", "shop", "unknown", "successful", "successfully", "confirmed", "thank", "thanks", "not",
        "submit", "submitted", "submitting", "submission", "book", "booked", "booking", "register", "registered", "registration", "apply", "applied",
    )

    // Too common to tell two people apart.
    private val commonNames = setOf("kumar", "singh", "devi", "lal", "bai")

    private fun tokens(text: String) = word.findAll(text.lowercase()).map { it.value }
        .filter { it.length >= 3 && it.any(Char::isLetter) && it !in noise }.toSet()

    /** UPI names often run together, as in RAHULKUMAR, so a long enough start counts. */
    private fun sameWord(a: String, b: String) =
        a == b || (minOf(a.length, b.length) >= 4 && (a.startsWith(b) || b.startsWith(a)))

    private fun overlap(a: Set<String>, b: Set<String>) = a.any { x -> b.any { y -> sameWord(x, y) } }

    // What a bill is called, and who it gets paid to.
    private val providers = listOf(
        setOf("electricity", "eb", "current", "power") to setOf("electricity", "bescom", "tneb", "tangedco", "tnpdcl", "msedcl", "mahadiscom", "bses", "cesc", "kseb", "uppcl", "torrent", "power"),
        setOf("recharge", "prepaid", "postpaid", "mobile", "phone", "sim") to setOf("jio", "airtel", "vi", "vodafone", "idea", "bsnl", "recharge"),
        setOf("wifi", "internet", "broadband", "fiber", "fibre") to setOf("jio", "airtel", "act", "bsnl", "excitel", "hathway", "broadband", "fibernet", "fiber"),
        setOf("gas", "cylinder", "lpg") to setOf("indane", "bharatgas", "hpgas", "gas"),
        setOf("dth") to setOf("tataplay", "dishtv", "d2h", "sundirect"),
        setOf("insurance", "premium", "policy") to setOf("lic", "insurance", "policybazaar", "acko"),
        setOf("card") to setOf("cred", "card"),
        setOf("rent") to setOf("rent", "nobroker"),
        setOf("fees", "fee", "tuition", "college", "school", "hostel") to setOf("college", "university", "school", "fees", "hostel"),
    )
    private val billSubjects = setOf(
        "electricity", "current", "power", "gas", "cylinder", "water", "wifi", "internet", "broadband", "phone", "mobile", "prepaid", "postpaid", "rent", "hostel",
        "college", "school", "tuition", "insurance", "premium", "policy", "credit", "card", "loan", "house", "monthly",
    )

    private fun rawWords(text: String) = word.findAll(text.lowercase()).map { it.value }.toSet()

    private fun providerMatches(itemText: String, name: String?): Boolean {
        val named = rawWords(name.orEmpty())
        val said = rawWords(itemText)
        return providers.any { (bill, payees) -> bill.any { it in said } && payees.any { it in named } }
    }

    /** How sure a payment is about this item. Null means they aren't connected. */
    private fun score(item: OpenItem, way: Way, name: String?, amountPaise: Long): Int? {
        val payee = tokens(name.orEmpty()) - commonNames
        val subject = tokens(item.text)
        val sameAmount = amountPaise in amountsIn(item.text)
        val bonus = if (sameAmount) 1 else 0
        return when {
            overlap(payee, subject + tokens(item.origin)) -> 4 + bonus
            way == Way.PAY && providerMatches(item.text, name) -> 2 + bonus
            // "Pay Rahul 500" and ₹500 to Swiggy is a coincidence. "Pay rent 15000" and ₹15,000 to a landlord isn't.
            sameAmount && (payee.isEmpty() || subject.all { it in billSubjects }) -> 1
            else -> null
        }
    }

    private fun near(item: OpenItem, now: Long) = abs(item.at - now) <= WINDOW_MS

    /** A payment that may finish a reminder or to-do, or null if it doesn't seem to. */
    fun forPayment(items: List<OpenItem>, type: RecordType, amountPaise: Long, name: String?, now: Long): DoneAsk? {
        val wanted = if (type == RecordType.EXPENSE) Way.PAY else Way.COLLECT
        val best = items.filter { near(it, now) && way(it) == wanted }
            .mapNotNull { item -> score(item, wanted, name, amountPaise)?.let { item to it } }
            .maxWithOrNull(compareBy({ it.second }, { -abs(it.first.at - now) }, { !it.first.isTodo }))
            ?.first ?: return null
        val person = name?.trim()?.takeIf { tokens(it).isNotEmpty() }
        val money = formatRupees(amountPaise)
        return if (type == RecordType.EXPENSE) {
            DoneAsk(best, person?.let { "Did you pay $it?" } ?: "Did you make this payment?", "$money sent" + (person?.let { " to $it" } ?: ""))
        } else {
            DoneAsk(best, person?.let { "Did $it pay you?" } ?: "Did you get this money?", "$money received" + (person?.let { " from $it" } ?: ""))
        }
    }

    private class Signal(done: String, target: String, val question: String) {
        val done = Regex(done, RegexOption.IGNORE_CASE)
        val target = Regex(target, RegexOption.IGNORE_CASE)
    }

    private val signals = listOf(
        Signal(
            """\b(?:delivered|delivery\s+(?:was\s+|is\s+|has\s+been\s+)?(?:successful|completed?|done))\b""",
            """\b(?:deliver\w*|parcel|package|courier|shipment|shipped|arriv\w*)\b""",
            "Has this arrived?",
        ),
        Signal(
            """\b(?:submitted|turned\s+in|submission\s+(?:was\s+|is\s+|has\s+been\s+)?(?:received|successful|accepted|completed?)|received\s+your\s+(?:submission|assignment|application|form)|application\s+(?:was\s+|is\s+|has\s+been\s+)?(?:received|submitted)|registered\s+successfully|registration\s+(?:was\s+|is\s+|has\s+been\s+)?(?:successful|completed?))\b""",
            """\b(?:assignment|homework|submit\w*|submission|project|record|form|application|apply|register\w*|registration)\b""",
            "Did you submit this?",
        ),
        Signal(
            """\b(?:booking\s+(?:is\s+|was\s+|has\s+been\s+)?(?:confirmed|successful)|tickets?\s+(?:is\s+|are\s+|was\s+|were\s+|has\s+been\s+|have\s+been\s+)?(?:confirmed|booked)|booked\s+successfully|successfully\s+booked|reservation\s+(?:is\s+|was\s+|has\s+been\s+)?confirmed)\b""",
            """\b(?:book|booking|tickets?|reserve|reservation|tatkal)\b""",
            "Did you book this?",
        ),
        Signal(
            """\b(?:bill\s+(?:was\s+|is\s+|has\s+been\s+)?paid|payment\s+(?:of\s+[^.]*?)?(?:was\s+|is\s+|has\s+been\s+)?(?:successful|received|confirmed|completed?)|recharge\s+(?:was\s+|is\s+|has\s+been\s+)?(?:successful|completed?|done)|thank\s+you\s+for\s+(?:your\s+)?payment)\b""",
            """\b(?:bills?|recharge|emi|fees?|premium|rent|dues|renew\w*)\b""",
            "Did you pay this?",
        ),
    )

    // "Will be delivered", "could not be delivered" and "must be submitted" haven't happened yet.
    private val notYet = Regex(
        """\b(?:will|would|to\s+be|can|could|cannot|can'?t|couldn'?t|not|unable|failed|attempt\w*|pending|expected|should|must|may|might|yet\s+to|before|once|when|after|if)\b""",
        ci,
    )
    private val deadlineNext = Regex("""^\s*(?:by|before)\b""", ci)

    private fun happened(signal: Signal, message: String) = signal.done.findAll(message).any { match ->
        val before = message.substring(maxOf(0, match.range.first - CLAUSE_CHARS), match.range.first).substringAfterLast('.')
        !notYet.containsMatchIn(before) && !deadlineNext.containsMatchIn(message.substring(match.range.last + 1))
    }

    /** A message saying something happened: delivered, submitted, booked or paid. */
    fun forMessage(items: List<OpenItem>, pkg: String, title: String, text: String, now: Long): DoneAsk? {
        val message = "$title. $text"
        val signal = signals.firstOrNull { happened(it, message) } ?: return null
        val said = tokens(message)
        val best = items.filter { item ->
            val subject = tokens(item.text)
            near(item, now) && signal.target.containsMatchIn(item.text) &&
                (item.source == pkg || subject.isEmpty() || overlap(subject + tokens(item.origin), said))
        }.minWithOrNull(compareBy({ abs(it.at - now) }, { it.isTodo })) ?: return null
        return DoneAsk(best, signal.question, PrivacyFilter.mask(BrainClassifier.shorten(text)))
    }
}
