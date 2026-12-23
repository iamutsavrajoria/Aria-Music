/*
 * Aria Music Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.aria.music.ui.component

import android.content.Context
import com.aria.music.ui.component.GlassAlertDialog as AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import com.aria.music.constants.AccountNameKey
import com.aria.music.db.MusicDatabase
import com.aria.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Suggestions come from the listening history stored on each device, so a signed-in account on a
 * fresh device starts with different suggestions. Offer the backup restore once, right after login,
 * when this device has almost no history.
 */
@Composable
fun RestoreBackupPrompt(database: MusicDatabase, navController: NavController) {
  val context = LocalContext.current
  val (accountName) = rememberPreference(AccountNameKey, "")
  var show by remember { mutableStateOf(false) }
  val prefs = remember { context.getSharedPreferences("aria_cache", Context.MODE_PRIVATE) }

  LaunchedEffect(accountName) {
    if (accountName.isBlank() || prefs.getBoolean("restore_prompt_shown", false)) return@LaunchedEffect
    val fresh =
      withContext(Dispatchers.IO) {
        runCatching {
            database.openHelper.readableDatabase.query("SELECT COUNT(1) FROM event").use {
              it.moveToFirst() && it.getInt(0) < 20
            }
          }
          .getOrDefault(false)
      }
    if (fresh) show = true
  }

  if (show) {
    val close = {
      show = false
      prefs.edit().putBoolean("restore_prompt_shown", true).apply()
    }
    AlertDialog(
      onDismissRequest = close,
      title = { Text("Same suggestions as your other device?") },
      text = {
        Text(
          "Suggestions are built from your listening history on each device, so a new device " +
            "starts fresh. To get the same suggestions, create a backup on your other device and " +
            "restore it here.",
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            close()
            navController.navigate("settings/backup_restore")
          },
        ) {
          Text("Restore backup")
        }
      },
      dismissButton = { TextButton(onClick = close) { Text("Not now") } },
    )
  }
}
