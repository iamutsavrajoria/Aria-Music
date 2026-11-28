// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.ui.playlists

import app.aria.music.ui.playlists.PlaylistPickerViewModel.Outcome
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PickerStateTest {
    @Test fun busyChangesNothingSoTheNameDialogStaysOpen() {
        // run() only closes the name dialog when after() is non-null.
        assertNull(PickerState(null, false).after(Outcome.Busy, "Mix"))
        assertNull(PickerState(null, true).after(Outcome.Busy, "Mix"))
    }

    @Test fun anAddSettlesTheDialog() {
        assertEquals(PickerState("Mix", false), PickerState(null, true).after(Outcome.Added("p1"), "Mix"))
    }

    @Test fun aFailureAfterCreatingNamesTheEmptyPlaylist() {
        assertEquals(PickerState(null, true, "Mix"), PickerState(null, false).afterFailure("Mix"))
        assertEquals(PickerState(null, true, null), PickerState(null, false).afterFailure(null))
        // The next success or blank-name error clears the note.
        assertEquals(PickerState("Mix", false, null), PickerState(null, true, "Mix").after(Outcome.Added("p1"), "Mix"))
        assertEquals(PickerState(null, true, null), PickerState(null, true, "Mix").after(Outcome.BlankName, ""))
    }

    @Test fun aBlankNameSettlesWithAnError() {
        assertEquals(PickerState(null, true), PickerState(null, false).after(Outcome.BlankName, ""))
    }
}
