package dev.sifrekasa.sync

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Bağımlılıksız, hafif RFC 6455 WebSocket istemcisi (`wss://` ve yerel geliştirme için `ws://`).
 * Yalnızca metin çerçeveleri ve ping/pong/close denetim çerçevelerini destekler.
 */
class SimpleWebSocket(
    private val url: String,
    private val onOpen: () -> Unit,
    private val onMessage: (String) -> Unit,
    private val onClosed: (String?) -> Unit,
) {
    private val random = SecureRandom()
    private val writeLock = Any()

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var output: OutputStream? = null

    @Volatile
    private var closed = false

    /** Bağlantıyı kurar ve kapanana dek okuma döngüsünü çalıştırır (çağıran IO iş parçacığında olmalı). */
    fun connectAndRun() {
        var errorReason: String? = null
        try {
            val uri = URI(url)
            val tls = uri.scheme.equals("wss", ignoreCase = true)
            val host = uri.host ?: throw IOException("Geçersiz sunucu adresi")
            val port = if (uri.port != -1) uri.port else if (tls) 443 else 80
            val path = buildString {
                append(uri.rawPath?.ifEmpty { "/" } ?: "/")
                if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
            }

            val rawSocket = Socket().apply {
                connect(InetSocketAddress(host, port), 15_000)
                soTimeout = 0
                tcpNoDelay = true
            }
            val activeSocket: Socket = if (tls) {
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (factory.createSocket(rawSocket, host, port, true) as SSLSocket).apply {
                    val params = sslParameters
                    params.serverNames = listOf(SNIHostName(host))
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    sslParameters = params
                    startHandshake()
                }
            } else {
                rawSocket
            }

            socket = activeSocket
            val input = BufferedInputStream(activeSocket.getInputStream())
            val out = activeSocket.getOutputStream()
            output = out

            // RFC 6455 HTTP Upgrade el sıkışması
            val keyBytes = ByteArray(16).also { random.nextBytes(it) }
            val wsKey = Base64.getEncoder().encodeToString(keyBytes)
            val hostHeader = if ((tls && port == 443) || (!tls && port == 80)) host else "$host:$port"
            val req = "GET $path HTTP/1.1\r\n" +
                "Host: $hostHeader\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $wsKey\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n"
            out.write(req.toByteArray(Charsets.US_ASCII))
            out.flush()

            val statusLine = readHttpLine(input)
            if (!statusLine.startsWith("HTTP/1.1 101")) {
                throw IOException("WebSocket el sıkışması reddedildi: $statusLine")
            }
            var acceptHeader: String? = null
            while (true) {
                val line = readHttpLine(input)
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0 && line.substring(0, idx).trim().equals("Sec-WebSocket-Accept", ignoreCase = true)) {
                    acceptHeader = line.substring(idx + 1).trim()
                }
            }
            val expectedAccept = Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1")
                    .digest((wsKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII)),
            )
            if (acceptHeader != expectedAccept) {
                throw IOException("Geçersiz Sec-WebSocket-Accept")
            }

            onOpen()
            readLoop(input)
        } catch (e: Exception) {
            if (!closed) errorReason = e.message ?: "Bağlantı kesildi"
        } finally {
            closed = true
            try { socket?.close() } catch (_: Exception) {}
            socket = null
            output = null
            onClosed(errorReason)
        }
    }

    fun send(text: String): Boolean {
        if (closed) return false
        return try {
            writeFrame(0x1, text.toByteArray(Charsets.UTF_8))
            true
        } catch (_: IOException) {
            false
        }
    }

    fun sendPing(): Boolean {
        if (closed) return false
        return try {
            writeFrame(0x9, ByteArray(0))
            true
        } catch (_: IOException) {
            false
        }
    }

    fun close() {
        if (closed) return
        closed = true
        try { writeFrame(0x8, ByteArray(0)) } catch (_: Exception) {}
        try { socket?.close() } catch (_: Exception) {}
    }

    private fun readLoop(input: InputStream) {
        val messageBuffer = ByteArrayOutputStream()
        var currentOpcode = 0
        while (!closed) {
            val b0 = input.read()
            if (b0 == -1) break
            val b1 = input.read()
            if (b1 == -1) break

            val fin = (b0 and 0x80) != 0
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) {
                length = ((readByte(input) shl 8) or readByte(input)).toLong()
            } else if (length == 127L) {
                length = 0L
                repeat(8) { length = (length shl 8) or readByte(input).toLong() }
            }
            if (length < 0 || length > MAX_FRAME_BYTES) {
                throw IOException("Çerçeve çok büyük")
            }
            val mask = if (masked) ByteArray(4).also { readFully(input, it) } else null
            val payload = ByteArray(length.toInt()).also { readFully(input, it) }
            if (mask != null) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
            }

            when (opcode) {
                0x8 -> break // Close
                0x9 -> writeFrame(0xA, payload) // Ping -> Pong
                0xA -> Unit // Pong
                0x1, 0x2 -> {
                    messageBuffer.reset()
                    currentOpcode = opcode
                    messageBuffer.write(payload)
                    if (fin && currentOpcode == 0x1) {
                        onMessage(messageBuffer.toString(Charsets.UTF_8.name()))
                        messageBuffer.reset()
                    }
                }
                0x0 -> {
                    messageBuffer.write(payload)
                    if (fin && currentOpcode == 0x1) {
                        onMessage(messageBuffer.toString(Charsets.UTF_8.name()))
                        messageBuffer.reset()
                    }
                }
            }
        }
    }

    private fun writeFrame(opcode: Int, payload: ByteArray) {
        val out = output ?: throw IOException("Bağlantı kapalı")
        val mask = ByteArray(4).also { random.nextBytes(it) }
        val header = ByteArrayOutputStream()
        header.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len <= 125 -> header.write(0x80 or len)
            len <= 65535 -> {
                header.write(0x80 or 126)
                header.write((len ushr 8) and 0xFF)
                header.write(len and 0xFF)
            }
            else -> {
                header.write(0x80 or 127)
                val longLen = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    header.write(((longLen ushr shift) and 0xFF).toInt())
                }
            }
        }
        header.write(mask)
        val maskedPayload = ByteArray(len)
        for (i in 0 until len) {
            maskedPayload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        synchronized(writeLock) {
            out.write(header.toByteArray())
            out.write(maskedPayload)
            out.flush()
        }
    }

    private fun readHttpLine(input: InputStream): String {
        val sb = StringBuilder()
        var prev = -1
        while (true) {
            val ch = input.read()
            if (ch == -1) throw EOFException("HTTP başlığı yarım kaldı")
            if (ch == '\n'.code && prev == '\r'.code) {
                if (sb.isNotEmpty()) sb.setLength(sb.length - 1)
                return sb.toString()
            }
            sb.append(ch.toChar())
            prev = ch
            if (sb.length > 4096) throw IOException("HTTP başlığı çok uzun")
        }
    }

    private fun readByte(input: InputStream): Int {
        val b = input.read()
        if (b == -1) throw EOFException("Akış kapandı")
        return b
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
        var offset = 0
        while (offset < dest.size) {
            val n = input.read(dest, offset, dest.size - offset)
            if (n == -1) throw EOFException("Akış kapandı")
            offset += n
        }
    }

    private companion object {
        const val MAX_FRAME_BYTES = 2 * 1024 * 1024L
    }
}
