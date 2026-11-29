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
