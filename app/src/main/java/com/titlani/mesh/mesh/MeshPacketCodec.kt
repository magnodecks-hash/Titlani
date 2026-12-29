package com.titlani.mesh.mesh

import com.titlani.mesh.model.MeshPacket
import com.titlani.mesh.model.PacketType
import java.nio.charset.StandardCharsets

/**
 * Serializador JSON compacto y sin dependencias Android (funciona igual en API 21+ y tests JVM)
 * para enviar paquetes cifrados por Bluetooth LE y Wi-Fi Direct.
 */
object MeshPacketCodec {

    fun encode(packet: MeshPacket): ByteArray {
        val sb = StringBuilder(256)
        sb.append('{')
        appendStringField(sb, "id", packet.id, first = true)
        appendStringField(sb, "t", packet.type.wire)
        appendStringField(sb, "r", packet.recipientHash)
        appendStringField(sb, "sp", packet.senderPseudoId)
        appendStringField(sb, "sn", packet.senderName)
        appendStringField(sb, "p", packet.payloadBase64)
        appendStringField(sb, "n", packet.nonceBase64)
        appendStringField(sb, "e", packet.ephemeralPubHex)
        appendStringField(sb, "s", packet.signatureHex)
        appendNumberField(sb, "ttl", packet.ttl.toLong())
        appendNumberField(sb, "h", packet.hops.toLong())
        appendNumberField(sb, "ts", packet.createdAt)
        appendBoolField(sb, "imp", packet.isImportant)
        appendStringField(sb, "ack", packet.ackTargetId)
        sb.append('}')
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    fun decode(bytes: ByteArray): MeshPacket? {
        return try {
            val raw = String(bytes, StandardCharsets.UTF_8).trim()
            val map = parseFlatJsonObject(raw) ?: return null
            val type = PacketType.fromWire(map["t"] ?: return null) ?: return null
            val id = map["id"] ?: return null
            if (id.isEmpty()) return null

            MeshPacket(
                id = id,
                type = type,
                recipientHash = map["r"] ?: "",
                senderPseudoId = map["sp"] ?: "",
                senderName = map["sn"] ?: "",
                payloadBase64 = map["p"] ?: "",
                nonceBase64 = map["n"] ?: "",
                ephemeralPubHex = map["e"] ?: "",
                signatureHex = map["s"] ?: "",
                ttl = (map["ttl"]?.toIntOrNull() ?: 25).coerceIn(0, 100),
                hops = (map["h"]?.toIntOrNull() ?: 0).coerceAtLeast(0),
                createdAt = map["ts"]?.toLongOrNull() ?: System.currentTimeMillis(),
                isImportant = map["imp"] == "true",
                ackTargetId = map["ack"] ?: ""
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun appendStringField(sb: StringBuilder, key: String, value: String, first: Boolean = false) {
        if (!first) sb.append(',')
        sb.append('"').append(key).append("\":\"")
        escapeJson(sb, value)
        sb.append('"')
    }

    private fun appendNumberField(sb: StringBuilder, key: String, value: Long) {
        sb.append(",\"").append(key).append("\":").append(value)
    }

    private fun appendBoolField(sb: StringBuilder, key: String, value: Boolean) {
        sb.append(",\"").append(key).append("\":").append(if (value) "true" else "false")
    }

    private fun escapeJson(sb: StringBuilder, value: String) {
        for (c in value) {
            when (c) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (c.code < 0x20) {
                        sb.append(String.format("\\u%04x", c.code))
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
    }

    private fun parseFlatJsonObject(input: String): Map<String, String>? {
        if (input.length < 2 || input[0] != '{' || input[input.length - 1] != '}') return null
        val result = HashMap<String, String>(16)
        var i = 1
        val end = input.length - 1

        fun skipWs() {
            while (i < end && input[i].isWhitespace()) i++
        }

        fun readJsonString(): String? {
            if (i >= end || input[i] != '"') return null
            i++
            val sb = StringBuilder()
            while (i < end) {
                val c = input[i++]
                if (c == '"') return sb.toString()
                if (c == '\\') {
                    if (i >= end) return null
                    when (val esc = input[i++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (i + 4 > end) return null
                            val code = input.substring(i, i + 4).toIntOrNull(16) ?: return null
                            sb.append(code.toChar())
                            i += 4
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            return null
        }

        while (i < end) {
            skipWs()
            if (i >= end) break
            val key = readJsonString() ?: return null
            skipWs()
            if (i >= end || input[i] != ':') return null
            i++
            skipWs()
            if (i >= end) return null

            val value = if (input[i] == '"') {
                readJsonString() ?: return null
            } else {
                val start = i
                while (i < end && input[i] != ',' && !input[i].isWhitespace()) i++
                input.substring(start, i)
            }
            result[key] = value
            skipWs()
            if (i < end) {
                if (input[i] == ',') i++ else return null
            }
        }
        return result
    }
}
