package com.stugem.bridge.server

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Base64

/**
 * Minimal RFC 6455 WebSocket handshake and frame codec for localhost event streaming.
 */
object WebSocketFrameCodec {
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

    fun computeAcceptKey(secWebSocketKey: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest((secWebSocketKey.trim() + WS_GUID).toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }

    fun writeTextFrame(out: OutputStream, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        synchronized(out) {
            out.write(0x81) // FIN + text opcode
            when {
                payload.size <= 125 -> out.write(payload.size)
                payload.size <= 65535 -> {
                    out.write(126)
                    out.write((payload.size ushr 8) and 0xFF)
                    out.write(payload.size and 0xFF)
                }
                else -> {
                    out.write(127)
                    val len = payload.size.toLong()
                    for (shift in 56 downTo 0 step 8) {
                        out.write(((len ushr shift) and 0xFF).toInt())
                    }
                }
            }
            out.write(payload)
            out.flush()
        }
    }

    fun writePongFrame(out: OutputStream, payload: ByteArray) {
        synchronized(out) {
            out.write(0x8A) // FIN + pong opcode
            out.write(payload.size.coerceAtMost(125))
            if (payload.isNotEmpty()) {
                out.write(payload, 0, payload.size.coerceAtMost(125))
            }
            out.flush()
        }
    }

    sealed class IncomingFrame {
        data class Text(val text: String) : IncomingFrame()
        data class Ping(val payload: ByteArray) : IncomingFrame()
        data object Close : IncomingFrame()
    }

    fun readFrame(input: InputStream): IncomingFrame? {
        val b0 = input.read()
        if (b0 == -1) return null
        val b1 = input.read()
        if (b1 == -1) return null

        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var length = (b1 and 0x7F).toLong()

        if (length == 126L) {
            val h = input.read()
            val l = input.read()
            if (h == -1 || l == -1) return null
            length = ((h shl 8) or l).toLong()
        } else if (length == 127L) {
            length = 0L
            for (i in 0 until 8) {
                val b = input.read()
                if (b == -1) return null
                length = (length shl 8) or (b and 0xFF).toLong()
            }
        }

        if (length > 1_048_576L) return IncomingFrame.Close

        val maskKey = if (masked) {
            ByteArray(4).also { key ->
                if (!readFully(input, key)) return null
            }
        } else {
            null
        }

        val payload = ByteArray(length.toInt())
        if (payload.isNotEmpty() && !readFully(input, payload)) return null
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
            }
        }

        return when (opcode) {
            0x1 -> IncomingFrame.Text(String(payload, Charsets.UTF_8))
            0x8 -> IncomingFrame.Close
            0x9 -> IncomingFrame.Ping(payload)
            else -> IncomingFrame.Text("")
        }
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val count = input.read(target, offset, target.size - offset)
            if (count == -1) return false
            offset += count
        }
        return true
    }
}
