package com.olgun.cephoparlor

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.*
import android.widget.*

class MainActivity : Activity() {
    private lateinit var status: TextView
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() { updateStatus(); handler.postDelayed(this, 1800) }
    }
    private fun dp(x: Int): Int = (x * resources.displayMetrics.density + .5f).toInt()
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun label(text: String, size: Float, color: Int = Color.DKGRAY) = TextView(this).apply {
        this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER
    }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = Color.WHITE
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(20))
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.WHITE)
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
        val header = label("Cep Hoparlör",23f,Color.WHITE).apply {
            typeface = Typeface.DEFAULT_BOLD; background = rounded(Color.BLACK,14)
        }
        root.addView(header, LinearLayout.LayoutParams(-1,dp(56)))
        fun space(h: Int) { root.addView(Space(this),LinearLayout.LayoutParams(1,dp(h))) }
        space(34)
        root.addView(Speaker(this),LinearLayout.LayoutParams(dp(216),dp(216)))
        space(31)
        root.addView(label("Muhammed Yusuf OLGUN",13f,Color.rgb(199,203,208)))
        space(26)
        val start = Button(this).apply {
            text = "Ses Kapalı"; isAllCaps = false; isSingleLine = true; textSize = 14f
            minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
            setPadding(dp(8),0,dp(8),0)
            setTextColor(Color.rgb(33,42,51)); backgroundTintList = null
            background = RippleDrawable(ColorStateList.valueOf(Color.rgb(201,218,229)), rounded(Color.rgb(235,239,243),14),null)
            setOnClickListener { showUnavailable() }
        }
        root.addView(start,LinearLayout.LayoutParams(dp(126),dp(44)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        space(12)
        status = label("",12f,Color.rgb(100,116,139))
        root.addView(status,LinearLayout.LayoutParams(-1,-2))
        val link = label("Eşleştir",14f,Color.rgb(2,132,199)).apply {
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            isClickable = true; isFocusable = true
            setPadding(dp(16),dp(10),dp(16),dp(10))
            setOnClickListener { openPairing() }
        }
        root.addView(link,LinearLayout.LayoutParams(-2,-2))
        updateStatus()
    }
    private fun permitted() = Build.VERSION.SDK_INT < 31 ||
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    @android.annotation.SuppressLint("MissingPermission") // guarded by permitted() and SecurityException handling
    private fun updateStatus() {
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        status.text = when {
            adapter == null -> "Bluetooth bulunamadı."
            !permitted() -> "Bluetooth durumunu görmek için Eşleştir bağlantısına dokunun."
            else -> try {
                if (!adapter.isEnabled) "Bluetooth kapalı."
                else if (adapter.bondedDevices.isEmpty()) "Eşleşen Bluetooth cihazı yok."
                else "Bluetooth eşleşmesi var. Doğrudan PC sesi alımı uygulama tarafından desteklenmiyor."
            } catch (_: SecurityException) { "Bluetooth izni gerekli." }
        }
    }
    private fun openPairing() {
        if (!permitted() && Build.VERSION.SDK_INT >= 31) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT),11)
        } else openSettings()
    }
    private fun openSettings() {
        try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
    private fun showUnavailable() {
        AlertDialog.Builder(this).setTitle("Ses açılamıyor")
            .setMessage("Bluetooth eşleştirmesi tek başına PC sesini telefona yönlendirmez. Standart Android uygulamaları A2DP ses alıcısı profilini etkinleştiremez. Bu sürüm yalnızca eşleştirme durumunu gösterir; ses aktarımı başlatmaz.")
            .setPositiveButton("Tamam",null).show()
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode,permissions,results)
        if (requestCode == 11) { updateStatus(); openSettings() }
    }
    override fun onResume() { super.onResume(); handler.removeCallbacks(refresh); handler.post(refresh) }
    override fun onPause() { handler.removeCallbacks(refresh); super.onPause() }
    class Speaker(context: Context) : View(context) {
        private val active = false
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
