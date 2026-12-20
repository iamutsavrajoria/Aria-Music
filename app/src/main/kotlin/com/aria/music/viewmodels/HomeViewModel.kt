package com.aria.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aria.app.spotify.LoadSpotifyRecommendationsUseCase
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.Artist
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterPodcasts
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.ExplorePage
import com.music.innertube.pages.HomePage
import com.music.innertube.utils.completed
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import com.aria.music.R
import com.aria.music.constants.BlockedArtistsKey
import com.aria.music.constants.DislikedSongsKey
import com.aria.music.constants.HideExplicitKey
import com.aria.music.constants.HideVideoSongsKey
import com.aria.music.constants.HideYoutubeShortsKey
import com.aria.music.constants.InnerTubeCookieKey
import com.aria.music.constants.QuickPicks
import com.aria.music.constants.QuickPicksKey
import com.aria.music.constants.RecommendationSource
import com.aria.music.constants.RecommendationSourceKey
import com.aria.music.constants.ShowHomeHeroCarouselKey
import com.aria.music.constants.SongSortType
import com.aria.music.db.MusicDatabase
import com.aria.music.db.entities.Album
import com.aria.music.db.entities.LocalItem
import com.aria.music.db.entities.Song
import com.aria.music.db.entities.SpeedDialItem
import com.aria.music.extensions.filterVideoSongs
import com.aria.music.extensions.toEnum
import com.aria.music.models.SimilarRecommendation
import com.aria.music.utils.PodcastProgress
import com.aria.music.utils.SyncUtils
import com.aria.music.utils.dataStore
import com.aria.music.utils.filterQuickPickSongs
import com.aria.music.utils.get
import com.aria.music.utils.reportException
import com.aria.music.utils.selectHeroCarouselSongs
import com.aria.music.utils.toCarouselSong
import com.aria.music.utils.isPodcastEpisode
import com.aria.music.utils.isPodcastShow
import javax.inject.Inject
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

data class DailyDiscoverItem(
  val seed: Song,
  val recommendation: YTItem,
  val relatedEndpoint: BrowseEndpoint?,
)


@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel
@Inject
constructor(
  @ApplicationContext val context: Context,
  val database: MusicDatabase,
  val syncUtils: SyncUtils,
  val loadSpotifyRecommendationsUseCase: LoadSpotifyRecommendationsUseCase,
  private val tasteEngine: com.aria.music.taste.TasteEngine,
) : ViewModel() {
  val isRefreshing = MutableStateFlow(false)
  val isLoading = MutableStateFlow(false)

  private val quickPicksEnum =
    context.dataStore.data
      .map {
        (try {
            it[QuickPicksKey]
          } catch (e: Exception) {
            null
          })
          .toEnum(QuickPicks.QUICK_PICKS)
      }
      .distinctUntilChanged()

  private val quickPicksSource = MutableStateFlow<List<Song>?>(null)
  val dailyDiscover = MutableStateFlow<List<DailyDiscoverItem>?>(null)
  val similarRecommendations = MutableStateFlow<List<SimilarRecommendation>?>(null)
  val accountPlaylists = MutableStateFlow<List<PlaylistItem>?>(null)
  val homePage = MutableStateFlow<HomePage?>(null)
  val explorePage = MutableStateFlow<ExplorePage?>(null)

  private val carouselAccountSongs = MutableStateFlow<List<SongItem>>(emptyList())
  private val accountPlaylistMutex = Mutex()
  private val carouselRadioSongs = MutableStateFlow<List<SongItem>>(emptyList())
  private val carouselShuffleSeed = MutableStateFlow(Random.nextInt())
  private val carouselLibrary =
    combine(database.carouselLibrarySongs(), carouselAccountSongs, carouselShuffleSeed) {
      local,
      account,
      seed ->
      local.filterNot { it.isPodcastEpisode() }.map { it.toCarouselSong() }.shuffled(Random(seed)) to account.shuffled(Random(seed))
    }
  private val carouselFilters =
    combine(context.dataStore.data, database.hiddenFromQuickPicksSongIds()) { preferences, hidden ->
      preferences to hidden.toSet()
    }
  val quickPicks: StateFlow<List<Song>?> =
    combine(quickPicksSource, carouselFilters) { songs, filters ->
        val (preferences, hidden) = filters
        val disliked =
          preferences[DislikedSongsKey].orEmpty().map { it.substringBefore("||") }.toSet()
        songs?.let {
          filterQuickPickSongs(
            it,
            hidden + disliked,
            preferences[BlockedArtistsKey].orEmpty(),
            preferences[HideExplicitKey] ?: false,
            preferences[HideVideoSongsKey] ?: false,
          )
        }
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)
  private val carouselRecommendations =
    combine(carouselRadioSongs, similarRecommendations, dailyDiscover, homePage) {
      radio,
      similar,
      discover,
      home ->
      (radio +
          similar.orEmpty().flatMap { it.items }.filterIsInstance<SongItem>() +
          discover.orEmpty().mapNotNull { it.recommendation as? SongItem } +
          home?.sections.orEmpty().flatMap { it.items }.filterIsInstance<SongItem>())
        .distinctBy { it.id }
    }

  /** Artists you play most in Aria over the last 90 days. */
  val topLocalArtists: StateFlow<List<com.aria.music.db.entities.Artist>> =
    database
      .mostPlayedArtists(System.currentTimeMillis() - 86400000L * 90, limit = 30)
      .map { list -> list.filterNot { it.isPodcastShow() }.take(20) }
      .flowOn(Dispatchers.IO)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  /** Songs you actually play most in Aria over the last 90 days (by listening time). */
  val topLocalSongs: StateFlow<List<com.aria.music.db.entities.Song>> =
    database
      .mostPlayedSongs(System.currentTimeMillis() - 86400000L * 30, limit = 80)
      .map { list -> list.filterNot { it.isPodcastEpisode() }.take(50) }
      .flowOn(Dispatchers.IO)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val heroSongs: StateFlow<List<SongItem>> =
    combine(
        database.recentlyPlayedSongs(),
        carouselLibrary,
        carouselRecommendations,
        carouselFilters,
        dailyDiscover,
      ) { recent, library, recommendations, filters, discover ->
        val (preferences, hidden) = filters
        val disliked =
          preferences[DislikedSongsKey].orEmpty().map { it.substringBefore("||") }.toSet()
        selectHeroCarouselSongs(
          recentlyPlayed = recent.filterNot { it.isPodcastEpisode() }.map { it.toCarouselSong() },
          // The discs come from Keep Listening (your recent plays) and Recommended For You.
          library = emptyList(),
          account = emptyList(),
          excludedSongIds = hidden + disliked,
          blockedArtists = preferences[BlockedArtistsKey] ?: emptySet(),
          recommendations =
            discover.orEmpty().map { it.recommendation }.filterIsInstance<SongItem>() +
              recommendations,
          hideExplicit = preferences[HideExplicitKey] ?: false,
          hideVideoSongs = preferences[HideVideoSongsKey] ?: false,
        )
      }
      .flowOn(Dispatchers.IO)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  /**
   * Which day of its first 7 Aria is on, learning your taste (1..7), or 8 once it has learned. 1
   * when nothing has been played yet.
   */
  val learningDay: StateFlow<Int> =
    database
      .firstEvent()
      .map { e ->
        val first = e?.event?.timestamp?.toLocalDate() ?: return@map 1
        (java.time.temporal.ChronoUnit.DAYS.between(first, java.time.LocalDate.now()).toInt() + 1)
          .coerceIn(1, 8)
      }
      .flowOn(Dispatchers.IO)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1)

  /** Playlists you made in Aria, newest first (for the "Your Playlists" row). */
  val localUserPlaylists: StateFlow<List<com.aria.music.db.entities.Playlist>> =
    database
      .playlistsByCreateDateAsc()
      .map { lists ->
        lists
          .filter { it.playlist.isLocal && it.playlist.name != "From your taste by Aria" }
          .reversed()
      }
      .flowOn(Dispatchers.IO)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  // ---- Taste engine rows ----
  // Filled by loadTaste(): every one of these comes from the same taste profile (TasteEngine).
  val recommendedSongs = MutableStateFlow<List<SongItem>>(emptyList())
  val discoverSongs = MutableStateFlow<List<SongItem>>(emptyList())
  val discoverArtists = MutableStateFlow<List<ArtistItem>>(emptyList())
  val recommendedPlaylists = MutableStateFlow<List<PlaylistItem>>(emptyList())
  val communityPlaylists = MutableStateFlow<List<PlaylistItem>>(emptyList())
  val musicVideos = MutableStateFlow<List<SongItem>>(emptyList())
  val newReleaseSongs = MutableStateFlow<List<SongItem>>(emptyList())
  val newReleaseAlbums = MutableStateFlow<List<AlbumItem>>(emptyList())

  /** Artists from connected sources (Spotify top artists), used while Aria is still learning. */
  private val externalArtists = MutableStateFlow<List<String>>(emptyList())
  private val tasteMutex = Mutex()
  private var tasteLoadedFor: List<String>? = null

  fun setExternalArtists(names: List<String>) {
    if (names == externalArtists.value) return
    externalArtists.value = names
    loadTaste()
  }

  /** Re-picks seeds and rebuilds the suggestion rows. [force] ignores the 24-hour cache. */
  private var tasteJob: kotlinx.coroutines.Job? = null

  fun loadTaste(force: Boolean = false) {
    // A newer request replaces an older one still running, so Home never rebuilds twice in a row.
    tasteJob?.cancel()
    tasteJob = viewModelScope.launch(Dispatchers.IO) {
      tasteMutex.withLock {
        try {
          val profile = tasteEngine.buildProfile(externalArtists.value)
          val pool = tasteEngine.gather(profile, force)
          // The pool-based rows are published together, so Home rebuilds once for them.
          val rec = tasteEngine.recommendedSongs(pool, profile, emptySet(), 40)
          val taken = rec.map { it.id }.toSet()
          val disc = tasteEngine.discoverSongs(pool, profile, taken, 40)
          val discArt = tasteEngine.discoverArtists(pool, profile, 20)
          recommendedSongs.value = rec
          discoverSongs.value = disc
          discoverArtists.value = discArt
          coroutineScope {
            launch { runCatching { recommendedPlaylists.value = tasteEngine.recommendedPlaylists(pool, profile, 20) } }
            launch { runCatching { communityPlaylists.value = tasteEngine.communityPlaylists(pool, profile, 20) } }
            launch { runCatching { musicVideos.value = tasteEngine.musicVideos(pool, profile, 24) } }
            launch {
              runCatching {
                val (songs, albums) = tasteEngine.newReleases(profile)
                newReleaseSongs.value = songs
                newReleaseAlbums.value = albums
              }
            }
          }
        } catch (e: kotlinx.coroutines.CancellationException) {
          throw e
        } catch (e: Exception) {
          reportException(e)
        }
      }
    }
  }

  /** Re-picked on every app open and every refresh, so the random half of Keep Listening changes. */
  private val keepSeed = MutableStateFlow(Random.nextLong())

  /** Keep Listening: your 10 last played, then 10 random songs from your likes. */
  val keepListeningSongs: StateFlow<List<Song>> =
    combine(database.recentlyPlayedSongs(limit = 40), database.likedSongsByCreateDateAsc(), keepSeed) {
        recent,
        liked,
        seed ->
        val last = recent.filterNot { it.isPodcastEpisode() }.distinctBy { it.id }.take(10)
        val lastIds = last.map { it.id }.toSet()
        last + liked.filter { it.id !in lastIds && !it.isPodcastEpisode() }.shuffled(Random(seed)).take(10)
      }
      .flowOn(Dispatchers.IO)
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val accountName = MutableStateFlow("Guest")

  /**
   * YouTube Music's "Listen again", recognized in any language by the account's name it carries
   * above its title. It is left out of Home: it mostly held podcast episodes, which Home keeps
   * apart, so it showed one or two songs.
   */
  private fun isListenAgain(section: com.music.innertube.pages.HomePage.Section): Boolean {
    val label = section.label?.trim().orEmpty()
    if (label.isEmpty()) return false
    val name = context.dataStore.get(com.aria.music.constants.AccountNameKey, "").trim()
    return name.isNotEmpty() && label.equals(name, ignoreCase = true)
  }

  val accountImageUrl = MutableStateFlow<String?>(null)

  private suspend fun getDailyDiscover() {
    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
    val likedSongs = database.likedSongsByCreateDateAsc().first()
    val played =
      database
        .mostPlayedSongs(System.currentTimeMillis() - 86400000L * 90, limit = 15)
        .first()
    // Seeds come from what you play most and what you like, so YouTube picks always have a say.
    val seeds =
      (played.shuffled().take(5) + likedSongs.shuffled().take(5)).distinctBy { it.id }.take(8)
    if (seeds.isEmpty()) return

    val items = java.util.Collections.synchronizedList(mutableListOf<DailyDiscoverItem>())

    kotlinx.coroutines.coroutineScope {
      seeds
        .map { seed ->
          launch(Dispatchers.IO) {
            val endpoint =
              YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()?.relatedEndpoint
            if (endpoint != null) {
              YouTube.related(endpoint).onSuccess { page ->
                val recommendations =
                  page.songs
                    .filter { item ->
                      if (hideVideoSongs && item.isVideoSong) return@filter false
                      if (item.explicit) return@filter false
                      true
                    }
                    .shuffled()

                recommendations.filter { rec -> rec.id != seed.id }.take(3).forEach { recommendation ->
                  items.add(
                    DailyDiscoverItem(
                      seed = seed,
                      recommendation = recommendation,
                      relatedEndpoint = endpoint,
                    ),
                  )
                }
              }
            }
          }
        }
        .forEach { it.join() }
    }

    dailyDiscover.value = items.toList().distinctBy { it.recommendation.id }.shuffled()
  }

  private suspend fun getQuickPicks() {
    val preferences = context.dataStore.data.first()
    val hideVideoSongs = preferences[HideVideoSongsKey] ?: false
    val hidden = database.hiddenFromQuickPicksSongIds().first().toSet()
    fun List<Song>.eligible() =
      filterQuickPickSongs(
        this,
        hidden,
        preferences[BlockedArtistsKey].orEmpty(),
        preferences[HideExplicitKey] ?: false,
        hideVideoSongs,
      )
    when (quickPicksEnum.first()) {
      QuickPicks.QUICK_PICKS -> {
        val relatedSongs = database.quickPicks().first().eligible()
        val forgotten = database.forgottenFavorites().first().eligible().take(8)

        val recentSong = database.events().first().firstOrNull()?.song
        val ytSimilarSongs = mutableListOf<Song>()

        if (recentSong != null) {
          val endpoint =
            YouTube.next(WatchEndpoint(videoId = recentSong.id)).getOrNull()?.relatedEndpoint
          if (endpoint != null) {
            YouTube.related(endpoint).onSuccess { page ->
              page.songs.take(10).forEach { ytSong ->
                database.song(ytSong.id).first()?.let { localSong ->
                  if (!hideVideoSongs || !localSong.song.isVideo) {
                    ytSimilarSongs.add(localSong)
                  }
                }
              }
            }
          }
        }

        val combined = (relatedSongs + forgotten + ytSimilarSongs).eligible().shuffled().take(20)

        quickPicksSource.value =
          combined
            .ifEmpty { relatedSongs.shuffled().take(20) }
            .ifEmpty {
              database.songs(SongSortType.CREATE_DATE, true).first().eligible().shuffled().take(20)
            }
      }
      QuickPicks.LAST_LISTEN -> {
        val song = database.events().first().firstOrNull()?.song
        if (song != null && database.hasRelatedSongs(song.id)) {
          quickPicksSource.value =
            database.getRelatedSongs(song.id).first().eligible().shuffled().take(20)
        } else {
          val fallbackSongs = database.quickPicks().first().eligible()
          quickPicksSource.value =
            fallbackSongs.shuffled().take(20).ifEmpty {
              database.songs(SongSortType.CREATE_DATE, true).first().eligible().shuffled().take(20)
            }
        }
      }
    }
  }

  private suspend fun loadLocalDataPhase() {
    getQuickPicks()
  }

  private suspend fun loadSimilarRecommendations() {
    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
    val fromTimeStamp = System.currentTimeMillis() - 86400000L * 7 * 2

    val recommendationSource =
      context.dataStore.data.first()[RecommendationSourceKey].toEnum(RecommendationSource.YOUTUBE)

    if (recommendationSource == RecommendationSource.SPOTIFY) {
      val spotifyRecs =
        try {
          loadSpotifyRecommendationsUseCase(
            hideExplicit = hideExplicit,
            fromTimeStamp = fromTimeStamp,
          )
        } catch (e: Exception) {
          null
        }

      if (!spotifyRecs.isNullOrEmpty()) {
        similarRecommendations.value = spotifyRecs.shuffled()
        // updateAllYtItems()
        return
      }
    }

    coroutineScope {
      val artistDeferreds =
        database
          .mostPlayedArtists(fromTimeStamp, limit = 15)
          .first()
          .filter { it.artist.isYouTubeArtist }
          .shuffled()
          .take(4)
          .map { artist ->
            async(Dispatchers.IO) {
              val items = mutableListOf<YTItem>()
              YouTube.artist(artist.id).onSuccess { page ->
                page.sections.takeLast(3).forEach { section -> items += section.items }
              }
              SimilarRecommendation(
                title = artist,
                items =
                  items
                    .distinctBy { item -> item.id }
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .shuffled()
                    .take(12)
                    .ifEmpty {
                      return@async null
                    },
              )
            }
          }

      val songDeferreds =
        database
          .mostPlayedSongs(fromTimeStamp, limit = 15)
          .first()
          .filter { it.album != null }
          .shuffled()
          .take(3)
          .map { song ->
            async(Dispatchers.IO) {
              val endpoint =
                YouTube.next(WatchEndpoint(videoId = song.id)).getOrNull()?.relatedEndpoint
                  ?: return@async null
              val page = YouTube.related(endpoint).getOrNull() ?: return@async null
              SimilarRecommendation(
                title = song,
                items =
                  (page.songs.shuffled().take(10) +
                      page.albums.shuffled().take(5) +
                      page.artists.shuffled().take(3) +
                      page.playlists.shuffled().take(3))
                    .distinctBy { it.id }
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .shuffled()
                    .ifEmpty {
                      return@async null
                    },
              )
            }
          }

      val albumDeferreds =
        database
          .mostPlayedAlbums(fromTimeStamp, limit = 10)
          .first()
          .filter { it.album.thumbnailUrl != null }
          .shuffled()
          .take(2)
          .map { album ->
            async(Dispatchers.IO) {
              val items = mutableListOf<YTItem>()
              YouTube.album(album.id).onSuccess { page -> page.otherVersions.let { items += it } }
              album.artists.firstOrNull()?.id?.let { artistId ->
                YouTube.artist(artistId).onSuccess { page ->
                  page.sections.lastOrNull()?.items?.let { items += it }
                }
              }
              SimilarRecommendation(
                title = album,
                items =
                  items
                    .distinctBy { it.id }
                    .filterExplicit(hideExplicit)
                    .filterVideoSongs(hideVideoSongs)
                    .shuffled()
                    .take(10)
                    .ifEmpty {
                      return@async null
                    },
              )
            }
          }

      val results = (artistDeferreds + songDeferreds + albumDeferreds).awaitAll()
      similarRecommendations.value = results.filterNotNull().shuffled()
    }
  }

  private suspend fun loadNetworkDataPhase(force: Boolean = false) {
    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)

    coroutineScope {
      // Optional sections only cost network calls while they are turned on.
      if (context.dataStore.get(ShowHomeHeroCarouselKey, true)) {
        launch(Dispatchers.IO) { loadCarouselRadioSongs() }
      }
      launch(Dispatchers.IO) { getDailyDiscover() }
      launch(Dispatchers.IO) { loadSimilarRecommendations() }
      launch(Dispatchers.IO) {
        YouTube.home()
          .onSuccess { page ->
            homePage.value =
              page.copy(
                sections =
                  page.sections
                    .filterNot { it.isStationListenTogether || isListenAgain(it) }
                    .mapNotNull { section ->
                      // Podcasts have their own chip; keep the music Home free of them.
                      val filteredItems =
                        section.items
                          .filterPodcasts()
                          .filterExplicit(hideExplicit)
                          .filterVideoSongs(hideVideoSongs)
                          .filterYoutubeShorts(hideYoutubeShorts)
                      if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
                    },
              )
          }
          .onFailure { reportException(it) }
        loadMoreHomePages(5)
      }
      launch(Dispatchers.IO) {
        YouTube.explore()
          .onSuccess { page ->
            explorePage.value =
              page.copy(newReleaseAlbums = page.newReleaseAlbums.filterExplicit(hideExplicit))
          }
          .onFailure { reportException(it) }
      }
      if (YouTube.cookie != null) {
        launch(Dispatchers.IO) { loadAccountPlaylists(force) }
      }
    }

  }

  private suspend fun load(force: Boolean = false) {
    isLoading.value = true
    try {
      // The local quick picks no longer hold the network calls back: both start together.
      coroutineScope {
        launch { loadLocalDataPhase() }
        loadNetworkDataPhase(force)
      }
    } finally {
      isLoading.value = false
    }
  }

  /**
   * YouTube Music sends its Home in pages; shelves such as "Mixed for you" often sit on the second
   * or third. Loads the next [pages] pages.
   */
  private suspend fun loadMoreHomePages(pages: Int) {
    val hideExplicit = context.dataStore.get(HideExplicitKey, false)
    val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
    // Pages are collected first and published once, so Home rebuilds its rows once, not per page.
    var base = homePage.value ?: return
    val added = ArrayList<com.music.innertube.pages.HomePage.Section>()
    var lastContinuation = base.continuation
    repeat(pages) {
      val continuation = lastContinuation ?: return@repeat
      val next = YouTube.home(continuation).getOrNull() ?: run { lastContinuation = null; return@repeat }
      val newSections =
        next.sections
          .filterNot { it.isStationListenTogether || isListenAgain(it) }
          .mapNotNull { section ->
            val filteredItems =
              section.items
                .filterPodcasts()
                .filterExplicit(hideExplicit)
                .filterVideoSongs(hideVideoSongs)
                .filterYoutubeShorts(hideYoutubeShorts)
            if (filteredItems.isEmpty()) null else section.copy(items = filteredItems)
          }
      added += newSections
      lastContinuation = next.continuation
    }
    if (added.isNotEmpty()) {
      val current = homePage.value ?: base
      homePage.value =
        current.copy(continuation = lastContinuation, sections = current.sections + added)
    }
  }

  private var lastAccountFetchAt = 0L
  private var lastAccountFetchCookie: String? = null

  /**
   * Startup asks for the account playlists from two places (the cookie observer and the Home
   * load). The mutex lines them up and the second one reuses the first's result instead of
   * downloading everything again. A pull to refresh or a changed setting passes [force].
   */
  private suspend fun loadAccountPlaylists(force: Boolean = false) = accountPlaylistMutex.withLock {
    val cookie = YouTube.cookie
    val now = System.currentTimeMillis()
    if (!force && cookie != null && cookie == lastAccountFetchCookie && now - lastAccountFetchAt < 60_000L) {
      return@withLock
    }
    fetchAccountPlaylists()
    lastAccountFetchCookie = cookie
    lastAccountFetchAt = System.currentTimeMillis()
  }

  private suspend fun fetchAccountPlaylists() {
    val cookie = YouTube.cookie ?: return
    val hideYoutubeShorts = context.dataStore.get(HideYoutubeShortsKey, false)
    YouTube.library("FEmusic_liked_playlists")
      .completed()
      .onSuccess {
        if (YouTube.cookie != cookie) return@onSuccess
        accountPlaylists.value =
          it.items
            .filterIsInstance<PlaylistItem>()
            .filterNot { it.id == "SE" }
            .filterYoutubeShorts(hideYoutubeShorts)
      }
      .onFailure { reportException(it) }

    if (YouTube.cookie != cookie) return
    // The songs of the account's playlists only feed the featured carousel: with it off they
    // are not downloaded. Turning it on loads them (see the observer in init).
    if (!context.dataStore.get(ShowHomeHeroCarouselKey, true)) return
    val playlists = accountPlaylists.value.orEmpty()
    val semaphore = Semaphore(3)
    val songs = coroutineScope {
      val library = async {
        val result =
          withTimeoutOrNull(15000) {
              YouTube.library("FEmusic_liked_videos")
                .completed()
                .getOrNull()
                ?.items
                .orEmpty()
                .filterIsInstance<SongItem>()
            }
            .orEmpty()
        addCarouselAccountSongs(cookie, result)
        result
      }
      val playlistSongs =
        (listOf("LM") + playlists.map { it.id })
          .distinct()
          .filterNot { it == "SE" || (hideYoutubeShorts && it.startsWith("SS")) }
          .map { id ->
            async {
              semaphore.withPermit {
                var firstSongs = emptyList<SongItem>()
                withTimeoutOrNull(15000) {
                  val page = YouTube.playlist(id)
                  firstSongs = page.getOrNull()?.songs.orEmpty()
                  addCarouselAccountSongs(cookie, firstSongs)
                  val allSongs = page.completed().getOrNull()?.songs ?: firstSongs
                  addCarouselAccountSongs(cookie, allSongs)
                  allSongs
                } ?: firstSongs
              }
            }
          }
          .awaitAll()
      library.await() + playlistSongs.flatten()
    }
    if (YouTube.cookie == cookie) {
      carouselAccountSongs.update { current -> (current + songs).distinctBy { it.id } }
      if (
        carouselRadioSongs.value.isEmpty() &&
          songs.isNotEmpty() &&
          context.dataStore.get(ShowHomeHeroCarouselKey, true)
      ) {
        loadCarouselRadioSongs()
      }
    }
  }

  private fun addCarouselAccountSongs(cookie: String, songs: List<SongItem>) {
    if (YouTube.cookie == cookie) {
      carouselAccountSongs.update { current -> (current + songs).distinctBy { it.id } }
    }
  }

  private suspend fun loadCarouselRadioSongs() {
    val disliked =
      context.dataStore.get(DislikedSongsKey, emptySet()).map { it.substringBefore("||") }.toSet()
    val seeds =
      selectHeroCarouselSongs(
        recentlyPlayed =
          database
            .recentlyPlayedSongs()
            .first()
            .filterNot { it.song.isLocal }
            .map { it.toCarouselSong() },
        library =
          database
            .carouselLibrarySongs()
            .first()
            .filterNot { it.song.isLocal }
            .map { it.toCarouselSong() },
        account = carouselAccountSongs.value,
        excludedSongIds = database.hiddenFromQuickPicksSongIds().first().toSet() + disliked,
        blockedArtists = context.dataStore.get(BlockedArtistsKey, emptySet()),
        recommendations = emptyList(),
        hideExplicit = context.dataStore.get(HideExplicitKey, false),
        hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false),
        limit = 3,
      )
    carouselRadioSongs.value = coroutineScope {
      seeds
        .map { seed ->
          async {
            withTimeoutOrNull(15000) {
                val next = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()
                val related = next?.relatedEndpoint?.let { YouTube.related(it).getOrNull()?.songs }
                (related.orEmpty() + next?.items.orEmpty()).filterNot { it.id == seed.id }
              }
              .orEmpty()
          }
        }
        .awaitAll()
        .flatten()
        .distinctBy { it.id }
    }
  }

  fun refresh() {
    if (isRefreshing.value) return
    carouselShuffleSeed.value = Random.nextInt()
    keepSeed.value = Random.nextLong()
    loadTaste(force = true)
    viewModelScope.launch(Dispatchers.IO) {
      try {
        isRefreshing.value = true
        load(force = true)
      } finally {
        isRefreshing.value = false
      }
    }

    viewModelScope.launch(Dispatchers.IO) { syncUtils.tryAutoSync() }
  }

  init {
    loadTaste()
    viewModelScope.launch(Dispatchers.IO) {
      context.dataStore.data
        .map { it[ShowHomeHeroCarouselKey] ?: true }
        .distinctUntilChanged()
        .drop(1)
        .collect { enabled ->
          if (enabled) {
            loadAccountPlaylists(force = true)
            loadCarouselRadioSongs()
          } else {
            carouselRadioSongs.value = emptyList()
          }
        }
    }

    viewModelScope.launch(Dispatchers.IO) {
      context.dataStore.data
        .map {
          (try {
            it[InnerTubeCookieKey]
          } catch (e: Exception) {
            null
          })
        }
        .distinctUntilChanged()
        .first()

      load()
    }

    viewModelScope.launch(Dispatchers.IO) { syncUtils.tryAutoSync() }

    viewModelScope.launch(Dispatchers.IO) {
      context.dataStore.data
        .map {
          (try {
            it[InnerTubeCookieKey]
          } catch (e: Exception) {
            null
          })
        }
        .distinctUntilChanged()
        .collectLatest { cookie ->
          carouselAccountSongs.value = emptyList()
          accountPlaylists.value = null
          if (!cookie.isNullOrEmpty()) {
            YouTube.cookie = cookie
            YouTube.accountInfo()
              .onSuccess { info ->
                accountName.value = info.name
                accountImageUrl.value = info.thumbnailUrl
              }
              .onFailure { reportException(it) }
            loadAccountPlaylists()
          } else {
            YouTube.cookie = null
            accountName.value = "Guest"
            accountImageUrl.value = null
          }
        }
    }

    viewModelScope.launch(Dispatchers.IO) {
      context.dataStore.data
        .map {
          (try {
            it[HideYoutubeShortsKey]
          } catch (e: Exception) {
            null
          }) ?: false
        }
        .distinctUntilChanged()
        .drop(1)
        .collect {
          if (YouTube.cookie != null && accountPlaylists.value != null) {
            loadAccountPlaylists(force = true)
          }
        }
    }
  }
}
