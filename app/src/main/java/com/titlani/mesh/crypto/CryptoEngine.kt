package com.titlani.mesh.crypto

import com.titlani.mesh.model.GroupInfo
import com.titlani.mesh.model.LocalIdentity
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.params.X25519KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.bouncycastle.util.encoders.Base64
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedBlob(
    val ciphertextBase64: String,
    val nonceBase64: String
)

data class ParsedDirectKey(
    val directKey: String,
    val ed25519PublicHex: String,
    val x25519PublicHex: String
)

data class EphemeralKeyPair(
    val privateHex: String,
    val publicHex: String
)

/**
 * Motor criptografico 100% offline de Titlani.
 * - Identidad: Ed25519 (256 bits) + X25519 (256 bits), colision practicamente imposible (~2^256).
 * - Cifrado de mensajes: AES-256-GCM con nonces aleatorios de 96 bits.
 * - Privacidad en grupos: seudonimos por grupo derivados por hash unidireccional (nunca exponen la llave directa).
 * - Compatible con Android 5.0+ (API 21+) usando Base64 de BouncyCastle.
 */
object CryptoEngine {

    private val secureRandom = SecureRandom()
    private const val AES_GCM_TAG_BITS = 128
    private const val AES_GCM_NONCE_BYTES = 12

    fun generateLocalIdentity(displayName: String = "Titlani"): LocalIdentity {
        val edGen = Ed25519KeyPairGenerator()
        edGen.init(Ed25519KeyGenerationParameters(secureRandom))
        val edPair = edGen.generateKeyPair()
        val edPriv = (edPair.private as Ed25519PrivateKeyParameters).encoded
        val edPub = (edPair.public as Ed25519PublicKeyParameters).encoded

        val xGen = X25519KeyPairGenerator()
        xGen.init(X25519KeyGenerationParameters(secureRandom))
        val xPair = xGen.generateKeyPair()
        val xPriv = (xPair.private as X25519PrivateKeyParameters).encoded
        val xPub = (xPair.public as X25519PublicKeyParameters).encoded

        return LocalIdentity(
            ed25519PrivateHex = edPriv.toHex(),
            ed25519PublicHex = edPub.toHex(),
            x25519PrivateHex = xPriv.toHex(),
            x25519PublicHex = xPub.toHex(),
            displayName = displayName
        )
    }

    fun generateEphemeralX25519(): EphemeralKeyPair {
        val xGen = X25519KeyPairGenerator()
        xGen.init(X25519KeyGenerationParameters(secureRandom))
        val pair = xGen.generateKeyPair()
        val priv = (pair.private as X25519PrivateKeyParameters).encoded
        val pub = (pair.public as X25519PublicKeyParameters).encoded
        return EphemeralKeyPair(priv.toHex(), pub.toHex())
    }

    fun generateNewGroup(name: String): GroupInfo {
        val groupIdBytes = ByteArray(10)
        val symKeyBytes = ByteArray(32)
        secureRandom.nextBytes(groupIdBytes)
        secureRandom.nextBytes(symKeyBytes)
        return GroupInfo(
            id = "grp_" + groupIdBytes.toHex(),
            name = name.trim().ifEmpty { "Comunidad" },
            symmetricKeyHex = symKeyBytes.toHex(),
            createdAt = System.currentTimeMillis()
        )
    }

    fun randomPacketId(): String {
        val bytes = ByteArray(12)
        secureRandom.nextBytes(bytes)
        return bytes.toHex()
    }

    /**
     * Seudonimo estable por grupo para este usuario, pero imposible de revertir
     * para obtener su llave directa tit1_...
     */
    fun deriveGroupPseudonym(identity: LocalIdentity, groupId: String): String {
        val input = "titlani-group-pseudo|$groupId|${identity.ed25519PrivateHex}"
        return "gp_" + sha256Hex(input).take(16)
    }

    /**
     * Hash corto de enrutamiento para que los celulares intermedios sepan a quien
     * reenviar sin conocer nombres ni llaves completas.
     */
    fun routingHash(targetIdentifier: String): String {
        return sha256Hex("titlani-route|$targetIdentifier").take(24)
    }

    fun deriveSharedSecret(myX25519PrivateHex: String, theirX25519PublicHex: String): ByteArray {
        val priv = X25519PrivateKeyParameters(myX25519PrivateHex.fromHex(), 0)
        val pub = X25519PublicKeyParameters(theirX25519PublicHex.fromHex(), 0)
        val agreement = X25519Agreement()
        agreement.init(priv)
        val rawShared = ByteArray(agreement.agreementSize)
        agreement.calculateAgreement(pub, rawShared, 0)
        // KDF simple con SHA-256 + dominio fijo para derivar llave AES-256 uniforme
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update("titlani-e2ee-v1".toByteArray(StandardCharsets.UTF_8))
        digest.update(rawShared)
        return digest.digest()
    }

    fun encryptAesGcm(key32Bytes: ByteArray, plaintext: String, associatedData: String = ""): EncryptedBlob {
        require(key32Bytes.size == 32) { "Se requiere llave AES de 256 bits (32 bytes)" }
        val nonce = ByteArray(AES_GCM_NONCE_BYTES)
        secureRandom.nextBytes(nonce)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key32Bytes, "AES"),
            GCMParameterSpec(AES_GCM_TAG_BITS, nonce)
        )
        if (associatedData.isNotEmpty()) {
            cipher.updateAAD(associatedData.toByteArray(StandardCharsets.UTF_8))
        }
        val encrypted = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        return EncryptedBlob(
            ciphertextBase64 = Base64.toBase64String(encrypted),
            nonceBase64 = Base64.toBase64String(nonce)
        )
    }

    fun decryptAesGcm(
        key32Bytes: ByteArray,
        ciphertextBase64: String,
        nonceBase64: String,
        associatedData: String = ""
    ): String? {
        return try {
            require(key32Bytes.size == 32)
            val ciphertext = Base64.decode(ciphertextBase64)
            val nonce = Base64.decode(nonceBase64)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key32Bytes, "AES"),
                GCMParameterSpec(AES_GCM_TAG_BITS, nonce)
            )
            if (associatedData.isNotEmpty()) {
                cipher.updateAAD(associatedData.toByteArray(StandardCharsets.UTF_8))
            }
            val plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun signEd25519(ed25519PrivateHex: String, message: String): String {
        val signer = Ed25519Signer()
        signer.init(true, Ed25519PrivateKeyParameters(ed25519PrivateHex.fromHex(), 0))
        val bytes = message.toByteArray(StandardCharsets.UTF_8)
        signer.update(bytes, 0, bytes.size)
        return signer.generateSignature().toHex()
    }

    fun verifyEd25519(ed25519PublicHex: String, message: String, signatureHex: String): Boolean {
        return try {
            val verifier = Ed25519Signer()
            verifier.init(false, Ed25519PublicKeyParameters(ed25519PublicHex.fromHex(), 0))
            val bytes = message.toByteArray(StandardCharsets.UTF_8)
            verifier.update(bytes, 0, bytes.size)
            verifier.verifySignature(signatureHex.fromHex())
        } catch (_: Exception) {
            false
        }
    }

    fun parseDirectKey(raw: String): ParsedDirectKey? {
        val cleaned = raw.trim()
        val parts = cleaned.split("_")
        if (parts.size != 3 || parts[0] != "tit1") return null
        val edPub = parts[1].lowercase()
        val xPub = parts[2].lowercase()
        if (edPub.length != 64 || xPub.length != 64) return null
        if (!edPub.isValidHex() || !xPub.isValidHex()) return null
        return ParsedDirectKey(
            directKey = "tit1_${edPub}_${xPub}",
            ed25519PublicHex = edPub,
            x25519PublicHex = xPub
        )
    }

    /**
     * Restaura la identidad local completa (y exactamente la misma llave publica tit1_...)
     * a partir de un respaldo privado titpriv_<ed25519PrivHex>_<x25519PrivHex>.
     */
    fun restoreIdentityFromPrivateBackup(raw: String, displayName: String = "Titlani"): LocalIdentity? {
        val cleaned = raw.trim()
        val parts = cleaned.split("_")
        if (parts.size != 3 || parts[0] != "titpriv") return null
        val edPrivHex = parts[1].lowercase()
        val xPrivHex = parts[2].lowercase()
        if (edPrivHex.length != 64 || xPrivHex.length != 64) return null
        if (!edPrivHex.isValidHex() || !xPrivHex.isValidHex()) return null

        return try {
            val edPrivParams = Ed25519PrivateKeyParameters(edPrivHex.fromHex(), 0)
            val edPubHex = edPrivParams.generatePublicKey().encoded.toHex()
            val xPrivParams = X25519PrivateKeyParameters(xPrivHex.fromHex(), 0)
            val xPubHex = xPrivParams.generatePublicKey().encoded.toHex()
            LocalIdentity(
                ed25519PrivateHex = edPrivHex,
                ed25519PublicHex = edPubHex,
                x25519PrivateHex = xPrivHex,
                x25519PublicHex = xPubHex,
                displayName = displayName.trim().take(32).ifEmpty { "Titlani" }
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseGroupInvite(raw: String): GroupInfo? {
        val cleaned = raw.trim()
        if (!cleaned.startsWith("titgrp_")) return null
        val rest = cleaned.removePrefix("titgrp_")
        // Formato: grp_<20hex>_<64hex>_<nombre>
        val firstPrefix = rest.indexOf("_")
        if (firstPrefix <= 0) return null
        val secondUnderscore = rest.indexOf("_", firstPrefix + 1)
        if (secondUnderscore <= firstPrefix) return null
        val thirdUnderscore = rest.indexOf("_", secondUnderscore + 1)
        if (thirdUnderscore <= secondUnderscore) return null

        val groupId = rest.substring(0, secondUnderscore)
        val symKey = rest.substring(secondUnderscore + 1, thirdUnderscore).lowercase()
        val name = rest.substring(thirdUnderscore + 1).trim().ifEmpty { "Comunidad" }

        if (!groupId.startsWith("grp_") || symKey.length != 64 || !symKey.isValidHex()) return null
        return GroupInfo(
            id = groupId,
            name = name,
            symmetricKeyHex = symKey,
            createdAt = System.currentTimeMillis()
        )
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(input.toByteArray(StandardCharsets.UTF_8)).toHex()
    }

    fun ByteArray.toHex(): String {
        val hexChars = CharArray(size * 2)
        val lookup = "0123456789abcdef"
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            hexChars[i * 2] = lookup[v ushr 4]
            hexChars[i * 2 + 1] = lookup[v and 0x0F]
        }
        return String(hexChars)
    }

    fun String.fromHex(): ByteArray {
        require(length % 2 == 0) { "Cadena hex invalida" }
        val result = ByteArray(length / 2)
        var i = 0
        while (i < length) {
            val hi = Character.digit(this[i], 16)
            val lo = Character.digit(this[i + 1], 16)
            require(hi >= 0 && lo >= 0) { "Caracter hex invalido" }
            result[i / 2] = ((hi shl 4) + lo).toByte()
            i += 2
        }
        return result
    }

    private fun String.isValidHex(): Boolean =
        all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}
