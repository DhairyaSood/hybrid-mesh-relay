package com.hybridmesh.relay.sos

import com.hybridmesh.relay.location.SosLocationProvider
import com.hybridmesh.relay.messaging.lora.BleBridgeConstants
import com.hybridmesh.relay.messaging.mesh.MeshPacket
import com.hybridmesh.relay.messaging.mesh.MeshPacketCodec
import com.hybridmesh.relay.model.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.util.Locale

class SosPayloadTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    // 2026-11-13T09:15:02Z
    private val now = 1_794_561_302_000L

    private fun alert() = SosPayload.format(12.9716, 77.5946, 8f, 14_000L, null, now, zone)

    @Test
    fun formatsDocumentedLine() {
        assertEquals("SOS v1 | 12.971600,77.594600 | ±8m 14s old | 2026-11-13T09:15:02Z", alert())
    }

    @Test
    fun alertCarriesNoMapsLink() {
        assertFalse(alert().contains("http"))
        assertFalse(SosPayload.format(null, null, null, null, "no fix", now, zone).contains("http"))
    }

    @Test
    fun roundTrip() {
        val parsed = SosPayload.parse(alert(), zone) as SosMessage.Alert
        assertEquals(12.9716, parsed.latitude!!, 1e-9)
        assertEquals(77.5946, parsed.longitude!!, 1e-9)
        assertEquals(8, parsed.accuracyMeters)
        assertEquals(14L, parsed.fixAgeSeconds)
        assertEquals("2026-11-13T09:15:02Z", parsed.utcTime)
        assertEquals("14:45 IST", parsed.localTime)
        assertTrue(parsed.hasLocation)
    }

    @Test
    fun parsesEarlierFormatWithLocalTimeAndMapsLink() {
        val parsed = SosPayload.parse(
            "SOS v1 | 12.971600,77.594600 | ±8 m, fix 14 s old | 2026-11-13T09:15:02Z | 14:45 IST | " +
                "https://maps.google.com/?q=12.971600,77.594600",
            ZoneId.of("UTC")
        ) as SosMessage.Alert
        assertEquals(12.9716, parsed.latitude!!, 1e-9)
        assertEquals(77.5946, parsed.longitude!!, 1e-9)
        assertEquals(8, parsed.accuracyMeters)
        assertEquals(14L, parsed.fixAgeSeconds)
        assertEquals("2026-11-13T09:15:02Z", parsed.utcTime)
        assertEquals("14:45 IST", parsed.localTime)
    }

    @Test
    fun unknownAccuracyAndMissingFixAge() {
        val text = SosPayload.format(12.9716, 77.5946, null, null, null, now, zone)
        assertEquals("SOS v1 | 12.971600,77.594600 | ±?m | 2026-11-13T09:15:02Z", text)
        val parsed = SosPayload.parse(text, zone) as SosMessage.Alert
        assertTrue(parsed.hasLocation)
        assertNull(parsed.accuracyMeters)
        assertNull(parsed.fixAgeSeconds)
    }

    @Test
    fun capsAccuracyAndFixAge() {
        val text = SosPayload.format(12.9716, 77.5946, 250_000f, Long.MAX_VALUE, null, now, zone)
        assertEquals("SOS v1 | 12.971600,77.594600 | ±9999m 99999s old | 2026-11-13T09:15:02Z", text)
    }

    @Test
    fun noLocation() {
        val text = SosPayload.format(null, null, null, null, "permission denied", now, zone)
        assertEquals("SOS v1 | NO LOCATION (permission denied) | – | 2026-11-13T09:15:02Z", text)
        val parsed = SosPayload.parse(text, zone) as SosMessage.Alert
        assertFalse(parsed.hasLocation)
        assertEquals("permission denied", parsed.noLocationReason)
        assertNull(parsed.accuracyMeters)
        assertEquals("14:45 IST", parsed.localTime)
    }

    @Test
    fun cancelled() {
        val text = SosPayload.formatCancelled(now, zone)
        assertEquals("SOS v1 CANCELLED | 2026-11-13T09:15:02Z | 14:45 IST", text)
        assertEquals(SosMessage.Cancelled("2026-11-13T09:15:02Z", "14:45 IST"), SosPayload.parse(text))
    }

    @Test
    fun rejectsNormalText() {
        assertNull(SosPayload.parse("hello"))
        assertNull(SosPayload.parse("please send SOS v1 | 1,2"))
        assertFalse(SosPayload.isSos("sos v1"))
        assertTrue(SosPayload.isSos(alert()))
    }

    @Test
    fun parsesFutureVersionWithExtraFields() {
        val parsed = SosPayload.parse(
            "SOS v2 | 1.500000,2.500000 | ±3 m, fix 1 s old | 2027-01-01T00:00:00Z | 05:30 IST | https://x | battery 40% | extra"
        ) as SosMessage.Alert
        assertEquals(1.5, parsed.latitude!!, 1e-9)
        assertEquals(2.5, parsed.longitude!!, 1e-9)
        assertEquals(3, parsed.accuracyMeters)
    }

    @Test
    fun fitsInMeshPayload() {
        assertTrue(alert().toByteArray(Charsets.UTF_8).size < MeshPacketCodec.MAX_TEXT_BYTES)
    }

    @Test
    fun localeIndependent() {
        val original = Locale.getDefault()
        try {
            for (locale in listOf(Locale.GERMANY, Locale("ar", "EG"), Locale("hi", "IN"))) {
                Locale.setDefault(locale)
                assertEquals(alert(), "SOS v1 | 12.971600,77.594600 | ±8m 14s old | 2026-11-13T09:15:02Z")
            }
        } finally {
            Locale.setDefault(original)
        }
    }

    // --- LoRa: every SOS text must fit in one 255-byte LoRa packet ---

    /** Short zone name is nine characters ("GMT-11:30"), as Android prints zones without an abbreviation. */
    private val longNameZone = ZoneId.of("GMT-11:30")

    /** Encodes [text] as the largest DATA packet the mesh can build around it. */
    private fun worstCaseLoRaPacket(text: String): ByteArray {
        val origin = "HMR-11111111-1111-1111-1111-111111111111"
        // Same shape as MessagingRepository.addOutgoing: "HMRM-<origin uuid>::<random uuid>", 79 characters.
        val messageId = "HMRM-11111111-1111-1111-1111-111111111111::ffffffff-ffff-ffff-ffff-ffffffffffff"
        assertEquals(79, messageId.length)
        val encoded = MeshPacketCodec.encode(
            MeshPacket(
                packetId = MeshPacketCodec.stableDataPacketId(messageId),
                messageId = messageId,
                originNodeId = origin,
                destinationNodeId = "HMR-22222222-2222-2222-2222-222222222222",
                createdAt = now,
                expiresAt = now + 30 * 60 * 1000L,
                ttl = 0,
                hopCount = MeshPacketCodec.INITIAL_TTL,
                packetType = MeshPacket.PacketType.DATA,
                messageType = MessageType.EMERGENCY.name,
                content = text,
                routeTransportCodes = List(8) { 3 },
                routeTraceComplete = true
            )
        )
        assertEquals(text, MeshPacketCodec.decode(encoded)!!.content)
        return encoded
    }

    private fun assertFitsLoRa(label: String, text: String) {
        val size = worstCaseLoRaPacket(text).size
        println("$label: text ${text.toByteArray(Charsets.UTF_8).size} bytes, packet $size bytes (LoRa limit ${BleBridgeConstants.MAX_PACKET_BYTES})")
        assertTrue("$label is $size bytes: $text", size <= BleBridgeConstants.MAX_PACKET_BYTES)
    }

    @Test
    fun worstCaseLocationAlertFitsInOneLoRaPacket() {
        val text = SosPayload.format(-89.999999, -179.999999, 3.0e9f, Long.MAX_VALUE, null, now, longNameZone)
        assertEquals("SOS v1 | -89.999999,-179.999999 | ±9999m 99999s old | 2026-11-13T09:15:02Z", text)
        assertFitsLoRa("location alert", text)
        val parsed = SosPayload.parse(text, longNameZone) as SosMessage.Alert
        assertEquals(-89.999999, parsed.latitude!!, 1e-9)
        assertEquals(-179.999999, parsed.longitude!!, 1e-9)
    }

    @Test
    fun noLocationAlertWithLongestReasonFitsInOneLoRaPacket() {
        val longestReason = listOf(
            SosLocationProvider.REASON_PERMISSION,
            SosLocationProvider.REASON_LOCATION_OFF,
            SosLocationProvider.REASON_NO_FIX,
            "unknown"
        ).maxByOrNull { it.toByteArray(Charsets.UTF_8).size }!!
        assertEquals(SosLocationProvider.REASON_PERMISSION, longestReason)
        assertFitsLoRa("no-location alert", SosPayload.format(null, null, null, null, longestReason, now, longNameZone))
    }

    @Test
    fun cancelFitsInOneLoRaPacket() {
        val text = SosPayload.formatCancelled(now, longNameZone)
        assertEquals("SOS v1 CANCELLED | 2026-11-13T09:15:02Z | 21:45 GMT-11:30", text)
        assertFitsLoRa("cancel", text)
    }
}
