package com.aria.music.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SwitchColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * Aria's own on/off switch: a plain pill with a round thumb that slides, filled with the theme
 * colour when on. It accepts the same arguments as the Material switch so it can replace it.
 */
@Composable
fun AriaSwitch(
  checked: Boolean,
  onCheckedChange: ((Boolean) -> Unit)?,
  modifier: Modifier = Modifier,
  thumbContent: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
  colors: SwitchColors? = null,
) {
  val track by
    animateColorAsState(
      if (checked) MaterialTheme.colorScheme.primary
      else MaterialTheme.colorScheme.surfaceContainerHighest,
      tween(180),
      label = "track",
    )
  val thumb by
    animateColorAsState(
      if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.outline,
      tween(180),
      label = "thumb",
    )
  val offset by
    animateDpAsState(
      if (checked) 22.dp else 0.dp,
      androidx.compose.animation.core.spring(dampingRatio = 0.6f, stiffness = 500f),
      label = "offset",
    )
  val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
  Box(
    modifier =
      modifier
        .alpha(if (enabled) 1f else 0.4f)
        .size(width = 52.dp, height = 30.dp)
        .clip(CircleShape)
        .background(track)
        .then(
          if (onCheckedChange != null)
            Modifier.toggleable(
              value = checked,
              enabled = enabled,
              role = Role.Switch,
              onValueChange = { v ->
                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                onCheckedChange(v)
              },
            )
          else Modifier,
        )
        .padding(4.dp),
    contentAlignment = Alignment.CenterStart,
  ) {
    Box(Modifier.offset(x = offset).size(22.dp).clip(CircleShape).background(thumb))
  }
}

/** Aria's slider: round thumb on a thin track, theme coloured. Same arguments as the basics of Slider. */
@Composable
fun AriaSlider(
  value: Float,
  onValueChange: (Float) -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
  steps: Int = 0,
  onValueChangeFinished: (() -> Unit)? = null,
) {
  Slider(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    enabled = enabled,
    valueRange = valueRange,
    steps = steps,
    onValueChangeFinished = onValueChangeFinished,
    colors =
      SliderDefaults.colors(
        activeTrackColor = MaterialTheme.colorScheme.primary,
        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        thumbColor = MaterialTheme.colorScheme.primary,
      ),
    thumb = {
      Box(
        Modifier.size(22.dp)
          .shadow(3.dp, CircleShape)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.onSurface),
      )
    },
  )
}
