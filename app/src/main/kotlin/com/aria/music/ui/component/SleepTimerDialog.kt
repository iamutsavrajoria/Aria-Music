package com.aria.music.ui.component

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.aria.music.R

private const val SLEEP_MIN = 5
private const val SLEEP_MAX = 120
private const val SLEEP_STEP = 5

private fun sleepLabel(minutes: Int): String =
  when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
  }

/**
 * Sleep timer: a slider from 5 minutes to 2 hours in 5-minute steps, quick presets, and "end of
 * this song". [onStart] gets the minutes, or -1 for "end of this song". Liquid glass where the
 * device supports it, the frosted look otherwise.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SleepTimerDialog(
  onDismiss: () -> Unit,
  onStart: (minutes: Int) -> Unit,
) {
  val scope = rememberCoroutineScope()
  val haptics = LocalHapticFeedback.current
  val minutesAnim = remember { Animatable(30f) }
  val minutes = minutesAnim.value
  val chosen = ((minutes / SLEEP_STEP).toInt() * SLEEP_STEP + if (minutes % SLEEP_STEP >= SLEEP_STEP / 2f) SLEEP_STEP else 0)
    .coerceIn(SLEEP_MIN, SLEEP_MAX)
  var lastChosen by remember { mutableFloatStateOf(30f) }
  var shown by remember { mutableStateOf(false) }
  LaunchedEffect(Unit) { shown = true }
  val enter by animateFloatAsState(
    if (shown) 1f else 0f,
    spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessLow),
    label = "sleepEnter",
  )
  val bob by rememberInfiniteTransition(label = "sleepBob").animateFloat(
    initialValue = -3f,
    targetValue = 3f,
    animationSpec = infiniteRepeatable(tween(1800), RepeatMode.Reverse),
    label = "bob",
  )
  LaunchedEffect(chosen) {
    if (chosen.toFloat() != lastChosen) {
      lastChosen = chosen.toFloat()
      haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }
  }
  fun Modifier.stagger(i: Int): Modifier = graphicsLayer {
    val t = ((enter - i * 0.07f) / (1f - i * 0.07f)).coerceIn(0f, 1f)
    alpha = t
    translationY = (1f - t) * 28.dp.toPx()
  }
  val glass = useGlassSurfaces()
  val shape = RoundedCornerShape(32.dp)
  val pill = RoundedCornerShape(percent = 50)
  val presets = listOf(15, 30, 45, 60, 90, 120)

  Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = true)) {
    if (glass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      val window = (LocalView.current.parent as? DialogWindowProvider)?.window
      SideEffect {
        if (window != null) {
          window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
          val params = window.attributes
          params.blurBehindRadius = 40
          window.attributes = params
        }
      }
    }
    val contentColor = if (glass) glassCardContentColor() else MaterialTheme.colorScheme.onSurface
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .then(
            if (glass) Modifier.background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f), shape)
            else Modifier
          )
          .glassCard(shape, tint = MaterialTheme.colorScheme.surfaceContainerHigh.takeIf { !glass })
          .padding(horizontal = 22.dp, vertical = 24.dp)
          .graphicsLayer {
            val sc = 0.86f + 0.14f * enter
            scaleX = sc
            scaleY = sc
            alpha = enter.coerceIn(0f, 1f)
          },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      CompositionLocalProvider(LocalContentColor provides contentColor) {
        Icon(
          painter = painterResource(R.drawable.bedtime),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(32.dp).stagger(0).graphicsLayer { translationY = bob.dp.toPx() },
        )
        Text("Sleep timer", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.stagger(1))
        AnimatedContent(
          targetState = chosen,
          transitionSpec = {
            val up = targetState > initialState
            (slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { if (up) it / 2 else -it / 2 } +
                fadeIn(tween(160))) togetherWith
              (slideOutVertically(spring(stiffness = Spring.StiffnessMediumLow)) { if (up) -it / 2 else it / 2 } +
                fadeOut(tween(120)))
          },
          modifier = Modifier.stagger(2),
          label = "sleepValue",
        ) { value ->
          Text(
            sleepLabel(value),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
          )
        }
        Slider(
          value = minutes,
          onValueChange = { v -> scope.launch { minutesAnim.snapTo(v) } },
          valueRange = SLEEP_MIN.toFloat()..SLEEP_MAX.toFloat(),
          steps = (SLEEP_MAX - SLEEP_MIN) / SLEEP_STEP - 1,
          modifier = Modifier.fillMaxWidth().stagger(3),
        )
        Row(modifier = Modifier.fillMaxWidth().stagger(3), horizontalArrangement = Arrangement.SpaceBetween) {
          Text("5 min", style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = 0.7f))
          Text("2 h", style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = 0.7f))
        }
        FlowRow(
          modifier = Modifier.fillMaxWidth().stagger(4),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          presets.forEach { m ->
            FilterChip(
              selected = chosen == m,
              onClick = {
                scope.launch {
                  minutesAnim.animateTo(m.toFloat(), spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium))
                }
              },
              label = { Text(sleepLabel(m), style = MaterialTheme.typography.labelLarge) },
            )
          }
        }
        Button(
          onClick = {
            onDismiss()
            onStart(chosen)
          },
          shape = pill,
          modifier = Modifier.fillMaxWidth().height(50.dp).stagger(5),
        ) {
          Text("Start ${sleepLabel(chosen)}", fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
          onClick = {
            onDismiss()
            onStart(-1)
          },
          shape = pill,
          modifier = Modifier.fillMaxWidth().height(46.dp).stagger(6),
        ) {
          Text("End of this song")
        }
        Spacer(Modifier.height(0.dp))
        androidx.compose.material3.TextButton(onClick = onDismiss) {
          Text(androidx.compose.ui.res.stringResource(android.R.string.cancel), color = contentColor.copy(alpha = 0.8f))
        }
      }
    }
  }
}
