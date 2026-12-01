# Aria Lyrics (sub-project 4) — Design

Status: approved after stress-test (see "Stress Test Results" at the end, which overrides earlier sections where they differ). Date: 2026-12-01. Builds on the foundation spec (section 7.1 provider policy, 7.2 privacy), the playback core and the UI shell (sub-project 3, complete).

## 1. Goal and scope

Show lyrics for the current track: plain, line-synced and word-synced; auto-scroll and highlight; tap a line to seek; per-track sync offset; translation; offline cache; provider selection. It fills the empty lyrics slot on Now Playing and adds a full lyrics page.

In scope (chosen in brainstorming): the user can paste text or import an .lrc/.txt file as lyrics for a track; it is parsed by the same bounded parsers, stored only on the device with provider id `user`, wins over provider lyrics for that track until removed, and is never sent anywhere.

Out of scope: automatic prefetch, karaoke recording, a lyrics text editor beyond paste/import, a Listen-Together lyrics sync.

## 2. Decisions taken in brainstorming

| Topic | Decision |
|---|---|
| Providers | LRCLIB, YouTube Music (InnerTube timed lyrics, already in `:innertube`), KuGou, BetterLyrics, SimpMusic, YouLy+ |
| Translation | Provider-supplied translations; plus on-device ML Kit in the GMS flavor only; FOSS flavor shows provider translations only |
| Fetch timing | Only when the lyrics view is opened for a track; results (including NotFound) cached offline; no background prefetch |
| UI | Preview in the Now Playing slot (both skins) plus a full-screen lyrics page; users can paste/import their own .lrc for a track |
| Architecture | New `:lyrics` module (reserved in `ModuleGraphRules`: may depend on `:domain`, `:core`) |

Provider tiers (foundation 7.1): LRCLIB, BetterLyrics, SimpMusic = Tier 1, on by default. YouTube Music = on (the app depends on it). KuGou and YouLy+ = Tier 2: disclosed, individually switchable, KuGou off by default. YouLy+ default is decided at vetting (off unless its record shows a public, intended-for-use API). Every provider is remotely disable-able through the registry.

## 3. Architecture

- `:domain` — `LyricsProvider.fetch(request): LyricsResult`, `LyricsRequest(trackId, title, artists, album?, durationMs?)`, `LyricsResult = Found(Lyrics) | NotFound | Failed(reason: FailureKind)`, `Lyrics(syncKind: PLAIN|LINE|WORD, lines: List<LyricLine>, plain: String, translation: Translation?, providerId)`, `LyricLine(startMs, endMs?, text, words: List<LyricWord>)`, `LyricWord(startMs, endMs, text)`, `LyricsRepository` (flow of `LyricsState`), `LyricsSettings`. Pure Kotlin. The old `LyricsProvider.lyrics(track): Result<String?>` is replaced (only the interface and a fake use it).
- `:lyrics` — one adapter per provider (`LrcLibProvider`, `YouTubeMusicLyricsProvider` bridging `:innertube` through an app-level adapter so `:lyrics` stays free of `:innertube`, `KuGouProvider`, `BetterLyricsProvider`, `SimpMusicProvider`, `YouLyPlusProvider`), parsers (`LrcParser`, `EnhancedLrcParser`, `TtmlParser`), the shared hardened HTTP client factory, and `LyricsLineFinder`.
- `:data` — `LyricsDao`, widened `lyrics` table (Room schema v3), `LyricsRepositoryImpl` (cache, provider order, provider memory per track, offset per track), `LyricsSettings` over DataStore.
- `:app` — `ui/lyrics/*` (slot content, `LyricsScreen`, `LyricsViewModel`), Settings section, DI, Navigation route; screens import only `:domain` types (existing guards apply).
- GMS flavor — `MlKitTranslator : TextTranslator`; FOSS flavor binds a `NoOpTranslator` that reports "unavailable". The contract `TextTranslator` lives in `:domain`.

## 4. Data and cache

- Room v3 (migration `MIGRATION_2_3`, never destructive; exported schema and migration test required): `lyrics` gains `sync_kind`, `fetched_at`, `offset_ms` (default 0), `status` (FOUND | NOT_FOUND), `lines_json` (bounded), keeps `lyrics`, `provider`, `translatedLyrics`, `translationLanguage`, `translationMode`. Existing rows migrate as `PLAIN` or `LINE` by sniffing LRC tags.
- NotFound is cached for 7 days; Failed is never cached. Found is kept until the user re-fetches or the track is removed; cache cap: 5,000 tracks, LRU by `fetched_at` access.
- Translation cache: per track and target language; replaced when the provider changes.
- Backup rules: `aria.db` is already excluded from Android backup; no change. A future in-app backup (sub-project 6) decides whether lyrics are included.

## 5. Parsing

- Pure functions, no I/O: `LrcParser` ([mm:ss.xx], multiple tags per line, offset tag `[offset:]` honoured within clamp, metadata tags ignored), `EnhancedLrcParser` (`<mm:ss.xx>` word tags), `TtmlParser` (word spans, bounded nesting, no external entities, DTD disabled).
- Limits: body ≤ 512 KiB, ≤ 3,000 lines, ≤ 200 words per line, text per line ≤ 2,000 chars; over limit means `Failed(MALFORMED)`.
- Times are clamped to `0..durationMs` when the duration is known; out-of-order lines are sorted stably.
- `LyricsLineFinder.currentIndex(lines, positionMs + offset)`: binary search, O(log n), pure and tested incl. ties, empty lists, one line, positions before the first and after the last line.

## 6. Provider rules (security)

- https only, exact host allow-list per provider, no redirect off the host, `followRedirects(false)` with a per-hop check (same pattern as the image gate), connect/read timeouts, response size cap before parsing, no cookies, no custom user-agent that identifies the user, no auth tokens stored.
- Sent: title, primary artist, album (if any) and duration (rounded to seconds), and only to enabled providers, only when the lyrics view is opened.
- Never logged: URLs, query strings, lyric text, titles. Logs carry provider id and failure kind only.
- Each provider has `docs/providers/<name>.md` (endpoint, tier, owner, kill switch, fallback, data sent, when sent, opt-in) and a row in the regenerated `docs/data-flow.md`; a provider without a record fails the provenance check.
- The registry kill switch disables a provider without an app update; a disabled provider is skipped silently and shown as "disabled by the project" in Settings.

## 7. Repository behaviour

`LyricsRepository.state(track)`: emit Loading; if a cached FOUND (or user) entry exists, emit Lyrics at once and stop; if cached NOT_FOUND inside its window, emit NotFound; otherwise try enabled providers in the user's order, falling through on NotFound or Failed; a stored `user` lyric wins over everything; otherwise the first Found wins, is cached and remembered as the track's provider; if all providers answered NotFound cache NotFound; if any Failed and none Found emit Unavailable(Offline | Error) without caching. `refetch(providerId)` bypasses the cache for one chosen provider. All flows recover after errors (no terminal `catch`), cancellation is rethrown.

## 8. UI

- **Slot (Now Playing, both skins, shared state):** current line (+ next line if space); states Loading / NotFound / Unavailable (with Retry) / Lyrics; tapping opens the page; the slot is one accessible control with a text description of its state.
- **Lyrics page (`LyricsRoute`, full screen):** auto-scroll centres the current line and pauses while the user scrolls, with a "Jump to current" button; current line highlighted, word-by-word for WORD sync; tap a line to seek; offset control (±100 ms steps, saved per track, shown as "+0.3 s"); provider picker (lists enabled providers, marks the one in use); translation toggle (shown as a second line under each line); plain lyrics render as ordinary scrolling text.
- Position comes from the existing `positionMs` flow; the highlighted index is derived once per tick via `LyricsLineFinder` and only the affected rows recompose (stable keys per line index).
- Own lyrics: the page menu offers "Add my own lyrics" (paste or pick a .lrc/.txt through the system file picker, no storage permission) and "Remove my lyrics"; input is bounded by the parser limits, parsed with the same parsers, shown with a "your lyrics" label.
- Settings: lyrics section with per-provider switch and order (up/down buttons, no drag-only control), translation target language, "Clear lyrics cache".
- Accessibility: current line announced once when it changes (polite live region, throttled), controls ≥ 48 dp with labels, correct at 2x font and pseudolocale, no colour-only highlight (also weight/underline), TalkBack alternative for any gesture.
- No `statusBarsPadding()`, no fixed-height states inside lazy lists, strings and plurals in resources, images (none) n/a.

## 9. Error handling

Provider failure → next provider; all failed → Offline/Error with Retry (not cached); malformed response = that provider failed; DAO error → treated as cache miss with a logged failure kind; a throwing provider never crashes shared state (`recovering` in flows); cancellation is never swallowed.

## 10. Testing

- Pure unit: all three parsers (valid, malformed, hostile: huge, deep nesting, entity expansion, control chars), limits, `LyricsLineFinder`, provider ordering and fall-through, cache window logic, migration 2→3 (instrumented/Robolectric schema test), settings round-trip.
- Provider adapters: parser/mapping tests from fixtures. The sandbox cannot reach lyric servers, so fixtures start as hand-written samples labelled UNVERIFIED; the maintainer-run capture script (extended to lyrics) records real ones; live verification is a release gate.
- Repository: fake DAO and providers; Found/NotFound/Failed combinations, refetch, kill switch, no-terminal-catch recovery.
- Compose: slot states in both skins (the existing skin contract test is extended), page auto-scroll pause/resume, tap-to-seek, offset control, provider picker, translation toggle, 2x font and pseudolocale.
- Guards: `:lyrics` imports only `:domain`/`:core`; screens never import `:lyrics`/`:data`; provider-record check; UI-strings check; manifest-surface check unaffected (no new component, no new permission).

## 11. Release gates and risks

- Providers are third-party servers (BetterLyrics, SimpMusic, YouLy+, KuGou) that can change or vanish; live verification and the kill switch are gates; app-level behaviour degrades to the next provider.
- KuGou and YouLy+ terms/ownership to be recorded at vetting; any provider whose record cannot be completed does not ship.
- On-device translation (GMS flavor) adds an ML Kit dependency and model downloads; license/provenance entry and a data-flow line ("model download from Google") required; FOSS flavor has no such dependency.
- Lyrics are copyrighted text: the app only displays text fetched at the user's request, caches it locally on the device, and never redistributes it; the privacy policy and `docs/data-flow.md` state this. No lyric text in logs, crash reports or analytics (none exist).

## 12. Cut order (if the date slips)

Word-by-word highlight → on-device translation → offset control → provider reordering UI. Never cut: security rules, accessibility, the cache, the kill switch, tests.

## 13. Open items for the plan

- Exact endpoints and request shapes per provider come from reading each provider's code and docs in the reference apps (Echo, Metrolist, Meld) during the plan; the sandbox cannot call them.
- Decide YouLy+ and KuGou default state after vetting records are written.
- Decide the cache cap numbers after measuring a typical lyric row size.

## Stress Test Results: Aria lyrics design

### Resolved Decisions (9 branches, all agreed)
1. **Provider order and latency:** providers are queried sequentially (not in parallel, to limit what is sent where): cache, user lyrics, then enabled providers in order; 4 s per provider, 12 s total; the page shows "Searching…" with the provider being tried; a provider failing 3 times in a row is skipped for 10 minutes.
2. **Wrong-version matches:** accept a provider result only if its duration is within ±3 s of the track's (when both known; otherwise mark "unverified match"); show the matched title/artist on the page; a "Wrong lyrics?" action rejects that provider for the track (remembered) and tries the next.
3. **Copyright and cache lifetime:** keep the offline cache; Found entries expire after 90 days (refreshed on open); "Clear lyrics cache" button; lyrics never leave the phone except in provider requests (not in backups, logs, crash reports or repo fixtures; fixtures use short synthetic text only); new release gate "lyrics licensing review before public beta"; privacy text says lyrics come from third-party providers and Aria does not host or redistribute them. Not legal advice.
4. **Room schema:** additive migration 2→3 that adds new tables (`lyrics_cache`, `lyrics_user`); old `lyrics` rows are copied where the format is recognisable; the old table is left in place and ignored; migration test runs from the exported v2 schema; the no-destructive-migration check stays on. (Replaces "widen the lyrics table" in section 4.)
5. **YouTube provider:** app-level adapter (`:lyrics` never imports `:innertube`, guarded by a test); LINE or PLAIN only; trusted by video id so no duration check; tried first for YouTube tracks.
6. **Word-sync cost:** cap 10,000 words per track (replaces the 3,000 × 200 limit); parse once off the main thread; binary-search index; only the current line recomposes at word level; position updates throttled to about 30 Hz for lyrics; a test resolves 1,000 positions over a 10,000-word track quickly.
7. **User lyrics:** system file picker or paste, hard 512 KiB read cap (abort, not truncate), UTF-8 text or LRC only (no TTML for user files), BOM and control characters stripped; stored in `lyrics_user` so "Clear lyrics cache" does not delete them; "Remove my lyrics" per track; never sent to any provider, never logged.
8. **Translation:** language packs download only after explicit confirmation (Wi-Fi by default, setting for mobile data); "Unavailable" when the pack is missing or offline; translations cached per track and language and cleared with the lyrics cache; the FOSS release is verified by a build check to contain no ML Kit classes.
9. **Provider trust:** providers without verified fixtures or without a complete vetting record ship OFF by default. First build defaults: LRCLIB and YouTube Music ON; BetterLyrics, SimpMusic, YouLy+ and KuGou OFF until real fixtures exist and the parser is checked against them (replaces the Tier-1 "on by default" line in section 2); lyric text is rendered as plain text only (hostile-input test: markup, control characters, very long lines); provider failure counters are local only (a "Provider status" line in Settings), no telemetry.

### Changes Made
Sections 2, 4, 5, 6 and 7 are amended by the decisions above (provider defaults, additive tables, limits, sequential querying with timeouts, duration check, expiry, user-lyrics storage). Where the body and this section differ, this section wins.

### Deferred / Parking Lot
- Reflexion additions for the plan: (a) a lyrics fetch must be cancelled or ignored when the track changes mid-fetch (stale result guard, with a test); (b) LRCLIB's public API is documented but also unverified from the sandbox, so its parser test starts from a sample marked UNVERIFIED like the others; (c) concurrent opens of the same track share one in-flight fetch (single-flight).
- Exact endpoints/response shapes per provider come from reading the reference code during planning; live verification and the lyrics licensing review are release gates.
- Cache size caps and the exact retry window after NotFound (7 days) can be tuned after real measurements.

### Confidence Assessment
- Overall: Medium-high. Design and security posture are sound; the main uncertainty is that no provider has been exercised against a real server from this environment.
- Areas of concern: third-party server stability; rights position of cached lyrics (needs a human decision before beta); ML Kit model-download UX in the GMS flavor.
