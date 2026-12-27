package com.olgun.cephoparlor

import java.io.*
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64

/** Local RFC6455 binary transport; payload authentication/encryption is Wire's responsibility. */
class BrowserLink(socket: Socket) {
    companion object { const val PORT = 45679 }
    private val source = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val sink = BufferedOutputStream(socket.getOutputStream())
    init {
        val header = ByteArrayOutputStream()
        var tail = 0
        while (header.size() < 8192) {
            val b = source.readUnsignedByte()
            header.write(b)
            tail = (tail shl 8) or b
            if (tail == 0x0d0a0d0a) break
        }
        require(tail == 0x0d0a0d0a) { "HTTP başlığı geçersiz" }
        val lines = header.toString("US-ASCII").split("\r\n")
        require(lines.first() == "GET /audio HTTP/1.1") { "Geçersiz tarayıcı isteği" }
        val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        require(headers["upgrade"]?.equals("websocket", true) == true)
        require(headers["connection"]?.split(',')?.any { it.trim().equals("upgrade", true) } == true)
        require(headers["sec-websocket-version"] == "13")
        require(headers["origin"] == "null") { "Resmi indirilen HTML dosyasını açın" }
        val key = headers["sec-websocket-key"] ?: error("WebSocket anahtarı yok")
        require(Base64.getDecoder().decode(key).size == 16)
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII)))
        sink.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: " + accept + "\r\n\r\n").toByteArray(Charsets.US_ASCII)); sink.flush()
    }
    @Synchronized private fun frame(op: Int, bytes: ByteArray) {
        require(bytes.size <= 65535)
        sink.write(0x80 or op)
        if (bytes.size < 126) sink.write(bytes.size) else { sink.write(126); sink.write(bytes.size ushr 8); sink.write(bytes.size and 255) }
        sink.write(bytes); sink.flush()
    }
    private fun next(): ByteArray {
        var fragments: ByteArrayOutputStream? = null
        while (true) {
            val first = source.readUnsignedByte(); val second = source.readUnsignedByte()
            require(first and 0x70 == 0 && second and 0x80 != 0)
            val opcode = first and 15
            val fin = first and 0x80 != 0
            val n = when (val len = second and 127) { 126 -> source.readUnsignedShort(); 127 -> throw IOException("Çerçeve çok büyük"); else -> len }
            require(n <= 8192 && (opcode < 8 || fin && n <= 125))
            val mask = ByteArray(4).also(source::readFully)
            val bytes = ByteArray(n).also(source::readFully)
            for (i in bytes.indices) bytes[i] = (bytes[i].toInt() xor mask[i % 4].toInt()).toByte()
            when (opcode) {
                8 -> { runCatching { frame(8, bytes) }; throw EOFException("Tarayıcı kapandı") }
                9 -> frame(10, bytes)
                10 -> Unit
                2 -> { require(fragments == null); if (fin && bytes.isNotEmpty()) return bytes; if (!fin) fragments = ByteArrayOutputStream().apply { write(bytes) } }
                0 -> {
                    val buf = fragments ?: throw IOException("Eksik WebSocket çerçevesi")
                    require(buf.size() + bytes.size <= 8192)
                    buf.write(bytes)
                    if (fin) { fragments = null; if (buf.size() > 0) return buf.toByteArray() }
                }
                else -> throw IOException("Geçersiz çerçeve")
            }
        }
    }
    val input: InputStream = object : InputStream() {
        private var buffer = ByteArray(0)
        private var offset = 0
        override fun read(): Int { if (offset >= buffer.size) { buffer = next(); offset = 0 }; return buffer[offset++].toInt() and 255 }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (offset >= buffer.size) { buffer = next(); offset = 0 }
            val n = minOf(len, buffer.size - offset)
            System.arraycopy(buffer, offset, b, off, n); offset += n; return n
        }
    }
    val output: OutputStream = object : OutputStream() {
        private val pending = ByteArrayOutputStream()
        override fun write(b: Int) { pending.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) { pending.write(b,off,len) }
        override fun flush() { if (pending.size() > 0) { frame(2,pending.toByteArray()); pending.reset() } }
    }
}
