package com.olgun.cephoparlor

import android.Manifest
import android.app.*
import android.bluetooth.BluetoothManager
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.*
import android.widget.*
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("pairing", MODE_PRIVATE) }
    private lateinit var direction: Spinner
    private lateinit var transport: Spinner
    private lateinit var host: EditText
    private lateinit var secret: EditText
    private lateinit var local: TextView
    private lateinit var status: TextView
    private lateinit var start: Switch
    private lateinit var btSettings: Button
    private lateinit var tetherSettings: Button
    private var updatingSwitch = false
    private var lastPanCheck = 0L
    private lateinit var select: Button
    private lateinit var copy: Button
    private lateinit var reset: Button
    private lateinit var speaker: Speaker
    private var filling = false
    private var pending: Intent? = null
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val running = AudioService.running
            status.text = AudioService.status
            speaker.active = running && AudioService.lastAudio > 0 && SystemClock.elapsedRealtime() - AudioService.lastAudio < 240
            speaker.invalidate()
            updatingSwitch = true
            start.isChecked = running
            start.text = if (running) "Ses aktarımı • Açık" else "Ses aktarımı • Kapalı"
            updatingSwitch = false
            if (transport.selectedItemPosition == 3 && SystemClock.elapsedRealtime() - lastPanCheck > 1500) {
                showPanAddress(); lastPanCheck = SystemClock.elapsedRealtime()
            }
            listOf(direction, transport, host, secret, select, reset, btSettings, tetherSettings).forEach { it.isEnabled = !running }
            handler.postDelayed(this, 100)
        }
    }
    private fun dp(x: Int): Int = (x * resources.displayMetrics.density).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun label(text: String, size: Float, color: Int = Color.DKGRAY) = TextView(this).apply { this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER }
    private fun btn(text: String, action: () -> Unit) = Button(this).apply { this.text = text; isAllCaps = false; setOnClickListener { action() } }
    private fun spinner(items: List<String>) = Spinner(this).apply {
        adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
    }
    private fun pairingKey(): String = prefs.getString("localKey", null) ?: Wire.newKey().also { prefs.edit().putString("localKey", it).apply() }
    private fun addresses(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }.distinct().joinToString(" / ").ifBlank { "Yerel IP bulunamadı" }
    }.getOrDefault("Yerel IP bulunamadı")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = Color.WHITE; window.navigationBarColor = Color.WHITE
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(20)); gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(Color.WHITE) }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(root) }
        setContentView(scroll)
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            val sys = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()) else null
            if (sys != null && (Build.VERSION.SDK_INT >= 35)) v.setPadding(sys.left, sys.top, sys.right, sys.bottom)
            insets
        }
        val header = label("Cep Hoparlör", 23f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD; background = rounded(Color.BLACK, 14) }
        root.addView(header, LinearLayout.LayoutParams(-1, dp(56)))
        fun space(h: Int) { root.addView(Space(this), LinearLayout.LayoutParams(1, dp(h))) }
        space(34)
        speaker = Speaker(this); root.addView(speaker, LinearLayout.LayoutParams(dp(216), dp(216)))
        space(31)
        root.addView(label("Muhammed Yusuf OLGUN", 13f, Color.rgb(199, 203, 208)))
        space(22)
        status = label("Hazır", 14f); root.addView(status, LinearLayout.LayoutParams(-1, -2))
        space(8)
        direction = spinner(listOf("Ses al • Hoparlör", "Ses gönder • Sistem sesi"))
        transport = spinner(listOf("Wi-Fi / yerel ağ", "Bluetooth • Android cihaz", "PC Wi-Fi • Kurulumsuz", "PC Bluetooth PAN • Kurulumsuz"))
        root.addView(direction, LinearLayout.LayoutParams(-1, dp(48)))
        root.addView(transport, LinearLayout.LayoutParams(-1, dp(48)))
        local = label("", 13f); root.addView(local)
        btSettings = btn("Bluetooth eşleştirme ayarları") { openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS) }
        tetherSettings = btn("Bluetooth internet paylaşımı ayarları") { openSettings("android.settings.TETHER_SETTINGS") }
        root.addView(btSettings, LinearLayout.LayoutParams(-1, -2))
        root.addView(tetherSettings, LinearLayout.LayoutParams(-1, -2))
        host = EditText(this).apply { isSingleLine = true; hint = "Alıcı IP / Bluetooth adresi"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS }
        root.addView(host, LinearLayout.LayoutParams(-1, -2))
        select = btn("Eşleşmiş Bluetooth cihazı seç") { chooseBluetooth() }; root.addView(select, LinearLayout.LayoutParams(-1, -2))
        secret = EditText(this).apply { isSingleLine = true; textSize = 13f; hint = "Alıcının eşleştirme anahtarı"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD }
        root.addView(secret, LinearLayout.LayoutParams(-1, -2))
        val keyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        copy = btn("Anahtarı kopyala") { (getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(ClipData.newPlainText("Cep Hoparlör anahtarı", pairingKey())) }
        reset = btn("Anahtarı yenile") { AlertDialog.Builder(this).setMessage("Eski anahtar geçersiz olur. Yenilensin mi?").setPositiveButton("Yenile") { _, _ -> prefs.edit().putString("localKey", Wire.newKey()).apply(); refresh() }.setNegativeButton("Vazgeç", null).show() }
        keyRow.addView(copy, LinearLayout.LayoutParams(0, -2, 1f)); keyRow.addView(reset, LinearLayout.LayoutParams(0, -2, 1f)); root.addView(keyRow)
        start = Switch(this).apply {
            text = "Ses aktarımı • Kapalı"
            textSize = 16f
            setTextColor(Color.DKGRAY)
            setPadding(dp(12), 0, dp(12), 0)
            background = rounded(Color.rgb(242,247,251), 8)
            setOnCheckedChangeListener { _, checked ->
                if (!updatingSwitch) {
                    if (checked && !AudioService.running) requestStart()
                    else if (!checked && AudioService.running) stopService(Intent(this@MainActivity, AudioService::class.java))
                }
            }
        }
        root.addView(start, LinearLayout.LayoutParams(-1, dp(52)))
        root.addView(btn("Bilgi / bağlantı yardımı") {
            AlertDialog.Builder(this).setTitle("Cep Hoparlör").setMessage("Alıcıyı önce başlatın. Göndericide alıcının IP adresini (veya Android Bluetooth ayarlarında eşleştirilmiş cihazı) ve alıcı anahtarını girin. PC tarayıcı modunda iki yönde de telefon IP ve anahtarını gösterir. PC Bluetooth PAN için önce sistem Bluetooth eşleştirmesi, telefonda Bluetooth internet paylaşımı ve Windows PAN bağlantısı gerekir. Aç/Kapat anahtarı yalnızca uygulamanın ses aktarımını kontrol eder. Önce telefonu başlatın, bilgisayarda resmi Cep-Hoparlor-PC.html dosyasını Chrome veya Edge ile açın. Bilgisayardan ses göndermek için ekran/sekme paylaşımında ses seçeneğini etkinleştirin. 48 kHz stereo PCM. Android yalnızca yakalamaya izin veren uygulamaların medya/oyun sesini paylaşabilir; telefon ve konferans görüşmeleri garanti edilmez. Alıcı sesi Android'in seçili ses çıkışından çalar. Bağlantıyı bildirimden de durdurabilirsiniz.").setPositiveButton("Tamam", null).show()
        })
        direction.setSelection(prefs.getInt("direction", 0)); transport.setSelection(prefs.getInt("transport", 2))
        val listener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(p: AdapterView<*>?) {}
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { refresh() }
        }
        direction.onItemSelectedListener = listener; transport.onItemSelectedListener = listener
        refresh()
    }
    private fun refresh() {
        if (filling) return
        filling = true
        val sender = direction.selectedItemPosition == 1; val bt = transport.selectedItemPosition == 1
        val pan = transport.selectedItemPosition == 3
        val browser = transport.selectedItemPosition >= 2
        btSettings.visibility = if (pan) View.VISIBLE else View.GONE
        tetherSettings.visibility = if (pan) View.VISIBLE else View.GONE
        host.visibility = if (sender && !browser) View.VISIBLE else View.GONE
        select.visibility = if (sender && bt) View.VISIBLE else View.GONE
        copy.visibility = if (!sender || browser) View.VISIBLE else View.GONE; reset.visibility = copy.visibility
        local.text = if (pan) "" else if (browser) "PC tarayıcı • Telefon IP: ${addresses()} • ${BrowserLink.PORT}\nCep-Hoparlor-PC.html dosyasını Chrome / Edge ile açın." else if (sender) "Alıcı adresini ve eşleştirme anahtarını girin" else if (bt) "Bluetooth eşleştirmesi Android ayarlarında yapılır" else "Alıcı IP: ${addresses()} • ${Wire.PORT}"
        host.setText(prefs.getString(if (bt) "btHost" else "wifiHost", ""))
        secret.setText(if (sender && !browser) prefs.getString("remoteKey", "") else pairingKey())
        secret.isFocusable = sender && !browser; secret.isFocusableInTouchMode = sender && !browser; secret.isCursorVisible = sender && !browser
        if (!sender || browser) secret.keyListener = null else if (secret.keyListener == null) secret.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        if (pan) showPanAddress()
        filling = false
    }
    private fun showPanAddress() {
        val ip = PanAddress.find()?.hostAddress
        local.text = if (ip != null) "Bluetooth PAN IP: $ip • ${BrowserLink.PORT}\nPC'de Cep-Hoparlor-PC.html dosyasını açın."
        else "Bluetooth PAN IP henüz yok. Telefonu PC ile eşleştirin, Bluetooth internet paylaşımını açın ve Windows'ta PAN ağına katılın."
    }
    private fun openSettings(action: String) {
        val intent = Intent(action)
        try { startActivity(intent) } catch (_: Exception) { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
    }
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun askBt(): Boolean {
        if (Build.VERSION.SDK_INT >= 31 && !has(Manifest.permission.BLUETOOTH_CONNECT)) { requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 9); return false }
        return true
    }
    @Suppress("MissingPermission")
    private fun chooseBluetooth() {
        if (!askBt()) return
        val devices = getSystemService(BluetoothManager::class.java).adapter?.bondedDevices?.toList().orEmpty()
        if (devices.isEmpty()) { Toast.makeText(this, "Önce sistem Bluetooth ayarlarından eşleştirin.", Toast.LENGTH_LONG).show(); return }
        AlertDialog.Builder(this).setTitle("Eşleşmiş cihazlar").setItems(devices.map { "${it.name ?: "Cihaz"} • ${it.address}" }.toTypedArray()) { _, i -> host.setText(devices[i].address) }.show()
    }
    private fun requestStart() {
        val sender = direction.selectedItemPosition == 1; val bt = transport.selectedItemPosition == 1
        val pan = transport.selectedItemPosition == 3
        val browser = transport.selectedItemPosition >= 2
        if (pan && PanAddress.find() == null) {
            Toast.makeText(this, "Önce Bluetooth paylaşımı ve Windows PAN bağlantısını açın.", Toast.LENGTH_LONG).show()
            return
        }
        if (bt && !askBt()) return
        if (sender && !has(Manifest.permission.RECORD_AUDIO)) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return }
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && !prefs.getBoolean("notificationAsked", false)) {
            prefs.edit().putBoolean("notificationAsked", true).apply(); requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 11); return
        }
        val address = host.text.toString().trim()
        val key = if (sender && !browser) secret.text.toString().trim() else pairingKey()
        if (runCatching { Wire.key(key) }.isFailure || sender && !browser && address.isBlank()) { Toast.makeText(this, "Geçerli alıcı adresi ve anahtarı girin.", Toast.LENGTH_LONG).show(); return }
        prefs.edit().putInt("direction", direction.selectedItemPosition).putInt("transport", transport.selectedItemPosition).apply()
        if (sender && !browser) prefs.edit().putString(if (bt) "btHost" else "wifiHost", address).putString("remoteKey", key).apply()
        val intent = Intent(this, AudioService::class.java).putExtra("sender", sender).putExtra("bt", bt).putExtra("browser", browser).putExtra("pan", pan).putExtra("host", address).putExtra("secret", key)
        if (sender) {
            pending = intent
            startActivityForResult(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 12)
        } else startForegroundService(intent)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 || requestCode == 11) {
            if (requestCode == 11 || grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) requestStart()
        } else if (requestCode == 9 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) Toast.makeText(this, "Bluetooth hazır; işlemi tekrar seçin.", Toast.LENGTH_SHORT).show()
    }
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        super.onActivityResult(request, result, data)
        if (request == 12) {
            if (result == RESULT_OK && data != null) pending?.let { startForegroundService(it.putExtra("projection", data)) }
            else Toast.makeText(this, "Ses yakalama izni verilmedi.", Toast.LENGTH_SHORT).show()
            pending = null
        }
    }
    override fun onResume() { super.onResume(); handler.removeCallbacks(tick); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }
    class Speaker(context: Context) : View(context) {
        var active = false
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { contentDescription = "HD hoparlör ses göstergesi" }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas); canvas.save()
            val scale = minOf(width,height)/216f
            canvas.translate((width-216*scale)/2,(height-216*scale)/2); canvas.scale(scale,scale)
            p.style = Paint.Style.FILL; p.color = if(active) Color.rgb(169,224,255) else Color.rgb(242,244,246); canvas.drawCircle(108f,108f,106f,p)
            p.style = Paint.Style.STROKE; p.strokeWidth=1.4f; p.color=if(active) Color.rgb(124,201,245) else Color.rgb(213,219,224); canvas.drawCircle(108f,108f,105f,p)
            p.style = Paint.Style.FILL; p.color=if(active) Color.rgb(7,89,133) else Color.rgb(48,56,64)
            val path=Path().apply { moveTo(45f,82f); lineTo(69f,82f); lineTo(105f,52f); lineTo(105f,151f); lineTo(69f,121f); lineTo(45f,121f); close() }; canvas.drawPath(path,p)
            p.style=Paint.Style.STROKE; p.strokeWidth=7f; p.strokeCap=Paint.Cap.ROUND
            canvas.drawArc(80f,68f,145f,135f,-55f,110f,false,p); canvas.drawArc(60f,49f,171f,154f,-52f,104f,false,p)
            p.style=Paint.Style.FILL; p.textSize=16f; p.typeface=Typeface.DEFAULT_BOLD; p.textAlign=Paint.Align.CENTER
            canvas.drawText("HD",108f,183f,p); canvas.restore()
        }
    }
}
