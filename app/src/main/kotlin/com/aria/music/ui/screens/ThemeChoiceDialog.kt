package com.aria.music.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.aria.music.ui.component.glassCard

/** What a first-run theme choice sets. Everything stays editable in Settings → Look & feel. */
enum class ThemeChoice(val title: String, val description: String) {
  DYNAMIC_AMOLED(
    "Dynamic AMOLED",
    "Pure black, with colours that follow the cover of the song that's playing.",
  ),
  DARK("Dark", "Dark grey surfaces with your accent colour."),
  LIGHT("Light", "Bright surfaces with your accent colour."),
  SYSTEM("Follow system", "Switches between light and dark with your phone."),
}

@Composable
fun ThemeChoiceDialog(onChoose: (ThemeChoice) -> Unit) {
  Dialog(onDismissRequest = { onChoose(ThemeChoice.DYNAMIC_AMOLED) }) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .glassCard(RoundedCornerShape(32.dp), MaterialTheme.colorScheme.surfaceContainerHigh)
          .padding(horizontal = 18.dp, vertical = 22.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        "Pick a look",
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
      )
      Text(
        "You can change this any time in Settings.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
        textAlign = TextAlign.Center,
      )
      Spacer(Modifier.height(4.dp))
      ThemeChoice.entries.forEach { choice -> ThemeChoiceRow(choice, onChoose) }
    }
  }
}

@Composable
private fun ThemeChoiceRow(choice: ThemeChoice, onChoose: (ThemeChoice) -> Unit) {
  val recommended = choice == ThemeChoice.DYNAMIC_AMOLED
  val shape = RoundedCornerShape(20.dp)
  val primary = MaterialTheme.colorScheme.primary
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp),
    modifier =
      Modifier.fillMaxWidth()
        .clip(shape)
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
        .border(
          BorderStroke(
            if (recommended) 1.5.dp else 1.dp,
            if (recommended) primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
          ),
          shape,
        )
        .clickable { onChoose(choice) }
        .padding(12.dp),
  ) {
    ThemeSwatch(choice)
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text(choice.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (recommended) {
          Spacer(Modifier.width(8.dp))
          Text(
            "Recommended",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.clip(CircleShape).background(primary).padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }
      Text(
        choice.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** A tiny mock player so each option shows what it looks like before it's picked. */
@Composable
private fun ThemeSwatch(choice: ThemeChoice) {
  val accent = MaterialTheme.colorScheme.primary
  val shape = RoundedCornerShape(12.dp)
  val (bg, fg) =
    when (choice) {
      ThemeChoice.DYNAMIC_AMOLED -> Color.Black to Color.White
      ThemeChoice.DARK -> Color(0xFF1E1E22) to Color.White
      ThemeChoice.LIGHT -> Color(0xFFF6F3FA) to Color(0xFF1B1B1F)
      ThemeChoice.SYSTEM -> Color.Unspecified to Color.Unspecified
    }
  Box(Modifier.size(width = 52.dp, height = 64.dp).clip(shape)) {
    if (choice == ThemeChoice.SYSTEM) {
      Row(Modifier.matchParentSize()) {
        Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFFF6F3FA)))
        Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFF1E1E22)))
      }
    } else {
      Box(Modifier.matchParentSize().background(bg))
    }
    val ink = if (choice == ThemeChoice.SYSTEM) Color(0xFF8A8A93) else fg
    Column(
      Modifier.matchParentSize().padding(7.dp),
      verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
      Box(
        Modifier.fillMaxWidth()
          .height(26.dp)
          .clip(RoundedCornerShape(7.dp))
          .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.45f))))
      )
      Box(Modifier.fillMaxWidth(0.8f).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.8f)))
      Box(Modifier.fillMaxWidth(0.5f).height(4.dp).clip(CircleShape).background(ink.copy(alpha = 0.4f)))
    }
  }
}
