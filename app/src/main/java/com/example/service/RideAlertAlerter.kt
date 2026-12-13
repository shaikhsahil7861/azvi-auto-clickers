package com.example.service

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import com.example.domain.PROMPT_ALERT_REPEAT_MS
import com.example.domain.PROMPT_TIMEOUT_MS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Strong sound + vibration alert while the driver-confirm prompt is up.
 * Starts the moment a matching offer prompts, repeats until the driver
 * taps Confirm / Skip or the prompt expires, and holds a short wake lock
 * so the alert is not missed with the screen off. Alerting only — this
 * never accepts anything; the driver still taps Confirm personally.
 */
class RideAlertAlerter(private val context: Context) {

    private var alertJob: Job? = null
    private var toneGenerator: ToneGenerator? = null
    private var wakeLock: PowerManager.WakeLock? = null

    fun start(scope: CoroutineScope) {
        stop()
        acquireWakeLock()
        alertJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                alertOnce()
                delay(PROMPT_ALERT_REPEAT_MS)
            }
        }
    }

    fun stop() {
        alertJob?.cancel()
        alertJob = null
        runCatching { toneGenerator?.release() }
        toneGenerator = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }

    private fun alertOnce() {
        vibrate()
        beep()
    }

    private fun vibrate() {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE)
                    as? VibratorManager
                manager?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return
            // Three strong pulses — unmissable in a pocket or on a bike mount.
            val timings = longArrayOf(0L, 350L, 120L, 350L, 120L, 500L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createWaveform(timings, -1)
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, -1)
            }
        }.onFailure { Log.w(TAG, "vibrate failed", it) }
    }

    private fun beep() {
        runCatching {
            if (toneGenerator == null) {
                // Alarm stream: loud even when the phone is on silent/vibrate,
                // so a matching ride is never missed.
                toneGenerator = ToneGenerator(AudioManager.STREAM_ALARM, 100)
            }
            toneGenerator?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 700)
        }.onFailure { Log.w(TAG, "beep failed", it) }
    }

    private fun acquireWakeLock() {
        runCatching {
            val powerManager = context.getSystemService(Context.POWER_SERVICE)
                as? PowerManager ?: return
            wakeLock = powerManager.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Azvi:rideAlert"
            ).apply {
                setReferenceCounted(false)
                acquire(PROMPT_TIMEOUT_MS + 5_000L)
            }
        }.onFailure { Log.w(TAG, "wake lock failed", it) }
    }

    private companion object {
        const val TAG = "AzviRideAlert"
    }
}
