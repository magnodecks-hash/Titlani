package com.titlani.mesh.mesh

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.titlani.mesh.MainActivity
import com.titlani.mesh.R
import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.crypto.CryptoEngine.fromHex
import com.titlani.mesh.data.PreferencesStore
import com.titlani.mesh.data.TitlaniDatabase
import com.titlani.mesh.model.ChatMessage
import com.titlani.mesh.model.Contact
import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.MessageStatus
import com.titlani.mesh.model.PacketType
import com.titlani.mesh.model.PendingContactRequest
import com.titlani.mesh.ui.stringsFor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Motor en segundo plano de Titlani que vive en TitlaniApp.
 * Descifra, guarda en SQLite con orden monotono, envia ACK, procesa invitaciones a grupos
 * y muestra notificaciones con vista previa AUN CUANDO la interfaz este cerrada.
 */
class MeshEngine(
    private val context: Context,
    private val prefs: PreferencesStore,
    private val db: TitlaniDatabase,
    private val router: MeshRouter,
    private val triggerSync: () -> Unit
) {
    private val _dataVersion = MutableStateFlow(0L)
    val dataVersion: StateFlow<Long> = _dataVersion

    @Volatile
    var activeConversationId: String? = null

    init {
        createMessageNotificationChannel()
    }

    fun notifyDataChanged() {
        _dataVersion.value = _dataVersion.value + 1L
    }

    fun handleIncomingPacket(packet: MeshPacket) {
        val identity = prefs.getOrCreateIdentity()
        val settings = prefs.loadSettings()
        val s = stringsFor(settings.language)
        val myDirectHash = CryptoEngine.routingHash(identity.directKey)
        val groups = db.getAllGroups()
        val myGroupPseudos = groups.associateBy {
            CryptoEngine.routingHash(CryptoEngine.deriveGroupPseudonym(identity, it.id))
        }
        val groupByHash = groups.associateBy { CryptoEngine.routingHash(it.id) }

        val isForMe = when (packet.type) {
            PacketType.DIRECT_MESSAGE -> packet.recipientHash == myDirectHash
            PacketType.GROUP_MESSAGE -> groupByHash.containsKey(packet.recipientHash)
            PacketType.CONTACT_REQUEST -> myGroupPseudos.containsKey(packet.recipientHash)
            PacketType.CONTACT_ACCEPT -> myGroupPseudos.containsKey(packet.recipientHash)
            PacketType.DELIVERY_ACK -> packet.recipientHash == myDirectHash
            PacketType.GROUP_INVITE -> packet.recipientHash == myDirectHash
        }

        val isNew = router.onPacketReceived(packet, isForMe = isForMe)
        if (!isNew) return

        when (packet.type) {
            PacketType.DELIVERY_ACK -> {
                if (packet.ackTargetId.isNotEmpty()) {
                    db.updateMessageStatus(packet.ackTargetId, MessageStatus.DELIVERED)
                    router.markDelivered(packet.ackTargetId)
                    notifyDataChanged()
                }
            }

            PacketType.DIRECT_MESSAGE -> {
                if (!isForMe) return
                val contacts = db.getAllContacts()
                val senderContact = contacts.firstOrNull {
                    CryptoEngine.routingHash(it.id) == packet.senderPseudoId
                } ?: return

                val validSig = CryptoEngine.verifyEd25519(
                    senderContact.ed25519PublicHex,
                    "${packet.id}|${packet.payloadBase64}|${packet.nonceBase64}",
                    packet.signatureHex
                )
                if (!validSig) return

                val sharedKey = CryptoEngine.deriveSharedSecret(
                    identity.x25519PrivateHex,
                    senderContact.x25519PublicHex
                )
                val decrypted = CryptoEngine.decryptAesGcm(
                    sharedKey,
                    packet.payloadBase64,
                    packet.nonceBase64,
                    associatedData = packet.id
                ) ?: return

                val lines = decrypted.split("\n", limit = 3)
                val text = if (lines.size == 3) lines[2] else decrypted

                val order = db.nextSortOrder(senderContact.id)
                db.insertMessage(
                    ChatMessage(
                        id = packet.id,
                        conversationId = senderContact.id,
                        isGroup = false,
                        senderName = senderContact.displayName,
                        senderPseudoId = senderContact.id,
                        text = text,
                        timestamp = packet.createdAt,
                        isOutgoing = false,
                        hopsUsed = packet.hops,
                        status = MessageStatus.DELIVERED,
                        isImportant = packet.isImportant,
                        sortOrder = order
                    )
                )

                val isOpenNow = activeConversationId == senderContact.id
                if (!isOpenNow) {
                    db.incrementContactUnread(senderContact.id)
                }

                sendDeliveryAck(packet, myDirectHash, settings.maxHops)

                if (!isOpenNow) {
                    val title = if (settings.notificationPreview) senderContact.displayName else s.appName
                    val body = if (settings.notificationPreview) text else s.privateNotificationText
                    showMessageNotification(
                        notificationId = senderContact.id.hashCode(),
                        title = title,
                        body = body,
                        openType = EXTRA_TYPE_CONTACT,
                        openId = senderContact.id,
                        playSound = settings.soundEnabled
                    )
                } else if (settings.soundEnabled) {
                    playGentleAlert()
                }
                notifyDataChanged()
            }

            PacketType.GROUP_INVITE -> {
                if (!isForMe) return
                val contacts = db.getAllContacts()
                val senderContact = contacts.firstOrNull {
                    CryptoEngine.routingHash(it.id) == packet.senderPseudoId
                } ?: return

                val validSig = CryptoEngine.verifyEd25519(
                    senderContact.ed25519PublicHex,
                    "${packet.id}|${packet.payloadBase64}|${packet.nonceBase64}",
                    packet.signatureHex
                )
                if (!validSig) return

                val sharedKey = CryptoEngine.deriveSharedSecret(
                    identity.x25519PrivateHex,
                    senderContact.x25519PublicHex
                )
                val decrypted = CryptoEngine.decryptAesGcm(
                    sharedKey,
                    packet.payloadBase64,
                    packet.nonceBase64,
                    associatedData = packet.id
                ) ?: return

                val parsedGroup = CryptoEngine.parseGroupInvite(decrypted.trim()) ?: return
                val existing = groups.firstOrNull { it.id == parsedGroup.id }
                db.upsertGroup(
                    if (existing != null) {
                        existing.copy(name = parsedGroup.name)
                    } else {
                        parsedGroup
                    }
                )
                sendDeliveryAck(packet, myDirectHash, settings.maxHops)

                val body = if (settings.notificationPreview) {
                    s.addedYouToGroupNotice(senderContact.displayName, parsedGroup.name)
                } else {
                    s.privateNotificationText
                }
                showMessageNotification(
                    notificationId = parsedGroup.id.hashCode(),
                    title = s.appName,
                    body = body,
                    openType = EXTRA_TYPE_GROUP,
                    openId = parsedGroup.id,
                    playSound = settings.soundEnabled
                )
                notifyDataChanged()
            }

            PacketType.GROUP_MESSAGE -> {
                val group = groupByHash[packet.recipientHash] ?: return
                val decrypted = CryptoEngine.decryptAesGcm(
                    group.symmetricKeyHex.fromHex(),
                    packet.payloadBase64,
                    packet.nonceBase64,
                    associatedData = group.id
                ) ?: return
                val lines = decrypted.split("\n", limit = 2)
                val senderName = if (lines.size == 2) lines[0] else "Miembro"
                val text = if (lines.size == 2) lines[1] else decrypted

                val myGroupPseudo = CryptoEngine.deriveGroupPseudonym(identity, group.id)
                val mentionedMe = isMentioningUser(text, identity.displayName, myGroupPseudo)

                val order = db.nextSortOrder(group.id)
                db.insertMessage(
                    ChatMessage(
                        id = packet.id,
                        conversationId = group.id,
                        isGroup = true,
                        senderName = senderName,
                        senderPseudoId = packet.senderPseudoId,
                        text = text,
                        timestamp = packet.createdAt,
                        isOutgoing = false,
                        hopsUsed = packet.hops,
                        status = MessageStatus.DELIVERED,
                        isImportant = packet.isImportant,
                        sortOrder = order
                    )
                )

                val isOpenNow = activeConversationId == group.id
                if (!isOpenNow) {
                    db.incrementGroupUnread(group.id)
                    if (mentionedMe) {
                        db.markGroupUnreadMention(group.id)
                    }
                }

                if (!group.muted) {
                    if (!isOpenNow) {
                        val title = if (settings.notificationPreview) group.name else s.appName
                        val previewBody = if (mentionedMe) "@ $senderName: $text" else "$senderName: $text"
                        val body = if (settings.notificationPreview) previewBody else s.privateNotificationText
                        showMessageNotification(
                            notificationId = group.id.hashCode(),
                            title = title,
                            body = body,
                            openType = EXTRA_TYPE_GROUP,
                            openId = group.id,
                            playSound = settings.soundEnabled
                        )
                    } else if (settings.soundEnabled) {
                        playGentleAlert()
                    }
                }
                notifyDataChanged()
            }

            PacketType.CONTACT_REQUEST -> {
                val group = myGroupPseudos[packet.recipientHash] ?: return
                val myGroupPseudo = CryptoEngine.deriveGroupPseudonym(identity, group.id)
                val decrypted = CryptoEngine.decryptAesGcm(
                    group.symmetricKeyHex.fromHex(),
                    packet.payloadBase64,
                    packet.nonceBase64,
                    associatedData = myGroupPseudo
                ) ?: return
                val lines = decrypted.split("\n")
                if (lines.size < 4) return
                val fromName = lines[3].trim().ifEmpty { "Usuario" }

                db.insertContactRequest(
                    PendingContactRequest(
                        id = packet.id,
                        groupId = group.id,
                        groupName = group.name,
                        fromName = fromName,
                        fromPseudoId = packet.senderPseudoId,
                        requesterEphemeralX25519Hex = packet.ephemeralPubHex,
                        encryptedPayloadBase64 = packet.payloadBase64,
                        nonceBase64 = packet.nonceBase64,
                        createdAt = packet.createdAt
                    )
                )
                val body = if (settings.notificationPreview) {
                    s.wantsToConnectFrom(fromName, group.name)
                } else {
                    s.privateNotificationText
                }
                showMessageNotification(
                    notificationId = packet.id.hashCode(),
                    title = s.appName,
                    body = body,
                    openType = "",
                    openId = "",
                    playSound = settings.soundEnabled
                )
                notifyDataChanged()
            }

            PacketType.CONTACT_ACCEPT -> {
                if (!isForMe) return
                val originalReqId = packet.senderPseudoId
                val ephemeralPriv = prefs.consumeOutgoingContactRequestEphemeral(originalReqId) ?: return
                val shared = CryptoEngine.deriveSharedSecret(ephemeralPriv, packet.ephemeralPubHex)
                val decrypted = CryptoEngine.decryptAesGcm(
                    shared,
                    packet.payloadBase64,
                    packet.nonceBase64,
                    associatedData = originalReqId
                ) ?: return
                val lines = decrypted.split("\n")
                if (lines.size < 2) return
                val parsed = CryptoEngine.parseDirectKey(lines[0]) ?: return
                val name = lines[1].trim().ifEmpty { "Contacto" }

                db.upsertContact(
                    Contact(
                        id = parsed.directKey,
                        displayName = name,
                        ed25519PublicHex = parsed.ed25519PublicHex,
                        x25519PublicHex = parsed.x25519PublicHex,
                        addedAt = System.currentTimeMillis()
                    )
                )
                val body = if (settings.notificationPreview) {
                    "$name · ${s.contactAdded}"
                } else {
                    s.privateNotificationText
                }
                showMessageNotification(
                    notificationId = parsed.directKey.hashCode(),
                    title = s.appName,
                    body = body,
                    openType = EXTRA_TYPE_CONTACT,
                    openId = parsed.directKey,
                    playSound = settings.soundEnabled
                )
                notifyDataChanged()
            }
        }
    }

    private fun sendDeliveryAck(packet: MeshPacket, myDirectHash: String, maxHops: Int) {
        val ackPacket = MeshPacket(
            id = CryptoEngine.randomPacketId(),
            type = PacketType.DELIVERY_ACK,
            recipientHash = packet.senderPseudoId,
            senderPseudoId = myDirectHash,
            senderName = "",
            payloadBase64 = "",
            nonceBase64 = "",
            ephemeralPubHex = "",
            signatureHex = "",
            ttl = maxHops,
            hops = 0,
            createdAt = System.currentTimeMillis(),
            isImportant = true,
            ackTargetId = packet.id
        )
        router.enqueueOwnOutgoing(ackPacket)
        triggerSync()
    }

    private fun createMessageNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                MSG_CHANNEL_ID,
                "Titlani Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Encrypted offline message alerts"
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.createNotificationChannel(channel)
        }
    }

    private fun showMessageNotification(
        notificationId: Int,
        title: String,
        body: String,
        openType: String,
        openId: String,
        playSound: Boolean
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                if (playSound) playGentleAlert()
                return
            }
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TYPE, openType)
            putExtra(EXTRA_OPEN_ID, openId)
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId and 0x7FFF,
            intent,
            piFlags
        )

        val builder = NotificationCompat.Builder(context, MSG_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_titlani)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)

        if (!playSound) {
            builder.setSilent(true)
        }

        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.notify(notificationId, builder.build())
        }
    }

    @Suppress("DEPRECATION")
    private fun playGentleAlert() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, uri)?.play()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib?.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vib?.vibrate(90L)
                }
            }
        }
    }

    companion object {
        private const val MSG_CHANNEL_ID = "titlani_messages_channel"
        const val EXTRA_OPEN_TYPE = "titlani_open_type"
        const val EXTRA_OPEN_ID = "titlani_open_id"
        const val EXTRA_TYPE_CONTACT = "contact"
        const val EXTRA_TYPE_GROUP = "group"

        fun shortGroupTag(pseudoId: String): String {
            val raw = pseudoId.removePrefix("gp_").take(4).uppercase()
            return if (raw.isEmpty()) "#0000" else "#$raw"
        }

        fun isMentioningUser(text: String, displayName: String, groupPseudoId: String): Boolean {
            val lower = text.lowercase()
            val tag = shortGroupTag(groupPseudoId).lowercase()
            if (lower.contains(tag)) return true
            val cleanName = displayName.trim().lowercase()
            if (cleanName.length >= 2 && lower.contains("@$cleanName")) return true
            return false
        }
    }
}
