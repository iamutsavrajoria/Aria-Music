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
### Task 2: Guard scripts, provider records and the disclosure text (before any provider code)

Slice 1. The guards come first so every later task is checked by them. The five provider records, the data-flow rows and the PRIVACY text are written now, **before** any code can send a request, as `docs/providers/youtube-music.md` already demands ("any third-party endpoint needs its own record, a row in data-flow.md and a PRIVACY.md entry before code that calls it is added").

**Files:**
- Create: `scripts/check-lyrics-imports.sh`, `scripts/test_check_lyrics_imports.py`, `scripts/check-provider-records.py`, `scripts/test_check_provider_records.py`, `scripts/check-lyrics-fixtures.py`, `scripts/test_check_lyrics_fixtures.py`, `scripts/check-foss-no-mlkit.sh`, `scripts/check_foss_no_mlkit.py`, `scripts/test_check_foss_no_mlkit.py`, `docs/providers/{lrclib,betterlyrics,simpmusic,youlyplus,kugou}.md`, `lyrics/src/test/resources/fixtures/CAPTURE.md` (placeholder text, completed in Task 8)
- Modify: `scripts/check-screen-imports.sh`, `scripts/test_check_screen_imports.py`, `.github/workflows/ci.yml` (Static checks list only), `docs/data-flow.md`, `PRIVACY.md`

**Interfaces:**
- Produces: five CI guards (all run inside `verify`'s "Static checks"), importable Python functions `check(root: pathlib.Path) -> list[str]` in each `.py` script so the tests call them without a subprocess.

**Acceptance Criteria:**
- `check-lyrics-imports.sh`: fails when any file under `lyrics/src` mentions `app.aria.data|innertube|playback|music|designsystem`, when `lyrics/src/main` uses a logging API (`Timber.`, `Log.`, `println(`, `System.out/err`, `printStackTrace(`, `java.util.logging`, `HttpLoggingInterceptor`), or when `lyrics/build.gradle.kts` depends on `:data`, `:innertube`, `:playback`, `:app` or `:designsystem`.
- `check-screen-imports.sh` also fails when anything outside `app/.../music/di/` mentions `app.aria.lyrics`.
- `check-provider-records.py`: for every id in `LyricsProviderIds` (except `user`): record file exists with all nine fields; `- Default:` starts with `on` exactly for `DEFAULT_ENABLED`; any provider not in `{youtube-music, lrclib}` that is ON fails; a record without the word `UNVERIFIED` fails unless the fixtures manifest lists that provider as captured (`youtube-music` is exempt: its parsers are covered by the `:innertube` fixtures); the `# Provider:` name appears in a `docs/data-flow.md` table row and in `PRIVACY.md`; every `HOST = "..."` in `ProviderEndpoints.kt` (when that file exists) appears backticked in some record.
- `check-lyrics-fixtures.py`: file names match `<provider id>.<case>.(unverified|captured).(json|txt|lrc|ttml)`; <= 4,096 bytes; no line > 300 characters; `unverified` files contain the token `UNVERIFIED`; `captured` files contain `REDACTED`, need a `manifest.json` `providers.<id>` date <= 60 days old.
- `check-foss-no-mlkit.sh [root] [deps-file]`: fails on an `mlkit|play-services|com.google.android.gms` line in `app/build.gradle.kts` that is not a `gmsImplementation(` line or comment, on any file under `domain|data|lyrics|innertube|core|playback` build files or sources mentioning `mlkit`, on `com.google.mlkit` in `app/src` outside `gms`, `testGms`, `androidTestGms`, on a match in the optional dependency report, and on `com/google/mlkit` inside any `classes*.dex` of an APK under `app/build/outputs/apk/foss/`.
- The provider records state data sent exactly as the spec: title, primary artist, album if any, duration rounded to seconds; only to enabled providers; only when the lyrics view is opened.

- [ ] **Step 1: Failing tests.** `scripts/test_check_lyrics_imports.py`:

```python
# SPDX-License-Identifier: GPL-3.0-only
import pathlib, subprocess

ROOT = pathlib.Path(__file__).resolve().parent.parent
SCRIPT = ROOT / "scripts" / "check-lyrics-imports.sh"


def put(root, rel, text):
    p = root / rel
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(text)


def run(root):
    p = subprocess.run(["bash", str(SCRIPT), str(root)], capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


def test_clean_module_passes(tmp_path):
    put(tmp_path, "lyrics/src/main/kotlin/a/B.kt", "import app.aria.domain.Lyrics\nimport okhttp3.OkHttpClient\n")
    put(tmp_path, "lyrics/build.gradle.kts", 'dependencies { api(project(":domain")) }\n')
    code, out = run(tmp_path)
    assert code == 0, out


def test_forbidden_module_imports_fail(tmp_path):
    for imp in ["app.aria.data.AriaDatabase", "app.aria.innertube.YouTube", "app.aria.playback.X", "app.aria.music.Y", "app.aria.designsystem.Z"]:
        put(tmp_path, "lyrics/src/test/kotlin/a/T.kt", f"import {imp}\n")
        code, out = run(tmp_path)
        assert code == 1 and "T.kt" in out, (imp, out)


def test_logging_in_main_fails_but_tests_may_print(tmp_path):
    for call in ["Timber.d(x)", "Log.d(t, x)", "println(x)", "System.out.println(x)", "e.printStackTrace()", "import java.util.logging.Logger"]:
        put(tmp_path, "lyrics/src/main/kotlin/a/B.kt", f"fun f() {{ {call} }}\n")
        code, out = run(tmp_path)
        assert code == 1 and "B.kt" in out, (call, out)
    (tmp_path / "lyrics/src/main/kotlin/a/B.kt").unlink()
    put(tmp_path, "lyrics/src/test/kotlin/a/T.kt", "fun f() { println(1) }\n")
    code, out = run(tmp_path)
    assert code == 0, out


def test_build_file_may_not_depend_on_other_modules(tmp_path):
    for dep in ["data", "innertube", "playback", "app", "designsystem"]:
        put(tmp_path, "lyrics/build.gradle.kts", f'dependencies {{ implementation(project(":{dep}")) }}\n')
        code, out = run(tmp_path)
        assert code == 1 and "build.gradle.kts" in out, (dep, out)
    put(tmp_path, "lyrics/build.gradle.kts", 'dependencies { api(project(":domain")); implementation(project(":core")) }\n')
    code, out = run(tmp_path)
    assert code == 0, out


def test_missing_module_is_fine(tmp_path):
    code, out = run(tmp_path)
    assert code == 0, out
```

Add to `scripts/test_check_screen_imports.py`:

```python
def test_screens_may_not_import_lyrics_but_di_may(tmp_path):
    put(tmp_path, f"{BASE}/ui/lyrics/LyricsViewModel.kt", "import app.aria.lyrics.DefaultLyricsRepository\n")
    code, out = run(tmp_path)
    assert code == 1 and "LyricsViewModel.kt" in out, out
    (tmp_path / BASE / "ui/lyrics/LyricsViewModel.kt").unlink()
    put(tmp_path, f"{BASE}/di/LyricsModule.kt", "import app.aria.lyrics.DefaultLyricsRepository\n")
    code, out = run(tmp_path)
    assert code == 0, out
```

`scripts/test_check_provider_records.py` builds a minimal repo in `tmp_path`:

```python
# SPDX-License-Identifier: GPL-3.0-only
import importlib.util, json, pathlib

SPEC = importlib.util.spec_from_file_location("cpr", pathlib.Path(__file__).resolve().parent / "check-provider-records.py")
cpr = importlib.util.module_from_spec(SPEC); SPEC.loader.exec_module(cpr)

DOMAIN = '''package app.aria.domain
object LyricsProviderIds {
    const val YOUTUBE_MUSIC = "youtube-music"
    const val LRCLIB = "lrclib"
    const val KUGOU = "kugou"
    const val USER = "user"
    val DEFAULT_ORDER: List<String> = listOf(YOUTUBE_MUSIC, LRCLIB, KUGOU)
    val DEFAULT_ENABLED: Set<String> = setOf(YOUTUBE_MUSIC, LRCLIB)
}
'''
FIELDS = ["Tier", "Endpoint", "Owner", "Default", "Kill switch", "Fallback", "Data sent", "When", "Opt-in"]


def record(name, default, extra=""):
    lines = [f"# Provider: {name}"] + [f"- {f}: {default if f == 'Default' else 'x'}" for f in FIELDS] + [extra]
    return "\n".join(lines) + "\n"


def repo(tmp, kugou_default="off (UNVERIFIED)", lrclib_extra="UNVERIFIED", with_flow=True, manifest=None, endpoints=None):
    def put(rel, text):
        p = tmp / rel; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)
    put("domain/src/main/kotlin/app/aria/domain/Lyrics.kt", DOMAIN)
    put("docs/providers/youtube-music.md", record("YouTube Music", "on (core)"))
    put("docs/providers/lrclib.md", record("LRCLIB", "on", lrclib_extra))
    put("docs/providers/kugou.md", record("KuGou", kugou_default, "UNVERIFIED"))
    flow = "| YouTube Music | a | b | c |\n| LRCLIB | a | b | c |\n| KuGou | a | b | c |\n" if with_flow else "| LRCLIB | a |\n"
    put("docs/data-flow.md", flow)
    put("PRIVACY.md", "YouTube Music LRCLIB KuGou\n")
    if manifest is not None: put("lyrics/src/test/resources/fixtures/manifest.json", json.dumps(manifest))
    if endpoints is not None: put("lyrics/src/main/kotlin/app/aria/lyrics/http/ProviderEndpoints.kt", endpoints)
    return tmp


def test_complete_repo_passes(tmp_path): assert cpr.check(repo(tmp_path)) == []
def test_missing_record_fails(tmp_path):
    repo(tmp_path); (tmp_path / "docs/providers/kugou.md").unlink()
    assert any("kugou" in e and "record" in e for e in cpr.check(tmp_path))
def test_missing_field_fails(tmp_path):
    repo(tmp_path); p = tmp_path / "docs/providers/lrclib.md"; p.write_text(p.read_text().replace("- Owner: x\n", ""))
    assert any("Owner" in e for e in cpr.check(tmp_path))
def test_default_must_match_the_domain(tmp_path):
    assert any("kugou" in e and "Default" in e for e in cpr.check(repo(tmp_path, kugou_default="on")))
def test_unverified_word_required_until_captured(tmp_path):
    assert any("UNVERIFIED" in e for e in cpr.check(repo(tmp_path, lrclib_extra="")))
    assert cpr.check(repo(tmp_path, lrclib_extra="", manifest={"capturedAt": "2026-12-20", "providers": {"lrclib": "2026-12-20"}})) == []
def test_data_flow_row_required(tmp_path):
    assert any("data-flow" in e for e in cpr.check(repo(tmp_path, with_flow=False)))
def test_hosts_in_endpoints_must_be_recorded(tmp_path):
    ok = 'internal object E { const val HOST = "lrclib.net" }\n'
    repo(tmp_path, endpoints=ok); p = tmp_path / "docs/providers/lrclib.md"; p.write_text(p.read_text() + "`lrclib.net`\n")
    assert cpr.check(tmp_path) == []
    (tmp_path / "lyrics/src/main/kotlin/app/aria/lyrics/http/ProviderEndpoints.kt").write_text(ok + 'internal object F { const val HOST = "evil.example" }\n')
    assert any("evil.example" in e for e in cpr.check(tmp_path))
def test_unknown_id_needs_a_mapping(tmp_path):
    repo(tmp_path); p = tmp_path / "domain/src/main/kotlin/app/aria/domain/Lyrics.kt"
    p.write_text(p.read_text().replace('const val USER', 'const val NEW = "newone"\n    const val USER'))
    assert any("newone" in e for e in cpr.check(tmp_path))
```

`scripts/test_check_lyrics_fixtures.py`:

```python
# SPDX-License-Identifier: GPL-3.0-only
import importlib.util, json, pathlib, datetime

SPEC = importlib.util.spec_from_file_location("clf", pathlib.Path(__file__).resolve().parent / "check-lyrics-fixtures.py")
clf = importlib.util.module_from_spec(SPEC); SPEC.loader.exec_module(clf)
D = "lyrics/src/test/resources/fixtures"
TODAY = datetime.date(2026, 12, 20)


def put(tmp, name, text):
    p = tmp / D / name; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)


def test_empty_or_missing_dir_passes(tmp_path): assert clf.check(tmp_path, TODAY) == []
def test_unverified_sample_passes(tmp_path):
    put(tmp_path, "lrclib.synced.unverified.json", '{"_status": "UNVERIFIED synthetic", "x": 1}')
    assert clf.check(tmp_path, TODAY) == []
def test_bad_names_fail(tmp_path):
    put(tmp_path, "lrclib.json", "UNVERIFIED"); put(tmp_path, "nobody.a.unverified.json", "UNVERIFIED")
    errs = clf.check(tmp_path, TODAY)
    assert any("lrclib.json" in e for e in errs) and any("nobody" in e for e in errs)
def test_unverified_token_required(tmp_path):
    put(tmp_path, "lrclib.a.unverified.json", "{}"); assert any("UNVERIFIED" in e for e in clf.check(tmp_path, TODAY))
def test_size_and_line_caps(tmp_path):
    put(tmp_path, "lrclib.big.unverified.txt", "UNVERIFIED\n" + "a" * 5000)
    errs = clf.check(tmp_path, TODAY)
    assert any("4096" in e for e in errs) and any("300" in e for e in errs)
def test_captured_needs_marker_and_fresh_manifest(tmp_path):
    put(tmp_path, "lrclib.a.captured.json", '{"_status": "REDACTED capture"}')
    assert any("manifest" in e for e in clf.check(tmp_path, TODAY))
    put(tmp_path, "manifest.json", json.dumps({"providers": {"lrclib": "2026-12-01"}}))
    assert clf.check(tmp_path, TODAY) == []
    put(tmp_path, "manifest.json", json.dumps({"providers": {"lrclib": "2026-01-01"}}))
    assert any("older than 60 days" in e for e in clf.check(tmp_path, TODAY))
    put(tmp_path, "manifest.json", json.dumps({"providers": {"lrclib": "2026-12-01"}}))
    put(tmp_path, "lrclib.a.captured.json", "{}")
    assert any("REDACTED" in e for e in clf.check(tmp_path, TODAY))
```

`scripts/test_check_foss_no_mlkit.py`:

```python
# SPDX-License-Identifier: GPL-3.0-only
import importlib.util, pathlib, zipfile

SPEC = importlib.util.spec_from_file_location("cfm", pathlib.Path(__file__).resolve().parent / "check_foss_no_mlkit.py")
cfm = importlib.util.module_from_spec(SPEC); SPEC.loader.exec_module(cfm)


def put(tmp, rel, text):
    p = tmp / rel; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)


def test_clean_tree_passes(tmp_path):
    put(tmp_path, "app/build.gradle.kts", 'dependencies { implementation(libs.hilt)\n    gmsImplementation(libs.mlkit.translate)\n    // mlkit note\n}\n')
    put(tmp_path, "app/src/gms/kotlin/a/M.kt", "import com.google.mlkit.nl.translate.Translation\n")
    assert cfm.check(tmp_path) == []

def test_mlkit_in_a_shared_dependency_line_fails(tmp_path):
    put(tmp_path, "app/build.gradle.kts", "dependencies { implementation(libs.mlkit.translate) }\n")
    assert any("app/build.gradle.kts" in e for e in cfm.check(tmp_path))

def test_mlkit_import_outside_gms_fails(tmp_path):
    put(tmp_path, "app/src/main/kotlin/a/M.kt", "import com.google.mlkit.nl.translate.Translation\n")
    put(tmp_path, "app/src/foss/kotlin/a/N.kt", "import com.google.mlkit.nl.translate.Translation\n")
    errs = cfm.check(tmp_path)
    assert any("M.kt" in e for e in errs) and any("N.kt" in e for e in errs)

def test_other_modules_may_not_mention_mlkit(tmp_path):
    put(tmp_path, "lyrics/build.gradle.kts", "implementation(libs.mlkit.translate)\n")
    assert any("lyrics" in e for e in cfm.check(tmp_path))

def test_dependency_report_and_apk_dex(tmp_path):
    deps = tmp_path / "deps.txt"; deps.write_text("+--- com.google.mlkit:translate:17.0.3\n")
    assert any("deps.txt" in e or "dependency" in e for e in cfm.check(tmp_path, deps))
    deps.write_text("+--- androidx.core:core:1.0\n")
    assert cfm.check(tmp_path, deps) == []
    apk = tmp_path / "app/build/outputs/apk/foss/debug/app-foss-debug.apk"; apk.parent.mkdir(parents=True)
    with zipfile.ZipFile(apk, "w") as z: z.writestr("classes.dex", b"xx Lcom/google/mlkit/nl/Foo; xx")
    assert any("apk" in e for e in cfm.check(tmp_path))
    with zipfile.ZipFile(apk, "w") as z: z.writestr("classes.dex", b"xx Lapp/aria/Foo; xx")
    assert cfm.check(tmp_path) == []
```

- [ ] **Step 2:** Push; `pytest scripts` fails (scripts missing). Expected: FAIL.
- [ ] **Step 3: Implement.** `scripts/check-lyrics-imports.sh`:

```bash
#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# :lyrics depends on :domain (and :core) only, and never logs: its one logging seam is LyricsLogger (provider id and failure kind).
# Self-tested by scripts/test_check_lyrics_imports.py.
set -uo pipefail
root="${1:-.}"
mod="$root/lyrics"
[ -d "$mod" ] || exit 0
fail=0
while IFS= read -r line; do
  echo "FAIL: :lyrics may import only :domain and :core: ${line#"$root"/}"; fail=1
done < <(grep -rnE '\bapp\.aria\.(data|innertube|playback|music|designsystem)\b' "$mod/src" --include=*.kt 2>/dev/null)
if [ -d "$mod/src/main" ]; then
  while IFS= read -r line; do
    echo "FAIL: :lyrics must not log (use LyricsLogger: provider id and failure kind only): ${line#"$root"/}"; fail=1
  done < <(grep -rnE '\b(Timber|Log)\.[a-z]+\(|\bandroid\.util\.Log\b|\bprintln\(|System\.(out|err)\b|printStackTrace\(|java\.util\.logging|HttpLoggingInterceptor' "$mod/src/main" --include=*.kt 2>/dev/null)
fi
if [ -f "$mod/build.gradle.kts" ]; then
  while IFS= read -r line; do
    echo "FAIL: :lyrics build file depends on a forbidden module: ${line#"$root"/}"; fail=1
  done < <(grep -nE 'project\(":(data|innertube|playback|app|designsystem)"\)' "$mod/build.gradle.kts" | sed "s#^#$mod/build.gradle.kts:#")
fi
exit $fail
```

In `scripts/check-screen-imports.sh` change the first grep pattern to `'\bapp\.aria\.(data|innertube|lyrics)\b'`, the message to `only the di package may import :data, :innertube or :lyrics`, and the header comment accordingly.

`scripts/check-provider-records.py`:

```python
#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Every lyrics provider id in :domain needs a complete record in docs/providers, a data-flow row and a PRIVACY.md mention (spec 6, ADR-0004)."""
import datetime, json, pathlib, re, sys

RECORD_FILES = {"youtube-music": "youtube-music.md", "lrclib": "lrclib.md", "betterlyrics": "betterlyrics.md",
                "simpmusic": "simpmusic.md", "youlyplus": "youlyplus.md", "kugou": "kugou.md"}
REQUIRED = ["Tier", "Endpoint", "Owner", "Default", "Kill switch", "Fallback", "Data sent", "When", "Opt-in"]
ON_WITHOUT_CAPTURE = {"youtube-music", "lrclib"}  # ADR-0004: the only providers that may be ON before a maintainer capture
DOMAIN = "domain/src/main/kotlin/app/aria/domain/Lyrics.kt"
ENDPOINTS = "lyrics/src/main/kotlin/app/aria/lyrics/http/ProviderEndpoints.kt"
MANIFEST = "lyrics/src/test/resources/fixtures/manifest.json"


def provider_ids(text: str):
    block = re.search(r"object LyricsProviderIds \{(.*?)\n\}", text, re.S)
    if not block:
        raise ValueError("object LyricsProviderIds not found in " + DOMAIN)
    consts = dict(re.findall(r'const val ([A-Z_]+) = "([a-z-]+)"', block.group(1)))
    consts.pop("USER", None)
    enabled = re.search(r"DEFAULT_ENABLED[^=]*=\s*setOf\(([^)]*)\)", block.group(1))
    names = [n.strip() for n in enabled.group(1).split(",") if n.strip()] if enabled else []
    return sorted(consts.values()), {consts[n] for n in names if n in consts}


def check(root: pathlib.Path) -> list:
    errors = []
    ids, enabled = provider_ids((root / DOMAIN).read_text())
    manifest = root / MANIFEST
    captured = set(json.loads(manifest.read_text()).get("providers", {})) if manifest.exists() else set()
    flow = (root / "docs/data-flow.md").read_text()
    privacy = (root / "PRIVACY.md").read_text()
    all_records = ""
    for pid in ids:
        fname = RECORD_FILES.get(pid)
        if fname is None:
            errors.append(f"{pid}: no record file mapping; add it to RECORD_FILES and write docs/providers/<name>.md")
            continue
        path = root / "docs/providers" / fname
        if not path.exists():
            errors.append(f"{pid}: no provider record at docs/providers/{fname}")
            continue
        text = path.read_text()
        all_records += text
        for field in REQUIRED:
            if not re.search(rf"^- {re.escape(field)}\b[^:\n]*:", text, re.M):
                errors.append(f"{pid}: record lacks the '{field}' field")
        default = re.search(r"^- Default:\s*(\w+)", text, re.M)
        want = "on" if pid in enabled else "off"
        if not default or default.group(1).lower() != want:
            errors.append(f"{pid}: 'Default' must start with '{want}' to match LyricsProviderIds.DEFAULT_ENABLED")
        if pid in enabled and pid not in ON_WITHOUT_CAPTURE:
            errors.append(f"{pid}: may not be ON by default without a verified capture (ADR-0004)")
        if pid != "youtube-music" and pid not in captured and "UNVERIFIED" not in text:
            errors.append(f"{pid}: record must say UNVERIFIED until the fixtures manifest lists a capture")
        name = re.search(r"^# Provider:\s*(.+)$", text, re.M)
        if not name:
            errors.append(f"{pid}: record lacks the '# Provider: <name>' heading")
        else:
            n = name.group(1).strip()
            if not any(l.startswith("|") and n in l for l in flow.splitlines()):
                errors.append(f"{pid}: no row for '{n}' in docs/data-flow.md")
            if n not in privacy:
                errors.append(f"{pid}: '{n}' is not mentioned in PRIVACY.md")
    endpoints = root / ENDPOINTS
    if endpoints.exists():
        for host in sorted(set(re.findall(r'HOST\s*=\s*"([^"]+)"', endpoints.read_text()))):
            if f"`{host}`" not in all_records:
                errors.append(f"host {host} in ProviderEndpoints.kt is in no provider record (write it backticked in the Endpoint field)")
    return errors


if __name__ == "__main__":
    errs = check(pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "."))
    for e in errs:
        print("provider-records:", e, file=sys.stderr)
    sys.exit(1 if errs else 0)
```

(`datetime` import is unused in this file; remove it when typing.) `scripts/check-lyrics-fixtures.py`:

```python
#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Lyrics fixtures are short, synthetic or redacted, named by provider, and honestly labelled (spec stress-test 3: no real lyrics in the repo)."""
import datetime, json, pathlib, re, sys

D = "lyrics/src/test/resources/fixtures"
NAME = re.compile(r"^([a-z-]+)\.[a-z0-9_-]+\.(unverified|captured)\.(json|txt|lrc|ttml)$")
IDS = {"youtube-music", "lrclib", "betterlyrics", "simpmusic", "youlyplus", "kugou"}
MAX_BYTES, MAX_LINE, MAX_AGE_DAYS = 4096, 300, 60


def check(root: pathlib.Path, today: datetime.date) -> list:
    d = root / D
    if not d.is_dir():
        return []
    errors = []
    manifest = {}
    if (d / "manifest.json").exists():
        manifest = json.loads((d / "manifest.json").read_text()).get("providers", {})
    for f in sorted(d.iterdir()):
        if f.name in ("manifest.json", "CAPTURE.md"):
            continue
        m = NAME.match(f.name)
        if not m or m.group(1) not in IDS:
            errors.append(f"{f.name}: name must be <provider id>.<case>.(unverified|captured).(json|txt|lrc|ttml)")
            continue
        data = f.read_bytes()
        text = data.decode("utf-8", "replace")
        if len(data) > MAX_BYTES:
            errors.append(f"{f.name}: {len(data)} bytes, over {MAX_BYTES} (fixtures are short; no real lyrics in the repo)")
        if any(len(l) > MAX_LINE for l in text.splitlines()):
            errors.append(f"{f.name}: a line is longer than {MAX_LINE} characters")
        if m.group(2) == "unverified" and "UNVERIFIED" not in text:
            errors.append(f"{f.name}: an unverified sample must contain the token UNVERIFIED")
        if m.group(2) == "captured":
            if "REDACTED" not in text:
                errors.append(f"{f.name}: a captured fixture must be redacted and contain the token REDACTED")
            when = manifest.get(m.group(1))
            if not when:
                errors.append(f"{f.name}: no manifest.json entry for provider {m.group(1)}")
            elif (today - datetime.date.fromisoformat(when)).days > MAX_AGE_DAYS:
                errors.append(f"{f.name}: capture older than {MAX_AGE_DAYS} days; rerun scripts/capture-lyrics-fixtures")
    return errors


if __name__ == "__main__":
    errs = check(pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "."), datetime.date.today())
    for e in errs:
        print("lyrics-fixtures:", e, file=sys.stderr)
    sys.exit(1 if errs else 0)
```

`scripts/check_foss_no_mlkit.py`:

```python
#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""The FOSS flavor contains no ML Kit and no Google Play services (stress-test 8). Static scan, optional dependency report, optional APK dex scan."""
import pathlib, re, sys, zipfile

PATTERN = re.compile(r"mlkit|play-services|com\.google\.android\.gms|firebase", re.I)
OTHER_MODULES = ["domain", "data", "lyrics", "innertube", "core", "playback"]
GMS_DIRS = {"gms", "testGms", "androidTestGms"}


def check(root: pathlib.Path, deps_file=None) -> list:
    errors = []
    gradle = root / "app/build.gradle.kts"
    if gradle.exists():
        for n, line in enumerate(gradle.read_text().splitlines(), 1):
            s = line.strip()
            if PATTERN.search(s) and not s.startswith("//") and not s.startswith("gmsImplementation("):
                errors.append(f"app/build.gradle.kts:{n}: ML Kit and Play services belong on a gmsImplementation( line only")
    for m in OTHER_MODULES:
        base = root / m
        if not base.is_dir():
            continue
        for f in list(base.glob("build.gradle.kts")) + [p for p in base.rglob("*.kt") if "/build/" not in str(p)]:
            if re.search(r"mlkit", f.read_text(errors="replace"), re.I):
                errors.append(f"{f.relative_to(root)}: ML Kit may only appear in app/src/gms")
    src = root / "app/src"
    if src.is_dir():
        for sub in sorted(p for p in src.iterdir() if p.is_dir() and p.name not in GMS_DIRS):
            for f in sub.rglob("*.kt"):
                if "com.google.mlkit" in f.read_text(errors="replace"):
                    errors.append(f"{f.relative_to(root)}: com.google.mlkit outside the gms source sets")
    if deps_file and pathlib.Path(deps_file).exists():
        for line in pathlib.Path(deps_file).read_text(errors="replace").splitlines():
            if PATTERN.search(line):
                errors.append(f"FOSS dependency report ({pathlib.Path(deps_file).name}) lists: {line.strip()[:120]}")
    for apk in sorted((root / "app/build/outputs/apk/foss").rglob("*.apk")) if (root / "app/build/outputs/apk/foss").is_dir() else []:
        with zipfile.ZipFile(apk) as z:
            for name in z.namelist():
                if re.fullmatch(r"classes\d*\.dex", name) and b"com/google/mlkit" in z.read(name):
                    errors.append(f"{apk.name}: {name} contains com/google/mlkit (apk)")
    return errors


if __name__ == "__main__":
    errs = check(pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else "."), sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] else None)
    for e in errs:
        print("foss-no-mlkit:", e, file=sys.stderr)
    sys.exit(1 if errs else 0)
```

`scripts/check-foss-no-mlkit.sh` (`exec python3 "$(dirname "$0")/check_foss_no_mlkit.py" "${1:-.}" "${2:-}"`) and the matching one-line shims are only needed for this script; the two hyphenated `.py` scripts are invoked directly (`python3 scripts/check-provider-records.py .`). `chmod +x` the new `.sh` files.

`ci.yml` "Static checks": after `scripts/check-manifest-surface.sh` add `scripts/check-lyrics-imports.sh`, `python3 scripts/check-provider-records.py .`, `python3 scripts/check-lyrics-fixtures.py .`, `scripts/check-foss-no-mlkit.sh`. After the step "Build both flavors" add:

```yaml
      - name: FOSS flavor contains no ML Kit
        run: |
          ./gradlew :app:dependencies --configuration fossReleaseRuntimeClasspath --console=plain > foss-deps.txt
          scripts/check-foss-no-mlkit.sh . foss-deps.txt
```

Records. `docs/providers/lrclib.md` (the other four follow the same nine-field layout; text below is exact):

```markdown
<!-- SPDX-License-Identifier: GPL-3.0-only -->
# Provider: LRCLIB

- Tier: 1 (public community API with documentation by its maintainers; the documentation is not in this repository and was not read in the sandbox)
- Endpoint: `lrclib.net`, a GET with title, artist, album and duration as query parameters. **UNVERIFIED**: the path, parameter names and response fields in `ProviderEndpoints.kt` were written from memory and are confirmed or corrected by `scripts/capture-lyrics-fixtures` (maintainer-run).
- Owner: the LRCLIB project (no relationship with Aria)
- Default: on (ADR-0004 allows it on before a capture because the API is public and documented; the parser sample is still UNVERIFIED)
- Kill switch: registry key `killSwitches.lyrics.lrclib` (data only). Status: the app fetches no registry yet, so the switch is not operable today (open release gate).
- Fallback: the next enabled provider; when none has lyrics the page says no lyrics were found
- Data sent: the track title, the primary artist, the album name if known and the duration rounded to seconds, plus the device IP address that any request reveals. No cookies, no account, no identifier of Aria.
- When: only when the lyrics view of a track is opened and neither the cache nor the user's own lyrics answer; one provider at a time in the order set in Settings; never in the background
- Opt-in: a switch in Settings, Lyrics (on by default for this provider); disclosed in [PRIVACY.md](../../PRIVACY.md)
```

`kugou.md`: Tier 2 (an unofficial use of a commercial service's endpoints), Endpoint `lyrics.kugou.com` and `mobileservice.kugou.com` (UNVERIFIED, from memory), Owner KuGou (Tencent Music Entertainment Group; no relationship), Default: off (Tier 2, ADR-0004), Fallback, Data sent, When, Opt-in "off until the user switches it on; Settings names it as a Tier 2 provider". `betterlyrics.md`: Tier 1 per the foundation policy but ships off, endpoint `lyrics-api.boidu.dev` (UNVERIFIED), owner "an individual maintainer of the BetterLyrics project (ownership to be recorded at vetting)". `simpmusic.md`: `api-lyrics.simpmusic.org` (UNVERIFIED), owner the SimpMusic project (to be recorded at vetting). `youlyplus.md`: Tier 2, `lyricsplus.prjktla.workers.dev` (UNVERIFIED), owner unknown "to be recorded at vetting; if no public, intended-for-use API is found the provider does not ship (spec section 11)". All four say `Default: off`.

`docs/data-flow.md`: five rows appended to the table in the same shape as the existing ones (columns Provider, Data, When, Opt-in), for example `| LRCLIB (lyrics) | Track title, primary artist, album if known and duration in whole seconds, plus the device IP address | Only when the lyrics view of a track is opened and the on-device cache has no answer; one provider at a time in the user's order; never in the background | On by default; switch in Settings |` and for each of the other four `| KuGou (lyrics) | ... | ... | Off by default; switch in Settings |`; a row `| YouTube Music, lyrics (same provider) | The video ID of the track | Same condition as above, first for YouTube tracks | On by default (core provider); switch in Settings |` is added too. A paragraph is added below the table: "Lyrics are copyrighted text from third-party providers. Aria does not host or redistribute them: the text is fetched at the user's request, kept in an on-device cache (90 days, cleared by 'Clear lyrics cache') and shown to the user. The user's own pasted or imported lyrics stay on the device and are never sent anywhere. No lyric text, title or URL is written to logs or crash reports. The GMS flavor can download an on-device translation pack from Google (model download only; the lyric text is translated on the device); the FOSS flavor contains no such component."

`PRIVACY.md`: a paragraph "Lyrics: when you open the lyrics of a track, Aria asks the lyrics providers you have switched on, one after the other, until one has them. Each request contains the track's title, its main artist, the album name if known and its length in seconds, and reveals your IP address to that provider. LRCLIB and YouTube Music are on by default; BetterLyrics, SimpMusic, YouLy+ and KuGou are off until you switch them on in Settings. The lyrics come from those third parties; Aria does not host or redistribute them. Found lyrics are kept on your device for up to 90 days and can be cleared in Settings. Lyrics you paste or import stay on your device and are never sent anywhere. In the Google Play flavor, translation on the device may download a language pack from Google."

`lyrics/src/test/resources/fixtures/CAPTURE.md`: "Fixtures in this folder are short synthetic samples labelled UNVERIFIED, or redacted captures. Real lyric text must never be committed. Capture procedure: Task 8."

- [ ] **Step 4:** Push; `verify` green: `pytest scripts` passes the new tests, `check-provider-records.py` passes against the real repo (all six ids have records, `docs/data-flow.md` and `PRIVACY.md` contain the five names; `ProviderEndpoints.kt` does not exist yet). If the real `Lyrics.kt` block regex fails (the object ends with `}` at column 0), fix the script. Expected: PASS.
- [ ] **Step 5: Commit** `ci: lyrics guards (imports, provider records, fixtures, FOSS has no ML Kit) and provider disclosure records`.

---

### Task 3: Parser foundation: text cleaning, limits, `PlainParser` and `LrcParser`

Slice 1. Pure functions, no I/O. Everything provider-supplied or user-supplied goes through these.

**Files:**
- Create: `lyrics/src/main/kotlin/app/aria/lyrics/parse/ParseResult.kt`, `LyricsText.kt`, `PlainParser.kt`, `LrcCore.kt`, `LrcParser.kt`
- Test: `lyrics/src/test/kotlin/app/aria/lyrics/parse/LrcParserTest.kt`, `LyricsTextTest.kt`

**Interfaces:**
- Consumes: `LyricLine`, `LyricWord`, `SyncKind`, `FailureKind`, `LyricsPolicy`.
- Produces:

```kotlin
sealed interface ParseResult {
    data class Ok(val kind: SyncKind, val lines: List<LyricLine>) : ParseResult
    data class Bad(val reason: FailureKind) : ParseResult
}
object PlainParser { fun parse(body: String): ParseResult }
object LrcParser { fun parse(body: String, durationMs: Long?): ParseResult }
internal object LyricsText {
    fun utf8Length(s: String): Int
    fun clean(s: String, trim: Boolean = true): String
    fun lines(body: String): List<String>
    fun words(text: String): Int
    fun finish(kind: SyncKind, lines: List<LyricLine>, durationMs: Long?): ParseResult
}
internal class WordLine(val text: String, val words: List<LyricWord>, val endMs: Long?)
internal object LrcCore {
    class Tags(val times: List<Long>, val offsetMs: Long?, val rest: String)
    fun readTags(line: String): Tags
    fun parse(body: String, durationMs: Long?, wordBuilder: ((String) -> WordLine?)? = null): ParseResult
}
```

**Acceptance Criteria:**
- Over `LyricsPolicy.MAX_BODY_BYTES` UTF-8 bytes gives `Bad(TOO_LARGE)`; a line over 2,000 characters, over 10,000 lines or over 10,000 words gives `Bad(MALFORMED)`; an empty result gives `Bad(MALFORMED)`.
- `[mm:ss.xx]`, `[mm:ss.xxx]`, `[mm:ss]`, `[mm:ss:xx]` and several tags per line are read; `[offset:+300]` shifts every cue earlier by 300 ms (LRC convention), clamped to +-10 s; other `[key:value]` tags are ignored; a body with no time tag is plain text; `[Chorus]` stays text in plain lyrics.
- Control characters, tabs, BOM, line separators and bidi override or isolate characters are removed; lines are sorted stably by start; times are clamped to `0..durationMs` when known; `endMs` is the next line's start.

- [ ] **Step 1: Failing tests.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.FailureKind
import app.aria.domain.SyncKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LrcParserTest {
    private fun ok(body: String, duration: Long? = null) = assertIs<ParseResult.Ok>(LrcParser.parse(body, duration))
    private fun bad(body: String) = assertIs<ParseResult.Bad>(LrcParser.parse(body, null)).reason

    @Test fun readsTimedLinesAndComputesEnds() {
        val r = ok("[00:01.50]one\n[00:03.00]two\n[00:05.250]three")
        assertEquals(SyncKind.LINE, r.kind)
        assertEquals(listOf(1_500L, 3_000L, 5_250L), r.lines.map { it.startMs })
        assertEquals(listOf(3_000L, 5_250L, null), r.lines.map { it.endMs })
        assertEquals(listOf("one", "two", "three"), r.lines.map { it.text })
    }

    @Test fun fractionDigitsAndAlternativeSeparators() {
        assertEquals(listOf(1_500L, 2_000L, 3_250L, 4_007L), ok("[00:01.5]a\n[00:02]b\n[00:03:25]c\n[00:04.007]d").lines.map { it.startMs })
    }

    @Test fun severalTagsPerLineRepeatTheLineAndSortStably() {
        val r = ok("[00:10.00][00:02.00]chorus\n[00:05.00]verse")
        assertEquals(listOf("chorus", "verse", "chorus"), r.lines.map { it.text })
        assertEquals(listOf(2_000L, 5_000L, 10_000L), r.lines.map { it.startMs })
        val ties = ok("[00:01.00]first\n[00:01.00]second").lines.map { it.text }
        assertEquals(listOf("first", "second"), ties)
    }

    @Test fun offsetTagShiftsEarlierAndIsClamped() {
        assertEquals(listOf(700L), ok("[offset:+300]\n[00:01.00]a").lines.map { it.startMs })
        assertEquals(listOf(1_300L), ok("[offset:-300]\n[00:01.00]a").lines.map { it.startMs })
        assertEquals(listOf(0L), ok("[offset:999999]\n[00:01.00]a").lines.map { it.startMs })
    }

    @Test fun metadataTagsAreIgnored() {
        val r = ok("[ar:Someone]\n[ti:Title]\n[length: 03:20]\n[by:me]\n[00:01.00]hello")
        assertEquals(listOf("hello"), r.lines.map { it.text })
    }

    @Test fun noTimeTagMeansPlainTextAndKeepsBracketLines() {
        val r = ok("[Chorus]\nla la\n\n\n[Verse 2: Someone]\nna na\n")
        assertEquals(SyncKind.PLAIN, r.kind)
        assertEquals(listOf("[Chorus]", "la la", "", "[Verse 2: Someone]", "na na"), r.lines.map { it.text })
    }

    @Test fun timesAreClampedToTheDurationAndNegativeOffsetsStayAtZero() {
        val r = ok("[00:01.00]a\n[09:00.00]b", duration = 200_000L)
        assertEquals(listOf(1_000L, 200_000L), r.lines.map { it.startMs })
    }

    @Test fun emptyTimedLinesAreKeptAsGaps() {
        val r = ok("[00:01.00]a\n[00:04.00]\n[00:08.00]b")
        assertEquals(listOf("a", "", "b"), r.lines.map { it.text })
        assertEquals(4_000L, r.lines[0].endMs)
    }

    @Test fun invalidTimesAreText() {
        assertEquals(SyncKind.PLAIN, ok("[00:99.00]nope\n[99:99]nope2").kind)
    }

    @Test fun emptyOrBlankIsMalformed() {
        assertEquals(FailureKind.MALFORMED, bad(""))
        assertEquals(FailureKind.MALFORMED, bad("\n  \n\t\n"))
        assertEquals(FailureKind.MALFORMED, bad("[ar:x]\n[ti:y]"))
    }

    @Test fun limits() {
        assertEquals(FailureKind.TOO_LARGE, bad("a".repeat(524_289)))
        assertEquals(FailureKind.TOO_LARGE, bad("é".repeat(262_145)))
        assertEquals(FailureKind.MALFORMED, bad("[00:01.00]" + "a".repeat(2_001)))
        assertEquals(FailureKind.MALFORMED, bad((1..10_001).joinToString("\n") { "[00:00.00]w" }))
        assertEquals(FailureKind.MALFORMED, bad((1..10_001).joinToString(" ") { "w$it" }))
        assertIs<ParseResult.Ok>(LrcParser.parse("[00:01.00]" + "a".repeat(2_000), null))
        assertIs<ParseResult.Ok>(LrcParser.parse((1..10_000).joinToString(" ") { "w$it" }.chunked(1_900).joinToString("\n"), null))
    }

    @Test fun hostileInputIsCleanedNotRejected() {
        val r = ok("﻿[00:01.00]he\u0000l\u0007lo‮wor‬ld⁦x⁩\t! ")
        assertEquals("hello wor‬ld x !".replace("‬", ""), r.lines.single().text.replace("‬", ""))
        assertTrue(r.lines.single().text.none { it.isISOControl() || it in '‪'..'‮' || it in '⁦'..'⁩' || it == '﻿' })
    }

    @Test fun windowsAndOldMacLineEndings() {
        assertEquals(listOf("a", "b", "c"), ok("[00:01.00]a\r\n[00:02.00]b\r[00:03.00]c").lines.map { it.text })
    }

    @Test fun pathologicalBracketRunsAreLinear() {
        val started = System.nanoTime()
        ok("[".repeat(200_000) + "\n[00:01.00]a")
        assertTrue((System.nanoTime() - started) / 1_000_000 < 2_000)
    }
}
```

`LyricsTextTest`: `utf8Length` for ASCII, `é` (2), `€` (3), an emoji surrogate pair (4), a lone surrogate (3); `clean` keeps inner spaces when `trim=false`, turns tab into a space; `words("a  b\nc")` is 3; `finish` with words on a WORD line counts `words.size` (a line of 6 words, text of 1 token, limit not exceeded); `finish` on unsorted input sorts and clamps word times.

- [ ] **Step 2:** Push; `:lyrics:test` fails (unresolved references). Expected: FAIL.
- [ ] **Step 3: Implement.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.FailureKind
import app.aria.domain.LyricLine
import app.aria.domain.LyricWord
import app.aria.domain.LyricsPolicy
import app.aria.domain.SyncKind

sealed interface ParseResult {
    data class Ok(val kind: SyncKind, val lines: List<LyricLine>) : ParseResult
    data class Bad(val reason: FailureKind) : ParseResult
}

internal object LyricsText {
    private val STRIP = Regex("[\\u202A-\\u202E\\u2066-\\u2069\\u200E\\u200F\\uFEFF\\u2028\\u2029]")

    fun utf8Length(s: String): Int {
        var n = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.code < 0x80 -> n += 1
                c.code < 0x800 -> n += 2
                Character.isHighSurrogate(c) && i + 1 < s.length && Character.isLowSurrogate(s[i + 1]) -> { n += 4; i++ }
                else -> n += 3
            }
            i++
        }
        return n
    }

    /** Removes control characters, bidi overrides and isolates, BOM and line separators; a tab becomes a space. */
    fun clean(s: String, trim: Boolean = true): String {
        val sb = StringBuilder(s.length)
        for (c in s) { if (c == '\t') sb.append(' ') else if (!Character.isISOControl(c)) sb.append(c) }
        val r = STRIP.replace(sb, "")
        return if (trim) r.trim() else r
    }

    fun lines(body: String): List<String> = body.replace("\r\n", "\n").replace('\r', '\n').split('\n')

    fun words(text: String): Int {
        var n = 0
        var inWord = false
        for (c in text) { if (c.isWhitespace()) inWord = false else if (!inWord) { inWord = true; n++ } }
        return n
    }

    /** Applies the limits, clamps to the duration, sorts stably and fills in line and last-word ends. */
    fun finish(kind: SyncKind, lines: List<LyricLine>, durationMs: Long?): ParseResult {
        if (lines.isEmpty() || lines.size > LyricsPolicy.MAX_LINES) return ParseResult.Bad(FailureKind.MALFORMED)
        var words = 0
        for (l in lines) {
            if (l.text.length > LyricsPolicy.MAX_LINE_CHARS) return ParseResult.Bad(FailureKind.MALFORMED)
            words += if (l.words.isNotEmpty()) l.words.size else words(l.text)
            if (words > LyricsPolicy.MAX_WORDS_PER_TRACK) return ParseResult.Bad(FailureKind.MALFORMED)
        }
        if (lines.all { it.text.isBlank() && it.words.isEmpty() }) return ParseResult.Bad(FailureKind.MALFORMED)
        if (kind == SyncKind.PLAIN) return ParseResult.Ok(kind, lines)
        val max = durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE
        fun c(t: Long) = t.coerceIn(0L, max)
        val sorted = lines.map { l ->
            l.copy(startMs = c(l.startMs), endMs = l.endMs?.let(::c), words = l.words.map { w -> LyricWord(c(w.startMs), maxOf(c(w.startMs), c(w.endMs)), w.text) })
        }.sortedBy { it.startMs }
        val out = sorted.mapIndexed { i, l ->
            val end = l.endMs ?: sorted.getOrNull(i + 1)?.startMs?.takeIf { it >= l.startMs }
            val ws = l.words.mapIndexed { j, w ->
                if (j == l.words.lastIndex && w.endMs <= w.startMs && end != null) w.copy(endMs = maxOf(w.startMs, end)) else w
            }
            l.copy(endMs = end, words = ws)
        }
        return ParseResult.Ok(kind, out)
    }
}

object PlainParser {
    fun parse(body: String): ParseResult {
        if (LyricsText.utf8Length(body) > LyricsPolicy.MAX_BODY_BYTES) return ParseResult.Bad(FailureKind.TOO_LARGE)
        val out = ArrayList<LyricLine>()
        var gap = false
        for (raw in LyricsText.lines(body.trimStart('﻿'))) {
            val t = LyricsText.clean(raw)
            if (t.isEmpty()) { gap = out.isNotEmpty(); continue }
            if (gap) out += LyricLine(0L, null, "")
            gap = false
            out += LyricLine(0L, null, t)
        }
        return LyricsText.finish(SyncKind.PLAIN, out, null)
    }
}
```

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.FailureKind
import app.aria.domain.LyricLine
import app.aria.domain.LyricWord
import app.aria.domain.LyricsPolicy
import app.aria.domain.SyncKind

internal class WordLine(val text: String, val words: List<LyricWord>, val endMs: Long?)

internal object LrcCore {
    class Tags(val times: List<Long>, val offsetMs: Long?, val rest: String)

    private val TIME = Regex("^(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?$")
    private val META = Regex("^[A-Za-z][A-Za-z0-9_-]*:.*$")
    private val WORD_TAG = Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>")

    /** Milliseconds of "mm:ss.f" style text, or null when the seconds are 60 or more. */
    fun time(minutes: String, seconds: String, fraction: String?): Long? {
        val s = seconds.toInt()
        if (s > 59) return null
        val frac = when (fraction?.length) { null -> 0L; 1 -> fraction.toLong() * 100; 2 -> fraction.toLong() * 10; else -> fraction.toLong() }
        return minutes.toLong() * 60_000L + s * 1_000L + frac
    }

    /** Leading `[..]` groups: time tags, an `offset` tag, other `key:value` metadata (dropped); anything else starts the text. */
    fun readTags(line: String): Tags {
        var i = 0
        val times = ArrayList<Long>(2)
        var offset: Long? = null
        while (i < line.length && line[i] == '[') {
            val close = line.indexOf(']', i)
            if (close < 0) break
            val inner = line.substring(i + 1, close)
            val m = TIME.find(inner)
            if (m != null) {
                times += time(m.groupValues[1], m.groupValues[2], m.groupValues[3].ifEmpty { null }) ?: break
            } else if (META.matches(inner)) {
                if (inner.startsWith("offset:", ignoreCase = true)) offset = inner.substring(7).trim().removePrefix("+").toLongOrNull()
            } else break
            i = close + 1
        }
        return Tags(times, offset, line.substring(i))
    }

    fun stripWordTags(s: String): String = WORD_TAG.replace(s, "")

    fun parse(body: String, durationMs: Long?, wordBuilder: ((String) -> WordLine?)? = null): ParseResult {
        if (LyricsText.utf8Length(body) > LyricsPolicy.MAX_BODY_BYTES) return ParseResult.Bad(FailureKind.TOO_LARGE)
        val text = body.trimStart('﻿')
        var offset = 0L
        val timed = ArrayList<LyricLine>()
        for (raw in LyricsText.lines(text)) {
            val tags = readTags(raw.trim())
            tags.offsetMs?.let { offset = it.coerceIn(-LyricsPolicy.OFFSET_LIMIT_MS, LyricsPolicy.OFFSET_LIMIT_MS) }
            if (tags.times.isEmpty()) continue
            val built = wordBuilder?.invoke(tags.rest)?.takeIf { it.words.isNotEmpty() }
            tags.times.forEachIndexed { i, t ->
                // Word cues are absolute, so only the first tag of a repeated line keeps them.
                timed += if (built != null && i == 0) LyricLine(t, built.endMs, built.text, built.words)
                else LyricLine(t, null, LyricsText.clean(stripWordTags(tags.rest)))
            }
            if (timed.size > LyricsPolicy.MAX_LINES) return ParseResult.Bad(FailureKind.MALFORMED)
        }
        if (timed.isEmpty()) return PlainParser.parse(text)
        val shifted = timed.map { l ->
            if (offset == 0L) l else l.copy(
                startMs = maxOf(0L, l.startMs - offset), endMs = l.endMs?.let { maxOf(0L, it - offset) },
                words = l.words.map { w -> LyricWord(maxOf(0L, w.startMs - offset), maxOf(0L, w.endMs - offset), w.text) },
            )
        }
        val kind = if (shifted.any { it.words.isNotEmpty() }) SyncKind.WORD else SyncKind.LINE
        return LyricsText.finish(kind, shifted, durationMs)
    }
}

object LrcParser {
    fun parse(body: String, durationMs: Long?): ParseResult = LrcCore.parse(body, durationMs, null)
}
```

  Test fix-ups to apply while typing: the hostile-input test's expected string is awkward; assert only the `none { ... }` property and that `"hello"` is contained after removing spaces (`text.replace(" ", "").startsWith("hellowor")`).
- [ ] **Step 4:** Push; `:lyrics:test` green; the `verify` guards stay green (no logging, no forbidden imports). Expected: PASS.
- [ ] **Step 5: Commit** `feat(lyrics): plain and LRC parsers with limits and hostile-input cleaning`.

---

### Task 4: Enhanced LRC (word tags), the stored-body serializer and the `LyricsParsers` facade

Slice 1.

**Files:**
- Create: `lyrics/src/main/kotlin/app/aria/lyrics/parse/EnhancedLrcParser.kt`, `LyricsSerializer.kt`, `LyricsParsers.kt`
- Test: `lyrics/src/test/kotlin/app/aria/lyrics/parse/EnhancedLrcParserTest.kt`, `LyricsSerializerTest.kt`

**Interfaces:**
- Consumes: Task 3.
- Produces:

```kotlin
object EnhancedLrcParser { fun parse(body: String, durationMs: Long?): ParseResult }
object LyricsSerializer { fun toStoredBody(kind: SyncKind, lines: List<LyricLine>): String }
object LyricsParsers {
    /** Any body from a provider or the user: enhanced LRC when it has word tags, LRC, or plain text. */
    fun parse(body: String, durationMs: Long?): ParseResult
    /** A body written by [LyricsSerializer]. PLAIN is read as plain text, LINE and WORD as enhanced LRC. */
    fun fromStored(kind: SyncKind, body: String, durationMs: Long?): ParseResult
    fun plainText(lines: List<LyricLine>): String
}
```

**Acceptance Criteria:**
- `[00:12.00]<00:12.00>Hel<00:12.30>lo <00:12.60>world<00:13.00>` gives one WORD line with words `Hel` (12.0-12.3), `lo ` (12.3-12.6), `world` (12.6-13.0); line text `Hello world`; the trailing empty tag ends the last word. Without a trailing tag the last word ends at the next line's start (or its own start for the last line).
- Word texts concatenate to the line text (plus trailing spaces); a word cap of 10,000 words per track applies through `finish`.
- `fromStored(kind, toStoredBody(kind, lines))` returns equal lines for PLAIN, LINE and WORD (including empty gap lines, words with trailing spaces and a minute above 99).
- `plainText(lines)` joins texts with `\n`.

- [ ] **Step 1: Failing tests.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.LyricLine
import app.aria.domain.LyricWord
import app.aria.domain.SyncKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class EnhancedLrcParserTest {
    private fun ok(body: String, d: Long? = null) = assertIs<ParseResult.Ok>(EnhancedLrcParser.parse(body, d))

    @Test fun wordsGetStartsAndEnds() {
        val r = ok("[00:12.00]<00:12.00>Hel<00:12.30>lo <00:12.60>world<00:13.00>")
        assertEquals(SyncKind.WORD, r.kind)
        val l = r.lines.single()
        assertEquals("Hello world", l.text)
        assertEquals(listOf("Hel", "lo ", "world"), l.words.map { it.text })
        assertEquals(listOf(12_000L, 12_300L, 12_600L), l.words.map { it.startMs })
        assertEquals(listOf(12_300L, 12_600L, 13_000L), l.words.map { it.endMs })
        assertEquals(13_000L, l.endMs)
    }

    @Test fun lastWordEndsAtTheNextLineWhenThereIsNoEndTag() {
        val r = ok("[00:01.00]<00:01.00>a <00:01.50>b\n[00:03.00]<00:03.00>c")
        assertEquals(3_000L, r.lines[0].words.last().endMs)
        assertEquals(3_000L, r.lines[1].words.last().endMs)
    }

    @Test fun linesWithoutWordTagsStayLines() {
        val r = ok("[00:01.00]plain line\n[00:02.00]<00:02.00>x<00:02.50>y")
        assertEquals(SyncKind.WORD, r.kind)
        assertEquals(emptyList(), r.lines[0].words)
        assertEquals("xy", r.lines[1].text)
    }

    @Test fun pureLrcBodyIsLineSyncedAndPlainTextIsPlain() {
        assertEquals(SyncKind.LINE, ok("[00:01.00]a").kind)
        assertEquals(SyncKind.PLAIN, ok("just text").kind)
    }

    @Test fun offsetShiftsWordCuesToo() {
        val l = ok("[offset:+500]\n[00:02.00]<00:02.00>a<00:02.40>b<00:02.80>").lines.single()
        assertEquals(listOf(1_500L, 1_900L), l.words.map { it.startMs })
        assertEquals(1_500L, l.startMs)
    }

    @Test fun wordCapIsTenThousand() {
        val body = "[00:01.00]" + (1..10_001).joinToString("") { "<00:01.00>w " }
        assertEquals(app.aria.domain.FailureKind.MALFORMED, assertIs<ParseResult.Bad>(EnhancedLrcParser.parse(body, null)).reason)
    }
}

class LyricsSerializerTest {
    private val word = LyricsParsers
    @Test fun roundTripsEveryKind() {
        val plain = listOf(LyricLine(0, null, "a"), LyricLine(0, null, ""), LyricLine(0, null, "[Chorus]"), LyricLine(0, null, "b"))
        assertEquals(plain, (LyricsParsers.fromStored(SyncKind.PLAIN, LyricsSerializer.toStoredBody(SyncKind.PLAIN, plain), null) as ParseResult.Ok).lines)
        val line = listOf(LyricLine(1_500, 4_000, "one"), LyricLine(4_000, 6_000, ""), LyricLine(6_000_000L, null, "late"))
        assertEquals(line, (LyricsParsers.fromStored(SyncKind.LINE, LyricsSerializer.toStoredBody(SyncKind.LINE, line), null) as ParseResult.Ok).lines)
        val words = listOf(LyricLine(1_000, 2_000, "Hello world", listOf(LyricWord(1_000, 1_400, "Hello "), LyricWord(1_400, 2_000, "world"))))
        assertEquals(words, (LyricsParsers.fromStored(SyncKind.WORD, LyricsSerializer.toStoredBody(SyncKind.WORD, words), null) as ParseResult.Ok).lines)
    }

    @Test fun plainTextJoinsTheLines() {
        assertEquals("a\nb", LyricsParsers.plainText(listOf(LyricLine(0, null, "a"), LyricLine(0, null, "b"))))
    }

    @Test fun facadeParsesAnyBody() {
        assertEquals(SyncKind.WORD, (LyricsParsers.parse("[00:01.00]<00:01.00>a<00:01.50>b", null) as ParseResult.Ok).kind)
    }
}
```

- [ ] **Step 2:** Push; fails. Expected: FAIL.
- [ ] **Step 3: Implement.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.LyricLine
import app.aria.domain.LyricWord
import app.aria.domain.SyncKind

object EnhancedLrcParser {
    private val TAG = Regex("<(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?>")

    fun parse(body: String, durationMs: Long?): ParseResult = LrcCore.parse(body, durationMs, ::words)

    /** [rest] is the text after the line's `[..]` tags. Null when it holds no word tag. */
    private fun words(rest: String): WordLine? {
        val tags = TAG.findAll(rest).toList()
        if (tags.isEmpty()) return null
        val cues = ArrayList<Pair<Long, String>>(tags.size)
        for ((i, m) in tags.withIndex()) {
            val t = LrcCore.time(m.groupValues[1], m.groupValues[2], m.groupValues[3].ifEmpty { null }) ?: return null
            val end = if (i + 1 < tags.size) tags[i + 1].range.first else rest.length
            cues += t to LyricsText.clean(rest.substring(m.range.last + 1, end), trim = false)
        }
        val words = ArrayList<LyricWord>()
        var explicitEnd: Long? = null
        for ((i, cue) in cues.withIndex()) {
            val (start, text) = cue
            if (text.isEmpty()) { if (i == cues.lastIndex) explicitEnd = start; continue }
            val next = cues.getOrNull(i + 1)?.first
            words += LyricWord(start, maxOf(start, next ?: explicitEnd ?: start), text)
        }
        if (words.isEmpty()) return null
        if (explicitEnd != null) words[words.lastIndex] = words.last().let { it.copy(endMs = maxOf(it.startMs, explicitEnd)) }
        val lead = LyricsText.clean(rest.substring(0, tags.first().range.first))
        val text = (lead + words.joinToString("") { it.text }).trim()
        return WordLine(text, words, explicitEnd)
    }
}

object LyricsSerializer {
    /** PLAIN: one text per line. LINE and WORD: enhanced LRC with millisecond tags, so [LyricsParsers.fromStored] reads it back exactly. */
    fun toStoredBody(kind: SyncKind, lines: List<LyricLine>): String = when (kind) {
        SyncKind.PLAIN -> lines.joinToString("\n") { it.text }
        SyncKind.LINE -> lines.joinToString("\n") { "[${tag(it.startMs)}]${it.text}" }
        SyncKind.WORD -> lines.joinToString("\n") { l ->
            if (l.words.isEmpty()) "[${tag(l.startMs)}]${l.text}"
            else "[${tag(l.startMs)}]" + l.words.joinToString("") { "<${tag(it.startMs)}>${it.text}" } + (l.endMs?.let { "<${tag(it)}>" } ?: "")
        }
    }

    private fun tag(ms: Long): String = String.format(java.util.Locale.ROOT, "%02d:%02d.%03d", ms / 60_000, (ms / 1_000) % 60, ms % 1_000)
}

object LyricsParsers {
    fun parse(body: String, durationMs: Long?): ParseResult = EnhancedLrcParser.parse(body, durationMs)

    fun fromStored(kind: SyncKind, body: String, durationMs: Long?): ParseResult =
        if (kind == SyncKind.PLAIN) PlainParser.parse(body) else EnhancedLrcParser.parse(body, durationMs)

    fun plainText(lines: List<LyricLine>): String = lines.joinToString("\n") { it.text }
}
```

  Round-trip notes for the implementer: LINE lines keep `endMs` only through the "next line start" rule, so the test's `LyricLine(6_000_000L, null, "late")` and gap lines round-trip; the WORD example carries `endMs = 2_000` through the trailing tag. If a stored LINE body with a duration clamp is read back with a smaller duration the clamp applies by design. Remove the unused `private val word` from the test while typing.
- [ ] **Step 4:** Push; green. **Step 5: Commit** `feat(lyrics): enhanced LRC parser, stored-body serializer and parser facade`.

---

### Task 5: `TtmlParser` (DTD and entities off, bounded nesting)

Slice 1. Used by BetterLyrics and YouLy+ (Tasks 10 and 11) and never for user files.

**Files:**
- Create: `lyrics/src/main/kotlin/app/aria/lyrics/parse/TtmlParser.kt`
- Test: `lyrics/src/test/kotlin/app/aria/lyrics/parse/TtmlParserTest.kt`

**Interfaces:**
- Produces: `object TtmlParser { fun parse(body: String, durationMs: Long?): ParseResult }`.

**Acceptance Criteria:**
- Any `<!DOCTYPE` or `<!ENTITY` (any case, any spacing) gives `Bad(MALFORMED)` **before** the XML parser sees the text (so it holds on Android's parser, which may reject some security features); the SAX factory additionally sets the secure-processing and disallow-doctype features, each in its own try/catch.
- `<p begin end>` with `<span begin end>` children gives WORD lines; a `<p>` without spans gives a LINE; whitespace between spans becomes a trailing space on the previous word; nested elements deeper than 32 levels, more than 10,000 words, or a body over 512 KiB are rejected; spans whose `ttm:role` is `x-translation` or `x-roman` are skipped; the five predefined entities decode; invalid XML gives `Bad(MALFORMED)`.
- Times: `HH:MM:SS.mmm`, `MM:SS.mmm`, `SS.mmm`, `12.5s`, `1500ms`; anything else drops that cue.

- [ ] **Step 1: Failing tests.** All sample text is invented ("la", "na"). `ttml()` wraps a body in `<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>...</div></body></tt>`.

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.FailureKind
import app.aria.domain.SyncKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TtmlParserTest {
    private fun ttml(inner: String) =
        """<?xml version="1.0" encoding="UTF-8"?><tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata"><body><div>$inner</div></body></tt>"""
    private fun ok(body: String, d: Long? = null) = assertIs<ParseResult.Ok>(TtmlParser.parse(body, d))
    private fun bad(body: String) = assertIs<ParseResult.Bad>(TtmlParser.parse(body, null)).reason

    @Test fun wordSpansBecomeWords() {
        val r = ok(ttml("""<p begin="00:01.000" end="00:03.000"><span begin="00:01.000" end="00:01.500">la</span> <span begin="00:01.500" end="00:03.000">na</span></p>"""))
        assertEquals(SyncKind.WORD, r.kind)
        val l = r.lines.single()
        assertEquals("la na", l.text)
        assertEquals(listOf("la ", "na"), l.words.map { it.text })
        assertEquals(listOf(1_000L, 1_500L), l.words.map { it.startMs })
        assertEquals(3_000L, l.endMs)
    }

    @Test fun syllablesWithoutWhitespaceStayJoined() {
        val l = ok(ttml("""<p begin="1.0s" end="2.0s"><span begin="1.0s" end="1.4s">Hel</span><span begin="1.4s" end="2.0s">lo</span></p>""")).lines.single()
        assertEquals("Hello", l.text)
        assertEquals(listOf("Hel", "lo"), l.words.map { it.text })
    }

    @Test fun paragraphWithoutSpansIsALine() {
        val r = ok(ttml("""<p begin="00:05.000" end="00:07.000">plain &amp; simple<br/>second</p><p begin="00:08.000">next</p>"""))
        assertEquals(SyncKind.LINE, r.kind)
        assertEquals(listOf("plain & simple second", "next"), r.lines.map { it.text })
        assertEquals(listOf(5_000L, 8_000L), r.lines.map { it.startMs })
    }

    @Test fun timeFormats() {
        val r = ok(ttml("""<p begin="01:02:03.500">a</p><p begin="1500ms">b</p><p begin="12.5s">c</p><p begin="nonsense">dropped</p><p>no time</p>"""))
        assertEquals(listOf("b", "c", "a"), r.lines.map { it.text })
        assertEquals(listOf(1_500L, 12_500L, 3_723_500L), r.lines.map { it.startMs })
    }

    @Test fun translationAndRomanisationSpansAreSkipped() {
        val l = ok(ttml("""<p begin="1s" end="2s"><span begin="1s" end="2s">la</span><span ttm:role="x-translation">TRANSLATED</span><span ttm:role="x-roman">ROMAN</span></p>""")).lines.single()
        assertEquals("la", l.text)
    }

    @Test fun doctypeAndEntitiesAreRejectedBeforeParsing() {
        for (head in listOf("<!DOCTYPE tt>", "<!doctype tt [ <!ENTITY a \"b\"> ]>", "<! DOCTYPE tt>", "<!ENTITY x \"y\">")) {
            assertEquals(FailureKind.MALFORMED, bad(head + ttml("""<p begin="1s">&a;</p>""")), head)
        }
        val laughs = "<!DOCTYPE lolz [" + (0..9).joinToString("") { """<!ENTITY l$it "&l${maxOf(it - 1, 0)};&l${maxOf(it - 1, 0)};">""" } + "]>"
        assertEquals(FailureKind.MALFORMED, bad(laughs + ttml("""<p begin="1s">&l9;</p>""")))
    }

    @Test fun unknownEntitiesAndBrokenXmlAreMalformed() {
        assertEquals(FailureKind.MALFORMED, bad(ttml("""<p begin="1s">&nope;</p>""")))
        assertEquals(FailureKind.MALFORMED, bad("<tt><body><div><p begin=\"1s\">x</div></body></tt>"))
        assertEquals(FailureKind.MALFORMED, bad("not xml"))
    }

    @Test fun deepNestingAndHugeBodiesAreRejected() {
        assertEquals(FailureKind.MALFORMED, bad(ttml("<span>".repeat(100) + "x" + "</span>".repeat(100))))
        assertEquals(FailureKind.TOO_LARGE, bad("<tt>" + "a".repeat(524_300) + "</tt>"))
        val many = (1..10_001).joinToString("") { """<span begin="1s" end="2s">w</span> """ }
        assertEquals(FailureKind.MALFORMED, bad(ttml("""<p begin="1s" end="2s">$many</p>""")))
    }

    @Test fun controlCharactersAreCleaned() {
        val l = ok(ttml("<p begin=\"1s\">he&#8238;l\u0007lo</p>")).lines.single()
        assertEquals("hello", l.text)
    }

    @Test fun timesClampToTheDuration() {
        assertEquals(10_000L, ok(ttml("""<p begin="30s">a</p>"""), d = 10_000L).lines.single().startMs)
    }
}
```

  (`&#8238;` is the RLO character as a numeric reference; the cleaner removes it. The control character U+0007 is not legal XML 1.0 and makes the document malformed; if CI shows `Bad(MALFORMED)` for that last-but-one test, replace the raw `\u0007` with `&#8238;` only: the numeric reference of a control character is equally illegal in XML 1.0, and the test's point is the bidi mark.)
- [ ] **Step 2:** Push; fails. **Step 3: Implement.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.parse

import app.aria.domain.FailureKind
import app.aria.domain.LyricLine
import app.aria.domain.LyricWord
import app.aria.domain.LyricsPolicy
import app.aria.domain.SyncKind
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.SAXParserFactory

object TtmlParser {
    private const val MAX_DEPTH = 32
    private val DOCTYPE = Regex("<!\\s*(DOCTYPE|ENTITY)", RegexOption.IGNORE_CASE)
    private val FEATURES = listOf(
        XMLConstants.FEATURE_SECURE_PROCESSING to true,
        "http://apache.org/xml/features/disallow-doctype-decl" to true,
        "http://xml.org/sax/features/external-general-entities" to false,
        "http://xml.org/sax/features/external-parameter-entities" to false,
        "http://apache.org/xml/features/nonvalidating/load-external-dtd" to false,
    )

    private class Abort : RuntimeException(null, null, false, false)

    fun parse(body: String, durationMs: Long?): ParseResult {
        if (LyricsText.utf8Length(body) > LyricsPolicy.MAX_BODY_BYTES) return ParseResult.Bad(FailureKind.TOO_LARGE)
        // Rejected as text first: the parser's own switches differ between the JVM and Android and a missing switch must never matter.
        if (DOCTYPE.containsMatchIn(body)) return ParseResult.Bad(FailureKind.MALFORMED)
        val handler = Handler()
        return try {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = false
            for ((feature, value) in FEATURES) { try { factory.setFeature(feature, value) } catch (_: Exception) { } }
            factory.newSAXParser().parse(InputSource(StringReader(body.trimStart('﻿'))), handler)
            val kind = if (handler.lines.any { it.words.isNotEmpty() }) SyncKind.WORD else SyncKind.LINE
            LyricsText.finish(kind, handler.lines, durationMs)
        } catch (_: Exception) {
            ParseResult.Bad(FailureKind.MALFORMED)
        }
    }

    /** `1500ms`, `12.5s`, `SS.fff`, `MM:SS.fff`, `HH:MM:SS.fff`; null for anything else. */
    internal fun clock(raw: String?): Long? {
        val s = raw?.trim() ?: return null
        return try {
            val ms = when {
                s.endsWith("ms") -> s.dropLast(2).toDouble()
                s.endsWith("s") -> s.dropLast(1).toDouble() * 1_000
                else -> {
                    val parts = s.split(':')
                    if (parts.size > 3) return null
                    var total = 0.0
                    for (p in parts.dropLast(1)) total = total * 60 + p.toLong()
                    (total * 60 + parts.last().toDouble()) * 1_000
                }
            }
            if (ms.isNaN() || ms < 0 || ms > 100.0 * 3_600_000) null else ms.toLong()
        } catch (_: NumberFormatException) { null }
    }

    private class Handler : DefaultHandler() {
        val lines = ArrayList<LyricLine>()
        private var depth = 0
        private var skipDepth = 0
        private var wordCount = 0
        private var inP = false
        private var pBegin: Long? = null
        private var pEnd: Long? = null
        private val words = ArrayList<LyricWord>()
        private val pText = StringBuilder()
        private var wordDepth = 0
        private var wordBegin: Long? = null
        private var wordEnd: Long? = null
        private val wordText = StringBuilder()

        override fun startElement(uri: String?, localName: String?, qName: String, a: Attributes) {
            if (++depth > MAX_DEPTH) throw Abort()
            val name = qName.substringAfter(':')
            val role = a.getValue("ttm:role") ?: a.getValue("role")
            if (skipDepth > 0 || (name == "span" && (role == "x-translation" || role == "x-roman"))) { skipDepth++; return }
            when {
                name == "p" -> {
                    inP = true; pBegin = clock(a.getValue("begin")); pEnd = clock(a.getValue("end"))
                    words.clear(); pText.setLength(0); wordDepth = 0
                }
                name == "br" && inP -> (if (wordDepth > 0) wordText else pText).append(' ')
                name == "span" && inP && wordDepth > 0 -> wordDepth++
                name == "span" && inP -> {
                    val begin = clock(a.getValue("begin"))
                    if (begin != null) { wordDepth = 1; wordBegin = begin; wordEnd = clock(a.getValue("end")); wordText.setLength(0) }
                }
            }
        }

        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (!inP || skipDepth > 0) return
            val s = String(ch, start, length)
            if (wordDepth > 0) wordText.append(s)
            else if (words.isNotEmpty() && s.isNotBlank().not() && s.isNotEmpty()) markSpace()
            else pText.append(s)
        }

        private fun markSpace() {
            val last = words.last()
            if (!last.text.endsWith(" ")) words[words.lastIndex] = last.copy(text = last.text + " ")
        }

        override fun endElement(uri: String?, localName: String?, qName: String) {
            depth--
            val name = qName.substringAfter(':')
            if (skipDepth > 0) { skipDepth--; return }
            if (name == "span" && wordDepth > 0) {
                if (--wordDepth == 0) {
                    val text = LyricsText.clean(collapse(wordText), trim = false)
                    val begin = wordBegin
                    if (text.isNotEmpty() && begin != null) {
                        if (++wordCount > LyricsPolicy.MAX_WORDS_PER_TRACK) throw Abort()
                        words += LyricWord(begin, wordEnd ?: begin, if (words.isEmpty()) text.trimStart() else text)
                    }
                }
            } else if (name == "p" && inP) {
                inP = false
                finishParagraph()
            }
        }

        private fun finishParagraph() {
            if (words.isNotEmpty()) {
                val start = pBegin ?: words.first().startMs
                val fixed = words.mapIndexed { i, w -> if (w.endMs <= w.startMs && i == words.lastIndex && pEnd != null) w.copy(endMs = maxOf(w.startMs, pEnd!!)) else w }
                lines += LyricLine(start, pEnd ?: fixed.last().endMs.takeIf { it > fixed.last().startMs }, fixed.joinToString("") { it.text }.trim(), fixed)
            } else {
                val text = LyricsText.clean(collapse(pText))
                val begin = pBegin
                if (begin != null && text.isNotEmpty()) lines += LyricLine(begin, pEnd, text)
            }
        }

        private fun collapse(sb: CharSequence): String = sb.toString().replace(Regex("\\s+"), " ")
    }
}
```

  Implementation notes: the `characters` branch for whitespace between spans must mark the previous word with a trailing space and must not append to `pText`; write it as `when { wordDepth > 0 -> wordText.append(s); words.isNotEmpty() -> if (s.isBlank()) markSpace() else pText.append(s); else -> pText.append(s) }` (the draft above is deliberately simple; the final code uses this `when`). `skipDepth` counts every element opened inside a skipped span so its end tags balance.
- [ ] **Step 4:** Push; `:lyrics:test` green; **Step 5: Commit** `feat(lyrics): TTML parser (no DTD or entities, bounded nesting and words)`.

---

### Task 6: `LyricsLineFinder` and the offset rules (in `:domain`)

Slice 1. In `:domain` so view models (which may not import `:lyrics`) can use it.

**Files:**
- Create: `domain/src/main/kotlin/app/aria/domain/LyricsLineFinder.kt`
- Test: `domain/src/test/kotlin/app/aria/domain/LyricsLineFinderTest.kt`

**Interfaces:**
- Produces:

```kotlin
object LyricsLineFinder {
    /** Index of the last line with startMs <= positionMs; -1 for an empty list or a position before the first line. [lines] must be sorted by startMs. Equal starts: the last of them. */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int
    fun currentWordIndex(words: List<LyricWord>, positionMs: Long): Int
    /** position + offset, never negative. Positive offsets show lyrics earlier. */
    fun effectivePosition(positionMs: Long, offsetMs: Long): Long
    fun clampOffset(offsetMs: Long): Long
    fun stepOffset(offsetMs: Long, direction: Int): Long
}
```

**Acceptance Criteria:** O(log n) binary search; ties, empty list, one line, before the first line, exactly on a start, after the last line; 1,000 positions over a 10,000-word track match a linear scan; offset steps are +-100 ms clamped to +-10,000 ms.

- [ ] **Step 1: Failing test.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricsLineFinderTest {
    private fun lines(vararg starts: Long) = starts.map { LyricLine(it, null, "l$it") }

    @Test fun emptyAndSingle() {
        assertEquals(-1, LyricsLineFinder.currentIndex(emptyList(), 5_000))
        val one = lines(1_000)
        assertEquals(-1, LyricsLineFinder.currentIndex(one, 999))
        assertEquals(0, LyricsLineFinder.currentIndex(one, 1_000))
        assertEquals(0, LyricsLineFinder.currentIndex(one, 99_000))
    }

    @Test fun beforeOnAndAfter() {
        val l = lines(1_000, 2_000, 3_000)
        assertEquals(-1, LyricsLineFinder.currentIndex(l, 0))
        assertEquals(0, LyricsLineFinder.currentIndex(l, 1_999))
        assertEquals(1, LyricsLineFinder.currentIndex(l, 2_000))
        assertEquals(2, LyricsLineFinder.currentIndex(l, 10_000_000))
    }

    @Test fun tiesPickTheLastOfTheEqualStarts() {
        assertEquals(2, LyricsLineFinder.currentIndex(lines(1_000, 2_000, 2_000, 3_000), 2_500))
        assertEquals(3, LyricsLineFinder.currentIndex(lines(0, 0, 0, 0), 0))
    }

    @Test fun wordIndex() {
        val w = listOf(LyricWord(100, 200, "a"), LyricWord(200, 300, "b"), LyricWord(400, 500, "c"))
        assertEquals(-1, LyricsLineFinder.currentWordIndex(w, 50))
        assertEquals(1, LyricsLineFinder.currentWordIndex(w, 350))
        assertEquals(2, LyricsLineFinder.currentWordIndex(w, 400))
        assertEquals(-1, LyricsLineFinder.currentWordIndex(emptyList(), 400))
    }

    @Test fun offsetRules() {
        assertEquals(1_300L, LyricsLineFinder.effectivePosition(1_000, 300))
        assertEquals(0L, LyricsLineFinder.effectivePosition(100, -300))
        assertEquals(100L, LyricsLineFinder.stepOffset(0, +1))
        assertEquals(-100L, LyricsLineFinder.stepOffset(0, -1))
        assertEquals(10_000L, LyricsLineFinder.stepOffset(10_000, +1))
        assertEquals(-10_000L, LyricsLineFinder.stepOffset(-9_950, -1))
        assertEquals(10_000L, LyricsLineFinder.clampOffset(Long.MAX_VALUE))
    }

    @Test fun thousandPositionsOverATenThousandWordTrackAreCorrectAndFast() {
        val l = (0 until 2_000).map { i -> LyricLine(i * 100L, null, "a b c d e", List(5) { j -> LyricWord(i * 100L + j * 20, i * 100L + j * 20 + 20, "w") }) }
        assertEquals(10_000, l.sumOf { it.words.size })
        val started = System.nanoTime()
        val positions = (0 until 1_000).map { (it * 199L) % 210_000 }
        val found = positions.map { LyricsLineFinder.currentIndex(l, it) }
        assertTrue((System.nanoTime() - started) / 1_000_000 < 500, "binary search must be quick")
        positions.forEachIndexed { i, p -> assertEquals(l.indexOfLast { it.startMs <= p }, found[i], "position $p") }
    }
}
```

- [ ] **Step 2:** Push; fails. **Step 3: Implement.**

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.domain

object LyricsLineFinder {
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].startMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }

    fun currentWordIndex(words: List<LyricWord>, positionMs: Long): Int {
        var lo = 0
        var hi = words.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (words[mid].startMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }

    fun effectivePosition(positionMs: Long, offsetMs: Long): Long = (positionMs + offsetMs).coerceAtLeast(0L)

    fun clampOffset(offsetMs: Long): Long = offsetMs.coerceIn(-LyricsPolicy.OFFSET_LIMIT_MS, LyricsPolicy.OFFSET_LIMIT_MS)

    fun stepOffset(offsetMs: Long, direction: Int): Long = clampOffset(offsetMs + direction * LyricsPolicy.OFFSET_STEP_MS)
}
```

- [ ] **Step 4:** Push; green (`:domain:test`). **Step 5: Commit** `feat(domain): LyricsLineFinder and offset rules`.

**Slice note.** After Task 6 nothing in `:app` changed; CI runs `verify` only.

---


### Task 7: Hardened HTTP client (https, exact host allow-list, per-hop redirect gate, size cap before parsing)

Slice 1. The only way any adapter in `:lyrics` touches the network. Same pattern as `RedirectGateInterceptor` in `AriaImageLoader.kt` (an *application* interceptor that follows redirects by hand, because a network interceptor only runs after DNS and TLS to the foreign host). `ProviderEndpoints.kt` holds every endpoint constant in one file; **all of them are candidates written from memory, UNVERIFIED** (Global Constraints). The Task 0 canary is deleted here.

**Files:**
- Create: `lyrics/src/main/kotlin/app/aria/lyrics/http/HostPolicy.kt`, `BoundedBody.kt`, `LyricsHttp.kt`, `ProviderEndpoints.kt`
- Delete: `lyrics/src/main/kotlin/app/aria/lyrics/Canary.kt`
- Test: `lyrics/src/test/kotlin/app/aria/lyrics/http/HostPolicyTest.kt`, `BoundedBodyTest.kt`, `LyricsHttpTest.kt`, `LyricsUrlsTest.kt`, and the shared helpers `FakeNetwork.kt`, `FakeLyricsHttp.kt` (test sources, reused by Tasks 8 to 11)

**Interfaces:**
- Consumes: `FailureKind`, `LyricsPolicy` (Task 1), OkHttp (Task 0).
- Produces (all `internal` to `:lyrics`):

```kotlin
class HostPolicy(hosts: Set<String>) { val hosts: Set<String>; fun allows(url: HttpUrl): Boolean }
sealed interface HttpResult {
    data class Body(val text: String) : HttpResult      // 2xx, at most MAX_BODY_BYTES, decoded as UTF-8
    data object NotFound : HttpResult                    // 404, 410, 204
    data class Failed(val kind: FailureKind) : HttpResult
}
interface LyricsHttpClient { suspend fun get(url: HttpUrl, hosts: HostPolicy): HttpResult }   // never throws except CancellationException
class OkLyricsHttp(base: OkHttpClient = OkHttpClient()) : LyricsHttpClient
object LyricsClients { fun hardened(base: OkHttpClient): OkHttpClient }
class HostGate(maxHops: Int = 3) : okhttp3.Interceptor
class BlockedException : java.io.IOException
object BoundedBody { fun readText(response: Response, cap: Long): String? }   // null when larger than cap
fun kindOf(e: Throwable): FailureKind
object LyricsUrls { fun build(host: String, path: String, params: List<Pair<String, String?>> = emptyList()): HttpUrl }
object LrcLibEndpoint { HOST, GET_PATH, SEARCH_PATH }   object KuGouEndpoint { SEARCH_HOST, SEARCH_PATH, LYRICS_HOST, CANDIDATES_PATH, DOWNLOAD_PATH }
object BetterLyricsEndpoint { HOST, PATH }   object SimpMusicEndpoint { HOST, PATH }   object YouLyPlusEndpoint { HOST, PATH }
```

**Acceptance Criteria:**
- A request is sent only when its URL is `https`, port 443, host exactly in the policy's set (case-insensitive, no subdomain, no look-alike, no user info). Every redirect hop is checked **before** any connection to the target is opened; a redirect to another host, to `http`, to a look-alike or to a malformed `Location` ends in `Failed(BLOCKED)` and the foreign host is never contacted; at most 3 hops; a loop ends in `Failed(BLOCKED)`.
- Only GET is sent; the only header the client adds is `Accept`; no cookie jar (`CookieJar.NO_COOKIES`), no `Authorization`, no custom `User-Agent`, `followRedirects(false)`, `followSslRedirects(false)`, no cache, no connection retries; connect, read, write and call timeouts are 4,000 ms.
- The body is size-capped **while reading**: a declared `Content-Length` over `LyricsPolicy.MAX_BODY_BYTES` fails without reading; a stream without a length stops reading after the cap and gives `Failed(TOO_LARGE)`; a body of exactly the cap is accepted. Nothing is parsed before the cap check.
- 404, 410 and 204 give `NotFound`; any other non-2xx gives `Failed(HTTP)`; `UnknownHostException`, `ConnectException`, `NoRouteToHostException` give `OFFLINE`; `InterruptedIOException` (call timeout) gives `TIMEOUT`; the gate gives `BLOCKED`; anything else `UNKNOWN`. A cancelled coroutine cancels the OkHttp call. No exception message or log line contains a URL, a host or a query (the gate's message is the constant `blocked`).
- Every `HOST` constant is a bare lowercase host and is accepted by `HostPolicy`; `scripts/check-provider-records.py` still passes (each host appears backticked in its record).

- [ ] **Step 1: Failing tests.** `FakeNetwork.kt` (a fake network, no real I/O; the OkHttp client under test wraps it):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.BufferedSource

/** What the fake server answers for one URL. */
internal sealed interface Reply {
    data class Ok(val body: String, val code: Int = 200) : Reply
    data class Redirect(val location: String, val code: Int = 302) : Reply
    /** A body of [size] bytes of "a" that reports no length (like a chunked response). */
    data class Streamed(val size: Long) : Reply
    /** A body that declares [declared] bytes but is small. */
    data class Declared(val declared: Long) : Reply
}

/** Application-level fake: records every URL it is asked for and the header names of each request. Unknown URLs answer 200 "ok". */
internal class FakeNetwork(private val routes: Map<String, Reply> = emptyMap()) : Interceptor {
    val fetched = mutableListOf<String>()
    val headerNames = mutableListOf<Set<String>>()
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url.toString()
        fetched += url
        headerNames += request.headers.names()
        val b = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        return when (val r = routes[url] ?: Reply.Ok("ok")) {
            is Reply.Ok -> b.code(r.code).message("m").body(r.body.toResponseBody("text/plain".toMediaType())).build()
            is Reply.Redirect -> b.code(r.code).message("m").header("Location", r.location).body("".toResponseBody()).build()
            is Reply.Streamed -> b.code(200).message("OK").body(object : ResponseBody() {
                override fun contentType() = "text/plain".toMediaType()
                override fun contentLength() = -1L
                override fun source(): BufferedSource = Buffer().apply { write(ByteArray(r.size.toInt()) { 'a'.code.toByte() }) }
            }).build()
            is Reply.Declared -> b.code(200).message("OK").body(object : ResponseBody() {
                override fun contentType() = "text/plain".toMediaType()
                override fun contentLength() = r.declared
                override fun source(): BufferedSource = Buffer().writeUtf8("tiny")
            }).build()
        }
    }
}
```

`FakeLyricsHttp.kt` (used by every provider test; scripted by URL, no OkHttp):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.HttpUrl

internal class FakeLyricsHttp(private val handler: (HttpUrl) -> HttpResult) : LyricsHttpClient {
    val urls = mutableListOf<HttpUrl>()
    val policies = mutableListOf<HostPolicy>()
    override suspend fun get(url: HttpUrl, hosts: HostPolicy): HttpResult { urls += url; policies += hosts; return handler(url) }
}
```

`HostPolicyTest.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HostPolicyTest {
    private val policy = HostPolicy(setOf("lrclib.net"))

    @Test fun exactHttpsHostOnPort443IsAllowed() {
        assertTrue(policy.allows("https://lrclib.net/api/get?q=1".toHttpUrl()))
        assertTrue(policy.allows("https://LRCLIB.NET/x".toHttpUrl()))
        assertTrue(policy.allows("https://lrclib.net:443/x".toHttpUrl()))
    }

    @Test fun everythingElseIsRefused() {
        for (u in listOf(
            "http://lrclib.net/x", "https://lrclib.net:8443/x", "https://lrclib.net.evil.example/x", "https://api.lrclib.net/x",
            "https://evil.example/x", "https://user:pw@lrclib.net/x", "https://lrclib.net@evil.example/x", "https://xn--lrclib-9xa.net/x",
        )) assertFalse(policy.allows(u.toHttpUrl()), u)
    }

    @Test fun hostSetsAreValidated() {
        assertEquals(setOf("a.example", "b.example"), HostPolicy(setOf("A.example", "b.example")).hosts)
        for (bad in listOf(emptySet(), setOf(""), setOf("*.example"), setOf("a.example/x"), setOf("a.example:443"))) assertFailsWith<IllegalArgumentException> { HostPolicy(bad) }
    }
}
```

`BoundedBodyTest.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BoundedBodyTest {
    private fun response(body: String, length: Long? = null) = Response.Builder().request(Request.Builder().url("https://lrclib.net/").build())
        .protocol(Protocol.HTTP_1_1).code(200).message("OK")
        .body(if (length == null) body.toResponseBody("text/plain".toMediaType()) else object : okhttp3.ResponseBody() {
            override fun contentType() = "text/plain".toMediaType()
            override fun contentLength() = length
            override fun source() = okio.Buffer().writeUtf8(body)
        }).build()

    @Test fun smallBodyIsReadAsUtf8() = assertEquals("héllo", BoundedBody.readText(response("héllo"), 100))
    @Test fun bodyOfExactlyTheCapIsAccepted() = assertEquals("a".repeat(100), BoundedBody.readText(response("a".repeat(100)), 100))
    @Test fun oneByteOverTheCapIsRefused() = assertNull(BoundedBody.readText(response("a".repeat(101)), 100))
    @Test fun aDeclaredLengthOverTheCapIsRefusedWithoutReading() = assertNull(BoundedBody.readText(response("tiny", length = 101), 100))
    @Test fun anUndeclaredLengthIsStillCapped() = assertNull(BoundedBody.readText(response("a".repeat(500), length = -1), 100))
    @Test fun malformedUtf8BecomesReplacementCharactersNotAnException() {
        val bytes = okio.Buffer().write(byteArrayOf(0x61, 0xC3.toByte(), 0x28)).readUtf8()
        assertEquals(3, BoundedBody.readText(response(bytes), 100)!!.length)
    }
}
```

`LyricsUrlsTest.kt` and the endpoint sanity test:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricsUrlsTest {
    @Test fun buildsHttpsUrlsAndEncodesValues() {
        val u = LyricsUrls.build("lrclib.net", "api/get", listOf("track_name" to "AC/DC & Co", "album_name" to null, "duration" to "181"))
        assertEquals("https", u.scheme); assertEquals("lrclib.net", u.host); assertEquals("/api/get", u.encodedPath)
        assertEquals("AC/DC & Co", u.queryParameter("track_name")); assertEquals(null, u.queryParameter("album_name")); assertEquals("181", u.queryParameter("duration"))
        assertTrue("&" !in u.encodedQuery!!.substringAfter("track_name="). substringBefore("&album").replace("%26", ""))
    }

    @Test fun everyEndpointHostIsABareLowercaseHostThePolicyAccepts() {
        val hosts = listOf(
            LrcLibEndpoint.HOST, KuGouEndpoint.SEARCH_HOST, KuGouEndpoint.LYRICS_HOST, BetterLyricsEndpoint.HOST, SimpMusicEndpoint.HOST, YouLyPlusEndpoint.HOST,
        )
        for (h in hosts) { assertEquals(h.lowercase(), h); HostPolicy(setOf(h)) }
        assertEquals(hosts.size, hosts.toSet().size)
    }
}
```

`LyricsHttpTest.kt` (the OkHttp client wraps the fake network; `runBlocking`, not `runTest`, because OkHttp answers on its own threads):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import app.aria.domain.FailureKind
import app.aria.domain.LyricsPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LyricsHttpTest {
    private val lrclib = HostPolicy(setOf("lrclib.net"))
    private val a = "https://lrclib.net/a"
    private fun http(net: Interceptor) = OkLyricsHttp(OkHttpClient.Builder().addInterceptor(net).build())
    private fun get(net: FakeNetwork, url: String, policy: HostPolicy = lrclib) = runBlocking { http(net).get(url.toHttpUrl(), policy) }

    @Test fun aSuccessfulBodyIsReturned() {
        val net = FakeNetwork(mapOf(a to Reply.Ok("{\"x\":1}")))
        assertEquals(HttpResult.Body("{\"x\":1}"), get(net, a)); assertEquals(listOf(a), net.fetched)
    }

    @Test fun onlyAcceptIsSentAndNothingIdentifying() {
        val net = FakeNetwork(); get(net, a)
        assertEquals(setOf("Accept"), net.headerNames.single())
    }

    @Test fun theClientIsHardened() {
        val c = LyricsClients.hardened(OkHttpClient())
        assertFalse(c.followRedirects); assertFalse(c.followSslRedirects); assertTrue(c.cookieJar === CookieJar.NO_COOKIES)
        assertEquals(null, c.cache); assertFalse(c.retryOnConnectionFailure)
        for (t in listOf(c.connectTimeoutMillis, c.readTimeoutMillis, c.writeTimeoutMillis, c.callTimeoutMillis)) assertEquals(4_000, t)
        assertIs<HostGate>(c.interceptors.first())
    }

    @Test fun plainHttpAndForeignHostsAreNeverContacted() {
        for (u in listOf("http://lrclib.net/a", "https://evil.example/a", "https://lrclib.net:8443/a", "https://lrclib.net.evil.example/a")) {
            val net = FakeNetwork()
            assertEquals(HttpResult.Failed(FailureKind.BLOCKED), get(net, u), u); assertEquals(emptyList<String>(), net.fetched, u)
        }
    }

    @Test fun aRedirectOffTheAllowListIsNeverFollowed() {
        for (target in listOf("https://evil.example/b", "http://lrclib.net/b", "https://lrclib.net.evil.example/b", "file:///etc/passwd", "https://lrclib.net:8443/b")) {
            val net = FakeNetwork(mapOf(a to Reply.Redirect(target)))
            assertEquals(HttpResult.Failed(FailureKind.BLOCKED), get(net, a), target); assertEquals(listOf(a), net.fetched, target)
        }
    }

    @Test fun aRedirectWithoutAUsableLocationIsBlocked() {
        val net = FakeNetwork(mapOf(a to Reply.Redirect("")))
        assertEquals(HttpResult.Failed(FailureKind.BLOCKED), get(net, a))
    }

    @Test fun redirectsBetweenAllowedHostsAndRelativeOnesAreFollowed() {
        val both = HostPolicy(setOf("lrclib.net", "lyrics.kugou.com"))
        val net = FakeNetwork(mapOf(a to Reply.Redirect("https://lyrics.kugou.com/b"), "https://lyrics.kugou.com/b" to Reply.Redirect("/c"), "https://lyrics.kugou.com/c" to Reply.Ok("end")))
        assertEquals(HttpResult.Body("end"), get(net, a, both)); assertEquals(listOf(a, "https://lyrics.kugou.com/b", "https://lyrics.kugou.com/c"), net.fetched)
    }

    @Test fun redirectLoopsAndLongChainsAreCut() {
        val net = FakeNetwork(mapOf(a to Reply.Redirect(a)))
        assertEquals(HttpResult.Failed(FailureKind.BLOCKED), get(net, a)); assertEquals(4, net.fetched.size)
    }

    @Test fun statusCodesMapToResults() {
        for (c in listOf(404, 410, 204)) assertEquals(HttpResult.NotFound, get(FakeNetwork(mapOf(a to Reply.Ok("", c))), a), "$c")
        for (c in listOf(400, 403, 429, 500, 503, 304)) assertEquals(HttpResult.Failed(FailureKind.HTTP), get(FakeNetwork(mapOf(a to Reply.Ok("x", c))), a), "$c")
    }

    @Test fun oversizeBodiesAreRefusedBeforeParsing() {
        val cap = LyricsPolicy.MAX_BODY_BYTES.toLong()
        assertEquals(HttpResult.Failed(FailureKind.TOO_LARGE), get(FakeNetwork(mapOf(a to Reply.Declared(cap + 1))), a))
        assertEquals(HttpResult.Failed(FailureKind.TOO_LARGE), get(FakeNetwork(mapOf(a to Reply.Streamed(cap + 1))), a))
        assertIs<HttpResult.Body>(get(FakeNetwork(mapOf(a to Reply.Streamed(cap))), a))
    }

    @Test fun failuresAreMappedToKinds() {
        assertEquals(FailureKind.OFFLINE, kindOf(UnknownHostException())); assertEquals(FailureKind.OFFLINE, kindOf(ConnectException()))
        assertEquals(FailureKind.TIMEOUT, kindOf(SocketTimeoutException())); assertEquals(FailureKind.TIMEOUT, kindOf(java.io.InterruptedIOException("timeout")))
        assertEquals(FailureKind.BLOCKED, kindOf(BlockedException())); assertEquals(FailureKind.UNKNOWN, kindOf(IOException("x")))
        assertEquals("blocked", BlockedException().message)
        val thrower = Interceptor { throw UnknownHostException("lrclib.net") }
        assertEquals(HttpResult.Failed(FailureKind.OFFLINE), runBlocking { http(thrower).get(a.toHttpUrl(), lrclib) })
    }

    @Test fun cancellingTheCoroutineCancelsTheCall() {
        val started = CountDownLatch(1); val sawCancel = AtomicBoolean(false)
        val slow = Interceptor { chain ->
            started.countDown()
            val end = System.nanoTime() + 5_000_000_000L
            while (!chain.call().isCanceled() && System.nanoTime() < end) Thread.sleep(5)
            sawCancel.set(chain.call().isCanceled()); throw IOException("Canceled")
        }
        runBlocking {
            val job = launch(Dispatchers.Default) { http(slow).get(a.toHttpUrl(), lrclib) }
            assertTrue(started.await(2, TimeUnit.SECONDS)); job.cancelAndJoin()
        }
        repeat(100) { if (!sawCancel.get()) Thread.sleep(20) }
        assertTrue(sawCancel.get())
    }
}
```

- [ ] **Step 2:** Push; `:lyrics:test` fails to compile (unresolved `HostPolicy` and the others). Expected: FAIL.
- [ ] **Step 3: Implement.** Delete `Canary.kt`. `HostPolicy.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.HttpUrl

/** An exact host allow-list: https, port 443, no user info, host equal to one entry (no subdomains, no wildcards). */
internal class HostPolicy(hosts: Set<String>) {
    val hosts: Set<String> = hosts.map { it.lowercase() }.toSet()

    init {
        require(this.hosts.isNotEmpty() && this.hosts.all { it.isNotBlank() && '/' !in it && ':' !in it && '*' !in it && '@' !in it }) { "invalid host set" }
    }

    fun allows(url: HttpUrl): Boolean =
        url.isHttps && url.port == 443 && url.host in hosts && url.username.isEmpty() && url.password.isEmpty()
}
```

`BoundedBody.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.Response
import okio.Buffer

internal object BoundedBody {
    /**
     * At most [cap] bytes, decoded as UTF-8 (malformed input becomes replacement characters); null when the body is larger. A declared length over
     * the cap fails without reading; otherwise reading stops once the cap is passed, so a compressed bomb or an endless stream cannot fill memory
     * (OkHttp has already decompressed what this reads).
     */
    fun readText(response: Response, cap: Long): String? {
        if (response.body.contentLength() > cap) return null
        val source = response.body.source()
        val buffer = Buffer()
        while (buffer.size <= cap) { if (source.read(buffer, 8_192L) < 0L) break }
        if (buffer.size > cap) return null
        return buffer.readUtf8()
    }
}
```

`LyricsHttp.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import app.aria.domain.FailureKind
import app.aria.domain.LyricsPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

internal sealed interface HttpResult {
    data class Body(val text: String) : HttpResult
    data object NotFound : HttpResult
    data class Failed(val kind: FailureKind) : HttpResult
}

internal interface LyricsHttpClient {
    /** Never throws except [CancellationException]. [hosts] gates the first request and every redirect hop. */
    suspend fun get(url: HttpUrl, hosts: HostPolicy): HttpResult
}

/** Thrown by [HostGate]. The message is constant: it never carries a URL or host. */
internal class BlockedException : IOException("blocked")

/**
 * Application interceptor: checks the policy before every hop and follows redirects by hand (the client has followRedirects(false)),
 * so no connection is ever opened to a host outside the set. The policy travels on the request as a tag.
 */
internal class HostGate(private val maxHops: Int = 3) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        val policy = request.tag(HostPolicy::class.java) ?: throw BlockedException()
        var hops = 0
        while (true) {
            if (request.method != "GET" || !policy.allows(request.url)) throw BlockedException()
            val response = chain.proceed(request)
            if (response.code !in REDIRECTS) return response
            val target = response.header("Location")?.let { response.request.url.resolve(it) }
            response.close()
            if (target == null || ++hops > maxHops) throw BlockedException()
            request = request.newBuilder().url(target).build()
        }
    }

    private companion object { val REDIRECTS = setOf(301, 302, 303, 307, 308) }
}

internal object LyricsClients {
    private const val TIMEOUT_MS = LyricsPolicy.PROVIDER_TIMEOUT_MS

    /** [base] with redirects, cookies, cache and retries off, 4 s timeouts and the gate as its first interceptor (so no later one can bypass it). */
    fun hardened(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .followRedirects(false).followSslRedirects(false).cookieJar(CookieJar.NO_COOKIES).cache(null).retryOnConnectionFailure(false)
        .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS).readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS).callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .apply { interceptors().add(0, HostGate()) }
        .build()
}

internal fun kindOf(e: Throwable): FailureKind = when (e) {
    is BlockedException -> FailureKind.BLOCKED
    is InterruptedIOException -> FailureKind.TIMEOUT          // includes SocketTimeoutException and the call timeout
    is UnknownHostException, is ConnectException, is NoRouteToHostException -> FailureKind.OFFLINE
    else -> FailureKind.UNKNOWN
}

internal class OkLyricsHttp(base: OkHttpClient = OkHttpClient()) : LyricsHttpClient {
    private val client = LyricsClients.hardened(base)

    override suspend fun get(url: HttpUrl, hosts: HostPolicy): HttpResult {
        val request = Request.Builder().url(url).get().header("Accept", "application/json, text/plain, */*").tag(HostPolicy::class.java, hosts).build()
        return try {
            execute(request)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            HttpResult.Failed(kindOf(e))
        }
    }

    private suspend fun execute(request: Request): HttpResult = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resume(HttpResult.Failed(kindOf(e))) }
            override fun onResponse(call: Call, response: Response) {
                val result = try { response.use(::read) } catch (e: IOException) { HttpResult.Failed(kindOf(e)) } catch (e: RuntimeException) { HttpResult.Failed(FailureKind.UNKNOWN) }
                if (cont.isActive) cont.resume(result)
            }
        })
    }

    private fun read(response: Response): HttpResult {
        val code = response.code
        if (code == 404 || code == 410 || code == 204) return HttpResult.NotFound
        if (code !in 200..299) return HttpResult.Failed(FailureKind.HTTP)
        val text = BoundedBody.readText(response, LyricsPolicy.MAX_BODY_BYTES.toLong()) ?: return HttpResult.Failed(FailureKind.TOO_LARGE)
        return HttpResult.Body(text)
    }
}
```

`ProviderEndpoints.kt` (**every value is an UNVERIFIED candidate written from memory; Task 8's capture confirms or corrects them, one provider at a time**):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.http

import okhttp3.HttpUrl

// Every constant below is a candidate written from memory. UNVERIFIED: no reference app was available in the sandbox and no repo document records a
// lyrics endpoint. The maintainer-run capture (scripts/capture-lyrics-fixtures) confirms or corrects them. Hosts are bare names; the policy adds https and 443.

internal object LyricsUrls {
    fun build(host: String, path: String, params: List<Pair<String, String?>> = emptyList()): HttpUrl =
        HttpUrl.Builder().scheme("https").host(host).addPathSegments(path)
            .apply { for ((k, v) in params) if (v != null) addQueryParameter(k, v) }.build()
}

internal object LrcLibEndpoint {
    const val HOST = "lrclib.net"
    const val GET_PATH = "api/get"
    const val SEARCH_PATH = "api/search"
}

internal object KuGouEndpoint {
    const val SEARCH_HOST = "mobileservice.kugou.com"
    const val SEARCH_PATH = "api/v3/search/song"
    const val LYRICS_HOST = "lyrics.kugou.com"
    const val CANDIDATES_PATH = "search"
    const val DOWNLOAD_PATH = "download"
}

internal object BetterLyricsEndpoint {
    const val HOST = "lyrics-api.boidu.dev"
    const val PATH = "getLyrics"
}

internal object SimpMusicEndpoint {
    const val HOST = "api-lyrics.simpmusic.org"
    const val PATH = "v1"
}

internal object YouLyPlusEndpoint {
    const val HOST = "lyricsplus.prjktla.workers.dev"
    const val PATH = "v2/lyrics/get"
}
```

If `HttpUrl.Builder.addPathSegments(String)` does not compile (the spike read the pinned tag), split the path on `/` and call `addPathSegment` per part.
- [ ] **Step 4:** Push; `verify` green (`:lyrics:test`, `check-lyrics-imports.sh`, `check-provider-records.py`: the five hosts appear backticked in the records written in Task 2). Expected: PASS. If a test is wrong (for example the exact hop count of the loop test, 4 fetches = the first request plus three redirects) fix the expectation and say so in the commit.
- [ ] **Step 5: Commit** `feat(lyrics): hardened HTTP client with host allow-list, redirect gate and bounded body; remove canary`.

---

### Task 8: Provider adapters part 1: LRCLIB and the YouTube Music adapter

Slice 1. The two providers that ship ON in the first build (ADR-0004). `LrcLibProvider` lives in `:lyrics` and talks only through the Task 7 client. `YouTubeMusicLyricsProvider` lives in `:app` (`di/lyrics`, stress decision 5): it bridges `YouTube.next` / `timedLyrics` / `lyrics` through a small interface, so `:lyrics` never imports `:innertube` (a test enforces it). **This supersedes** the File Structure line `innertube/.../adapter/YouTubeLyricsSource.kt` and deviation (3) in Global Constraints: no `:innertube` file is added. **Every LRCLIB request and response detail below is an UNVERIFIED candidate**: no LRCLIB documentation is in this repository (`docs/providers/lrclib.md` records only the host and says the rest is unverified), so the request shape is recorded as "to be confirmed from the maintainer-run capture" and the tests run against hand-written `*.unverified.json` fixtures with invented text ("la la la"). No real lyric text is committed anywhere in this task.

**Files:**
- Create: `lyrics/src/main/kotlin/app/aria/lyrics/provider/ProviderSupport.kt`, `LrcLibProvider.kt`, `LyricsProviderFactory.kt`
- Create (app): `app/src/main/kotlin/app/aria/music/di/lyrics/YouTubeLyricsBridge.kt`, `YouTubeMusicLyricsProvider.kt`; `app/src/main/kotlin/app/aria/music/di/LyricsModule.kt`
- Create (fixtures): `lyrics/src/test/resources/fixtures/lrclib.synced.unverified.json`, `lrclib.plain.unverified.json`, `lrclib.instrumental.unverified.json`, `lrclib.empty.unverified.json`
- Modify: `lyrics/src/test/resources/fixtures/CAPTURE.md`, `docs/providers/lrclib.md`, `docs/providers/youtube-music.md`
- Test: `lyrics/src/test/kotlin/app/aria/lyrics/provider/ProviderSupportTest.kt`, `LrcLibProviderTest.kt`, `LyricsProviderFactoryTest.kt`; `lyrics/src/test/kotlin/app/aria/lyrics/LyricsModuleBoundaryTest.kt`; `app/src/test/kotlin/app/aria/music/di/lyrics/YouTubeMusicLyricsProviderTest.kt`, `InnerTubeLyricsBridgeTest.kt`, `YouTubeLyricsSourceHygieneTest.kt`; `app/src/test/kotlin/app/aria/music/di/LyricsModuleTest.kt`

**Interfaces:**
- Consumes: `LyricsProvider`, `LyricsRequest`, `LyricsResult`, `Lyrics`, `SyncKind`, `FailureKind`, `LyricsPolicy`, `LyricsProviderIds`, `TrackId`, `TrackSource` (Task 1); `LyricsParsers`, `ParseResult` (Tasks 3 and 4); `LyricsHttpClient`, `OkLyricsHttp`, `HttpResult`, `HostPolicy`, `LyricsUrls`, `LrcLibEndpoint`, `FakeLyricsHttp`, `FakeNetwork` (Task 7); `YouTube.next`, `YouTube.timedLyrics`, `YouTube.lyrics`, `NextResult.lyricsEndpoint` (`:innertube`, existing).
- Produces:

```kotlin
// :lyrics, package app.aria.lyrics.provider
internal enum class DurationMatch { MATCH, UNVERIFIED, MISMATCH }
internal object ProviderSupport {
    const val MAX_LABEL_CHARS = 200
    fun durationMatch(trackMs: Long?, providerMs: Long?): DurationMatch   // shared by every provider that has a duration
    fun secondsToMs(seconds: Double?): Long?
    fun label(s: String?): String?                                         // control characters removed, trimmed, at most 200 chars, null when empty
}
internal fun JsonObject.string(key: String): String?   // also number(key): Double?, bool(key): Boolean?
internal class LrcLibProvider(http: LyricsHttpClient, hosts: HostPolicy = HostPolicy(setOf(LrcLibEndpoint.HOST))) : LyricsProvider
/** The only public way to get an adapter out of `:lyrics` (the adapters and the HTTP client stay internal; no OkHttp type crosses the module boundary). */
class LyricsProviderFactory internal constructor(http: LyricsHttpClient) {
    fun lrcLib(): LyricsProvider
    companion object { fun create(): LyricsProviderFactory }
}

// :app, package app.aria.music.di.lyrics
data class YouTubeLyricsPayload(val timedLrc: String?, val plainText: String?)
interface YouTubeLyricsBridge { suspend fun fetch(videoId: String): Result<YouTubeLyricsPayload> }
class InnerTubeLyricsBridge(next, timedLyrics, lyrics: suspend lambdas defaulting to YouTube.*) : YouTubeLyricsBridge
class YouTubeMusicLyricsProvider(bridge: YouTubeLyricsBridge) : LyricsProvider   // id "youtube-music", matchesByTrackId = true

// :app, package app.aria.music.di: Hilt object LyricsModule
//   providerFactory(): LyricsProviderFactory   youTubeLyricsBridge(): YouTubeLyricsBridge
//   lrcLib(f): LyricsProvider  and  youTubeMusic(b): LyricsProvider, both @IntoSet @Singleton
```

The `Set<LyricsProvider>` multibinding is what `DefaultLyricsRepository`'s wiring (repository slice, Tasks 13 to 15) injects (as `Set<@JvmSuppressWildcards LyricsProvider>`); each of Tasks 9 to 11 adds one `@IntoSet` function for its provider.

**Acceptance Criteria:**
- LRCLIB request: one GET to `https://lrclib.net/api/get` with `track_name`, `artist_name` (primary artist), `album_name` (omitted when unknown or blank) and `duration` (whole seconds, omitted when unknown), each value at most 200 characters with control characters removed; sent through `HostPolicy(setOf("lrclib.net"))`; a blank title or artist sends nothing and answers `NotFound`. **UNVERIFIED candidate.**
- LRCLIB mapping (all pinned by tests): HTTP 404 (and 410, 204) -> `NotFound`; 429, any 5xx -> `Failed(HTTP)`; call timeout -> `Failed(TIMEOUT)`; no network -> `Failed(OFFLINE)`; foreign redirect -> `Failed(BLOCKED)`; body over 512 KiB -> `Failed(TOO_LARGE)`; a body that is not a JSON object -> `Failed(MALFORMED)`; `instrumental: true`, or neither `syncedLyrics` nor `plainLyrics` usable -> `NotFound`; `syncedLyrics` goes through `LyricsParsers.parse` (LINE, WORD or, when it has no time tags, PLAIN); when it is unusable the `plainLyrics` field is tried through `LyricsParsers.fromStored(SyncKind.PLAIN, ...)`; when nothing parses the first parser failure is returned; a `CancellationException` is rethrown and never turned into a result.
- Duration rule (`ProviderSupport.durationMatch`, shared): both durations known and positive and within +-3,000 ms (inclusive) -> `MATCH`; farther apart -> `MISMATCH`, which LRCLIB answers as `NotFound`; either unknown -> `UNVERIFIED`, which gives `Lyrics.unverifiedMatch = true`. Matched title, artist and duration are copied onto `Lyrics` (cleaned by `label`).
- YouTube Music: only for `TrackSource.YOUTUBE` ids (others -> `NotFound` without calling the bridge); the video id goes only to `YouTube.next` (to find the lyrics tab) and then `YouTube.timedLyrics`, falling back to `YouTube.lyrics`; the result is LINE (parsed LRC) or PLAIN, never WORD (word tags are dropped to LINE); `unverifiedMatch = false` and no duration check (`matchesByTrackId = true`); no lyrics -> `NotFound`; a failed call is `Failed(kind)` (never `NotFound`, so an error is never cached as "no lyrics"); `Result.failure(CancellationException)` from `runCatching`-based innertube calls is rethrown. Nothing in `di/lyrics` logs (a source-scan test fails on `Timber`, `Log.`, `println`, `System.out/err`, `printStackTrace`).
- `:lyrics` imports only `app.aria.domain`, `app.aria.core` and its own package, and its `build.gradle.kts` depends on `:domain` and `:core` only (`LyricsModuleBoundaryTest`, in addition to `scripts/check-lyrics-imports.sh`).
- `LyricsModule` provides both providers into a `Set<LyricsProvider>` and the unit test calls its functions directly (no Hilt runtime).

- [ ] **Step 1: Fixtures and failing `:lyrics` tests.** Fixtures (invented text only; each contains the token `UNVERIFIED`, is far below 4,096 bytes and has no line over 300 characters, as `check-lyrics-fixtures.py` requires). `lrclib.synced.unverified.json`:

```json
{
  "_status": "UNVERIFIED hand-written sample, not a capture",
  "id": 1,
  "trackName": "Synthetic Song",
  "artistName": "Synthetic Artist",
  "albumName": "Synthetic Album",
  "duration": 180.4,
  "instrumental": false,
  "plainLyrics": "la la la\nna na na",
  "syncedLyrics": "[00:01.00]la la la\n[00:03.50]na na na"
}
```

`lrclib.plain.unverified.json`: the same object with `"id": 2`, `"syncedLyrics": null`. `lrclib.instrumental.unverified.json`: `"id": 3`, `"instrumental": true`, `"plainLyrics": null`, `"syncedLyrics": null`. `lrclib.empty.unverified.json`: `"id": 4`, `"instrumental": false`, `"plainLyrics": ""`, `"syncedLyrics": "   "`. (All four keep the `_status`, `trackName`, `artistName`, `albumName` and `duration` lines.)

`ProviderSupportTest.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProviderSupportTest {
    @Test fun withinThreeSecondsEitherWayMatches() {
        assertEquals(DurationMatch.MATCH, ProviderSupport.durationMatch(180_000L, 180_000L))
        assertEquals(DurationMatch.MATCH, ProviderSupport.durationMatch(180_000L, 183_000L))
        assertEquals(DurationMatch.MATCH, ProviderSupport.durationMatch(180_000L, 177_000L))
    }

    @Test fun beyondThreeSecondsIsAMismatch() {
        assertEquals(DurationMatch.MISMATCH, ProviderSupport.durationMatch(180_000L, 183_001L))
        assertEquals(DurationMatch.MISMATCH, ProviderSupport.durationMatch(180_000L, 176_999L))
        assertEquals(DurationMatch.MISMATCH, ProviderSupport.durationMatch(60_000L, 240_000L))
    }

    @Test fun anUnknownOrNonPositiveDurationCannotBeChecked() {
        assertEquals(DurationMatch.UNVERIFIED, ProviderSupport.durationMatch(null, 180_000L))
        assertEquals(DurationMatch.UNVERIFIED, ProviderSupport.durationMatch(180_000L, null))
        assertEquals(DurationMatch.UNVERIFIED, ProviderSupport.durationMatch(null, null))
        assertEquals(DurationMatch.UNVERIFIED, ProviderSupport.durationMatch(0L, 180_000L))
        assertEquals(DurationMatch.UNVERIFIED, ProviderSupport.durationMatch(180_000L, -5L))
    }

    @Test fun secondsBecomeMillisecondsOnlyWhenSane() {
        assertEquals(180_400L, ProviderSupport.secondsToMs(180.4))
        assertEquals(0L, ProviderSupport.secondsToMs(0.0))
        assertNull(ProviderSupport.secondsToMs(null))
        assertNull(ProviderSupport.secondsToMs(-1.0))
        assertNull(ProviderSupport.secondsToMs(Double.NaN))
        assertNull(ProviderSupport.secondsToMs(Double.POSITIVE_INFINITY))
        assertNull(ProviderSupport.secondsToMs(1.0e12))
    }

    @Test fun labelsAreCleanedAndBounded() {
        assertEquals("Songx", ProviderSupport.label("  Song\u0000x \n"))
        assertNull(ProviderSupport.label(null))
        assertNull(ProviderSupport.label("   \u0007 "))
        assertEquals(200, ProviderSupport.label("a".repeat(500))!!.length)
    }
}
```

`LrcLibProviderTest.kt` (every mapping branch; the first group uses `FakeLyricsHttp`, the second drives the real `OkLyricsHttp` over `FakeNetwork` so that the status-code, timeout, redirect and size-cap branches are the production ones; `runBlocking` there because OkHttp answers on its own threads):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.provider

import app.aria.domain.FailureKind
import app.aria.domain.LyricsPolicy
import app.aria.domain.LyricsRequest
import app.aria.domain.LyricsResult
import app.aria.domain.SyncKind
import app.aria.domain.TrackId
import app.aria.lyrics.http.FakeLyricsHttp
import app.aria.lyrics.http.FakeNetwork
import app.aria.lyrics.http.HttpResult
import app.aria.lyrics.http.OkLyricsHttp
import app.aria.lyrics.http.Reply
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LrcLibProviderTest {
    private val request = LyricsRequest(TrackId.youtube("dQw4w9WgXcQ"), "Synthetic Song", listOf("Synthetic Artist", "Other Artist"), "Synthetic Album", 180_000L)

    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/fixtures/$name")) { "missing fixture $name" }.use { it.readBytes().toString(Charsets.UTF_8) }

    /** A small LRCLIB-shaped answer with invented text. UNVERIFIED shape. */
    private fun body(synced: String? = null, plain: String? = null, instrumental: Boolean = false, duration: Double? = 180.0): String = buildJsonObject {
        put("trackName", "Synthetic Song")
        put("artistName", "Synthetic Artist")
        put("instrumental", instrumental)
        if (duration != null) put("duration", duration)
        put("syncedLyrics", synced)
        put("plainLyrics", plain)
    }.toString()

    private fun serving(text: String) = FakeLyricsHttp { HttpResult.Body(text) }
    private suspend fun fetch(text: String, r: LyricsRequest = request) = LrcLibProvider(serving(text)).fetch(r)
    private fun found(r: LyricsResult) = assertIs<LyricsResult.Found>(r).lyrics

    // ---- found, instrumental, empty ----

    @Test fun aSyncedAnswerIsFoundAsLineLyrics() = runTest {
        val l = found(fetch(fixture("lrclib.synced.unverified.json")))
        assertEquals(SyncKind.LINE, l.syncKind)
        assertEquals(listOf("la la la", "na na na"), l.lines.map { it.text })
        assertEquals(listOf(1_000L, 3_500L), l.lines.map { it.startMs })
        assertEquals("la la la\nna na na", l.plain)
        assertEquals("lrclib", l.providerId)
        assertEquals("Synthetic Song", l.matchedTitle)
        assertEquals("Synthetic Artist", l.matchedArtist)
        assertEquals(180_400L, l.matchedDurationMs)
        assertFalse(l.unverifiedMatch)
        assertNull(l.translation)
    }

    @Test fun aPlainOnlyAnswerIsFoundAsPlainLyrics() = runTest {
        val l = found(fetch(fixture("lrclib.plain.unverified.json")))
        assertEquals(SyncKind.PLAIN, l.syncKind)
        assertEquals(listOf("la la la", "na na na"), l.lines.map { it.text })
        assertEquals("la la la\nna na na", l.plain)
    }

    @Test fun aSyncedFieldWithoutTimeTagsIsStillUsableAsPlain() = runTest {
        val l = found(fetch(body(synced = "la la\nna na")))
        assertEquals(SyncKind.PLAIN, l.syncKind)
        assertEquals(listOf("la la", "na na"), l.lines.map { it.text })
    }

    @Test fun instrumentalAndEmptyAnswersAreNotFound() = runTest {
        assertEquals(LyricsResult.NotFound, fetch(fixture("lrclib.instrumental.unverified.json")))
        assertEquals(LyricsResult.NotFound, fetch(fixture("lrclib.empty.unverified.json")))
        assertEquals(LyricsResult.NotFound, fetch(body(synced = "la", plain = "la", instrumental = true)))
        assertEquals(LyricsResult.NotFound, fetch("{}"))
        assertEquals(LyricsResult.NotFound, fetch("""{"syncedLyrics": 5, "plainLyrics": {"a": 1}}"""))
    }

    @Test fun anUnusableSyncedFieldFallsBackToPlainAndOtherwiseFails() = runTest {
        val tooLong = "[00:01.00]" + "a".repeat(LyricsPolicy.MAX_LINE_CHARS + 1)
        val l = found(fetch(body(synced = tooLong, plain = "la la")))
        assertEquals(SyncKind.PLAIN, l.syncKind)
        assertEquals(listOf("la la"), l.lines.map { it.text })
        assertEquals(LyricsResult.Failed(FailureKind.MALFORMED), fetch(body(synced = tooLong)))
    }

    // ---- duration rule ----

    @Test fun theDurationToleranceIsPlusOrMinusThreeSeconds() = runTest {
        val sample = fixture("lrclib.synced.unverified.json")   // 180.4 s
        assertIs<LyricsResult.Found>(fetch(sample, request.copy(durationMs = 183_400L)))
        assertIs<LyricsResult.Found>(fetch(sample, request.copy(durationMs = 177_400L)))
        assertEquals(LyricsResult.NotFound, fetch(sample, request.copy(durationMs = 183_401L)))
        assertEquals(LyricsResult.NotFound, fetch(sample, request.copy(durationMs = 190_000L)))
    }

    @Test fun anUnknownDurationOnEitherSideMarksTheMatchUnverified() = runTest {
        assertTrue(found(fetch(fixture("lrclib.synced.unverified.json"), request.copy(durationMs = null))).unverifiedMatch)
        val noDuration = found(fetch(body(plain = "la", duration = null)))
        assertTrue(noDuration.unverifiedMatch)
        assertNull(noDuration.matchedDurationMs)
    }

    // ---- request shape (UNVERIFIED candidate) ----

    @Test fun theRequestCarriesTitleArtistAlbumAndRoundedSecondsOnTheAllowedHost() = runTest {
        val http = serving(body(plain = "la"))
        LrcLibProvider(http).fetch(request.copy(durationMs = 180_600L))
        val u = http.urls.single()
        assertEquals("https", u.scheme)
        assertEquals("lrclib.net", u.host)
        assertEquals("/api/get", u.encodedPath)
        assertEquals("Synthetic Song", u.queryParameter("track_name"))
        assertEquals("Synthetic Artist", u.queryParameter("artist_name"))
        assertEquals("Synthetic Album", u.queryParameter("album_name"))
        assertEquals("181", u.queryParameter("duration"))
        assertTrue(http.policies.single().allows(u))
        assertEquals(setOf("lrclib.net"), http.policies.single().hosts)
    }

    @Test fun unknownAlbumAndDurationAreOmittedAndLongValuesBounded() = runTest {
        val http = serving(body(plain = "la"))
        LrcLibProvider(http).fetch(request.copy(title = "t".repeat(500), album = "  ", durationMs = null))
        val u = http.urls.single()
        assertEquals(setOf("track_name", "artist_name"), u.queryParameterNames)
        assertEquals(200, u.queryParameter("track_name")!!.length)
    }

    @Test fun aBlankTitleOrArtistSendsNothing() = runTest {
        val http = serving(body(plain = "la"))
        assertEquals(LyricsResult.NotFound, LrcLibProvider(http).fetch(request.copy(title = "  ")))
        assertEquals(LyricsResult.NotFound, LrcLibProvider(http).fetch(request.copy(artists = emptyList())))
        assertEquals(LyricsResult.NotFound, LrcLibProvider(http).fetch(request.copy(artists = listOf("\u0000"))))
        assertTrue(http.urls.isEmpty())
    }

    // ---- malformed bodies and pass-through of client results ----

    @Test fun bodiesThatAreNotAJsonObjectAreMalformed() = runTest {
        for (text in listOf("{not json", "[1, 2]", "\"x\"", "", "null", "<html>")) {
            assertEquals(LyricsResult.Failed(FailureKind.MALFORMED), fetch(text), text)
        }
    }

    @Test fun clientResultsAreMappedOneToOne() = runTest {
        assertEquals(LyricsResult.NotFound, LrcLibProvider(FakeLyricsHttp { HttpResult.NotFound }).fetch(request))
        for (kind in FailureKind.entries) {
            assertEquals(LyricsResult.Failed(kind), LrcLibProvider(FakeLyricsHttp { HttpResult.Failed(kind) }).fetch(request), "$kind")
        }
    }

    @Test fun cancellationIsRethrownNotReturned() = runTest {
        val provider = LrcLibProvider(FakeLyricsHttp { throw CancellationException("cancelled") })
        assertFailsWith<CancellationException> { provider.fetch(request) }
    }

    @Test fun theProviderIdentifiesItselfAndDoesNotMatchByTrackId() {
        val p = LrcLibProvider(serving("{}"))
        assertEquals("lrclib", p.id)
        assertFalse(p.matchesByTrackId)
    }

    // ---- the production client underneath: status codes, timeouts, redirects, size cap ----

    private class Answer(private val reply: Reply) : Interceptor {
        override fun intercept(chain: Interceptor.Chain) = FakeNetwork(mapOf(chain.request().url.toString() to reply)).intercept(chain)
    }

    private fun real(interceptor: Interceptor) = LrcLibProvider(OkLyricsHttp(OkHttpClient.Builder().addInterceptor(interceptor).build()))
    private fun answer(reply: Reply) = runBlocking { real(Answer(reply)).fetch(request) }

    @Test fun http404IsNotFound() {
        for (code in listOf(404, 410, 204)) assertEquals(LyricsResult.NotFound, answer(Reply.Ok("", code)), "$code")
    }

    @Test fun http429AndServerErrorsAreFailures() {
        for (code in listOf(429, 500, 502, 503)) assertEquals(LyricsResult.Failed(FailureKind.HTTP), answer(Reply.Ok("x", code)), "$code")
    }

    @Test fun aTimeoutAndNoNetworkAreFailuresOfTheirOwnKind() {
        val timeout = Interceptor { throw SocketTimeoutException("timeout") }
        val offline = Interceptor { throw UnknownHostException("lrclib.net") }
        assertEquals(LyricsResult.Failed(FailureKind.TIMEOUT), runBlocking { real(timeout).fetch(request) })
        assertEquals(LyricsResult.Failed(FailureKind.OFFLINE), runBlocking { real(offline).fetch(request) })
    }

    @Test fun aRedirectOffTheAllowListIsBlocked() {
        assertEquals(LyricsResult.Failed(FailureKind.BLOCKED), answer(Reply.Redirect("https://evil.example/x")))
    }

    @Test fun aBodyOverTheSizeCapIsTooLargeBeforeAnyParsing() {
        val cap = LyricsPolicy.MAX_BODY_BYTES.toLong()
        assertEquals(LyricsResult.Failed(FailureKind.TOO_LARGE), answer(Reply.Streamed(cap + 1)))
        assertEquals(LyricsResult.Failed(FailureKind.TOO_LARGE), answer(Reply.Declared(cap + 1)))
    }

    @Test fun aGoodBodyThroughTheRealClientIsFound() {
        val l = found(answer(Reply.Ok(fixture("lrclib.synced.unverified.json"))))
        assertEquals(SyncKind.LINE, l.syncKind)
    }
}
```

`LyricsProviderFactoryTest.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.provider

import app.aria.domain.LyricsProviderIds
import app.aria.lyrics.http.FakeLyricsHttp
import app.aria.lyrics.http.HttpResult
import kotlin.test.Test
import kotlin.test.assertEquals

class LyricsProviderFactoryTest {
    @Test fun theFactoryBuildsTheLrcLibAdapter() {
        assertEquals(LyricsProviderIds.LRCLIB, LyricsProviderFactory(FakeLyricsHttp { HttpResult.NotFound }).lrcLib().id)
    }

    @Test fun theDefaultFactoryNeedsNoNetworkToBeBuilt() {
        assertEquals(LyricsProviderIds.LRCLIB, LyricsProviderFactory.create().lrcLib().id)
    }
}
```

`LyricsModuleBoundaryTest.kt` (the module directory is the test working directory under Gradle; the test fails loudly if it is not). The names are assembled from parts so this file does not contain the strings `scripts/check-lyrics-imports.sh` greps for:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricsModuleBoundaryTest {
    private val root = "app.aria."
    private val forbidden = listOf("data", "innertube", "playback", "music", "designsystem")
    private val allowed = listOf("domain", "core", "lyrics")

    private fun violations(source: String): List<String> {
        val imports = Regex("""^\s*import\s+(app\.aria\.[\w.]+)""", RegexOption.MULTILINE).findAll(source).map { it.groupValues[1] }
        val badImports = imports.filter { imp -> allowed.none { imp.startsWith("$root$it.") } }.toList()
        val badMentions = forbidden.filter { Regex(Regex.escape("$root$it") + """\b""").containsMatchIn(source) }.map { "$root$it" }
        return (badImports + badMentions).distinct()
    }

    private fun kotlinFiles(dir: String) = File(dir).walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    @Test fun noSourceFileReachesOutsideDomainCoreAndItself() {
        val files = kotlinFiles("src/main/kotlin") + kotlinFiles("src/test/kotlin")
        assertTrue(files.size > 10, "run from the :lyrics module directory; found ${files.size} files")
        val bad = files.associate { it.path to violations(it.readText()) }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap(), bad)
    }

    @Test fun theBuildFileDependsOnNothingButDomainAndCore() {
        val text = File("build.gradle.kts").readText()
        assertTrue("project(\":domain\")" in text)
        for (m in forbidden + "app") assertTrue("project(\":$m\")" !in text, m)
    }

    @Test fun theCheckerItselfCatchesViolationsAndAllowsTheRest() {
        val bad = violations("import ${root}innertube.YouTube\nimport ${root}domain.TrackId\n")
        assertTrue(bad.any { it.startsWith("${root}innertube") }, "$bad")
        assertEquals(emptyList(), violations("import ${root}domain.TrackId\nimport ${root}core.Foo\nimport ${root}lyrics.parse.LyricsParsers\n"))
        assertTrue(violations("val x = \"${root}data.Thing\"").isNotEmpty())
    }
}
```

- [ ] **Step 2:** Push; `:lyrics:test` fails to compile (`LrcLibProvider`, `ProviderSupport`, `DurationMatch`, `LyricsProviderFactory` unresolved). Expected: FAIL.
- [ ] **Step 3: Implement `:lyrics`.** `ProviderSupport.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.provider

import app.aria.domain.LyricsPolicy
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.abs

/** Result of comparing the track's duration with the one a provider reports (spec, stress decision 2). */
internal enum class DurationMatch { MATCH, UNVERIFIED, MISMATCH }

internal object ProviderSupport {
    const val MAX_LABEL_CHARS = 200

    /** Both known and positive: within +-[LyricsPolicy.DURATION_TOLERANCE_MS] (inclusive) is a match, anything else a mismatch. Otherwise it cannot be checked. */
    fun durationMatch(trackMs: Long?, providerMs: Long?): DurationMatch = when {
        trackMs == null || providerMs == null || trackMs <= 0L || providerMs <= 0L -> DurationMatch.UNVERIFIED
        abs(trackMs - providerMs) <= LyricsPolicy.DURATION_TOLERANCE_MS -> DurationMatch.MATCH
        else -> DurationMatch.MISMATCH
    }

    /** Seconds as a provider reports them (possibly fractional), as milliseconds; null for anything not finite, negative or implausibly large (over about 11 days). */
    fun secondsToMs(seconds: Double?): Long? =
        seconds?.takeIf { it.isFinite() && it in 0.0..1.0e6 }?.let { Math.round(it * 1_000.0) }

    /** Provider-supplied or track text that is sent or displayed as a short label: control characters removed, trimmed, bounded; null when nothing is left. */
    fun label(s: String?): String? =
        s?.filterNot { it.isISOControl() }?.trim()?.take(MAX_LABEL_CHARS)?.takeIf { it.isNotEmpty() }
}

/** A string field, only when the JSON value really is a string (a number, object or null gives null). */
internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull
```

`LrcLibProvider.kt` (**UNVERIFIED**: the path and the field names are the candidates in `ProviderEndpoints.kt` and `docs/providers/lrclib.md`; the capture decides):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.provider

import app.aria.domain.FailureKind
import app.aria.domain.Lyrics
import app.aria.domain.LyricsProvider
import app.aria.domain.LyricsProviderIds
import app.aria.domain.LyricsRequest
import app.aria.domain.LyricsResult
import app.aria.domain.SyncKind
import app.aria.lyrics.http.HostPolicy
import app.aria.lyrics.http.HttpResult
import app.aria.lyrics.http.LrcLibEndpoint
import app.aria.lyrics.http.LyricsHttpClient
import app.aria.lyrics.http.LyricsUrls
import app.aria.lyrics.parse.LyricsParsers
import app.aria.lyrics.parse.ParseResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * LRCLIB: one GET by title, primary artist, album and whole-second duration. UNVERIFIED candidate shape (see docs/providers/lrclib.md);
 * the host and path live in ProviderEndpoints.kt. Nothing here logs: not the URL, not the title, not the text.
 */
internal class LrcLibProvider(
    private val http: LyricsHttpClient,
    private val hosts: HostPolicy = HostPolicy(setOf(LrcLibEndpoint.HOST)),
) : LyricsProvider {
    override val id: String = LyricsProviderIds.LRCLIB

    override suspend fun fetch(request: LyricsRequest): LyricsResult {
        val title = ProviderSupport.label(request.title) ?: return LyricsResult.NotFound
        val artist = ProviderSupport.label(request.primaryArtist) ?: return LyricsResult.NotFound
        val url = LyricsUrls.build(
            LrcLibEndpoint.HOST, LrcLibEndpoint.GET_PATH,
            listOf(
                "track_name" to title,
                "artist_name" to artist,
                "album_name" to ProviderSupport.label(request.album),
                "duration" to request.durationSeconds?.takeIf { it > 0L }?.toString(),
            ),
        )
        return when (val r = http.get(url, hosts)) {
            HttpResult.NotFound -> LyricsResult.NotFound
            is HttpResult.Failed -> LyricsResult.Failed(r.kind)
            is HttpResult.Body -> try {
                map(r.text, request)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LyricsResult.Failed(FailureKind.MALFORMED)      // includes SerializationException from the JSON reader
            }
        }
    }

    private fun map(text: String, request: LyricsRequest): LyricsResult {
        val obj = Json.parseToJsonElement(text) as? JsonObject ?: return LyricsResult.Failed(FailureKind.MALFORMED)
        if (obj.bool("instrumental") == true) return LyricsResult.NotFound
        val providerMs = ProviderSupport.secondsToMs(obj.number("duration"))
        val match = ProviderSupport.durationMatch(request.durationMs, providerMs)
        if (match == DurationMatch.MISMATCH) return LyricsResult.NotFound
        val synced = obj.string("syncedLyrics")?.takeIf { it.isNotBlank() }
        val plain = obj.string("plainLyrics")?.takeIf { it.isNotBlank() }
        if (synced == null && plain == null) return LyricsResult.NotFound
        var firstBad: FailureKind? = null
        val attempts = listOf<() -> ParseResult?>(
            { synced?.let { LyricsParsers.parse(it, request.durationMs) } },
            // PLAIN is read by the plain-text parser behind the facade; the field holds no time tags.
            { plain?.let { LyricsParsers.fromStored(SyncKind.PLAIN, it, request.durationMs) } },
        )
        for (attempt in attempts) {
            when (val r = attempt()) {
                is ParseResult.Ok -> if (r.lines.isNotEmpty()) {
                    return LyricsResult.Found(
                        Lyrics(
                            syncKind = r.kind,
                            lines = r.lines,
                            plain = LyricsParsers.plainText(r.lines),
                            translation = null,
                            providerId = id,
                            matchedTitle = ProviderSupport.label(obj.string("trackName")),
                            matchedArtist = ProviderSupport.label(obj.string("artistName")),
                            matchedDurationMs = providerMs,
                            unverifiedMatch = match == DurationMatch.UNVERIFIED,
                        ),
                    )
                }
                is ParseResult.Bad -> if (firstBad == null) firstBad = r.reason
                null -> Unit
            }
        }
        return firstBad?.let { LyricsResult.Failed(it) } ?: LyricsResult.NotFound
    }
}
```

`LyricsProviderFactory.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.lyrics.provider

import app.aria.domain.LyricsProvider
import app.aria.lyrics.http.LyricsHttpClient
import app.aria.lyrics.http.OkLyricsHttp

/** The only public door to the adapters: the adapters, the client and every OkHttp type stay internal to `:lyrics`. One client is shared by all adapters. */
class LyricsProviderFactory internal constructor(private val http: LyricsHttpClient) {
    fun lrcLib(): LyricsProvider = LrcLibProvider(http)

    companion object {
        fun create(): LyricsProviderFactory = LyricsProviderFactory(OkLyricsHttp())
    }
}
```

`CAPTURE.md` (append; the capture script of the File Structure is not part of this task): `## LRCLIB` "Not captured yet, so every `lrclib.*.unverified.json` is a hand-written guess. The maintainer sends one request per case with `curl -sS -i 'https://lrclib.net/api/get?track_name=<title>&artist_name=<artist>&album_name=<album>&duration=<seconds>'` (cases: a synced hit, a plain-only hit, an instrumental hit, a 404). Confirm: the status codes (200 found, 404 none), the parameter names, whether `album_name` and `duration` may be left out, and the field names and types `trackName`, `artistName`, `albumName`, `duration` (seconds, number), `instrumental`, `plainLyrics`, `syncedLyrics`. Save outside the repository, replace every lyric string with invented text such as `la la`, add `\"_status\": \"REDACTED capture\"`, commit as `lrclib.<case>.captured.json`, add `providers.lrclib` to `manifest.json` and delete the matching `*.unverified.json`. If a name or path differs, fix `LrcLibProvider` and `ProviderEndpoints.kt` in the same commit."
- [ ] **Step 4: Failing `:app` tests.** `YouTubeMusicLyricsProviderTest.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di.lyrics

import app.aria.domain.FailureKind
import app.aria.domain.LyricsPolicy
import app.aria.domain.LyricsRequest
import app.aria.domain.LyricsResult
import app.aria.domain.SyncKind
import app.aria.domain.TrackId
import app.aria.domain.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YouTubeMusicLyricsProviderTest {
    private val request = LyricsRequest(TrackId.youtube("dQw4w9WgXcQ"), "Synthetic Song", listOf("Synthetic Artist"), null, 180_000L)

    private class FakeBridge(private val answer: suspend (String) -> Result<YouTubeLyricsPayload>) : YouTubeLyricsBridge {
        val ids = mutableListOf<String>()
        override suspend fun fetch(videoId: String): Result<YouTubeLyricsPayload> { ids += videoId; return answer(videoId) }
    }

    private fun bridge(timed: String? = null, plain: String? = null) = FakeBridge { Result.success(YouTubeLyricsPayload(timed, plain)) }
    private fun failing(e: Throwable) = FakeBridge { Result.failure(e) }
    private fun found(r: LyricsResult) = assertIs<LyricsResult.Found>(r).lyrics

    private class FakeTimeoutException : IOException("t")

    @Test fun timedLyricsAreFoundAsLineLyricsTrustedByVideoId() = runTest {
        val b = bridge(timed = "[00:01.00]la la la\n[00:03.50]na na na")
        val p = YouTubeMusicLyricsProvider(b)
        val l = found(p.fetch(request))
        assertEquals(SyncKind.LINE, l.syncKind)
        assertEquals(listOf("la la la", "na na na"), l.lines.map { it.text })
        assertEquals(listOf(1_000L, 3_500L), l.lines.map { it.startMs })
        assertEquals("youtube-music", l.providerId)
        assertFalse(l.unverifiedMatch)
        assertNull(l.translation)
        assertTrue(p.matchesByTrackId)
        assertEquals("youtube-music", p.id)
        assertEquals(listOf("dQw4w9WgXcQ"), b.ids)
        assertFalse(found(p.fetch(request.copy(durationMs = null))).unverifiedMatch)
    }

    @Test fun plainLyricsAreFoundAsPlain() = runTest {
        val l = found(YouTubeMusicLyricsProvider(bridge(plain = "la la\nna na")).fetch(request))
        assertEquals(SyncKind.PLAIN, l.syncKind)
        assertEquals("la la\nna na", l.plain)
    }

    @Test fun wordTagsAreDroppedToLineSync() = runTest {
        val l = found(YouTubeMusicLyricsProvider(bridge(timed = "[00:01.00]<00:01.00>la <00:01.40>la<00:01.80>")).fetch(request))
        assertEquals(SyncKind.LINE, l.syncKind)
        assertEquals("la la", l.lines.single().text)
        assertTrue(l.lines.single().words.isEmpty())
    }

    @Test fun noLyricsIsNotFound() = runTest {
        assertEquals(LyricsResult.NotFound, YouTubeMusicLyricsProvider(bridge()).fetch(request))
        assertEquals(LyricsResult.NotFound, YouTubeMusicLyricsProvider(bridge(timed = "  ", plain = "\n")).fetch(request))
    }

    @Test fun otherTrackSourcesNeverReachTheBridge() = runTest {
        val b = bridge(timed = "[00:01.00]la")
        assertEquals(LyricsResult.NotFound, YouTubeMusicLyricsProvider(b).fetch(request.copy(trackId = TrackId.of(TrackSource.LOCAL, "abc"))))
        assertTrue(b.ids.isEmpty())
    }

    @Test fun failuresAreMappedToKindsAndNeverToNotFound() = runTest {
        assertEquals(LyricsResult.Failed(FailureKind.OFFLINE), YouTubeMusicLyricsProvider(failing(UnknownHostException())).fetch(request))
        assertEquals(LyricsResult.Failed(FailureKind.TIMEOUT), YouTubeMusicLyricsProvider(failing(SocketTimeoutException())).fetch(request))
        assertEquals(LyricsResult.Failed(FailureKind.TIMEOUT), YouTubeMusicLyricsProvider(failing(FakeTimeoutException())).fetch(request))
        assertEquals(LyricsResult.Failed(FailureKind.UNKNOWN), YouTubeMusicLyricsProvider(failing(IllegalStateException("x"))).fetch(request))
        assertEquals(LyricsResult.Failed(FailureKind.UNKNOWN), YouTubeMusicLyricsProvider(FakeBridge { throw IllegalStateException("x") }).fetch(request))
    }

    @Test fun anUnusableTimedBodyFallsBackToPlainOtherwiseFails() = runTest {
        val tooLong = "[00:01.00]" + "a".repeat(LyricsPolicy.MAX_LINE_CHARS + 1)
        val l = found(YouTubeMusicLyricsProvider(bridge(timed = tooLong, plain = "la")).fetch(request))
        assertEquals(SyncKind.PLAIN, l.syncKind)
        assertEquals(LyricsResult.Failed(FailureKind.MALFORMED), YouTubeMusicLyricsProvider(bridge(timed = tooLong)).fetch(request))
    }

    @Test fun anOversizeBodyIsTooLarge() = runTest {
        val huge = "[00:01.00]" + "a".repeat(LyricsPolicy.MAX_BODY_BYTES)
        assertEquals(LyricsResult.Failed(FailureKind.TOO_LARGE), YouTubeMusicLyricsProvider(bridge(timed = huge)).fetch(request))
    }

    @Test fun cancellationIsRethrownWhetherThrownOrCarriedInAResult() = runTest {
        assertFailsWith<CancellationException> { YouTubeMusicLyricsProvider(failing(CancellationException("c"))).fetch(request) }
        assertFailsWith<CancellationException> { YouTubeMusicLyricsProvider(FakeBridge { throw CancellationException("c") }).fetch(request) }
    }
}
```

`InnerTubeLyricsBridgeTest.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di.lyrics

import app.aria.innertube.models.BrowseEndpoint
import app.aria.innertube.models.WatchEndpoint
import app.aria.innertube.pages.NextResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame

class InnerTubeLyricsBridgeTest {
    private val lyricsTab = BrowseEndpoint(browseId = "MPLYt_synthetic")
    private fun next(endpoint: BrowseEndpoint?) =
        NextResult(items = emptyList(), lyricsEndpoint = endpoint, continuation = null, endpoint = WatchEndpoint(videoId = "dQw4w9WgXcQ"))

    private class Calls {
        var next = 0; var timed = 0; var plain = 0
        var watch: WatchEndpoint? = null; var browse: BrowseEndpoint? = null
    }

    private fun bridge(
        calls: Calls,
        n: Result<NextResult>,
        t: Result<String?> = Result.success(null),
        p: Result<String?> = Result.success(null),
    ) = InnerTubeLyricsBridge(
        next = { calls.next++; calls.watch = it; n },
        timedLyrics = { calls.timed++; calls.browse = it; t },
        lyrics = { calls.plain++; p },
    )

    @Test fun timedLyricsAreReturnedWithoutAskingForPlain() = runTest {
        val c = Calls()
        val r = bridge(c, Result.success(next(lyricsTab)), t = Result.success("[00:01.00]la")).fetch("dQw4w9WgXcQ").getOrThrow()
        assertEquals(YouTubeLyricsPayload("[00:01.00]la", null), r)
        assertEquals("dQw4w9WgXcQ", c.watch?.videoId)
        assertSame(lyricsTab, c.browse)
        assertEquals(listOf(1, 1, 0), listOf(c.next, c.timed, c.plain))
    }

    @Test fun plainLyricsAreTheFallbackWhenThereAreNoTimedOnes() = runTest {
        val c = Calls()
        val r = bridge(c, Result.success(next(lyricsTab)), t = Result.success("  "), p = Result.success("la la")).fetch("dQw4w9WgXcQ").getOrThrow()
        assertEquals(YouTubeLyricsPayload(null, "la la"), r)
        assertEquals(listOf(1, 1, 1), listOf(c.next, c.timed, c.plain))
    }

    @Test fun aTrackWithoutALyricsTabHasNoLyricsAndMakesNoFurtherCalls() = runTest {
        val c = Calls()
        assertEquals(YouTubeLyricsPayload(null, null), bridge(c, Result.success(next(null))).fetch("dQw4w9WgXcQ").getOrThrow())
        assertEquals(listOf(1, 0, 0), listOf(c.next, c.timed, c.plain))
    }

    @Test fun bothEmptyIsAnEmptyPayloadNotAFailure() = runTest {
        assertEquals(YouTubeLyricsPayload(null, null), bridge(Calls(), Result.success(next(lyricsTab))).fetch("dQw4w9WgXcQ").getOrThrow())
    }

    @Test fun aFailureIsReportedSoThatItIsNotCachedAsNoLyrics() = runTest {
        val boom = IOException("x")
        assertSame(boom, bridge(Calls(), Result.failure(boom)).fetch("dQw4w9WgXcQ").exceptionOrNull())
        assertSame(boom, bridge(Calls(), Result.success(next(lyricsTab)), t = Result.failure(boom)).fetch("dQw4w9WgXcQ").exceptionOrNull())
        assertSame(boom, bridge(Calls(), Result.success(next(lyricsTab)), p = Result.failure(boom)).fetch("dQw4w9WgXcQ").exceptionOrNull())
    }

    @Test fun aFailedTimedCallStillLetsPlainLyricsThrough() = runTest {
        val r = bridge(Calls(), Result.success(next(lyricsTab)), t = Result.failure(IOException("x")), p = Result.success("la")).fetch("dQw4w9WgXcQ")
        assertEquals(YouTubeLyricsPayload(null, "la"), r.getOrThrow())
    }

    @Test fun cancellationInsideAnInnertubeResultIsRethrown() = runTest {
        val c = CancellationException("c")
        assertFailsWith<CancellationException> { bridge(Calls(), Result.failure(c)).fetch("dQw4w9WgXcQ") }
        assertFailsWith<CancellationException> { bridge(Calls(), Result.success(next(lyricsTab)), t = Result.failure(c)).fetch("dQw4w9WgXcQ") }
        assertFailsWith<CancellationException> { bridge(Calls(), Result.success(next(lyricsTab)), p = Result.failure(c)).fetch("dQw4w9WgXcQ") }
    }
}
```

`YouTubeLyricsSourceHygieneTest.kt` (the module directory is the working directory of an Android module's unit tests; the test fails loudly if the folder is not found):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di.lyrics

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class YouTubeLyricsSourceHygieneTest {
    private val banned = Regex("""\bTimber\b|\bLog\.|println\(|System\.(out|err)|printStackTrace|java\.util\.logging""")

    @Test fun theLyricsAdaptersNeverLog() {
        val files = File("src/main/kotlin/app/aria/music/di/lyrics").listFiles { f -> f.extension == "kt" }.orEmpty().toList()
        assertTrue(files.size >= 2, "run from the :app module directory; found ${files.size} files")
        val hits = files.associate { it.name to banned.findAll(it.readText()).map { m -> m.value }.toList() }.filterValues { it.isNotEmpty() }
        assertEquals(emptyMap(), hits)
    }
}
```

`LyricsModuleTest.kt` (calls the `@Provides` functions directly):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di

import app.aria.domain.LyricsProviderIds
import app.aria.music.di.lyrics.YouTubeLyricsBridge
import app.aria.music.di.lyrics.YouTubeLyricsPayload
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LyricsModuleTest {
    private val noBridge = object : YouTubeLyricsBridge {
        override suspend fun fetch(videoId: String): Result<YouTubeLyricsPayload> = Result.success(YouTubeLyricsPayload(null, null))
    }

    @Test fun bothFirstBuildProvidersAreProvidedUnderTheirIds() {
        val providers = listOf(LyricsModule.lrcLib(LyricsModule.providerFactory()), LyricsModule.youTubeMusic(noBridge))
        val ids = providers.map { it.id }
        assertTrue(ids.containsAll(LyricsProviderIds.DEFAULT_ENABLED), "$ids")
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it in LyricsProviderIds.DEFAULT_ORDER })
        assertEquals(setOf(LyricsProviderIds.YOUTUBE_MUSIC), providers.filter { it.matchesByTrackId }.map { it.id }.toSet())
    }

    @Test fun theDefaultBridgeIsTheInnerTubeOne() {
        assertEquals("InnerTubeLyricsBridge", LyricsModule.youTubeLyricsBridge()::class.simpleName)
    }
}
```
- [ ] **Step 5: Implement `:app`.** `app/src/main/kotlin/app/aria/music/di/lyrics/YouTubeLyricsBridge.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di.lyrics

import app.aria.innertube.YouTube
import app.aria.innertube.models.BrowseEndpoint
import app.aria.innertube.models.WatchEndpoint
import app.aria.innertube.pages.NextResult
import kotlinx.coroutines.CancellationException

/** What YouTube Music gave for one video: LRC text with one `[mm:ss.xx]` tag per line, or plain text, or neither (both null). */
data class YouTubeLyricsPayload(val timedLrc: String?, val plainText: String?)

/** The only thing `YouTubeMusicLyricsProvider` knows about InnerTube. A failure is a failed [Result]; "no lyrics" is a payload with both fields null. */
interface YouTubeLyricsBridge {
    suspend fun fetch(videoId: String): Result<YouTubeLyricsPayload>
}

/**
 * `YouTube.next` finds the lyrics tab of the video, `YouTube.timedLyrics` reads it with cue times, `YouTube.lyrics` is the plain fallback. The video id
 * is sent only to those requests (same endpoint family as playback and radio, see docs/providers/youtube-music.md) and is never logged.
 */
class InnerTubeLyricsBridge(
    private val next: suspend (WatchEndpoint) -> Result<NextResult> = { YouTube.next(it) },
    private val timedLyrics: suspend (BrowseEndpoint) -> Result<String?> = { YouTube.timedLyrics(it) },
    private val lyrics: suspend (BrowseEndpoint) -> Result<String?> = { YouTube.lyrics(it) },
) : YouTubeLyricsBridge {
    override suspend fun fetch(videoId: String): Result<YouTubeLyricsPayload> {
        val nextResult = next(WatchEndpoint(videoId = videoId)).rethrowCancellation()
        val endpoint = nextResult.getOrElse { return Result.failure(it) }.lyricsEndpoint
            ?: return Result.success(YouTubeLyricsPayload(null, null))
        val timed = timedLyrics(endpoint).rethrowCancellation()
        val timedText = timed.getOrNull()?.takeIf { it.isNotBlank() }
        if (timedText != null) return Result.success(YouTubeLyricsPayload(timedText, null))
        val plain = lyrics(endpoint).rethrowCancellation()
        val plainText = plain.getOrNull()?.takeIf { it.isNotBlank() }
        if (plainText != null) return Result.success(YouTubeLyricsPayload(null, plainText))
        // Nothing found. If a call failed this is an error, not "no lyrics": the repository must not cache it as NotFound.
        val failure = timed.exceptionOrNull() ?: plain.exceptionOrNull()
        return if (failure != null) Result.failure(failure) else Result.success(YouTubeLyricsPayload(null, null))
    }

    /** The innertube calls use `runCatching`, which turns a cancellation into a failed Result; cancellation must keep propagating. */
    private fun <T> Result<T>.rethrowCancellation(): Result<T> {
        val e = exceptionOrNull()
        if (e is CancellationException) throw e
        return this
    }
}
```

`YouTubeMusicLyricsProvider.kt`:

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di.lyrics

import app.aria.domain.FailureKind
import app.aria.domain.Lyrics
import app.aria.domain.LyricsProvider
import app.aria.domain.LyricsProviderIds
import app.aria.domain.LyricsRequest
import app.aria.domain.LyricsResult
import app.aria.domain.SyncKind
import app.aria.domain.TrackSource
import app.aria.lyrics.parse.LyricsParsers
import app.aria.lyrics.parse.ParseResult
import kotlinx.coroutines.CancellationException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException

/**
 * YouTube Music lyrics for a YouTube track, matched by the video id itself (so no duration check and `unverifiedMatch` stays false). LINE (LRC) or
 * PLAIN only. Lives in `:app` so that `:lyrics` never imports `:innertube`. Nothing here logs: not the id, not a URL, not the text.
 */
class YouTubeMusicLyricsProvider(private val bridge: YouTubeLyricsBridge) : LyricsProvider {
    override val id: String = LyricsProviderIds.YOUTUBE_MUSIC
    override val matchesByTrackId: Boolean = true

    override suspend fun fetch(request: LyricsRequest): LyricsResult {
        if (request.trackId.source != TrackSource.YOUTUBE) return LyricsResult.NotFound
        val payload = try {
            bridge.fetch(request.trackId.value).getOrThrow()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return LyricsResult.Failed(failureKindOf(e))
        }
        return map(payload, request.durationMs)
    }

    private fun map(payload: YouTubeLyricsPayload, durationMs: Long?): LyricsResult {
        val timed = payload.timedLrc?.takeIf { it.isNotBlank() }
        val plain = payload.plainText?.takeIf { it.isNotBlank() }
        if (timed == null && plain == null) return LyricsResult.NotFound
        var firstBad: FailureKind? = null
        val attempts = listOf<() -> ParseResult?>(
            { timed?.let { lineOnly(LyricsParsers.parse(it, durationMs)) } },
            { plain?.let { LyricsParsers.fromStored(SyncKind.PLAIN, it, durationMs) } },
        )
        for (attempt in attempts) {
            when (val r = attempt()) {
                is ParseResult.Ok -> if (r.lines.isNotEmpty()) {
                    return LyricsResult.Found(
                        Lyrics(syncKind = r.kind, lines = r.lines, plain = LyricsParsers.plainText(r.lines), translation = null, providerId = id),
                    )
                }
                is ParseResult.Bad -> if (firstBad == null) firstBad = r.reason
                null -> Unit
            }
        }
        return firstBad?.let { LyricsResult.Failed(it) } ?: LyricsResult.NotFound
    }

    /** This provider never promises word sync: word tags, if the parser found any, are dropped to line sync. */
    private fun lineOnly(r: ParseResult): ParseResult =
        if (r is ParseResult.Ok && r.kind == SyncKind.WORD) ParseResult.Ok(SyncKind.LINE, r.lines.map { it.copy(words = emptyList()) }) else r
}

/** By type where the JDK has one; by class name for the HTTP client's own timeout types, which `:app` does not compile against. */
internal fun failureKindOf(e: Throwable): FailureKind = when {
    e is InterruptedIOException || e.javaClass.simpleName.contains("Timeout", ignoreCase = true) -> FailureKind.TIMEOUT
    e is UnknownHostException || e is ConnectException || e is NoRouteToHostException -> FailureKind.OFFLINE
    else -> FailureKind.UNKNOWN
}
```

`app/src/main/kotlin/app/aria/music/di/LyricsModule.kt` (the one place in `:app` that may name `app.aria.lyrics`, as `check-screen-imports.sh` allows `di/`):

```kotlin
// SPDX-License-Identifier: GPL-3.0-only
package app.aria.music.di

import app.aria.domain.LyricsProvider
import app.aria.lyrics.provider.LyricsProviderFactory
import app.aria.music.di.lyrics.InnerTubeLyricsBridge
import app.aria.music.di.lyrics.YouTubeLyricsBridge
import app.aria.music.di.lyrics.YouTubeMusicLyricsProvider
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object LyricsModule {
    @Provides @Singleton fun providerFactory(): LyricsProviderFactory = LyricsProviderFactory.create()
    @Provides @Singleton fun youTubeLyricsBridge(): YouTubeLyricsBridge = InnerTubeLyricsBridge()

    // Which of these run, and in what order, is the user's setting (LyricsSettings); the repository picks them from this set by id.
    @Provides @Singleton @IntoSet fun lrcLib(f: LyricsProviderFactory): LyricsProvider = f.lrcLib()
    @Provides @Singleton @IntoSet fun youTubeMusic(b: YouTubeLyricsBridge): LyricsProvider = YouTubeMusicLyricsProvider(b)
}
```
- [ ] **Step 6: Records.** `docs/providers/lrclib.md`: append the bullet `- Request shape: **UNVERIFIED, to be confirmed from the maintainer-run capture** (the LRCLIB documentation is not in this repository). \`GET https://lrclib.net/api/get\` with the query parameters \`track_name\`, \`artist_name\` (primary artist), \`album_name\` (left out when unknown) and \`duration\` (whole seconds, left out when unknown), each at most 200 characters; the answer is a JSON object with \`trackName\`, \`artistName\`, \`albumName\`, \`duration\` (seconds), \`instrumental\`, \`plainLyrics\` and \`syncedLyrics\`; 404 means no match. Aria accepts a match only when both durations are known and within 3 seconds, otherwise it marks the match "unverified"; \`instrumental: true\` counts as no lyrics. Open questions for the capture: whether \`album_name\` and \`duration\` are optional, and how the server reports a rate limit.` `docs/providers/youtube-music.md`: append `- Lyrics: \`YouTubeMusicLyricsProvider\` (\`:app\`, package \`app.aria.music.di.lyrics\`) asks \`YouTube.next\` with the video ID for the track's lyrics tab, then \`YouTube.timedLyrics\` (cue times, shown as line-synced lyrics) and, when that has nothing, \`YouTube.lyrics\` (plain text). Same endpoint family as playback and radio; only the video ID is sent; no third party. It is matched by video ID, so there is no duration check. It runs only when the lyrics view of a YouTube track is opened and neither the cache nor the user's own lyrics answer, first in the default order. Nothing in the adapter logs.` The data-flow row and PRIVACY text for lyrics already exist from Task 2; no change there.
- [ ] **Step 7:** Push; `verify` green: `:lyrics:test`, `:app:testGmsDebugUnitTest` / `testFossDebugUnitTest` (whichever the Static checks and `build test` run), `check-lyrics-imports.sh` (this task's `:lyrics` files import only `app.aria.domain` and `app.aria.lyrics`), `check-screen-imports.sh` (only `di/` names `app.aria.lyrics` and `app.aria.innertube`), `check-provider-records.py` (the extra bullets keep the nine fields and the word UNVERIFIED), `check-lyrics-fixtures.py` (four fixtures named `lrclib.<case>.unverified.json`, each with the token `UNVERIFIED`), Hilt/KSP compile of `LyricsModule`. Expected: PASS. Likely CI findings, in this order: (1) the `put(key, Boolean?)`, `put(key, Number?)` and `put(key, String?)` helpers of `kotlinx.serialization.json` (test `body()`): read the pinned 1.13.0 source and adjust the call, not the expectations; (2) `JsonPrimitive.isString`, `doubleOrNull`, `booleanOrNull` imports; (3) `Result` in the `YouTubeLyricsBridge` return type (the radio source already does it); (4) the `when (val r = attempt())` with a `null` branch needs the list typed `() -> ParseResult?` as written; (5) an `@IntoSet` binding with no consumer yet is legal. If `LrcParser` answers an over-long line differently from `Bad(MALFORMED)`, fix the test only after reading Task 3's parser. If a test is wrong, fix the expectation and say so in the commit.
- [ ] **Step 8: Commit** `feat(lyrics): LRCLIB and YouTube Music provider adapters, shared duration tolerance helper and DI wiring`.

---
