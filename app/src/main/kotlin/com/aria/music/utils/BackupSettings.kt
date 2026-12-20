package com.aria.music.utils

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first

/**
 * Settings backups without account logins. A normal backup carries settings and theme only; the
 * YouTube Music, Spotify, Last.fm, Discord, ListenBrainz and Listen Together logins stay out of it.
 * Only a full backup ("Include logins") copies the settings file as it is.
 */
object BackupSettings {
  private val loginNames =
    setOf(
      "spotify_sp_dc",
      "spotify_sp_key",
      "spotify_account_name",
      "spotify_account_avatar_url",
      "spotify_access_token",
      "spotify_access_token_expires_at",
      "visitorData",
      "dataSyncId",
      "innerTubeCookie",
      "accountName",
      "accountEmail",
      "accountChannelHandle",
      "savedAccounts",
      "lastfmSession",
      "lastfmUsername",
      "discord_token",
      "discord_refresh_token",
      "discord_token_expires_at",
      "discord_name",
      "discord_username",
      "discord_avatar_url",
      "listenbrainz_token",
      "listenTogetherSessionToken",
      "listenTogetherUserId",
      "listenTogetherSessionTimestamp",
      "proxyUsername",
      "proxyPassword",
    )

  /** Safety net for credentials added later: anything named like one is treated as a login. */
  private val loginPattern = Regex("(?i)cookie|token|password|secret")

  fun isLogin(name: String): Boolean = name in loginNames || loginPattern.containsMatchIn(name)

  private fun tempSettingsFile(context: Context, tag: String): File {
    val dir = File(context.cacheDir, "backup_settings_$tag").apply { deleteRecursively(); mkdirs() }
    return File(dir, "settings.preferences_pb")
  }

  /** Writes [prefs] (without logins unless [keepLogins]) to a temporary settings file. */
  private suspend fun writeFile(
    context: Context,
    tag: String,
    prefs: Preferences,
    keepLogins: Boolean,
    extra: Preferences? = null,
  ): File {
    val file = tempSettingsFile(context, tag)
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { file })
      store.edit { out ->
        for ((key, value) in prefs.asMap()) {
          if (!keepLogins && isLogin(key.name)) continue
          @Suppress("UNCHECKED_CAST")
          out[key as Preferences.Key<Any>] = value
        }
        // Logins already on this device stay when a settings-only backup is restored.
        if (extra != null) {
          for ((key, value) in extra.asMap()) {
            if (isLogin(key.name) && !out.asMap().containsKey(key)) {
              @Suppress("UNCHECKED_CAST")
              out[key as Preferences.Key<Any>] = value
            }
          }
        }
      }
    } finally {
      scope.cancel()
    }
    return file
  }

  /** The settings of this device without any login, ready to be put in a backup. */
  suspend fun sanitizedForBackup(context: Context): File =
    writeFile(context, "out", context.dataStore.data.first(), keepLogins = false)

  /**
   * Restores a settings file from a backup. Logins in the backup (a full backup) are restored;
   * if the backup has none, the ones already on this device are kept so restoring never signs
   * the user out. Returns the file to put in place of the settings file.
   */
  suspend fun mergedForRestore(context: Context, backup: InputStream): File {
    val raw = tempSettingsFile(context, "in")
    raw.outputStream().use { backup.copyTo(it) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val restored =
      try {
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { raw }).data.first()
      } finally {
        scope.cancel()
      }
    return writeFile(
      context,
      "merged",
      restored,
      keepLogins = true,
      extra = context.dataStore.data.first(),
    )
  }
}
