# Aria Lyrics Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use beads-superpowers:subagent-driven-development (recommended) or beads-superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax. (`bd` is not used for this plan; track tasks with the task list.)

**Goal:** Lyrics for the current track: plain, line-synced and word-synced; a preview in the Now Playing slot of both skins and a full lyrics page with auto-scroll, current-line and word highlight, tap-to-seek, a per-track sync offset, provider picker, "Wrong lyrics?", translation, and the user's own pasted or imported lyrics; an offline cache with expiry; per-provider settings. Providers are queried sequentially from the lyrics view only. In the first build only LRCLIB and YouTube Music are on; BetterLyrics, SimpMusic, YouLy+ and KuGou ship OFF until real captured fixtures exist (ADR-0004).

**Architecture:** New pure-JVM module `:lyrics` (allowed to depend on `:domain`, `:core`; in practice only `:domain`) holds the three parsers, the hardened HTTP client, six provider adapters and `DefaultLyricsRepository` (the orchestrator over a `LyricsStore` interface). `:domain` holds every contract and model (`Lyrics`, `LyricsResult`, `LyricsProvider`, `LyricsRepository`, `LyricsStore`, `LyricsSettings`, `TextTranslator`, `LyricsLineFinder`). `:data` implements `LyricsStore` over two new Room tables (schema v3) and persists `LyricsSettings` in the existing DataStore. `:innertube` gets one adapter (`YouTubeLyricsSource`) so `:lyrics` never imports it. `:app` adds `ui/lyrics/*`, the slot content in both Now Playing skins, a Settings section, DI and one navigation route; the GMS flavor binds `MlKitTranslator`, the FOSS flavor binds `NoOpTranslator`. Spec: `.internal/specs/2026-12-01-aria-lyrics-design.md` (its "Stress Test Results" section overrides earlier sections). ADRs: `docs/decisions/ADR-0004-lyrics-providers-and-cache.md`, `ADR-0003`. Model plan for format and conventions: `.internal/plans/2026-11-08-aria-ui-shell.md`.

**Tech Stack:** Kotlin 2.4.21, Compose 1.12.0, Material3 1.5.0-alpha27, Navigation Compose 2.10.2 (type-safe routes), Hilt 2.60.1, Room 2.8.5, Preferences DataStore 1.3.0, Ktor 3.6.1 (innertube only), coroutines 1.11.0, kotlinx-serialization-json 1.13.0, Robolectric 4.18.1 (SDK 35), AGP 9.3.1, Gradle 9.9.2 (wrapper properties), KSP 2.3.14, JVM 21. New in this plan: OkHttp (`com.squareup.okhttp3:okhttp`, JVM, `:lyrics` only) and, GMS flavor only, ML Kit `com.google.mlkit:translate` and `com.google.mlkit:language-id`. Versions are read from `gradle/libs.versions.toml` (it is newer than the UI shell plan's table); the three new coordinates are candidates until Task 0 resolves them.

**Verification caveat (read first):** the sandbox cannot run Gradle and cannot reach Maven or any lyrics server. **CI is the only compiler.** Code below is uncompiled; "Expected" lines are predictions. Fix code, not expectations. Read CI with `env -u GH_TOKEN gh api repos/iamutsavrajoria/Aria-Music/actions/runs?event=push&per_page=1` and failure annotations via `check-runs/<jobId>/annotations`. A task is done only when CI is green for its commit. **No provider endpoint, host, query parameter or response shape in this plan is verified.** The reference apps (Metrolist, Echo, Meld) are not in the sandbox and no repo document records a lyrics endpoint. Every endpoint constant lives in one file (`lyrics/.../ProviderEndpoints.kt`, Task 7) and is a *candidate written from memory*; every sample response is a hand-written synthetic fixture named `*.unverified.json` with short invented text; the maintainer-run capture (Task 8, extended per provider) confirms or corrects both. Where this plan says "UNVERIFIED" the claim is exactly that.

## Global Constraints

- Versions: as in Tech Stack (read from the catalog). `compileSdk 37`, `targetSdk 36`, `minSdk 26`.
- Module rules (`ModuleGraphRules`, **unchanged**; `:lyrics` is already reserved): `:lyrics` depends on `:domain` (and may on `:core`) only, never on `:data`, `:innertube`, `:playback`, `:app`. `:data` on `:domain`, `:core`. **Screens, view models and composables never import `app.aria.data.*`, `app.aria.innertube.*` or `app.aria.lyrics.*`**; only `app/src/main/kotlin/app/aria/music/di/` may (Task 2 extends `scripts/check-screen-imports.sh`). `checkModuleGraph` stays green.
- Deviations from the spec text, forced by the module rules and recorded in the coverage table: (1) `LyricsRepositoryImpl` lives in `:lyrics` (`DefaultLyricsRepository`) over a `LyricsStore` interface implemented in `:data`, because `:data` may not depend on `:lyrics` and the repository needs the parsers; (2) `LyricsLineFinder` lives in `:domain` because view models may not import `:lyrics`; (3) the YouTube adapter lives in `:innertube/adapter` (like `YouTubeRadioSource`) and is wired in `app/.../di/`.
- Track IDs only through `TrackId`. Every new file starts with `// SPDX-License-Identifier: GPL-3.0-only` (XML: `<!-- SPDX-License-Identifier: GPL-3.0-only -->`; shell and Python: `#` form after the shebang).
- **Lyrics policy numbers (exact, from the spec and stress test; one object `LyricsPolicy` in `:domain`, Task 1):** body <= 512 KiB (524,288 bytes); <= 10,000 words per track (replaces 3,000 x 200); text per line <= 2,000 characters; <= 10,000 lines (assumption: the spec dropped the 3,000-line limit together with the word cap; this plan keeps a line cap equal to the word cap); over any limit means `Failed(MALFORMED)` (`TOO_LARGE` when the byte cap is hit); times clamped to `0..durationMs` when known; out-of-order lines sorted stably; provider duration tolerance +-3,000 ms; per-provider timeout 4,000 ms, total 12,000 ms; circuit breaker 3 consecutive failures -> skipped 10 minutes (600,000 ms); NotFound cached 7 days; Found expires 90 days after last open (refreshed on open); Failed never cached; cache cap 5,000 tracks, LRU by last access; offset step 100 ms; position updates throttled to about 30 Hz (33 ms) for lyrics; user lyrics hard read cap 512 KiB, abort not truncate.
- **Provider rules (spec 6):** https only; exact host allow-list per provider; `followRedirects(false)` with a per-hop host check before any connection is opened (same pattern as `RedirectGateInterceptor`); no cookies; no `Authorization`; no custom User-Agent that identifies the user (OkHttp's default is left alone); response size cap enforced while reading, before parsing; GET only; sent data is title, primary artist, album (if any) and duration rounded to seconds, only to enabled providers, only when the lyrics view is opened. Never logged: URLs, query strings, titles, lyric text (logs carry provider id and `FailureKind` only, through `LyricsLogger`). Every provider has `docs/providers/<name>.md`; a provider id without a record fails `scripts/check-provider-records.py` (Task 2).
- **Defaults (stress decision 9, exact):** enabled = `youtube-music` and `lrclib`; order = `youtube-music, lrclib, betterlyrics, simpmusic, youlyplus, kugou`; `betterlyrics`, `simpmusic`, `youlyplus`, `kugou` OFF. A pinned test fails if the default set changes.
- **Database:** schema 2 -> 3 in Task 12, **additive only**: new tables `lyrics_cache` and `lyrics_user`; the old `lyrics` table stays in place and is ignored (rows copied where recognisable). `AppModule` never falls back to destructive migration (`scripts/check-no-destructive-migration.sh`). `data/schemas/app.aria.data.AriaDatabase/2.json` stays committed (the migration test reads it); `3.json` is **regenerated from CI** (the `ci.yml` steps "Print schema as annotations when it changed" and "Upload schema when it changed"; reconstruct with `base64 -d | gunzip` or `gh run download` and commit) and `data/expected-schema.txt` updated.
- No analytics, Firebase or crash services. Cleartext off. No new WebViews. **No new manifest component and no new permission** (user lyrics use the system picker through `ActivityResultContracts.OpenDocument`, which needs no storage permission); `scripts/check-manifest-surface.sh` must stay green and unchanged.
- UI rules (as the UI shell plan): every screen has loading, empty, error and offline states; every user-visible string including content descriptions lives in `app/src/main/res/values/strings.xml` (`scripts/check-ui-strings.sh`); plurals via `pluralStringResource`; numbers and durations through `Formatters`; English only; interactive targets >= 48 dp; layouts survive font scale 2.0 and `en-XA`. **UI conventions:** `XUiState` sealed; `XViewModel` is `@HiltViewModel` taking only `:domain` interfaces and app classes; `XContent(state, actions, modifier)` stateless and what tests call; `XScreen(viewModel = hiltViewModel())` thin; test tags are `TAG_...` constants in the screen file; Compose tests live in `app/src/androidTest/kotlin/app/aria/music/ui/` (sub-package `lyrics`) with `createComposeRule()` and `AriaTestTheme { }`, never Hilt; **one `setContent` per test**; **scroll into view before click** (`performScrollTo()`); **no `statusBarsPadding()`**; **no fixed-height state composables inside lazy lists** (loading, empty and error states are separate branches outside the `LazyColumn`); view-model tests use an **unconfined test dispatcher** (`Dispatchers.setMain(UnconfinedTestDispatcher())`); a failing `runTest` that leaks a ticker hangs CI, so release long-lived collectors through `backgroundScope`; `Dispatchers.setMain` is reset in `@After`.
- Flows: every flow shown on screen is built with `recovering(...)` (Task 19) or an equivalent that has **no terminal `catch`**; `CancellationException` is always rethrown; a throwing provider never reaches shared state.
- Lyrics text is rendered as plain text only: `Text(String)` with no `AnnotatedString` built from provider data, no `LinkAnnotation`, no HTML or Markdown, no `ClickableText`; control characters are stripped by the parsers (Task 3) and a hostile-input Compose test exists (Task 21).
- **CI facts.** Jobs: `verify` (static checks, `build test` including `:lyrics:test`, both flavors, schema-unchanged, licenses), `glass-ui`, `playback-service`, `app-ui` (API 26/34, package `app.aria.music.ui` and sub-packages). **CI scope per task (as UI shell S2):** a task that adds Compose tests runs `app-ui` on API 34 only; API 26 and 34 both run at the **slice boundaries (after Tasks 11, 15, 22) and on the final commit**. All third-party Actions stay pinned to full SHAs (`scripts/check-actions-pinned.sh`); reuse the ones already in `ci.yml`.
- **CI iteration policy.** Read library source (pinned tag) or the Task 0 spike before using a third-party API; do not guess. At most **4 push-and-fix CI rounds per task**, then stop and report the failing annotations and what was tried. On failure change production code only: **never weaken, skip or baseline a test, lint rule, `checkModuleGraph`, the license check, `scripts/check-webview-safety.sh`, `check-ui-strings.sh`, `check-screen-imports.sh`, `check-image-loader.sh`, `check-manifest-surface.sh`, `check-provider-records.py` or the FOSS ML Kit check** to get green (a test expectation that is itself wrong may be fixed and the commit message says so). Known flakes: none recorded for this sub-project; a rerun without code change is allowed once and must be mentioned in the commit message.
- **Cut order (fixed, spec 12):** word-by-word highlight (Task 24), then on-device translation (Task 25), then the offset control (the offset step of Task 22), then the provider reordering UI (the order buttons of Task 23). Never cut: security rules, accessibility, the cache, the kill switch, tests.
- **Execution process.** Each implementer commits locally after every checkbox step and appends a line to `.internal/sdd/2026-12-01-aria-lyrics/progress.md`. On any agent failure the controller first runs `git status`, `git log` and reviews the diff, then resumes or hands over; never re-dispatches blind. One task per agent, one push per task, CI green before the next. Slice boundaries (API 26 + 34): after Task 11 (providers and parsers complete, no UI), after Task 15 (data and repository complete), after Task 22 (UI complete); the maintainer device pass happens after Task 22 and before Tasks 23 to 26 only if the date slips.

## File Structure

```
domain/src/main/kotlin/app/aria/domain/
  Lyrics.kt          (create)  SyncKind, FailureKind, LyricWord, LyricLine, Translation, Lyrics, LyricsRequest, LyricsResult, LyricsProvider (replaces the one in Sources.kt),
                               LyricsProviderIds, LyricsPolicy, LyricsState, CacheStatus, StoredLyrics, LyricsStore, UserLyricsInput, UserLyricsResult, ProviderHealth,
                               LyricsRepository, LyricsKillSwitch, LyricsLogger, TrackLyricsSource, RawLyricsText
  LyricsSettings.kt  (create)  LyricsSettings (+ normalized, move, activeOrder), TextTranslator, TranslatorStatus, TranslateResult
  LyricsLineFinder.kt(create)  currentIndex, currentWordIndex, offset clamp
  Settings.kt        (modify)  AppSettings gains `lyrics: LyricsSettings` (last parameter)
  Sources.kt         (modify)  old LyricsProvider removed
domain/src/testFixtures/.../testing/LyricsFakes.kt   FakeLyricsProvider, FakeLyricsStore, FakeLyricsRepository, FakeTextTranslator, LyricsSamples
lyrics/                                                (create module, pure JVM)
  build.gradle.kts
  src/main/kotlin/app/aria/lyrics/
    parse/ LyricsText.kt (sanitize + limits), LrcParser.kt, EnhancedLrcParser.kt, TtmlParser.kt, LyricsSerializer.kt, ParseResult.kt
    http/  LyricsHttp.kt, HostPolicy.kt, ProviderEndpoints.kt, BoundedBody.kt
    provider/ LrcLibProvider.kt, YouTubeMusicLyricsProvider.kt, KuGouProvider.kt, BetterLyricsProvider.kt, SimpMusicProvider.kt, YouLyPlusProvider.kt, ProviderSupport.kt
    DefaultLyricsRepository.kt, ProviderBreaker.kt, Flights.kt, TranslationCoordinator.kt, UserLyricsImporter.kt, NoOpTranslator.kt
  src/test/kotlin/app/aria/lyrics/...   src/test/resources/fixtures/*.unverified.json, fixtures/CAPTURE.md
data/.../entities/LyricsCacheEntity.kt, LyricsUserEntity.kt; LyricsDao.kt; LyricsStoreImpl.kt; AriaMigrations.kt (MIGRATION_2_3); AriaDatabase.kt (v3); DataStoreSettingsRepository.kt (lyrics keys)
data/schemas/app.aria.data.AriaDatabase/3.json (from CI); data/expected-schema.txt
innertube/.../adapter/YouTubeLyricsSource.kt
app/src/main/kotlin/app/aria/music/
  di/ LyricsModule.kt (create), AppModule.kt (modify: MIGRATION_2_3)
  ui/lyrics/ LyricsUiState.kt, LyricsViewModel.kt, LyricsSlot.kt, LyricsScreen.kt, LyricsParts.kt, AutoScroll.kt, UserLyricsDialog.kt
  ui/settings/ LyricsSettingsSection.kt, LyricsSettingsViewModel.kt
  ui/shell/ Routes.kt (LyricsRoute), AriaNavHost.kt (modify)
app/src/gms/kotlin/app/aria/music/di/TranslatorModule.kt + MlKitTranslator.kt ; app/src/foss/kotlin/app/aria/music/di/TranslatorModule.kt
scripts/ check-lyrics-imports.sh (+test), check-provider-records.py (+test), check-lyrics-fixtures.py (+test), check-foss-no-mlkit.sh (+test), capture-lyrics-fixtures (maintainer-run)
docs/ providers/{lrclib,kugou,betterlyrics,simpmusic,youlyplus}.md, providers/youtube-music.md, data-flow.md, release-gates.md, known-issues.md, manual-device-checklist.md, CODEBASE_AUDIT.md, MASTER_DEVELOPMENT_DOCUMENT.md, spikes/2026-12-lyrics-apis.md; PRIVACY.md
```

---

### Task 0: Spike, dependency resolution, `:lyrics` skeleton and compile canary (no logic)

Slice 1. The sandbox could not reach Maven; every new coordinate is a candidate. Settle versions and API shapes before code depends on them, and create the empty module so later tasks only add files.

**Files:**
- Create: `lyrics/build.gradle.kts`, `lyrics/src/main/kotlin/app/aria/lyrics/Canary.kt`, `app/src/gms/kotlin/app/aria/music/di/MlKitCanary.kt`, `docs/spikes/2026-12-lyrics-apis.md`
- Modify: `settings.gradle.kts`, `gradle/libs.versions.toml`, `app/build.gradle.kts`, `docs/provenance.csv`

**Interfaces:**
- Produces: catalog aliases `libs.okhttp`, `libs.mlkit.translate`, `libs.mlkit.language.id`; Gradle module `:lyrics`; the spike doc.

**Acceptance Criteria:**
- `verify` is green with `:lyrics` included, the three new libraries resolved and `checkLicense` passing for OkHttp. ML Kit's license is **expected to fail `checkLicense`** on the GMS release classpath (proprietary SDK terms); this task does not weaken the check: it records the exact failing coordinate and license name in the spike doc, and Task 25 adds one narrow entry for it after a maintainer decision (listed in the assumptions). Until then the ML Kit dependency is added **in Task 25, not here**; Task 0 only proves OkHttp and the JSON API, and probes ML Kit coordinates with `curl` and a one-off CI resolution of a detached configuration (Step 3).
- The spike doc records version, source and date for each coordinate and the third-party signatures read, and a "Reference apps not available" section stating that no endpoint is verified.

- [ ] **Step 1: Try the registries.** `curl -sS -m 20 https://repo1.maven.org/maven2/com/squareup/okhttp3/okhttp/maven-metadata.xml`, and `https://dl.google.com/android/maven2/com/google/mlkit/translate/maven-metadata.xml`, `.../com/google/mlkit/language-id/maven-metadata.xml`. If reachable take `<release>` of the newest stable; if the proxy answers 403 (the UI-shell planner's did), say so in the doc and use the candidates.
- [ ] **Step 2: Catalog and module.** In `gradle/libs.versions.toml` add under `[versions]` (candidates, replace with Step 1 values when known): `okhttp = "5.3.2"`, `mlkitTranslate = "17.0.3"`, `mlkitLanguageId = "17.0.6"`; under `[libraries]`:

```toml
okhttp = { module = "com.squareup.okhttp3:okhttp", version.ref = "okhttp" }
mlkit-translate = { module = "com.google.mlkit:translate", version.ref = "mlkitTranslate" }
mlkit-language-id = { module = "com.google.mlkit:language-id", version.ref = "mlkitLanguageId" }
```

`settings.gradle.kts`: add `include(":lyrics")` after `include(":innertube")`. `lyrics/build.gradle.kts`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
plugins {
    id("org.jetbrains.kotlin.jvm")
}

kotlin { jvmToolchain(21) }

tasks.withType<Test> { useJUnit() }

dependencies {
    api(project(":domain"))
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(kotlin("test"))
    testImplementation(libs.coroutines.test)
    testImplementation(testFixtures(project(":domain")))
}
```

`docs/provenance.csv`: add `lyrics,,,,original,"Lyrics parsers, hardened HTTP client, provider adapters and repository written for Aria; provider endpoints are unverified candidates (see docs/providers)"`. `app/build.gradle.kts`: add `implementation(project(":lyrics"))` (used from Task 19; the module graph allows `:app` anything).
- [ ] **Step 3: Compile canary.** `lyrics/src/main/kotlin/app/aria/lyrics/Canary.kt` (deleted in Task 7, grepped in Task 26) uses every new third-party API exactly as Tasks 3 to 11 will, so a wrong call shape fails here:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

internal class CanaryHosts(val hosts: Set<String>)

internal class CanaryGate : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request: Request = chain.request()
        val hosts = request.tag(CanaryHosts::class.java) ?: throw IOException("no hosts")
        var hops = 0
        while (true) {
            if (request.url.host !in hosts.hosts) throw IOException("host")
            val response = chain.proceed(request)
            if (response.code !in setOf(301, 302, 303, 307, 308)) return response
            val target: HttpUrl? = response.header("Location")?.let { response.request.url.resolve(it) }
            response.close()
            if (target == null || ++hops > 3) throw IOException("redirect")
            request = request.newBuilder().url(target).method("GET", null).build()
        }
    }
}

internal fun canaryClient(): OkHttpClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false).cookieJar(CookieJar.NO_COOKIES)
    .connectTimeout(4, TimeUnit.SECONDS).readTimeout(4, TimeUnit.SECONDS).callTimeout(4, TimeUnit.SECONDS)
    .addInterceptor(CanaryGate()).build()

internal fun canaryRequest(): Request =
    Request.Builder().url("https://example.org/x".toHttpUrl().newBuilder().addQueryParameter("q", "a b").build())
        .tag(CanaryHosts::class.java, CanaryHosts(setOf("example.org"))).get().build()

internal fun canaryBodyRead(response: Response, cap: Long): Long {
    val source = response.body.source()
    val buffer = okio.Buffer()
    while (buffer.size <= cap) { if (source.read(buffer, 8_192L) < 0L) break }
    return buffer.size
}

internal fun canaryJson(text: String): String? {
    val root = Json.parseToJsonElement(text)
    val first = (root as? JsonArray)?.firstOrNull() as? JsonObject
    return first?.get("x")?.jsonPrimitive?.content
}
```

`app/src/gms/kotlin/app/aria/music/di/MlKitCanary.kt` is **not** created here (Task 25 does it, because adding the dependency now would put an unlicensed SDK on `gmsReleaseRuntimeClasspath` and turn `verify` red). Instead record in the spike doc the ML Kit API shapes to confirm in Task 25 (`TranslatorOptions.Builder().setSourceLanguage(..).setTargetLanguage(..).build()`, `Translation.getClient(options)`, `Translator.downloadModelIfNeeded(DownloadConditions)`, `Translator.translate(String): Task<String>`, `LanguageIdentification.getClient().identifyLanguage(String): Task<String>`, `RemoteModelManager`), all **(verify)**.
- [ ] **Step 4: Write the doc and push.** `docs/spikes/2026-12-lyrics-apis.md` sections: how read; coordinates table (version, source, date); OkHttp signatures read from the pinned tag (`Request.tag(Class)`, `Request.Builder.tag(Class, T)`, `Response.body` non-null in 5.x, `HttpUrl.resolve`, `Interceptor.Chain.proceed`); "Reference apps not available: no lyrics endpoint is verified; candidates live in `ProviderEndpoints.kt` (Task 7)"; plan changes needed. Push; `verify` green. Commit `docs(spike): lyrics dependency and API findings; chore: :lyrics module skeleton`. A BLOCKED conclusion is reported to the controller before Task 1.

---

### Task 1: Domain contracts, models, settings type and fakes

Slice 1. Everything later consumes these names. `LyricsProvider` in `Sources.kt` is replaced (nothing but the interface used it; no fake existed).

**Files:**
- Modify: `domain/src/main/kotlin/app/aria/domain/Sources.kt` (delete the old `LyricsProvider`), `domain/src/main/kotlin/app/aria/domain/Settings.kt` (add `lyrics` last)
- Create: `domain/src/main/kotlin/app/aria/domain/Lyrics.kt`, `LyricsSettings.kt`, `domain/src/testFixtures/kotlin/app/aria/domain/testing/LyricsFakes.kt`
- Test: `domain/src/test/kotlin/app/aria/domain/LyricsModelsTest.kt`

**Interfaces:**
- Consumes: `TrackId`, `NetworkMonitor`.
- Produces: the types below (exact), used verbatim by every later task.

**Acceptance Criteria:**
- `LyricsSettings()` defaults are exactly the stress-test defaults; `normalized()` removes unknown ids and duplicates, appends missing ids at the end of the order, and restricts enabled to known ids; `move` swaps within the order and is a no-op at the ends; `LyricsRequest.durationSeconds` rounds to the nearest second.
- `:domain` stays pure Kotlin.

- [ ] **Step 1: Failing test:**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsModelsTest {
    private val id = TrackId.youtube("dQw4w9WgXcQ")

    @Test fun defaultsMatchTheStressTest() {
        val s = LyricsSettings()
        assertEquals(setOf("youtube-music", "lrclib"), s.enabledProviders)
        assertEquals(listOf("youtube-music", "lrclib", "betterlyrics", "simpmusic", "youlyplus", "kugou"), s.providerOrder)
        assertEquals(listOf("youtube-music", "lrclib"), s.activeOrder())
        assertFalse(s.packDownloadOnMobileData)
        assertEquals("", s.translationLanguage)
    }

    @Test fun normalizedDropsUnknownAndDuplicatesAndAppendsMissing() {
        val s = LyricsSettings(
            enabledProviders = setOf("kugou", "nope", "lrclib"),
            providerOrder = listOf("kugou", "nope", "kugou", "lrclib"),
            translationLanguage = " EN ",
        ).normalized()
        assertEquals(setOf("kugou", "lrclib"), s.enabledProviders)
        assertEquals(listOf("kugou", "lrclib", "youtube-music", "betterlyrics", "simpmusic", "youlyplus"), s.providerOrder)
        assertEquals("en", s.translationLanguage)
        assertEquals("", LyricsSettings(translationLanguage = "english-US!").normalized().translationLanguage)
    }

    @Test fun moveSwapsAndStopsAtTheEnds() {
        val s = LyricsSettings()
        assertEquals(listOf("lrclib", "youtube-music"), s.move("lrclib", -1).providerOrder.take(2))
        assertEquals(s.providerOrder, s.move("youtube-music", -1).providerOrder)
        assertEquals(s.providerOrder, s.move("kugou", +1).providerOrder)
        assertEquals(s.providerOrder, s.move("unknown", +1).providerOrder)
    }

    @Test fun requestRoundsDurationToSeconds() {
        assertEquals(181L, LyricsRequest(id, "T", listOf("A", "B"), null, 180_600L).durationSeconds)
        assertEquals(180L, LyricsRequest(id, "T", listOf("A"), null, 180_499L).durationSeconds)
        assertEquals(null, LyricsRequest(id, "T", emptyList(), null, null).durationSeconds)
        assertEquals("A", LyricsRequest(id, "T", listOf("A", "B"), null, null).primaryArtist)
        assertEquals("", LyricsRequest(id, "T", emptyList(), null, null).primaryArtist)
    }

    @Test fun userLyricsAreRecognised() {
        val l = Lyrics(SyncKind.PLAIN, emptyList(), "", null, LyricsProviderIds.USER)
        assertTrue(l.isUser)
        assertFalse(l.copy(providerId = "lrclib").isUser)
    }

    @Test fun policyNumbersAreThePinnedOnes() {
        assertEquals(524_288, LyricsPolicy.MAX_BODY_BYTES)
        assertEquals(10_000, LyricsPolicy.MAX_WORDS_PER_TRACK)
        assertEquals(2_000, LyricsPolicy.MAX_LINE_CHARS)
        assertEquals(3_000L, LyricsPolicy.DURATION_TOLERANCE_MS)
        assertEquals(4_000L, LyricsPolicy.PROVIDER_TIMEOUT_MS)
        assertEquals(12_000L, LyricsPolicy.TOTAL_TIMEOUT_MS)
        assertEquals(3, LyricsPolicy.BREAKER_FAILURES)
        assertEquals(600_000L, LyricsPolicy.BREAKER_SKIP_MS)
        assertEquals(7L * 24 * 3_600_000, LyricsPolicy.NOT_FOUND_TTL_MS)
        assertEquals(90L * 24 * 3_600_000, LyricsPolicy.FOUND_TTL_MS)
        assertEquals(5_000, LyricsPolicy.CACHE_CAP)
    }

    @Test fun appSettingsCarryLyricsSettingsLast() {
        assertEquals(LyricsSettings(), AppSettings().lyrics)
        assertEquals(LyricsSettings(), AppSettings(onboardingDone = true).normalized().lyrics)
    }
}
```

- [ ] **Step 2:** Push; `:domain:test` fails (unresolved references). Expected: FAIL.
- [ ] **Step 3: Implement.** `Sources.kt`: delete the three-line `interface LyricsProvider { ... }`. `Settings.kt`: add `val lyrics: LyricsSettings = LyricsSettings(),` after `nowPlayingSkin` and in `normalized()` add `lyrics = lyrics.normalized(),`.

`domain/src/main/kotlin/app/aria/domain/Lyrics.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.InputStream

enum class SyncKind { PLAIN, LINE, WORD }

/** Why a provider could not answer. Logs and the local "Provider status" line carry only this and the provider id. */
enum class FailureKind { OFFLINE, TIMEOUT, HTTP, MALFORMED, TOO_LARGE, BLOCKED, UNKNOWN }

data class LyricWord(val startMs: Long, val endMs: Long, val text: String)

/** For [SyncKind.PLAIN] lyrics [startMs] is 0 and meaningless; for LINE and WORD it is the cue. [endMs] is null when the source gave none. */
data class LyricLine(val startMs: Long, val endMs: Long?, val text: String, val words: List<LyricWord> = emptyList())

/** One translated string per original line: `lines.size == Lyrics.lines.size`. */
data class Translation(val language: String, val lines: List<String>)

data class Lyrics(
    val syncKind: SyncKind,
    val lines: List<LyricLine>,
    /** All line texts joined with `\n`. */
    val plain: String,
    val translation: Translation?,
    val providerId: String,
    val matchedTitle: String? = null,
    val matchedArtist: String? = null,
    val matchedDurationMs: Long? = null,
    /** True when the provider's duration or the track's was unknown, so the +-3 s check could not run. */
    val unverifiedMatch: Boolean = false,
) {
    val isUser: Boolean get() = providerId == LyricsProviderIds.USER
}

data class LyricsRequest(
    val trackId: TrackId,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationMs: Long?,
) {
    val primaryArtist: String get() = artists.firstOrNull().orEmpty()
    val durationSeconds: Long? get() = durationMs?.let { (it + 500L) / 1_000L }
}

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    data class Failed(val reason: FailureKind) : LyricsResult
}

interface LyricsProvider {
    val id: String

    /** True when the provider matches by the track id itself (a YouTube video id), so no duration check applies. */
    val matchesByTrackId: Boolean get() = false

    /** Never throws except [kotlinx.coroutines.CancellationException]; failures are returned. */
    suspend fun fetch(request: LyricsRequest): LyricsResult
}

object LyricsProviderIds {
    const val YOUTUBE_MUSIC = "youtube-music"
    const val LRCLIB = "lrclib"
    const val BETTERLYRICS = "betterlyrics"
    const val SIMPMUSIC = "simpmusic"
    const val YOULYPLUS = "youlyplus"
    const val KUGOU = "kugou"
    /** The user's own lyrics: stored only on the device, never sent anywhere. */
    const val USER = "user"

    /** Default order: YouTube first (matched by video id), then the rest. */
    val DEFAULT_ORDER: List<String> = listOf(YOUTUBE_MUSIC, LRCLIB, BETTERLYRICS, SIMPMUSIC, YOULYPLUS, KUGOU)
    /** First-build defaults (ADR-0004): only these two are on until real fixtures exist for the others. */
    val DEFAULT_ENABLED: Set<String> = setOf(YOUTUBE_MUSIC, LRCLIB)
}

object LyricsPolicy {
    const val MAX_BODY_BYTES = 512 * 1024
    const val MAX_WORDS_PER_TRACK = 10_000
    const val MAX_LINES = 10_000
    const val MAX_LINE_CHARS = 2_000
    const val DURATION_TOLERANCE_MS = 3_000L
    const val PROVIDER_TIMEOUT_MS = 4_000L
    const val TOTAL_TIMEOUT_MS = 12_000L
    const val BREAKER_FAILURES = 3
    const val BREAKER_SKIP_MS = 600_000L
    const val NOT_FOUND_TTL_MS = 7L * 24 * 3_600_000
    const val FOUND_TTL_MS = 90L * 24 * 3_600_000
    const val CACHE_CAP = 5_000
    const val OFFSET_STEP_MS = 100L
    const val OFFSET_LIMIT_MS = 10_000L
    const val POSITION_THROTTLE_MS = 33L
}

sealed interface LyricsState {
    /** [providerId] is the provider being tried right now ("Searching..."), null while the cache is read. */
    data class Loading(val providerId: String? = null) : LyricsState
    data object NotFound : LyricsState
    /** Every enabled provider failed and none had lyrics. Not cached. [offline] picks the wording. */
    data class Unavailable(val offline: Boolean) : LyricsState
    data class Ready(val lyrics: Lyrics, val offsetMs: Long = 0L) : LyricsState
}

enum class CacheStatus { FOUND, NOT_FOUND, REJECTED_ONLY }

/** What the store keeps per track. [body] is plain text, LRC or enhanced LRC according to [syncKind] and is re-parsed on read. */
data class StoredLyrics(
    val status: CacheStatus,
    val providerId: String?,
    val syncKind: SyncKind,
    val body: String,
    val matchedTitle: String? = null,
    val matchedArtist: String? = null,
    val matchedDurationMs: Long? = null,
    val unverified: Boolean = false,
    val offsetMs: Long = 0L,
    val fetchedAtMs: Long,
    val accessedAtMs: Long = fetchedAtMs,
    val translationLanguage: String? = null,
    val translationText: String? = null,
    val rejectedProviders: Set<String> = emptySet(),
)

/** Persistence for lyrics (Room in `:data`). Implementations may throw on storage errors; callers treat that as a cache miss. */
interface LyricsStore {
    suspend fun cached(id: TrackId): StoredLyrics?
    suspend fun user(id: TrackId): StoredLyrics?
    /** Replaces the entry but keeps the track's rejected-provider set; offset and translation come from [entry]. */
    suspend fun putFound(id: TrackId, entry: StoredLyrics)
    suspend fun putNotFound(id: TrackId, nowMs: Long)
    suspend fun putUser(id: TrackId, entry: StoredLyrics)
    suspend fun removeUser(id: TrackId)
    suspend fun touch(id: TrackId, nowMs: Long)
    /** Applies to the user's lyrics when the track has them, otherwise to the cached entry. */
    suspend fun setOffset(id: TrackId, offsetMs: Long)
    /** Drops the cached body, remembers [providerId] as rejected (status REJECTED_ONLY). */
    suspend fun reject(id: TrackId, providerId: String, nowMs: Long)
    suspend fun setTranslation(id: TrackId, language: String, text: String)
    /** Clears the cache table (lyrics, offsets, translations, rejections). Never touches the user's lyrics. */
    suspend fun clearCache()
    /** Deletes expired rows, then the least recently accessed rows above [LyricsPolicy.CACHE_CAP]. */
    suspend fun prune(nowMs: Long)
}

sealed interface UserLyricsInput {
    data class Text(val text: String) : UserLyricsInput
    /** Read with a hard cap of [LyricsPolicy.MAX_BODY_BYTES]; the stream is closed by the importer. */
    data class Stream(val open: () -> InputStream) : UserLyricsInput
}

enum class UserLyricsResult { SAVED, EMPTY, TOO_LARGE, NOT_TEXT, INVALID }

data class ProviderHealth(val consecutiveFailures: Int, val skippedUntilMs: Long?)

interface LyricsRepository {
    /** Emits Loading, then (cache, user lyrics or providers in the user's order) one terminal state. Recovers after errors; cancellation propagates. */
    fun state(request: LyricsRequest): Flow<LyricsState>
    /** Bypasses the cache for one chosen provider; a Found result replaces the cache and is remembered. */
    fun refetch(request: LyricsRequest, providerId: String): Flow<LyricsState>
    /** "Wrong lyrics?": rejects the provider that served this track (remembered); call [state] again to try the next. */
    suspend fun rejectProvider(trackId: TrackId, providerId: String)
    suspend fun setOffset(trackId: TrackId, offsetMs: Long)
    suspend fun saveUserLyrics(trackId: TrackId, input: UserLyricsInput): UserLyricsResult
    suspend fun removeUserLyrics(trackId: TrackId)
    suspend fun clearCache()
    /** Local only: consecutive failures and breaker skips per provider id. */
    val providerHealth: StateFlow<Map<String, ProviderHealth>>
}

/** Registry kill switch, consulted before every fetch. The registry client does not exist yet (open release gate), so the app binds [None]. */
fun interface LyricsKillSwitch {
    fun isDisabled(providerId: String): Boolean
    companion object { val None = LyricsKillSwitch { false } }
}

/** The only logging seam of `:lyrics`: provider id and failure kind, never a URL, title or lyric text. */
fun interface LyricsLogger {
    fun failure(providerId: String, kind: FailureKind)
    companion object { val None = LyricsLogger { _, _ -> } }
}

data class RawLyricsText(val text: String, val timed: Boolean)

/** The YouTube Music lyrics fetch, implemented in `:innertube` (adapter) so `:lyrics` never imports it. [videoId] is a bare 11-character id. */
interface TrackLyricsSource {
    /** Null result means YouTube Music has no lyrics for it. Failures are returned, never thrown. */
    suspend fun lyricsFor(videoId: String): Result<RawLyricsText?>
}
```

`domain/src/main/kotlin/app/aria/domain/LyricsSettings.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.domain

data class LyricsSettings(
    val enabledProviders: Set<String> = LyricsProviderIds.DEFAULT_ENABLED,
    val providerOrder: List<String> = LyricsProviderIds.DEFAULT_ORDER,
    /** BCP-47 language subtag of the translation target; "" means the device language. */
    val translationLanguage: String = "",
    /** Language packs download on Wi-Fi only unless this is on (still only after the user confirms). */
    val packDownloadOnMobileData: Boolean = false,
) {
    fun normalized(): LyricsSettings {
        val known = LyricsProviderIds.DEFAULT_ORDER
        val order = (providerOrder.filter { it in known }.distinct() + known).distinct()
        val lang = translationLanguage.trim().lowercase().takeIf { LANG.matches(it) } ?: ""
        return copy(enabledProviders = enabledProviders.filter { it in known }.toSet(), providerOrder = order, translationLanguage = lang)
    }

    /** Enabled providers in the user's order. */
    fun activeOrder(): List<String> = providerOrder.filter { it in enabledProviders }

    /** Moves [id] by [delta] places (-1 up, +1 down); a no-op at the ends or for an unknown id. */
    fun move(id: String, delta: Int): LyricsSettings {
        val i = providerOrder.indexOf(id)
        val j = i + delta
        if (i < 0 || j !in providerOrder.indices) return this
        val m = providerOrder.toMutableList()
        m[i] = m[j].also { m[j] = m[i] }
        return copy(providerOrder = m)
    }

    private companion object { val LANG = Regex("^[a-z]{2,3}$") }
}

enum class TranslatorStatus { UNAVAILABLE, PACK_MISSING, READY }

sealed interface TranslateResult {
    data class Translated(val lines: List<String>) : TranslateResult
    /** Pack missing, offline, unsupported language or no translator in this build. Never an exception. */
    data object Unavailable : TranslateResult
}

/** On-device translation. The GMS flavor binds ML Kit; the FOSS flavor binds a no-op that reports [TranslatorStatus.UNAVAILABLE]. */
interface TextTranslator {
    /** False in builds without a translator (FOSS): the UI hides the pack controls. */
    val supported: Boolean
    suspend fun status(target: String): TranslatorStatus
    /** Called only after the user confirmed. Wi-Fi only unless [allowMobileData]. Returns true when the pack is ready afterwards. */
    suspend fun downloadPack(target: String, allowMobileData: Boolean): Boolean
    suspend fun translate(lines: List<String>, target: String): TranslateResult
}
```

`LyricsFakes.kt` (test fixtures): 

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.domain.testing

import app.aria.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

object LyricsSamples {
    val request = LyricsRequest(TrackId.youtube("dQw4w9WgXcQ"), "Sample Song", listOf("Sample Artist"), "Sample Album", 180_000L)
    fun lyrics(provider: String, text: String = "la la la", kind: SyncKind = SyncKind.PLAIN, durationMs: Long? = 180_000L, unverified: Boolean = false) =
        Lyrics(kind, listOf(LyricLine(0, null, text)), text, null, provider, "Sample Song", "Sample Artist", durationMs, unverified)
}

/** Scripted provider: answers from [results] in order (the last one repeats), counts calls, can suspend on [gate]. */
class FakeLyricsProvider(
    override val id: String,
    var results: List<LyricsResult> = listOf(LyricsResult.NotFound),
    override val matchesByTrackId: Boolean = false,
) : LyricsProvider {
    var calls = 0
    val requests = mutableListOf<LyricsRequest>()
    var gate: (suspend () -> Unit)? = null
    var throwable: Throwable? = null
    override suspend fun fetch(request: LyricsRequest): LyricsResult {
        calls++; requests += request
        gate?.invoke()
        throwable?.let { throw it }
        return results[minOf(calls - 1, results.lastIndex)]
    }
}

class FakeLyricsStore : LyricsStore {
    val cache = mutableMapOf<TrackId, StoredLyrics>()
    val users = mutableMapOf<TrackId, StoredLyrics>()
    var failReads = false
    var failWrites = false
    private fun r() { if (failReads) throw IllegalStateException("read") }
    private fun w() { if (failWrites) throw IllegalStateException("write") }
    override suspend fun cached(id: TrackId): StoredLyrics? { r(); return cache[id] }
    override suspend fun user(id: TrackId): StoredLyrics? { r(); return users[id] }
    override suspend fun putFound(id: TrackId, entry: StoredLyrics) { w(); cache[id] = entry.copy(rejectedProviders = cache[id]?.rejectedProviders.orEmpty() + entry.rejectedProviders) }
    override suspend fun putNotFound(id: TrackId, nowMs: Long) {
        w(); cache[id] = StoredLyrics(CacheStatus.NOT_FOUND, null, SyncKind.PLAIN, "", fetchedAtMs = nowMs, rejectedProviders = cache[id]?.rejectedProviders.orEmpty())
    }
    override suspend fun putUser(id: TrackId, entry: StoredLyrics) { w(); users[id] = entry }
    override suspend fun removeUser(id: TrackId) { w(); users.remove(id) }
    override suspend fun touch(id: TrackId, nowMs: Long) { w(); cache[id]?.let { cache[id] = it.copy(accessedAtMs = nowMs) } }
    override suspend fun setOffset(id: TrackId, offsetMs: Long) {
        w(); users[id]?.let { users[id] = it.copy(offsetMs = offsetMs); return }
        cache[id]?.let { cache[id] = it.copy(offsetMs = offsetMs) }
    }
    override suspend fun reject(id: TrackId, providerId: String, nowMs: Long) {
        w(); val old = cache[id]
        cache[id] = StoredLyrics(CacheStatus.REJECTED_ONLY, null, SyncKind.PLAIN, "", fetchedAtMs = nowMs, rejectedProviders = old?.rejectedProviders.orEmpty() + providerId)
    }
    override suspend fun setTranslation(id: TrackId, language: String, text: String) {
        w(); cache[id]?.let { cache[id] = it.copy(translationLanguage = language, translationText = text) }
    }
    override suspend fun clearCache() { w(); cache.clear() }
    override suspend fun prune(nowMs: Long) { w() }
}

class FakeLyricsRepository : LyricsRepository {
    val states = MutableSharedFlow<LyricsState>(replay = 1)
    var stateResult: Flow<LyricsState> = flowOf(LyricsState.NotFound)
    val requests = mutableListOf<LyricsRequest>()
    val refetches = mutableListOf<Pair<LyricsRequest, String>>()
    val rejected = mutableListOf<Pair<TrackId, String>>()
    val offsets = mutableListOf<Pair<TrackId, Long>>()
    val saved = mutableListOf<Pair<TrackId, UserLyricsInput>>()
    val removed = mutableListOf<TrackId>()
    var saveResult = UserLyricsResult.SAVED
    var clears = 0
    override fun state(request: LyricsRequest): Flow<LyricsState> { requests += request; return stateResult }
    override fun refetch(request: LyricsRequest, providerId: String): Flow<LyricsState> { refetches += request to providerId; return stateResult }
    override suspend fun rejectProvider(trackId: TrackId, providerId: String) { rejected += trackId to providerId }
    override suspend fun setOffset(trackId: TrackId, offsetMs: Long) { offsets += trackId to offsetMs }
    override suspend fun saveUserLyrics(trackId: TrackId, input: UserLyricsInput): UserLyricsResult { saved += trackId to input; return saveResult }
    override suspend fun removeUserLyrics(trackId: TrackId) { removed += trackId }
    override suspend fun clearCache() { clears++ }
    override val providerHealth: StateFlow<Map<String, ProviderHealth>> = MutableStateFlow(emptyMap())
}

class FakeTextTranslator(
    override val supported: Boolean = true,
    var status: TranslatorStatus = TranslatorStatus.READY,
    var result: TranslateResult = TranslateResult.Unavailable,
) : TextTranslator {
    val downloads = mutableListOf<Pair<String, Boolean>>()
    val translations = mutableListOf<Pair<List<String>, String>>()
    var downloadSucceeds = true
    override suspend fun status(target: String) = status
    override suspend fun downloadPack(target: String, allowMobileData: Boolean): Boolean {
        downloads += target to allowMobileData
        if (downloadSucceeds) status = TranslatorStatus.READY
        return downloadSucceeds
    }
    override suspend fun translate(lines: List<String>, target: String): TranslateResult { translations += lines to target; return result }
}
```
- [ ] **Step 4:** Push; `:domain:test` green, `build` green (other modules compile because nothing else used the old `LyricsProvider`; if CI shows a use, replace it with the new type). Expected: PASS.
- [ ] **Step 5: Commit** `feat(domain): lyrics contracts, settings type and fakes`.

---
