<!-- SPDX-License-Identifier: GPL-3.0-only -->
# Known issues and deferred polish

Items found while building the UI shell that were judged polish or follow-up work, not blockers for the shell. None of them blocks the shell; the one security item, the Media3 artwork redirect gap, is a release gate (see [release-gates.md](release-gates.md)). Each is listed with where it shows. Status as of 2026-11-29. The list comes from the review notes of each task; individual items were not all re-checked against the final code, so confirm before working on one.

## Behaviour limits

- **Library filter and sort fold case for ASCII letters only.** The filter uses SQLite `LOWER()` and `LIKE`, which fold only A-Z. Filtering "edith" will not match "Edith" typed with an accented capital in the title, and sorting by title puts non-ASCII capitals out of place. A normalised, folded title column (a Room migration) would fix it.
- **Engine: pause while offline, reload, then a permanent error can start the next track by itself.** An engine follow-up, not a UI problem.
- **Playlist names are not unique.** Creating two playlists with the same name is allowed; there is no duplicate-name policy yet.
- **Auto-reload on reconnect:** Album, Artist and Playlist pages that opened offline stay on the offline state until Retry is pressed.
- **Scroll position after process death is not restored** on the detail pages.
- **Home `fresh` flag is never invalidated within a session**, and a manual refresh with no cached copy says "Showing saved content".
- **Shelf Retry refetches the whole Home feed**, not only the failed shelf.
- **Media3 notification artwork redirects** are not gated (tracked as a release gate: a redirect from an allowed host to another host is followed by Media3 itself).
- **No launcher icon and no app theme yet.** The manifest declares neither `android:icon` nor `android:theme` (also an open item in release-gates.md), so the app shows the system default icon and a default window theme.

## Live stream resolution (nightly smoke test, issue #4)

- **`PlaybackSmokeTest > fixedPublicTracksResolveToAnAudioUrl` has failed every night since 2026-11-01 (first run on record).** Status 2026-11-30: cause not determined; not fixed.
  - **What the logs show.** Every run with a recorded assertion message (the 12 runs from 2026-11-18 to 2026-11-29, runs 44296099828 to 46259306493) fails with the same text: `Could not resolve: [kJQP7kiw5Fk, 9bZkp7q19f0]`. The third fixed id, `dQw4w9WgXcQ`, resolves to an https audio URL with an expiry in the same runs, so the test got past it. Runs from 2026-11-01 to 2026-11-11 fail at the same assertion (earlier line numbers, line 15 and 16, then 19), but their message is not in the logs and the logs of 2026-11-16 and 2026-11-17 have expired; whether all three ids failed in early November is not known.
  - **What the logs do not show.** The old assertion printed only the ids. The runner log holds no player-response `playabilityStatus`, no reason text, no client name and no HTTP status, because the test JVM plants no logging tree and the adapter turned the library's exception into a bare message. Nothing in the evidence names a cause.
  - **What the evidence does and does not rule out.** One id resolving rules out a failure that is the same for every request: a blanket block of GitHub datacenter IPs, a bot-check or sign-in wall on every client, a stale client version/context that YouTube rejects outright, and a parser or API-shape change that breaks every response. It does not rule out a per-video cause that is only visible from a datacenter address (login-required or "not available" for these two label-owned videos), a per-client or PoToken-gated response that differs by video (the smoke test passes `poTokens = null`), or a defect in the fallback among clients for these two ids. These were not tested; the sandbox cannot reach YouTube.
  - **What changed.** The failure message now lists, per fixed id, `resolved` or the exception chain with the library's failure reason (`StreamResolveException.Reason`: `UNAVAILABLE`, `AGE_RESTRICTED`, `NO_PLAYABLE_STREAM`, `NETWORK`, ...), its message and its diagnostics text, with URLs and long token-like strings masked (`SmokeFailureReport`, unit-tested). `StreamUnavailableException` now keeps the library exception as `cause`. The assertions are unchanged. The next nightly run (03:17 UTC) after this lands carries the detail in its log; read it before changing anything else. Reading it: `reason=NETWORK` or `NO_PLAYABLE_STREAM` for all clients points to blocking or a token requirement; `UNAVAILABLE` or `AGE_RESTRICTED` for just these two ids points to the videos, not the app; an exception from the cipher or parser points to a code defect.
  - **Maintainer, from your own network** (residential IP, not a datacenter): (1) run the same command the workflow runs, `./gradlew :innertube:testDebugUnitTest -PrunSmoke=true --tests '*PlaybackSmokeTest' --console=plain -i`, and compare the failure text with the CI one; if all three pass at home but two fail on GitHub, the cause is the runner's address or a per-video datacenter restriction and the nightly should move to a schedule on your machine (as the issue text already suggests). (2) Run `scripts/capture-innertube-fixtures` (needs access to music.youtube.com), review `git diff innertube/src/test/resources/fixtures`, and commit; this also closes the parser gate. (3) Put the failure text from both places in issue #4.

## Dependency updates deferred (Dependabot PR #9)

- **material3 stays at 1.5.0-alpha27; 1.6.0-alpha01 is not applied.** The androidx batch (commit 84346c8, CI run 46330537845) failed in every job at `:designsystem:compileDebugKotlin`: `designsystem/src/main/kotlin/app/aria/designsystem/backdrop/internal/Paint.kt` lines 19 and 24 call `asFrameworkPaint()`, which the Compose graphics artifact pulled in with material3 1.6.0-alpha01 reports as deprecated ("Use platform-specific extension to get platform reference"), and the build treats that warning as an error. Reverted in a9aabf9; datastore 1.3.0, navigation 2.10.2 and hilt-navigation-compose 1.4.0 from the same batch were kept (CI green at 9839b5a). To retry: replace the `asFrameworkPaint()` calls with the platform extension the message names, then bump material3 on its own.

## Accessibility polish

- Seek and mini-player progress semantics update on every tick; coarser steps or `clearAndSetSemantics` would be calmer for TalkBack. Seek bar time labels are read twice.
- Shuffle and repeat toggles lack a non-colour cue beyond the icon change; state is announced but a `selected` role is not set.
- Banners and the playback error have no live region.
- The Queue current row is read twice (title and state) and has no non-colour cue other than the icon; the list does not scroll to the current row on open.
- The settings history row exposes redundant TalkBack stops, and the sleep menu does not mark the current choice.
- The liked heart on Home rows is a separate TalkBack stop; browse rows do not say their type.
- Onboarding: a permanently denied "Allow" gives no feedback; the page counter is announced on first composition.
- Loading-more on the Playlist page has no live region.

## UI polish

- Undo snackbar for "Remove from library".
- A stray 12dp gap from the dropdown menu in a row (queue and track rows).
- Reselecting the current tab does not scroll to top.
- The onboarding privacy page could name the YouTube image hosts in plain words.
- Suggestions fire one extra request after submit (the result is discarded); tapping a suggestion does not clear focus; the search query is not saved across process death.
- Malformed Library rows are dropped without a log line.
- Missing tests: Not now / at-limit queue states, androidTests for the add-to-playlist dialog and local playlist, retry on the local playlist Error state, Error and Offline states at 2x font, per-shelf Retry, ViewModel `CancellationException` rethrow tests.
- Inset policy: undecided, see the "Edge-to-edge and insets" item in [manual-device-checklist.md](manual-device-checklist.md).
- Debug builds plant a Timber DebugTree, and the InnerTube log forwarder (ExtractorSession) and one podcast-id log line (YouTube.kt) can put URLs or ids in logcat. Release builds plant no tree, so nothing leaks from a release; consider keeping the forwarder at WARN or redacting query strings.
