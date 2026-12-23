package com.aria.music.ui.screens.settings

import com.aria.music.ui.component.GlassIconButton

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.R
import com.aria.music.extras.updater.UPDATE_CHECKS_ENABLED
import com.aria.music.extras.updater.getUpdateAvailableState
import com.aria.music.ui.component.IconButton
import com.aria.music.ui.component.Material3SettingsGroup
import com.aria.music.ui.component.Material3SettingsItem
import com.aria.music.ui.screens.Screens
import com.aria.music.ui.utils.backToMain

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  highlightKey: String? = null,
) {
  val uriHandler = LocalUriHandler.current
  val context = LocalContext.current
  val isAndroid12OrLater = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  val isUpdateAvailable =
    getUpdateAvailableState(context) &&
      com.aria.music.extras.updater.getAutoUpdateCheckSetting(context)

  var searchQuery by rememberSaveable { mutableStateOf("") }
  val searchLower = searchQuery.lowercase()

  val accountText = stringResource(R.string.account)
  val appearanceText = stringResource(R.string.appearance)
  val playerText = stringResource(R.string.player_and_audio)
  val listenTogetherText = stringResource(R.string.listen_together)
  val contentText = stringResource(R.string.content)
  val aiLyricsText = stringResource(R.string.ai_lyrics_translation)
  val privacyText = stringResource(R.string.privacy)
  val storageText = stringResource(R.string.storage)
  val backupText = stringResource(R.string.backup_restore)
  val systemUpdateText = stringResource(R.string.system_update)
  val aboutText = stringResource(R.string.about)

  val accountDesc = stringResource(R.string.setting_desc_account)
  val appearanceDesc = stringResource(R.string.setting_desc_appearance)
  val playerDesc = stringResource(R.string.setting_desc_player)
  val listenTogetherDesc = stringResource(R.string.setting_desc_listen_together)
  val contentDesc = stringResource(R.string.setting_desc_content)
  val aiLyricsDesc = stringResource(R.string.setting_desc_ai)
  val privacyDesc = stringResource(R.string.setting_desc_privacy)
  val storageDesc = stringResource(R.string.setting_desc_storage)
  val backupDesc = stringResource(R.string.setting_desc_backup)
  val systemUpdateDesc = stringResource(R.string.setting_desc_update)
  val aboutDesc = stringResource(R.string.setting_desc_about)

  val scrollState = rememberScrollState()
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
    Text(
      text = stringResource(R.string.settings),
      style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.SemiBold),
      color = MaterialTheme.colorScheme.onBackground,
      modifier = Modifier.padding(start = 8.dp, top = 24.dp, bottom = 16.dp),
    )

    androidx.compose.material3.Surface(
      onClick = { navController.navigate("settings/search") },
      shape = RoundedCornerShape(28.dp),
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 16.dp),
    ) {
      androidx.compose.foundation.layout.Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Search,
          contentDescription = stringResource(R.string.search),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
          "Search settings",
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }

    val taggedItems = buildList<Pair<String, Material3SettingsItem>> {
      if (
        accountText.lowercase().contains(searchLower) ||
          accountDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Your music" to Material3SettingsItem(
            isHighlighted = (highlightKey == accountText),
            icon = painterResource(R.drawable.account),
            title = { Text(accountText) },
            description = { Text(accountDesc) },
            onClick = { navController.navigate("settings/account") },
          ),
        )
      }


      if ("listening summary".contains(searchLower)) {
        add(
          "Your music" to Material3SettingsItem(
            icon = painterResource(com.aria.music.R.drawable.history),
            title = { Text(stringResource(com.aria.music.R.string.listening_summary)) },
            description = {
              Text(stringResource(com.aria.music.R.string.listening_summary_desc))
            },
            onClick = { navController.navigate("settings/listening_summary") },
          ),
        )
      }

      if (
        "aria wrapped".contains(searchLower) ||
          "wrapped".contains(searchLower) ||
          "replay".contains(searchLower)
      ) {
        add(
          "Your music" to Material3SettingsItem(
            icon = painterResource(com.aria.music.R.drawable.ic_aria_wrapped),
            title = { Text("Aria Wrapped") },
            description = { Text("Your year in sound & personal music recap") },
            onClick = { navController.navigate("wrapped") },
          ),
        )
      }

      if (
        appearanceText.lowercase().contains(searchLower) ||
          appearanceDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Look & feel" to Material3SettingsItem(
            isHighlighted = (highlightKey == appearanceText),
            icon = painterResource(R.drawable.palette),
            title = { Text(appearanceText) },
            description = { Text(appearanceDesc) },
            onClick = { navController.navigate("settings/appearance") },
          ),
        )
      }
      if (
        playerText.lowercase().contains(searchLower) || playerDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Playback" to Material3SettingsItem(
            isHighlighted = (highlightKey == playerText),
            icon = painterResource(R.drawable.play),
            title = { Text(playerText) },
            description = { Text(playerDesc) },
            onClick = { navController.navigate("settings/player") },
          ),
        )
      }
      val musicFlowText = stringResource(R.string.music_flow)
      val musicFlowDesc = stringResource(R.string.music_flow_settings_description)
      if (
        musicFlowText.lowercase().contains(searchLower) ||
          musicFlowDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Playback" to Material3SettingsItem(
            isHighlighted = (highlightKey == musicFlowText),
            icon = painterResource(R.drawable.swipe_vertical),
            title = { Text(musicFlowText) },
            description = { Text(musicFlowDesc) },
            onClick = { navController.navigate("settings/music_flow") },
          ),
        )
      }
      if (
        listenTogetherText.lowercase().contains(searchLower) ||
          listenTogetherDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Playback" to Material3SettingsItem(
            isHighlighted = (highlightKey == listenTogetherText),
            icon = painterResource(R.drawable.group),
            title = { Text(listenTogetherText) },
            description = { Text(listenTogetherDesc) },
            onClick = { navController.navigate(Screens.ListenTogether.route) },
          ),
        )
      }
      if (
        contentText.lowercase().contains(searchLower) ||
          contentDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Your music" to Material3SettingsItem(
            isHighlighted = (highlightKey == contentText),
            icon = painterResource(R.drawable.language),
            title = { Text(contentText) },
            description = { Text(contentDesc) },
            onClick = { navController.navigate("settings/content") },
          ),
        )
      }

      if (
        privacyText.lowercase().contains(searchLower) ||
          privacyDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Data" to Material3SettingsItem(
            isHighlighted = (highlightKey == privacyText),
            icon = painterResource(R.drawable.security),
            title = { Text(privacyText) },
            description = { Text(privacyDesc) },
            onClick = { navController.navigate("settings/privacy") },
          ),
        )
      }
      if (
        storageText.lowercase().contains(searchLower) ||
          storageDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Data" to Material3SettingsItem(
            isHighlighted = (highlightKey == storageText),
            icon = painterResource(R.drawable.storage),
            title = { Text(storageText) },
            description = { Text(storageDesc) },
            onClick = { navController.navigate("settings/storage") },
          ),
        )
      }

      if (
        backupText.lowercase().contains(searchLower) || backupDesc.lowercase().contains(searchLower)
      ) {
        add(
          "Data" to Material3SettingsItem(
            isHighlighted = (highlightKey == backupText),
            icon = painterResource(R.drawable.restore),
            title = { Text(backupText) },
            description = { Text(backupDesc) },
            onClick = { navController.navigate("settings/backup_restore") },
          ),
        )
      }
      if (
        UPDATE_CHECKS_ENABLED &&
          (systemUpdateText.lowercase().contains(searchLower) ||
            systemUpdateDesc.lowercase().contains(searchLower))
      ) {
        add(
          "App" to Material3SettingsItem(
            isHighlighted = (highlightKey == systemUpdateText),
            icon =
              painterResource(
                if (isUpdateAvailable) R.drawable.ic_launcher_nobg else R.drawable.update,
              ),
            title = { Text(systemUpdateText) },
            description =
              if (isUpdateAvailable) {
                {
                  Text(
                    text = stringResource(R.string.update_available),
                    color = MaterialTheme.colorScheme.error,
                  )
                }
              } else {
                { Text(systemUpdateDesc) }
              },
            onClick = { navController.navigate("settings/update") },
          ),
        )
      }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if ("supported links".contains(searchLower)) {
          add(
            "App" to Material3SettingsItem(
              isHighlighted = (highlightKey == "supported links"),
              icon = painterResource(R.drawable.link),
              title = { Text("Supported Links") },
              description = { Text("App linking settings") },
              onClick = {
                try {
                  val intent =
                    Intent(
                      Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                      Uri.parse("package:${context.packageName}"),
                    )
                  intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  context.startActivity(intent)
                } catch (e: Exception) {
                  when (e) {
                    is ActivityNotFoundException,
                    is SecurityException -> {
                      Toast.makeText(context, "Cannot open settings", Toast.LENGTH_SHORT).show()
                    }
                    else -> {
                      Toast.makeText(context, "An error occurred", Toast.LENGTH_SHORT).show()
                    }
                  }
                }
              },
            ),
          )
        }
      }
      if (
        aboutText.lowercase().contains(searchLower) || aboutDesc.lowercase().contains(searchLower)
      ) {
        add(
          "App" to Material3SettingsItem(
            isHighlighted = (highlightKey == aboutText),
            icon = painterResource(R.drawable.info),
            title = { Text(aboutText) },
            description = { Text(aboutDesc) },
            onClick = { navController.navigate("settings/about") },
          ),
        )
      }
    }

    val itemsList = taggedItems.map { it.second }

    val finalItemsList =
      if (searchQuery.isNotEmpty()) {
        val subSettings = getAllSearchableSettings()

        val matchedSubSettings =
          subSettings
            .filter {
              it.title.lowercase().contains(searchLower) ||
                (it.description?.lowercase()?.contains(searchLower) == true)
            }
            .map { setting ->
              Material3SettingsItem(
                icon = painterResource(R.drawable.search),
                title = { Text(setting.title) },
                description = {
                  if (setting.description != null) {
                    Text("${setting.category} • ${setting.description}")
                  } else {
                    Text(setting.category)
                  }
                },
                onClick = {
                  val encodedTitle = Uri.encode(setting.title)
                  val finalRoute =
                    if (setting.route.contains("?")) "${setting.route}&highlightKey=$encodedTitle"
                    else "${setting.route}?highlightKey=$encodedTitle"
                  navController.navigate(finalRoute)
                },
              )
            }

        itemsList + matchedSubSettings
      } else {
        itemsList
      }

    if (searchQuery.isNotEmpty() && finalItemsList.isEmpty()) {
      Spacer(modifier = Modifier.height(32.dp))
      Text(
        text = "No settings found for \"$searchQuery\"",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
      )
    } else if (searchQuery.isNotEmpty()) {
      Spacer(modifier = Modifier.height(16.dp))
      Material3SettingsGroup(scrollState = scrollState, items = finalItemsList)
    } else {
      val c = SettingsBadgeColors
      val nav: (String) -> () -> Unit = { route -> { navController.navigate(route) } }
      SettingsProfileCard(onClick = nav("settings/account"))
      Spacer(Modifier.height(16.dp))
      SettingsTiles(
        buildList {
          add(SettingsEntry("Look & feel", "Theme, colours, icon", R.drawable.palette, c.purple, nav("settings/appearance")))
          add(SettingsEntry("Player", "Audio, lyrics, controls", R.drawable.play, c.pink, nav("settings/player")))
          add(SettingsEntry("Storage", "Downloads, cache", R.drawable.storage, c.green, nav("settings/storage")))
          if (UPDATE_CHECKS_ENABLED) {
            add(
              SettingsEntry(
                "Updates",
                if (isUpdateAvailable) stringResource(R.string.update_available)
                else "v${com.aria.music.BuildConfig.VERSION_NAME}",
                R.drawable.update,
                c.blue,
                nav("settings/update"),
                subtitleIsAlert = isUpdateAvailable,
              ),
            )
          }
        },
      )
      Spacer(Modifier.height(22.dp))
      SettingsBadgeGroup(
        "Your music",
        listOf(
          SettingsEntry("Listening summary", "Your stats over time", R.drawable.history, c.purple, nav("settings/listening_summary")),
          SettingsEntry("Aria Wrapped", "Your year in music", R.drawable.ic_aria_wrapped, c.magenta, nav("wrapped")),
          SettingsEntry("AI lyrics", "Translation & romanisation", R.drawable.translate, c.pink, nav("settings/ai")),
        ),
      )
      SettingsBadgeGroup(
        "Listening",
        listOf(
          SettingsEntry("Music flow", "Swipe-through discovery", R.drawable.swipe_vertical, c.green, nav("settings/music_flow")),
          SettingsEntry("Listen Together", "Rooms & friends", R.drawable.group, c.blue, nav(Screens.ListenTogether.route)),
          SettingsEntry("Content & language", "Region, quality, filters", R.drawable.language, c.orange, nav("settings/content")),
        ),
      )
      SettingsBadgeGroup(
        "Data & privacy",
        listOf(
          SettingsEntry("Privacy", "History, incognito", R.drawable.security, c.red, nav("settings/privacy")),
          SettingsEntry("Backup & restore", "Move your data", R.drawable.restore, c.teal, nav("settings/backup_restore")),
        ),
      )
      SettingsBadgeGroup(
        "App",
        buildList {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(
              SettingsEntry("Supported links", "Open YouTube & Spotify links", R.drawable.link, c.slate, {
                try {
                  val intent =
                    Intent(
                      Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                      Uri.parse("package:${context.packageName}"),
                    )
                  intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  context.startActivity(intent)
                } catch (e: Exception) {
                  Toast.makeText(context, "Cannot open settings", Toast.LENGTH_SHORT).show()
                }
              }),
            )
          }
          add(SettingsEntry("About Aria", "Credits & license", R.drawable.info, c.violet, nav("settings/about")))
        },
      )
      SettingsFooter()
    }

    Spacer(modifier = Modifier.height(50.dp))
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  TopAppBar(
    title = {
      androidx.compose.animation.AnimatedVisibility(
        visible = scrollState.value > 100,
        enter = androidx.compose.animation.fadeIn(),
        exit = androidx.compose.animation.fadeOut(),
      ) {
        Text(text = stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
      }
    },
    navigationIcon = {
      IconButton(onClick = navController::navigateUp, onLongClick = navController::backToMain) {
        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
      }
    },
  )
}
