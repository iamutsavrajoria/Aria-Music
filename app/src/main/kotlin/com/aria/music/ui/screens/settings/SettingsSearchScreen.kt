package com.aria.music.ui.screens.settings

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.aria.music.LocalPlayerAwareWindowInsets

/** Opens a settings page for [setting], highlighting the matching row where the page supports it. */
fun openSearchedSetting(navController: NavController, setting: SearchableSetting) {
  val route = setting.route
  // The liquid glass page has no highlight argument.
  if (route == "settings/appearance/liquidglass" || route.contains("highlightKey=")) {
    navController.navigate(route)
    return
  }
  val encoded = Uri.encode(setting.title)
  navController.navigate(
    if (route.contains("?")) "$route&highlightKey=$encoded" else "$route?highlightKey=$encoded",
  )
}

private val popularSearches =
  listOf("Theme", "Lyrics", "Backup", "Storage", "Downloads", "Haptics", "Liquid glass", "Privacy", "Sleep", "Notifications")

/** A page only for finding settings: it opens with the keyboard up, so typing starts at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSearchScreen(navController: NavController) {
  var query by rememberSaveable { mutableStateOf("") }
  val focus = remember { FocusRequester() }
  LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
  val all = getAllSearchableSettings()
  val q = query.trim().lowercase()
  val results =
    if (q.isEmpty()) emptyList()
    else
      all
        .filter {
          it.title.lowercase().contains(q) ||
            it.category.lowercase().contains(q) ||
            (it.description?.lowercase()?.contains(q) == true)
        }
        // Title matches first, then category, then description.
        .sortedBy {
          when {
            it.title.lowercase().startsWith(q) -> 0
            it.title.lowercase().contains(q) -> 1
            it.category.lowercase().contains(q) -> 2
            else -> 3
          }
        }

  Column(
    Modifier.fillMaxSize()
      .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)),
    )
    Spacer(Modifier.height(8.dp))
    TextField(
      value = query,
      onValueChange = { query = it },
      placeholder = { Text("Search every setting") },
      singleLine = true,
      leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
      trailingIcon = {
        if (query.isNotEmpty()) {
          IconButton(onClick = { query = "" }) {
            Icon(Icons.Rounded.Clear, contentDescription = "Clear")
          }
        }
      },
      shape = RoundedCornerShape(28.dp),
      colors =
        TextFieldDefaults.colors(
          focusedIndicatorColor = Color.Transparent,
          unfocusedIndicatorColor = Color.Transparent,
          disabledIndicatorColor = Color.Transparent,
        ),
      modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
    Spacer(Modifier.height(16.dp))

    if (q.isEmpty()) {
      Text(
        "Popular",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        popularSearches.forEach { term ->
          AssistChip(onClick = { query = term }, label = { Text(term) })
        }
      }
    } else if (results.isEmpty()) {
      Text(
        "No settings found for \"$query\"",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
      )
    } else {
      LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(results, key = { it.category + "|" + it.title + "|" + it.route }) { setting ->
          ListItem(
            headlineContent = { Text(setting.title) },
            supportingContent = {
              Text(
                if (setting.description != null) "${setting.category} • ${setting.description}"
                else setting.category,
              )
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { openSearchedSetting(navController, setting) },
          )
        }
      }
    }
  }
}
