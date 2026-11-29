// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import app.aria.domain.*
import app.aria.domain.testing.Samples
import app.aria.music.player.PlayerStatus
import app.aria.music.ui.detail.*
import app.aria.music.ui.home.*
import app.aria.music.ui.library.*
import app.aria.music.ui.miniplayer.*
import app.aria.music.ui.nowplaying.*
import app.aria.music.ui.onboarding.*
import app.aria.music.ui.playlists.*
import app.aria.music.ui.queue.*
import app.aria.music.ui.search.*
import app.aria.music.ui.settings.*
import org.junit.Rule
import org.junit.Test

/**
 * Decision 8: every screen's stateless content holds its layout under the en-XA pseudolocale (long accented strings) at font scale 2.0.
 * One screen per test, one setContent per test (a second one in the same rule would replace the first). The sample states are the ones
 * the per-screen tests use; bottom-bar and primary controls are asserted displayed, lists and headers asserted present.
 */
class PseudoLocaleMatrixTest {
    @get:Rule val rule = createComposeRule()

    private fun render(content: @Composable () -> Unit) = rule.setContent { AriaTestTheme(pseudo = true, fontScale = 2f) { content() } }
    private fun exists(tag: String) { rule.onNodeWithTag(tag).assertExists() }
    private fun displayed(tag: String) { rule.onNodeWithTag(tag).assertIsDisplayed() }
    private fun scrolledDisplayed(tag: String) { rule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed() }

    private val track = Samples.track(1)
    private val np = NowPlayingUiState.Content(track, PlayerStatus.PLAYING, 200_000, true, RepeatMode.ALL, SleepTimer(null, true), true, 3, 0, 15)
    private val npActions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})
    private val browseShelf = Shelf("Fresh picks", "For you", listOf(BrowseItem.Song(Samples.track(1)), BrowseItem.Album(Samples.album(2))))

    @Test fun miniPlayer() {
        render { MiniPlayerContent(MiniPlayerUiState.Showing("Title", listOf("A", "B"), null, true, PlayerStatus.PLAYING, 200_000), { 50_000L }, {}, {}, {}) }
        displayed(TAG_MINI_PLAY); displayed(TAG_MINI_NEXT)
    }

    @Test fun nowPlayingMaterial() {
        render { NowPlayingContent(np, { 65_000L }, npActions) }
        scrolledDisplayed(TAG_NP_PLAY); scrolledDisplayed(TAG_NP_SLEEP)
    }

    @Test fun nowPlayingRounded() {
        render { AppleNowPlayingContent(np, { 65_000L }, npActions) }
        scrolledDisplayed(TAG_NP_PLAY); scrolledDisplayed(TAG_NP_SLEEP)
    }

    @Test fun queue() {
        render { QueueContent(QueueUiState.Content(listOf(QueueRow(1, 0, track, true))), QueueActions({}, {}, {}, {}, {}, {})) }
        exists(TAG_QUEUE_LIST)
    }

    @Test fun search() {
        render {
            SearchContent(
                SearchUiState("q", SearchMode.Results(SearchResults(Samples.tracks(2), listOf(Samples.album(1)), listOf(Samples.artist(1)), listOf(Samples.playlist(1))))),
                SearchActions({}, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, {}, {}, {}),
            )
        }
        displayed("search:field"); rule.onNodeWithText("Song 1").assertExists()
    }

    @Test fun home() {
        render {
            HomeContent(
                HomeUiState(Samples.tracks(2, from = 20), Samples.tracks(1, from = 9), RemoteSection.Content(listOf(ShelfState.Ready(browseShelf)), false, false), refreshing = false, liked = emptySet()),
                HomeActions({ _, _ -> }, {}, {}, {}, {}, {}, { _, _ -> }),
            )
        }
        exists(TAG_HOME_LIST)
    }

    @Test fun library() {
        render {
            LibraryContent(
                LibraryUiState(LibraryTab.SONGS, "", LibrarySort.RECENTLY_ADDED, LibraryContent.Songs(Samples.tracks(3).map { LibrarySong(it, false) })),
                LibraryActions({}, {}, {}, { _, _ -> }, {}, {}, { _, _ -> }, {}, {}, {}),
            )
        }
        exists(TAG_LIBRARY_LIST); scrolledDisplayed("library:tab:SONGS")
    }

    @Test fun album() {
        render {
            AlbumContent(
                AlbumUiState.Content(AlbumDetail(Samples.album(1), Samples.tracks(2), listOf(Samples.album(2))), saved = false),
                AlbumActions({}, {}, {}, {}, {}, { _, _ -> }, {}, {}),
            )
        }
        exists(TAG_DETAIL_LIST); exists(TAG_DETAIL_PLAY); exists(TAG_DETAIL_SHUFFLE)
    }

    @Test fun artist() {
        val shelves = listOf(Shelf("Songs", null, Samples.tracks(2).map { BrowseItem.Song(it) }), Shelf("Albums", null, listOf(BrowseItem.Album(Samples.album(1)))))
        render {
            ArtistContent(
                ArtistUiState.Content(ArtistDetail(Samples.artist(1), "About text", "1M", shelves), followed = false),
                ArtistActions({}, {}, {}, {}, { _, _ -> }, {}, {}, {}, { _, _ -> }, {}),
            )
        }
        exists(TAG_DETAIL_LIST)
    }

    @Test fun playlist() {
        render {
            PlaylistContent(
                PlaylistUiState.Content(PlaylistDetail(Samples.playlist(1), Samples.tracks(3), null), loadingMore = false, moreFailed = false),
                PlaylistActions({}, {}, {}, {}, {}, { _, _ -> }, {}),
            )
        }
        exists(TAG_DETAIL_LIST)
    }

    @Test fun localPlaylist() {
        render {
            LocalPlaylistContent(
                LocalPlaylistUiState.Content(PlaylistRef("LP1", "Mine", null, null, 3), Samples.tracks(3).mapIndexed { i, t -> PlaylistTrackRow(10 + i, t) }),
                LocalPlaylistActions({}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }),
            )
        }
        exists(TAG_PLAYLIST_RENAME); exists("playlist:menu:10")
    }

    @Test fun settings() {
        render { SettingsContent(SettingsUiState.Content(AppSettings()), "0.1.0", "Aria", SettingsActions({}, {}, {}, {}, {}, {}, {})) }
        exists(TAG_SETTINGS_RADIO); scrolledDisplayed(TAG_SETTINGS_ABOUT)
    }

    @Test fun onboarding() {
        render { OnboardingContent(true, OnboardingActions({}, {})) }
        displayed(TAG_ONBOARDING_NEXT); displayed(TAG_ONBOARDING_SKIP)
    }
}
