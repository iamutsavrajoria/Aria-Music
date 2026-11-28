// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.ui.nowplaying

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.aria.domain.*
import app.aria.music.player.PlayerStatus
import app.aria.music.ui.AriaTestTheme
import org.junit.Rule
import org.junit.Test

/** The screen picks the layout from the stored skin; while the skin is unknown it draws neither layout. The two skins differ in the play button size (72dp rounded, 64dp Material). */
class NowPlayingSkinChoiceTest {
    @get:Rule val rule = createComposeRule()
    private val track = Track(TrackId.youtube("dQw4w9WgXcQ"), "Title", listOf("Artist"), 200_000, null)
    private val state = NowPlayingUiState.Content(track, PlayerStatus.PAUSED, 200_000, false, RepeatMode.OFF, null, false, 3, 0, 15)
    private val actions = NowPlayingActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

    private fun show(skin: NowPlayingSkin?) = rule.setContent { AriaTestTheme { NowPlayingForSkin(skin, state, { 0L }, actions) } }

    @Test fun materialSkinDrawsTheMaterialLayout() {
        show(NowPlayingSkin.MATERIAL); rule.onNodeWithTag(TAG_NP_PLAY).assertWidthIsEqualTo(64.dp)
    }

    @Test fun roundedSkinDrawsTheRoundedLayout() {
        show(NowPlayingSkin.APPLE); rule.onNodeWithTag(TAG_NP_PLAY).assertWidthIsEqualTo(72.dp)
    }

    @Test fun unknownSkinDrawsNeitherLayout() {
        show(null); rule.onNodeWithTag(TAG_NP_PLAY).assertDoesNotExist(); rule.onNodeWithTag(TAG_NP_QUEUE).assertDoesNotExist()
    }
}
