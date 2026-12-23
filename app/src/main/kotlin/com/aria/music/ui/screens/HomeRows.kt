package com.aria.music.ui.screens

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.runtime.key
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.compose.material3.SnackbarHostState
import coil3.compose.AsyncImage
import com.aria.music.LocalPlayerConnection
import com.aria.music.R
import com.aria.music.db.entities.Playlist
import com.aria.music.db.entities.Song
import com.aria.music.extensions.toMediaItem
import com.aria.music.models.MediaMetadata
import com.aria.music.models.toMediaMetadata
import com.aria.music.playback.queues.ListQueue
import com.aria.music.playback.queues.YouTubeQueue
import com.aria.music.ui.component.LocalMenuState
import com.aria.music.ui.component.SnapLazyRow
import com.aria.music.ui.menu.SongMenu
import com.aria.music.ui.menu.YouTubeAlbumMenu
import com.aria.music.ui.menu.YouTubeArtistMenu
import com.aria.music.ui.menu.YouTubePlaylistMenu
import com.aria.music.ui.menu.YouTubeSongMenu
import com.aria.music.viewmodels.HomeViewModel
import com.aria.music.viewmodels.SpotifyHomeRow
import com.aria.music.viewmodels.SpotifyHomeTile
import com.aria.music.viewmodels.SpotifyHomeViewModel
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One tile of a Home row. Every row is built from these, so the page behind a row's arrow shows exactly the same items. */
data class HomeEntry(
  val key: String,
  val title: String,
  val subtitle: String? = null,
  val imageUrl: String? = null,
  val badge: String? = null,
  /** Section on the see-more page ("Songs", "Your Genre Mixes", ...). */
  val group: String? = null,
  val onClick: () -> Unit,
  val onLongClick: (() -> Unit)? = null,
  val onPlay: (() -> Unit)? = null,
)

enum class HomeRowStyle {
  /** Two rows of song cards (Keep Listening, Discover New Songs). */
  Compact2,
  /** Three rows of cards (Community Playlists). */
  Compact3,
  /** Square covers with a play button on them. */
  SquarePlay,
  /** Bigger square covers (playlists). */
  Cover,
  /** Round artist pictures. */
  Circle,
  /** Rounded square pictures for artists you have not played yet. */
  Artist,
  /** Wide video cards. */
  Video,
}

data class HomeRowData(
  val id: String,
  val title: String,
  val subtitle: String? = null,
  val style: HomeRowStyle,
  val entries: List<HomeEntry>,
  val playAll: (() -> Unit)? = null,
  /** Entries on Home; the page behind the arrow shows all of [entries]. */
  val homeLimit: Int = 10,
  /** Home shows these instead of the first [homeLimit] of [entries], when set. */
  val homeEntries: List<HomeEntry>? = null,
  /** Order of the sections on the see-more page. Empty: one list. */
  val groupOrder: List<String> = emptyList(),
  /** Songs get Play and Shuffle on their page. */
  val isSongList: Boolean = false,
)

fun NavController.openYtPlaylist(playlist: PlaylistItem) {
  when (val playlistId = playlist.id.removePrefix("VL")) {
    "LM" -> navigate("auto_playlist/liked")
    "SE" -> navigate("auto_playlist/downloaded")
    else -> navigate("online_playlist/$playlistId")
  }
}

private fun songMeta(s: Song) = s.toMediaMetadata()

private fun artistLine(item: SongItem) = item.artists.joinToString { it.name }

private val spotifyDaily = listOf("daily mix", "release radar", "discover weekly", "on repeat", "repeat rewind", "time capsule", "daylist", "your top songs", "rewind", "blend")
private val spotifyMoods = listOf("chill", "happy", "sad", "energy", "focus", "workout", "party", "mood", "relax", "sleep", "romance", "love", "feel good", "gym", "calm", "dance")
private val spotifyGenres = listOf("pop", "rock", "hip hop", "hip-hop", "rap", "bollywood", "indie", "electronic", "jazz", "classical", "metal", "country", "r&b", "punk", "latin", "k-pop", "lofi", "lo-fi", "soul", "folk", "edm", "house", "blues", "reggae", "punjabi", "tamil", "telugu", "desi", "alternative", "acoustic")

private fun isSpotifyMade(id: String) = id.startsWith("37i9dQZ")

private fun isSpotifyPersonal(id: String, title: String): Boolean {
  val t = title.lowercase()
  return id.startsWith("37i9dQZF1E") ||
    id.startsWith("37i9dQZEVX") ||
    (isSpotifyMade(id) && (" mix" in t || spotifyDaily.any { it in t }))
}

/** Which shelf of Spotify's Made for You page a playlist belongs on. */
/** Null for playlists that are not on Spotify's Made for You page (the "niche" leftovers are dropped). */
private fun spotifyMixGroup(title: String, artistNames: Set<String>): String? {
  val t = title.lowercase().trim()
  return when {
    spotifyDaily.any { it in t } -> "Your Daily Mixes"
    Regex("(^|\\W)('?\\d0s|(19|20)\\d0s)(\\W|$)").containsMatchIn(t) -> "Your Decade Mixes"
    spotifyMoods.any { it in t } -> "Your Mood Mixes"
    spotifyGenres.any { Regex("(^|\\W)" + Regex.escape(it) + "(\\W|$)").containsMatchIn(t) } -> "Your Genre Mixes"
    // Spotify's artist mixes are named "<Artist> Mix".
    t.endsWith(" mix") || t.removeSuffix(" mix").trim() in artistNames -> "Your Artist Mixes"
    else -> null
  }
}

private val mfyOrder =
  listOf("Your Genre Mixes", "Your Artist Mixes", "Your Decade Mixes", "Your Mood Mixes", "Your Daily Mixes")

/** Builds all 14 Home rows (full lists, empty ones included) from the view models. */
@Composable
fun rememberHomeRows(
  navController: NavController,
  snackbarHostState: SnackbarHostState,
  viewModel: HomeViewModel,
  spotifyViewModel: SpotifyHomeViewModel,
): List<HomeRowData> {
  val playerConnection = LocalPlayerConnection.current
  val menuState = LocalMenuState.current
  val haptic = LocalHapticFeedback.current
  val scope = rememberCoroutineScope()
  val database = viewModel.database

  val keepListeningSongs by viewModel.keepListeningSongs.collectAsState()
  val quickPicks by viewModel.quickPicks.collectAsState()
  val homePage by viewModel.homePage.collectAsState()
  val topLocalSongs by viewModel.topLocalSongs.collectAsState()
  val topLocalArtists by viewModel.topLocalArtists.collectAsState()
  val localPlaylists by viewModel.localUserPlaylists.collectAsState()
  val accountPlaylists by viewModel.accountPlaylists.collectAsState()
  val accountName by viewModel.accountName.collectAsState()
  val dailyDiscover by viewModel.dailyDiscover.collectAsState()
  val recommendedSongs by viewModel.recommendedSongs.collectAsState()
  val discoverSongs by viewModel.discoverSongs.collectAsState()
  val discoverArtists by viewModel.discoverArtists.collectAsState()
  val recommendedPlaylists by viewModel.recommendedPlaylists.collectAsState()
  val communityPlaylists by viewModel.communityPlaylists.collectAsState()
  val musicVideos by viewModel.musicVideos.collectAsState()
  val newReleaseSongs by viewModel.newReleaseSongs.collectAsState()
  val newReleaseAlbums by viewModel.newReleaseAlbums.collectAsState()
  val learningDay by viewModel.learningDay.collectAsState()
  val regional by com.aria.music.utils.RegionalHome.state.collectAsState()
  val notInterested by com.aria.music.utils.RecommendationFeedback.notInterestedArtists.collectAsState()
  val spotifyRows by spotifyViewModel.rows.collectAsState()
  val spotifySearched by spotifyViewModel.searchedPlaylists.collectAsState()
  // Changes each time the app opens, so the random picks differ.
  val seed = remember { Random.nextLong() }

  return remember(
    keepListeningSongs,
    quickPicks,
    homePage,
    topLocalSongs,
    topLocalArtists,
    localPlaylists,
    accountPlaylists,
    accountName,
    dailyDiscover,
    recommendedSongs,
    discoverSongs,
    discoverArtists,
    recommendedPlaylists,
    communityPlaylists,
    musicVideos,
    newReleaseSongs,
    newReleaseAlbums,
    learningDay,
    regional,
    notInterested,
    spotifyRows,
    spotifySearched,
    playerConnection,
  ) {
    val pc = playerConnection
    // "Not interested" artists stay out of the recommendation rows.
    val recommendedSongs =
      with(com.aria.music.utils.RecommendationFeedback) { recommendedSongs.withoutNotInterested(notInterested) }
    val discoverSongs =
      with(com.aria.music.utils.RecommendationFeedback) { discoverSongs.withoutNotInterested(notInterested) }
    val newReleaseSongs =
      with(com.aria.music.utils.RecommendationFeedback) { newReleaseSongs.withoutNotInterested(notInterested) }
    val regional =
      with(com.aria.music.utils.RecommendationFeedback) {
        regional.copy(
          countryCharts = regional.countryCharts.withoutNotInterested(notInterested),
          globalCharts = regional.globalCharts.withoutNotInterested(notInterested),
          trending = regional.trending.withoutNotInterested(notInterested),
          fresh = regional.fresh.withoutNotInterested(notInterested),
        )
      }
    fun play(title: String, metas: List<MediaMetadata>, start: Int = 0) {
      if (metas.isEmpty()) return
      pc?.playQueue(ListQueue(title = title, items = metas.map { it.toMediaItem() }, startIndex = start))
    }
    fun playYt(item: SongItem) {
      pc?.playQueue(
        YouTubeQueue(item.endpoint ?: WatchEndpoint(videoId = item.id), item.toMediaMetadata()),
      )
    }
    fun ytMenu(item: YTItem) {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      menuState.show {
        when (item) {
          is SongItem ->
            YouTubeSongMenu(song = item, navController = navController, onDismiss = menuState::dismiss)
          is AlbumItem ->
            YouTubeAlbumMenu(albumItem = item, navController = navController, onDismiss = menuState::dismiss)
          is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
          is PlaylistItem ->
            YouTubePlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss)
        }
      }
    }
    fun localSongMenu(song: Song) {
      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
      menuState.show {
        SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
      }
    }
    fun cantPlay() {
      scope.launch { snackbarHostState.showSnackbar("Couldn't find a playable version of this song") }
    }
    fun playSpotify(title: String, tracks: List<com.aria.music.spotify.models.SpotifyTrack>, index: Int) {
      spotifyViewModel.playTracks(
        title = title,
        tracks = tracks,
        startIndex = index,
        onQueueReady = { pc?.playQueue(it) },
        onError = ::cantPlay,
      )
    }

    fun localSongEntries(title: String, songs: List<Song>, group: String? = null): List<HomeEntry> =
      songs.mapIndexed { i, s ->
        HomeEntry(
          key = "s_" + s.id + "_" + title,
          title = s.song.title,
          subtitle = s.artists.joinToString { it.name },
          imageUrl = s.song.thumbnailUrl,
          group = group,
          onClick = { play(title, songs.map(::songMeta), i) },
          onLongClick = { localSongMenu(s) },
          onPlay = { play(title, songs.map(::songMeta), i) },
        )
      }

    fun ytSongEntries(prefix: String, songs: List<SongItem>, group: String? = null): List<HomeEntry> =
      songs.map { s ->
        HomeEntry(
          key = prefix + "_" + s.id,
          title = s.title,
          subtitle = artistLine(s),
          imageUrl = s.thumbnail,
          group = group,
          onClick = { playYt(s) },
          onLongClick = { ytMenu(s) },
          onPlay = { playYt(s) },
        )
      }

    fun spotifyTileEntry(
      tile: SpotifyHomeTile,
      tracks: List<com.aria.music.spotify.models.SpotifyTrack>,
      title: String,
      group: String? = null,
    ): HomeEntry {
      val open: () -> Unit =
        when (tile) {
          is SpotifyHomeTile.Track -> {
            { playSpotify(title, tracks, tracks.indexOfFirst { it.id == tile.track.id }.coerceAtLeast(0)) }
          }
          is SpotifyHomeTile.Playlist -> {
            {
              navController.navigate(
                "spotify_playlist/${tile.id}?title=${Uri.encode(tile.title)}&cover=${Uri.encode(tile.imageUrl.orEmpty())}",
              )
            }
          }
          is SpotifyHomeTile.Album -> {
            {
              spotifyViewModel.openAlbum(
                tile.title,
                tile.artistName,
                onFound = { navController.navigate("album/$it") },
                onError = { scope.launch { snackbarHostState.showSnackbar("Couldn't find this album") } },
              )
            }
          }
          is SpotifyHomeTile.Artist -> {
            {
              spotifyViewModel.openArtist(
                tile.title,
                onFound = { navController.navigate("artist/$it") },
                onError = { scope.launch { snackbarHostState.showSnackbar("Couldn't find this artist") } },
              )
            }
          }
        }
      return HomeEntry(
        key = tile.key + "_" + (group ?: title),
        title = tile.title,
        subtitle = tile.subtitle,
        imageUrl = tile.imageUrl,
        group = group,
        onClick = open,
        onPlay = if (tile is SpotifyHomeTile.Track) open else null,
      )
    }

    fun spotifyKind(kind: SpotifyHomeRow.Kind) =
      spotifyRows.filter { it.kind == kind }.flatMap { it.tiles }
    val spotifyFeedPlaylists =
      spotifyRows
        .filter { it.kind == SpotifyHomeRow.Kind.FEED }
        .flatMap { it.tiles }
        .filterIsInstance<SpotifyHomeTile.Playlist>()
        .distinctBy { it.id }

    // 2. Keep Listening: your 10 last played, then 10 random songs from your likes (page only).
    val keepSource = keepListeningSongs.ifEmpty { quickPicks.orEmpty() }
    val keepEntries =
      if (keepSource.isNotEmpty()) localSongEntries("Keep Listening", keepSource)
      else {
        val sec =
          homePage?.sections.orEmpty().firstOrNull {
            "quick picks" in it.title.lowercase() || "keep listening" in it.title.lowercase() ||
              "listen again" in it.title.lowercase()
          }
        ytSongEntries("kl", sec?.items.orEmpty().filterIsInstance<SongItem>())
      }

    // 3. Top Tracks: Aria's own plays; connected Spotify fills in while Aria is still learning.
    val spotifyTopTiles = spotifyKind(SpotifyHomeRow.Kind.TOP_TRACKS).filterIsInstance<SpotifyHomeTile.Track>()
    val spotifyTopTracks = spotifyTopTiles.map { it.track }
    val learning = learningDay <= 7
    val topLocalEntries = localSongEntries("Top Tracks", topLocalSongs)
    val seenTitles = HashSet<String>()
    val topEntries = buildList {
      val ariaPart = if (learning) emptyList() else topLocalEntries
      ariaPart.forEach { if (seenTitles.add(it.title.trim().lowercase())) add(it) }
      spotifyTopTiles.forEach { tile ->
        if (seenTitles.add(tile.title.trim().lowercase())) {
          add(spotifyTileEntry(tile, spotifyTopTracks, "Top Tracks"))
        }
      }
      if (learning) topLocalEntries.forEach { if (seenTitles.add(it.title.trim().lowercase())) add(it) }
    }

    // 4. Top Artists: the play button (on the page) plays that artist's top songs.
    fun playArtist(id: String, name: String) {
      scope.launch {
        val songs = database.mostPlayedSongsByArtist(id, 0L, Long.MAX_VALUE).first().take(30)
        if (songs.isNotEmpty()) play(name, songs.map(::songMeta)) else navController.navigate("artist/$id")
      }
    }
    val seenArtists = HashSet<String>()
    val localArtistEntries =
      topLocalArtists.map { a ->
        HomeEntry(
          key = "ar_" + a.id,
          title = a.title,
          imageUrl = a.thumbnailUrl,
          onClick = { navController.navigate("artist/${a.id}") },
          onPlay = { playArtist(a.id, a.title) },
        )
      }
    val spotifyArtistEntries =
      spotifyKind(SpotifyHomeRow.Kind.TOP_ARTISTS).filterIsInstance<SpotifyHomeTile.Artist>().map { t ->
        spotifyTileEntry(t, emptyList(), "Top Artists").copy(
          onPlay = {
            spotifyViewModel.openArtist(
              t.title,
              onFound = { navController.navigate("artist/$it") },
              onError = {},
            )
          },
        )
      }
    // Spotify's picture wins when the same artist is in both.
    val spotifyImages = spotifyArtistEntries.associate { it.title.trim().lowercase() to it.imageUrl }
    val topArtists = buildList {
      val spotifyFirst = learning && spotifyArtistEntries.isNotEmpty()
      val first = if (spotifyFirst) spotifyArtistEntries else localArtistEntries
      val second = if (spotifyFirst) localArtistEntries else spotifyArtistEntries
      (first + second).forEach {
        if (seenArtists.add(it.title.trim().lowercase())) {
          add(it.copy(imageUrl = spotifyImages[it.title.trim().lowercase()] ?: it.imageUrl))
        }
      }
    }

    // 5. Your Playlists: only ones you made, in Aria, YouTube Music and Spotify. 5 newest, 5 random.
    val localEntries =
      localPlaylists.map { p: Playlist ->
        HomeEntry(
          key = "pl_" + p.id,
          title = p.playlist.name,
          subtitle = "${p.songCount} songs",
          imageUrl = p.playlist.thumbnailUrl ?: p.songThumbnails.firstOrNull { it != null },
          onClick = { navController.navigate("local_playlist/${p.id}") },
        )
      }
    val ytMineEntries =
      accountPlaylists.orEmpty()
        .filter { p ->
          // Saved playlists carry somebody else's name; yours carry yours (or none).
          val author = p.author?.name?.trim().orEmpty()
          p.id != "LM" && p.id != "SE" && !p.isPodcast &&
            (author.isEmpty() || author.equals(accountName.trim(), ignoreCase = true))
        }
        .map { p ->
          HomeEntry(
            key = "ypl_" + p.id,
            title = p.title,
            subtitle = p.songCountText,
            imageUrl = p.thumbnail,
            onClick = { navController.openYtPlaylist(p) },
            onLongClick = { ytMenu(p) },
          )
        }
    val spotifyMineEntries =
      spotifyKind(SpotifyHomeRow.Kind.PLAYLISTS).filterIsInstance<SpotifyHomeTile.Playlist>().map {
        spotifyTileEntry(it, emptyList(), "Your Playlists").copy(subtitle = null)
      }
    val pools = listOf(localEntries, ytMineEntries, spotifyMineEntries)
    val recent = mutableListOf<HomeEntry>()
    run {
      var i = 0
      while (recent.size < 5 && pools.any { i < it.size }) {
        pools.forEach { p -> if (recent.size < 5) p.getOrNull(i)?.let { recent.add(it) } }
        i++
      }
    }
    val allMine = pools.flatten()
    val yourPlaylists =
      recent + allMine.filterNot { it in recent }.shuffled(Random(seed)).take(5)
    // The page lists all of them, newest sources first.
    val yourPlaylistsPage = recent + allMine.filterNot { it in recent }

    // 6. Made for You (Spotify): Spotify's own personal mixes, in the shelves of its Made for You page.
    val artistNames =
      (topLocalArtists.map { it.title } +
          spotifyKind(SpotifyHomeRow.Kind.TOP_ARTISTS).map { it.title })
        .map { it.lowercase() }
        .toSet()
    val spotifyMfy =
      spotifyFeedPlaylists
        .filter { isSpotifyPersonal(it.id, it.title) }
        .mapNotNull { t ->
          val g = spotifyMixGroup(t.title, artistNames) ?: return@mapNotNull null
          spotifyTileEntry(t, emptyList(), t.title, g)
        }
    val spotifyMfyPage =
      spotifyMfy.sortedBy { mfyOrder.indexOf(it.group).let { i -> if (i < 0) 99 else i } }

    // 7. Made for You (YouTube Music): "Mixed for you"; never Liked Music or Episodes.
    val ytSections = homePage?.sections.orEmpty()
    android.util.Log.d("AriaHome", "YouTube home sections: " + ytSections.joinToString { it.title + "(" + it.items.size + ")" })
    val ytMfy =
      ytSections
        .flatMap { sec ->
          val t = sec.title.lowercase()
          val titled =
            "mix" in t || "made for" in t || "radio" in t || "station" in t || "discover" in t ||
              "replay" in t || "for you" in t || "daily" in t
          sec.items.filterIsInstance<PlaylistItem>().filter { titled || it.id.startsWith("RDTMAK5uy_") }
        }
        .filterNot { it.id == "LM" || it.id == "SE" || it.isPodcast }
        .distinctBy { it.id }
        .map { p ->
          HomeEntry(
            key = "mfy_" + p.id,
            title = p.title,
            subtitle = p.author?.name,
            imageUrl = p.thumbnail,
            onClick = { navController.openYtPlaylist(p) },
            onLongClick = { ytMenu(p) },
          )
        }

    // 8. Recommended Songs: from your taste profile, YouTube and Spotify mixed, no source shown.
    val ytRec =
      recommendedSongs.ifEmpty {
        dailyDiscover.orEmpty().map { it.recommendation }.filterIsInstance<SongItem>().distinctBy { it.id }
      }
    val spotifyRecTiles =
      spotifyKind(SpotifyHomeRow.Kind.RECOMMENDED).filterIsInstance<SpotifyHomeTile.Track>()
    val spotifyRecTracks = spotifyRecTiles.map { it.track }
    val recSongs = buildList {
      val a = ytSongEntries("rec", ytRec)
      val b = spotifyRecTiles.map { spotifyTileEntry(it, spotifyRecTracks, "Recommended Songs") }
      for (i in 0 until maxOf(a.size, b.size)) {
        a.getOrNull(i)?.let { add(it) }
        b.getOrNull(i)?.let { add(it) }
      }
    }

    // 9. Recommended Playlists: made by YouTube Music and Spotify themselves.
    fun ytPlaylistEntry(p: PlaylistItem, sub: String?) =
      HomeEntry(
        key = "rp_" + p.id,
        title = p.title,
        subtitle = sub,
        imageUrl = p.thumbnail,
        onClick = { navController.openYtPlaylist(p) },
        onLongClick = { ytMenu(p) },
      )
    val ytRecPl = recommendedPlaylists.map { ytPlaylistEntry(it, "YouTube Music") }
    val spRecPl =
      (spotifyFeedPlaylists + spotifySearched)
        .distinctBy { it.id }
        .filter { isSpotifyMade(it.id) && !isSpotifyPersonal(it.id, it.title) }
        .map { spotifyTileEntry(it, emptyList(), "Recommended Playlists").copy(subtitle = "Spotify") }
    val recPlaylists = buildList {
      for (i in 0 until maxOf(ytRecPl.size, spRecPl.size)) {
        ytRecPl.getOrNull(i)?.let { add(it) }
        spRecPl.getOrNull(i)?.let { add(it) }
      }
    }

    // 10. Discover New Songs
    val discSongs = ytSongEntries("disc", discoverSongs)

    // 11. Discover New Artists: the play button (on the page) starts that artist's radio.
    val discArtists =
      discoverArtists.map { a ->
        HomeEntry(
          key = "da_" + a.id,
          title = a.title,
          subtitle = "Artist",
          imageUrl = a.thumbnail,
          onClick = { navController.navigate("artist/${a.id}") },
          onLongClick = { ytMenu(a) },
          onPlay = {
            val endpoint = a.radioEndpoint ?: a.shuffleEndpoint ?: a.playEndpoint
            if (endpoint != null) pc?.playQueue(YouTubeQueue(endpoint))
            else navController.navigate("artist/${a.id}")
          },
        )
      }

    // 12. New Releases: songs first (30), then albums (15).
    val nrSongs = ytSongEntries("nrs", newReleaseSongs.take(30), "Songs")
    val ytAlbums =
      newReleaseAlbums.map { a ->
        HomeEntry(
          key = "nra_" + a.id,
          title = a.title,
          subtitle = "Album • " + a.artists.orEmpty().joinToString { it.name },
          imageUrl = a.thumbnail,
          group = "Albums",
          onClick = { navController.navigate("album/${a.browseId}") },
          onLongClick = { ytMenu(a) },
        )
      }
    val nrAlbums = ytAlbums.take(15)
    val newReleases = nrSongs + nrAlbums
    val newReleasesHome = nrSongs.take(10) + nrAlbums.take(5)

    // 13. Community Playlists: made by people.
    val ytCommunity =
      communityPlaylists.map { p ->
        ytPlaylistEntry(p, listOfNotNull(p.author?.name?.let { "by $it" }, p.songCountText).joinToString(" • "))
      }
    val spCommunity =
      spotifySearched
        .filter { !isSpotifyMade(it.id) }
        .map { spotifyTileEntry(it, emptyList(), "Community Playlists").copy(subtitle = it.subtitle?.let { o -> "by $o" }) }
    val community = buildList {
      for (i in 0 until maxOf(ytCommunity.size, spCommunity.size)) {
        ytCommunity.getOrNull(i)?.let { add(it) }
        spCommunity.getOrNull(i)?.let { add(it) }
      }
    }

    // 14. Music Videos: tapping one plays the video itself (the player's video screen).
    val videos =
      musicVideos.map { v ->
        HomeEntry(
          key = "mv_" + v.id,
          title = v.title,
          subtitle = artistLine(v),
          imageUrl = v.thumbnail,
          badge = v.duration?.takeIf { it > 0 }?.let { "%d:%02d".format(it / 60, it % 60) },
          onClick = {
            playYt(v)
            navController.navigate("podcast_video") { launchSingleTop = true }
          },
          onLongClick = { ytMenu(v) },
        )
      }

    // Area rows: all YouTube Music, so they fill Home even without a login.
    val placeName = regional.state?.takeIf { it.isNotBlank() } ?: regional.countryName
    val regionTrendingEntries = ytSongEntries("rt", regional.trending)
    val regionChartEntries = ytSongEntries("rc", regional.countryCharts)
    val globalChartEntries = ytSongEntries("gc", regional.globalCharts)
    val regionNewEntries = ytSongEntries("rn", regional.fresh)

    fun songsPlayAll(title: String, songs: List<Song>) = { play(title, songs.map(::songMeta)) }
    fun ytPlayAll(title: String, songs: List<SongItem>) = { play(title, songs.map { it.toMediaMetadata() }) }

    listOf(
      HomeRowData("region_trending", "Trending in ${placeName ?: "your area"}", null, HomeRowStyle.SquarePlay,
        regionTrendingEntries, playAll = ytPlayAll("Trending", regional.trending), homeLimit = 20, isSongList = true),
      HomeRowData("region_charts", "Top songs in ${regional.countryName ?: "your country"}", "YouTube Music charts",
        HomeRowStyle.SquarePlay, regionChartEntries,
        playAll = ytPlayAll("Country charts", regional.countryCharts), homeLimit = 20, isSongList = true),
      HomeRowData("global_charts", "Top songs worldwide", "YouTube Music global charts", HomeRowStyle.SquarePlay,
        globalChartEntries, playAll = ytPlayAll("Global charts", regional.globalCharts), homeLimit = 20,
        isSongList = true),
      HomeRowData("region_new", "New in ${placeName ?: "your area"}", null, HomeRowStyle.SquarePlay,
        regionNewEntries, playAll = ytPlayAll("New songs", regional.fresh), homeLimit = 20, isSongList = true),
      HomeRowData(
        "keep_listening", "Keep Listening", null, HomeRowStyle.Compact2, keepEntries,
        playAll = if (keepSource.isNotEmpty()) songsPlayAll("Keep Listening", keepSource) else null,
        homeLimit = 10, isSongList = true,
      ),
      HomeRowData(
        "top_tracks", "Your Top Tracks", null, HomeRowStyle.SquarePlay, topEntries.take(50),
        playAll = {
          if (!learning && topLocalSongs.isNotEmpty()) play("Top Tracks", topLocalSongs.map(::songMeta))
          else if (spotifyTopTracks.isNotEmpty()) playSpotify("Top Tracks", spotifyTopTracks, 0)
          else if (topLocalSongs.isNotEmpty()) play("Top Tracks", topLocalSongs.map(::songMeta))
        },
        homeLimit = 25, isSongList = true,
      ),
      HomeRowData("top_artists", "Your Top Artists", null, HomeRowStyle.Circle, topArtists.take(30), homeLimit = 15),
      HomeRowData("your_playlists", "Your Playlists", null, HomeRowStyle.SquarePlay, yourPlaylistsPage,
        homeEntries = yourPlaylists, homeLimit = 10),
      HomeRowData("mfy_spotify", "Made for You (Spotify)", null, HomeRowStyle.Cover, spotifyMfyPage,
        homeEntries = spotifyMfy.shuffled(Random(seed)).take(10), homeLimit = 10, groupOrder = mfyOrder),
      HomeRowData("mfy_youtube", "Made for You (Youtube Music)", null, HomeRowStyle.Cover, ytMfy,
        homeEntries = ytMfy.shuffled(Random(seed)).take(10), homeLimit = 10),
      HomeRowData("rec_songs", "Recommended Songs", null, HomeRowStyle.SquarePlay, recSongs,
        playAll = {
          if (ytRec.isNotEmpty()) play("Recommended Songs", ytRec.map { it.toMediaMetadata() })
          else if (spotifyRecTracks.isNotEmpty()) playSpotify("Recommended Songs", spotifyRecTracks, 0)
        }, homeLimit = 15, isSongList = true),
      HomeRowData("rec_playlists", "Recommended Playlists", null, HomeRowStyle.Cover, recPlaylists, homeLimit = 10),
      HomeRowData("discover_songs", "Discover New Songs", "Songs you have never played", HomeRowStyle.Compact2,
        discSongs, playAll = ytPlayAll("Discover New Songs", discoverSongs), homeLimit = 10, isSongList = true),
      HomeRowData("discover_artists", "Discover New Artists", null, HomeRowStyle.Artist, discArtists, homeLimit = 10),
      HomeRowData("new_releases", "New Releases", null, HomeRowStyle.SquarePlay, newReleases,
        playAll = ytPlayAll("New Releases", newReleaseSongs.take(30)),
        homeEntries = newReleasesHome, homeLimit = 15, groupOrder = listOf("Songs", "Albums"), isSongList = true),
      HomeRowData("community", "Community Playlists", null, HomeRowStyle.Compact3, community, homeLimit = 6),
      HomeRowData("music_videos", "Music Videos for You", null, HomeRowStyle.Video, videos, homeLimit = 10),
    )
  }
}

// ---- UI ----

@Composable
fun HomeRowTitle(
  title: String,
  subtitle: String?,
  onPlayAll: (() -> Unit)?,
  onSeeMore: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    modifier =
      modifier
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Horizontal))
        .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      subtitle?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    onPlayAll?.let { RoundTitleButton(R.drawable.play, "Play all", it) }
    onSeeMore?.let { RoundTitleButton(R.drawable.arrow_forward, "See more", it) }
  }
}

@Composable
private fun RoundTitleButton(icon: Int, description: String, onClick: () -> Unit) {
  FilledIconButton(
    onClick = onClick,
    colors =
      IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
      ),
    modifier = Modifier.size(36.dp),
  ) {
    Icon(painterResource(icon), contentDescription = description, modifier = Modifier.size(20.dp))
  }
}

/** A cover with a title under it. [circle] for artists; [play] draws the play button on it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeTile(
  entry: HomeEntry,
  size: Dp,
  circle: Boolean = false,
  rounded: Dp = 12.dp,
  modifier: Modifier = Modifier,
) {
  val shape = if (circle) CircleShape else RoundedCornerShape(rounded)
  Column(
    horizontalAlignment = if (circle) Alignment.CenterHorizontally else Alignment.Start,
    modifier =
      modifier
        .width(size + 16.dp)
        .clip(RoundedCornerShape(12.dp))
        .combinedClickable(onClick = entry.onClick, onLongClick = entry.onLongClick)
        .padding(8.dp),
  ) {
    Box(modifier = Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
      AsyncImage(
        model = entry.imageUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      if (entry.onPlay != null && !circle) {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.align(if (circle) Alignment.BottomEnd else Alignment.Center)
              .padding(if (circle) 2.dp else 0.dp)
              .size(if (circle) 32.dp else 36.dp)
              .clip(CircleShape)
              .background(
                if (circle) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.55f),
              )
              .clickable(onClick = entry.onPlay),
        ) {
          Icon(
            painter = painterResource(R.drawable.play),
            contentDescription = "Play",
            tint = if (circle) MaterialTheme.colorScheme.onPrimary else Color.White,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = entry.title,
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Bold,
      maxLines = if (circle) 1 else 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = if (circle) TextAlign.Center else TextAlign.Start,
      modifier = Modifier.fillMaxWidth(),
    )
    entry.subtitle?.let {
      Text(
        text = it,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

/** A small card: picture on the left, title and artist beside it. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeCompactItem(entry: HomeEntry, width: Dp, modifier: Modifier = Modifier) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier =
      modifier
        .width(width)
        .height(56.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .combinedClickable(onClick = entry.onClick, onLongClick = entry.onLongClick),
  ) {
    AsyncImage(
      model = entry.imageUrl,
      contentDescription = null,
      contentScale = ContentScale.Crop,
      modifier = Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
    Column(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
      Text(
        text = entry.title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      entry.subtitle?.let {
        Text(
          text = it,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeVideoTile(entry: HomeEntry, modifier: Modifier = Modifier) {
  Column(
    modifier =
      modifier
        .width(248.dp)
        .clip(RoundedCornerShape(12.dp))
        .combinedClickable(onClick = entry.onClick, onLongClick = entry.onLongClick)
        .padding(8.dp),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .aspectRatio(16f / 9f)
          .clip(RoundedCornerShape(16.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
      AsyncImage(
        model = entry.imageUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
      )
      Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.align(Alignment.Center).size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
      ) {
        Icon(painterResource(R.drawable.play), null, tint = Color.White, modifier = Modifier.size(22.dp))
      }
      entry.badge?.let {
        Text(
          text = it,
          color = Color.White,
          style = MaterialTheme.typography.labelSmall,
          modifier =
            Modifier.align(Alignment.BottomEnd)
              .padding(8.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(Color.Black.copy(alpha = 0.65f))
              .padding(horizontal = 6.dp, vertical = 2.dp),
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(entry.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    entry.subtitle?.let {
      Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
  }
}

/** The scrolling body of one row, in the look [HomeRowData.style] asks for. */
@Composable
fun HomeRowBody(row: HomeRowData, entries: List<HomeEntry>, modifier: Modifier = Modifier) {
  val pad = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal).asPaddingValues()
  val n = entries.size
  if (n == 0) return
  key(n, row.id) {
    when (row.style) {
      HomeRowStyle.Compact2, HomeRowStyle.Compact3 -> {
        val rows = if (row.style == HomeRowStyle.Compact2) 2 else 3
        val width = if (row.style == HomeRowStyle.Compact2) 260.dp else 300.dp
        val state = rememberLazyGridState()
        LazyHorizontalGrid(
          state = state,
          rows = GridCells.Fixed(rows),
          contentPadding = PaddingValues(horizontal = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          modifier = modifier.fillMaxWidth().height((56 * rows + 8 * (rows - 1)).dp),
        ) {
          items(n) { HomeCompactItem(entries[it], width) }
        }
      }
      else -> {
        val state = rememberLazyListState()
        LazyRow(
          state = state,
          contentPadding = pad,
          flingBehavior = rememberSnapFlingBehavior(state),
          modifier = modifier,
        ) {
          items(n) { i ->
            val e = entries[i]
            when (row.style) {
              HomeRowStyle.Video -> HomeVideoTile(e)
              HomeRowStyle.Circle -> HomeTile(e, 112.dp, circle = true)
              HomeRowStyle.Cover -> HomeTile(e, 148.dp)
              HomeRowStyle.Artist -> HomeTile(e, 112.dp, rounded = 20.dp)
              else -> HomeTile(e, 112.dp)
            }
          }
        }
      }
    }
  }
}
