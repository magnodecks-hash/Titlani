package com.titlani.mesh.model

enum class AppLanguage(val code: String) {
    ES("es"),
    EN("en");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            if (code.equals("en", ignoreCase = true)) EN else ES
    }
}

enum class PacketType(val wire: String) {
    DIRECT_MESSAGE("dm"),
    GROUP_MESSAGE("gm"),
    CONTACT_REQUEST("cr"),
    CONTACT_ACCEPT("ca"),
    DELIVERY_ACK("ack"),
    GROUP_INVITE("gi");

    companion object {
        fun fromWire(wire: String): PacketType? = entries.firstOrNull { it.wire == wire }
    }
}

enum class MessageStatus(val wire: String) {
    SENDING("sending"),
    RELAYED("relayed"),
    DELIVERED("delivered");

    companion object {
        fun fromWire(wire: String): MessageStatus =
            entries.firstOrNull { it.wire == wire } ?: SENDING
    }
}

/**
 * Identidad criptografica local generada estilo blockchain dentro del celular.
 * La llave privada jamas sale del dispositivo.
 */
data class LocalIdentity(
    val ed25519PrivateHex: String,
    val ed25519PublicHex: String,
    val x25519PrivateHex: String,
    val x25519PublicHex: String,
    val displayName: String
) {
    /** Llave publica directa que el usuario comparte solo con quien elija. */
    val directKey: String
        get() = "tit1_${ed25519PublicHex}_${x25519PublicHex}"

    /** Respaldo privado para guardar en papel; nunca se transmite por la red mesh. */
    val privateBackupKey: String
        get() = "titpriv_${ed25519PrivateHex}_${x25519PrivateHex}"

    /** Version abreviada facil de leer en pantalla. */
    val shortId: String
        get() = "tit1_${ed25519PublicHex.take(10)}...${x25519PublicHex.takeLast(6)}"
}

data class Contact(
    val id: String, // directKey del contacto
    val displayName: String,
    val ed25519PublicHex: String,
    val x25519PublicHex: String,
    val addedAt: Long,
    val unreadCount: Int = 0
)

data class GroupInfo(
    val id: String,
    val name: String,
    val symmetricKeyHex: String, // Llave AES-256 (32 bytes en hex) compartida solo por el grupo
    val createdAt: Long,
    val unreadCount: Int = 0,
    val muted: Boolean = false,
    val hasUnreadMention: Boolean = false
) {
    val inviteCode: String
        get() = "titgrp_${id}_${symmetricKeyHex}_${name.replace("_", "-").take(40)}"
}

data class ChatMessage(
    val id: String,
    val conversationId: String, // contact.id o group.id
    val isGroup: Boolean,
    val senderName: String,
    val senderPseudoId: String, // En grupos: seudonimo unico no vinculable a la llave directa
    val text: String,
    val timestamp: Long,
    val isOutgoing: Boolean,
    val hopsUsed: Int = 0,
    val status: MessageStatus = MessageStatus.SENDING,
    val isImportant: Boolean = false,
    val sortOrder: Long = timestamp
)

/**
 * Persona cercana detectada por Bluetooth (BLE o puente Clasico) cuando tiene "Ser descubierto" encendido.
 */
data class NearbyDiscoverableUser(
    val displayName: String,
    val directKey: String,
    val address: String,
    val lastSeenAt: Long
)

/**
 * Solicitud privada desde un grupo comunitario para intercambiar llaves directas.
 * Solo si el destinatario acepta se revela la llave directa en forma cifrada.
 */
data class PendingContactRequest(
    val id: String,
    val groupId: String,
    val groupName: String,
    val fromName: String,
    val fromPseudoId: String,
    val requesterEphemeralX25519Hex: String,
    val encryptedPayloadBase64: String,
    val nonceBase64: String,
    val createdAt: Long
)

/**
 * Paquete que salta de celular en celular via Bluetooth LE y Puente Clasico (RFCOMM).
 * Los nodos intermedios no pueden leer payloadBase64 y no conocen la identidad real.
 */
data class MeshPacket(
    val id: String,
    val type: PacketType,
    val recipientHash: String, // SHA-256 truncado de la llave directa, groupId o seudonimo destino
    val senderPseudoId: String,
    val senderName: String,
    val payloadBase64: String,
    val nonceBase64: String,
    val ephemeralPubHex: String, // Usado en solicitudes/aceptaciones privadas de contacto
    val signatureHex: String,
    val ttl: Int,
    val hops: Int,
    val createdAt: Long,
    val isImportant: Boolean = false,
    val ackTargetId: String = "" // ID del paquete confirmado cuando type == DELIVERY_ACK
)

data class AppSettings(
    val language: AppLanguage = AppLanguage.ES,
    val repeaterEnabled: Boolean = true,
    val wifiDirectEnabled: Boolean = true,
    val classicBridgeEnabled: Boolean = true,
    val maxHops: Int = 25,
    val relayStorageMb: Int = 50,
    val soundEnabled: Boolean = true,
    val notificationPreview: Boolean = true,
    val largeText: Boolean = false,
    val appLockEnabled: Boolean = false,
    val appLockTimeoutSec: Int = 0 // 0 = Inmediato, 5, 10, 30, 60
)
