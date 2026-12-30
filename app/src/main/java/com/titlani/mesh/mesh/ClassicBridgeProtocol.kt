package com.titlani.mesh.mesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

data class ClassicBridgeFrame(
    val type: Byte,
    val payload: ByteArray
)

/**
 * Protocolo binario por frames big-endian compatible 100% con Titlani-Lite (Android 4.0 - 4.4.4+):
 *   1 byte tipo + 4 bytes int longitud (0..65536) + payload.
 */
object ClassicBridgeProtocol {
    const val FRAME_PACKET: Byte = 0x01
    const val FRAME_DISCOVERY_QUERY: Byte = 0x02
    const val FRAME_DISCOVERY_INFO: Byte = 0x03
    const val FRAME_SYNC_DONE: Byte = 0x04

    const val MAX_PAYLOAD_BYTES: Int = 65_536

    @Throws(IOException::class)
    fun writeFrame(out: DataOutputStream, type: Byte, payload: ByteArray = ByteArray(0)) {
        if (payload.size > MAX_PAYLOAD_BYTES) {
            throw IOException("Frame payload exceeds $MAX_PAYLOAD_BYTES bytes: ${payload.size}")
        }
        out.writeByte(type.toInt())
        out.writeInt(payload.size)
        if (payload.isNotEmpty()) {
            out.write(payload)
        }
    }

    @Throws(IOException::class)
    fun readFrame(input: DataInputStream): ClassicBridgeFrame? {
        val type = try {
            input.readByte()
        } catch (_: EOFException) {
            return null
        }
        val length = input.readInt()
        if (length < 0 || length > MAX_PAYLOAD_BYTES) {
            throw IOException("Invalid frame length: $length")
        }
        val payload = if (length == 0) {
            ByteArray(0)
        } else {
            ByteArray(length).also { input.readFully(it) }
        }
        return ClassicBridgeFrame(type = type, payload = payload)
    }
}
