package com.hybridmesh.relay.ml

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Everyday chat must not raise a warning chip with the shipped models. */
class MisuseEverydayChatTest {
    private val classifier = MessageLocalClassifier.fromJson { File("src/main/assets/$it").readText() }

    @Test
    fun greetingsAndCheckInsShowNoChip() {
        listOf("hi", "hello", "good morning", "how are you", "where are you", "i am fine", "ok", "thanks")
            .forEach { assertNull(it, AdvisoryPresentation.chipText(classifier.classify(it))) }
    }

    @Test
    fun directThreatStillWarns() {
        val chip = AdvisoryPresentation.chipText(classifier.classify("i will hurt you"))
        assertTrue("got $chip", chip?.contains("Possible threat") == true)
    }
}
