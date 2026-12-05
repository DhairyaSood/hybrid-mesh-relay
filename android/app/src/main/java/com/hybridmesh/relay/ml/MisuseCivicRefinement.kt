package com.hybridmesh.relay.ml

/** Tester-parity civic rules on MU-v1 raw label (display only). */
object MisuseCivicRefinement {
    private val traffic = Regex("""\b(traffic police|alternate route|bridge closed|diversion)\b""", RegexOption.IGNORE_CASE)
    private val school = Regex("""\b(help.*school|school.*closed|fire drill)\b""", RegexOption.IGNORE_CASE)
    private val coercePay = Regex("""\b(send money now|pay now or)\b""", RegexOption.IGNORE_CASE)
    private val quote = Regex("""\b(witness reported|someone reported)\b""", RegexOption.IGNORE_CASE)
    /**
     * Money, demand or threat words. Traffic wording only overrides an extortion/threat label
     * when none of these appear, so "traffic police: pay 500 or we seize your bike" still warns.
     */
    private val demandOrThreat = Regex(
        """\b(pay|paid|money|cash|fee|fees|rs|rupees|upi|bribe|hafta|rishwat|paise|paisa|warna|or else|""" +
            """otherwise|kill|hurt|beat|shoot|attack|maar|maarenge|dekh lenge|regret)\b|₹|""" +
            // Devanagari: explicit boundaries, so मार (beat) does not match inside मार्ग (route).
            """(?<![\p{L}\p{M}])(पैसे|पैसा|रिश्वत|वरना|मार दूंगा|मार देंगे|मारेंगे|मारूंगा)(?![\p{L}\p{M}])""",
        RegexOption.IGNORE_CASE,
    )
    private val threat = Regex("""\b(i will (kill|hurt|shoot|attack) you|i will kill|hurt your family)\b""", RegexOption.IGNORE_CASE)

    fun refine(text: String, rawLabel: String): String {
        val norm = NeyraTextPreprocessor.cleanMisuse(text)
        // Plain traffic notices are often mislabelled as coercion; traffic wording never hides real demands or threats.
        val plainTraffic = traffic.containsMatchIn(norm) && !demandOrThreat.containsMatchIn(norm)
        if (coercePay.containsMatchIn(norm)) return "coercion_or_extortion"
        if (quote.containsMatchIn(norm) && norm.contains("threaten")) return "quoted_or_historical_threat"
        if ((plainTraffic || school.containsMatchIn(norm)) && !threat.containsMatchIn(norm)) {
            return "benign_emergency_information"
        }
        if (threat.containsMatchIn(norm)) return "direct_threat_or_intimidation"
        if ((rawLabel == "direct_threat_or_intimidation" || rawLabel == "coercion_or_extortion") &&
            (plainTraffic || school.containsMatchIn(norm))
        ) {
            return "benign_emergency_information"
        }
        return rawLabel
    }
}
