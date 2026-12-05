package com.hybridmesh.relay.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Keyword hazard rules for every labels.py hazard, and the chips they produce with the shipped models. */
class HazardAlertsTest {
    private val classifier = MessageLocalClassifier.fromJson { File("src/main/assets/$it").readText() }

    private fun hazards(text: String) = HazardKeywordDetector.detect(text).hazards
    private fun chip(text: String) = AdvisoryPresentation.chipText(classifier.classify(text))

    private val live = mapOf(
        "flood" to listOf("Flood water entering homes", "Flash flood in the valley", "gaon mein baadh aa gayi", "ghar mein paani bhar gaya", "गाँव में बाढ़ आ गई है", "नदी में उफान है"),
        "earthquake" to listOf("Strong earthquake just now", "felt tremors again", "abhi bhukamp aaya", "dharti hil rahi hai", "भूकंप के झटके महसूस हुए"),
        "fire" to listOf("Fire in the building.", "the shop is on fire", "market mein aag lagi hai", "घर में आग लग गई"),
        "landslide_or_mudslide" to listOf("Landslide blocked the road", "pahad khisak gaya", "भूस्खलन से रास्ता बंद"),
        "cyclone_or_hurricane" to listOf("Cyclone expected to hit the coast tonight", "chakravat aa raha hai", "चक्रवात तट से टकराएगा"),
        "severe_storm_or_high_winds" to listOf("Thunderstorm with strong winds", "bahut tez aandhi chal rahi hai", "आँधी से पेड़ गिर गए", "बिजली गिरी खेत में"),
        "heavy_rain_or_waterlogging" to listOf("Heavy rain all night, streets waterlogged", "bhari barish ho rahi hai", "बादल फटा है पहाड़ पर", "सड़क पर जलभराव"),
        "tsunami" to listOf("Tsunami warning for the coast", "सुनामी की चेतावनी"),
        "drought_or_water_shortage" to listOf("Severe water shortage in the camp", "gaon mein paani ki killat hai", "इस साल सूखा पड़ा है"),
        "extreme_heat_or_heatwave" to listOf("Heatwave, two people fainted", "bahar loo chal rahi hai", "बाहर लू चल रही है"),
        "extreme_cold_or_snowstorm" to listOf("Avalanche hit the road", "sheet lehar se log bimar", "शीतलहर से ठंड बढ़ी"),
        "building_collapse_or_structural_failure" to listOf("The roof collapsed in block C", "purani imarat gir gayi", "पुरानी इमारत गिर गई"),
        "industrial_or_chemical_accident" to listOf("Gas leak at the factory", "cylinder blast in the market", "फैक्ट्री में गैस रिसाव"),
        "transport_accident" to listOf("Bus accident on the highway", "train derailed near the station", "naav palat gayi", "सड़क हादसा हुआ"),
    )

    @Test
    fun everyLabelsPyHazardHasKeywords() {
        val labelsPy = File("../../experiments/disaster_classifier/multi_hazard/labels.py").readText()
        val real = Regex("\"([a-z_]+)\"").findAll(labelsPy).map { it.groupValues[1] }.toList() -
            setOf("non_disaster", "other_disaster_or_emergency", "unknown_or_insufficient_information")
        assertEquals(real, HazardKeywordDetector.hazardLabels)
        assertEquals(real.toSet(), live.keys)
    }

    @Test
    fun hazardsInEnglishHinglishAndHindi() {
        for ((label, texts) in live) for (text in texts) {
            assertTrue("'$text' -> ${hazards(text)}, wanted $label", label in hazards(text))
        }
    }

    @Test
    fun everyHazardShowsAChip() {
        for ((label, texts) in live) for (text in texts) {
            val chip = chip(text)
            assertTrue("'$text' ($label) chip=$chip", chip != null && "-related" in chip)
        }
    }

    @Test
    fun falseAlarmsShowNoChip() {
        listOf(
            "fire him", "please fire the manager", "The fire drill is tomorrow.", "fire drill tomorrow",
            "no fire here", "there is no fire", "flood of messages", "my phone got a flood of messages",
            "no flooding here", "there is no flood here", "baadh nahi aayi", "यहाँ बाढ़ नहीं है",
            "earthquake drill at 10", "the cyclone news is a rumour", "ceasefire announced", "fire station is near the market",
            "hi", "hello", "good morning", "how are you", "kaise ho", "नमस्ते", "मैं ठीक हूँ",
            // DC-T2 alone says flood / earthquake for these; only keyword hazards make a chip.
            "need food and water", "Need food and water at camp 3", "the boat is in the water", "rice should be soaked in water",
            "Food and medicine needed at camp 3, two injured",
        ).forEach { assertNull(it, chip(it)) }
        // DC-T2 alone says earthquake; the only chip is the traffic one (Part C), with no hazard and no warning.
        assertEquals("Traffic advisory", chip("Bridge closed for inspection; footpath still open until 6pm."))
    }

    /** Flood and earthquake described without the words "flood" / "earthquake". */
    @Test
    fun floodAndEarthquakeDescriptions() {
        listOf(
            "water entering our houses", "water has come inside the house", "our street is under water",
            "the whole village is underwater", "knee deep water on the road", "the river has burst its banks",
            "we are stranded on the roof, water everywhere", "houses submerged near the river", "water level is going up fast",
            "ghar mein paani aa gaya", "gali mein ghutno tak paani hai", "pura gaon paani mein doob gaya",
            "nadi ka paani gaon mein aa gaya", "घरों में पानी आ गया है", "गली में घुटनों तक पानी है",
            "पूरा गाँव पानी में डूब गया", "सड़क पानी में डूबी है",
        ).forEach { assertEquals(it, listOf("flood"), hazards(it)) }
        listOf(
            "ground is shaking", "the ground shook for 30 seconds", "the building is shaking", "house was shaking, we ran outside",
            "strong jolts felt in the city", "zameen kaanp rahi hai", "building hil rahi hai", "ghar hil gaya, sab bahar bhaage",
            "tez jhatke mehsoos hue", "धरती काँप रही है", "इमारत हिल रही है", "तेज़ झटके महसूस हुए",
        ).forEach { assertEquals(it, listOf("earthquake"), hazards(it)) }
    }

    @Test
    fun waterAndShakingLookAlikesAreNotHazards() {
        listOf(
            "water is coming in the tap now", "paani aa gaya tap mein", "ghar mein paani ki tanki khali hai", "ghar me pani nahi aa raha",
            "घर में पानी की टंकी भर दो", "crops are under water stress this season", "he is in deep water with his boss",
            "my hands are shaking from the cold", "shaking hands with the minister", "my phone keeps shaking on silent",
            "the house is shaking with music lol", "dil hil gaya yeh sunke", "he got a jolt from the switch",
        ).forEach { assertTrue("$it -> ${hazards(it)}", hazards(it).isEmpty()) }
    }

    @Test
    fun serviceNamesAndStaleForwardsAreNotHazards() {
        assertEquals(
            listOf("severe_storm_or_high_winds"),
            hazards("Fire and rescue advisory: avoid parking on flyover during high winds."),
        )
        assertTrue(hazards("That viral voice note claiming the dam burst is old audio from 2019, please stop forwarding.").isEmpty())
        assertTrue(hazards("वायरल 'बांध टूटा' संदेश पुराना है, कृपया दोबारा न भेजें।").isEmpty())
    }

    @Test
    fun negationDoesNotHideAnotherHazard() {
        assertEquals(listOf("building_collapse_or_structural_failure"), hazards("No fire here, but the bridge collapsed"))
        assertEquals(listOf("fire"), hazards("not a flood, it is a fire"))
        assertEquals(listOf("fire"), hazards("no flooding here but fire in block B"))
        assertEquals(listOf("flood"), hazards("aag nahi lagi lekin baadh aa gayi"))
        assertEquals(listOf("earthquake"), hazards("fire drill cancelled. real earthquake now"))
        // DC-T2 says flood for "no flooding"; the chip must keep the fire and drop the negated flood.
        assertEquals("Fire-related · advisory", chip("no flooding here but fire in block B"))
    }

    @Test
    fun wordsContainingHazardWordsAreNotHazards() {
        // Keyword level only: DC-T2 alone still says earthquake for "ceasefire announced" (known model issue).
        listOf("ceasefire announced", "fireworks tonight", "floodlights are on", "brainstorm at 5", "loot at the shop")
            .forEach { assertTrue(it, hazards(it).isEmpty()) }
    }

    @Test
    fun stillBurningIsNotNegation() {
        assertEquals(listOf("fire"), hazards("aag abhi tak nahi bujhi"))
    }

    @Test
    fun hindiWordBoundaries() {
        // लू (heatwave) must not match inside लूट (looting); आग not inside आगे (ahead).
        assertTrue(hazards("दुकान में लूट हुई").isEmpty())
        assertTrue(hazards("आगे बढ़ो").isEmpty())
        assertEquals(listOf("extreme_heat_or_heatwave"), hazards("लू से बचें"))
        // Nukta written precomposed (U+095D) or as ढ + ़ (U+0922 U+093C), and without it.
        listOf("बाढ़", "बाढ़", "बाढ").forEach {
            assertEquals("$it", listOf("flood"), hazards("$it आई है"))
        }
        // Chandrabindu and anusvara spellings of आँधी.
        assertEquals(listOf("severe_storm_or_high_winds"), hazards("आंधी आई"))
        // Hindi words inside English text and after the danda.
        assertEquals(listOf("fire", "earthquake").sorted(), hazards("help! आग लगी। फिर भूकंप").sorted())
    }

    @Test
    fun twoHazardsBothShown() {
        val chip = chip("Earthquake hit, the old building collapsed")!!
        assertTrue(chip, "Earthquake-related" in chip && "Collapse-related" in chip)
    }

    @Test
    fun hazardNeverDuplicated() {
        val chip = chip("Fire in the building, fire everywhere")!!
        assertEquals(chip, 1, Regex("Fire-related").findAll(chip).count())
        assertFalse(chip("Flood water rising near the bridge, flooded streets")!!.contains("Flood-related · Flood-related"))
    }
}
