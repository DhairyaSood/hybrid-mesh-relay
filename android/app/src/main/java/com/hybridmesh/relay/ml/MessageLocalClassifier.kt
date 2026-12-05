package com.hybridmesh.relay.ml

import android.content.Context
import kotlin.math.exp

/**
 * Offline advisory classification. Does not affect delivery.
 * Construction parses ~3.6 MB of JSON: never build this on the main thread;
 * use [MessageClassifier] via [MessageClassifierProvider].
 */
class MessageLocalClassifier internal constructor(
    private val disasterType: TfidfLogRegModel,
    private val humanitarian: TfidfLogRegModel,
    private val misuseRaw: TfidfLogRegModel,
) {
    constructor(context: Context) : this(
        TfidfLogRegModel.fromAsset(context, DISASTER_TYPE_ASSET, NeyraTextPreprocessor::cleanDisaster),
        TfidfLogRegModel.fromAsset(context, HUMANITARIAN_ASSET, NeyraTextPreprocessor::cleanDisaster),
        TfidfLogRegModel.fromAsset(context, MISUSE_ASSET, NeyraTextPreprocessor::cleanMisuse),
    )

    data class AdvisoryResult(
        val disasterTypeDcT2: String,
        val disasterKeywordHint: String,
        val humanitarianTopic: String,
        val misuseLabel: String,
        val misuseRawLabel: String,
        val disclaimer: String,
        /** Hazards the keyword rules found with a live mention (see [HazardKeywordDetector.Result.hazards]). */
        val keywordHazards: List<String> = emptyList(),
        /** Hazards mentioned only in negated, drill, denied or figurative wording. */
        val keywordSuppressed: List<String> = emptyList(),
        /** A live traffic mention found by the keyword rules (see [HazardKeywordDetector.Result.traffic]). */
        val keywordTraffic: Boolean = false,
    )

    fun classify(text: String): AdvisoryResult {
        val kw = HazardKeywordDetector.detect(text)
        val dt = disasterType.predict(text).label
        val ht = humanitarian.predict(text).label
        val muPrediction = misuseRaw.predict(text)
        val rawMu = muPrediction.label
        // An unsure model must not warn. Civic keyword rules still apply afterwards.
        val gatedMu = if (topProbability(muPrediction.scores.values) < MIN_MISUSE_PROBABILITY) UNSURE_LABEL else rawMu
        val mu = MisuseCivicRefinement.refine(text, gatedMu)
        return AdvisoryResult(
            disasterTypeDcT2 = dt,
            disasterKeywordHint = kw.primaryHint,
            humanitarianTopic = ht,
            misuseLabel = mu,
            misuseRawLabel = rawMu,
            disclaimer = DISCLAIMER,
            keywordHazards = kw.hazards,
            keywordSuppressed = kw.suppressed,
            keywordTraffic = kw.traffic,
        )
    }

    /** Softmax of the largest score, matching sklearn's predict_proba. */
    private fun topProbability(scores: Collection<Double>): Double {
        val max = scores.maxOrNull() ?: return 0.0
        return 1.0 / scores.sumOf { exp(it - max) }
    }

    companion object {
        /** Below this MU-v1 probability no misuse warning is shown (7 classes; chance is 0.14). */
        const val MIN_MISUSE_PROBABILITY = 0.35
        private const val UNSURE_LABEL = "ambiguous_needs_review"
        const val DISASTER_TYPE_ASSET = "ml/dc_t2_disaster_type.json"
        const val HUMANITARIAN_ASSET = "ml/dc_t3_humanitarian_help.json"
        const val MISUSE_ASSET = "ml/mu_v1_misuse.json"
        const val DISCLAIMER = "Advisory only — not proof of crime or verified disasters."

        /** Builds the classifier from asset JSON supplied by [readAsset] (used by JVM tests). */
        fun fromJson(readAsset: (String) -> String): MessageLocalClassifier = MessageLocalClassifier(
            TfidfLogRegModel.fromJson(readAsset(DISASTER_TYPE_ASSET), NeyraTextPreprocessor::cleanDisaster),
            TfidfLogRegModel.fromJson(readAsset(HUMANITARIAN_ASSET), NeyraTextPreprocessor::cleanDisaster),
            TfidfLogRegModel.fromJson(readAsset(MISUSE_ASSET), NeyraTextPreprocessor::cleanMisuse),
        )
    }
}
