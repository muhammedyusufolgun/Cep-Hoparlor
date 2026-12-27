package com.olgun.cephoparlor

import android.app.*
import android.bluetooth.*
import android.content.*
import android.content.pm.ServiceInfo
import android.media.*
import android.media.projection.*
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
    @Volatile private var projection: MediaProjection? = null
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
        val sender = intent.getBooleanExtra("sender", false)
        val bt = intent.getBooleanExtra("bt", false)
        val browser = intent.getBooleanExtra("browser", false)
        val pan = intent.getBooleanExtra("pan", false)
        val host = intent.getStringExtra("host").orEmpty()
        val secret = intent.getStringExtra("secret").orEmpty()
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("audio", "Canlı ses", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 1, Intent(this, AudioService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
            val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
            val n = Notification.Builder(this, "audio").setContentTitle("Cep Hoparlör")
                .setContentText(if (sender) "Ses aktarımı açık" else "Ses alıcısı açık")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setOngoing(true)
                .setContentIntent(open).addAction(Notification.Action.Builder(null, "Durdur", stop).build()).build()
            startForeground(1, n, if (sender) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            if (sender) {
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>("projection") ?: error("Ses yakalama izni gerekli")
                val p = getSystemService(MediaProjectionManager::class.java).getMediaProjection(Activity.RESULT_OK, data)
                    ?: error("Ses yakalama izni alınamadı")
                projection = p
                p.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() { if (alive.get()) { status = "Ses yakalama izni sona erdi"; stopSelf() } }
                }, main)
            }
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CepHoparlor:audio").also { it.acquire() }
            val key = Wire.key(secret)
            worker = Thread({ loop(sender, bt, browser, pan, host, key) }, "cep-audio").also { it.start() }
        } catch (e: Exception) {
            status = e.message ?: "Başlatılamadı"; stopSelf()
        }
        return START_NOT_STICKY
    }
    private data class Link(val input: InputStream, val output: OutputStream, val close: Closeable)
    @Suppress("MissingPermission")
    private fun connect(sender: Boolean, bt: Boolean, browser: Boolean, pan: Boolean, host: String): Link {
        if (browser) {
            val server = ServerSocket()
            server.reuseAddress = true; attach(server, true)
            val address = if (pan) PanAddress.find() ?: throw IOException("Bluetooth PAN IP yok") else null
            server.bind(InetSocketAddress(address, BrowserLink.PORT))
            val socket = server.accept(); attach(socket); server.close()
            socket.tcpNoDelay = true; socket.soTimeout = 7000
            val link = BrowserLink(socket)
            return Link(link.input, link.output, socket)
        }
        if (bt) {
            val adapter = getSystemService(BluetoothManager::class.java).adapter ?: error("Bluetooth desteklenmiyor")
            check(adapter.isEnabled) { "Bluetooth kapalı" }
            val socket: BluetoothSocket
            if (sender) {
                val device = adapter.bondedDevices.firstOrNull { it.address == host } ?: error("Önce Android Bluetooth ayarlarında eşleştirin")
                socket = device.createRfcommSocketToServiceRecord(Wire.UUID)
                attach(socket); socket.connect()
            } else {
                val server = adapter.listenUsingRfcommWithServiceRecord("Cep Hoparlör", Wire.UUID)
                attach(server, true); socket = server.accept(); attach(socket); server.close()
            }
            return Link(socket.inputStream, socket.outputStream, socket)
        }
        val socket: Socket
        if (sender) {
            socket = Socket(); attach(socket); socket.connect(InetSocketAddress(host, Wire.PORT), 5000)
        } else {
            val server = ServerSocket()
            server.reuseAddress = true; attach(server, true); server.bind(InetSocketAddress(Wire.PORT))
            socket = server.accept(); attach(socket); server.close()
        }
        socket.tcpNoDelay = true
        socket.soTimeout = 7000
        return Link(socket.getInputStream(), socket.getOutputStream(), socket)
    }
    private fun loop(sender: Boolean, bt: Boolean, browser: Boolean, pan: Boolean, host: String, key: ByteArray) {
        while (alive.get()) {
            try {
                status = if (browser) "PC tarayıcısı bekleniyor…" else if (sender) "Bağlanılıyor…" else "Eşleşen cihaz bekleniyor…"
                val link = connect(sender, bt, browser, pan, host)
                link.close.use {
                    val input = DataInputStream(BufferedInputStream(link.input))
                    val out = BufferedOutputStream(link.output)
                    val timeout = Runnable { runCatching { link.close.close() } }
                    main.postDelayed(timeout, 8000)
                    val session = try { Wire.handshake(input, out, key, sender) } finally { main.removeCallbacks(timeout) }
                    status = if (sender) "Bağlandı • Ses gönderiliyor" else "Bağlandı • Ses alınıyor"
                    if (sender) send(session, out) else receive(session, input)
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
    @Suppress("MissingPermission")
    private fun send(session: Wire.Session, out: OutputStream) {
        val cfg = AudioPlaybackCaptureConfiguration.Builder(projection ?: error("İzin sona erdi"))
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).excludeUid(applicationInfo.uid).build()
        val fmt = AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
        val buffer = maxOf(Wire.FRAME * 3, AudioRecord.getMinBufferSize(48000, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT))
        val record = AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(buffer).setAudioPlaybackCaptureConfig(cfg).build()
        try {
            check(record.state == AudioRecord.STATE_INITIALIZED) { "Ses kaydı başlatılamadı" }
            record.startRecording()
            val frame = ByteArray(Wire.FRAME)
            while (alive.get()) {
                var pos = 0
                while (pos < frame.size && alive.get()) {
                    val n = record.read(frame, pos, frame.size - pos, AudioRecord.READ_BLOCKING)
                    if (n <= 0) throw IOException("Ses yakalama kesildi ($n)")
                    pos += n
                }
                if (pos == frame.size) { session.send(out, frame); signal(frame) }
            }
        } finally { runCatching { record.stop() }; record.release() }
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
        } finally { runCatching { track.stop() }; track.release() }
    }
    override fun onDestroy() {
        alive.set(false); closeLinks(); worker?.interrupt()
        runCatching { projection?.stop() }; projection = null
        wake?.let { if (it.isHeld) it.release() }; wake = null
        lastAudio = 0; running = false
        if (status.startsWith("Bağlandı") || status.contains("bekleniyor") || status.startsWith("Yeniden") || status.startsWith("Bağlanılıyor")) status = "Durduruldu"
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
