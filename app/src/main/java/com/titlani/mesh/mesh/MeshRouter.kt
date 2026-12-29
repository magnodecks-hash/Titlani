package com.titlani.mesh.mesh

import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.PacketType

/**
 * Enrutador DTN (Store-and-Forward) de Titlani.
 *
 * Reglas disenadas con el usuario:
 * 1. SIN caducidad por tiempo: los paquetes no expiran por horas ni dias.
 * 2. Limite por ESPACIO en el buzon de reenvio (ej. 20 / 50 / 100 MB).
 * 3. Prioridad "Importante": si el espacio se llena, se limpian primero los paquetes
 *    normales mas antiguos y se protegen los marcados como importantes.
 * 4. Confirmacion de entrega (ACK): al recibirse un ACK, se borra el paquete del buzon
 *    de reenvio y de los reintentos pendientes del emisor.
 * 5. Persistencia opcional en SQLite mediante callbacks para sobrevivir reinicios.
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
                if (pkt.type != PacketType.DELIVERY_ACK) {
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
     * aparezca un celular cercano hasta recibir ACK de entrega.
     */
    fun enqueueOwnOutgoing(packet: MeshPacket) {
        synchronized(lock) {
            recordSeenLocked(packet.id)
            val isPending = packet.type != PacketType.DELIVERY_ACK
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

            // Si es una confirmacion de entrega (ACK), limpia el paquete original
            if (packet.type == PacketType.DELIVERY_ACK && packet.ackTargetId.isNotEmpty()) {
                removeFromRelayLocked(packet.ackTargetId, persistRemoval = true)
                pendingOutgoing.remove(packet.ackTargetId)
                onDeletePersistedPacket?.invoke(packet.ackTargetId)
            }

            // Reenviar a otros celulares si el modo repetidor esta activo y quedan saltos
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
     * Devuelve paquetes listos para sincronizar cuando un celular nuevo entra en alcance.
     * Prioridad: propios pendientes > ACKs > importantes > resto.
     */
    fun getPacketsToSync(limit: Int = 60): List<MeshPacket> {
        synchronized(lock) {
            val ordered = LinkedHashMap<String, MeshPacket>()
            for ((id, pkt) in pendingOutgoing) {
                ordered[id] = pkt
                if (ordered.size >= limit) return ordered.values.toList()
            }
            for ((id, pkt) in relayQueue) {
                if (pkt.type == PacketType.DELIVERY_ACK || pkt.isImportant) {
                    ordered[id] = pkt
                    if (ordered.size >= limit) return ordered.values.toList()
                }
            }
            for ((id, pkt) in relayQueue) {
                if (!ordered.containsKey(id)) {
                    ordered[id] = pkt
                    if (ordered.size >= limit) return ordered.values.toList()
                }
            }
            return ordered.values.toList()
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
            currentRelayBytes = 0L
            onClearPersistedQueue?.invoke()
        }
    }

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
            // 1) Buscar primero el paquete NORMAL (no importante) mas antiguo
            var evictId: String? = null
            for ((id, pkt) in relayQueue) {
                if (!pkt.isImportant) {
                    evictId = id
                    break
                }
            }
            // 2) Solo si TODOS son importantes, liberar el mas antiguo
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
}
