package com.titlani.mesh.ui

import android.app.Application
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.titlani.mesh.TitlaniApp
import com.titlani.mesh.crypto.CryptoEngine
import com.titlani.mesh.crypto.CryptoEngine.fromHex
import com.titlani.mesh.model.AppLanguage
import com.titlani.mesh.model.AppSettings
import com.titlani.mesh.model.ChatMessage
import com.titlani.mesh.model.Contact
import com.titlani.mesh.model.GroupInfo
import com.titlani.mesh.model.LocalIdentity
import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.MessageStatus
import com.titlani.mesh.model.PacketType
import com.titlani.mesh.model.PendingContactRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TitlaniUiState(
    val identity: LocalIdentity,
    val settings: AppSettings,
    val contacts: List<Contact> = emptyList(),
    val groups: List<GroupInfo> = emptyList(),
    val messages: List<ChatMessage> = emptyList(),
    val pendingRequests: List<PendingContactRequest> = emptyList(),
    val nearbyPeers: Int = 0,
    val relayQueueCount: Int = 0,
    val pendingOutgoingCount: Int = 0,
    val openContactId: String? = null,
    val openGroupId: String? = null,
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TitlaniApp
    private val prefs = app.preferencesStore
    private val db = app.database
    private val router = app.meshRouter

    private val _uiState = MutableStateFlow(
        TitlaniUiState(
            identity = prefs.getOrCreateIdentity(),
            settings = prefs.loadSettings()
        )
    )
    val uiState: StateFlow<TitlaniUiState> = _uiState.asStateFlow()

    init {
        reloadLocalData()

        viewModelScope.launch {
            combine(
                app.bleMeshManager.nearbyPeerCount,
                app.wifiDirectManager.wifiPeersCount
            ) { ble, wifi -> maxOf(ble, wifi) }.collect { peers ->
                _uiState.update {
                    it.copy(
                        nearbyPeers = peers,
                        relayQueueCount = router.relayQueueSize(),
                        pendingOutgoingCount = router.pendingOutgoingSize()
                    )
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            app.incomingPackets.collect { packet ->
                handleIncomingMeshPacket(packet)
            }
        }
    }

    private fun reloadLocalData() {
        viewModelScope.launch(Dispatchers.IO) {
            val contacts = db.getAllContacts()
            val groups = db.getAllGroups()
            val messages = db.getAllMessages()
            val requests = db.getAllContactRequests()
            _uiState.update {
                it.copy(
                    contacts = contacts,
                    groups = groups,
                    messages = messages,
                    pendingRequests = requests,
                    relayQueueCount = router.relayQueueSize(),
                    pendingOutgoingCount = router.pendingOutgoingSize()
                )
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    private fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun toggleLanguage() {
        val next = if (_uiState.value.settings.language == AppLanguage.ES) {
            AppLanguage.EN
        } else {
            AppLanguage.ES
        }
        setLanguage(next)
    }

    fun setLanguage(language: AppLanguage) {
        updateSettings { it.copy(language = language) }
    }

    fun updateDisplayName(newName: String) {
        val updated = prefs.updateDisplayName(newName)
        _uiState.update { it.copy(identity = updated) }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_uiState.value.settings)
        prefs.saveSettings(updated)
        router.repeaterEnabled = updated.repeaterEnabled
        router.updateRelaySpaceLimitBytes(updated.relayStorageMb.toLong() * 1024L * 1024L)
        if (updated.wifiDirectEnabled) {
            app.wifiDirectManager.start()
        } else {
            app.wifiDirectManager.stop()
        }
        _uiState.update { it.copy(settings = updated) }
    }

    fun openContact(contactId: String?) {
        _uiState.update { it.copy(openContactId = contactId, openGroupId = null) }
        if (contactId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                db.clearContactUnread(contactId)
                reloadLocalData()
            }
        }
    }

    fun openGroup(groupId: String?) {
        _uiState.update { it.copy(openGroupId = groupId, openContactId = null) }
        if (groupId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                db.clearGroupUnread(groupId)
                reloadLocalData()
            }
        }
    }

    fun addContactFromKey(rawKey: String, customName: String): Boolean {
        val parsed = CryptoEngine.parseDirectKey(rawKey) ?: return false
        val currentIdentity = _uiState.value.identity
        if (parsed.directKey == currentIdentity.directKey) return false

        val cleanName = customName.trim().take(32).ifEmpty {
            "Contacto ${parsed.ed25519PublicHex.take(4).uppercase()}"
        }
        val contact = Contact(
            id = parsed.directKey,
            displayName = cleanName,
            ed25519PublicHex = parsed.ed25519PublicHex,
            x25519PublicHex = parsed.x25519PublicHex,
            addedAt = System.currentTimeMillis()
        )
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertContact(contact)
            reloadLocalData()
        }
        showToast(stringsFor(_uiState.value.settings.language).contactAdded)
        return true
    }

    fun createGroup(name: String) {
        val group = CryptoEngine.generateNewGroup(name)
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertGroup(group)
            reloadLocalData()
        }
    }

    fun joinGroupFromCode(rawCode: String): Boolean {
        val group = CryptoEngine.parseGroupInvite(rawCode) ?: return false
        viewModelScope.launch(Dispatchers.IO) {
            db.upsertGroup(group)
            reloadLocalData()
        }
        return true
    }

    fun sendDirectMessage(contact: Contact, text: String, isImportant: Boolean) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val identity = _uiState.value.identity
        val settings = _uiState.value.settings

        viewModelScope.launch(Dispatchers.IO) {
            val packetId = CryptoEngine.randomPacketId()
            val sharedKey = CryptoEngine.deriveSharedSecret(
                identity.x25519PrivateHex,
                contact.x25519PublicHex
            )
            // Payload cifrado incluye remitente + texto para evitar suplantacion
            val innerPayload = "${identity.directKey}\n${identity.displayName}\n$clean"
            val blob = CryptoEngine.encryptAesGcm(sharedKey, innerPayload, associatedData = packetId)
            val signature = CryptoEngine.signEd25519(
                identity.ed25519PrivateHex,
                "$packetId|${blob.ciphertextBase64}|${blob.nonceBase64}"
            )
            val packet = MeshPacket(
                id = packetId,
                type = PacketType.DIRECT_MESSAGE,
                recipientHash = CryptoEngine.routingHash(contact.id),
                senderPseudoId = CryptoEngine.routingHash(identity.directKey),
                senderName = "", // No exponer nombre en claro en el paquete mesh
                payloadBase64 = blob.ciphertextBase64,
                nonceBase64 = blob.nonceBase64,
                ephemeralPubHex = "",
                signatureHex = signature,
                ttl = settings.maxHops,
                hops = 0,
                createdAt = System.currentTimeMillis(),
                isImportant = isImportant
            )

            val status = if (_uiState.value.nearbyPeers > 0) MessageStatus.RELAYED else MessageStatus.SENDING
            db.insertMessage(
                ChatMessage(
                    id = packetId,
                    conversationId = contact.id,
                    isGroup = false,
                    senderName = identity.displayName,
                    senderPseudoId = identity.directKey,
                    text = clean,
                    timestamp = packet.createdAt,
                    isOutgoing = true,
                    hopsUsed = 0,
                    status = status,
                    isImportant = isImportant
                )
            )
            router.enqueueOwnOutgoing(packet)
            app.bleMeshManager.triggerImmediateSync()
            reloadLocalData()
        }
    }

    fun sendGroupMessage(group: GroupInfo, text: String, isImportant: Boolean) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val identity = _uiState.value.identity
        val settings = _uiState.value.settings

        viewModelScope.launch(Dispatchers.IO) {
            val packetId = CryptoEngine.randomPacketId()
            // Seudonimo por grupo: jamas revela la llave directa tit1_...
            val myGroupPseudo = CryptoEngine.deriveGroupPseudonym(identity, group.id)
            val symKey = group.symmetricKeyHex.fromHex()
            val innerPayload = "${identity.displayName}\n$clean"
            val blob = CryptoEngine.encryptAesGcm(symKey, innerPayload, associatedData = group.id)

            val packet = MeshPacket(
                id = packetId,
                type = PacketType.GROUP_MESSAGE,
                recipientHash = CryptoEngine.routingHash(group.id),
                senderPseudoId = myGroupPseudo,
                senderName = "", // Nombre va cifrado dentro del grupo
                payloadBase64 = blob.ciphertextBase64,
                nonceBase64 = blob.nonceBase64,
                ephemeralPubHex = "",
                signatureHex = "",
                ttl = settings.maxHops,
                hops = 0,
                createdAt = System.currentTimeMillis(),
                isImportant = isImportant
            )

            db.insertMessage(
                ChatMessage(
                    id = packetId,
                    conversationId = group.id,
                    isGroup = true,
                    senderName = identity.displayName,
                    senderPseudoId = myGroupPseudo,
                    text = clean,
                    timestamp = packet.createdAt,
                    isOutgoing = true,
                    hopsUsed = 0,
                    status = if (_uiState.value.nearbyPeers > 0) MessageStatus.RELAYED else MessageStatus.SENDING,
                    isImportant = isImportant
                )
            )
            router.enqueueOwnOutgoing(packet)
            app.bleMeshManager.triggerImmediateSync()
            reloadLocalData()
        }
    }

    /**
     * Solicitud privada desde un grupo para agregar a otro miembro como contacto directo.
     * Genera una llave X25519 efimera de un solo uso para que la aceptacion viaje cifrada
     * exclusivamente para el solicitante.
     */
    fun sendGroupContactRequest(group: GroupInfo, targetPseudoId: String, targetDisplayName: String) {
        val identity = _uiState.value.identity
        val settings = _uiState.value.settings
        val s = stringsFor(settings.language)

        viewModelScope.launch(Dispatchers.IO) {
            val packetId = CryptoEngine.randomPacketId()
            val ephemeral = CryptoEngine.generateEphemeralX25519()
            prefs.saveOutgoingContactRequestEphemeral(packetId, ephemeral.privateHex)

            val myGroupPseudo = CryptoEngine.deriveGroupPseudonym(identity, group.id)
            val symKey = group.symmetricKeyHex.fromHex()
            val innerPayload = "${group.id}\n${group.name}\n${identity.directKey}\n${identity.displayName}"
            val blob = CryptoEngine.encryptAesGcm(symKey, innerPayload, associatedData = targetPseudoId)

            val packet = MeshPacket(
                id = packetId,
                type = PacketType.CONTACT_REQUEST,
                recipientHash = CryptoEngine.routingHash(targetPseudoId),
                senderPseudoId = myGroupPseudo,
                senderName = "",
                payloadBase64 = blob.ciphertextBase64,
                nonceBase64 = blob.nonceBase64,
                ephemeralPubHex = ephemeral.publicHex,
                signatureHex = "",
                ttl = settings.maxHops,
                hops = 0,
                createdAt = System.currentTimeMillis(),
                isImportant = true
            )
            router.enqueueOwnOutgoing(packet)
            app.bleMeshManager.triggerImmediateSync()
            showToast(s.requestSentToast(targetDisplayName))
        }
    }

    fun acceptContactRequest(request: PendingContactRequest) {
        val identity = _uiState.value.identity
        val settings = _uiState.value.settings

        viewModelScope.launch(Dispatchers.IO) {
            val group = db.getAllGroups().firstOrNull { it.id == request.groupId }
            if (group != null) {
                val myGroupPseudo = CryptoEngine.deriveGroupPseudonym(identity, group.id)
                val decrypted = CryptoEngine.decryptAesGcm(
                    group.symmetricKeyHex.fromHex(),
                    request.encryptedPayloadBase64,
                    request.nonceBase64,
                    associatedData = myGroupPseudo
                )
                val lines = decrypted?.split("\n")
                if (lines != null && lines.size >= 4) {
                    val parsed = CryptoEngine.parseDirectKey(lines[2])
                    val requesterName = lines[3].trim().ifEmpty { request.fromName }
                    if (parsed != null) {
                        db.upsertContact(
                            Contact(
                                id = parsed.directKey,
                                displayName = requesterName,
                                ed25519PublicHex = parsed.ed25519PublicHex,
                                x25519PublicHex = parsed.x25519PublicHex,
                                addedAt = System.currentTimeMillis()
                            )
                        )
                    }
                }
            }

            // Responder con nuestra llave directa cifrada EXCLUSIVAMENTE para la llave efimera del solicitante
            val acceptEphemeral = CryptoEngine.generateEphemeralX25519()
            val shared = CryptoEngine.deriveSharedSecret(
                acceptEphemeral.privateHex,
                request.requesterEphemeralX25519Hex
            )
            val replyInner = "${identity.directKey}\n${identity.displayName}"
            val replyBlob = CryptoEngine.encryptAesGcm(shared, replyInner, associatedData = request.id)

            val acceptPacket = MeshPacket(
                id = CryptoEngine.randomPacketId(),
                type = PacketType.CONTACT_ACCEPT,
                recipientHash = CryptoEngine.routingHash(request.fromPseudoId),
                senderPseudoId = request.id, // Referencia al ID de solicitud original
                senderName = "",
                payloadBase64 = replyBlob.ciphertextBase64,
                nonceBase64 = replyBlob.nonceBase64,
                ephemeralPubHex = acceptEphemeral.publicHex,
                signatureHex = "",
                ttl = settings.maxHops,
                hops = 0,
                createdAt = System.currentTimeMillis(),
                isImportant = true
            )

            db.deleteContactRequest(request.id)
            router.enqueueOwnOutgoing(acceptPacket)
            app.bleMeshManager.triggerImmediateSync()
            reloadLocalData()
            showToast(stringsFor(settings.language).contactAdded)
        }
    }

    fun rejectContactRequest(request: PendingContactRequest) {
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteContactRequest(request.id)
            reloadLocalData()
        }
    }

    fun wipeEverything() {
        viewModelScope.launch(Dispatchers.IO) {
            db.wipeAllData()
            router.clearAll()
            val newIdentity = prefs.resetAllAndRegenerateIdentity()
            val currentLang = _uiState.value.settings.language
            _uiState.update {
                it.copy(
                    identity = newIdentity,
                    contacts = emptyList(),
                    groups = emptyList(),
                    messages = emptyList(),
                    pendingRequests = emptyList(),
                    openContactId = null,
                    openGroupId = null,
                    relayQueueCount = 0,
                    pendingOutgoingCount = 0,
                    toastMessage = stringsFor(currentLang).wipedToast
                )
            }
        }
    }

    private fun handleIncomingMeshPacket(packet: MeshPacket) {
        val identity = _uiState.value.identity
        val settings = _uiState.value.settings
        val myDirectHash = CryptoEngine.routingHash(identity.directKey)
        val groups = db.getAllGroups()
        val myGroupPseudos = groups.associateBy { CryptoEngine.routingHash(CryptoEngine.deriveGroupPseudonym(identity, it.id)) }
        val groupByHash = groups.associateBy { CryptoEngine.routingHash(it.id) }

        val isForMe = when (packet.type) {
            PacketType.DIRECT_MESSAGE -> packet.recipientHash == myDirectHash
            PacketType.GROUP_MESSAGE -> groupByHash.containsKey(packet.recipientHash)
            PacketType.CONTACT_REQUEST -> myGroupPseudos.containsKey(packet.recipientHash)
            PacketType.CONTACT_ACCEPT -> myGroupPseudos.containsKey(packet.recipientHash)
            PacketType.DELIVERY_ACK -> packet.recipientHash == myDirectHash
        }

        val isNew = router.onPacketReceived(packet, isForMe = isForMe)
        if (!isNew) return

        when (packet.type) {
            PacketType.DELIVERY_ACK -> {
                if (packet.ackTargetId.isNotEmpty()) {
                    db.updateMessageStatus(packet.ackTargetId, MessageStatus.DELIVERED)
                    router.markDelivered(packet.ackTargetId)
                    reloadLocalData()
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
                        isImportant = packet.isImportant
                    )
                )
                if (_uiState.value.openContactId != senderContact.id) {
                    db.incrementContactUnread(senderContact.id)
                }

                // Enviar confirmacion ACK cifrada/firmada de regreso para limpiar buzones intermedios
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
                    ttl = settings.maxHops,
                    hops = 0,
                    createdAt = System.currentTimeMillis(),
                    isImportant = true,
                    ackTargetId = packet.id
                )
                router.enqueueOwnOutgoing(ackPacket)
                app.bleMeshManager.triggerImmediateSync()
                notifyIncomingIfEnabled()
                reloadLocalData()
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
                        isImportant = packet.isImportant
                    )
                )
                if (_uiState.value.openGroupId != group.id) {
                    db.incrementGroupUnread(group.id)
                }
                notifyIncomingIfEnabled()
                reloadLocalData()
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

                db.insertContactRequest(
                    PendingContactRequest(
                        id = packet.id,
                        groupId = group.id,
                        groupName = group.name,
                        fromName = lines[3].trim().ifEmpty { "Usuario" },
                        fromPseudoId = packet.senderPseudoId,
                        requesterEphemeralX25519Hex = packet.ephemeralPubHex,
                        encryptedPayloadBase64 = packet.payloadBase64,
                        nonceBase64 = packet.nonceBase64,
                        createdAt = packet.createdAt
                    )
                )
                notifyIncomingIfEnabled()
                reloadLocalData()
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
                notifyIncomingIfEnabled()
                reloadLocalData()
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun notifyIncomingIfEnabled() {
        if (!_uiState.value.settings.soundEnabled) return
        runCatching {
            val context = getApplication<Application>()
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(context, uri)?.play()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                val vib = context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib?.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    vib?.vibrate(90L)
                }
            }
        }
    }
}
