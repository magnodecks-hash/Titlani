package com.titlani.mesh.ui

import android.app.Application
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
import com.titlani.mesh.model.NearbyDiscoverableUser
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
    val blePeersCount: Int = 0,
    val classicPeersCount: Int = 0,
    val wifiPeersCount: Int = 0,
    val bleActive: Boolean = false,
    val classicBridgeActive: Boolean = false,
    val pendingOutgoingCount: Int = 0,
    val discoverableRemainingSec: Int = 0,
    val nearbyDiscoverableUsers: List<NearbyDiscoverableUser> = emptyList(),
    val openContactId: String? = null,
    val openGroupId: String? = null,
    val toastMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TitlaniApp
    private val prefs = app.preferencesStore
    private val db = app.database
    private val router = app.meshRouter
    private val engine = app.meshEngine

    private val _uiState = MutableStateFlow(
        TitlaniUiState(
            identity = prefs.getOrCreateIdentity(),
            settings = prefs.loadSettings()
        )
    )
    val uiState: StateFlow<TitlaniUiState> = _uiState.asStateFlow()

    init {
        reloadLocalData()

        val bleCombined = combine(
            app.bleMeshManager.nearbyPeerCount,
            app.bleMeshManager.isRunning,
            app.bleMeshManager.discoverableRemainingSec,
            app.bleMeshManager.discoverableUsers
        ) { count, running, discSec, users ->
            BleSnap(count, running, discSec, users)
        }

        val classicCombined = combine(
            app.classicBridgeManager.nearbyPeerCount,
            app.classicBridgeManager.isRunning,
            app.classicBridgeManager.discoverableUsers,
            app.wifiDirectManager.wifiPeersCount
        ) { classicCount, classicRunning, classicUsers, wifiCount ->
            ClassicWifiSnap(classicCount, classicRunning, classicUsers, wifiCount)
        }

        viewModelScope.launch {
            combine(bleCombined, classicCombined) { ble, cw ->
                ble to cw
            }.collect { (ble, cw) ->
                // Si el temporizador de 2 minutos de "Ser descubierto" termina, apagar tambien en el puente clasico
                if (ble.discSec == 0) {
                    app.classicBridgeManager.setDiscoverable(false) { "" to "" }
                }

                // Combinar usuarios descubiertos de BLE y Puente Clasico sin duplicados por directKey
                val mergedMap = LinkedHashMap<String, NearbyDiscoverableUser>()
                for (u in ble.users) mergedMap[u.directKey] = u
                for (u in cw.classicUsers) {
                    if (!mergedMap.containsKey(u.directKey)) mergedMap[u.directKey] = u
                }
                val mergedUsers = mergedMap.values.sortedBy { it.displayName.lowercase() }
                val totalNearby = maxOf(ble.count + cw.classicCount, cw.wifiCount)

                _uiState.update {
                    it.copy(
                        nearbyPeers = totalNearby,
                        blePeersCount = ble.count,
                        classicPeersCount = cw.classicCount,
                        wifiPeersCount = cw.wifiCount,
                        bleActive = ble.running,
                        classicBridgeActive = cw.classicRunning,
                        pendingOutgoingCount = router.pendingOutgoingSize(),
                        discoverableRemainingSec = ble.discSec,
                        nearbyDiscoverableUsers = mergedUsers
                    )
                }
            }
        }

        viewModelScope.launch {
            engine.dataVersion.collect {
                reloadLocalData()
            }
        }
    }

    private data class BleSnap(
        val count: Int,
        val running: Boolean,
        val discSec: Int,
        val users: List<NearbyDiscoverableUser>
    )

    private data class ClassicWifiSnap(
        val classicCount: Int,
        val classicRunning: Boolean,
        val classicUsers: List<NearbyDiscoverableUser>,
        val wifiCount: Int
    )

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
                    pendingOutgoingCount = router.pendingOutgoingSize()
                )
            }
        }
    }

    fun clearToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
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
        val s = stringsFor(_uiState.value.settings.language)
        _uiState.update { it.copy(identity = updated) }
        showToast(s.nameSavedToast)
    }

    fun restoreIdentityFromBackup(rawBackup: String): Boolean {
        val currentName = _uiState.value.identity.displayName
        val restored = CryptoEngine.restoreIdentityFromPrivateBackup(rawBackup, currentName) ?: return false
        prefs.saveIdentity(restored)
        val s = stringsFor(_uiState.value.settings.language)
        _uiState.update { it.copy(identity = restored) }
        showToast(s.restoreIdentitySuccessToast)
        return true
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_uiState.value.settings)
        prefs.saveSettings(updated)
        router.repeaterEnabled = updated.repeaterEnabled
        router.updateRelaySpaceLimitBytes(updated.relayStorageMb.toLong() * 1024L * 1024L)
        if (updated.classicBridgeEnabled) {
            app.classicBridgeManager.start()
        } else {
            app.classicBridgeManager.stop()
        }
        if (updated.wifiDirectEnabled) {
            app.wifiDirectManager.start()
        } else {
            app.wifiDirectManager.stop()
        }
        _uiState.update { it.copy(settings = updated) }
    }

    fun setAppLockPin(pin: String) {
        val s = stringsFor(_uiState.value.settings.language)
        if (prefs.setAppLockPin(pin)) {
            _uiState.update { it.copy(settings = prefs.loadSettings()) }
            showToast(s.appLockEnabledToast)
        }
    }

    fun disableAppLock() {
        val s = stringsFor(_uiState.value.settings.language)
        prefs.disableAppLock()
        _uiState.update { it.copy(settings = prefs.loadSettings()) }
        showToast(s.appLockDisabledToast)
    }

    fun setDiscoverable(enabled: Boolean) {
        val provider: () -> Pair<String, String> = {
            val id = prefs.getOrCreateIdentity()
            id.displayName to id.directKey
        }
        app.bleMeshManager.setDiscoverable(enabled, provider)
        if (_uiState.value.settings.classicBridgeEnabled) {
            app.classicBridgeManager.setDiscoverable(enabled, provider)
        } else {
            app.classicBridgeManager.setDiscoverable(false, provider)
        }
    }

    fun setDiscoveringNearby(enabled: Boolean) {
        val keyProvider: () -> String = { prefs.getOrCreateIdentity().directKey }
        app.bleMeshManager.setDiscoveringNearby(enabled, keyProvider)
        if (_uiState.value.settings.classicBridgeEnabled) {
            app.classicBridgeManager.setDiscoveringNearby(enabled, keyProvider)
        } else {
            app.classicBridgeManager.setDiscoveringNearby(false, keyProvider)
        }
    }

    fun addDiscoveredUser(user: NearbyDiscoverableUser): Boolean {
        return addContactFromKey(user.directKey, user.displayName, openAfterAdd = false)
    }

    fun openContact(contactId: String?) {
        engine.activeConversationId = contactId
        _uiState.update { it.copy(openContactId = contactId, openGroupId = null) }
        if (contactId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                db.clearContactUnread(contactId)
                reloadLocalData()
            }
        }
    }

    fun openGroup(groupId: String?) {
        engine.activeConversationId = groupId
        _uiState.update { it.copy(openGroupId = groupId, openContactId = null) }
        if (groupId != null) {
            viewModelScope.launch(Dispatchers.IO) {
                db.clearGroupUnread(groupId)
                reloadLocalData()
            }
        }
    }

    fun addContactFromKey(
        rawKey: String,
        customName: String,
        openAfterAdd: Boolean = true
    ): Boolean {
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
            val contacts = db.getAllContacts()
            val groups = db.getAllGroups()
            val messages = db.getAllMessages()
            val requests = db.getAllContactRequests()
            if (openAfterAdd) {
                engine.activeConversationId = contact.id
            }
            _uiState.update {
                it.copy(
                    contacts = contacts,
                    groups = groups,
                    messages = messages,
                    pendingRequests = requests,
                    openContactId = if (openAfterAdd) contact.id else it.openContactId,
                    openGroupId = if (openAfterAdd) null else it.openGroupId
                )
            }
        }
        showToast(stringsFor(_uiState.value.settings.language).contactAdded)
        return true
    }

    fun renameContact(contactId: String, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            db.renameContact(contactId, newName)
            reloadLocalData()
        }
    }

    fun deleteContact(contactId: String) {
        val s = stringsFor(_uiState.value.settings.language)
        if (_uiState.value.openContactId == contactId) {
            engine.activeConversationId = null
            _uiState.update { it.copy(openContactId = null) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteContact(contactId)
            reloadLocalData()
        }
        showToast(s.contactDeletedToast)
    }

    fun clearDirectChat(contactId: String) {
        val s = stringsFor(_uiState.value.settings.language)
        viewModelScope.launch(Dispatchers.IO) {
            db.clearDirectChatMessages(contactId)
            reloadLocalData()
        }
        openContact(null)
        showToast(s.chatDeletedToast)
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

    fun inviteContactToGroup(group: GroupInfo, contact: Contact) {
        val identity = _uiState.value.identity
        val settings = _uiState.value.settings
        val s = stringsFor(settings.language)

        viewModelScope.launch(Dispatchers.IO) {
            val packetId = CryptoEngine.randomPacketId()
            val sharedKey = CryptoEngine.deriveSharedSecret(
                identity.x25519PrivateHex,
                contact.x25519PublicHex
            )
            val blob = CryptoEngine.encryptAesGcm(sharedKey, group.inviteCode, associatedData = packetId)
            val signature = CryptoEngine.signEd25519(
                identity.ed25519PrivateHex,
                "$packetId|${blob.ciphertextBase64}|${blob.nonceBase64}"
            )
            val packet = MeshPacket(
                id = packetId,
                type = PacketType.GROUP_INVITE,
                recipientHash = CryptoEngine.routingHash(contact.id),
                senderPseudoId = CryptoEngine.routingHash(identity.directKey),
                senderName = "",
                payloadBase64 = blob.ciphertextBase64,
                nonceBase64 = blob.nonceBase64,
                ephemeralPubHex = "",
                signatureHex = signature,
                ttl = settings.maxHops,
                hops = 0,
                createdAt = System.currentTimeMillis(),
                isImportant = true
            )
            router.enqueueOwnOutgoing(packet)
            app.triggerAllRadiosSync()
            showToast(s.groupInviteSentToast(contact.displayName))
        }
    }

    fun leaveGroup(groupId: String) {
        val s = stringsFor(_uiState.value.settings.language)
        if (_uiState.value.openGroupId == groupId) {
            engine.activeConversationId = null
            _uiState.update { it.copy(openGroupId = null) }
        }
        viewModelScope.launch(Dispatchers.IO) {
            db.deleteGroup(groupId)
            reloadLocalData()
        }
        showToast(s.leftGroupToast)
    }

    fun toggleGroupMuted(group: GroupInfo) {
        val nextMuted = !group.muted
        val s = stringsFor(_uiState.value.settings.language)
        viewModelScope.launch(Dispatchers.IO) {
            db.setGroupMuted(group.id, nextMuted)
            reloadLocalData()
        }
        showToast(if (nextMuted) s.muteGroupToast else s.unmuteGroupToast)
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
            val innerPayload = "${identity.directKey}\n${identity.displayName}\n$clean"
            val blob = CryptoEngine.encryptAesGcm(sharedKey, innerPayload, associatedData = packetId)
            val signature = CryptoEngine.signEd25519(
                identity.ed25519PrivateHex,
                "$packetId|${blob.ciphertextBase64}|${blob.nonceBase64}"
            )
            val now = System.currentTimeMillis()
            val packet = MeshPacket(
                id = packetId,
                type = PacketType.DIRECT_MESSAGE,
                recipientHash = CryptoEngine.routingHash(contact.id),
                senderPseudoId = CryptoEngine.routingHash(identity.directKey),
                senderName = "",
                payloadBase64 = blob.ciphertextBase64,
                nonceBase64 = blob.nonceBase64,
                ephemeralPubHex = "",
                signatureHex = signature,
                ttl = settings.maxHops,
                hops = 0,
                createdAt = now,
                isImportant = isImportant
            )

            val order = db.nextSortOrder(contact.id, now)
            val status = if (_uiState.value.nearbyPeers > 0) MessageStatus.RELAYED else MessageStatus.SENDING
            db.insertMessage(
                ChatMessage(
                    id = packetId,
                    conversationId = contact.id,
                    isGroup = false,
                    senderName = identity.displayName,
                    senderPseudoId = identity.directKey,
                    text = clean,
                    timestamp = now,
                    isOutgoing = true,
                    hopsUsed = 0,
                    status = status,
                    isImportant = isImportant,
                    sortOrder = order
                )
            )
            router.enqueueOwnOutgoing(packet)
            app.triggerAllRadiosSync()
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
            val myGroupPseudo = CryptoEngine.deriveGroupPseudonym(identity, group.id)
            val symKey = group.symmetricKeyHex.fromHex()
            val innerPayload = "${identity.displayName}\n$clean"
            val blob = CryptoEngine.encryptAesGcm(symKey, innerPayload, associatedData = group.id)
            val now = System.currentTimeMillis()

            val packet = MeshPacket(
                id = packetId,
                type = PacketType.GROUP_MESSAGE,
                recipientHash = CryptoEngine.routingHash(group.id),
                senderPseudoId = myGroupPseudo,
                senderName = "",
                payloadBase64 = blob.ciphertextBase64,
                nonceBase64 = blob.nonceBase64,
                ephemeralPubHex = "",
                signatureHex = "",
                ttl = settings.maxHops,
                hops = 0,
                createdAt = now,
                isImportant = isImportant
            )

            val order = db.nextSortOrder(group.id, now)
            db.insertMessage(
                ChatMessage(
                    id = packetId,
                    conversationId = group.id,
                    isGroup = true,
                    senderName = identity.displayName,
                    senderPseudoId = myGroupPseudo,
                    text = clean,
                    timestamp = now,
                    isOutgoing = true,
                    hopsUsed = 0,
                    status = if (_uiState.value.nearbyPeers > 0) MessageStatus.RELAYED else MessageStatus.SENDING,
                    isImportant = isImportant,
                    sortOrder = order
                )
            )
            router.enqueueOwnOutgoing(packet)
            app.triggerAllRadiosSync()
            reloadLocalData()
        }
    }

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
            app.triggerAllRadiosSync()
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
                senderPseudoId = request.id,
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
            app.triggerAllRadiosSync()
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
            engine.activeConversationId = null
            _uiState.update {
                it.copy(
                    identity = newIdentity,
                    settings = prefs.loadSettings(),
                    contacts = emptyList(),
                    groups = emptyList(),
                    messages = emptyList(),
                    pendingRequests = emptyList(),
                    openContactId = null,
                    openGroupId = null,
                    pendingOutgoingCount = 0,
                    toastMessage = stringsFor(currentLang).wipedToast
                )
            }
        }
    }
}
