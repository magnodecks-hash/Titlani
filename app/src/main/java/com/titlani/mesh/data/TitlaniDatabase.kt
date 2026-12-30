package com.titlani.mesh.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.titlani.mesh.mesh.MeshPacketCodec
import com.titlani.mesh.model.ChatMessage
import com.titlani.mesh.model.Contact
import com.titlani.mesh.model.GroupInfo
import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.MessageStatus
import com.titlani.mesh.model.PendingContactRequest
import java.nio.charset.StandardCharsets

/**
 * Base de datos SQLite 100% local dentro del celular.
 * - Los mensajes guardados aqui nunca caducan; solo el usuario puede borrarlos.
 * - Version 3: agrega sort_order monotono por conversacion (inmune a relojes desfasados
 *   entre telefonos sin internet) y soporte para salir de grupos.
 */
class TitlaniDatabase(context: Context) :
    SQLiteOpenHelper(context, "titlani_local.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE contacts (
                id TEXT PRIMARY KEY,
                display_name TEXT NOT NULL,
                ed25519_pub TEXT NOT NULL,
                x25519_pub TEXT NOT NULL,
                added_at INTEGER NOT NULL,
                unread_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE groups (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                sym_key_hex TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                unread_count INTEGER NOT NULL DEFAULT 0,
                muted INTEGER NOT NULL DEFAULT 0,
                has_unread_mention INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY,
                conversation_id TEXT NOT NULL,
                is_group INTEGER NOT NULL,
                sender_name TEXT NOT NULL,
                sender_pseudo_id TEXT NOT NULL,
                text TEXT NOT NULL,
                timestamp INTEGER NOT NULL,
                is_outgoing INTEGER NOT NULL,
                hops_used INTEGER NOT NULL DEFAULT 0,
                status TEXT NOT NULL DEFAULT 'sending',
                is_important INTEGER NOT NULL DEFAULT 0,
                sort_order INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX idx_messages_conv ON messages (conversation_id, sort_order, timestamp)"
        )
        db.execSQL(
            """
            CREATE TABLE contact_requests (
                id TEXT PRIMARY KEY,
                group_id TEXT NOT NULL,
                group_name TEXT NOT NULL,
                from_name TEXT NOT NULL,
                from_pseudo_id TEXT NOT NULL,
                requester_ephemeral_hex TEXT NOT NULL,
                encrypted_payload TEXT NOT NULL,
                nonce_b64 TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        createMeshQueueTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            runCatching { db.execSQL("ALTER TABLE groups ADD COLUMN muted INTEGER NOT NULL DEFAULT 0") }
            runCatching { db.execSQL("ALTER TABLE groups ADD COLUMN has_unread_mention INTEGER NOT NULL DEFAULT 0") }
            createMeshQueueTable(db)
        }
        if (oldVersion < 3) {
            runCatching { db.execSQL("ALTER TABLE messages ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0") }
            runCatching { db.execSQL("UPDATE messages SET sort_order = timestamp WHERE sort_order = 0") }
            runCatching { db.execSQL("CREATE INDEX IF NOT EXISTS idx_messages_conv_v3 ON messages (conversation_id, sort_order, timestamp)") }
        }
    }

    private fun createMeshQueueTable(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS mesh_queue (
                packet_id TEXT PRIMARY KEY,
                is_pending_outgoing INTEGER NOT NULL DEFAULT 0,
                is_important INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                packet_json TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    @Synchronized
    fun upsertContact(contact: Contact) {
        val cv = ContentValues().apply {
            put("id", contact.id)
            put("display_name", contact.displayName)
            put("ed25519_pub", contact.ed25519PublicHex)
            put("x25519_pub", contact.x25519PublicHex)
            put("added_at", contact.addedAt)
            put("unread_count", contact.unreadCount)
        }
        writableDatabase.insertWithOnConflict("contacts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun renameContact(contactId: String, newName: String) {
        val clean = newName.trim().take(32)
        if (clean.isEmpty()) return
        val cv = ContentValues().apply { put("display_name", clean) }
        writableDatabase.update("contacts", cv, "id = ?", arrayOf(contactId))
    }

    @Synchronized
    fun deleteContact(contactId: String) {
        writableDatabase.delete("messages", "conversation_id = ? AND is_group = 0", arrayOf(contactId))
        writableDatabase.delete("contacts", "id = ?", arrayOf(contactId))
    }

    @Synchronized
    fun clearDirectChatMessages(contactId: String) {
        writableDatabase.delete("messages", "conversation_id = ? AND is_group = 0", arrayOf(contactId))
        clearContactUnread(contactId)
    }

    @Synchronized
    fun getAllContacts(): List<Contact> {
        val list = mutableListOf<Contact>()
        readableDatabase.rawQuery(
            "SELECT id, display_name, ed25519_pub, x25519_pub, added_at, unread_count FROM contacts ORDER BY LOWER(display_name) ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    Contact(
                        id = c.getString(0),
                        displayName = c.getString(1),
                        ed25519PublicHex = c.getString(2),
                        x25519PublicHex = c.getString(3),
                        addedAt = c.getLong(4),
                        unreadCount = c.getInt(5)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun incrementContactUnread(contactId: String) {
        writableDatabase.execSQL(
            "UPDATE contacts SET unread_count = unread_count + 1 WHERE id = ?",
            arrayOf(contactId)
        )
    }

    @Synchronized
    fun clearContactUnread(contactId: String) {
        writableDatabase.execSQL(
            "UPDATE contacts SET unread_count = 0 WHERE id = ?",
            arrayOf(contactId)
        )
    }

    @Synchronized
    fun upsertGroup(group: GroupInfo) {
        val cv = ContentValues().apply {
            put("id", group.id)
            put("name", group.name)
            put("sym_key_hex", group.symmetricKeyHex)
            put("created_at", group.createdAt)
            put("unread_count", group.unreadCount)
            put("muted", if (group.muted) 1 else 0)
            put("has_unread_mention", if (group.hasUnreadMention) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("groups", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun deleteGroup(groupId: String) {
        writableDatabase.delete("messages", "conversation_id = ? AND is_group = 1", arrayOf(groupId))
        writableDatabase.delete("contact_requests", "group_id = ?", arrayOf(groupId))
        writableDatabase.delete("groups", "id = ?", arrayOf(groupId))
    }

    @Synchronized
    fun setGroupMuted(groupId: String, muted: Boolean) {
        val cv = ContentValues().apply { put("muted", if (muted) 1 else 0) }
        writableDatabase.update("groups", cv, "id = ?", arrayOf(groupId))
    }

    @Synchronized
    fun markGroupUnreadMention(groupId: String) {
        writableDatabase.execSQL(
            "UPDATE groups SET has_unread_mention = 1 WHERE id = ?",
            arrayOf(groupId)
        )
    }

    @Synchronized
    fun getAllGroups(): List<GroupInfo> {
        val list = mutableListOf<GroupInfo>()
        readableDatabase.rawQuery(
            "SELECT id, name, sym_key_hex, created_at, unread_count, muted, has_unread_mention FROM groups ORDER BY created_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    GroupInfo(
                        id = c.getString(0),
                        name = c.getString(1),
                        symmetricKeyHex = c.getString(2),
                        createdAt = c.getLong(3),
                        unreadCount = c.getInt(4),
                        muted = c.getInt(5) == 1,
                        hasUnreadMention = c.getInt(6) == 1
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun incrementGroupUnread(groupId: String) {
        writableDatabase.execSQL(
            "UPDATE groups SET unread_count = unread_count + 1 WHERE id = ?",
            arrayOf(groupId)
        )
    }

    @Synchronized
    fun clearGroupUnread(groupId: String) {
        writableDatabase.execSQL(
            "UPDATE groups SET unread_count = 0, has_unread_mention = 0 WHERE id = ?",
            arrayOf(groupId)
        )
    }

    /**
     * Garantiza orden monotono por conversacion incluso si los relojes de dos celulares
     * sin internet estan desfasados: cada mensaje nuevo queda estrictamente despues del ultimo.
     */
    @Synchronized
    fun nextSortOrder(conversationId: String, nowMs: Long = System.currentTimeMillis()): Long {
        var maxExisting = 0L
        readableDatabase.rawQuery(
            "SELECT MAX(sort_order) FROM messages WHERE conversation_id = ?",
            arrayOf(conversationId)
        ).use { c ->
            if (c.moveToFirst() && !c.isNull(0)) {
                maxExisting = c.getLong(0)
            }
        }
        return computeNextSortOrder(maxExisting, nowMs)
    }

    @Synchronized
    fun insertMessage(msg: ChatMessage) {
        val effectiveSortOrder = if (msg.sortOrder > 0L) msg.sortOrder else nextSortOrder(msg.conversationId)
        val cv = ContentValues().apply {
            put("id", msg.id)
            put("conversation_id", msg.conversationId)
            put("is_group", if (msg.isGroup) 1 else 0)
            put("sender_name", msg.senderName)
            put("sender_pseudo_id", msg.senderPseudoId)
            put("text", msg.text)
            put("timestamp", msg.timestamp)
            put("is_outgoing", if (msg.isOutgoing) 1 else 0)
            put("hops_used", msg.hopsUsed)
            put("status", msg.status.wire)
            put("is_important", if (msg.isImportant) 1 else 0)
            put("sort_order", effectiveSortOrder)
        }
        writableDatabase.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    @Synchronized
    fun updateMessageStatus(messageId: String, status: MessageStatus) {
        val cv = ContentValues().apply {
            put("status", status.wire)
        }
        writableDatabase.update("messages", cv, "id = ?", arrayOf(messageId))
    }

    @Synchronized
    fun getAllMessages(): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            """
            SELECT id, conversation_id, is_group, sender_name, sender_pseudo_id, text,
                   timestamp, is_outgoing, hops_used, status, is_important, sort_order
            FROM messages
            ORDER BY sort_order ASC, timestamp ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ChatMessage(
                        id = c.getString(0),
                        conversationId = c.getString(1),
                        isGroup = c.getInt(2) == 1,
                        senderName = c.getString(3),
                        senderPseudoId = c.getString(4),
                        text = c.getString(5),
                        timestamp = c.getLong(6),
                        isOutgoing = c.getInt(7) == 1,
                        hopsUsed = c.getInt(8),
                        status = MessageStatus.fromWire(c.getString(9)),
                        isImportant = c.getInt(10) == 1,
                        sortOrder = c.getLong(11)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun insertContactRequest(req: PendingContactRequest) {
        val cv = ContentValues().apply {
            put("id", req.id)
            put("group_id", req.groupId)
            put("group_name", req.groupName)
            put("from_name", req.fromName)
            put("from_pseudo_id", req.fromPseudoId)
            put("requester_ephemeral_hex", req.requesterEphemeralX25519Hex)
            put("encrypted_payload", req.encryptedPayloadBase64)
            put("nonce_b64", req.nonceBase64)
            put("created_at", req.createdAt)
        }
        writableDatabase.insertWithOnConflict("contact_requests", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun getAllContactRequests(): List<PendingContactRequest> {
        val list = mutableListOf<PendingContactRequest>()
        readableDatabase.rawQuery(
            """
            SELECT id, group_id, group_name, from_name, from_pseudo_id,
                   requester_ephemeral_hex, encrypted_payload, nonce_b64, created_at
            FROM contact_requests
            ORDER BY created_at DESC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    PendingContactRequest(
                        id = c.getString(0),
                        groupId = c.getString(1),
                        groupName = c.getString(2),
                        fromName = c.getString(3),
                        fromPseudoId = c.getString(4),
                        requesterEphemeralX25519Hex = c.getString(5),
                        encryptedPayloadBase64 = c.getString(6),
                        nonceBase64 = c.getString(7),
                        createdAt = c.getLong(8)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun deleteContactRequest(requestId: String) {
        writableDatabase.delete("contact_requests", "id = ?", arrayOf(requestId))
    }

    @Synchronized
    fun saveQueuedPacket(packet: MeshPacket, isPendingOutgoing: Boolean) {
        val json = String(MeshPacketCodec.encode(packet), StandardCharsets.UTF_8)
        val cv = ContentValues().apply {
            put("packet_id", packet.id)
            put("is_pending_outgoing", if (isPendingOutgoing) 1 else 0)
            put("is_important", if (packet.isImportant) 1 else 0)
            put("created_at", packet.createdAt)
            put("packet_json", json)
        }
        writableDatabase.insertWithOnConflict("mesh_queue", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun deleteQueuedPacket(packetId: String) {
        writableDatabase.delete("mesh_queue", "packet_id = ?", arrayOf(packetId))
    }

    @Synchronized
    fun clearQueuedPackets() {
        writableDatabase.delete("mesh_queue", null, null)
    }

    @Synchronized
    fun loadQueuedPackets(): Pair<List<MeshPacket>, List<MeshPacket>> {
        val relay = mutableListOf<MeshPacket>()
        val pending = mutableListOf<MeshPacket>()
        readableDatabase.rawQuery(
            "SELECT is_pending_outgoing, packet_json FROM mesh_queue ORDER BY created_at ASC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val isPending = c.getInt(0) == 1
                val json = c.getString(1)
                val pkt = MeshPacketCodec.decode(json.toByteArray(StandardCharsets.UTF_8)) ?: continue
                if (isPending) pending.add(pkt) else relay.add(pkt)
            }
        }
        return relay to pending
    }

    @Synchronized
    fun wipeAllData() {
        writableDatabase.delete("messages", null, null)
        writableDatabase.delete("contacts", null, null)
        writableDatabase.delete("groups", null, null)
        writableDatabase.delete("contact_requests", null, null)
        writableDatabase.delete("mesh_queue", null, null)
    }

    companion object {
        fun computeNextSortOrder(lastSortOrder: Long, localNowMs: Long): Long =
            maxOf(localNowMs, lastSortOrder + 1L)
    }
}
