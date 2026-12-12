package com.example.service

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
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R

/**
 * Foreground floating quick-action bubble.
 * Shows SETUP / RUNNING / STOP status, supports idle fade alpha from Settings slider,
 * stays anchored away from ride-app bottom Accept areas, and never taps ride apps by itself.
 */
class AzviOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleContainer: LinearLayout? = null
    private var statusBadge: TextView? = null
    private var actionsRow: LinearLayout? = null
    private var expanded = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val fadeRunnable = Runnable {
        val targetAlpha = (RideControlCoordinator.widgetIdleAlphaPercent.value / 100f).coerceIn(0.15f, 1.0f)
        bubbleContainer?.animate()?.alpha(targetAlpha)?.setDuration(300)?.start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        RideControlCoordinator.updateOverlayRunning(true)
        if (Settings.canDrawOverlays(this)) {
            attachFloatingBubble()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        refreshStatusLabel()
        scheduleIdleFade()
        return START_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        bubbleContainer?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        bubbleContainer = null
        RideControlCoordinator.updateOverlayRunning(false)
        super.onDestroy()
    }

    private fun attachFloatingBubble() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        windowManager = wm

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 14, 20, 14)
            background = GradientDrawable().apply {
                cornerRadius = 40f
                setColor(Color.parseColor("#E60C152E"))
                setStroke(3, Color.parseColor("#00D4FF"))
            }
        }

        val badge = TextView(this).apply {
            text = "AZVI · ${RideControlCoordinator.currentBubbleStatus().label}"
            setTextColor(Color.parseColor("#F2F6FF"))
            textSize = 12f
        }
        statusBadge = badge
        container.addView(badge)

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, 10, 0, 0)
        }
        actionsRow = row

        val toggleBtn = createPillButton("Pause/Run") {
            val next = !RideControlCoordinator.monitoringRunning.value
            RideControlCoordinator.updateMonitoringRunning(next)
            RideControlCoordinator.onToggleMonitoringFromOverlay?.invoke(next)
            refreshStatusLabel()
        }
        val setupBtn = createPillButton("Setup") {
            RideControlCoordinator.onOpenSetupFromOverlay?.invoke()
            launchMainApp()
        }
        val stopBtn = createPillButton("Stop") {
            RideControlCoordinator.updateMonitoringRunning(false)
            RideControlCoordinator.onStopServiceFromOverlay?.invoke()
            stopSelf()
        }
        row.addView(toggleBtn)
        row.addView(setupBtn)
        row.addView(stopBtn)
        container.addView(row)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // Top-left safe placement so it never overlaps bottom Accept buttons in ride apps
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 180
        }

        container.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_DOWN) {
                container.animate().alpha(1.0f).setDuration(100).start()
                scheduleIdleFade()
            }
            false
        }

        container.setOnClickListener {
            container.alpha = 1.0f
            expanded = !expanded
            row.visibility = if (expanded) View.VISIBLE else View.GONE
            refreshStatusLabel()
            scheduleIdleFade()
        }

        bubbleContainer = container
        runCatching { wm.addView(container, params) }
        scheduleIdleFade()
    }

    private fun createPillButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#050B1E"))
            textSize = 11f
            setPadding(16, 8, 16, 8)
            background = GradientDrawable().apply {
                cornerRadius = 24f
                setColor(Color.parseColor("#00D4FF"))
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 0, 10, 0)
            }
            layoutParams = lp
            setOnClickListener {
                onClick()
                scheduleIdleFade()
            }
        }
    }

    private fun refreshStatusLabel() {
        statusBadge?.text = "AZVI · ${RideControlCoordinator.currentBubbleStatus().label}"
    }

    private fun scheduleIdleFade() {
        mainHandler.removeCallbacks(fadeRunnable)
        mainHandler.postDelayed(fadeRunnable, 3500L)
    }

    private fun launchMainApp() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Azvi Monitoring",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent status while confirmation-only ride monitoring is active."
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText("Confirmation-only monitoring active. Tap to manage rules.")
            .setSmallIcon(R.drawable.azvi_logo)
            .setOngoing(true)
            .setContentIntent(pending)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "azvi_monitoring_channel"
        const val NOTIFICATION_ID = 15501
    }
}
