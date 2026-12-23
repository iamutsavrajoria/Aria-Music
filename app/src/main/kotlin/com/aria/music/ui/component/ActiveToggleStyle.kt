package com.aria.music.ui.component

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.unit.dp

/**
 * Makes an "on" toggle (shuffle, repeat, and similar) unmistakable on any background, the "neon
 * bar" look: a soft glow behind the icon, a thin lit ring and a glowing bar underneath. Off toggles
 * are left exactly as they are.
 */
fun Modifier.activeToggleStyle(
  active: Boolean,
  color: Color,
  shape: Shape = RoundedCornerShape(percent = 50),
): Modifier =
  if (!active) this
  else
    this.drawWithContent {
      val outline = shape.createOutline(size, layoutDirection, this)
      // Glow behind the icon.
      drawCircle(
        brush =
          Brush.radialGradient(
            listOf(color.copy(alpha = 0.38f), color.copy(alpha = 0.10f), Color.Transparent),
            center = center,
            radius = size.minDimension * 0.62f,
          ),
        radius = size.minDimension * 0.62f,
        center = center,
      )
      drawContent()
      // Lit ring.
      val ringColor = color.copy(alpha = 0.65f)
      val ringStroke = Stroke(width = 1.3.dp.toPx())
      when (outline) {
        is Outline.Rounded ->
          drawRoundRect(
            ringColor,
            topLeft = Offset(outline.roundRect.left, outline.roundRect.top),
            size = Size(outline.roundRect.width, outline.roundRect.height),
            cornerRadius = CornerRadius(outline.roundRect.topLeftCornerRadius.x),
            style = ringStroke,
          )
        is Outline.Generic -> drawPath(outline.path, ringColor, style = ringStroke)
        is Outline.Rectangle -> drawRect(ringColor, style = ringStroke)
      }
      // Glowing bar: a few wider, fainter bars under the sharp one fake the blur.
      val barW = 18.dp.toPx()
      val barH = 3.dp.toPx()
      val cx = size.width / 2f
      val y = size.height - 8.dp.toPx()
      for (i in 3 downTo 1) {
        val grow = i * 2.dp.toPx()
        drawRoundRect(
          color = color.copy(alpha = 0.12f),
          topLeft = Offset(cx - barW / 2f - grow, y - grow),
          size = Size(barW + grow * 2f, barH + grow * 2f),
          cornerRadius = CornerRadius((barH + grow * 2f) / 2f),
        )
      }
      drawRoundRect(
        color = color,
        topLeft = Offset(cx - barW / 2f, y),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barH / 2f),
      )
    }
