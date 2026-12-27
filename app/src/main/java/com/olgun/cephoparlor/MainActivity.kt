package com.olgun.cephoparlor

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.*
import android.view.*
import android.widget.*
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("pairing", MODE_PRIVATE) }
    private lateinit var speaker: Speaker
    private lateinit var start: Button
    private lateinit var pair: Button
    private lateinit var status: TextView
    private var shownRunning: Boolean? = null
    private var launchPending = false
    private var pairInfo: TextView? = null
    private var pairMode: Spinner? = null
    private var lastPairRefresh = 0L
    private val handler = Handler(Looper.getMainLooper())
    private val modes = listOf("Wi-Fi • uyumlu cihaz", "Bluetooth • uyumlu cihaz", "Wi-Fi • bilgisayar", "Bluetooth PAN • bilgisayar")
    private fun mode() = prefs.getInt("transport", 2).coerceIn(0,3)
    private val tick = object : Runnable {
        override fun run() {
            updateUi()
            if (pairInfo != null && SystemClock.elapsedRealtime() - lastPairRefresh > 1500) {
                updatePairInfo(); lastPairRefresh = SystemClock.elapsedRealtime()
            }
            handler.postDelayed(this, 70)
        }
    }
    private fun dp(x: Int): Int = (x * resources.displayMetrics.density + .5f).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun shape(color: Int) = RippleDrawable(ColorStateList.valueOf(Color.rgb(201,218,229)), rounded(color, 14), null)
    private fun label(text: String, size: Float, color: Int = Color.DKGRAY) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER
    }
    private fun btn(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text; isAllCaps = false; textSize = 14f; gravity = Gravity.CENTER
        setPadding(dp(6),0,dp(6),0); minWidth = 0; minimumWidth = 0
        setTextColor(Color.rgb(33,42,51)); backgroundTintList = null
        background = shape(Color.rgb(235,239,243))
        setOnClickListener { action() }
    }
    private fun pairingKey(): String {
        // Old keys may have been copied outside the application; rotate once on 1.3 upgrade.
        if (prefs.getInt("keyEpoch", 0) != 4) {
            val key = Wire.newKey()
            prefs.edit().putString("localKey", key).putInt("keyEpoch", 4).remove("remoteKey").remove("direction").apply()
            return key
        }
        return prefs.getString("localKey", null) ?: Wire.newKey().also { prefs.edit().putString("localKey", it).apply() }
    }
    private fun addresses(): String = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().filter { !it.isLoopbackAddress && it.isSiteLocalAddress }
            .mapNotNull { it.hostAddress }.distinct().joinToString(" / ").ifBlank { "Yerel IP bulunamadı" }
    }.getOrDefault("Yerel IP bulunamadı")
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        pairingKey()
        window.statusBarColor = Color.WHITE; window.navigationBarColor = Color.WHITE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(20))
            gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(Color.WHITE)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; addView(root) }
        setContentView(scroll)
        scroll.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 35) {
                val sys = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(sys.left, sys.top, sys.right, sys.bottom)
            }
            insets
        }
        val header = label("Cep Hoparlör", 23f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD; background = rounded(Color.BLACK,14) }
        root.addView(header, LinearLayout.LayoutParams(-1,dp(56)))
        fun space(h: Int) { root.addView(Space(this),LinearLayout.LayoutParams(1,dp(h))) }
        space(34)
        speaker = Speaker(this); root.addView(speaker,LinearLayout.LayoutParams(dp(216),dp(216)))
        space(31)
        root.addView(label("Muhammed Yusuf OLGUN",13f,Color.rgb(199,203,208)))
        space(26)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        start = btn("Ses Kapalı") {
            if (AudioService.running) {
                stopService(Intent(this, AudioService::class.java))
            } else requestStart()
        }
        pair = btn("Eşleştir") { showPairing() }
        start.isSingleLine = true; pair.isSingleLine = true
        start.textSize = 16f; pair.textSize = 16f
        pair.background = shape(Color.rgb(255,167,38))
        pair.setTextColor(Color.rgb(50,32,12))
        row.addView(start,LinearLayout.LayoutParams(0,dp(52),1f))
        row.addView(Space(this),LinearLayout.LayoutParams(dp(13),1))
        row.addView(pair,LinearLayout.LayoutParams(0,dp(52),1f))
        root.addView(row,LinearLayout.LayoutParams(-1,-2))
        space(12)
        status = label("",12f,Color.rgb(100,116,139))
        root.addView(status,LinearLayout.LayoutParams(-1,-2))
        updateUi()
    }
    private fun updateUi() {
        val running = AudioService.running
        val active = running && AudioService.lastAudio > 0 && SystemClock.elapsedRealtime() - AudioService.lastAudio < 240
        if (speaker.active != active) { speaker.active = active; speaker.invalidate() }
        if (shownRunning != running) {
            start.text = if (running) "Ses Açık" else "Ses Kapalı"
            start.background = shape(if (running) Color.rgb(169,224,255) else Color.rgb(235,239,243))
            start.setTextColor(if (running) Color.rgb(7,89,133) else Color.rgb(33,42,51))
            shownRunning = running
        }
        status.text = if (running) AudioService.status else if (AudioService.status == "Hazır" || AudioService.status == "Durduruldu") "" else AudioService.status
        start.isEnabled = !launchPending
        pair.isEnabled = !launchPending
        pairMode?.isEnabled = !running
    }
    private fun updatePairInfo() {
        val selected = pairMode?.selectedItemPosition ?: mode()
        val text = when (selected) {
            3 -> PanAddress.find()?.hostAddress?.let { "Telefon IP: $it  •  Bağlantı noktası: ${BrowserLink.PORT}" }
                ?: "Bluetooth PAN IP henüz yok. Bluetooth üzerinden internet paylaşımını açıp PC'yi PAN ağına bağlayın."
            2 -> "Telefon IP: ${addresses()}  •  Bağlantı noktası: ${BrowserLink.PORT}"
            1 -> "Gönderici cihazla sistem Bluetooth ayarlarından eşleştirin."
            else -> "Telefon IP: ${addresses()}  •  Bağlantı noktası: ${Wire.PORT}"
        }
        pairInfo?.text = text
    }
    private fun showPairing() {
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20),dp(8),dp(20),dp(4)) }
        content.addView(label("Bağlantı türü",14f))
        val chooser = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,modes) }
        chooser.setSelection(mode()); chooser.isEnabled = !AudioService.running
        content.addView(chooser,LinearLayout.LayoutParams(-1,dp(48)))
        val info = label("",14f).apply { setTextIsSelectable(true); setPadding(0,dp(10),0,dp(10)) }
        content.addView(info,LinearLayout.LayoutParams(-1,-2))
        val btSettings = btn("Bluetooth ayarları") { openSettings(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS) }
        val tetherSettings = btn("Bluetooth paylaşım ayarları") { openSettings("android.settings.TETHER_SETTINGS") }
        content.addView(btSettings,LinearLayout.LayoutParams(-1,dp(46)))
        content.addView(tetherSettings,LinearLayout.LayoutParams(-1,dp(46)))
        val keyLabel = label("Eşleştirme anahtarı",13f); keyLabel.setPadding(0,dp(14),0,dp(4)); content.addView(keyLabel)
        val key = label(pairingKey(),13f).apply { setTextIsSelectable(true); typeface = Typeface.MONOSPACE; setPadding(dp(6),dp(10),dp(6),dp(10)); background = rounded(Color.rgb(241,245,249),8) }
        content.addView(key,LinearLayout.LayoutParams(-1,-2))
        val replace = btn("Eşleşmeyi değiştir") {
            if (AudioService.running) {
                Toast.makeText(this,"Eşleşmeyi değiştirmek için önce sesi kapatın.",Toast.LENGTH_LONG).show()
            } else {
                AlertDialog.Builder(this).setTitle("Eşleşmeyi değiştir")
                    .setMessage("Eski anahtar geçersiz olacak. Yeni cihazda yeni anahtarı kullanın.")
                    .setPositiveButton("Değiştir") { _,_ ->
                        val newKey = Wire.newKey()
                        prefs.edit().putString("localKey",newKey).remove("pairedMode").apply()
                        key.text = newKey
                    }.setNegativeButton("Vazgeç",null).show()
            }
        }
        content.addView(replace,LinearLayout.LayoutParams(-1,dp(46)))
        val hint = label("",12f,Color.rgb(100,116,139)).apply { setPadding(0,dp(12),0,0) }
        content.addView(hint,LinearLayout.LayoutParams(-1,-2))
        pairMode = chooser; pairInfo = info
        fun refreshDialog() {
            val selected = chooser.selectedItemPosition
            btSettings.visibility = if (selected == 1 || selected == 3) View.VISIBLE else View.GONE
            tetherSettings.visibility = if (selected == 3) View.VISIBLE else View.GONE
            val saved = if (prefs.getInt("pairedMode",-1) == selected) "Kayıtlı eşleşme • yeniden tanımlamak gerekmez. " else ""
            hint.text = saved + if (selected >= 2) "Bilgisayarda Cep-Hoparlor-PC.html dosyasını açın, telefon IP'sini ve anahtarını ilk kez girin. Ses paylaşımına izin verin." else "Uyumlu gönderici cihazda bu anahtarı girin."
            updatePairInfo()
        }
        chooser.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { refreshDialog() }
        }
        refreshDialog()
        val scroll = ScrollView(this).apply { addView(content) }
        val dialog = AlertDialog.Builder(this).setTitle("Eşleştir").setView(scroll)
            .setPositiveButton(if (AudioService.running) "Kapat" else "Tamam") { _,_ ->
                if (!AudioService.running) prefs.edit().putInt("transport",chooser.selectedItemPosition).apply()
            }.setNegativeButton("Vazgeç",null).create()
        dialog.setOnDismissListener { pairInfo = null; pairMode = null }
        dialog.show()
    }
    private fun openSettings(action: String) {
        try { startActivity(Intent(action)) } catch (_: Exception) { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
    }
    private fun has(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun requestStart() {
        if (AudioService.running || launchPending) return
        val mode = mode()
        val bt = mode == 1; val pan = mode == 3; val browser = mode >= 2
        if (bt && Build.VERSION.SDK_INT >= 31 && !has(Manifest.permission.BLUETOOTH_CONNECT)) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),9); return
        }
        if (Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS) && !prefs.getBoolean("notificationAsked",false)) {
            prefs.edit().putBoolean("notificationAsked",true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS),11); return
        }
        val intent = Intent(this,AudioService::class.java).putExtra("bt",bt).putExtra("browser",browser).putExtra("pan",pan).putExtra("secret",pairingKey())
        launchPending = true; updateUi()
        try { startForegroundService(intent) } catch (e: Exception) { Toast.makeText(this,e.message ?: "Başlatılamadı",Toast.LENGTH_LONG).show() }
        handler.postDelayed({ launchPending = false; updateUi() },700)
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,results)
        if (requestCode == 11 || requestCode == 9 && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) requestStart()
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
