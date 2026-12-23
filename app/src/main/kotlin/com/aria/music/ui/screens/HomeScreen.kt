package com.aria.music.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.aria.app.utils.hapticScrollEdge
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.LocalPlayerConnection
import com.aria.music.models.toMediaMetadata
import com.aria.music.playback.queues.YouTubeQueue
import com.aria.music.ui.component.DiscCarousel
import com.aria.music.ui.component.DiscItem
import com.aria.music.ui.component.LocalMenuState
import com.aria.music.ui.menu.YouTubeSongMenu
import com.aria.music.utils.rememberPreference
import com.aria.music.viewmodels.HomeViewModel
import kotlinx.coroutines.launch
import com.aria.music.viewmodels.SpotifyHomeRow
import com.aria.music.ui.component.glassCard
import com.aria.music.viewmodels.SpotifyHomeViewModel

/** The Wrapped window: monthly on days 1-5, yearly through December; hidden once it has been made. */
@Composable
private fun WrappedWindowCard(
  navController: NavController,
  database: com.aria.music.db.MusicDatabase,
  modifier: Modifier = Modifier,
) {
  val context = androidx.compose.ui.platform.LocalContext.current
  val hasHistory by
    androidx.compose.runtime.produceState(false) {
      value =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
          runCatching {
              database.openHelper.readableDatabase.query("SELECT COUNT(1) FROM event").use {
                it.moveToFirst() && it.getInt(0) >= 10
              }
            }
            .getOrDefault(false)
        }
    }
  if (!hasHistory) return
  val today = remember { java.time.LocalDate.now() }
  val made =
    remember {
      context
        .getSharedPreferences("aria_wrapped", android.content.Context.MODE_PRIVATE)
        .getStringSet("made", emptySet())
        .orEmpty()
    }
  val locale = java.util.Locale.ENGLISH
  val yearly = today.monthValue == 12 && "Y-${today.year}" !in made
  val prevMonth = java.time.YearMonth.from(today).minusMonths(1)
  val monthly = today.dayOfMonth <= 5 && "M-$prevMonth" !in made
  if (!yearly && !monthly) return
  val eyebrow = if (yearly) "ARIA WRAPPED" else "MONTHLY WRAPPED"
  val headline =
    if (yearly) "Your ${today.year} is ready"
    else
      "${prevMonth.month.getDisplayName(java.time.format.TextStyle.FULL, locale)} ${prevMonth.year}"
  val sub =
    if (yearly) "Make it any time until 31 December. After that it stays on Stats to view and share."
    else
      "Open until 5 ${today.month.getDisplayName(java.time.format.TextStyle.FULL, locale)}. After that it stays on Stats."
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(24.dp))
        .background(MaterialTheme.colorScheme.primaryContainer)
        .clickable { navController.navigate("wrapped") }
        .padding(16.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        eyebrow,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        fontWeight = FontWeight.Bold,
      )
      Text(
        headline,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Text(
        sub,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
      )
    }
    Spacer(Modifier.width(12.dp))
    Text(
      if (yearly) "Open Wrapped" else "Open",
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onPrimary,
      modifier =
        Modifier.clip(CircleShape)
          .background(MaterialTheme.colorScheme.primary)
          .padding(horizontal = 16.dp, vertical = 10.dp),
    )
  }
}

@OptIn(
  ExperimentalFoundationApi::class,
  ExperimentalMaterial3Api::class,
)
@Composable
fun HomeScreen(
  navController: NavController,
  snackbarHostState: SnackbarHostState,
  viewModel: HomeViewModel = hiltViewModel(),
  spotifyViewModel: SpotifyHomeViewModel = hiltViewModel(),
) {
  val menuState = LocalMenuState.current
  val playerConnection = LocalPlayerConnection.current ?: return
  val haptic = LocalHapticFeedback.current

  val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
  val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
  val heroSongs by viewModel.heroSongs.collectAsState()
  val isRefreshing by viewModel.isRefreshing.collectAsState()
  val (homeLayoutRaw) = rememberPreference(com.aria.music.constants.HomeLayoutKey, "")
  val pullRefreshState = rememberPullToRefreshState()
  val lazyListState = rememberLazyListState()

  val backStackEntry by navController.currentBackStackEntryAsState()
  val scrollToTop =
    backStackEntry?.savedStateHandle?.getStateFlow("scrollToTop", false)?.collectAsState()
  LaunchedEffect(scrollToTop?.value) {
    if (scrollToTop?.value == true) {
      lazyListState.animateScrollToItem(0)
      backStackEntry?.savedStateHandle?.set("scrollToTop", false)
    }
  }

  NetworkReload(onReload = viewModel::refresh)
  val isOffline = com.aria.music.ui.component.rememberIsOffline()

  val rows = rememberHomeRows(navController, snackbarHostState, viewModel, spotifyViewModel)

  // The area rows are for people who have not signed in. After a YouTube Music or Spotify login,
  // Home goes back to the usual personal layout.
  val (ytCookie, _) =
    rememberPreference(com.aria.music.constants.InnerTubeCookieKey, "")
  val ytLoggedIn = remember(ytCookie) { "SAPISID" in com.music.innertube.utils.parseCookieString(ytCookie) }
  val spotifyIn by spotifyViewModel.isLoggedIn.collectAsState()
  val areaHome = !ytLoggedIn && spotifyIn != true
  val areaRowIds = remember { setOf("region_trending", "region_charts", "global_charts", "region_new") }

  // Area rows: country and global charts and songs for the user's state. Location is optional.
  val regionContext = LocalContext.current
  val regionScope = androidx.compose.runtime.rememberCoroutineScope()
  var hasLocation by remember { androidx.compose.runtime.mutableStateOf(com.aria.music.utils.RegionalHome.hasLocationPermission(regionContext)) }
  var locationPromptHidden by remember { androidx.compose.runtime.mutableStateOf(com.aria.music.utils.RegionalHome.isPromptHidden(regionContext)) }
  val locationLauncher =
    androidx.activity.compose.rememberLauncherForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
      hasLocation = granted
      regionScope.launch { com.aria.music.utils.RegionalHome.ensureLoaded(regionContext, force = true) }
    }
  LaunchedEffect(areaHome) { if (areaHome) com.aria.music.utils.RegionalHome.ensureLoaded(regionContext) }
  // Spotify's top artists help the taste engine while Aria is still learning.
  val spotifyRowsState by spotifyViewModel.rows.collectAsState()
  // Artists marked "Interested" in the player menu pull the recommendations towards them.
  val interestedArtists by com.aria.music.utils.RecommendationFeedback.interestedArtists.collectAsState()
  LaunchedEffect(spotifyRowsState, interestedArtists) {
    val names =
      (spotifyRowsState
          .filter { it.kind == com.aria.music.viewmodels.SpotifyHomeRow.Kind.TOP_ARTISTS }
          .flatMap { it.tiles }
          .map { it.title } + interestedArtists)
        .distinct()
    if (names.isNotEmpty()) viewModel.setExternalArtists(names)
  }
  val topLocalForSearch by viewModel.topLocalArtists.collectAsState()
  LaunchedEffect(spotifyRowsState, topLocalForSearch) {
    val names =
      (topLocalForSearch.take(6).map { it.title } +
          spotifyRowsState
            .filter { it.kind == com.aria.music.viewmodels.SpotifyHomeRow.Kind.TOP_ARTISTS }
            .flatMap { it.tiles }
            .take(6)
            .map { it.title })
        .distinct()
        .take(5)
    if (names.isNotEmpty() && spotifyRowsState.isNotEmpty()) spotifyViewModel.searchPlaylists(names)
  }
  // Customise Home: which rows show and in what order. The Disc Carousel is row "disc".
  val spotifyLoggedIn by spotifyViewModel.isLoggedIn.collectAsState()
  val homeLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
  androidx.compose.runtime.DisposableEffect(homeLifecycleOwner) {
    val observer =
      androidx.lifecycle.LifecycleEventObserver { _, event ->
        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) spotifyViewModel.recheckLogin()
      }
    homeLifecycleOwner.lifecycle.addObserver(observer)
    onDispose { homeLifecycleOwner.lifecycle.removeObserver(observer) }
  }
  val (connectHidden, setConnectHidden) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.SpotifyConnectHiddenKey, false)
  val layout = remember(homeLayoutRaw) { HomeLayout.parse(homeLayoutRaw) }
  val enabled = remember(layout) { layout.filter { it.enabled }.map { it.id }.toSet() }
  val order = remember(layout) { layout.mapIndexed { i, e -> e.id to i }.toMap() }
  val orderedIds =
    remember(layout) { layout.filter { it.enabled }.map { it.id } }

  PullToRefreshBox(
    state = pullRefreshState,
    isRefreshing = isRefreshing,
    onRefresh = {
      viewModel.refresh()
      spotifyViewModel.refresh()
    },
    indicator = {
      com.aria.music.ui.component.AriaLoadingIndicator(
        state = pullRefreshState,
        isRefreshing = isRefreshing,
        modifier =
          Modifier.align(Alignment.TopCenter)
            .padding(LocalPlayerAwareWindowInsets.current.asPaddingValues()),
      )
    },
  ) {
    LazyColumn(
      state = lazyListState,
      modifier = Modifier.hapticScrollEdge(lazyListState),
      contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
    ) {
      if (isOffline) {
        item(key = "offline_banner") {
          com.aria.music.ui.component.OfflineBanner(
            onRetry = {
              viewModel.refresh()
              spotifyViewModel.refresh()
            },
            modifier = Modifier.animateItem(),
          )
        }
      }
      if (areaHome && !hasLocation && !locationPromptHidden) {
        item(key = "location_prompt") {
          LocationPromptCard(
            onAllow = { locationLauncher.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) },
            onNotNow = {
              com.aria.music.utils.RegionalHome.hidePrompt(regionContext)
              locationPromptHidden = true
            },
            modifier = Modifier.animateItem(),
          )
        }
      }
      item(key = "wrapped_window") { WrappedWindowCard(navController, viewModel.database, Modifier.animateItem()) }

      orderedIds.forEach { id ->
        if (id in areaRowIds && !areaHome) return@forEach
        if (id == "disc") {
          val songs = heroSongs.take(10)
          if (songs.isNotEmpty()) {
            item(key = "hero_carousel") {
              val discItems =
                remember(songs) {
                  songs.map { s ->
                    DiscItem(
                      id = s.id,
                      title = s.title,
                      subtitle = s.artists.joinToString { it.name },
                      thumbnailUrl = s.thumbnail,
                    )
                  }
                }
              DiscCarousel(
                items = discItems,
                playingId = mediaMetadata?.id,
                isPlaying = isPlaying,
                onPlay = { disc ->
                  val songItem = songs.firstOrNull { it.id == disc.id } ?: return@DiscCarousel
                  // The disc only ever starts its song; it never pauses anything.
                  if (disc.id == mediaMetadata?.id) {
                    if (!isPlaying) playerConnection.togglePlayPause()
                  } else {
                    playerConnection.playQueue(YouTubeQueue.radio(songItem.toMediaMetadata()))
                  }
                },
                onLongPress = { disc ->
                  val songItem = songs.firstOrNull { it.id == disc.id } ?: return@DiscCarousel
                  haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  menuState.show {
                    YouTubeSongMenu(
                      song = songItem,
                      navController = navController,
                      onDismiss = menuState::dismiss,
                    )
                  }
                },
                modifier =
                  Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp)
                    .animateItem()
                    .glassCard(RoundedCornerShape(32.dp)),
              )
            }
          }
        } else {
          if (id == "mfy_spotify" && spotifyLoggedIn == false && !connectHidden) {
            item(key = "spotify_connect") {
              SpotifyConnectCard(
                onConnect = { navController.navigate("settings/spotify_login") },
                onNotNow = { setConnectHidden(true) },
                modifier = Modifier.animateItem(),
              )
            }
          }
          val row = rows.firstOrNull { it.id == id } ?: return@forEach
          if (row.entries.isEmpty()) return@forEach
          item(key = "${id}_title") {
            HomeRowTitle(
              title = row.title,
              subtitle = row.subtitle,
              onPlayAll = row.playAll.takeIf { row.entries.isNotEmpty() },
              onSeeMore =
                if (row.entries.isNotEmpty()) {
                  { navController.navigate("home_row/$id") }
                } else null,
              modifier = Modifier.animateItem(),
            )
          }
          item(key = "${id}_body") {
            HomeRowBody(row, row.homeEntries ?: row.entries.take(row.homeLimit), Modifier.animateItem())
          }
        }
      }
      item(key = "home_end") { Spacer(Modifier.height(16.dp)) }
    }
  }
}

/** Asks once for the approximate location so Home can show music for the user's state and country. */
@Composable
private fun LocationPromptCard(onAllow: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
  val shape = RoundedCornerShape(22.dp)
  androidx.compose.foundation.layout.Column(
    modifier = modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth().glassCard(shape).padding(18.dp),
  ) {
    Text("Music from your area", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
      "Allow approximate location to see trending songs and charts for your state and country. " +
        "It is only used on this phone to pick the region. Without it, Aria uses your SIM or phone region.",
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(14.dp))
    androidx.compose.material3.Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().height(48.dp)) {
      Text("Allow location", fontWeight = FontWeight.Bold)
    }
    androidx.compose.material3.TextButton(onClick = onNotNow, modifier = Modifier.align(Alignment.CenterHorizontally)) {
      Text("Not now", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}

/** Shown in place of the Spotify rows until Spotify is connected. "Not now" hides it until Customise Home is opened. */
@Composable
private fun SpotifyConnectCard(onConnect: () -> Unit, onNotNow: () -> Unit, modifier: Modifier = Modifier) {
  val shape = RoundedCornerShape(22.dp)
  androidx.compose.foundation.layout.Column(
    modifier =
      modifier
        .padding(horizontal = 16.dp, vertical = 12.dp)
        .fillMaxWidth()
        .glassCard(shape)
        .padding(18.dp),
  ) {
    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
      androidx.compose.foundation.layout.Box(
        modifier =
          Modifier.size(48.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(androidx.compose.ui.graphics.Color(0xFF1DB954)),
      )
      Spacer(Modifier.width(14.dp))
      androidx.compose.foundation.layout.Column {
        Text("Add Spotify to Home", style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        Text(
          "Jump back in, Daily Mixes, your playlists and new releases",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Spacer(Modifier.height(16.dp))
    androidx.compose.material3.Button(
      onClick = onConnect,
      modifier = Modifier.fillMaxWidth().height(48.dp),
      colors =
        androidx.compose.material3.ButtonDefaults.buttonColors(
          containerColor = androidx.compose.ui.graphics.Color(0xFF1DB954),
          contentColor = androidx.compose.ui.graphics.Color(0xFF06210F),
        ),
    ) {
      Text("Connect Spotify", fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
    androidx.compose.material3.TextButton(onClick = onNotNow, modifier = Modifier.align(Alignment.CenterHorizontally)) {
      Text("Not now", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
