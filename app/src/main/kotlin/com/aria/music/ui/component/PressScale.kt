package com.aria.music.ui.component

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Springy press feedback: the content dips slightly while a finger is down and springs back on
 * release. It only watches touches (never consumes them), so clicks, long presses, swipes and
 * scrolling behave exactly as before.
 */
fun Modifier.pressScale(pressedScale: Float = 0.965f): Modifier = composed {
  var pressed by remember { mutableStateOf(false) }
  val scale by
    animateFloatAsState(
      targetValue = if (pressed && !com.aria.music.utils.ReduceEffects.enabled) pressedScale else 1f,
      animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
      label = "pressScale",
    )
  this.graphicsLayer {
      scaleX = scale
      scaleY = scale
    }
    .pointerInput(Unit) {
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        pressed = true
        waitForUpOrCancellation(PointerEventPass.Initial)
        pressed = false
      }
    }
}
