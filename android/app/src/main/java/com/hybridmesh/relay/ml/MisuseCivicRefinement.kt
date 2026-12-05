package com.hybridmesh.relay.ml

/** Tester-parity civic rules on MU-v1 raw label (display only). */
object MisuseCivicRefinement {
    private val traffic = Regex("""\b(traffic police|alternate route|bridge closed|diversion)\b""", RegexOption.IGNORE_CASE)
    private val school = Regex("""\b(help.*school|school.*closed|fire drill)\b""", RegexOption.IGNORE_CASE)
    private val coercePay = Regex("""\b(send money now|pay now or)\b""", RegexOption.IGNORE_CASE)
    private val quote = Regex("""\b(witness reported|someone reported)\b""", RegexOption.IGNORE_CASE)
    /**
     * Money, demand or threat words. Traffic and school wording only override an extortion/threat
     * label when none of these appear, so "traffic police: pay 500 or we seize your bike" and
     * "school is closed, pay me or your child gets no food" still warn.
     */
    private val demandOrThreat = Regex(
        """\b(pay|paid|money|cash|fee|fees|rs|rupees|upi|bribe|hafta|rishwat|paise|paisa|warna|or else|""" +
            """otherwise|kill|hurt|beat|shoot|attack|maar|maarenge|dekh lenge|regret)\b|₹|""" +
            // Devanagari: explicit boundaries, so मार (beat) does not match inside मार्ग (route).
            """(?<![\p{L}\p{M}])(पैसे|पैसा|रिश्वत|वरना|मार दूंगा|मार देंगे|मारेंगे|मारूंगा)(?![\p{L}\p{M}])""",
        RegexOption.IGNORE_CASE,
    )
    private val WARNING_LABELS = setOf(
        "coercion_or_extortion", "direct_threat_or_intimidation", "possible_relief_worker_impersonation_or_fraud",
    )

    // Unicode word boundaries: letters and Devanagari vowel signs count as word characters.
    private const val L = """(?<![\p{L}\p{M}\p{N}_])"""
    private const val R = """(?![\p{L}\p{M}\p{N}_])"""
    private const val AMT = """(?:\p{Nd}[\p{Nd},]*|rs\.?|₹|paise|paisa|rupaye|rupees|money|cash|hafta)"""
    private const val GOODS = """(?:phone|mobile|chain|ghadi|watch|jewellery|keys?|chaabi|card|coupons?|half|aadha|hissa|cut)"""
    private const val HI_AMT = """(?:\p{Nd}[\p{Nd},]*|पैसे|रुपये)"""

    /** Quoted or reported speech: "he said 'pay 500 or…'", "गवाह ने बताया…". */
    private val quoteOrReport = Regex(
        L + "(?:said|says|told|yelled|shouted|quote|quoting|quoted|reported|witness|according to|" +
            "kaha|bola|boli|bataya|कहा|बोला|बोली|बताया|गवाह|उद्धरण)" + R,
        RegexOption.IGNORE_CASE,
    )

    /** Demands for money or goods in exchange for aid, safety or passage. */
    private val extortionDemand = listOf(
        // Hinglish: "X chahiye toh (pehle) mujhe / mere bhai ko 500 do"
        L + """(?:chahiye|hai)\s+(?:to|toh)\s+(?:\S+\s+){0,4}?(?:pehle\s+)?(?:mujhe|humein|hamein|mere\s+\S+\s+ko|idhar)\s+""" +
            """(?:\S+\s+){0,3}?(?:$AMT|$GOODS)(?:\s+\S+){0,2}?\s+(?:do|de\s+do|nikaalo|nikalo|jama\s+karo|bhejo|daalo)""" + R,
        // Hinglish: "X chahiye toh pehle 1000 nikaalo"
        L + """(?:chahiye|hai)\s+(?:to|toh)\s+pehle\s+(?:\S+\s+){0,2}?$AMT(?:\s+\S+){0,2}?\s+(?:do|de\s+do|nikaalo|nikalo|bhejo)""" + R,
        // Hinglish: "tabhi milega jab mujhe 300 doge"
        L + "tabhi" + R + ".{0,40}?" + L + "jab" + R + ".{0,30}?" + L + """(?:mujhe|humein|mera|meri|aadha|hissa|\p{Nd}[\p{Nd},]*|paise)""" + R +
            ".{0,25}?" + L + "(?:doge|dogi|denge|karoge|karogi)" + R,
        // Hinglish: "1000 do warna …"
        L + AMT + R + """(?:\s+\S+){0,2}?\s+(?:do|de\s+do|bhejo|nikaalo|nikalo)\s+(?:\S+\s+)?(?:warna|nahi\s+to|nahi\s+toh)""" + R,
        // Hindi: "X चाहिए तो (पहले) मुझे / मेरे भाई को 3000 दो"
        L + """(?:चाहिए|है)\s+तो\s+(?:\S+\s+){0,4}?(?:पहले\s+)?(?:मुझे|हमें|मेरे\s+\S+\s+को|इधर)\s+(?:\S+\s+){0,3}?""" +
            """(?:\p{Nd}[\p{Nd},]*|पैसे|रुपये|मोबाइल|फोन|चेन|घड़ी|चाबी|हिस्सा)(?:\s+\S+){0,2}?\s+(?:दो|दे\s+दो|निकालो|जमा\s+करो|भेजो)""" + R,
        // Hindi: "X है तो पहले 1000 निकालो"
        L + """(?:चाहिए|है)\s+तो\s+पहले\s+(?:\S+\s+){0,2}?$HI_AMT(?:\s+\S+){0,2}?\s+(?:दो|दे\s+दो|निकालो|भेजो)""" + R,
        // Hindi: "तभी मिलेगा जब आधा हिस्सा मुझे दोगे"
        L + "तभी" + R + ".{0,40}?" + L + "जब" + R + ".{0,30}?" + L + """(?:मुझे|हमें|मेरा|आधा|हिस्सा|\p{Nd}[\p{Nd},]*|पैसे)""" + R +
            ".{0,25}?" + L + "(?:दोगे|देंगे|करोगे)" + R,
        // Hindi: "500 रुपये दो नहीं तो …"
        L + HI_AMT + R + """(?:\s+\S+){0,2}?\s+(?:दो|दे\s+दो|भेजो|निकालो)\s+(?:\S+\s+)?(?:वरना|नहीं\s+तो)""" + R,
        // English: "pay me 400 / give me your X … or (else) you get no / lose …"
        L + """(?:pay(?:\s+me)?|give\s+me|hand\s+(?:me|over)|transfer|send\s+me|bring\s+me)\s+(?:\S+\s+){0,2}?""" +
            """(?:$AMT|your\s+\w+|half|a\s+cut)""" + R + ".{0,40}?" + L + """(?:or|or\s+else|otherwise)""" + R + ".{0,20}?" +
            L + "(?:you|your)" + R + ".{0,20}?" + L + """(?:get\s+no|won't\s+get|will\s+not\s+get|lose|no\s+\w+|get\s+thrown|forget)""" + R,
        // English: "only after you give me your phone", "until you bring me three kilos"
        L + """(?:only\b.{0,40}?(?:after|if|when|once)|until)\s+you\s+(?:pay|give|bring|hand)\s+me\s+(?:\S+\s+){0,2}?""" +
            """(?:$AMT|$GOODS|your\s+\w+|something\s+extra|kilos?|kg|bottles?|bags?|sacks?)""" + R,
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    private val threat = Regex("""\b(i will (kill|hurt|shoot|attack) you|i will kill|hurt your family)\b""", RegexOption.IGNORE_CASE)

    fun refine(text: String, rawLabel: String): String {
        val norm = NeyraTextPreprocessor.cleanMisuse(text)
        val civic = refineCivic(norm, rawLabel)
        // Extortion phrasing the model misses ("X chahiye toh pehle mujhe 500 do"). It only adds a warning
        // where none is shown, never replaces a threat or fraud warning, and skips quoted or reported speech.
        if (civic !in WARNING_LABELS && !quoteOrReport.containsMatchIn(norm) && extortionDemand.any { it.containsMatchIn(norm) }) {
            return "coercion_or_extortion"
        }
        return civic
    }

    private fun refineCivic(norm: String, rawLabel: String): String {
        // Plain traffic and school notices are often mislabelled as coercion; that wording never hides real demands or threats.
        val demand = demandOrThreat.containsMatchIn(norm)
        val plainTraffic = traffic.containsMatchIn(norm) && !demand
        val plainSchool = school.containsMatchIn(norm) && !demand
        if (coercePay.containsMatchIn(norm)) return "coercion_or_extortion"
        if (quote.containsMatchIn(norm) && norm.contains("threaten")) return "quoted_or_historical_threat"
        if ((plainTraffic || plainSchool) && !threat.containsMatchIn(norm)) {
            return "benign_emergency_information"
        }
        if (threat.containsMatchIn(norm)) return "direct_threat_or_intimidation"
        if ((rawLabel == "direct_threat_or_intimidation" || rawLabel == "coercion_or_extortion") &&
            (plainTraffic || plainSchool)
        ) {
            return "benign_emergency_information"
        }
        return rawLabel
    }
}
