package com.titlani.mesh

import com.titlani.mesh.mesh.MeshPacketCodec
import com.titlani.mesh.mesh.MeshRouter
import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.PacketType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun codecRoundTripPreservesAllFields() {
        val original = samplePacket(id = "pkt_rt_1", ttl = 50, hops = 3, isImportant = true)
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
        // Presupuesto ajustado para que quepan ~2 paquetes grandes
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
    fun deliveryAckCleansRelayAndSenderPendingQueue() {
        val router = MeshRouter(maxRelayBytes = 100_000L)
        val msg = samplePacket(id = "msg_42", isImportant = true)
        router.enqueueOwnOutgoing(msg)

        assertEquals(1, router.pendingOutgoingSize())
        assertEquals(1, router.relayQueueSize())

        val ack = samplePacket(
            id = "ack_for_42",
            type = PacketType.DELIVERY_ACK,
            ackTargetId = "msg_42"
        )
        router.onPacketReceived(ack, isForMe = true)

        assertEquals(0, router.pendingOutgoingSize())
        assertFalse(router.getPacketsToSync().any { it.id == "msg_42" })
    }
}
