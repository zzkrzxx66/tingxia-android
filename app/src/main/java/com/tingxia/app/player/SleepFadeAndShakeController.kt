package com.tingxia.app.player

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Encapsulates sleep-timer fade-out curve math and accelerometer shake-to-extend detection.
 *
 * The sensor listener is only registered during the active wake/fade window (last 60s before
 * sleep pause or 15s grace window right after sleep pause) and unregistered immediately outside it.
 */
class SleepFadeAndShakeController(
    private val context: Context,
    private val onShakeDetected: () -> Unit,
) {
    private val detector = ShakeDetectorState()
    private var sensorManager: SensorManager? = null
    private var listening: Boolean = false

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val values = event?.values ?: return
            if (values.size < 3) return
            val triggered = detector.onAcceleration(
                ax = values[0],
                ay = values[1],
                az = values[2],
                nowMs = SystemClock.elapsedRealtime(),
            )
            if (triggered) {
                // Do not vibrate before the callback verifies shake-to-extend is enabled
                // and applies to the currently active playback scope.
                onShakeDetected()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    val isListening: Boolean get() = listening

    fun startListening() {
        if (listening) return
        val manager = sensorManager ?: runCatching {
            context.getSystemService(SensorManager::class.java)
        }.getOrNull()?.also { sensorManager = it } ?: return
        val accelerometer = runCatching {
            manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        }.getOrNull() ?: return
        detector.reset()
        val registered = runCatching {
            manager.registerListener(sensorListener, accelerometer, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
        listening = registered
    }

    fun stopListening() {
        if (!listening) return
        listening = false
        runCatching { sensorManager?.unregisterListener(sensorListener) }
        detector.reset()
    }

    fun release() {
        stopListening()
        sensorManager = null
    }

    @Suppress("DEPRECATION")
    fun triggerShakeFeedback() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(45L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                vibrator.vibrate(45L)
            }
        }
    }

    /**
     * Stateful debounce/consecutive-hit filter for shake detection (pure JVM, unit-testable).
     */
    class ShakeDetectorState(
        private val requiredHits: Int = REQUIRED_CONSECUTIVE_HITS,
        private val hitWindowMs: Long = HIT_WINDOW_MS,
        private val cooldownMs: Long = COOLDOWN_MS,
        private val minHitIntervalMs: Long = MIN_HIT_INTERVAL_MS,
    ) {
        private var consecutiveHits: Int = 0
        private var lastHitMs: Long = Long.MIN_VALUE
        private var lastTriggerMs: Long = Long.MIN_VALUE

        fun reset() {
            consecutiveHits = 0
            lastHitMs = Long.MIN_VALUE
        }

        fun onAcceleration(ax: Float, ay: Float, az: Float, nowMs: Long): Boolean {
            if (lastTriggerMs != Long.MIN_VALUE && nowMs - lastTriggerMs < cooldownMs) {
                return false
            }
            if (!isShakeAcceleration(ax, ay, az)) {
                if (lastHitMs != Long.MIN_VALUE && nowMs - lastHitMs > hitWindowMs) {
                    consecutiveHits = 0
                }
                return false
            }
            if (lastHitMs != Long.MIN_VALUE) {
                val delta = nowMs - lastHitMs
                if (delta < minHitIntervalMs) {
                    // Ignore back-to-back samples belonging to the same single impact/bump peak.
                    return false
                }
                if (delta <= hitWindowMs) {
                    consecutiveHits++
                } else {
                    consecutiveHits = 1
                }
            } else {
                consecutiveHits = 1
            }
            lastHitMs = nowMs
            if (consecutiveHits >= requiredHits) {
                consecutiveHits = 0
                lastTriggerMs = nowMs
                return true
            }
            return false
        }
    }

    companion object {
        const val DEFAULT_FADE_WINDOW_MS = 15_000L
        const val FADE_TICK_MS = 250L
        const val SHAKE_PRE_END_WINDOW_MS = 60_000L
        const val SHAKE_POST_PAUSE_GRACE_MS = 15_000L
        const val SHAKE_EXTEND_MS = 10 * 60_000L

        private const val GRAVITY_EARTH_MS2 = 9.80665f
        const val SHAKE_MAGNITUDE_THRESHOLD_MS2 = 16.5f
        const val SHAKE_NET_ACCELERATION_THRESHOLD_MS2 = 7.0f
        const val REQUIRED_CONSECUTIVE_HITS = 2
        const val MIN_HIT_INTERVAL_MS = 120L
        const val HIT_WINDOW_MS = 800L
        const val COOLDOWN_MS = 2_000L

        /**
         * Smooth quadratic ease-out fade curve over the last [fadeWindowMs] milliseconds.
         * Returns `1f` when `remainingMs >= fadeWindowMs`, `0f` when `remainingMs <= 0L`.
         */
        fun fadeVolume(
            remainingMs: Long,
            fadeWindowMs: Long = DEFAULT_FADE_WINDOW_MS,
        ): Float {
            if (fadeWindowMs <= 0L) return if (remainingMs <= 0L) 0f else 1f
            if (remainingMs <= 0L) return 0f
            if (remainingMs >= fadeWindowMs) return 1f
            val ratio = (remainingMs.toFloat() / fadeWindowMs.toFloat()).coerceIn(0f, 1f)
            return ratio * ratio
        }

        /**
         * Returns true when the 3-axis accelerometer reading indicates a deliberate shake
         * (magnitude > 16.5 m/s² or net gravity-removed acceleration > 7.0 m/s²).
         */
        fun isShakeAcceleration(ax: Float, ay: Float, az: Float): Boolean {
            if (!ax.isFinite() || !ay.isFinite() || !az.isFinite()) return false
            val magnitude = sqrt(ax * ax + ay * ay + az * az)
            val net = abs(magnitude - GRAVITY_EARTH_MS2)
            return magnitude > SHAKE_MAGNITUDE_THRESHOLD_MS2 || net > SHAKE_NET_ACCELERATION_THRESHOLD_MS2
        }
    }
}
