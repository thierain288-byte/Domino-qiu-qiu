package com.pkvqq.teamscanner

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

import android.content.pm.PackageManager
import android.Manifest
import androidx.core.content.ContextCompat
import androidx.core.app.ActivityCompat

class MainActivity : AppCompatActivity() {

    private lateinit var etServer: EditText
    private lateinit var etRoom: EditText
    private lateinit var rgSlot: RadioGroup
    private lateinit var tvStatus: TextView

    private val prefs by lazy { getSharedPreferences("pkv_qq_prefs", Context.MODE_PRIVATE) }

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val serverUrl = etServer.text.toString().trim().trimEnd('/')
            val room = sanitizeRoom(etRoom.text.toString())
            val slot = selectedSlot()
            savePrefs(serverUrl, room, slot)

            val intent = Intent(this, QqScanService::class.java).apply {
                action = QqScanService.ACTION_START
                putExtra("resultCode", result.resultCode)
                putExtra("data", result.data)
                putExtra("serverUrl", serverUrl)
                putExtra("roomCode", room)
                putExtra("slot", slot)
            }
            ContextCompat.startForegroundService(this, intent)
            tvStatus.text = "Aktif di kamar $room sebagai ${slot.uppercase()} — buka meja PKV Domino QQ."
            moveTaskToBack(true)
        } else {
            tvStatus.text = "Izin rekam layar dibatalkan."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0B1310"))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 56, 40, 56)
        }

        val title = TextView(this).apply {
            text = "PKV Domino QQ · Tim 4 vs 2"
            textSize = 21f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val sub = TextView(this).apply {
            text = "Hitung peluang beli kartu ke-4 (9-9 / 9-8 / 9-7 / Spesial) secara lokal & ringan — terpisah dari Capsa dan Gaple."
            textSize = 13f
            setTextColor(Color.parseColor("#A7F3D0"))
            setPadding(0, 8, 0, 28)
        }

        val lblServer = label("URL Server (Terkunci Otomatis)")
        etServer = EditText(this).apply {
            setText(prefs.getString("serverUrl", "https://capsa-susun-scanner.ai.studio") ?: "https://capsa-susun-scanner.ai.studio")
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#64748B"))
            background = cardBg("#131F1B", "#334155")
            setPadding(28, 22, 28, 22)
            textSize = 13f
        }

        val lblRoom = label("Kode Kamar Tim (4 HP Sama)")
        etRoom = EditText(this).apply {
            setText(prefs.getString("roomCode", "4455") ?: "4455")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setTextColor(Color.WHITE)
            background = cardBg("#131F1B", "#334155")
            setPadding(28, 22, 28, 22)
            textSize = 16f
        }

        val lblSlot = label("Pilih Posisi HP Ini")
        rgSlot = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
            setPadding(0, 8, 0, 18)
        }
        val savedSlot = prefs.getString("slot", "q1") ?: "q1"
        listOf("q1", "q2", "q3", "q4").forEach { s ->
            val rb = RadioButton(this).apply {
                id = View.generateViewId()
                text = s.uppercase()
                tag = s
                setTextColor(Color.WHITE)
                textSize = 14f
                setPadding(12, 12, 24, 12)
                isChecked = (s == savedSlot)
            }
            rgSlot.addView(rb)
        }

        val btnOverlay = actionBtn("1. Izinkan Koin Mengambang", "#334155", Color.WHITE) {
            if (!Settings.canDrawOverlays(this)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "Izin koin mengambang sudah aktif!", Toast.LENGTH_SHORT).show()
            }
        }

        val btnStart = actionBtn("2. MULAI SCAN PKV DOMINO QQ", "#10B981", Color.parseColor("#052E16")) {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Aktifkan izin Koin Mengambang dulu.", Toast.LENGTH_SHORT).show()
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                return@actionBtn
            }
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projectionLauncher.launch(mpm.createScreenCaptureIntent())
        }

        val btnStop = actionBtn("Hentikan Scan", "#7F1D1D", Color.WHITE) {
            stopService(Intent(this, QqScanService::class.java))
            tvStatus.text = "Scan dihentikan."
        }

        val btnInduk = actionBtn("Buka Layar HP Induk QQ", "#0EA5E9", Color.parseColor("#082F49")) {
            val serverUrl = etServer.text.toString().trim().trimEnd('/')
            val room = sanitizeRoom(etRoom.text.toString())
            savePrefs(serverUrl, room, selectedSlot())
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$serverUrl/qq?room=$room")))
        }

        tvStatus = TextView(this).apply {
            text = "Siap — pilih Q1, Q2, Q3, atau Q4 pada masing-masing HP."
            textSize = 13f
            setTextColor(Color.parseColor("#FDE68A"))
            setPadding(0, 24, 0, 8)
        }

        box.addView(title)
        box.addView(sub)
        box.addView(lblServer)
        box.addView(etServer)
        box.addView(lblRoom)
        box.addView(etRoom)
        box.addView(lblSlot)
        box.addView(rgSlot)
        box.addView(btnOverlay)
        box.addView(spacer(16))
        box.addView(btnStart)
        box.addView(spacer(14))
        box.addView(btnInduk)
        box.addView(spacer(14))
        box.addView(btnStop)
        box.addView(tvStatus)
        root.addView(box)
        setContentView(root)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 201)
        }
    }

    private fun selectedSlot(): String {
        val checked = findViewById<RadioButton>(rgSlot.checkedRadioButtonId)
        return (checked?.tag as? String) ?: "q1"
    }

    private fun savePrefs(server: String, room: String, slot: String) {
        prefs.edit()
            .putString("serverUrl", server)
            .putString("roomCode", room)
            .putString("slot", slot)
            .apply()
    }

    private fun sanitizeRoom(raw: String): String {
        val clean = raw.uppercase().replace(Regex("[^A-Z0-9]"), "").take(8)
        return if (clean.isNotEmpty()) clean else "4455"
    }

    private fun label(txt: String): TextView = TextView(this).apply {
        text = txt
        textSize = 12f
        setTextColor(Color.parseColor("#94A3B8"))
        setPadding(0, 18, 0, 8)
    }

    private fun spacer(dp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp)
    }

    private fun actionBtn(txt: String, bgHex: String, fgColor: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = txt
            setTextColor(fgColor)
            textSize = 14f
            isAllCaps = false
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = cardBg(bgHex, bgHex)
            setPadding(24, 28, 24, 28)
            setOnClickListener { onClick() }
        }

    private fun cardBg(fillHex: String, strokeHex: String): GradientDrawable = GradientDrawable().apply {
        setColor(Color.parseColor(fillHex))
        setStroke(2, Color.parseColor(strokeHex))
        cornerRadius = 22f
    }
}

object QqLocalReader {

    data class ReadResult(val tiles: List<String>, val tileRects: List<Rect>)

    /**
     * Reads 3 or 4 vertical white domino tiles with red pips from PKV Domino 99/QQ bottom seat.
     * Calibrated from live PKV Table 26 & Table 402 screenshots:
     * - Tiles sit right of the player's avatar in y ~ [0.66, 0.80], x ~ [0.48, 0.94]
     * - Bright white tile faces split horizontally by a thin gold divider line
     * - Vivid red pips counted via connected components (0..6 per half)
     */
    fun readBottomHand(bmp: Bitmap): ReadResult {
        val w = bmp.width
        val h = bmp.height
        val x0 = (w * 0.46f).toInt().coerceIn(0, w - 1)
        val x1 = (w * 0.95f).toInt().coerceIn(x0 + 1, w)
        val y0 = (h * 0.63f).toInt().coerceIn(0, h - 1)
        val y1 = (h * 0.81f).toInt().coerceIn(y0 + 1, h)
        val rw = x1 - x0
        val rh = y1 - y0
        if (rw < 40 || rh < 30) return ReadResult(emptyList(), emptyList())

        val pixels = IntArray(rw * rh)
        bmp.getPixels(pixels, 0, rw, x0, y0, rw, rh)

        // 1) Find vertical column density of bright white (or red-pip inside white) pixels
        val colCount = IntArray(rw)
        for (x in 0 until rw) {
            var c = 0
            for (y in 0 until rh) {
                val p = pixels[y * rw + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val isWhite = r > 205 && g > 200 && b > 195
                val isRedPip = r > 155 && g < 105 && b < 105
                if (isWhite || isRedPip) c++
            }
            colCount[x] = c
        }

        val minColH = max(14, (rh * 0.24f).toInt())
        val rawSpans = mutableListOf<IntRange>()
        var inRun = false
        var runStart = 0
        for (x in 0 until rw) {
            if (colCount[x] >= minColH) {
                if (!inRun) {
                    inRun = true
                    runStart = x
                }
            } else if (inRun) {
                inRun = false
                if (x - runStart >= max(10, (rw * 0.06f).toInt())) {
                    rawSpans.add(runStart until x)
                }
            }
        }
        if (inRun && rw - runStart >= max(10, (rw * 0.06f).toInt())) {
            rawSpans.add(runStart until rw)
        }

        // Split overly wide spans (2 touching tiles) into equal tiles if width is ~2x normal
        val tileSpans = mutableListOf<IntRange>()
        val expectedTileW = (w * 0.072f).toInt().coerceAtLeast(18)
        for (sp in rawSpans) {
            val sw = sp.last - sp.first + 1
            if (sw > expectedTileW * 1.65f) {
                val count = ((sw.toFloat() / expectedTileW) + 0.35f).toInt().coerceIn(2, 4)
                val step = sw.toFloat() / count
                for (i in 0 until count) {
                    val s = (sp.first + i * step).toInt()
                    val e = (sp.first + (i + 1) * step).toInt() - 1
                    if (e > s + 6) tileSpans.add(s..e)
                }
            } else {
                tileSpans.add(sp)
            }
        }

        if (tileSpans.size !in 3..4) {
            return ReadResult(emptyList(), emptyList())
        }

        val tiles = mutableListOf<String>()
        val rects = mutableListOf<Rect>()

        for (sp in tileSpans) {
            // Refine vertical bounds [ty0, ty1] inside this column span
            var ty0 = -1
            var ty1 = -1
            val sw = sp.last - sp.first + 1
            val minRowW = max(5, (sw * 0.55f).toInt())
            for (y in 0 until rh) {
                var c = 0
                for (x in sp) {
                    val p = pixels[y * rw + x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    val b = p and 0xFF
                    val isWhite = r > 205 && g > 200 && b > 195
                    val isRedPip = r > 155 && g < 105 && b < 105
                    if (isWhite || isRedPip) c++
                }
                if (c >= minRowW) {
                    if (ty0 == -1) ty0 = y
                    ty1 = y
                }
            }
            if (ty0 == -1 || ty1 - ty0 < max(20, (rh * 0.30f).toInt())) continue
            val th = ty1 - ty0 + 1
            // Basic domino aspect check: vertical rectangle (height > width * 1.3)
            if (th < sw * 1.25f) continue

            // Find divider line around middle [40%..60%] of height (gold/tan line has lowest brightness / blue)
            var midY = ty0 + th / 2
            var minAvgBlue = 999f
            val sStart = ty0 + (th * 0.42f).toInt()
            val sEnd = ty0 + (th * 0.58f).toInt()
            for (y in sStart..sEnd) {
                var blueSum = 0f
                var cnt = 0
                for (x in (sp.first + 2)..(sp.last - 2)) {
                    if (x < 0 || x >= rw) continue
                    val p = pixels[y * rw + x]
                    blueSum += (p and 0xFF).toFloat()
                    cnt++
                }
                if (cnt > 0) {
                    val avgB = blueSum / cnt
                    if (avgB < minAvgBlue) {
                        minAvgBlue = avgB
                        midY = y
                    }
                }
            }

            val topPips = countRedPips(pixels, rw, sp.first + 2, sp.last - 2, ty0 + 2, midY - 2)
            val botPips = countRedPips(pixels, rw, sp.first + 2, sp.last - 2, midY + 2, ty1 - 2)
            if (topPips in 0..6 && botPips in 0..6) {
                val lo = min(topPips, botPips)
                val hi = max(topPips, botPips)
                tiles.add("$lo-$hi")
                rects.add(Rect(x0 + sp.first, y0 + ty0, x0 + sp.last, y0 + ty1))
            }
        }

        // Must have unique tiles and count 3 or 4
        if (tiles.size !in 3..4 || tiles.toSet().size != tiles.size) {
            return ReadResult(emptyList(), emptyList())
        }
        return ReadResult(tiles, rects)
    }

    private fun countRedPips(
        pixels: IntArray,
        stride: Int,
        x0: Int,
        x1: Int,
        y0: Int,
        y1: Int
    ): Int {
        val sx0 = x0.coerceAtLeast(0)
        val sx1 = x1.coerceAtMost(stride - 1)
        val w = sx1 - sx0 + 1
        val h = y1 - y0 + 1
        if (w <= 3 || h <= 3) return -1

        val mask = BooleanArray(w * h)
        for (y in 0 until h) {
            val rowOff = (y0 + y) * stride
            for (x in 0 until w) {
                val p = pixels[rowOff + sx0 + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                // Vivid red pip on white domino face
                if (r > 135 && r - g > 55 && r - b > 55) {
                    mask[y * w + x] = true
                }
            }
        }

        val visited = BooleanArray(w * h)
        val stackX = IntArray(w * h)
        val stackY = IntArray(w * h)
        var blobs = 0
        val minArea = max(3, (w * h * 0.008f).toInt())

        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                if (!mask[idx] || visited[idx]) continue
                var sp = 0
                stackX[sp] = x
                stackY[sp] = y
                sp++
                visited[idx] = true
                var area = 0
                while (sp > 0) {
                    sp--
                    val cx = stackX[sp]
                    val cy = stackY[sp]
                    area++
                    for (dy in -1..1) {
                        val ny = cy + dy
                        if (ny < 0 || ny >= h) continue
                        for (dx in -1..1) {
                            val nx = cx + dx
                            if (nx < 0 || nx >= w) continue
                            val ni = ny * w + nx
                            if (mask[ni] && !visited[ni]) {
                                visited[ni] = true
                                stackX[sp] = nx
                                stackY[sp] = ny
                                sp++
                            }
                        }
                    }
                }
                if (area >= minArea) blobs++
            }
        }
        return blobs.coerceIn(0, 6)
    }
}

class QqScanService : Service() {

    companion object {
        const val ACTION_START = "com.pkvqq.teamscanner.START"
        private const val CHANNEL_ID = "pkv_qq_scan_channel"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val scanner = Executors.newSingleThreadExecutor()

    private var windowManager: WindowManager? = null
    private var coinView: TextView? = null
    private var panelView: LinearLayout? = null
    private var tvPanelBody: TextView? = null
    private var coinParams: WindowManager.LayoutParams? = null

    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var serverUrl = "https://capsa-susun-scanner.ai.studio"
    private var roomCode = "4455"
    private var slot = "q1"

    @Volatile private var running = false
    @Volatile private var lastSentSig = ""
    @Volatile private var candidateSig = ""
    @Volatile private var candidateStreak = 0
    @Volatile private var emptyStreak = 0
    @Volatile private var lastKnownResetSeq = -1
    @Volatile private var lastDetailText = "Menunggu 3 kartu awal di meja PKV..."

    override fun onBind(intent: Intent?): IBinder? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_START) {
            serverUrl = intent.getStringExtra("serverUrl") ?: serverUrl
            roomCode = intent.getStringExtra("roomCode") ?: roomCode
            slot = intent.getStringExtra("slot") ?: slot
            try {
                startForegroundCompat()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal start layanan: ${e.message}", Toast.LENGTH_LONG).show()
                stopSelf()
                return START_NOT_STICKY
            }

            val resultCode = intent.getIntExtra("resultCode", Activity.RESULT_CANCELED)
            val data: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra("data", Intent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra("data")
            }
            if (resultCode == Activity.RESULT_OK && data != null) {
                setupOverlay()
                val ok = setupProjection(resultCode, data)
                if (ok) {
                    running = true
                    scheduleScanLoop()
                    schedulePollLoop()
                } else {
                    running = false
                    Toast.makeText(this, "Gagal mulai rekam layar. Ulangi tombol 2.", Toast.LENGTH_LONG).show()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "PKV Domino QQ", NotificationManager.IMPORTANCE_LOW)
            )
            val n = Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("PKV QQ 4vs2 · ${slot.uppercase()} ($roomCode)")
                .setContentText("Membaca kartu domino secara lokal...")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(1099, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(1099, n)
            }
        }
    }

    private fun setupProjection(resultCode: Int, data: Intent): Boolean {
        return try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val mp = mpm.getMediaProjection(resultCode, data) ?: return false
            projection = mp

            // REQUIRED on Android 14+ (targetSdk 34): register callback BEFORE createVirtualDisplay!
            val cb = object : MediaProjection.Callback() {
                override fun onStop() {
                    mainHandler.post {
                        running = false
                        stopSelf()
                    }
                }
            }
            projectionCallback = cb
            mp.registerCallback(cb, mainHandler)

            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(dm)
            val scale = min(1f, 720f / max(dm.widthPixels, 1))
            val cw = max(360, (dm.widthPixels * scale).toInt())
            val ch = max(640, (dm.heightPixels * scale).toInt())

            imageReader?.close()
            imageReader = ImageReader.newInstance(cw, ch, PixelFormat.RGBA_8888, 2)
            virtualDisplay?.release()
            virtualDisplay = mp.createVirtualDisplay(
                "PkvQqCap",
                cw,
                ch,
                dm.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface,
                null,
                mainHandler
            )
            true
        } catch (e: Exception) {
            Toast.makeText(this, "Error rekam layar: ${e.message}", Toast.LENGTH_LONG).show()
            false
        }
    }

    private fun setupOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Izin koin mengambang belum aktif!", Toast.LENGTH_LONG).show()
            return
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        removeOverlay()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        coinView = TextView(this).apply {
            text = "${slot.uppercase()}\nQQ"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0F172A"))
                setStroke(dp(2), Color.parseColor("#10B981"))
            }
        }

        val cp = WindowManager.LayoutParams(
            dp(58), dp(58), type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = dp(120)
        }
        coinParams = cp

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false

        coinView?.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = cp.x; startY = cp.y
                    touchX = e.rawX; touchY = e.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - touchX).toInt()
                    val dy = (e.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) moved = true
                    cp.x = startX + dx
                    cp.y = startY + dy
                    try { windowManager?.updateViewLayout(coinView, cp) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }

        try {
            windowManager?.addView(coinView, cp)
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal tampilkan koin: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun togglePanel() {
        if (panelView != null) {
            try { windowManager?.removeView(panelView) } catch (_: Exception) {}
            panelView = null
            tvPanelBody = null
            return
        }
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60B1310"))
                setStroke(dp(2), Color.parseColor("#10B981"))
                cornerRadius = dp(12).toFloat()
            }
        }
        val header = TextView(this).apply {
            text = "PKV QQ · ${slot.uppercase()} · Kamar $roomCode"
            textSize = 12f
            setTextColor(Color.parseColor("#6EE7B7"))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        tvPanelBody = TextView(this).apply {
            text = lastDetailText
            textSize = 12f
            setTextColor(Color.WHITE)
            setPadding(0, dp(5), 0, dp(8))
        }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val btnReset = Button(this).apply {
            text = "Reset Ronde"
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#B91C1C")); cornerRadius = dp(7).toFloat() }
            setOnClickListener {
                lastSentSig = ""
                io.execute { postAction(JSONObject().put("type", "room:reset")) }
            }
        }
        val btnClose = Button(this).apply {
            text = "Tutup"
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply { setColor(Color.parseColor("#334155")); cornerRadius = dp(7).toFloat() }
            setOnClickListener { togglePanel() }
        }
        row.addView(btnReset, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(4) })
        row.addView(btnClose, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(4) })
        box.addView(header)
        box.addView(tvPanelBody)
        box.addView(row)

        val pp = WindowManager.LayoutParams(
            dp(250), WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(12)
            y = (coinParams?.y ?: dp(120)) + dp(66)
        }
        panelView = box
        try {
            windowManager?.addView(box, pp)
        } catch (e: Exception) {
            panelView = null
            tvPanelBody = null
            Toast.makeText(this, "Gagal buka panel: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun scheduleScanLoop() {
        mainHandler.postDelayed(object : Runnable {
            override fun run() {
                if (!running) return
                scanner.execute { captureAndRead() }
                mainHandler.postDelayed(this, 650L)
            }
        }, 500L)
    }

    private fun captureAndRead() {
        val img = try { imageReader?.acquireLatestImage() } catch (_: Exception) { null } ?: return
        var bmp: Bitmap? = null
        try {
            val plane = img.planes[0]
            val buf = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * img.width
            val full = Bitmap.createBitmap(
                img.width + rowPadding / pixelStride,
                img.height,
                Bitmap.Config.ARGB_8888
            )
            full.copyPixelsFromBuffer(buf)
            bmp = Bitmap.createBitmap(full, 0, 0, img.width, img.height)
            full.recycle()
        } catch (_: Exception) {
            return
        } finally {
            img.close()
        }

        val frame = bmp ?: return
        val res = QqLocalReader.readBottomHand(frame)
        frame.recycle()

        if (res.tiles.size in 3..4) {
            emptyStreak = 0
            val sig = res.tiles.sorted().joinToString(",")
            if (sig == candidateSig) {
                candidateStreak++
            } else {
                candidateSig = sig
                candidateStreak = 1
            }
            if (candidateStreak >= 2 && sig != lastSentSig) {
                lastSentSig = sig
                val arr = JSONArray(res.tiles)
                io.execute {
                    postAction(
                        JSONObject()
                            .put("type", "slot:set")
                            .put("slot", slot)
                            .put("tiles", arr)
                            .put("isAuto", true)
                    )
                }
            }
        } else {
            emptyStreak++
            if (emptyStreak >= 6 && lastSentSig.isNotEmpty()) {
                lastSentSig = ""
                candidateSig = ""
                candidateStreak = 0
                updateCoin("${slot.uppercase()}\nQQ", "#0F172A", "#10B981")
            }
        }
    }

    private fun schedulePollLoop() {
        mainHandler.postDelayed(object : Runnable {
            override fun run() {
                if (!running) return
                io.execute { fetchDecision() }
                mainHandler.postDelayed(this, 850L)
            }
        }, 700L)
    }

    private fun postAction(body: JSONObject) {
        try {
            val conn = (URL("$serverUrl/api/qq/room/$roomCode/action").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 4000
                readTimeout = 4000
                doOutput = true
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val s = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
            s?.use { it.readBytes() }
            conn.disconnect()
            fetchDecision()
        } catch (_: Exception) {
        }
    }

    private fun fetchDecision() {
        try {
            val conn = (URL("$serverUrl/api/qq/room/$roomCode/decision?slot=$slot").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 4000
                readTimeout = 4000
            }
            if (conn.responseCode in 200..299) {
                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                val obj = JSONObject(txt)
                val rSeq = obj.optInt("resetSeq", 0)
                if (lastKnownResetSeq == -1) {
                    lastKnownResetSeq = rSeq
                } else if (rSeq != lastKnownResetSeq) {
                    lastKnownResetSeq = rSeq
                    lastSentSig = ""
                    candidateSig = ""
                    candidateStreak = 0
                }
                val seat = obj.optJSONObject("seat")
                val phase = seat?.optString("phase", "empty") ?: "empty"
                val rank = seat?.optInt("rank", 0) ?: 0
                val spearhead = obj.optString("spearheadSlot", "")
                val rem = obj.optInt("remainingCount", 28)

                if (phase == "buy") {
                    val p1 = seat?.optJSONObject("phase1")
                    val act = p1?.optString("action", "CEK") ?: "CEK"
                    val q99 = p1?.optJSONObject("qq99")?.optDouble("pct", 0.0) ?: 0.0
                    val q98 = p1?.optJSONObject("q98")?.optDouble("pct", 0.0) ?: 0.0
                    val q97 = p1?.optJSONObject("q97")?.optDouble("pct", 0.0) ?: 0.0
                    val sp = p1?.optJSONObject("special")?.optDouble("pct", 0.0) ?: 0.0
                    val outs99 = jsonArrToStr(p1?.optJSONObject("qq99")?.optJSONArray("outs"))
                    val outs98 = jsonArrToStr(p1?.optJSONObject("q98")?.optJSONArray("outs"))
                    val bg = when (act) {
                        "BELI" -> "#065F46"
                        "FOLD" -> "#7F1D1D"
                        else -> "#78350F"
                    }
                    val stroke = when (act) {
                        "BELI" -> "#34D399"
                        "FOLD" -> "#F87171"
                        else -> "#FBBF24"
                    }
                    val tag = if (spearhead == slot) "★ $act" else act
                    updateCoin("${slot.uppercase()}\n$tag", bg, stroke)
                    lastDetailText = "3 Kartu · Ranking #$rank${if (spearhead == slot) " (UJUNG TOMBAK)" else ""}\n" +
                        "Saran: $act (sisa $rem kartu)\n" +
                        "9-9: $q99% ${if (outs99.isNotEmpty()) "[$outs99]" else ""}\n" +
                        "9-8: $q98% ${if (outs98.isNotEmpty()) "[$outs98]" else ""}\n" +
                        "9-7: $q97% · Spesial: $sp%"
                } else if (phase == "show") {
                    val p2 = seat?.optJSONObject("phase2")
                    val ev = p2?.optJSONObject("eval")
                    val shortLbl = ev?.optString("shortLabel", "QQ") ?: "QQ"
                    val fullLbl = ev?.optString("label", "") ?: ""
                    val w2 = p2?.optDouble("winVs2Pct", 0.0) ?: 0.0
                    val act = p2?.optString("action", "CUKUP") ?: "CUKUP"
                    val bg = when (act) {
                        "KUAT" -> "#065F46"
                        "LEMAH" -> "#7F1D1D"
                        else -> "#78350F"
                    }
                    val stroke = when (act) {
                        "KUAT" -> "#34D399"
                        "LEMAH" -> "#F87171"
                        else -> "#FBBF24"
                    }
                    updateCoin("${slot.uppercase()}\n$shortLbl", bg, stroke)
                    lastDetailText = "4 Kartu · $fullLbl\n" +
                        "Menang vs 2 musuh: $w2%\n" +
                        "Ranking #$rank${if (spearhead == slot) " (UJUNG TOMBAK)" else ""} · Sisa $rem kartu"
                } else {
                    updateCoin("${slot.uppercase()}\nQQ", "#0F172A", "#10B981")
                    lastDetailText = "Menunggu 3 kartu awal di meja PKV... (sisa $rem kartu)"
                }
                mainHandler.post { tvPanelBody?.text = lastDetailText }
            }
            conn.disconnect()
        } catch (_: Exception) {
        }
    }

    private fun jsonArrToStr(arr: JSONArray?): String {
        if (arr == null || arr.length() == 0) return ""
        val list = mutableListOf<String>()
        for (i in 0 until min(arr.length(), 4)) list.add(arr.optString(i))
        return list.joinToString(",")
    }

    private fun updateCoin(txt: String, bgHex: String, strokeHex: String) {
        mainHandler.post {
            coinView?.text = txt
            coinView?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(bgHex))
                setStroke(dp(2), Color.parseColor(strokeHex))
            }
        }
    }

    private fun removeOverlay() {
        try { if (coinView != null) windowManager?.removeView(coinView) } catch (_: Exception) {}
        try { if (panelView != null) windowManager?.removeView(panelView) } catch (_: Exception) {}
        coinView = null
        panelView = null
        tvPanelBody = null
    }

    override fun onDestroy() {
        running = false
        removeOverlay()
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { imageReader?.close() } catch (_: Exception) {}
        val cb = projectionCallback
        if (cb != null) {
            try { projection?.unregisterCallback(cb) } catch (_: Exception) {}
            projectionCallback = null
        }
        try { projection?.stop() } catch (_: Exception) {}
        io.shutdownNow()
        scanner.shutdownNow()
        super.onDestroy()
    }
}
