// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.ui.common

import app.aria.domain.LibraryRepository
import app.aria.domain.Track
import app.aria.domain.TrackId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * The ids among [tracks] that are liked, kept live from the library with one query however long the list is.
 * A failing lookup reads as "nobody liked" and is retried (see [recovering]), so an upstream throw can neither crash the
 * shared state flow of a screen nor leave the hearts frozen after one error.
 */
fun LibraryRepository.likedAmong(tracks: Collection<Track>): Flow<Set<TrackId>> {
    val ids = tracks.asSequence().map { it.id }.distinct().toList()
    if (ids.isEmpty()) return flowOf(emptySet())
    return likedIds(ids).recovering(emptySet())
}
