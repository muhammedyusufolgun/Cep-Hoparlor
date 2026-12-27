package com.olgun.cephoparlor

import android.app.*
import android.bluetooth.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.os.*
import java.io.*
import java.net.*
import java.util.concurrent.atomic.AtomicBoolean

class AudioService : Service() {
    companion object {
        @Volatile var running = false
        @Volatile var status = "Hazır"
        @Volatile var lastAudio = 0L
        const val STOP = "com.olgun.cephoparlor.STOP"
    }
    private val alive = AtomicBoolean(false)
    private val main = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var connection: Closeable? = null
    private var listener: Closeable? = null
    @Volatile private var worker: Thread? = null
    private var wake: PowerManager.WakeLock? = null
    private fun attach(c: Closeable, listening: Boolean = false) {
        synchronized(lock) {
            if (!alive.get()) { c.close(); throw IOException("Durduruldu") }
            if (listening) listener = c else connection = c
        }
    }
    private fun closeLinks() = synchronized(lock) {
        runCatching { connection?.close() }; connection = null
        runCatching { listener?.close() }; listener = null
    }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, id: Int): Int {
        if (intent == null || intent.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (!alive.compareAndSet(false, true)) return START_NOT_STICKY
        running = true; status = "Bağlantı hazırlanıyor"; lastAudio = 0
        val bt = intent.getBooleanExtra("bt", false)
        val browser = intent.getBooleanExtra("browser", false)
        val pan = intent.getBooleanExtra("pan", false)
        val secret = intent.getStringExtra("secret").orEmpty()
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("audio", "Canlı ses", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 1, Intent(this, AudioService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
            val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(this, "audio").setContentTitle("Cep Hoparlör")
                .setContentText("Ses alıcısı açık")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setOngoing(true)
                .setContentIntent(open).addAction(Notification.Action.Builder(null, "Durdur", stop).build()).build()
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CepHoparlor:audio").also { it.acquire() }
            val key = Wire.key(secret)
            worker = Thread({ loop(bt, browser, pan, key) }, "cep-audio").also { it.start() }
        } catch (e: Exception) {
            status = e.message ?: "Başlatılamadı"; stopSelf()
        }
        return START_NOT_STICKY
    }
    private data class Link(val input: InputStream, val output: OutputStream, val close: Closeable)
    @Suppress("MissingPermission")
    private fun connect(bt: Boolean, browser: Boolean, pan: Boolean): Link {
        if (browser) {
            val server = ServerSocket()
            server.reuseAddress = true; attach(server, true)
            val address = if (pan) PanAddress.find() ?: throw IOException("Bluetooth PAN IP yok") else null
            server.bind(InetSocketAddress(address, BrowserLink.PORT))
            // PAN may disappear while the listener is idle; periodically rebind if its IP changes.
            server.soTimeout = 1500
            var accepted: Socket? = null
            while (alive.get() && accepted == null) {
                try { accepted = server.accept() } catch (_: SocketTimeoutException) {
                    if (pan && PanAddress.find() != address) throw IOException("Bluetooth PAN bağlantısı değişti")
                }
            }
            val socket = accepted ?: throw IOException("Durduruldu")
            attach(socket); server.close()
            socket.tcpNoDelay = true; socket.soTimeout = 7000
            val link = BrowserLink(socket)
            return Link(link.input, link.output, socket)
        }
        if (bt) {
            val adapter = getSystemService(BluetoothManager::class.java).adapter ?: error("Bluetooth desteklenmiyor")
            check(adapter.isEnabled) { "Bluetooth kapalı" }
            val server = adapter.listenUsingRfcommWithServiceRecord("Cep Hoparlör", Wire.UUID)
            attach(server, true)
            val socket = server.accept(); attach(socket); server.close()
            return Link(socket.inputStream, socket.outputStream, socket)
        }
        val server = ServerSocket()
        server.reuseAddress = true; attach(server, true); server.bind(InetSocketAddress(Wire.PORT))
        val socket = server.accept(); attach(socket); server.close()
        socket.tcpNoDelay = true
        socket.soTimeout = 7000
        return Link(socket.getInputStream(), socket.getOutputStream(), socket)
    }
    private fun loop(bt: Boolean, browser: Boolean, pan: Boolean, key: ByteArray) {
        while (alive.get()) {
            try {
                status = if (browser) "PC tarayıcısı bekleniyor…" else "Eşleşen cihaz bekleniyor…"
                val link = connect(bt, browser, pan)
                link.close.use {
                    val input = DataInputStream(BufferedInputStream(link.input))
                    val out = BufferedOutputStream(link.output)
                    val timeout = Runnable { runCatching { link.close.close() } }
                    main.postDelayed(timeout, 8000)
                    val session = try { Wire.handshake(input, out, key, false) } finally { main.removeCallbacks(timeout) }
                    getSharedPreferences("pairing", MODE_PRIVATE).edit()
                        .putInt("pairedMode", if (pan) 3 else if (browser) 2 else if (bt) 1 else 0).apply()
                    status = "Bağlandı • Ses alınıyor"
                    receive(session, input)
                }
            } catch (e: Exception) {
                if (alive.get()) status = "Yeniden bağlanılıyor • " + (e.message ?: "Bağlantı kesildi").take(100)
            } finally { closeLinks(); lastAudio = 0 }
            if (alive.get()) try { Thread.sleep(1500) } catch (_: InterruptedException) { break }
        }
    }
    private fun signal(bytes: ByteArray) {
        for (i in bytes.indices step 2) {
            val sample = ((bytes[i].toInt() and 255) or (bytes[i+1].toInt() shl 8)).toShort().toInt()
            if (kotlin.math.abs(sample) > 16) { lastAudio = SystemClock.elapsedRealtime(); return }
        }
    }
    private fun receive(session: Wire.Session, input: DataInputStream) {
        val format = AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val attr = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE).build()
        val track = AudioTrack.Builder().setAudioAttributes(attr).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(Wire.FRAME * 3, AudioTrack.getMinBufferSize(48000, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT))).build()
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED) { "Hoparlör başlatılamadı" }
            track.play()
            while (alive.get()) {
                val frame = session.receive(input)
                var pos = 0
                while (pos < frame.size && alive.get()) {
                    val n = track.write(frame, pos, frame.size - pos, AudioTrack.WRITE_BLOCKING)
                    if (n <= 0) throw IOException("Ses çıkışı kesildi ($n)")
                    pos += n
                }
                if (pos == frame.size) signal(frame)
            }
        } finally { runCatching { track.pause(); track.flush(); track.stop() }; track.release() }
    }
    override fun onDestroy() {
        alive.set(false); closeLinks(); worker?.interrupt()
        wake?.let { if (it.isHeld) it.release() }; wake = null
        lastAudio = 0; running = false
        if (status.startsWith("Bağlandı") || status.contains("bekleniyor") || status.startsWith("Yeniden") || status.startsWith("Bağlanılıyor")) status = "Durduruldu"
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
