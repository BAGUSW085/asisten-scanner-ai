package com.smartscanning.efi.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.smartscanning.efi.MainActivity
import com.smartscanning.efi.R
import com.smartscanning.efi.core.pid.PidNormalizer
import com.smartscanning.efi.input.ActiveCaptureTask
import com.smartscanning.efi.input.DiagzoneAccessibilityService
import com.smartscanning.efi.input.FeedbackController
import com.smartscanning.efi.input.ScreenCaptureBus
import com.smartscanning.efi.input.ScreenOcrFallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * FR-10..FR-14 — Layar 5 & Layar 6 (Overlay Tombol Melayang Stetoskop & Strip Rekam Ringan).
 * Sengaja dibangun menggunakan native Android View murni tanpa tekstur bitmap berat / blur
 * agar 0% membebani Diagzone Pro 2 pada Samsung Galaxy A32.
 */
class FloatingOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "smart_scanning_overlay_channel"
        const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.smartscanning.efi.ACTION_STOP_OVERLAY"
        const val ACTION_INIT_OCR = "com.smartscanning.efi.ACTION_INIT_OCR"
        const val EXTRA_OCR_RESULT_CODE = "ocr_result_code"
        const val EXTRA_OCR_DATA = "ocr_data"
    }

    private enum class OverlayMode { BUBBLE, PANEL, STRIP }

    private lateinit var windowManager: WindowManager
    private lateinit var feedback: FeedbackController
    private var ocrFallback: ScreenOcrFallback? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pollingJob: Job? = null
    private var stateObserverJob: Job? = null

    private var currentView: View? = null
    private var currentMode: OverlayMode = OverlayMode.BUBBLE
    private var bubbleX = 16
    private var bubbleY = 280

    private var stripTitleView: TextView? = null
    private var bubbleBadgeView: TextView? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        feedback = FeedbackController(this)
        ocrFallback = ScreenOcrFallback(this)

        createNotificationChannel()
        startAsForeground(includeMediaProjection = false)
        ScreenCaptureBus.setOverlayRunning(true)

        showBubble()
        observeBusState()
    }

    private fun startAsForeground(includeMediaProjection: Boolean) {
        val notif = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val type = if (includeMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIFICATION_ID, notif, type)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && includeMediaProjection) {
            startForeground(NOTIFICATION_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_INIT_OCR -> {
                val rc = intent.getIntExtra(EXTRA_OCR_RESULT_CODE, -1)
                @Suppress("DEPRECATION")
                val data = intent.getParcelableExtra<Intent>(EXTRA_OCR_DATA)
                if (rc != -1 && data != null) {
                    startAsForeground(includeMediaProjection = true)
                    ocrFallback?.initialize(rc, data)
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        pollingJob?.cancel()
        stateObserverJob?.cancel()
        serviceScope.cancel()
        removeCurrentView()
        ocrFallback?.release()
        ScreenCaptureBus.setOverlayRunning(false)
    }

    private fun observeBusState() {
        stateObserverJob = serviceScope.launch {
            ScreenCaptureBus.state.collect { st ->
                val evidenceCount = listOf(
                    st.basket.complaintText.isNotBlank(),
                    st.basket.dtcChecked || st.basket.dtcs.isNotEmpty(),
                    st.basket.scrollSamples.isNotEmpty(),
                    st.basket.dynamicSamples.isNotEmpty()
                ).count { it }

                bubbleBadgeView?.text = if (evidenceCount > 0) "$evidenceCount/4" else "EFI"

                if (currentMode == OverlayMode.STRIP) {
                    stripTitleView?.text = when (st.activeTask) {
                        ActiveCaptureTask.CAPTURE_SCROLL ->
                            "● SCROLL: ${st.basket.scrollSamples.size} data masuk — geser daftar ke bawah"
                        ActiveCaptureTask.CAPTURE_DYNAMIC_10S ->
                            "⏱ ${st.dynamicSecondsElapsed}/10 dtk — ${st.dynamicGuidanceText}"
                        else -> st.lastStatusMessage
                    }
                }
            }
        }
    }

    private fun removeCurrentView() {
        currentView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        currentView = null
        stripTitleView = null
        bubbleBadgeView = null
    }

    private fun overlayLayoutParams(
        width: Int,
        height: Int,
        gravity: Int,
        x: Int = 0,
        y: Int = 0,
        focusable: Boolean = false
    ): WindowManager.LayoutParams {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val flags = if (focusable) {
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        return WindowManager.LayoutParams(width, height, type, flags, PixelFormat.TRANSLUCENT).apply {
            this.gravity = gravity
            this.x = x
            this.y = y
        }
    }

    /**
     * Mode 1: Gelembung Stetoskop Ringan yang dapat digeser.
     */
    private fun showBubble() {
        removeCurrentView()
        currentMode = OverlayMode.BUBBLE

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            val sizePx = dp(60)
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                colors = intArrayOf(Color.parseColor("#18B7A6"), Color.parseColor("#0B5E56"))
                setStroke(dp(2), Color.parseColor("#D5F8F3"))
            }
            elevation = dp(8).toFloat()
        }

        val icon = TextView(this).apply {
            text = "🩺"
            textSize = 20f
            gravity = Gravity.CENTER
        }
        val badge = TextView(this).apply {
            text = "EFI"
            textSize = 10f
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        bubbleBadgeView = badge
        container.addView(icon)
        container.addView(badge)

        val params = overlayLayoutParams(
            dp(60), dp(60),
            Gravity.TOP or Gravity.END,
            bubbleX, bubbleY
        )

        var downRawX = 0f
        var downRawY = 0f
        var initX = 0
        var initY = 0
        var moved = false

        container.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    initX = params.x
                    initY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downRawX - ev.rawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) moved = true
                    params.x = (initX + dx).coerceAtLeast(0)
                    params.y = (initY + dy).coerceAtLeast(0)
                    bubbleX = params.x
                    bubbleY = params.y
                    try { windowManager.updateViewLayout(container, params) } catch (_: Exception) {}
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        feedback.clickFeedback()
                        showPanel()
                    }
                    true
                }
                else -> false
            }
        }

        currentView = container
        try { windowManager.addView(container, params) } catch (_: Exception) {}
    }

    /**
     * Mode 2 (Layar 5 PRD): Panel Keranjang Bukti Ringan di atas Diagzone Pro 2.
     */
    private fun showPanel() {
        removeCurrentView()
        currentMode = OverlayMode.PANEL

        val st = ScreenCaptureBus.state.value
        val b = st.basket

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#EE161C22"))
                setStroke(dp(2), Color.parseColor("#27E0C7"))
            }
        }

        // Header
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "🩺 Keranjang Bukti • ${b.vehicle.brand} ${b.vehicle.model.ifBlank { "EFI" }}"
            setTextColor(Color.parseColor("#27E0C7"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnMin = makeSmallButton("—", "#2B333C", Color.WHITE) {
            feedback.clickFeedback()
            showBubble()
        }
        val btnClose = makeSmallButton("✕", "#6B2020", Color.WHITE) {
            stopSelf()
        }
        headerRow.addView(title)
        headerRow.addView(btnMin)
        headerRow.addView(btnClose)
        root.addView(headerRow)

        // Saran PID singkat (FR-23)
        val pidGuide = PidNormalizer.recommendedPidsFor(b.complaintCategory, b.dtcs)
            .joinToString(", ") { it.name }
        val guideTv = TextView(this).apply {
            text = "Saran centang Diagzone: $pidGuide"
            setTextColor(Color.parseColor("#B8D4D0"))
            textSize = 11f
            setPadding(0, dp(6), 0, dp(8))
        }
        root.addView(guideTv)

        // Status 4 Slot LED
        val dtcLabel = when {
            b.dtcs.isNotEmpty() -> "🟢 DTC: ${b.dtcs.joinToString { it.code }}"
            b.dtcChecked -> "🟢 DTC: 0 DTC (Nihil)"
            else -> "⚪ DTC: Belum ditangkap"
        }
        val ffLabel = if (b.freezeFrame.isNotEmpty()) "🟢 Freeze Frame: ${b.freezeFrame.size} data" else "⚪ Freeze Frame: Opsional"
        val scrollLabel = if (b.scrollSamples.isNotEmpty()) "🟢 Live Scroll: ${b.scrollSamples.size} parameter" else "⚪ Live Scroll: Belum"
        val dynLabel = if (b.dynamicSamples.isNotEmpty()) "🟢 Pantau Gerak: ${b.dynamicSamples.size} sampel" else "⚪ Pantau Gerak: Belum"

        val statusTv = TextView(this).apply {
            text = "$dtcLabel\n$ffLabel\n$scrollLabel\n$dynLabel"
            setTextColor(Color.parseColor("#ECEFF2"))
            textSize = 11.5f
            setPadding(dp(8), dp(6), dp(8), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#232A32"))
            }
        }
        root.addView(statusTv)

        // Tombol aksi 2 baris
        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        row1.addView(makeActionButton("Tangkap DTC", "#243746") {
            feedback.clickFeedback()
            ScreenCaptureBus.startTask(ActiveCaptureTask.CAPTURE_DTC)
            triggerSingleReadWithFallback()
            Handler(Looper.getMainLooper()).postDelayed({ showPanel() }, 600)
        })
        row1.addView(makeActionButton("0 DTC", "#2B3A30") {
            feedback.evidenceCapturedFeedback()
            ScreenCaptureBus.markZeroDtc()
            showPanel()
        })
        row1.addView(makeActionButton("Freeze Frame", "#243746") {
            feedback.clickFeedback()
            ScreenCaptureBus.startTask(ActiveCaptureTask.CAPTURE_FREEZE_FRAME)
            triggerSingleReadWithFallback()
            Handler(Looper.getMainLooper()).postDelayed({ showPanel() }, 600)
        })
        root.addView(row1)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(8))
        }
        row2.addView(makeActionButton("▶ Tangkap Scroll", "#0D7D72") {
            feedback.clickFeedback()
            startScrollCapture()
        })
        row2.addView(makeActionButton("⏱ Pantau Gerak 10s", "#9E6300") {
            feedback.clickFeedback()
            startDynamic10sCapture()
        })
        root.addView(row2)

        // Tombol Analisa Utama
        val btnAnalyze = Button(this).apply {
            text = "🔍 ANALISA KONDISI MESIN"
            setTextColor(Color.parseColor("#00201C"))
            typeface = Typeface.DEFAULT_BOLD
            textSize = 12.5f
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#27E0C7"))
            }
            setOnClickListener {
                feedback.evidenceCapturedFeedback()
                ScreenCaptureBus.requestAnalyzeFromOverlay()
                showBubble()
                val launch = Intent(this@FloatingOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra("OPEN_ANALYZE_NOW", true)
                }
                startActivity(launch)
            }
        }
        root.addView(btnAnalyze)

        val params = overlayLayoutParams(
            dp(320), WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            0, dp(16)
        )
        currentView = root
        try { windowManager.addView(root, params) } catch (_: Exception) {}
    }

    /**
     * Mode 3 (Layar 6 PRD): Strip Tipis di Paling Atas agar 90% layar Diagzone tetap terbuka penuh!
     */
    private fun showRecordingStrip(accentHex: String, initialText: String, onStop: () -> Unit) {
        removeCurrentView()
        currentMode = OverlayMode.STRIP

        val strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor(accentHex))
            }
        }

        val tv = TextView(this).apply {
            text = initialText
            setTextColor(Color.WHITE)
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        stripTitleView = tv

        val stopBtn = makeSmallButton("⏹ SELESAI", "#11161B", Color.WHITE) {
            onStop()
        }

        strip.addView(tv)
        strip.addView(stopBtn)

        val params = overlayLayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL,
            0, dp(6)
        )
        currentView = strip
        try { windowManager.addView(strip, params) } catch (_: Exception) {}
    }

    private fun startScrollCapture() {
        pollingJob?.cancel()
        ScreenCaptureBus.startTask(ActiveCaptureTask.CAPTURE_SCROLL)
        showRecordingStrip("#B82525", "● SCROLL: geser daftar Live Data ke bawah...") {
            pollingJob?.cancel()
            ScreenCaptureBus.startTask(ActiveCaptureTask.IDLE)
            feedback.evidenceCapturedFeedback()
            showPanel()
        }
        pollingJob = serviceScope.launch {
            while (isActive) {
                triggerSingleReadWithFallback()
                delay(650L)
            }
        }
    }

    private fun startDynamic10sCapture() {
        pollingJob?.cancel()
        ScreenCaptureBus.startTask(ActiveCaptureTask.CAPTURE_DYNAMIC_10S)
        showRecordingStrip("#B86B00", "⏱ 0/10 dtk — Tahan IDLE terlebih dahulu...") {
            pollingJob?.cancel()
            ScreenCaptureBus.startTask(ActiveCaptureTask.IDLE)
            feedback.evidenceCapturedFeedback()
            showPanel()
        }

        pollingJob = serviceScope.launch {
            val startMs = System.currentTimeMillis()
            while (isActive) {
                val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                val guidance = when {
                    elapsedSec < 4 -> "Tahan IDLE..."
                    elapsedSec < 9 -> "TAHAN GAS DI ±2500 RPM!"
                    else -> "Lepas gas perlahan..."
                }
                ScreenCaptureBus.updateDynamicProgress(elapsedSec.coerceAtMost(10), guidance)
                triggerSingleReadWithFallback()
                if (elapsedSec >= 10) {
                    ScreenCaptureBus.startTask(ActiveCaptureTask.IDLE)
                    feedback.evidenceCapturedFeedback()
                    showPanel()
                    break
                }
                delay(700L)
            }
        }
    }

    /**
     * Memanggil Rencana A (Accessibility) terlebih dahulu; jika tidak menghasilkan node teks dan
     * Rencana B (OCR MediaProjection) telah siap, otomatis menjalankan OCR cadangan.
     */
    private fun triggerSingleReadWithFallback() {
        val okA = DiagzoneAccessibilityService.triggerImmediateScan()
        if (!okA && ocrFallback?.isReady == true) {
            ocrFallback?.captureAndRecognize()
        }
    }

    private fun makeActionButton(label: String, bgHex: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor(bgHex))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), 0)
            }
            setOnClickListener { onClick() }
        }

    private fun makeSmallButton(label: String, bgHex: String, textCol: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            setTextColor(textCol)
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(10), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.parseColor(bgHex))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(6) }
            setOnClickListener { onClick() }
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Tombol Melayang Asisten Smart Scanning",
                NotificationManager.IMPORTANCE_LOW
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, FloatingOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_stethoscope)
            .setContentTitle("Asisten Smart Scanning Aktif")
            .setContentText("Gelembung stetoskop siap mendampingi Diagzone Pro 2")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Tutup Overlay", stopIntent)
            .build()
    }
}
