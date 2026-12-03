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

