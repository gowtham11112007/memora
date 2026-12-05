package com.pulse.app.domain

import com.pulse.app.domain.RecordType.EXPENSE
import com.pulse.app.domain.RecordType.INCOME
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Sent and received money, in the wording Indian banks and UPI apps use, run through the same two steps
 * a real notification goes through: the privacy gate, then the reader.
 *
 * These are written in the known style of each sender, with made-up names and numbers. They are NOT
 * copied from real phones, so passing here doesn't prove every real message will be read.
 */
class BankFormatsTest {
    private data class Case(val sender: String, val message: String, val paise: Long, val type: RecordType, val name: String? = null)

    private val cases = listOf(
        // Bank SMS, sent
        Case("VM-SBIUPI", "Dear UPI user A/C X1234 debited by 500.0 on date 05Nov26 trf to RAHUL KUMAR Refno 431234567890. If not u? call 1800111109. -SBI", 50000, EXPENSE, "RAHUL KUMAR"),
        Case("AD-HDFCBK", "Sent Rs.500.00 From HDFC Bank A/C *1234 To RAHUL KUMAR On 05/11/26 Ref 431234567890 Not You? Call 18002586161/SMS BLOCK UPI to 7308080808", 50000, EXPENSE, "RAHUL KUMAR"),
        Case("AX-ICICIT", "ICICI Bank Acct XX123 debited for Rs 500.00 on 05-Nov-26; RAHUL KUMAR credited. UPI:431234567890. Call 18002662 for dispute. SMS BLOCK 123 to 9215676766", 50000, EXPENSE, "RAHUL KUMAR"),
        Case("VK-AXISBK", "INR 500.00 debited A/c no. XX1234 05-11-26, 10:30:00 UPI/P2A/431234567890/RAHUL KUMAR Not you? SMS BLOCKUPI Cust ID to 919951860002", 50000, EXPENSE, "RAHUL KUMAR"),
        Case("JD-KOTAKB", "Sent Rs.500.00 from Kotak Bank AC X1234 to rahul@okaxis on 05-11-26.UPI Ref 431234567890. Not you, https://kotak.com/KBANKT/Fraud", 50000, EXPENSE, "rahul"),
        Case("BZ-CANBNK", "An amount of INR 500.00 has been DEBITED to your account XXX123 on 05/11/2026. Total Avail.bal INR 1,000.00. -Canara Bank", 50000, EXPENSE),
        Case("CP-INDBNK", "A/c *1234 debited Rs. 500.00 on 05-11-26 to RAHUL. UPI:431234567890. Not you? SMS BLOCK to 9444394443 -Indian Bank", 50000, EXPENSE, "RAHUL"),
        Case("TM-PNBSMS", "A/c XX1234 debited INR 500.00 Dt 05-11-26 12:00:00 thru UPI:431234567890.Bal INR 100.00 Not u?Fwd this SMS to 9264092640 to block UPI.Download PNB ONE-PNB", 50000, EXPENSE),
        Case("VM-BOBTXN", "Rs.500.00 Dr. from A/C XXXX1234 and Cr. to rahul@ybl. Ref:431234567890. AvlBal:Rs1000.00(2026:11:05 10:30:10). Not you? Call 18005700-BOB", 50000, EXPENSE, "rahul"),
        Case("AD-UNIONB", "A/c *1234 Debited for Rs:500.00 on 05-11-2026 by Mob Bk ref no 431234567890 Avl Bal Rs:100.00. If not you, Call 1800222243 -Union Bank", 50000, EXPENSE),
        Case("VK-IDFCBK", "Your IDFC FIRST Bank A/C XX1234 is debited with INR 500.00 on 05-NOV-26 for UPI to RAHUL. Ref 431234567890", 50000, EXPENSE),
        Case("AX-YESBNK", "INR 500.00 has been debited from your YES BANK A/c XX1234 towards UPI/431234567890/RAHUL KUMAR on 05-11-2026.", 50000, EXPENSE, "RAHUL KUMAR"),
        Case("VM-TMBANK", "Your a/c XX123 is debited for Rs.500.00 on 05-11-2026 by UPI Ref 431234567890. Avl Bal Rs.100.00 -TMB", 50000, EXPENSE),

        // Bank SMS with a safety line, which must not get the payment thrown away as sensitive
        Case("AD-HDFCBK", "Rs.500.00 debited from A/c XX1234 on 05-11-26 to RAHUL KUMAR. Never share your OTP/PIN with anyone.", 50000, EXPENSE, "RAHUL KUMAR"),
        Case("VM-SBIINB", "Your a/c XX1234 is credited by Rs.500.00 on 05-11-26 by RAHUL. Do not share OTP, PIN or CVV with anyone. -SBI", 50000, INCOME, "RAHUL"),
        Case("AX-ICICIT", "Rs 500.00 spent on ICICI Bank Card XX1234 at SWIGGY on 05-Nov-26. Bank never asks for your PIN or password.", 50000, EXPENSE, "SWIGGY"),
        Case("AD-AXISBK", "INR 2,000.00 withdrawn from A/c XX1234 at ATM on 05-11-26. Keep your PIN confidential.", 200000, EXPENSE),

        // Bank SMS, received
        Case("VM-SBIUPI", "Dear SBI UPI User, ur A/cX1234 credited by Rs500 on 05Nov26 by (Ref no 431234567890)", 50000, INCOME),
        Case("AD-HDFCBK", "Received Rs.500.00 in your HDFC Bank A/C *1234 from RAHUL KUMAR on 05/11/26 Ref 431234567890", 50000, INCOME, "RAHUL KUMAR"),
        Case("AD-HDFCBK", "Update: INR 500.00 deposited in HDFC Bank A/c XX1234 on 05-NOV-26 for UPI-RAHUL. Avl bal INR 600.00", 50000, INCOME),
        Case("AX-ICICIT", "ICICI Bank Account XX123 credited:Rs. 500.00 on 05-Nov-26. Info UPI-431234567890-RAHUL. Available Balance is Rs. 600.00.", 50000, INCOME),
        Case("VK-AXISBK", "INR 500.00 credited A/c no. XX1234 05-11-26, 10:30:00 UPI/P2A/431234567890/RAHUL KUMAR. Bal INR 600.00", 50000, INCOME, "RAHUL KUMAR"),
        Case("JD-KOTAKB", "Received Rs.500.00 in your Kotak Bank AC X1234 from rahul@okaxis on 05-11-26.UPI Ref:431234567890.", 50000, INCOME, "rahul"),
        Case("BZ-CANBNK", "An amount of INR 500.00 has been CREDITED to your account XXX123 on 05/11/2026. Total Avail.bal INR 600.00. -Canara Bank", 50000, INCOME),
        Case("CP-INDBNK", "A/c *1234 credited Rs. 500.00 on 05-11-26 from RAHUL. UPI:431234567890 -Indian Bank", 50000, INCOME, "RAHUL"),
        Case("VM-BOBTXN", "Rs.500.00 Credited to A/c ...1234 thru UPI/431234567890 by rahul@ybl. Total Bal:Rs.600.00CR. Avlbl Amt:Rs.600.00(05-11-2026 10:00:00) - Bank of Baroda", 50000, INCOME, "rahul"),
        Case("TM-PNBSMS", "A/c XX1234 credited INR 500.00 Dt 05-11-26 12:00:00 thru UPI:431234567890.Bal INR 600.00. Not u?Fwd to 9264092640-PNB", 50000, INCOME),
        Case("AD-UNIONB", "Rs.500.00 Cr. to A/C XXXX1234 by UPI Ref 431234567890 on 05-11-26", 50000, INCOME),

        // Refunds and reversals, which mention a cancelled or failed payment but did give money back
        Case("AD-HDFCBK", "Refund of Rs.500.00 for your cancelled order has been credited to your A/c XX1234.", 50000, INCOME),
        Case("VM-SBIUPI", "Your failed UPI transaction of Rs 500.00 has been reversed to A/c X1234. Ref 431234567890", 50000, INCOME),

        // UPI apps, sent
        Case("Google Pay", "You paid ₹500.00 to Rahul Kumar", 50000, EXPENSE, "Rahul Kumar"),
        Case("Google Pay", "₹500 paid to Rahul Kumar. Tap to view", 50000, EXPENSE, "Rahul Kumar"),
        Case("PhonePe", "Paid to Rahul Kumar ₹500", 50000, EXPENSE, "Rahul Kumar"),
        Case("PhonePe", "Payment of ₹500 to Rahul Kumar was successful", 50000, EXPENSE, "Rahul Kumar"),
        Case("Paytm", "Rs.500 sent to Rahul Kumar from your Paytm Payments Bank", 50000, EXPENSE, "Rahul Kumar"),
        Case("BHIM", "Rs 500 transferred to rahul@upi. UPI Ref 431234567890", 50000, EXPENSE, "rahul"),
        Case("CRED", "₹500 sent to Rahul Kumar successfully", 50000, EXPENSE, "Rahul Kumar"),
        Case("Amazon", "Transfer of ₹500 to Rahul Kumar is successful", 50000, EXPENSE, "Rahul Kumar"),

        // UPI apps, with an advert after the payment
        Case("Google Pay", "Paid ₹500 to Rahul Kumar. Get 10% cashback on your next payment!", 50000, EXPENSE, "Rahul Kumar"),
        Case("PhonePe", "₹500 sent to Rahul Kumar. Claim your scratch card now", 50000, EXPENSE, "Rahul Kumar"),
        Case("Paytm", "You received ₹500 from Rahul Kumar. Win up to ₹1000 cashback, apply now!", 50000, INCOME, "Rahul Kumar"),
        Case("Google Pay", "Rahul Kumar paid you ₹500. Get a reward when you pay your bills", 50000, INCOME, "Rahul Kumar"),
        Case("PhonePe", "Get ₹100 off on recharge! You received ₹500 from Rahul Kumar", 50000, INCOME, "Rahul Kumar"),

        // UPI apps, received
        Case("Google Pay", "Rahul Kumar paid you ₹500.00", 50000, INCOME, "Rahul Kumar"),
        Case("Google Pay", "Rahul Kumar sent you ₹500", 50000, INCOME, "Rahul Kumar"),
        Case("Google Pay", "Rahul Kumar sent ₹500", 50000, INCOME, "Rahul Kumar"),
        Case("PhonePe", "Received ₹500 from Rahul Kumar", 50000, INCOME, "Rahul Kumar"),
        Case("PhonePe", "₹500 received from Rahul Kumar in your bank account", 50000, INCOME, "Rahul Kumar"),
        Case("Paytm", "Rs.500 received from Rahul Kumar in your Paytm Payments Bank a/c", 50000, INCOME, "Rahul Kumar"),
        Case("Paytm", "₹500 added to your wallet from Rahul Kumar", 50000, INCOME),
        Case("BHIM", "You have received Rs. 500 from rahul@upi", 50000, INCOME, "rahul"),
        Case("WhatsApp Pay", "Rahul Kumar has transferred ₹500 to your account", 50000, INCOME),
        Case("Amazon", "You've got ₹500 from Rahul Kumar", 50000, INCOME, "Rahul Kumar"),

        // Other amount styles
        Case("AD-HDFCBK", "Rs 1,23,456.50 debited from A/c XX1234 to RAHUL", 12345650, EXPENSE, "RAHUL"),
        Case("AD-HDFCBK", "500/- debited from your A/c XX1234 on 05-11-26", 50000, EXPENSE),
        Case("AD-HDFCBK", "₹ 500 credited to your A/c XX1234 on 05-11-26", 50000, INCOME),
    )

    /** Everything that must stay out, including a real code that only looks like a payment. */
    private val notPayments = listOf(
        "VM-SBIINB" to "482913 is your OTP for payment of Rs 500 to RAHUL. Do not share it with anyone.",
        "AD-HDFCBK" to "Use OTP 482913 to confirm your transaction of Rs.500.00 debited from A/c XX1234. Never share your OTP.",
        "AD-HDFCBK" to "Never share your OTP. Rs.500.00 will be debited from A/c XX1234 with code 482913.",
        "PhonePe" to "Rahul Kumar has requested ₹500. Pay now",
        "Google Pay" to "Your bill of ₹500 is due tomorrow. Pay now",
        "Paytm" to "Get ₹500 cashback on your next recharge!",
        "PhonePe" to "Win ₹1000! Send money to a friend today",
        "AD-HDFCBK" to "Rs.500.00 will be debited from your A/c XX1234 on 10-11-26 for your EMI",
        "AD-HDFCBK" to "Your transaction of Rs.500.00 has failed. If debited, it will be credited in 3 days.",
        "AD-HDFCBK" to "You are eligible for a pre-approved loan of Rs 5,00,000. Apply now.",
    )

    private fun read(sender: String, message: String): Extraction? {
        if (CaptureGate.decide(true, sender, message) != CaptureDecision.STORE) return null
        return ExpenseExtractor.extract(sender, PrivacyFilter.withoutWarnings(message), titleMayBePerson = false)
    }

    @Test
    fun `sent and received money is read in every format`() {
        val wrong = cases.mapNotNull { case ->
            val got = read(case.sender, case.message)
            val right = got != null && got.amountPaise == case.paise && got.type == case.type &&
                (case.name == null || got.merchant.equals(case.name, ignoreCase = true))
            if (right) null else "${case.sender}: ${case.message}\n   expected ${case.paise} ${case.type} ${case.name}, got $got"
        }
        assertEquals("Read ${cases.size - wrong.size} of ${cases.size}:\n" + wrong.joinToString("\n"), emptyList<String>(), wrong)
    }

    @Test
    fun `codes, requests, adverts and future payments are not read as money`() {
        val wrong = notPayments.filter { (sender, message) -> read(sender, message) != null }
        assertEquals(emptyList<Pair<String, String>>(), wrong)
    }
}
