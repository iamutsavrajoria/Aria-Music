package com.aria.music.ui.component

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.atan2

/**
 * Tilt of the phone, turned into the angle of the light on the glass edge. Real glass catches the
 * light at a different spot when you turn it; this does the same: the bright rim slides around the
 * edge as the phone is tilted. Read [angle] from a draw or layout lambda only, so a change redraws
 * instead of recomposing.
 */
object GlassTilt {
  const val BASE_ANGLE = 45f
  private val state = mutableFloatStateOf(BASE_ANGLE)
  val angle: Float
    get() = state.floatValue

  internal fun set(value: Float) {
    state.floatValue = value
  }
}

/** Listens to the gravity sensor while the app is in the foreground and [enabled]. */
@Composable
fun GlassTiltEffect(enabled: Boolean) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(enabled, lifecycleOwner) {
    val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    val sensor =
      sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    if (!enabled || sm == null || sensor == null) {
      GlassTilt.set(GlassTilt.BASE_ANGLE)
      return@DisposableEffect onDispose {}
    }
    var smoothed = GlassTilt.BASE_ANGLE
    val listener =
      object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
          // Roll: how far the phone leans left or right.
          val roll = Math.toDegrees(atan2(e.values[0].toDouble(), e.values[1].toDouble())).toFloat()
          val target = (GlassTilt.BASE_ANGLE + roll * 1.4f).coerceIn(-45f, 135f)
          smoothed += (target - smoothed) * 0.12f
          // Skip tiny changes so the glass is not redrawn for sensor noise.
          if (abs(smoothed - GlassTilt.angle) > 0.4f) GlassTilt.set(smoothed)
        }

        override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
      }
    fun start() {
      sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
    }
    fun stop() {
      sm.unregisterListener(listener)
    }
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START -> start()
        Lifecycle.Event.ON_STOP -> stop()
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) start()
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      stop()
    }
  }
}
