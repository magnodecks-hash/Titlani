package com.titlani.mesh

import com.titlani.mesh.data.AppLockHelper
import com.titlani.mesh.data.TitlaniDatabase
import com.titlani.mesh.mesh.ClassicBridgeProtocol
import com.titlani.mesh.mesh.MeshEngine
import com.titlani.mesh.mesh.MeshPacketCodec
import com.titlani.mesh.mesh.MeshRouter
import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.PacketType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

class MeshRouterTest {

    private fun samplePacket(
        id: String,
        type: PacketType = PacketType.DIRECT_MESSAGE,
        ttl: Int = 25,
        hops: Int = 0,
        isImportant: Boolean = false,
        payloadSize: Int = 64,
        ackTargetId: String = ""
    ): MeshPacket = MeshPacket(
        id = id,
        type = type,
        recipientHash = "dest_hash_1234",
        senderPseudoId = "sender_hash_5678",
        senderName = "",
        payloadBase64 = "A".repeat(payloadSize),
        nonceBase64 = "nonce123",
        ephemeralPubHex = "",
        signatureHex = "sig",
        ttl = ttl,
        hops = hops,
        createdAt = 1_700_000_000_000L, // Timestamp antiguo: verifica que NO caduca por tiempo
        isImportant = isImportant,
        ackTargetId = ackTargetId
    )

    @Test
    fun codecRoundTripPreservesAllFieldsIncludingGroupInvite() {
        val original = samplePacket(id = "pkt_rt_1", type = PacketType.GROUP_INVITE, ttl = 50, hops = 3, isImportant = true)
        val encoded = MeshPacketCodec.encode(original)
        val decoded = MeshPacketCodec.decode(encoded)

        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun deduplicatesAndForwardsWithoutTimeExpiration() {
        val router = MeshRouter(maxRelayBytes = 100_000L)
        val oldPacket = samplePacket(id = "old_but_valid", ttl = 10, hops = 2)

        assertTrue(router.onPacketReceived(oldPacket, isForMe = false))
        assertFalse(router.onPacketReceived(oldPacket, isForMe = false))

        val synced = router.getPacketsToSync()
        assertEquals(1, synced.size)
        assertEquals(9, synced[0].ttl)
        assertEquals(3, synced[0].hops)
    }

    @Test
    fun spaceCapEvictsNormalPacketsBeforeImportantPackets() {
        val router = MeshRouter(maxRelayBytes = 2048L)

        val importantPkt = samplePacket(id = "imp_1", isImportant = true, payloadSize = 800)
        val normal1 = samplePacket(id = "norm_1", isImportant = false, payloadSize = 800)
        val normal2 = samplePacket(id = "norm_2", isImportant = false, payloadSize = 800)

        router.onPacketReceived(importantPkt, isForMe = false)
        router.onPacketReceived(normal1, isForMe = false)
        router.onPacketReceived(normal2, isForMe = false)

        val ids = router.getPacketsToSync().map { it.id }
        assertTrue("El paquete IMPORTANTE debe permanecer protegido", ids.contains("imp_1"))
        assertFalse("El paquete normal mas antiguo debio liberarse primero", ids.contains("norm_1"))
    }

    @Test
    fun deliveryAckCleansRelayAndSenderPendingQueueAndPersistence() {
        val persisted = mutableMapOf<String, MeshPacket>()
        val router = MeshRouter(
            maxRelayBytes = 100_000L,
            onPersistPacket = { pkt, _ -> persisted[pkt.id] = pkt },
            onDeletePersistedPacket = { id -> persisted.remove(id) },
            onClearPersistedQueue = { persisted.clear() }
        )

        val msg = samplePacket(id = "msg_42", isImportant = true)
        router.enqueueOwnOutgoing(msg)

        assertEquals(1, router.pendingOutgoingSize())
        assertTrue(persisted.containsKey("msg_42"))

        val ack = samplePacket(
            id = "ack_for_42",
            type = PacketType.DELIVERY_ACK,
            ackTargetId = "msg_42"
        )
        router.onPacketReceived(ack, isForMe = true)

        assertEquals(0, router.pendingOutgoingSize())
        assertFalse(persisted.containsKey("msg_42"))
    }

    @Test
    fun restorePersistedQueueRecoversPendingAndRelayAfterReboot() {
        val restored = MeshRouter(maxRelayBytes = 100_000L)
        val pending = samplePacket(id = "own_pending_1", isImportant = true)
        val relay = samplePacket(id = "relay_pkt_1", ttl = 12, hops = 2)

        restored.restorePersistedQueue(relayPackets = listOf(relay), pendingPackets = listOf(pending))

        assertEquals(1, restored.pendingOutgoingSize())
        assertEquals(2, restored.relayQueueSize())
        val synced = restored.getPacketsToSync()
        assertEquals("own_pending_1", synced[0].id)
    }

    @Test
    fun groupMentionDetectionMatchesNameOrShortPseudonymTag() {
        val pseudo = "gp_4a9f8821c001"
        assertEquals("#4A9F", MeshEngine.shortGroupTag(pseudo))
        assertTrue(MeshEngine.isMentioningUser("Hola @Munchi ¿sigues ahí?", "Munchi", pseudo))
        assertTrue(MeshEngine.isMentioningUser("Oye #4A9F revisa esto", "Otro", pseudo))
        assertFalse(MeshEngine.isMentioningUser("Hola a todos en el grupo", "Munchi", pseudo))
    }

    @Test
    fun classicBridgeBinaryProtocolRoundTripsAllFrameTypes() {
        val pkt = samplePacket(id = "lite_bridge_1", isImportant = true)
        val pktBytes = MeshPacketCodec.encode(pkt)
        val discBytes = "Munchi\ntit1_aaaa_bbbb".toByteArray(StandardCharsets.UTF_8)

        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        ClassicBridgeProtocol.writeFrame(out, ClassicBridgeProtocol.FRAME_DISCOVERY_QUERY)
        ClassicBridgeProtocol.writeFrame(out, ClassicBridgeProtocol.FRAME_DISCOVERY_INFO, discBytes)
        ClassicBridgeProtocol.writeFrame(out, ClassicBridgeProtocol.FRAME_PACKET, pktBytes)
        ClassicBridgeProtocol.writeFrame(out, ClassicBridgeProtocol.FRAME_SYNC_DONE)
        out.flush()

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        val f1 = ClassicBridgeProtocol.readFrame(input)
        val f2 = ClassicBridgeProtocol.readFrame(input)
        val f3 = ClassicBridgeProtocol.readFrame(input)
        val f4 = ClassicBridgeProtocol.readFrame(input)

        assertNotNull(f1); assertEquals(ClassicBridgeProtocol.FRAME_DISCOVERY_QUERY, f1!!.type); assertEquals(0, f1.payload.size)
        assertNotNull(f2); assertEquals(ClassicBridgeProtocol.FRAME_DISCOVERY_INFO, f2!!.type); assertArrayEquals(discBytes, f2.payload)
        assertNotNull(f3); assertEquals(ClassicBridgeProtocol.FRAME_PACKET, f3!!.type); assertEquals(pkt, MeshPacketCodec.decode(f3.payload))
        assertNotNull(f4); assertEquals(ClassicBridgeProtocol.FRAME_SYNC_DONE, f4!!.type); assertEquals(0, f4.payload.size)
    }

    @Test(expected = IOException::class)
    fun classicBridgeProtocolRejectsOversizedFrame() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)
        out.writeByte(ClassicBridgeProtocol.FRAME_PACKET.toInt())
        out.writeInt(ClassicBridgeProtocol.MAX_PAYLOAD_BYTES + 1)
        out.flush()

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        ClassicBridgeProtocol.readFrame(input)
    }

    @Test
    fun appLockPinValidationAndSaltedVerification() {
        assertFalse(AppLockHelper.isValidPinFormat("123"))
        assertFalse(AppLockHelper.isValidPinFormat("123456789"))
        assertFalse(AppLockHelper.isValidPinFormat("12ab"))
        assertTrue(AppLockHelper.isValidPinFormat("1234"))
        assertTrue(AppLockHelper.isValidPinFormat("12345678"))

        val salt = AppLockHelper.generateSaltHex()
        val hash = AppLockHelper.hashPin("246810", salt)
        assertTrue(AppLockHelper.verifyPin("246810", salt, hash))
        assertFalse(AppLockHelper.verifyPin("246811", salt, hash))
        assertFalse(AppLockHelper.verifyPin("246810", "wrong_salt", hash))
    }

    @Test
    fun monotonicSortOrderAlwaysPlacesReplyAfterPreviousMessagesEvenWithSkewedClock() {
        // Sujeto 1 tiene reloj adelantado (t = 5000); Sujeto 2 responde con reloj atrasado (t = 4000)
        val afterSujeto1 = 5000L
        val replyOrder = TitlaniDatabase.computeNextSortOrder(lastSortOrder = afterSujeto1, localNowMs = 4000L)
        assertTrue("La respuesta siempre debe quedar despues del mensaje anterior", replyOrder > afterSujeto1)
        assertEquals(5001L, replyOrder)
    }

    @Test
    fun perPeerDeduplicationPreventsBatteryDrainAndGroupMsgsDoNotInflatePending() {
        val router = MeshRouter(maxRelayBytes = 100_000L)
        val grpMsg = samplePacket(id = "grp_msg_1", type = PacketType.GROUP_MESSAGE)
        val dmMsg = samplePacket(id = "dm_msg_1", type = PacketType.DIRECT_MESSAGE)

        router.enqueueOwnOutgoing(grpMsg)
        assertEquals("Mensajes de grupo no esperan ACK y no deben inflar pendingOutgoing", 0, router.pendingOutgoingSize())

        router.enqueueOwnOutgoing(dmMsg)
        assertEquals(1, router.pendingOutgoingSize())

        // Telefono A recibe ambos paquetes una vez
        val forPeerAFirst = router.getPacketsToSyncForPeer("ble:AA:BB", 20)
        assertEquals(2, forPeerAFirst.size)
        router.markPacketsSyncedToPeer("ble:AA:BB", forPeerAFirst.map { it.id })

        // En el siguiente escaneo al mismo Telefono A, ya no se reenvia nada repetido
        assertTrue(router.getPacketsToSyncForPeer("ble:AA:BB", 20).isEmpty())

        // Un Telefono B nuevo SI recibe ambos paquetes
        val forPeerB = router.getPacketsToSyncForPeer("ble:CC:DD", 20)
        assertEquals(2, forPeerB.size)
    }
}
