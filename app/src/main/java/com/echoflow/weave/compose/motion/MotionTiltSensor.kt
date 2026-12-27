package com.echoflow.weave.compose.motion

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.echoflow.weave.core.motion.Vec2

/**
 * Pure helper mapping raw Android sensor gravity `(ax, ay)` (in m/s^2) and display rotation
 * into normalized 2D Canvas screen-space gravity direction `(gx, gy)` in `[-1.5, 1.5]`.
 *
 * In Android sensor coordinates (natural portrait):
 * - `+X` points right, so tilting the phone right produces negative `ax`; screen gravity is `-ax`.
 * - `+Y` points up, so upright phone has `ay ≈ +9.81`; screen `+Y` is downward, so screen gravity is `+ay`.
 */
object MotionTiltMapper {
    private const val EARTH_G = 9.81

    fun mapToScreenGravity(ax: Float, ay: Float, rotation: Int): Vec2 {
        val (sx, sy) = when (rotation) {
            Surface.ROTATION_90 -> -ay to -ax
            Surface.ROTATION_180 -> ax to -ay
            Surface.ROTATION_270 -> ay to ax
            else -> -ax to ay
        }
        return Vec2(
            (sx / EARTH_G).coerceIn(-1.5, 1.5),
            (sy / EARTH_G).coerceIn(-1.5, 1.5),
        )
    }
}

/**
 * Lifecycle- and visibility-aware hardware tilt sensor hook for `Canvas(tilt: true)` physics scenes.
 * Uses `Sensor.TYPE_GRAVITY` (falling back to low-pass-filtered `Sensor.TYPE_ACCELEROMETER`),
 * registers ONLY while `enabled && active` and lifecycle is `RESUMED`, and unregisters cleanly
 * when paused, off-screen, or disposed.
 */
@Composable
fun BindMotionTiltSensor(
    enabled: Boolean,
    active: Boolean,
    onGravityChanged: (Vec2) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnGravityChanged by rememberUpdatedState(onGravityChanged)

    DisposableEffect(context, lifecycleOwner, enabled, active) {
        if (!enabled || !active) {
            latestOnGravityChanged(Vec2(0.0, 1.0))
            return@DisposableEffect onDispose {}
        }

        val mgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            ?: return@DisposableEffect onDispose {}
        val gravitySensor = mgr.getDefaultSensor(Sensor.TYPE_GRAVITY)
        val sensor = gravitySensor ?: mgr.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            ?: return@DisposableEffect onDispose {}
        val isRawAccel = gravitySensor == null

        var filtX = 0f
        var filtY = 9.81f
        var registered = false

        fun displayRotation(): Int = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: Surface.ROTATION_0
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.defaultDisplay?.rotation
                    ?: Surface.ROTATION_0
            }
        }.getOrDefault(Surface.ROTATION_0)

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size < 2) return
                val rawX = event.values[0]
                val rawY = event.values[1]
                if (isRawAccel) {
                    // Low-pass filter isolates gravity vector from hand jitter
                    val alpha = 0.82f
                    filtX = alpha * filtX + (1f - alpha) * rawX
                    filtY = alpha * filtY + (1f - alpha) * rawY
                } else {
                    filtX = rawX
                    filtY = rawY
                }
                latestOnGravityChanged(MotionTiltMapper.mapToScreenGravity(filtX, filtY, displayRotation()))
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        fun register() {
            if (!registered) {
                mgr.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                registered = true
            }
        }

        fun unregister() {
            if (registered) {
                mgr.unregisterListener(listener)
                registered = false
            }
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> register()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            register()
        }

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }
}
