// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.ui.common

import app.aria.domain.testing.FakeLibraryRepository
import app.aria.domain.testing.Samples
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class RecoveringTest {
    @Test fun aFailureEmitsTheFallbackThenCollectsAgain() = runTest {
        var n = 0
        val seen = mutableListOf<Int>()
        backgroundScope.launch { flow { if (n++ == 0) throw IllegalStateException("x"); emit(7) }.recovering(-1).collect { seen += it } }
        runCurrent(); assertEquals(listOf(-1), seen)
        advanceTimeBy(1_001); runCurrent(); assertEquals(listOf(-1, 7), seen)
    }

    @Test fun aPermanentFailureEndsAfterTheRetriesInsteadOfSpinning() = runTest {
        var n = 0
        val out = flow<Int> { n++; throw IllegalStateException("x") }.recovering(-1, maxRetries = 3).toList()
        assertEquals(4, n)                       // first try plus three retries
        assertEquals(listOf(-1, -1, -1, -1), out)  // a fallback per failure, then it completes
    }

    @Test fun aValueResetsTheFailureCount() = runTest {
        var n = 0
        val out = flow { n++; emit(n); if (n < 6) throw IllegalStateException("x") }.recovering(-1, maxRetries = 1).toList()
        assertEquals(6, n)                       // would have stopped at 2 without the reset
        assertEquals(listOf(1, -1, 2, -1, 3, -1, 4, -1, 5, -1, 6), out)
    }

    @Test fun likedAmongSeesEveryRowOfALongList() = runTest {
        val library = FakeLibraryRepository(); val tracks = Samples.tracks(1_200)
        library.setLiked(tracks[0], true); library.setLiked(tracks[1_000], true)
        val liked = library.likedAmong(tracks).first()
        assertEquals(setOf(tracks[0].id, tracks[1_000].id), liked)
    }

    @Test fun likedAmongOfNothingIsEmpty() = runTest { assertEquals(listOf(emptySet()), FakeLibraryRepository().likedAmong(emptyList()).toList()) }
}
