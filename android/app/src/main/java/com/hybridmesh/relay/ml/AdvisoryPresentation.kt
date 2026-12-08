package com.hybridmesh.relay.ml

import com.hybridmesh.relay.model.MessageType
import com.hybridmesh.relay.sos.SosPayload

/** What the UI shows for an advisory. Pure, so the wording rules are unit-tested. */
object AdvisoryPresentation {
    /** Only typed text is classified; locations and attachments carry encoded payloads. */
    private val CLASSIFIABLE_TYPES = setOf(MessageType.NORMAL.name, MessageType.PRIORITY.name, MessageType.EMERGENCY.name)

    private val MISUSE_CHIP = mapOf(
        "coercion_or_extortion" to "Possible extortion",
        "direct_threat_or_intimidation" to "Possible threat",
        "possible_relief_worker_impersonation_or_fraud" to "Possible fraud/impersonation",
    )

    /** Every real hazard in experiments/disaster_classifier/multi_hazard/labels.py. */
    private val DISASTER_CHIP = mapOf(
        "flood" to "Flood-related",
        "earthquake" to "Earthquake-related",
        "fire" to "Fire-related",
        "landslide_or_mudslide" to "Landslide-related",
        "cyclone_or_hurricane" to "Cyclone-related",
        "severe_storm_or_high_winds" to "Storm-related",
        "heavy_rain_or_waterlogging" to "Heavy rain-related",
        "tsunami" to "Tsunami-related",
        "drought_or_water_shortage" to "Drought-related",
        "extreme_heat_or_heatwave" to "Heatwave-related",
        "extreme_cold_or_snowstorm" to "Cold wave-related",
        "building_collapse_or_structural_failure" to "Collapse-related",
        "industrial_or_chemical_accident" to "Chemical accident-related",
        "transport_accident" to "Transport accident-related",
    )

    private const val TRAFFIC_CHIP = "Traffic advisory"

    /** At most this many hazard labels on one chip, so it stays one short line. */
    private const val MAX_DISASTER_LABELS = 2

    fun isClassifiable(messageType: String): Boolean = messageType in CLASSIFIABLE_TYPES

    /**
     * Single gate for every classify/display decision: classifiable type AND not an SOS alert.
     *
     * SOS alerts are safety-critical emergency messages. An ML advisory on one (e.g. a misuse or
     * "possible spam" label) could make a recipient doubt or ignore a real emergency, and the fixed
     * machine format is outside the model's training distribution anyway.
     */
    fun shouldClassify(messageType: String, content: String): Boolean =
        isClassifiable(messageType) && !SosPayload.isSos(content)

    /**
     * Chip under an incoming bubble, most serious first: MU-v1 misuse warning (after civic
     * refinement), hazards found by the keyword rules, then "Traffic advisory". DC-T2 is shown
     * only in [detailRows]: on its own it raises false alarms ("need food and water" -> flood,
     * "ceasefire announced" -> earthquake). Null when nothing is noteworthy, so ordinary
     * messages show nothing.
     */
    fun chipText(result: MessageLocalClassifier.AdvisoryResult): String? {
        val misuse = MISUSE_CHIP[result.misuseLabel]
        val disasters = result.keywordHazards.distinct().mapNotNull(DISASTER_CHIP::get).take(MAX_DISASTER_LABELS)
        val parts = listOfNotNull(misuse?.let { "⚠ $it" }) + disasters
        return when {
            result.keywordTraffic -> (parts + TRAFFIC_CHIP).joinToString(" · ")
            parts.isEmpty() -> null
            else -> (parts + "advisory").joinToString(" · ")
        }
    }

    /** Full advisory for the long-press dialog, including DC-T3 help topic. */
    fun detailRows(result: MessageLocalClassifier.AdvisoryResult): List<Pair<String, String>> = buildList {
        add("Misuse (MU-v1)" to humanize(result.misuseLabel))
        if (result.misuseRawLabel != result.misuseLabel) add("MU-v1 before civic rules" to humanize(result.misuseRawLabel))
        add("Disaster type (DC-T2)" to humanize(result.disasterTypeDcT2))
        add("Keyword hint" to humanize(result.disasterKeywordHint))
        if (result.keywordTraffic) add("Traffic (keywords)" to "Yes")
        if (result.keywordHazards.size > 1) add("Keyword hazards" to result.keywordHazards.joinToString(", ", transform = ::humanize))
        if (result.keywordSuppressed.isNotEmpty()) {
            add("Keyword ignored (negated/drill)" to result.keywordSuppressed.joinToString(", ", transform = ::humanize))
        }
        add("Help topic (DC-T3)" to result.humanitarianTopic)
    }

    /** Dialog text when no advisory could be produced; null hides the section. */
    fun unavailableText(reason: String): String? = when (reason) {
        "NOT_TEXT", "EMPTY_TEXT" -> null
        "TIMEOUT" -> "Local advisory timed out on this device."
        else -> "Local advisory unavailable on this device ($reason)."
    }

    private fun humanize(label: String): String = label.replace('_', ' ').replaceFirstChar { it.uppercase() }
}
