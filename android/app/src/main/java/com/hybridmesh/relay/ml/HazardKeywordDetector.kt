package com.hybridmesh.relay.ml

import java.text.Normalizer

/**
 * Heuristic hazard hints from English, Hinglish and Hindi keywords — not event verification.
 *
 * Hazard types follow experiments/disaster_classifier/multi_hazard/labels.py. Each keyword
 * match is judged on its own, so "no fire here, but the bridge collapsed" still reports the
 * collapse: a match is ignored when it is negated ("no fire", "aag nahi lagi"), in the same
 * clause as a drill or a denied rumour, or a figure of speech ("fire him", "flood of messages").
 *
 * Word boundaries are explicit Unicode lookarounds, not `\b`: `\b` differs between the JVM
 * (ASCII-only since JDK 19) and Android's ICU engine, and Devanagari vowel signs must count
 * as part of a word so that "लू" (heatwave) does not match inside "लूट" (looting).
 */
object HazardKeywordDetector {
    data class Result(
        val primaryHint: String,
        val evidence: String?,
        /** Hazards with at least one live mention, in labels.py order. */
        val hazards: List<String> = emptyList(),
        /** Hazards mentioned only in negated, drill, denied or figurative wording. */
        val suppressed: List<String> = emptyList(),
        /** A live traffic mention: jam, closed road, diversion ("no traffic today" does not count). */
        val traffic: Boolean = false,
    )

    const val UNKNOWN = "unknown_or_insufficient_information"
    const val NON_DISASTER = "non_disaster"

    private const val WORD = """\p{L}\p{M}\p{N}_"""
    private const val START = """(?<![$WORD])"""
    private const val END = """(?![$WORD])"""
    /** Rest of an inflected word, e.g. गिर → गिरी, गिरा; gir → giri, gira. */
    private const val TAIL = """[\p{L}\p{M}]*"""

    /** NFC, then drop nukta and fold chandrabindu into anusvara: बाढ़/बाढ, आँधी/आंधी match alike. */
    private fun foldDevanagari(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFC).replace("़", "").replace('ँ', 'ं')

    internal fun normalize(text: String): String =
        foldDevanagari(NeyraTextPreprocessor.cleanDisaster(text)).replace('’', '\'')

    private fun alt(vararg alternatives: String): String = alternatives.joinToString("|") { foldDevanagari(it) }

    private fun words(vararg alternatives: String): Regex =
        Regex("$START(?:${alt(*alternatives)})$END", RegexOption.IGNORE_CASE)

    private class Rule(val label: String, val pattern: Regex, val figurative: Regex? = null)

    /** Order matches labels.py; it decides [Result.primaryHint] when several hazards match. */
    private val rules = listOf(
        Rule(
            "flood",
            words(
                "flood", "floods", "flooded", "flooding", "floodwaters?", "flash floods?",
                "river (?:is )?overflowing", "river overflowed", "dam (?:has )?(?:burst|breached|broke|broken)",
                "embankment (?:has )?(?:breached|broke|broken)", "water (?:level )?(?:is )?rising",
                "water (?:has )?entered", "baadh", "baarh", "(?:paani|pani) bhar gaya", "(?:paani|pani) ghus$TAIL",
                "ghar(?:on)? (?:mein|me|main) (?:paani|pani)(?! (?:ki|ka|ke|ko|wala|supply|tanki))", "nadi (?:mein )?ufaan", "बाढ़", "पानी भर गया",
                "घर(?:ों)? में पानी(?! (?:की|का|के|को|वाला|सप्लाई|टंकी))", "नदी (?:में )?उफान", "बांध टूट$TAIL", "तटबंध टूट$TAIL", "जलस्तर बढ़$TAIL",
                // Descriptions without the word "flood"; each needs a place noun, so "water in the tap" stays quiet.
                "water (?:is |has |have )?(?:entering|entered|coming|come|came|getting|got|gushing|flowing) " +
                    "(?:in(?:to|side)? )?(?:(?:our|the|my|their|all|people's) )?" +
                    "(?:houses?|homes?|village|colony|streets?|shops?|buildings?|basement|area|camp)",
                "(?:houses?|homes?|roads?|streets?|village|fields?|crops|cars?|area|colony|town|city) " +
                    "(?:is |are |was |were |got |have been |has been )?(?:completely |fully |totally )?(?:under ?water|submerged)",
                "(?:knee|waist|chest|neck)[- ]deep water", "water (?:is |was )?(?:knee|waist|chest|neck)[- ]deep",
                "(?:burst|broke|overflowed) (?:its|their) banks", "stranded on (?:the |our |a )?(?:roof|rooftop|terrace)",
                "water level (?:is )?(?:going up|rising|increasing|has risen)",
                "(?:ghutno|ghutnon|kamar|chhati) tak (?:paani|pani)",
                "(?:gaon|gali|sadak|ghar|basti|shehar|mohalla|kuch|ilaka|area) (?:[\\p{L}]+ )?(?:paani|pani) (?:mein|me) d[o]?ob$TAIL",
                "nadi ka (?:paani|pani) (?:gaon|ghar|gali|basti|shehar)",
                "(?:घुटनों|कमर|छाती) तक पानी",
                "(?:गाँव|गली|सड़क|घर|बस्ती|शहर|मोहल्ला|कुछ|इलाका) (?:[\\p{L}\\p{M}]+ )?पानी में डूब$TAIL",
                "नदी का पानी (?:गाँव|घर|गली|बस्ती|शहर)",
            ),
            figurative = words(
                "flood(?:s|ed|ing)? of",
                "flood(?:s|ed|ing)? with (?:messages|calls|emails|texts|requests|orders|complaints|questions|wishes|" +
                    "likes|comments|notifications|love|memories|tears|people|tourists|applications)",
                "flood(?:ing)? (?:the|my|our|your) (?:chat|group|inbox|phone|feed|timeline|dms?)",
                "under ?water (?:stress|damage|shortage|supply|bills?|tanks?|pipes?|charges)",
            ),
        ),
        Rule(
            "earthquake",
            words(
                "earthquakes?", "quake", "tremors?", "aftershocks?", "bhukamp", "bhookamp", "bhukump",
                "bhuchal", "bhoochal", "dharti hil$TAIL", "zameen hil$TAIL", "भूकंप", "भूकम्प", "भूचाल",
                "धरती हिल$TAIL", "ज़मीन हिल$TAIL",
                // Shaking needs a ground/building subject, so "hands shaking" and "dil hil gaya" stay quiet.
                "(?:ground|earth|building|whole building|house|floor|walls?) (?:is |was |were |are |started |began |kept )?" +
                    "(?:shaking|shook|trembling|trembled|swaying|swayed)",
                "(?:strong|massive|big|heavy|violent) (?:jolts?|shaking|tremors?)",
                "(?:zameen|dharti|building|imarat|ghar|makaan|makan) (?:hil|hilne|kaanp|kanp)$TAIL",
                "(?:tez|zor ke|zordar|zabardast) jhatke",
                "(?:ज़मीन|धरती|इमारत|घर|मकान) (?:हिल|हिलने|काँप|कांप)$TAIL", "(?:तेज़|ज़ोरदार|ज़ोर के) झटके",
            ),
            figurative = words(
                "(?:ground|earth|building|whole building|house|floor|walls?) (?:is |was |were |are |started |began |kept )?" +
                    "(?:shaking|shook|trembling|trembled|swaying|swayed) with (?:music|laughter|joy|bass|excitement|cheers|noise|the music)",
            ),
        ),
        Rule(
            "fire",
            words(
                "fire", "fires", "on fire", "caught fire", "flames", "blaze", "wildfire", "forest fire",
                "smoke in (?:the )?(?:building|house|room|kitchen)",
                "(?:house|building|shop|factory|car|bus) (?:is )?burning", "aag", "आग", "आगजनी",
            ),
            figurative = words(
                "fire (?:him|her|them|me|you|us|everyone|somebody|someone|" +
                    "the (?:staff|manager|employees?|driver|guard|maid|cook))",
                "fire (?:station|extinguishers?|exits?|safety|insurance|place|wood|works|away|off)",
                "fire (?:a|the) (?:gun|shot|weapon|question|email)", "cease ?fire", "open fire", "under fire", "fire (?:and rescue|services?|department|dept)",
            ),
        ),
        Rule(
            "landslide_or_mudslide",
            words(
                "landslides?", "landslips?", "mudslides?", "rock ?falls?", "bhuskhalan", "bhooskhalan",
                "pahad (?:gir|khisak|dhans)$TAIL", "भूस्खलन", "पहाड़ (?:गिर|खिसक|धंस)$TAIL", "चट्टान(?:ें)? गिर$TAIL",
            ),
        ),
        Rule(
            "cyclone_or_hurricane",
            words(
                "cyclones?", "cyclonic storm", "hurricanes?", "typhoons?", "chakravat", "chakrawat",
                "samudri (?:toofan|tufan)", "चक्रवात", "चक्रवाती", "समुद्री तूफ़ान", "समुद्री तूफान",
            ),
        ),
        Rule(
            "severe_storm_or_high_winds",
            words(
                "storm", "storms", "thunderstorms?", "severe storm", "dust ?storm", "hail ?storm", "tornado(?:es)?",
                "(?:high|strong|heavy) winds?", "lightning strike", "struck by lightning", "toofan", "tufan",
                "toofaan", "tufaan", "aandhi", "bijli gir$TAIL", "ole gir$TAIL", "तूफ़ान", "तूफान", "आंधी",
                "ओलावृष्टि", "ओले गिर$TAIL", "बिजली गिर$TAIL",
            ),
            figurative = words("storm of", "by storm", "storm in a teacup"),
        ),
        Rule(
            "heavy_rain_or_waterlogging",
            words(
                "heavy rains?", "heavy rainfall", "torrential rains?", "cloud ?burst", "water ?logging",
                "water-?logged", "(?:bhari|tez|bahut tez) (?:baarish|barish)", "mo?osladhar",
                "badal (?:fata|phata|fat|phat)$TAIL", "jal ?bharav", "भारी बारिश", "भारी वर्षा", "तेज़ बारिश",
                "मूसलाधार", "बादल फट$TAIL", "जलभराव", "जल भराव",
            ),
        ),
        Rule(
            "tsunami",
            words("tsunamis?", "sunami", "tidal wave", "सुनामी", "सूनामी"),
            figurative = words("tsunami of"),
        ),
        Rule(
            "drought_or_water_shortage",
            words(
                "drought", "droughts", "water shortage", "water crisis", "water scarcity", "famine",
                "(?:sookha|sukha) (?:pad|padh)$TAIL", "akaal pad$TAIL", "(?:paani|pani) ki (?:kami|killat)",
                "सूखा पड़$TAIL", "सूखे की", "सूखाग्रस्त", "अकाल", "पानी की (?:कमी|किल्लत)", "जल संकट",
            ),
        ),
        Rule(
            "extreme_heat_or_heatwave",
            words(
                "heat ?waves?", "heat ?stroke", "sun ?stroke", "extreme heat", "scorching heat",
                "(?:loo|lu) (?:chal|lag)$TAIL", "garmi se (?:behosh|maut|mar)$TAIL", "लू", "हीटवेव",
                "भीषण गर्मी", "गर्मी से (?:मौत|बेहोश)",
            ),
        ),
        Rule(
            "extreme_cold_or_snowstorm",
            words(
                "cold ?waves?", "cold snap", "snow ?storms?", "blizzards?", "avalanches?", "heavy snow(?:fall)?",
                "frostbite", "hypothermia", "freezing cold", "(?:sheet|shit) ?lehar", "himskhalan", "शीतलहर",
                "शीत लहर", "हिमस्खलन", "बर्फ़ीला तूफ़ान", "भारी बर्फ़बारी",
            ),
        ),
        Rule(
            "building_collapse_or_structural_failure",
            words(
                "building collapse",
                "(?:building|house|home|roof|wall|bridge|ceiling|structure|tower|flyover|school|hospital|floor|" +
                    "balcony|staircase|dam|tunnel|mine)s? (?:has |have |had |just )?" +
                    "(?:collapsed|caved in|fell down|came down|crashed down)",
                "collapsed (?:building|house|roof|wall|bridge)",
                "(?:imarat|imaarat|makaan|makan|ghar|chhat|deewar|diwar|pul) (?:gir|dhah|dheh)$TAIL", "pul toot$TAIL",
                "(?:इमारत|मकान|घर|छत|दीवार|पुल) (?:गिर|ढह)$TAIL", "पुल टूट$TAIL",
            ),
        ),
        Rule(
            "industrial_or_chemical_accident",
            words(
                "gas (?:leak|leaks|leaked|leakage|leaking)", "chemical (?:leak|spill|fire|explosion)",
                "(?:toxic|poisonous) (?:gas|fumes|smoke)", "(?:ammonia|chlorine|radiation) leak", "oil spill",
                "(?:factory|boiler|cylinder|reactor|plant) (?:blast|explosion|exploded|burst)", "explosion",
                "blast at (?:the )?(?:factory|plant|mine|godown)", "(?:dhamaka|blast) hua", "zor ka dhamaka",
                "gas leak ho$TAIL", "(?:jahreeli|jahrili|zehreeli|zehrili|zahrili) gas", "cylinder (?:phat|fat)$TAIL",
                "गैस (?:रिसाव|लीक)", "ज़हरीली गैस", "धमाका हुआ", "धमाके", "विस्फोट", "सिलेंडर फट$TAIL",
            ),
        ),
        Rule(
            "transport_accident",
            words(
                "(?:road|car|bus|train|truck|lorry|bike|motorcycle|scooter|auto|highway|boat|ferry|plane|tractor) " +
                    "(?:accident|crash|collision)",
                "(?:accident|crash|collision) (?:on|at|near) (?:the )?" +
                    "(?:highway|road|main road|bridge|flyover|crossing|chowk|junction|expressway|signal)",
                "train derail(?:ed|ment)?", "derailed", "derailment", "(?:bus|truck|vehicle|car|tractor) overturned",
                "(?:boat|ferry) capsized", "capsized", "plane crash", "pile-? ?up",
                "accident (?:ho gaya|hogaya|hua|ho gayi)", "(?:gaadi|gadi|bus|naav|nav|truck) palat$TAIL",
                "durghatna", "haadsa", "hadsa", "दुर्घटना", "हादसा", "पटरी से उतर$TAIL", "(?:बस|नाव|गाड़ी|ट्रक) पलट$TAIL",
            ),
        ),
    )

    /** Clause breaks: punctuation, the danda, and "but"-type conjunctions. */
    private val clauseBreak = Regex(
        """[.!?;:,।|\n]+|$START(?:but|however|lekin|magar|लेकिन|मगर)$END""",
        RegexOption.IGNORE_CASE,
    )

    private val drill = words(
        "drills?", "mock drills?", "mock exercise", "evacuation (?:exercise|practice)", "rehearsal",
        "abh?yaa?s", "अभ्यास", "ड्रिल", "मॉक",
    )
    private val denial = words(
        "hoax", "rumou?rs?", "fake news", "fake message", "false alarm", "false alert", "not true", "untrue",
        "is fake", "afwaa?h", "afvah", "jhoothi khabar", "galat khabar", "अफ़वाह", "झूठी खबर", "गलत खबर",
        // Stale forwards: "that dam-burst voice note is old audio from 2019".
        "old (?:audio|video|message|msg|news|clip|photo|voice note)", "(?:purana|puraana) hai", "पुराना है",
        "stop forwarding", "(?:mat|na) forward", "forward (?:mat|na) karo", "दोबारा न भेजें",
    )

    /** "no fire", "not a flood", "no sign of smoke": the clause text just before a match ends with this. */
    private val negationBefore = Regex(
        "$START(?:no|not|never|without|zero|isn't|wasn't|aren't|weren't|nahi|nahin)" +
            "(?:\\s+(?:sign|signs|risk|threat|chance|news|reports?|trace|danger)\\s+of)?" +
            "(?:\\s+(?:a|an|the|any|major|big|real|actual|serious|more|much|such))?\\s+$",
        RegexOption.IGNORE_CASE,
    )

    /** "aag nahi lagi", "बाढ़ नहीं आई": but not "aag nahi bujhi" (fire not out = still burning). */
    private val negationAfter = Regex(
        "^\\s+(?:(?:to|toh|abhi|yahan|yaha|koi|bhi|aayi|aaya|ayi|aya|lagi|laga|hai|hua|hui|" +
            alt("तो|अभी|यहाँ|यहां|कोई|भी|आई|आया|लगी|लगा|है|हुआ|हुई") + ")\\s+){0,2}" +
            "(?:nahi|nahin|nai|" + alt("नहीं|नही") + ")$END" +
            "(?!\\s+(?:bujh|ruk|utr|tham|kam|" + alt("बुझ|रुक|उतर|थम|कम") + "))",
        RegexOption.IGNORE_CASE,
    )

    /**
     * Traffic advisories. "traffic police" alone is not one ("traffic police asked me for money"),
     * nor is "jam" without a place or verb ("jam and bread") or "jammed" ("signal is jammed").
     */
    private val traffic = words(
        "traffic (?:jam|jams|is heavy|is bad|stuck|block|blocked|congestion|at|near|on|in|towards|till|everywhere)",
        "(?:heavy|bad|huge|massive) (?:traffic|jam)", "jam (?:near|at|on|in|till|from)", "traffic jam",
        "(?:road|roads|street|highway|bridge|route|lane|flyover|underpass|chowk|junction|expressway) " +
            "(?:is |are |has been |have been )?(?:closed|blocked|jammed|shut|band)",
        "(?:alternate|alternative|other) route", "diversion", "detour", "(?:vehicles?|cars?|buses|trucks|traffic) (?:are |is )?stuck",
        "jam (?:laga|lagi|lag gaya|lag gayi|lag raha)", "(?:raasta|rasta|sadak|road|marg) band",
        "(?:chowk|road|sadak|highway|pul|bazaar|market|signal|crossing) (?:pe|par|per|mein|me) (?:bahut |kaafi |bhari )?(?:jam|traffic)",
        "traffic (?:bahut|zyada|jyada|hai)",
        "(?:रास्ता|सड़क|मार्ग|रोड|पुल) बंद", "जाम लग$TAIL", "ट्रैफ़िक जाम",
        "(?:चौक|सड़क|रोड|हाईवे|पुल|बाज़ार|चौराहे|चौराहा) (?:पर|पे|में) (?:बहुत |भारी )?(?:जाम|ट्रैफ़िक|ट्रैफिक)",
        "(?:ट्रैफ़िक|ट्रैफिक) (?:है|बहुत|जाम)", "भारी (?:जाम|ट्रैफ़िक|ट्रैफिक)",
    )

    /** Routing wording that keeps the old "traffic routing" hint but is not itself a traffic advisory. */
    private val routing = words("traffic police", "road closed", "lane closed")

    /** Not negated right before ("no traffic", "no fire") or right after ("aag nahi lagi"). */
    private fun isLive(clause: Clause, match: MatchResult): Boolean =
        !negationBefore.containsMatchIn(clause.text.substring(0, match.range.first)) &&
            !negationAfter.containsMatchIn(clause.text.substring(match.range.last + 1))

    private class Clause(val text: String, val drill: Boolean, val denied: Boolean)

    fun detect(text: String): Result {
        val norm = normalize(text)
        if (norm.isBlank()) return Result(UNKNOWN, null)

        val live = linkedMapOf<String, String>()
        val ignored = linkedMapOf<String, String>()
        var sawDrill = false
        for (clause in clauses(norm)) {
            sawDrill = sawDrill || clause.drill
            val claimed = mutableListOf<IntRange>()
            // Longest phrase first, so "snow storm" counts as cold, not as a plain storm.
            val matches = rules.flatMap { rule -> rule.pattern.findAll(clause.text).map { rule to it }.toList() }
                .sortedByDescending { (_, m) -> m.value.length }
            for ((rule, match) in matches) {
                if (claimed.any { it.first <= match.range.last && match.range.first <= it.last }) continue
                claimed += match.range
                val reason = when {
                    rule.figurative?.findAll(clause.text)?.any { it.range.first <= match.range.last && match.range.first <= it.range.last } == true ->
                        "figurative"
                    clause.drill -> "drill"
                    clause.denied -> "denied"
                    !isLive(clause, match) -> "negated"
                    else -> null
                }
                if (reason == null) live.putIfAbsent(rule.label, match.value) else ignored.putIfAbsent(rule.label, reason)
            }
        }

        val traffic = clauses(norm).any { clause -> !clause.denied && this.traffic.findAll(clause.text).any { isLive(clause, it) } }

        val order = rules.map { it.label }
        val hazards = live.keys.sortedBy(order::indexOf)
        val suppressed = (ignored.keys - live.keys).sortedBy(order::indexOf)
        if (hazards.isNotEmpty()) return Result(hazards.first(), live.getValue(hazards.first()), hazards, suppressed, traffic)
        if (suppressed.isNotEmpty()) {
            val reasons = suppressed.map(ignored::getValue)
            return when {
                "drill" in reasons -> Result(NON_DISASTER, "drill", suppressed = suppressed, traffic = traffic)
                "negated" in reasons || "denied" in reasons -> Result(UNKNOWN, "negated", suppressed = suppressed, traffic = traffic)
                else -> Result(NON_DISASTER, "figure of speech", suppressed = suppressed, traffic = traffic)
            }
        }
        if (sawDrill) return Result(NON_DISASTER, "drill", traffic = traffic)
        if (traffic || routing.containsMatchIn(norm)) return Result(NON_DISASTER, "traffic routing", traffic = traffic)
        if (norm.contains("help") && norm.contains("school")) return Result(NON_DISASTER, "school help")
        return Result(UNKNOWN, null)
    }

    private fun clauses(norm: String): List<Clause> =
        norm.split(clauseBreak).map { it.trim() }.filter { it.isNotEmpty() }
            .map { Clause(it, drill.containsMatchIn(it), denial.containsMatchIn(it)) }

    /** Every hazard label this detector can report, in labels.py order. */
    val hazardLabels: List<String> get() = rules.map { it.label }
}
