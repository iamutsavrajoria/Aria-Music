package com.aria.music.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

/** What Home shows for the area the user is in. Everything here is YouTube Music, so no login is needed. */
data class RegionalState(
  val loaded: Boolean = false,
  val countryCode: String? = null,
  val countryName: String? = null,
  val state: String? = null,
  val countryCharts: List<SongItem> = emptyList(),
  val globalCharts: List<SongItem> = emptyList(),
  /** Songs for the state's language (or the country), with about 5% global songs mixed in. */
  val trending: List<SongItem> = emptyList(),
  val fresh: List<SongItem> = emptyList(),
)

/**
 * Finds where the user is (location if allowed, otherwise the SIM or phone region) and loads the
 * country and global charts plus songs for the state. Results are cached so every Home screen shares them.
 */
object RegionalHome {
  private val _state = MutableStateFlow(RegionalState())
  val state: StateFlow<RegionalState> = _state.asStateFlow()

  private val mutex = Mutex()
  private var loadedAt = 0L
  private const val PREFS = "aria_region"
  private const val PLACE_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
  private const val RELOAD_AFTER_MS = 30L * 60 * 1000

  /** State to the language its music is searched in. Other states fall back to Hindi (India only). */
  private val indiaLanguages =
    mapOf(
      "andhra pradesh" to "Telugu",
      "telangana" to "Telugu",
      "tamil nadu" to "Tamil",
      "kerala" to "Malayalam",
      "karnataka" to "Kannada",
      "maharashtra" to "Marathi",
      "gujarat" to "Gujarati",
      "punjab" to "Punjabi",
      "west bengal" to "Bengali",
      "odisha" to "Odia",
      "orissa" to "Odia",
      "assam" to "Assamese",
      "bihar" to "Bhojpuri",
      "haryana" to "Haryanvi",
      "rajasthan" to "Rajasthani",
      "goa" to "Konkani",
      "himachal pradesh" to "Pahari",
      "uttarakhand" to "Garhwali",
      "jammu and kashmir" to "Kashmiri",
    )

  fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
      PackageManager.PERMISSION_GRANTED ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

  fun isPromptHidden(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("prompt_hidden", false)

  fun hidePrompt(context: Context) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("prompt_hidden", true).apply()
  }

  suspend fun ensureLoaded(context: Context, force: Boolean = false) {
    val app = context.applicationContext
    mutex.withLock {
      val now = System.currentTimeMillis()
      if (!force && _state.value.loaded && now - loadedAt < RELOAD_AFTER_MS) return
      val (cc, stateName) = detectPlace(app, force)
      val code = cc ?: return
      val countryName = Locale("", code).getDisplayCountry(Locale.ENGLISH).ifBlank { code }
      val language = if (code == "IN") languageFor(stateName) else null
      val place = language ?: countryName
      try {
        coroutineScope {
          val country = async(Dispatchers.IO) { chartSongs(code) }
          val global = async(Dispatchers.IO) { chartSongs("ZZ") }
          val trending = async(Dispatchers.IO) { searchSongs("$place trending songs") }
          val fresh = async(Dispatchers.IO) { searchSongs("new $place songs") }
          val g = global.await()
          _state.value =
            RegionalState(
              loaded = true,
              countryCode = code,
              countryName = countryName,
              state = stateName,
              countryCharts = country.await(),
              globalCharts = g,
              trending = withGlobal(trending.await(), g),
              fresh = withGlobal(fresh.await(), g),
            )
          loadedAt = System.currentTimeMillis()
        }
      } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
      } catch (e: Exception) {
        Timber.tag("Region").w(e, "Regional Home failed to load")
      }
    }
  }

  private fun languageFor(state: String?): String =
    indiaLanguages[state?.lowercase()?.trim().orEmpty()] ?: "Hindi"

  /** 19 local songs and 1 global one: about 5% of the row is global. */
  private fun withGlobal(local: List<SongItem>, global: List<SongItem>): List<SongItem> {
    val base = local.take(19)
    val ids = base.map { it.id }.toSet()
    val extra = global.firstOrNull { it.id !in ids }
    return if (extra != null) base + extra else base
  }

  private suspend fun chartSongs(country: String): List<SongItem> =
    YouTube.getChartsPage(country = country)
      .getOrNull()
      ?.sections
      ?.flatMap { it.items }
      ?.filterIsInstance<SongItem>()
      ?.distinctBy { it.id }
      ?.take(50)
      .orEmpty()

  private suspend fun searchSongs(query: String): List<SongItem> =
    YouTube.search(query, YouTube.SearchFilter.FILTER_SONG, setLogin = false)
      .getOrNull()
      ?.items
      ?.filterIsInstance<SongItem>()
      ?.distinctBy { it.id }
      .orEmpty()

  /** Country code and state name. Location when allowed (kept for a week), else the SIM or phone region. */
  private suspend fun detectPlace(context: Context, force: Boolean): Pair<String?, String?> {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val cachedCc = prefs.getString("cc", null)
    val age = System.currentTimeMillis() - prefs.getLong("at", 0L)
    if (!force && cachedCc != null && age < PLACE_MAX_AGE_MS && prefs.getBoolean("from_location", false)) {
      return cachedCc to prefs.getString("state", null)
    }
    var cc: String? = null
    var state: String? = null
    if (hasLocationPermission(context)) {
      val location = withTimeoutOrNull(8_000L) { currentLocation(context) }
      if (location != null) {
        val address =
          withContext(Dispatchers.IO) {
            runCatching {
                @Suppress("DEPRECATION")
                Geocoder(context, Locale.ENGLISH).getFromLocation(location.latitude, location.longitude, 1)
              }
              .getOrNull()
              ?.firstOrNull()
          }
        cc = address?.countryCode?.uppercase()
        state = address?.adminArea
      }
    }
    val fromLocation = cc != null
    if (cc == null) {
      val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? android.telephony.TelephonyManager
      cc =
        (tm?.networkCountryIso?.takeIf { it.isNotBlank() }
            ?: tm?.simCountryIso?.takeIf { it.isNotBlank() }
            ?: Locale.getDefault().country.takeIf { it.isNotBlank() })
          ?.uppercase()
    }
    if (cc != null) {
      prefs.edit().putString("cc", cc).putString("state", state).putLong("at", System.currentTimeMillis())
        .putBoolean("from_location", fromLocation).apply()
    }
    return cc to state
  }

  @Suppress("MissingPermission")
  private suspend fun currentLocation(context: Context): Location? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
    val last =
      providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
    if (last != null) return last
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
    val provider = providers.firstOrNull { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) } ?: return null
    return suspendCancellableCoroutine<Location?> { cont ->
      val signal = CancellationSignal()
      cont.invokeOnCancellation { signal.cancel() }
      runCatching {
          lm.getCurrentLocation(provider, signal, ContextCompat.getMainExecutor(context)) { loc ->
            if (cont.isActive) cont.resumeWith(Result.success(loc))
          }
        }
        .onFailure { if (cont.isActive) cont.resumeWith(Result.success(null)) }
    }
  }
}
