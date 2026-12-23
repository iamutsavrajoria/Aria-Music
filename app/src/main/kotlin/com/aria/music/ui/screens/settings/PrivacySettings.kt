package com.aria.music.ui.screens.settings

import com.aria.music.ui.component.AriaSwitch

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.aria.music.LocalDatabase
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.R
import com.aria.music.constants.DisableScreenshotKey
import com.aria.music.constants.PauseListenHistoryKey
import com.aria.music.constants.PauseSearchHistoryKey
import com.aria.music.ui.component.DefaultDialog
import com.aria.music.ui.component.IconButton
import com.aria.music.ui.component.Material3SettingsGroup
import com.aria.music.ui.component.Material3SettingsItem
import com.aria.music.ui.utils.backToMain
import com.aria.music.utils.rememberPreference
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacySettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  highlightKey: String? = null,
) {
  val scrollState = androidx.compose.foundation.rememberScrollState()

  val database = LocalDatabase.current
  val (pauseListenHistory, onPauseListenHistoryChange) =
    rememberPreference(key = PauseListenHistoryKey, defaultValue = false)
  val (pauseSearchHistory, onPauseSearchHistoryChange) =
    rememberPreference(key = PauseSearchHistoryKey, defaultValue = false)
  val (disableScreenshot, onDisableScreenshotChange) =
    rememberPreference(key = DisableScreenshotKey, defaultValue = false)

  var showClearListenHistoryDialog by remember { mutableStateOf(false) }

  if (showClearListenHistoryDialog) {
    DefaultDialog(
      onDismiss = { showClearListenHistoryDialog = false },
      content = {
        Text(
          text = stringResource(R.string.clear_listen_history_confirm),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(horizontal = 18.dp),
        )
      },
      buttons = {
        TextButton(
          onClick = { showClearListenHistoryDialog = false },
        ) {
          Text(text = stringResource(android.R.string.cancel))
        }

        TextButton(
          onClick = {
            showClearListenHistoryDialog = false
            database.query { clearListenHistory() }
          },
        ) {
          Text(text = stringResource(android.R.string.ok))
        }
      },
    )
  }

  var showResetRecommendationsDialog by remember { mutableStateOf(false) }
  val resetScope = androidx.compose.runtime.rememberCoroutineScope()
  val resetContext = androidx.compose.ui.platform.LocalContext.current

  var resetSearch by remember { mutableStateOf(true) }
  var resetSpotifyTaste by remember { mutableStateOf(true) }
  var resetSpotifyMatches by remember { mutableStateOf(true) }
  var resetNotInterested by remember { mutableStateOf(true) }
  var resetInterested by remember { mutableStateOf(true) }
  val nothingSelected =
    !(resetSearch || resetSpotifyTaste || resetSpotifyMatches || resetNotInterested || resetInterested)

  if (showResetRecommendationsDialog) {
    DefaultDialog(
      onDismiss = { showResetRecommendationsDialog = false },
      content = {
        Column(modifier = Modifier.padding(horizontal = 18.dp)) {
          Text(
            text = "Choose what to reset. Your listening history, stats, likes and playlists are never touched.",
            style = MaterialTheme.typography.bodyMedium,
          )
          Spacer(Modifier.height(8.dp))
          @Composable
          fun ResetRow(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(
                  detail,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Spacer(Modifier.width(12.dp))
              androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange)
            }
          }
          ResetRow("Search suggestions", "Your search history", resetSearch) { resetSearch = it }
          ResetRow("Spotify taste", "Saved top artists and tracks, rebuilt later from Spotify", resetSpotifyTaste) {
            resetSpotifyTaste = it
          }
          ResetRow("Spotify song matches", "Automatic matches only, ones you fixed by hand stay", resetSpotifyMatches) {
            resetSpotifyMatches = it
          }
          ResetRow("Not interested choices", "Hidden artists come back to Home", resetNotInterested) {
            resetNotInterested = it
          }
          ResetRow("Interested choices", "Boosted artists go back to normal", resetInterested) {
            resetInterested = it
          }
        }
      },
      buttons = {
        TextButton(onClick = { showResetRecommendationsDialog = false }) {
          Text(text = stringResource(android.R.string.cancel))
        }
        TextButton(
          enabled = !nothingSelected,
          onClick = {
            showResetRecommendationsDialog = false
            if (resetSearch) database.query { clearSearchHistory() }
            val doTaste = resetSpotifyTaste
            val doMatches = resetSpotifyMatches
            val doNot = resetNotInterested
            val doInt = resetInterested
            resetScope.launch {
              runCatching {
                if (doTaste) com.aria.music.spotify.SpotifyProfileCache.clearAllPersisted(resetContext)
                if (doMatches) com.aria.app.spotify.SpotifyMatchStore.clearAutomatic()
                if (doNot || doInt) {
                  com.aria.music.utils.RecommendationFeedback.clear(resetContext, doNot, doInt)
                }
              }
              android.widget.Toast
                .makeText(resetContext, "Reset done", android.widget.Toast.LENGTH_SHORT)
                .show()
            }
          },
        ) {
          Text(text = "Reset")
        }
      },
    )
  }

  var showClearSearchHistoryDialog by remember { mutableStateOf(false) }

  if (showClearSearchHistoryDialog) {
    DefaultDialog(
      onDismiss = { showClearSearchHistoryDialog = false },
      content = {
        Text(
          text = stringResource(R.string.clear_search_history_confirm),
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(horizontal = 18.dp),
        )
      },
      buttons = {
        TextButton(
          onClick = { showClearSearchHistoryDialog = false },
        ) {
          Text(text = stringResource(android.R.string.cancel))
        }

        TextButton(
          onClick = {
            showClearSearchHistoryDialog = false
            database.query { clearSearchHistory() }
          },
        ) {
          Text(text = stringResource(android.R.string.ok))
        }
      },
    )
  }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.listen_history),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.pause_listen_history)),
            icon = painterResource(R.drawable.history),
            title = { Text(stringResource(R.string.pause_listen_history)) },
            description = { Text(stringResource(R.string.pause_listen_history_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = pauseListenHistory,
                onCheckedChange = onPauseListenHistoryChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (pauseListenHistory) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onPauseListenHistoryChange(!pauseListenHistory) },
          ),
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.clear_listen_history)),
            icon = painterResource(R.drawable.delete_history),
            title = { Text(stringResource(R.string.clear_listen_history)) },
            description = { Text(stringResource(R.string.clear_listen_history_desc)) },
            onClick = { showClearListenHistoryDialog = true },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = "Recommendations",
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == "Reset recommendations and suggestions"),
            icon = painterResource(R.drawable.delete_history),
            title = { Text("Reset recommendations and suggestions") },
            description = {
              Text("Start fresh: clears search suggestions and saved taste data, keeps your history and library")
            },
            onClick = { showResetRecommendationsDialog = true },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.search_history),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.pause_search_history)),
            icon = painterResource(R.drawable.search_off),
            title = { Text(stringResource(R.string.pause_search_history)) },
            description = { Text(stringResource(R.string.pause_search_history_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = pauseSearchHistory,
                onCheckedChange = onPauseSearchHistoryChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (pauseSearchHistory) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onPauseSearchHistoryChange(!pauseSearchHistory) },
          ),
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.clear_search_history)),
            icon = painterResource(R.drawable.clear_all),
            title = { Text(stringResource(R.string.clear_search_history)) },
            description = { Text(stringResource(R.string.clear_search_history_desc)) },
            onClick = { showClearSearchHistoryDialog = true },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.misc),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.disable_screenshot)),
            icon = painterResource(R.drawable.screenshot),
            title = { Text(stringResource(R.string.disable_screenshot)) },
            description = { Text(stringResource(R.string.disable_screenshot_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = disableScreenshot,
                onCheckedChange = onDisableScreenshotChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (disableScreenshot) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(androidx.compose.material3.SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onDisableScreenshotChange(!disableScreenshot) },
          ),
        ),
    )
    Spacer(modifier = Modifier.height(16.dp))

    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.privacy)) },
    navigationIcon = {
      IconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}
