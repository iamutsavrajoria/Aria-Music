package com.aria.music.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The "Reduce effects" switch: turns off blur glass, light tilt and press springs together. */
object ReduceEffects {
  var enabled by mutableStateOf(false)
}
