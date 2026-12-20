package com.aria.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aria.music.R
import com.aria.music.ui.component.glassCard
import com.aria.music.ui.component.glassCardContentColor
import com.aria.music.ui.component.glassIfOn
import com.aria.music.ui.component.glassPrimaryButtonColors
import com.aria.music.ui.component.useGlassSurfaces

/** First-launch welcome: a single page, themed, with glass surfaces when glass is on. */
@Composable
fun WelcomeDialog(
  onDismissRequest: () -> Unit,
  onConnectYouTube: () -> Unit = onDismissRequest,
  onConnectSpotify: () -> Unit = onDismissRequest,
) {
  Dialog(
    onDismissRequest = onDismissRequest,
    properties =
      DialogProperties(
        usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false,
        dismissOnBackPress = true,
        dismissOnClickOutside = false,
      ),
  ) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
        WelcomePageOne(onConnectYouTube, onConnectSpotify, onDismissRequest)
      }
    }
  }
}

@Composable
private fun AriaMark() {
  // The app's own logo, the same artwork as the default launcher icon.
  androidx.compose.foundation.Image(
    painter = painterResource(R.drawable.icon),
    contentDescription = "Aria",
    modifier = Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)),
  )
}

@Composable
private fun FeatureRow(icon: Int, title: String, subtitle: String) {
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(
      modifier =
        Modifier.size(46.dp)
          .glassCard(RoundedCornerShape(14.dp), MaterialTheme.colorScheme.surfaceContainerHigh),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = glassCardContentColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier.size(22.dp),
      )
    }
    Column {
      Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      Text(
        subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun WelcomePageOne(onYouTube: () -> Unit, onSpotify: () -> Unit, onSkip: () -> Unit) {
  val glass = useGlassSurfaces()
  val pill = RoundedCornerShape(percent = 50)
  Column(
    modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    AriaMark()
    Spacer(Modifier.height(20.dp))
    Text("Welcome to Aria", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Text(
      "Free, open source music. Sign in to bring your YouTube Music and Spotify library, or just start listening.",
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
    Spacer(Modifier.height(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
      FeatureRow(R.drawable.check, "No ads, sign-in is optional", "Everything plays without an account")
      FeatureRow(R.drawable.lyrics, "Synced lyrics and translation", "From six lyrics sources")
      FeatureRow(R.drawable.ic_widget_phone_device, "Your library stays on this phone", "Back it up any time")
    }
    Spacer(Modifier.height(26.dp))
    Button(
      onClick = onYouTube,
      shape = pill,
      colors = glassPrimaryButtonColors(),
      modifier = Modifier.fillMaxWidth().height(52.dp).glassIfOn(pill),
    ) {
      Icon(painterResource(R.drawable.play), null, modifier = Modifier.size(20.dp))
      Spacer(Modifier.width(10.dp))
      Text("Connect YouTube Music", fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(10.dp))
    OutlinedButton(
      onClick = onSpotify,
      shape = pill,
      colors =
        ButtonDefaults.outlinedButtonColors(
          contentColor = if (glass) glassCardContentColor() else MaterialTheme.colorScheme.onSurface
        ),
      modifier = Modifier.fillMaxWidth().height(52.dp).glassIfOn(pill),
    ) {
      Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF1DB954)))
      Spacer(Modifier.width(10.dp))
      Text("Connect Spotify", fontWeight = FontWeight.SemiBold)
    }
    TextButton(onClick = onSkip) {
      Text("Continue without signing in", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(4.dp))
    Text(
      "YouTube Music uses your Google account. You sign in on Google's own page, so Aria never sees your password.",
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
      textAlign = TextAlign.Center,
    )
  }
}
