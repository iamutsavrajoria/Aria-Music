package com.aria.music.ui.component

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp

/**
 * Makes an "on" toggle (shuffle, repeat, and similar) unmistakable on any background: fine diagonal
 * stripes, a solid ring and a small dot under the icon. Off toggles are left exactly as they are.
 */
fun Modifier.activeToggleStyle(
  active: Boolean,
  color: Color,
  shape: Shape = RoundedCornerShape(percent = 50),
): Modifier =
  if (!active) this
  else
    this.drawWithContent {
      drawContent()
      val outline = shape.createOutline(size, layoutDirection, this)
      val path = Path().apply { addOutline(outline) }
      clipPath(path) {
        val step = 7.dp.toPx()
        var x = -size.height
        while (x < size.width) {
          drawLine(
            color = color.copy(alpha = 0.22f),
            start = Offset(x, size.height),
            end = Offset(x + size.height, 0f),
            strokeWidth = 1.6.dp.toPx(),
          )
          x += step
        }
      }
      drawPath(path, color.copy(alpha = 0.9f), style = Stroke(width = 1.6.dp.toPx()))
      drawCircle(
        color = color,
        radius = 2.dp.toPx(),
        center = Offset(size.width / 2f, size.height - 6.dp.toPx()),
      )
    }
