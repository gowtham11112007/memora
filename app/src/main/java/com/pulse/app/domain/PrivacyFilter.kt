package com.pulse.app.domain

/**
 * Two jobs: decide if a message must be dropped, and mask long numbers in what we keep.
 * Word boundaries (\b) stop false hits such as "hotpot" matching "otp".
 */
object PrivacyFilter {
    private val sensitive = Regex(
        """\b(otp|m-?pin|pin|cvv|cvc|password|passcode|one[- ]time (password|passcode|code)|verification code|security code|login code)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val cardNumber = Regex("""\b(?:\d{4}[ -]){3}\d{4}\b""")
    private val mixedReference = Regex("""\b(?=(?:[A-Za-z]*\d){4})[A-Za-z0-9]{10,}\b""")
    private val longDigits = Regex("""\d{8,}""")

    fun isSensitive(text: String): Boolean = sensitive.containsMatchIn(text)

    private const val SECRET = """(?:otp|m-?pin|pin|cvv|cvc|password|passcode)"""
    private val warning = Regex(
        """(?:\b(?:never|do\s*not|don'?t|dont|not\s+to)\b[^.!\n]*?\b$SECRET\b|\b$SECRET\b[^.!\n]*?\b(?:confidential|secret|safe|private)\b)[^.!\n]*""",
        RegexOption.IGNORE_CASE,
    )
    private val codeLike = Regex("""\d{3,}""")

    /**
     * Banks end alerts with "Never share your OTP/PIN". That warns about a code, it doesn't hold one.
     * A clause with digits in it might hold a real code, so it always stays and gets the message dropped.
     */
    fun withoutWarnings(text: String): String =
        warning.replace(text) { if (codeLike.containsMatchIn(it.value)) it.value else "" }.trim()

    /** A finished payment whose only sensitive words are a safety warning. Anything else stays sensitive. */
    fun isPaymentWithWarning(title: String?, text: String): Boolean {
        val rest = withoutWarnings(text)
        return rest != text.trim() && !isSensitive("${title.orEmpty()} $rest") &&
            ExpenseExtractor.extract(title, rest, titleMayBePerson = false) != null
    }

    /** Replaces reference, card and phone numbers with bullets, keeping the last 4 characters. */
    fun mask(text: String): String =
        listOf(cardNumber, mixedReference, longDigits).fold(text) { current, pattern ->
            current.replace(pattern) { "••••" + it.value.takeLast(4) }
        }
}
