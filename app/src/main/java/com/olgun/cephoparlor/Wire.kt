package com.olgun.cephoparlor

import java.io.*
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object Wire {
    const val PORT = 45678
    const val FRAME = 3840 // 20 ms, PCM 48 kHz, stereo, signed 16-bit LE
    val UUID: java.util.UUID = java.util.UUID.fromString("cc519a6f-b4f1-4ebc-9abf-ff1581649e21")
    private val random = SecureRandom()
    fun newKey(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also(random::nextBytes))
    fun key(text: String): ByteArray = Base64.getUrlDecoder().decode(text.trim()).also { require(it.size == 32) }
    private fun hmac(key: ByteArray, label: String, c: ByteArray, s: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(label.toByteArray(Charsets.US_ASCII) + c + s)
        }
    class Session(private val key: ByteArray) {
        private var seq = 0L
        private fun crypt(mode: Int, data: ByteArray): ByteArray {
            check(seq >= 0)
            val nonce = ByteBuffer.allocate(12).putInt(0).putLong(seq).array()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
            val output = cipher.doFinal(data)
            seq++
            return output
        }
        fun send(out: OutputStream, pcm: ByteArray) { require(pcm.size == FRAME); out.write(crypt(Cipher.ENCRYPT_MODE, pcm)); out.flush() }
        fun receive(input: DataInputStream): ByteArray = crypt(Cipher.DECRYPT_MODE, ByteArray(FRAME + 16).also(input::readFully))
    }
    fun handshake(input: DataInputStream, out: OutputStream, key: ByteArray, sender: Boolean): Session {
        val c = ByteArray(32)
        val s = ByteArray(32)
        if (sender) {
            random.nextBytes(c); out.write(c); out.flush()
            input.readFully(s)
            val proof = ByteArray(32).also(input::readFully)
            require(MessageDigest.isEqual(proof, hmac(key, "CH1 receiver", c, s))) { "Eşleştirme anahtarı uyuşmuyor" }
            out.write(hmac(key, "CH1 sender", c, s)); out.flush()
        } else {
            input.readFully(c); random.nextBytes(s)
            out.write(s); out.write(hmac(key, "CH1 receiver", c, s)); out.flush()
            val proof = ByteArray(32).also(input::readFully)
            require(MessageDigest.isEqual(proof, hmac(key, "CH1 sender", c, s))) { "Eşleştirme anahtarı uyuşmuyor" }
        }
        return Session(hmac(key, "CH1 audio", c, s))
    }
}
