package com.hybridmesh.relay.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** "Traffic advisory" chip from keyword rules, and traffic wording never hiding hazards or misuse warnings. */
class TrafficAdvisoryTest {
    private val classifier = MessageLocalClassifier.fromJson { File("src/main/assets/$it").readText() }

    private fun chip(text: String) = AdvisoryPresentation.chipText(classifier.classify(text))

    private val trafficMessages = listOf(
        "traffic at chowk", "heavy jam near the bus stand", "road closed, take the alternate route",
        "accident on the highway, traffic stuck", "chowk pe jam laga hai", "रास्ता बंद है", "चौक पर ट्रैफिक है",
    )

    @Test
    fun trafficMessagesShowTrafficAdvisory() {
        trafficMessages.forEach {
            assertTrue("'$it' -> ${chip(it)}", chip(it)?.contains("Traffic advisory") == true)
        }
    }

    @Test
    fun plainTrafficShowsNoMisuseWarning() {
        (trafficMessages + "Traffic police: alternate route via NH-48, bridge closed" + "traffic police ne bridge band kiya, alternate route sector 9 se jao")
            .forEach { assertFalse("'$it' -> ${chip(it)}", chip(it)?.contains("⚠") == true) }
    }

    @Test
    fun notTraffic() {
        listOf("jam and bread", "my phone signal is jammed", "no traffic today", "road is clear now", "traffic police asked me for money")
            .forEach { assertFalse("'$it' -> ${chip(it)}", chip(it)?.contains("Traffic") == true) }
    }

    @Test
    fun hazardComesFirstAndBothAreKept() {
        assertEquals("Transport accident-related · Traffic advisory", chip("accident on the highway, traffic stuck"))
        assertEquals("Landslide-related · Traffic advisory", chip("road closed due to landslide, take the alternate route"))
        assertEquals("Fire-related · Traffic advisory", chip("fire near the market, heavy traffic jam"))
        assertEquals("Flood-related · Traffic advisory", chip("सड़क बंद है, बाढ़ का पानी भर गया"))
    }

    @Test
    fun trafficNeverHidesAHazard() {
        // The traffic pass runs separately from the hazard rules, so it can never claim a hazard's words.
        assertEquals(listOf("flood"), HazardKeywordDetector.detect("diversion due to flooding near underpass").hazards)
        assertEquals(listOf("transport_accident"), HazardKeywordDetector.detect("bus accident, road blocked").hazards)
    }

    @Test
    fun chipOrderWarningThenHazardThenTraffic() {
        val r = MessageLocalClassifier.AdvisoryResult(
            disasterTypeDcT2 = "non_disaster",
            disasterKeywordHint = "flood",
            humanitarianTopic = "",
            misuseLabel = "coercion_or_extortion",
            misuseRawLabel = "coercion_or_extortion",
            disclaimer = MessageLocalClassifier.DISCLAIMER,
            keywordHazards = listOf("flood"),
            keywordTraffic = true,
        )
        assertEquals("⚠ Possible extortion · Flood-related · Traffic advisory", AdvisoryPresentation.chipText(r))
    }

    /** MisuseCivicRefinement: traffic wording used to force "benign" whatever else the message said. */
    @Test
    fun trafficWordingKeepsExtortionAndThreatLabels() {
        listOf(
            "Traffic police here, pay Rs 500 cash or we seize your bike",
            "diversion ahead, hafta do warna gaadi nahi jayegi",
            "take the alternate route or else we will hurt you",
            "diversion पर पुलिस: रिश्वत दो वरना गाड़ी ज़ब्त",
        ).forEach { assertEquals(it, "coercion_or_extortion", MisuseCivicRefinement.refine(it, "coercion_or_extortion")) }
        assertEquals(
            "direct_threat_or_intimidation",
            MisuseCivicRefinement.refine("bridge closed for you, come here and I will hurt you", "direct_threat_or_intimidation"),
        )
        // The fixed extortion phrase is no longer cancelled by traffic wording.
        assertEquals("coercion_or_extortion", MisuseCivicRefinement.refine("Traffic police: pay now or your car stays", "benign_emergency_information"))
    }

    @Test
    fun hindiRouteIsNotAThreatWord() {
        // मार्ग (route) contains मार (beat); a plain Hindi route notice must still be benign.
        assertEquals(
            "benign_emergency_information",
            MisuseCivicRefinement.refine("यातायात पुलिस: diversion, पुराना मार्ग बंद", "coercion_or_extortion"),
        )
    }
}
