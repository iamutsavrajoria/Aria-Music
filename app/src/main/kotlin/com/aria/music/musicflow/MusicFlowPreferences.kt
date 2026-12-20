package com.aria.music.musicflow

import androidx.datastore.preferences.core.Preferences
import com.aria.music.constants.CanvasThumbnailAnimationKey
import com.aria.music.constants.DataSaverEnabledKey
import com.aria.music.constants.MusicFlowAnimatedBackgroundKey
import com.aria.music.constants.MusicFlowAutoNextKey
import com.aria.music.constants.MusicFlowAutoplayKey
import com.aria.music.constants.MusicFlowCellularPrefetchKey
import com.aria.music.constants.MusicFlowEnabledKey
import com.aria.music.constants.MusicFlowHideRecentKey
import com.aria.music.constants.MusicFlowLyricsKey

data class MusicFlowPreferences(
  val enabled: Boolean = true,
  val autoplay: Boolean = true,
  val autoNext: Boolean = true,
  val animatedBackground: Boolean = false,
  val lyrics: Boolean = true,
  val cellularPrefetch: Boolean = true,
  val hideRecent: Boolean = true,
  val dataSaver: Boolean = false,
) {
  companion object {
    fun from(preferences: Preferences) =
      MusicFlowPreferences(
        enabled = preferences[MusicFlowEnabledKey] ?: true,
        autoplay = preferences[MusicFlowAutoplayKey] ?: true,
        autoNext = preferences[MusicFlowAutoNextKey] ?: true,
        animatedBackground =
          preferences[MusicFlowAnimatedBackgroundKey]
            ?: preferences[CanvasThumbnailAnimationKey]
            ?: !com.aria.music.utils.DeviceTier.lowEnd,
        lyrics = preferences[MusicFlowLyricsKey] ?: true,
        cellularPrefetch = preferences[MusicFlowCellularPrefetchKey] ?: true,
        hideRecent = preferences[MusicFlowHideRecentKey] ?: true,
        dataSaver = preferences[DataSaverEnabledKey] ?: false,
      )
  }
}
