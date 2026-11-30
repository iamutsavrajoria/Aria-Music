// SPDX-License-Identifier: GPL-3.0-only
package app.aria.innertube.smoke

import com.metrolist.innertubex.extraction.StreamResolveException

/**
 * Turns a failed resolve into one line a maintainer can act on from the CI log: which exception types were involved,
 * the library's failure reason (UNAVAILABLE, AGE_RESTRICTED, NETWORK, ...), and the library's own message and
 * diagnostics text. URLs and long token-like strings are masked, so the line holds no stream URL, token or id.
 * It tells a blanket block (every id fails, reason NETWORK or NO_PLAYABLE_STREAM) from a per-video one (some ids resolve).
 */
internal object SmokeFailureReport {
    private val url = Regex("""https?://\S+""")
    private val tokenLike = Regex("""[A-Za-z0-9_\-%=]{24,}""")
    private const val MAX_TEXT = 500

    fun mask(text: String): String =
        text.replace(url, "<url>").replace(tokenLike, "<masked>").replace('\n', ' ').take(MAX_TEXT)

    fun describe(failure: Throwable?): String {
        if (failure == null) return "no exception"
        val parts = mutableListOf<String>()
        val seen = HashSet<Throwable>()
        var t: Throwable? = failure
        while (t != null && seen.add(t) && parts.size < 5) {
            val label = StringBuilder(t::class.simpleName ?: "Throwable")
            if (t is StreamResolveException) {
                label.append("(reason=").append(t.reason).append(')')
                label.append(" diagnostics=").append(t.diagnostics?.toString()?.let(::mask) ?: "none")
            }
            t.message?.let { label.append(" message=\"").append(mask(it)).append('"') }
            parts += label.toString()
            t = t.cause
        }
        return parts.joinToString(" <- ")
    }

    /** One line per unresolved id, for the assertion message. */
    fun report(results: Map<String, Result<*>>): String =
        results.entries.joinToString("\n") { (id, r) ->
            if (r.isSuccess) "  $id: resolved" else "  $id: ${describe(r.exceptionOrNull())}"
        }
}
