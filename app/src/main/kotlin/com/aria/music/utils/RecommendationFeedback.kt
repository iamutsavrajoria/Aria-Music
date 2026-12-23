package com.aria.music.utils

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.aria.music.constants.DislikedSongsKey
import com.aria.music.constants.InterestedArtistsKey
import com.aria.music.constants.NotInterestedArtistsKey
import com.music.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * "Interested" and "Not interested" from the player menu. Not interested hides that song
 * everywhere (the existing disliked list) and keeps its artists out of the recommendation rows.
 * Interested feeds the artists into the taste profile so Home leans towards them.
 */
object RecommendationFeedback {
  private val _notInterested = MutableStateFlow<Set<String>>(emptySet())
  private val _interested = MutableStateFlow<Set<String>>(emptySet())

  /** Artist names, lower case. */
  val notInterestedArtists: StateFlow<Set<String>> = _notInterested.asStateFlow()

  /** Artist names as they were saved, for the taste profile. */
  val interestedArtists: StateFlow<Set<String>> = _interested.asStateFlow()

  fun startSync(context: Context, scope: CoroutineScope) {
    val app = context.applicationContext
    scope.launch(Dispatchers.IO) {
      app.dataStore.data
        .map { (it[NotInterestedArtistsKey] ?: emptySet()) to (it[InterestedArtistsKey] ?: emptySet()) }
        .collect { (no, yes) ->
          _notInterested.value = no.map { it.lowercase() }.toSet()
          _interested.value = yes
        }
    }
  }

  private fun key(name: String) = name.trim()

  suspend fun markNotInterested(
    context: Context,
    songId: String,
    title: String,
    thumbnail: String,
    artists: List<String>,
  ) {
    val names = artists.map(::key).filter { it.isNotEmpty() }
    context.dataStore.edit { prefs ->
      prefs[DislikedSongsKey] =
        (prefs[DislikedSongsKey] ?: emptySet()).filterNot { it.substringBefore("||") == songId }.toSet() +
          "$songId||$title||${names.firstOrNull().orEmpty()}||$thumbnail"
      prefs[NotInterestedArtistsKey] = (prefs[NotInterestedArtistsKey] ?: emptySet()) + names
      val yes = (prefs[InterestedArtistsKey] ?: emptySet())
      prefs[InterestedArtistsKey] = yes.filterNot { y -> names.any { it.equals(y, ignoreCase = true) } }.toSet()
    }
  }

  suspend fun markInterested(context: Context, songId: String, artists: List<String>) {
    val names = artists.map(::key).filter { it.isNotEmpty() }
    context.dataStore.edit { prefs ->
      prefs[DislikedSongsKey] =
        (prefs[DislikedSongsKey] ?: emptySet()).filterNot { it.substringBefore("||") == songId }.toSet()
      prefs[InterestedArtistsKey] = (prefs[InterestedArtistsKey] ?: emptySet()) + names
      val no = (prefs[NotInterestedArtistsKey] ?: emptySet())
      prefs[NotInterestedArtistsKey] = no.filterNot { n -> names.any { it.equals(n, ignoreCase = true) } }.toSet()
    }
  }

  /** Forgets every Interested / Not interested choice (used by the reset in Privacy settings). */
  suspend fun clear(context: Context) {
    context.dataStore.edit {
      it.remove(NotInterestedArtistsKey)
      it.remove(InterestedArtistsKey)
    }
  }

  suspend fun clear(context: Context, notInterested: Boolean, interested: Boolean) {
    context.dataStore.edit {
      if (notInterested) it.remove(NotInterestedArtistsKey)
      if (interested) it.remove(InterestedArtistsKey)
    }
  }

  fun List<SongItem>.withoutNotInterested(blocked: Set<String>): List<SongItem> =
    if (blocked.isEmpty()) this
    else filterNot { s -> s.artists.any { it.name.trim().lowercase() in blocked } }
}
