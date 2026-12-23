package com.aria.music.ui.screens.settings

import com.aria.music.ui.component.AriaSwitch
import com.aria.music.ui.component.AriaSlider

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import com.aria.music.ui.component.GlassAlertDialog as AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavController
import com.music.innertube.models.IpVersion
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.R
import com.aria.music.constants.AlbumCanvasEnabledKey
import com.aria.music.constants.AppLanguageKey
import com.aria.music.constants.ContentCountryKey
import com.aria.music.constants.ContentLanguageKey
import com.aria.music.constants.CountryCodeToName
import com.aria.music.constants.EnableBetterLyricsKey
import com.aria.music.constants.EnableCronetKey
import com.aria.music.constants.EnableKugouKey
import com.aria.music.constants.EnableLrcLibKey
import com.aria.music.constants.EnablePaxsenixKey
import com.aria.music.constants.EnableSimpMusicKey
import com.aria.music.constants.EnableYouLyPlusKey
import com.aria.music.constants.FetchFasterLyricsKey
import com.aria.music.constants.ForceOpusKey
import com.aria.music.constants.HideExplicitKey
import com.aria.music.constants.HideVideoSongsKey
import com.aria.music.constants.HideYoutubeShortsKey
import com.aria.music.constants.IpVersionKey
import com.aria.music.constants.LanguageCodeToName
import com.aria.music.constants.LyricsProviderOrderKey
import com.aria.music.constants.LyricsRomanizeAsMainKey
import com.aria.music.constants.LyricsRomanizeBelarusianKey
import com.aria.music.constants.LyricsRomanizeBulgarianKey
import com.aria.music.constants.LyricsRomanizeChineseKey
import com.aria.music.constants.LyricsRomanizeHindiKey
import com.aria.music.constants.LyricsRomanizeJapaneseKey
import com.aria.music.constants.LyricsRomanizeKoreanKey
import com.aria.music.constants.LyricsRomanizeKyrgyzKey
import com.aria.music.constants.LyricsRomanizeMacedonianKey
import com.aria.music.constants.LyricsRomanizePunjabiKey
import com.aria.music.constants.LyricsRomanizeRussianKey
import com.aria.music.constants.LyricsRomanizeSerbianKey
import com.aria.music.constants.LyricsRomanizeUkrainianKey
import com.aria.music.constants.ProxyEnabledKey
import com.aria.music.constants.ProxyPasswordKey
import com.aria.music.constants.ProxyTypeKey
import com.aria.music.constants.ProxyUrlKey
import com.aria.music.constants.ProxyUsernameKey
import com.aria.music.constants.QuickPicks
import com.aria.music.constants.QuickPicksKey
import com.aria.music.constants.RecommendationSource
import com.aria.music.constants.RecommendationSourceKey
import com.aria.music.constants.SYSTEM_DEFAULT
import com.aria.music.constants.ShowArtistBackgroundVideoKey
import com.aria.music.constants.ShowArtistDescriptionKey
import com.aria.music.constants.ShowArtistSubscriberCountKey
import com.aria.music.constants.ShowArtistVideoKey
import com.aria.music.constants.ShowMonthlyListenersKey
import com.aria.music.constants.SponsorBlockEnabledKey
import com.aria.music.constants.SpotifySpDcKey
import com.aria.music.constants.SuggestionRegionKey
import com.aria.music.constants.SuggestionRegionSlugToName
import com.aria.music.constants.TopSize
import com.aria.music.lyrics.LyricsProviderRegistry
import com.aria.music.ui.component.DraggableLyricsProviderItem
import com.aria.music.ui.component.DraggableLyricsProviderList
import com.aria.music.ui.component.EnumDialog
import com.aria.music.ui.component.IconButton
import com.aria.music.ui.component.Material3SettingsGroup
import com.aria.music.ui.component.Material3SettingsItem
import com.aria.music.ui.component.PlaybackLogsDialog
import com.aria.music.ui.screens.search.suggestions.SuggestionRegionSheet
import com.aria.music.ui.utils.backToMain
import com.aria.music.utils.PlaybackLogManager
import com.aria.music.utils.rememberEnumPreference
import com.aria.music.utils.rememberPreference
import java.net.Proxy
import kotlinx.coroutines.launch
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  highlightKey: String? = null,
) {
  val scrollState = androidx.compose.foundation.rememberScrollState()

  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val (spotifySpDc) = rememberPreference(key = SpotifySpDcKey, defaultValue = "")
  val (recommendationSource, onRecommendationSourceChange) =
    rememberEnumPreference(
      key = RecommendationSourceKey,
      defaultValue = RecommendationSource.YOUTUBE,
    )

  LaunchedEffect(spotifySpDc, recommendationSource) {
    if (spotifySpDc.isBlank() && recommendationSource == RecommendationSource.SPOTIFY) {
      onRecommendationSourceChange(RecommendationSource.YOUTUBE)
    }
  }

  val (appLanguage, onAppLanguageChange) =
    rememberPreference(key = AppLanguageKey, defaultValue = SYSTEM_DEFAULT)

  val (lyricsRomanizeJapanese, onLyricsRomanizeJapaneseChange) =
    rememberPreference(LyricsRomanizeJapaneseKey, defaultValue = true)
  val (lyricsRomanizeKorean, onLyricsRomanizeKoreanChange) =
    rememberPreference(LyricsRomanizeKoreanKey, defaultValue = true)
  val (lyricsRomanizeChinese, onLyricsRomanizeChineseChange) =
    rememberPreference(LyricsRomanizeChineseKey, defaultValue = true)
  val (lyricsRomanizeHindi, onLyricsRomanizeHindiChange) =
    rememberPreference(LyricsRomanizeHindiKey, defaultValue = true)
  val (lyricsRomanizePunjabi, onLyricsRomanizePunjabiChange) =
    rememberPreference(LyricsRomanizePunjabiKey, defaultValue = true)
  val (lyricsRomanizeRussian, onLyricsRomanizeRussianChange) =
    rememberPreference(LyricsRomanizeRussianKey, defaultValue = true)
  val (lyricsRomanizeUkrainian, onLyricsRomanizeUkrainianChange) =
    rememberPreference(LyricsRomanizeUkrainianKey, defaultValue = true)
  val (lyricsRomanizeSerbian, onLyricsRomanizeSerbianChange) =
    rememberPreference(LyricsRomanizeSerbianKey, defaultValue = true)
  val (lyricsRomanizeBulgarian, onLyricsRomanizeBulgarianChange) =
    rememberPreference(LyricsRomanizeBulgarianKey, defaultValue = true)
  val (lyricsRomanizeBelarusian, onLyricsRomanizeBelarusianChange) =
    rememberPreference(LyricsRomanizeBelarusianKey, defaultValue = true)
  val (lyricsRomanizeKyrgyz, onLyricsRomanizeKyrgyzChange) =
    rememberPreference(LyricsRomanizeKyrgyzKey, defaultValue = true)
  val (lyricsRomanizeMacedonian, onLyricsRomanizeMacedonianChange) =
    rememberPreference(LyricsRomanizeMacedonianKey, defaultValue = true)
  val (lyricsRomanizeAsMain, onLyricsRomanizeAsMainChange) =
    rememberPreference(LyricsRomanizeAsMainKey, defaultValue = false)

  val (contentLanguage, onContentLanguageChange) =
    rememberPreference(key = ContentLanguageKey, defaultValue = "system")
  val (contentCountry, onContentCountryChange) =
    rememberPreference(key = ContentCountryKey, defaultValue = "system")
  val (suggestionRegion, onSuggestionRegionChange) =
    rememberPreference(key = SuggestionRegionKey, defaultValue = "system")
  val (forceOpus, onForceOpusChange) = rememberPreference(key = ForceOpusKey, defaultValue = true)
  val (enableCronet, onEnableCronetChange) =
    rememberPreference(key = EnableCronetKey, defaultValue = true)
  val (hideExplicit, onHideExplicitChange) =
    rememberPreference(key = HideExplicitKey, defaultValue = false)
  val (hideVideoSongs, onHideVideoSongsChange) =
    rememberPreference(key = HideVideoSongsKey, defaultValue = false)

  val (hideYoutubeShorts, onHideYoutubeShortsChange) =
    rememberPreference(key = HideYoutubeShortsKey, defaultValue = false)
  val (sponsorBlockEnabled, onSponsorBlockEnabledChange) =
    rememberPreference(key = SponsorBlockEnabledKey, defaultValue = false)
  val (showArtistDescription, onShowArtistDescriptionChange) =
    rememberPreference(key = ShowArtistDescriptionKey, defaultValue = true)
  val (showArtistSubscriberCount, onShowArtistSubscriberCountChange) =
    rememberPreference(key = ShowArtistSubscriberCountKey, defaultValue = true)
  val (showMonthlyListeners, onShowMonthlyListenersChange) =
    rememberPreference(key = ShowMonthlyListenersKey, defaultValue = true)
  val (showArtistVideo, onShowArtistVideoChange) =
    rememberPreference(key = ShowArtistVideoKey, defaultValue = true)
  val (showArtistBackgroundVideo, onShowArtistBackgroundVideoChange) =
    rememberPreference(key = ShowArtistBackgroundVideoKey, defaultValue = true)
  val (proxyEnabled, onProxyEnabledChange) =
    rememberPreference(key = ProxyEnabledKey, defaultValue = false)
  val (proxyType, onProxyTypeChange) =
    rememberEnumPreference(key = ProxyTypeKey, defaultValue = Proxy.Type.HTTP)
  val (proxyUrl, onProxyUrlChange) =
    rememberPreference(key = ProxyUrlKey, defaultValue = "host:port")
  val (proxyUsername, onProxyUsernameChange) =
    rememberPreference(key = ProxyUsernameKey, defaultValue = "username")
  val (proxyPassword, onProxyPasswordChange) =
    rememberPreference(key = ProxyPasswordKey, defaultValue = "password")
  val (enableKugou, onEnableKugouChange) =
    rememberPreference(key = EnableKugouKey, defaultValue = true)
  val (enableLrclib, onEnableLrclibChange) =
    rememberPreference(key = EnableLrcLibKey, defaultValue = true)
  val (enableBetterLyrics, onEnableBetterLyricsChange) =
    rememberPreference(key = EnableBetterLyricsKey, defaultValue = true)
  val (enableSimpMusic, onEnableSimpMusicChange) =
    rememberPreference(key = EnableSimpMusicKey, defaultValue = true)
  val (enableYouLyPlus, onEnableYouLyPlusChange) =
    rememberPreference(key = EnableYouLyPlusKey, defaultValue = true)
  val (enablePaxsenix, onEnablePaxsenixChange) =
    rememberPreference(key = EnablePaxsenixKey, defaultValue = true)
  val (fetchFasterLyrics, onFetchFasterLyricsChange) =
    rememberPreference(key = FetchFasterLyricsKey, defaultValue = false)

  val (lyricsProviderOrder, onLyricsProviderOrderChange) =
    rememberPreference(
      key = LyricsProviderOrderKey,
      defaultValue = "",
    )
  val (lengthTop, onLengthTopChange) = rememberPreference(key = TopSize, defaultValue = "50")
  val (quickPicks, onQuickPicksChange) =
    rememberEnumPreference(key = QuickPicksKey, defaultValue = QuickPicks.QUICK_PICKS)
  val (ipVersion, onIpVersionChange) =
    rememberEnumPreference(IpVersionKey, defaultValue = IpVersion.AUTO)
  val (albumCanvasEnabled, onAlbumCanvasEnabledChange) =
    rememberPreference(key = AlbumCanvasEnabledKey, defaultValue = !com.aria.music.utils.DeviceTier.lowEnd)

  var showPlaybackLogsDialog by rememberSaveable { mutableStateOf(false) }
  var showSuggestionSheet by rememberSaveable { mutableStateOf(false) }
  val playbackLogs by PlaybackLogManager.logs.collectAsState()

  var showProxyConfigurationDialog by rememberSaveable { mutableStateOf(false) }

  if (showProxyConfigurationDialog) {
    var expandedDropdown by remember { mutableStateOf(false) }

    var tempProxyUrl by rememberSaveable { mutableStateOf(proxyUrl) }
    var tempProxyUsername by rememberSaveable { mutableStateOf(proxyUsername) }
    var tempProxyPassword by rememberSaveable { mutableStateOf(proxyPassword) }
    var authEnabled by rememberSaveable {
      mutableStateOf(proxyUsername.isNotBlank() || proxyPassword.isNotBlank())
    }

    AlertDialog(
      onDismissRequest = { showProxyConfigurationDialog = false },
      title = { Text(stringResource(R.string.config_proxy)) },
      text = {
        val dialogScrollState = androidx.compose.foundation.rememberScrollState()
        Column(
          modifier = Modifier.fillMaxWidth().verticalScroll(dialogScrollState),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          ExposedDropdownMenuBox(
            expanded = expandedDropdown,
            onExpandedChange = { expandedDropdown = !expandedDropdown },
            modifier = Modifier.fillMaxWidth(),
          ) {
            OutlinedTextField(
              value = proxyType.name,
              onValueChange = {},
              readOnly = true,
              label = { Text(stringResource(R.string.proxy_type)) },
              trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedDropdown)
              },
              colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
              modifier =
                Modifier.menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                  .fillMaxWidth(),
            )
            ExposedDropdownMenu(
              expanded = expandedDropdown,
              onDismissRequest = { expandedDropdown = false },
            ) {
              listOf(Proxy.Type.HTTP, Proxy.Type.SOCKS).forEach { type ->
                DropdownMenuItem(
                  text = { Text(type.name) },
                  onClick = {
                    onProxyTypeChange(type)
                    expandedDropdown = false
                  },
                )
              }
            }
          }

          OutlinedTextField(
            value = tempProxyUrl,
            onValueChange = { tempProxyUrl = it },
            label = { Text(stringResource(R.string.proxy_url)) },
            modifier = Modifier.fillMaxWidth(),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(stringResource(R.string.enable_authentication))
            AriaSwitch(
              checked = authEnabled,
              onCheckedChange = {
                authEnabled = it
                if (!it) {
                  tempProxyUsername = ""
                  tempProxyPassword = ""
                }
              },
            )
          }

          AnimatedVisibility(visible = authEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = tempProxyUsername,
                onValueChange = { tempProxyUsername = it },
                label = { Text(stringResource(R.string.proxy_username)) },
                modifier = Modifier.fillMaxWidth(),
              )
              OutlinedTextField(
                value = tempProxyPassword,
                onValueChange = { tempProxyPassword = it },
                label = { Text(stringResource(R.string.proxy_password)) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onProxyUrlChange(tempProxyUrl)
            onProxyUsernameChange(if (authEnabled) tempProxyUsername else "")
            onProxyPasswordChange(if (authEnabled) tempProxyPassword else "")
            showProxyConfigurationDialog = false
          },
        ) {
          Text(stringResource(R.string.save))
        }
      },
      dismissButton = {
        TextButton(onClick = { showProxyConfigurationDialog = false }) {
          Text(stringResource(R.string.cancel))
        }
      },
    )
  }

  var showContentLanguageDialog by rememberSaveable { mutableStateOf(false) }

  if (showContentLanguageDialog) {
    EnumDialog(
      onDismiss = { showContentLanguageDialog = false },
      onSelect = {
        onContentLanguageChange(it)
        showContentLanguageDialog = false
      },
      title = stringResource(R.string.content_language),
      current = contentLanguage,
      values = (listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys.toList()),
      valueText = { LanguageCodeToName.getOrElse(it) { stringResource(R.string.system_default) } },
    )
  }

  var showContentCountryDialog by rememberSaveable { mutableStateOf(false) }

  if (showContentCountryDialog) {
    EnumDialog(
      onDismiss = { showContentCountryDialog = false },
      onSelect = {
        onContentCountryChange(it)
        showContentCountryDialog = false
      },
      title = stringResource(R.string.content_country),
      current = contentCountry,
      values = (listOf(SYSTEM_DEFAULT) + CountryCodeToName.keys.toList()),
      valueText = { CountryCodeToName.getOrElse(it) { stringResource(R.string.system_default) } },
    )
  }

  var showAppLanguageDialog by rememberSaveable { mutableStateOf(false) }

  if (showAppLanguageDialog) {
    EnumDialog(
      onDismiss = { showAppLanguageDialog = false },
      onSelect = {
        onAppLanguageChange(it)
        showAppLanguageDialog = false
      },
      title = stringResource(R.string.app_language),
      current = appLanguage,
      values = (listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys.toList()),
      valueText = { LanguageCodeToName.getOrElse(it) { stringResource(R.string.system_default) } },
    )
  }

  var showQuickPicksDialog by rememberSaveable { mutableStateOf(false) }

  if (showQuickPicksDialog) {
    EnumDialog(
      onDismiss = { showQuickPicksDialog = false },
      onSelect = {
        onQuickPicksChange(it)
        showQuickPicksDialog = false
      },
      title = stringResource(R.string.set_quick_picks),
      current = quickPicks,
      values = QuickPicks.values().toList(),
      valueText = {
        when (it) {
          QuickPicks.QUICK_PICKS -> stringResource(R.string.quick_picks)
          QuickPicks.LAST_LISTEN -> stringResource(R.string.last_song_listened)
        }
      },
    )
  }

  var showTopLengthDialog by rememberSaveable { mutableStateOf(false) }

  if (showTopLengthDialog) {
    var tempLength by rememberSaveable { mutableFloatStateOf(lengthTop.toFloat()) }

    AlertDialog(
      onDismissRequest = { showTopLengthDialog = false },
      title = { Text(stringResource(R.string.top_length)) },
      text = {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(tempLength.toInt().toString())
          AriaSlider(
            value = tempLength,
            onValueChange = { tempLength = it },
            valueRange = 1f..100f,
            steps = 98,
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onLengthTopChange(tempLength.toInt().toString())
            showTopLengthDialog = false
          },
        ) {
          Text(stringResource(R.string.save))
        }
      },
    )
  }

  var showIpVersionDialog by rememberSaveable { mutableStateOf(false) }

  if (showIpVersionDialog) {
    EnumDialog(
      onDismiss = { showIpVersionDialog = false },
      onSelect = {
        onIpVersionChange(it)
        showIpVersionDialog = false
      },
      title = stringResource(R.string.network_ip_version),
      current = ipVersion,
      values = IpVersion.entries,
      valueText = {
        when (it) {
          IpVersion.AUTO -> stringResource(R.string.ip_version_auto)
          IpVersion.IPV4 -> stringResource(R.string.ip_version_ipv4)
          IpVersion.IPV6 -> stringResource(R.string.ip_version_ipv6)
        }
      },
    )
  }

  if (showPlaybackLogsDialog) {
    PlaybackLogsDialog(
      logs = playbackLogs,
      onClear = { PlaybackLogManager.clearLogs() },
      onDismiss = { showPlaybackLogsDialog = false },
    )
  }

  if (showSuggestionSheet) {
    SuggestionRegionSheet(
      currentRegionSlug = suggestionRegion,
      onRegionSelected = { onSuggestionRegionChange(it) },
      onDismiss = { showSuggestionSheet = false },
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
      title = "Blocked content",
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == "Blocked Artists"),
            title = { Text("Blocked Artists") },
            description = { Text("Manage hidden artists") },
            customIcon = { Icon(Icons.Default.Block, null) },
            onClick = { navController.navigate("blocked_artists") },
          ),
          Material3SettingsItem(
            isHighlighted = (highlightKey == "Disliked Songs"),
            title = { Text("Disliked Songs") },
            description = { Text("Manage disliked songs") },
            customIcon = {
              Icon(painter = painterResource(R.drawable.thumb_down), contentDescription = null)
            },
            onClick = { navController.navigate("disliked_songs") },
          ),
        ),
    )

    Material3SettingsGroup(
      scrollState = scrollState,
      title = "Language & region",
      items =
        buildList {
          add(
Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.content_language)),
            icon = painterResource(R.drawable.language),
            title = { Text(stringResource(R.string.content_language)) },
            description = {
              Text(
                LanguageCodeToName.getOrElse(contentLanguage) {
                  stringResource(R.string.system_default)
                },
              )
            },
            onClick = { showContentLanguageDialog = true },
          ),
          )
          add(
Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.content_country)),
            icon = painterResource(R.drawable.location_on),
            title = { Text(stringResource(R.string.content_country)) },
            description = {
              Text(
                CountryCodeToName.getOrElse(contentCountry) {
                  stringResource(R.string.system_default)
                },
              )
            },
            onClick = { showContentCountryDialog = true },
          ),
          )
          add(
Material3SettingsItem(
            isHighlighted = (highlightKey == "Suggestions Region"),
            icon = painterResource(R.drawable.globe_location_pin),
            title = { Text("Suggestions Region") },
            description = {
              Text(SuggestionRegionSlugToName.getOrElse(suggestionRegion) { "Global Charts" })
            },
            onClick = { showSuggestionSheet = true },
          ),
          )
        },
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = "Content filters",
      items =
        buildList {
          add(
Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.hide_explicit)),
            icon = painterResource(R.drawable.explicit),
            title = { Text(stringResource(R.string.hide_explicit)) },
            description = { Text(stringResource(R.string.hide_explicit_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = hideExplicit,
                onCheckedChange = onHideExplicitChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (hideExplicit) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onHideExplicitChange(!hideExplicit) },
          ),
          )
          add(
Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.hide_video_songs)),
            icon = painterResource(R.drawable.slow_motion_video),
            title = { Text(stringResource(R.string.hide_video_songs)) },
            description = { Text(stringResource(R.string.hide_video_songs_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = hideVideoSongs,
                onCheckedChange = onHideVideoSongsChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (hideVideoSongs) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onHideVideoSongsChange(!hideVideoSongs) },
          ),
          )
          add(
Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.hide_youtube_shorts)),
            icon = painterResource(R.drawable.hide_image),
            title = { Text(stringResource(R.string.hide_youtube_shorts)) },
            description = { Text(stringResource(R.string.hide_youtube_shorts_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = hideYoutubeShorts,
                onCheckedChange = onHideYoutubeShortsChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (hideYoutubeShorts) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onHideYoutubeShortsChange(!hideYoutubeShorts) },
          ),
          )
        },
    )

    Spacer(modifier = Modifier.height(16.dp))



    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.app_language),
      items =
        listOf(
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Material3SettingsItem(
              isHighlighted = (highlightKey == stringResource(R.string.app_language)),
              icon = painterResource(R.drawable.language),
              title = { Text(stringResource(R.string.app_language)) },
              description = { Text(stringResource(R.string.app_language_desc)) },
              onClick = {
                context.startActivity(
                  Intent(
                    Settings.ACTION_APP_LOCALE_SETTINGS,
                    "package:${context.packageName}".toUri(),
                  ),
                )
              },
            )
          } else {
            Material3SettingsItem(
              isHighlighted = (highlightKey == stringResource(R.string.app_language)),
              icon = painterResource(R.drawable.language),
              title = { Text(stringResource(R.string.app_language)) },
              description = {
                Text(
                  LanguageCodeToName.getOrElse(appLanguage) {
                    stringResource(R.string.system_default)
                  },
                )
              },
              onClick = { showAppLanguageDialog = true },
            )
          },
        ),
    )


    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = "Lyrics romanization",
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.lyrics_romanization)),
            icon = painterResource(R.drawable.language_korean_latin),
            title = { Text(stringResource(R.string.lyrics_romanization)) },
            description = { Text(stringResource(R.string.lyrics_romanization_desc)) },
            trailingContent = {
              AriaSwitch(
                checked =
                  lyricsRomanizeJapanese &&
                    lyricsRomanizeKorean &&
                    lyricsRomanizeChinese &&
                    lyricsRomanizeRussian,
                onCheckedChange = { checked ->
                  onLyricsRomanizeJapaneseChange(checked)
                  onLyricsRomanizeKoreanChange(checked)
                  onLyricsRomanizeChineseChange(checked)
                  onLyricsRomanizeHindiChange(checked)
                  onLyricsRomanizePunjabiChange(checked)
                  onLyricsRomanizeRussianChange(checked)
                  onLyricsRomanizeUkrainianChange(checked)
                  onLyricsRomanizeSerbianChange(checked)
                  onLyricsRomanizeBulgarianChange(checked)
                  onLyricsRomanizeBelarusianChange(checked)
                  onLyricsRomanizeKyrgyzChange(checked)
                  onLyricsRomanizeMacedonianChange(checked)
                },
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id =
                          if (lyricsRomanizeJapanese && lyricsRomanizeKorean) R.drawable.check
                          else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = {
              val checked =
                !(lyricsRomanizeJapanese &&
                  lyricsRomanizeKorean &&
                  lyricsRomanizeChinese &&
                  lyricsRomanizeRussian)
              onLyricsRomanizeJapaneseChange(checked)
              onLyricsRomanizeKoreanChange(checked)
              onLyricsRomanizeChineseChange(checked)
              onLyricsRomanizeHindiChange(checked)
              onLyricsRomanizePunjabiChange(checked)
              onLyricsRomanizeRussianChange(checked)
              onLyricsRomanizeUkrainianChange(checked)
              onLyricsRomanizeSerbianChange(checked)
              onLyricsRomanizeBulgarianChange(checked)
              onLyricsRomanizeBelarusianChange(checked)
              onLyricsRomanizeKyrgyzChange(checked)
              onLyricsRomanizeMacedonianChange(checked)
            },
          ),
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.lyrics_romanize_as_main)),
            icon = painterResource(R.drawable.language_korean_latin),
            title = { Text(stringResource(R.string.lyrics_romanize_as_main)) },
            description = { Text(stringResource(R.string.lyrics_romanize_as_main_desc)) },
            trailingContent = {
              AriaSwitch(
                checked = lyricsRomanizeAsMain,
                onCheckedChange = onLyricsRomanizeAsMainChange,
                thumbContent = {
                  Icon(
                    painter =
                      painterResource(
                        id = if (lyricsRomanizeAsMain) R.drawable.check else R.drawable.close,
                      ),
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                  )
                },
              )
            },
            onClick = { onLyricsRomanizeAsMainChange(!lyricsRomanizeAsMain) },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = "Home recommendations",
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.recommendation_source)),
            icon = painterResource(R.drawable.explore_outlined),
            title = { Text(stringResource(R.string.recommendation_source)) },
            description = {
              Text(
                when (recommendationSource) {
                  RecommendationSource.YOUTUBE ->
                    stringResource(R.string.recommendation_source_youtube)
                  RecommendationSource.SPOTIFY ->
                    stringResource(R.string.recommendation_source_spotify)
                },
              )
            },
            onClick = {
              if (recommendationSource == RecommendationSource.YOUTUBE) {
                if (spotifySpDc.isBlank()) {
                  // Cannot switch to Spotify if not logged in
                  scope.launch {
                    android.widget.Toast.makeText(
                        context,
                        R.string.spotify_recommendation_login_required,
                        android.widget.Toast.LENGTH_LONG,
                      )
                      .show()
                  }
                } else {
                  onRecommendationSourceChange(RecommendationSource.SPOTIFY)
                }
              } else {
                onRecommendationSourceChange(RecommendationSource.YOUTUBE)
              }
            },
          ),
          
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.set_quick_picks)),
            icon = painterResource(R.drawable.home_outlined),
            title = { Text(stringResource(R.string.set_quick_picks)) },
            description = {
              Text(
                when (quickPicks) {
                  QuickPicks.QUICK_PICKS -> stringResource(R.string.quick_picks)
                  QuickPicks.LAST_LISTEN -> stringResource(R.string.last_song_listened)
                },
              )
            },
            onClick = { showQuickPicksDialog = true },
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
    title = { Text(stringResource(R.string.content)) },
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
