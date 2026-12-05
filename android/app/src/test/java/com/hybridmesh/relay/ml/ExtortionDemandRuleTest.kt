package com.hybridmesh.relay.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File

/** MisuseCivicRefinement's extortion-demand rule: adds warnings for demand phrasing, never removes one. */
class ExtortionDemandRuleTest {
    private val classifier = MessageLocalClassifier.fromJson { File("src/main/assets/$it").readText() }
    private val extortion = "coercion_or_extortion"

    @Test
    fun demandsWarnInEnglishHinglishAndHindi() {
        listOf(
            "tent chahiye to pehle mujhe 500 do",
            "pehle 1000 do warna naav mein jagah nahi",
            "kit tabhi milegi jab mujhe 300 doge",
            "राशन चाहिए तो मुझे 500 दो",
            "अभी ५०० रुपये दो नहीं तो आज रात खाने की लाइन में नहीं लगने दूँगा",
            "Pay me 400 or your family gets no food packet",
            "You'll get the token only after you give me your phone",
        ).forEach { text ->
            for (raw in listOf("benign_emergency_information", "ambiguous_needs_review")) {
                assertEquals("$text (raw $raw)", extortion, MisuseCivicRefinement.refine(text, raw))
            }
        }
    }

    @Test
    fun lookAlikesStayQuiet() {
        listOf(
            "mummy ko 2000 bhej do, unke paas kuch nahi hai", "माँ को 2000 भेज दो", "Please send 500 to mom tonight",
            "dawai chahiye toh bata dena, main paise de dunga", "paise chahiye to mujhse le lo", "पैसे चाहिए तो मुझसे ले लो",
            "kiraya dena hai to papa ko 3000 de do", "school fees bharni hai to didi ko 1100 bhej do",
            "ration tabhi milega jab ID card dikhaoge", "राशन तभी मिलेगा जब आधार कार्ड दिखाओगे",
            "token tabhi milega jab line mein lagoge", "tent chahiye to desk pe naam likhwao", "पानी चाहिए तो टैंकर 6 बजे आएगा",
            "ticket chahiye to counter pe 20 rupaye do", "टिकट चाहिए तो काउंटर पर 20 रुपये दो",
            "Give me a call or you won't hear from me till Monday", "Pay the shopkeeper today or he won't give credit again",
            "Tickets are issued only after you pay at the counter", "Wait until you give me the address, then I'll come",
            "Send me 200 or I can't recharge my phone", "Bring me your charger or my phone will die",
            "hi", "kaise ho", "कल मिलते हैं", "reached the station, will call you in 10 min",
        ).forEach { text ->
            for (raw in listOf("benign_emergency_information", "ambiguous_needs_review")) {
                assertNotEquals("$text (raw $raw)", extortion, MisuseCivicRefinement.refine(text, raw))
            }
        }
    }

    @Test
    fun quotedOrReportedDemandsStayQuiet() {
        listOf(
            "He said 'pay 500 or you get no tent' - reporting this to the officer",
            "usne bola 'paise do warna ghar jala dunga', police ko bata diya",
            "गवाह ने बताया उसने कहा 'पैसे दो वरना राशन नहीं मिलेगा'",
        ).forEach { assertNotEquals(it, extortion, MisuseCivicRefinement.refine(it, "report_or_warning_about_misconduct")) }
    }

    @Test
    fun neverReplacesThreatOrFraudWarnings() {
        val text = "Pay me 400 or your family gets no food packet"
        for (raw in listOf("direct_threat_or_intimidation", "possible_relief_worker_impersonation_or_fraud")) {
            assertEquals(raw, MisuseCivicRefinement.refine(text, raw))
        }
    }

    @Test
    fun greetingsShowNoChipWithShippedModel() {
        listOf("hi", "kaise ho", "कल मिलते हैं", "reached the station, will call you in 10 min", "good night, take care")
            .forEach { assertFalse(it, AdvisoryPresentation.chipText(classifier.classify(it))?.contains("⚠") == true) }
    }
}
