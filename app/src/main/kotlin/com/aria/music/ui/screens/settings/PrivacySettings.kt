package com.aria.music.ui.screens.settings

import com.aria.music.ui.component.AriaSwitch

import androidx.compose.foundation.layout.Column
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

  if (showResetRecommendationsDialog) {
    DefaultDialog(
      onDismiss = { showResetRecommendationsDialog = false },
      content = {
        Text(
          text =
            "Clears your search suggestions, your Interested and Not interested choices, and the saved Spotify taste data and song matches that " +
              "recommendations are built from, then Home is rebuilt from scratch. Your listening " +
              "history, stats, likes and playlists are not touched.",
          style = MaterialTheme.typography.bodyLarge,
          modifier = Modifier.padding(horizontal = 18.dp),
        )
      },
      buttons = {
        TextButton(onClick = { showResetRecommendationsDialog = false }) {
          Text(text = stringResource(android.R.string.cancel))
        }
        TextButton(
          onClick = {
            showResetRecommendationsDialog = false
            database.query { clearSearchHistory() }
            resetScope.launch {
              runCatching {
                com.aria.music.spotify.SpotifyProfileCache.clearAllPersisted(resetContext)
                com.aria.app.spotify.SpotifyMatchStore.clearAutomatic()
                com.aria.music.utils.RecommendationFeedback.clear(resetContext)
              }
              android.widget.Toast
                .makeText(resetContext, "Recommendations reset", android.widget.Toast.LENGTH_SHORT)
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
