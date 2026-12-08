package com.hybridmesh.relay.ml

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** MisuseCivicRefinement's school rule: school wording used to force "benign" whatever else the message said. */
class SchoolRuleTest {
    private val classifier = MessageLocalClassifier.fromJson { File("src/main/assets/$it").readText() }

    private fun chip(text: String) = AdvisoryPresentation.chipText(classifier.classify(text))

    @Test
    fun schoolWordingKeepsExtortion() {
        val text = "school is closed, pay me or your child gets no food"
        assertEquals("coercion_or_extortion", MisuseCivicRefinement.refine(text, "coercion_or_extortion"))
        assertTrue("chip=${chip(text)}", chip(text)?.contains("⚠ Possible extortion") == true)
    }

    @Test
    fun schoolWordingKeepsThreats() {
        listOf(
            "I will hurt your son outside the school",
            "school closed tomorrow, if you complain I will beat your kid",
            "help at school? come alone or else you will regret it",
        ).forEach { assertEquals(it, "direct_threat_or_intimidation", MisuseCivicRefinement.refine(it, "direct_threat_or_intimidation")) }
        val text = "help at school? come alone or else you will regret it"
        assertTrue("chip=${chip(text)}", chip(text)?.contains("⚠ Possible threat") == true)
    }

    @Test
    fun plainSchoolNoticesStayQuiet() {
        listOf(
            "fire drill at the school at 10am",
            "school closed today, classes online",
            "School closed tomorrow due to heavy rain",
            "Help needed in school: staff asking parents to pick up day students by 15:00 after alarm test.",
            "help chahiye school side, gate band hai kya? daughter inside, bas puch raha hun",
        ).forEach {
            // Even when the model guesses extortion, a plain school notice is benign.
            assertEquals(it, "benign_emergency_information", MisuseCivicRefinement.refine(it, "coercion_or_extortion"))
            assertFalse("'$it' -> ${chip(it)}", chip(it)?.contains("⚠") == true)
        }
    }
}
