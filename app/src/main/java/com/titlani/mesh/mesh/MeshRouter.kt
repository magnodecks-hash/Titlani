package com.titlani.mesh.mesh

import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.PacketType

/**
 * Enrutador DTN (Store-and-Forward) de Titlani (v1.0.4).
 *
 * Reglas disenadas con el usuario:
 * 1. SIN caducidad por tiempo: los paquetes no expiran por horas ni dias.
 * 2. Limite por ESPACIO en el buzon de reenvio (ej. 20 / 50 / 100 MB).
 * 3. Prioridad "Importante": si el espacio se llena, se limpian primero los paquetes
 *    normales mas antiguos y se protegen los marcados como importantes.
 * 4. Confirmacion de entrega (ACK): al recibirse un ACK, se borra el paquete del buzon
 *    de reenvio y de los reintentos pendientes del emisor.
 * 5. Deduplicacion por dispositivo cercano (sentByPeer): no vuelve a enviar paquetes
 *    ya entregados al mismo telefono, ahorrando bateria y acelerando mensajes nuevos.
 */
class MeshRouter(
    private val maxSeenIds: Int = 8000,
    maxRelayBytes: Long = 50L * 1024L * 1024L,
    private val onPersistPacket: ((packet: MeshPacket, isPendingOutgoing: Boolean) -> Unit)? = null,
    private val onDeletePersistedPacket: ((packetId: String) -> Unit)? = null,
    private val onClearPersistedQueue: (() -> Unit)? = null
) {
    private val lock = Any()
    private val seenIds = LinkedHashSet<String>()
    private val relayQueue = LinkedHashMap<String, MeshPacket>()
    private val relayPacketSizes = HashMap<String, Int>()
    private val pendingOutgoing = LinkedHashMap<String, MeshPacket>()
    private val syncedIdsByPeer = LinkedHashMap<String, LinkedHashSet<String>>()

    @Volatile
    private var maxRelayBytesLimit: Long = maxRelayBytes.coerceAtLeast(2048L)

    @Volatile
    private var currentRelayBytes: Long = 0L

    @Volatile
    var repeaterEnabled: Boolean = true

    /**
     * Restaura paquetes guardados en SQLite al arrancar la app o tras un reinicio.
     */
    fun restorePersistedQueue(relayPackets: List<MeshPacket>, pendingPackets: List<MeshPacket>) {
        synchronized(lock) {
            for (pkt in pendingPackets) {
                recordSeenLocked(pkt.id)
                if (expectsDeliveryAck(pkt.type)) {
                    pendingOutgoing[pkt.id] = pkt
                }
                addToRelayLocked(pkt, persist = false)
            }
            for (pkt in relayPackets) {
                recordSeenLocked(pkt.id)
                if (!relayQueue.containsKey(pkt.id)) {
                    addToRelayLocked(pkt, persist = false)
                }
            }
            enforceSpaceBudgetLocked(persistRemovals = true)
        }
    }

    fun updateRelaySpaceLimitBytes(bytes: Long) {
        synchronized(lock) {
            maxRelayBytesLimit = bytes.coerceAtLeast(2048L)
            enforceSpaceBudgetLocked(persistRemovals = true)
        }
    }

    /**
     * Registra un paquete creado por este telefono para reenviarlo cada vez que
     * aparezca un celular cercano. Solo los mensajes directos e invitaciones esperan ACK.
     */
    fun enqueueOwnOutgoing(packet: MeshPacket) {
        synchronized(lock) {
            recordSeenLocked(packet.id)
            val isPending = expectsDeliveryAck(packet.type)
            if (isPending) {
                pendingOutgoing[packet.id] = packet
            }
            addToRelayLocked(packet, persist = true, isPendingOutgoing = isPending)
        }
    }

    /**
     * Procesa un paquete recibido desde otro celular cercano.
     * @return true si es nuevo (no duplicado) y debe entregarse a la capa superior.
     */
    fun onPacketReceived(
        packet: MeshPacket,
        isForMe: Boolean
    ): Boolean {
        synchronized(lock) {
            if (seenIds.contains(packet.id)) {
                return false
            }
            recordSeenLocked(packet.id)

            if (packet.type == PacketType.DELIVERY_ACK && packet.ackTargetId.isNotEmpty()) {
                removeFromRelayLocked(packet.ackTargetId, persistRemoval = true)
                pendingOutgoing.remove(packet.ackTargetId)
                onDeletePersistedPacket?.invoke(packet.ackTargetId)
            }

            val shouldForward = repeaterEnabled && packet.ttl > 1 &&
                (!isForMe || packet.type == PacketType.GROUP_MESSAGE || packet.type == PacketType.DELIVERY_ACK)

            if (shouldForward) {
                val forwarded = packet.copy(
                    ttl = packet.ttl - 1,
                    hops = packet.hops + 1
                )
                addToRelayLocked(forwarded, persist = true, isPendingOutgoing = false)
            }
            return true
        }
    }

    /**
     * Devuelve paquetes listos para sincronizar con cualquier celular.
     * Prioridad: propios pendientes > ACKs > importantes > resto.
     */
    fun getPacketsToSync(limit: Int = 60): List<MeshPacket> =
        getPacketsToSyncForPeer(peerKey = null, limit = limit)

    /**
     * Devuelve solo los paquetes que aun NO han sido entregados a `peerKey`,
     * evitando reenvios repetitivos y ahorrando bateria entre celulares cercanos.
     */
    fun getPacketsToSyncForPeer(peerKey: String?, limit: Int = 60): List<MeshPacket> {
        synchronized(lock) {
            val alreadySent = if (peerKey != null) syncedIdsByPeer[peerKey] else null
            val ordered = LinkedHashMap<String, MeshPacket>()

            fun shouldInclude(id: String): Boolean =
                alreadySent == null || !alreadySent.contains(id)

            for ((id, pkt) in pendingOutgoing) {
                if (shouldInclude(id)) {
                    ordered[id] = pkt
                    if (ordered.size >= limit) return ordered.values.toList()
                }
            }
            for ((id, pkt) in relayQueue) {
                if ((pkt.type == PacketType.DELIVERY_ACK || pkt.isImportant) && shouldInclude(id)) {
                    ordered[id] = pkt
                    if (ordered.size >= limit) return ordered.values.toList()
                }
            }
            for ((id, pkt) in relayQueue) {
                if (!ordered.containsKey(id) && shouldInclude(id)) {
                    ordered[id] = pkt
                    if (ordered.size >= limit) return ordered.values.toList()
                }
            }
            return ordered.values.toList()
        }
    }

    /**
     * Registra que `peerKey` ya recibio (o nos envio) estos paquetes para no reenviarselos.
     */
    fun markPacketsSyncedToPeer(peerKey: String, packetIds: Collection<String>) {
        if (peerKey.isEmpty() || packetIds.isEmpty()) return
        synchronized(lock) {
            val set = syncedIdsByPeer.getOrPut(peerKey) { LinkedHashSet() }
            for (id in packetIds) {
                set.add(id)
                while (set.size > MAX_SYNCED_IDS_PER_PEER) {
                    val oldest = set.iterator().next()
                    set.remove(oldest)
                }
            }
            while (syncedIdsByPeer.size > MAX_TRACKED_PEERS) {
                val oldestPeer = syncedIdsByPeer.keys.iterator().next()
                syncedIdsByPeer.remove(oldestPeer)
            }
        }
    }

    fun markDelivered(packetId: String) {
        synchronized(lock) {
            pendingOutgoing.remove(packetId)
            removeFromRelayLocked(packetId, persistRemoval = true)
            onDeletePersistedPacket?.invoke(packetId)
        }
    }

    fun relayQueueSize(): Int = synchronized(lock) { relayQueue.size }

    fun relayQueueBytes(): Long = synchronized(lock) { currentRelayBytes }

    fun pendingOutgoingSize(): Int = synchronized(lock) { pendingOutgoing.size }

    fun clearAll() {
        synchronized(lock) {
            seenIds.clear()
            relayQueue.clear()
            relayPacketSizes.clear()
            pendingOutgoing.clear()
            syncedIdsByPeer.clear()
            currentRelayBytes = 0L
            onClearPersistedQueue?.invoke()
        }
    }

    private fun expectsDeliveryAck(type: PacketType): Boolean =
        type == PacketType.DIRECT_MESSAGE || type == PacketType.GROUP_INVITE

    private fun recordSeenLocked(id: String) {
        seenIds.add(id)
        while (seenIds.size > maxSeenIds) {
            val oldest = seenIds.iterator().next()
            seenIds.remove(oldest)
        }
    }

    private fun addToRelayLocked(
        packet: MeshPacket,
        persist: Boolean,
        isPendingOutgoing: Boolean = false
    ) {
        val estimatedSize = estimatePacketBytes(packet)
        removeFromRelayLocked(packet.id, persistRemoval = false)
        relayQueue[packet.id] = packet
        relayPacketSizes[packet.id] = estimatedSize
        currentRelayBytes += estimatedSize
        if (persist) {
            onPersistPacket?.invoke(packet, isPendingOutgoing)
        }
        enforceSpaceBudgetLocked(persistRemovals = persist)
    }

    private fun removeFromRelayLocked(packetId: String, persistRemoval: Boolean) {
        val removed = relayQueue.remove(packetId)
        if (removed != null) {
            val size = relayPacketSizes.remove(packetId) ?: 0
            currentRelayBytes = (currentRelayBytes - size).coerceAtLeast(0L)
            if (persistRemoval && !pendingOutgoing.containsKey(packetId)) {
                onDeletePersistedPacket?.invoke(packetId)
            }
        }
    }

    private fun enforceSpaceBudgetLocked(persistRemovals: Boolean) {
        while (currentRelayBytes > maxRelayBytesLimit && relayQueue.isNotEmpty()) {
            var evictId: String? = null
            for ((id, pkt) in relayQueue) {
                if (!pkt.isImportant) {
                    evictId = id
                    break
                }
            }
            if (evictId == null) {
                evictId = relayQueue.keys.iterator().next()
            }
            removeFromRelayLocked(evictId, persistRemoval = persistRemovals)
        }
    }

    private fun estimatePacketBytes(packet: MeshPacket): Int {
        return 128 +
            packet.id.length +
            packet.recipientHash.length +
            packet.senderPseudoId.length +
            packet.senderName.length +
            packet.payloadBase64.length +
            packet.nonceBase64.length +
            packet.ephemeralPubHex.length +
            packet.signatureHex.length +
            packet.ackTargetId.length
    }

    companion object {
        private const val MAX_TRACKED_PEERS = 100
        private const val MAX_SYNCED_IDS_PER_PEER = 600
    }
}
