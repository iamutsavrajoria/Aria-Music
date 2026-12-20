package com.aria.music.extras.component

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.aria.music.ui.component.glassIfOn
import com.aria.music.ui.component.useGlassSurfaces
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aria.music.R
import com.aria.music.extras.updater.ChangelogSection
import com.aria.music.ui.utils.parseMarkdownToSections
import com.aria.music.ui.utils.parseSimpleMarkdown
import com.aria.music.ui.utils.safeOpenUri
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

/**
 * Displays a dialog informing the user that a newer version of the application is available.
 *
 * @param version The latest version tag or display string.
 * @param changelog Pre-parsed structured changelog sections, if available.
 * @param description Raw release description or fallback Markdown text.
 * @param onDismiss Invoked when the user dismisses the dialog.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateAvailableDialog(
  version: String,
  changelog: List<ChangelogSection>,
  description: String?,
  onDismiss: () -> Unit,
  onDontShowAgain: () -> Unit = onDismiss,
) {
  val context = LocalContext.current
  val cardShape =
    AbsoluteSmoothCornerShape(
      cornerRadiusTL = 30.dp,
      cornerRadiusTR = 30.dp,
      cornerRadiusBL = 30.dp,
      cornerRadiusBR = 30.dp,
      smoothnessAsPercentTL = 60,
      smoothnessAsPercentTR = 60,
      smoothnessAsPercentBL = 60,
      smoothnessAsPercentBR = 60,
    )
  val blockShape = AbsoluteSmoothCornerShape(22.dp, 60)
  val actionShape = AbsoluteSmoothCornerShape(18.dp, 60)

  val glass = useGlassSurfaces()
  val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val primary = MaterialTheme.colorScheme.primary
  val pill = androidx.compose.foundation.shape.RoundedCornerShape(percent = 50)
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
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
    Column(
      modifier =
        Modifier.padding(horizontal = 20.dp)
          .fillMaxWidth()
          .clip(cardShape)
          .background(
            if (glass) {
              Brush.verticalGradient(
                listOf(
                  MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                  MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                )
              )
            } else {
              Brush.verticalGradient(
                listOf(
                  MaterialTheme.colorScheme.surfaceContainerHigh,
                  MaterialTheme.colorScheme.surfaceContainerHigh,
                )
              )
            }
          )
          .border(
            1.dp,
            Brush.verticalGradient(
              listOf(
                (if (dark) Color.White else Color.Black).copy(alpha = 0.35f),
                (if (dark) Color.White else Color.Black).copy(alpha = 0.06f),
              )
            ),
            cardShape,
          )
          .padding(horizontal = 20.dp, vertical = 22.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
          modifier =
            Modifier.size(52.dp)
              .clip(androidx.compose.foundation.shape.CircleShape)
              .background(Brush.linearGradient(listOf(primary, primary.copy(alpha = 0.55f)))),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            painter = painterResource(R.drawable.update),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(26.dp),
          )
        }
        Column {
          Text(
            text = stringResource(R.string.update_available_title),
            style = MaterialTheme.typography.labelLarge,
            color = primary,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = version,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
          )
        }
      }
      run {

        if (changelog.isNotEmpty() || !description.isNullOrEmpty()) {
          Surface(
            modifier = Modifier.weight(1f, fill = false),
            shape = blockShape,
            color = (if (dark) Color.White else Color.Black).copy(alpha = if (glass) 0.07f else 0.04f),
          ) {
            Column(
              modifier =
                Modifier.fillMaxWidth().padding(14.dp).verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = stringResource(R.string.changelog),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )

              val (effectiveDescription, effectiveSections) =
                remember(changelog, description) {
                  if (changelog.isNotEmpty()) {
                    Pair(description?.takeIf { it.isNotBlank() }, changelog)
                  } else if (!description.isNullOrBlank()) {
                    parseMarkdownToSections(description)
                  } else {
                    Pair(null, emptyList())
                  }
                }

              if (!effectiveDescription.isNullOrBlank()) {
                Text(
                  text =
                    parseSimpleMarkdown(effectiveDescription, MaterialTheme.colorScheme.primary),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(bottom = 4.dp),
                )
              }

              if (effectiveSections.isNotEmpty()) {
                effectiveSections.forEach { section ->
                  if (section.title.isNotBlank()) {
                    Text(
                      text = section.title,
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                      color = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.padding(top = 6.dp),
                    )
                  }
                  section.items.forEach { item ->
                    Row(
                      modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Text(
                        text = "•",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                      )
                      Text(
                        text = parseSimpleMarkdown(item.trim(), MaterialTheme.colorScheme.primary),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                      )
                    }
                  }
                }
              }
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          TextButton(onClick = onDontShowAgain, shape = pill) {
            Text(text = "Don't show again", color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
          }
          Spacer(Modifier.weight(1f))
          TextButton(onClick = onDismiss, shape = pill) { Text(text = "Not now") }
          Button(
            onClick = {
              onDismiss()
              context.safeOpenUri("https://ariamusicstudio.netlify.app/")
            },
            shape = pill,
          ) {
            Text(text = "Update", fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }
  }
}
