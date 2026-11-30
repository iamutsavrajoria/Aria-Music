// SPDX-License-Identifier: GPL-3.0-only
package app.aria.innertube.smoke

import app.aria.domain.StreamUnavailableException
import com.metrolist.innertubex.extraction.StreamResolveException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmokeFailureReportTest {
    @Test fun reasonAndCauseChainAreReported() {
        val lib = StreamResolveException(StreamResolveException.Reason.AGE_RESTRICTED, "Sign in to confirm your age")
        val text = SmokeFailureReport.describe(StreamUnavailableException("Sign in to confirm your age", lib))
        assertTrue(text, text.startsWith("StreamUnavailableException message=\"Sign in to confirm your age\""))
        assertTrue(text, text.contains("StreamResolveException(reason=AGE_RESTRICTED) diagnostics=none"))
    }

    @Test fun urlsAndTokenLikeStringsAreMasked() {
        val secret = "A".repeat(40)
        val e = IllegalStateException("GET https://rr1.googlevideo.com/videoplayback?sig=$secret failed token=$secret")
        val text = SmokeFailureReport.describe(e)
        assertFalse(text, text.contains("googlevideo"))
        assertFalse(text, text.contains(secret))
        assertTrue(text, text.contains("<url>"))
        assertTrue(text, text.contains("<masked>"))
    }

    @Test fun elevenCharacterVideoIdsAreKept() {
        assertEquals("kJQP7kiw5Fk", SmokeFailureReport.mask("kJQP7kiw5Fk"))
    }

    @Test fun reportListsResolvedAndFailedIds() {
        val lines = SmokeFailureReport.report(
            mapOf("a" to Result.success(1), "b" to Result.failure<Int>(java.io.IOException("timeout"))),
        )
        assertEquals("  a: resolved\n  b: IOException message=\"timeout\"", lines)
    }

    @Test fun causeCycleTerminates() {
        val a = RuntimeException("a"); val b = RuntimeException("b", a); a.initCause(b)
        assertTrue(SmokeFailureReport.describe(a).contains("RuntimeException"))
    }
}
