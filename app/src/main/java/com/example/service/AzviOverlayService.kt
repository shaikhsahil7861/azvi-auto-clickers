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
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.domain.PROMPT_TIMEOUT_MS
import com.example.domain.ParsedRideOffer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground overlay service: floating quick-action bubble + the heads-up
 * driver-confirm prompt.
 *
 * When a rule-matching offer is detected in a ride app, the confirm prompt
 * appears instantly ON TOP of that app (huge one-thumb Confirm button,
 * fare/distance readable at a glance) with a strong sound + vibration
 * alert, waking the screen if needed. The prompt stays until the driver
 * taps Confirm or Skip, or the offer expires. Nothing is ever accepted
 * without the driver's own Confirm tap.
 */
class AzviOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var bubbleContainer: LinearLayout? = null
    private var statusBadge: TextView? = null
    private var actionsRow: LinearLayout? = null
    private var expanded = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private var promptContainer: LinearLayout? = null
    private var promptOfferId: String? = null
    private lateinit var alerter: RideAlertAlerter
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val fadeRunnable = Runnable {
        val targetAlpha = (RideControlCoordinator.widgetIdleAlphaPercent.value / 100f).coerceIn(0.15f, 1.0f)
        bubbleContainer?.animate()?.alpha(targetAlpha)?.setDuration(300)?.start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        alerter = RideAlertAlerter(this)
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
        windowManager = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        RideControlCoordinator.updateOverlayRunning(true)
        observeCoordinator()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        refreshStatusLabel()
        scheduleIdleFade()
        return START_STICKY
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        alerter.stop()
        hidePrompt()
        detachBubble()
        serviceScope.cancel()
        RideControlCoordinator.updateOverlayRunning(false)
        super.onDestroy()
    }

    // ------------------------------------------------------------------
    // Coordinator observation: bubble visibility + confirm prompt
    // ------------------------------------------------------------------

    private fun observeCoordinator() {
        serviceScope.launch {
            RideControlCoordinator.bubbleVisible.collect { visible ->
                if (visible) attachFloatingBubble() else detachBubble()
            }
        }
        serviceScope.launch {
            RideControlCoordinator.monitoringRunning.collect {
                refreshStatusLabel()
            }
        }
        serviceScope.launch {
            RideControlCoordinator.pendingConfirmationOffer.collect { offer ->
                if (offer == null) {
                    hidePrompt()
                    alerter.stop()
                } else if (offer.offerId != promptOfferId) {
                    showPrompt(offer)
                    alerter.start(serviceScope)
                    schedulePromptTimeout(offer.offerId)
                }
            }
        }
    }

    private fun schedulePromptTimeout(offerId: String) {
        mainHandler.postDelayed(
            {
                val pending = RideControlCoordinator.pendingConfirmationOffer.value
                if (pending != null && pending.offerId == offerId) {
                    // Offer never resolved: expire quietly, nothing recorded.
                    RideControlCoordinator.expirePendingOffer()
                }
            },
            PROMPT_TIMEOUT_MS
        )
    }

    // ------------------------------------------------------------------
    // Heads-up confirm prompt (over the ride app)
    // ------------------------------------------------------------------

    private fun showPrompt(offer: ParsedRideOffer) {
        hidePrompt()
        promptOfferId = offer.offerId
        if (!Settings.canDrawOverlays(this)) {
            // No overlay permission: alert still sounds; the in-app dialog
            // is the fallback prompt when Azvi is in the foreground.
            RideControlCoordinator.updateOverlayPromptShowing(false)
            return
        }
        val wm = windowManager ?: return
        val strings = RideControlCoordinator.currentStrings

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(18))
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(
                    dp(24).toFloat(), dp(24).toFloat(),
                    dp(24).toFloat(), dp(24).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setColor(Color.parseColor("#F70C152E"))
                setStroke(dp(2), Color.parseColor("#00D4FF"))
            }
        }

        container.addView(TextView(this).apply {
            text = "${strings.confirmRidePromptTitle} · ${offer.platform.displayName} ${offer.rideType}"
            setTextColor(Color.parseColor("#00D4FF"))
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
        })

        // Fare row: huge effective fare, ₹/km + trip distance beside it.
        val fareRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        val fareColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        fareColumn.addView(TextView(this).apply {
            text = "₹${offer.effectiveFareRupees.toInt()}"
            setTextColor(Color.parseColor("#10E8A0"))
            textSize = 46f
            setTypeface(typeface, Typeface.BOLD)
        })
        if (offer.addOnFareRupees > 0.0) {
            fareColumn.addView(TextView(this).apply {
                text = "₹${offer.baseFareRupees.toInt()} + ₹${offer.addOnFareRupees.toInt()} add-on"
                setTextColor(Color.parseColor("#9CB0D9"))
                textSize = 15f
            })
        }
        fareRow.addView(fareColumn)
        val rateColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
        }
        rateColumn.addView(TextView(this).apply {
            text = "₹${offer.rsPerKm}/km"
            setTextColor(Color.parseColor("#F2F6FF"))
            textSize = 24f
            setTypeface(typeface, Typeface.BOLD)
        })
        rateColumn.addView(TextView(this).apply {
            text = "₹${offer.rsPerHour.toInt()}/hr"
            setTextColor(Color.parseColor("#9CB0D9"))
            textSize = 15f
        })
        fareRow.addView(rateColumn)
        container.addView(fareRow)

        // Distance row: pickup + trip, readable at a glance.
        container.addView(TextView(this).apply {
            text = "Pickup ${offer.pickupKm} km   ·   Trip ${offer.tripKm} km" +
                if (offer.estimatedMinutes > 0) "   ·   ${offer.estimatedMinutes} min" else ""
            setTextColor(Color.parseColor("#F2F6FF"))
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(8), 0, 0)
        })

        if (offer.pickupArea.isNotBlank() || offer.dropArea.isNotBlank()) {
            container.addView(TextView(this).apply {
                text = buildString {
                    if (offer.pickupArea.isNotBlank()) append("From: ${offer.pickupArea}")
                    if (offer.pickupArea.isNotBlank() && offer.dropArea.isNotBlank()) append("\n")
                    if (offer.dropArea.isNotBlank()) append("Drop: ${offer.dropArea}")
                }
                setTextColor(Color.parseColor("#9CB0D9"))
                textSize = 15f
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(4), 0, 0)
            })
        }

        // HUGE one-thumb Confirm — the only way a ride gets accepted.
        val confirmButton = TextView(this).apply {
            text = strings.confirmRideButton
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#04241A"))
            textSize = 27f
            setTypeface(typeface, Typeface.BOLD)
            background = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#10E8A0"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(104)
            ).apply { setMargins(0, dp(16), 0, 0) }
            setOnClickListener {
                // Remove the prompt FIRST so the Accept tap lands in the
                // ride app, then confirm — one tap, no extra steps.
                hidePrompt()
                alerter.stop()
                RideControlCoordinator.confirmPendingOffer()
            }
        }
        container.addView(confirmButton)

        val skipButton = TextView(this).apply {
            text = strings.skipRideButton
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#F2F6FF"))
            textSize = 18f
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.parseColor("#1A2B56"))
                setStroke(dp(1), Color.parseColor("#243A6E"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)
            ).apply { setMargins(0, dp(10), 0, 0) }
            setOnClickListener {
                hidePrompt()
                alerter.stop()
                RideControlCoordinator.dismissPendingOffer()
            }
        }
        container.addView(skipButton)

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM
        }

        promptContainer = container
        val attached = runCatching { wm.addView(container, params) }.isSuccess
        RideControlCoordinator.updateOverlayPromptShowing(attached)
        if (!attached) {
            promptContainer = null
        }
    }

    private fun hidePrompt() {
        promptContainer?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        promptContainer = null
        promptOfferId = null
        RideControlCoordinator.updateOverlayPromptShowing(false)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------------
    // Floating quick-action bubble
    // ------------------------------------------------------------------

    private fun attachFloatingBubble() {
        if (bubbleContainer != null) return
        if (!Settings.canDrawOverlays(this)) return
        val wm = windowManager ?: return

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

    private fun detachBubble() {
        bubbleContainer?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        bubbleContainer = null
        statusBadge = null
        actionsRow = null
        expanded = false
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
