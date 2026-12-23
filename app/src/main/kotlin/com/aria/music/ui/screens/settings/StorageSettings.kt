package com.aria.music.ui.screens.settings

import com.aria.music.ui.component.glassCard
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.aria.music.ui.component.GlassAlertDialog as AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavController
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.annotation.ExperimentalCoilApi
import coil3.imageLoader
import com.aria.music.LocalDatabase
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.LocalPlayerConnection
import com.aria.music.R
import com.aria.music.constants.ExportDirectoryUriKey
import com.aria.music.constants.ExportingSongIdsKey
import com.aria.music.constants.MaxImageCacheSizeKey
import com.aria.music.constants.MaxSongCacheSizeKey
import com.aria.music.extensions.tryOrNull
import com.aria.music.playback.AudioExportService
import com.aria.music.ui.component.ActionPromptDialog
import com.aria.music.ui.component.IconButton
import com.aria.music.ui.component.Material3SettingsGroup
import com.aria.music.ui.component.Material3SettingsItem
import com.aria.music.ui.utils.backToMain
import com.aria.music.ui.utils.formatFileSize
import com.aria.music.utils.launchSafely
import com.aria.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okio.ByteString.Companion.encodeUtf8
import timber.log.Timber

@OptIn(ExperimentalCoilApi::class, ExperimentalMaterial3Api::class, DelicateCoilApi::class)
@Composable
fun StorageSettings(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  autoOpenExportPicker: Boolean = false,
  highlightKey: String? = null,
) {
  val scrollState = androidx.compose.foundation.rememberScrollState()

  val context = LocalContext.current
  val database = LocalDatabase.current
  val imageDiskCache = context.imageLoader.diskCache ?: return
  val playerCache = LocalPlayerConnection.current?.service?.playerCache ?: return
  val downloadCache = LocalPlayerConnection.current?.service?.downloadCache ?: return

  val coroutineScope = rememberCoroutineScope()
  val songCacheString = stringResource(R.string.song_cache).lowercase()
  val imageCacheString = stringResource(R.string.image_cache).lowercase()
  val (maxImageCacheSize, onMaxImageCacheSizeChange) =
    rememberPreference(key = MaxImageCacheSizeKey, defaultValue = 512)
  val (maxSongCacheSize, onMaxSongCacheSizeChange) =
    rememberPreference(key = MaxSongCacheSizeKey, defaultValue = 1024)
  val (exportDirectoryUri, onExportDirectoryUriChange) =
    rememberPreference(
      key = ExportDirectoryUriKey,
      defaultValue = "",
    )
  val exportingSongIds by rememberPreference(ExportingSongIdsKey, "")
  val exportDirectoryLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) {
        try {
          context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
          )
        } catch (e: SecurityException) {
          Timber.w(e, "Unable to persist export directory permission")
          Toast.makeText(context, R.string.system_picker_unavailable, Toast.LENGTH_LONG).show()
          return@rememberLauncherForActivityResult
        }
        onExportDirectoryUriChange(uri.toString())
      }
    }

  val pickerNotAvailableMsg = stringResource(R.string.picker_not_available)
  val exportDirUnavailableMsg = stringResource(R.string.export_directory_unavailable)

  val launchExportPicker: () -> Unit = {
    exportDirectoryLauncher.launchSafely(null) {
      val fallbackDir = context.getExternalFilesDir(null)
      if (fallbackDir != null) {
        onExportDirectoryUriChange(fallbackDir.toUri().toString())
        Toast.makeText(context, pickerNotAvailableMsg, Toast.LENGTH_LONG).show()
      } else {
        Timber.e("getExternalFilesDir returned null after picker launch failure")
        Toast.makeText(context, exportDirUnavailableMsg, Toast.LENGTH_LONG).show()
      }
    }
  }
  var exportPickerAutoOpened by remember { mutableStateOf(false) }
  LaunchedEffect(autoOpenExportPicker) {
    if (autoOpenExportPicker && !exportPickerAutoOpened) {
      exportPickerAutoOpened = true
      Timber.d("Auto-opening export picker, autoOpenExportPicker=$autoOpenExportPicker")
      launchExportPicker()
    }
  }

  var clearDownloads by remember { mutableStateOf(false) }
  var clearCacheDialog by remember { mutableStateOf(false) }
  var clearImageCacheDialog by remember { mutableStateOf(false) }

  var showCacheWarningDialog by remember { mutableStateOf(false) }
  var cacheType by remember { mutableStateOf("") }
  var cacheUsage by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
  var onConfirmAction by remember { mutableStateOf<() -> Unit>({}) }

  var imageCacheSize by remember {
    androidx.compose.runtime.mutableLongStateOf(imageDiskCache.size)
  }
  var playerCacheSize by remember {
    androidx.compose.runtime.mutableLongStateOf(tryOrNull { playerCache.cacheSpace } ?: 0)
  }
  var downloadCacheSize by remember {
    mutableLongStateOf(tryOrNull { downloadCache.cacheSpace } ?: 0)
  }
  val imageCacheProgress by
    animateFloatAsState(
      targetValue =
        (imageCacheSize.toFloat() / (maxImageCacheSize * 1024 * 1024L)).coerceIn(0f, 1f),
      label = "imageCacheProgress",
    )
  val playerCacheProgress by
    animateFloatAsState(
      targetValue =
        (playerCacheSize.toFloat() / (maxSongCacheSize * 1024 * 1024L)).coerceIn(0f, 1f),
      label = "playerCacheProgress",
    )

  LaunchedEffect(maxImageCacheSize) {
    SingletonImageLoader.reset()
    if (maxImageCacheSize == 0) {
      coroutineScope.launch(Dispatchers.IO) { imageDiskCache.clear() }
    }
  }
  LaunchedEffect(maxSongCacheSize) {
    if (maxSongCacheSize == 0) {
      coroutineScope.launch(Dispatchers.IO) {
        playerCache.keys.forEach { key -> playerCache.removeResource(key) }
      }
    }
  }

  LaunchedEffect(imageDiskCache) {
    while (isActive) {
      delay(500)
      imageCacheSize = imageDiskCache.size
    }
  }
  LaunchedEffect(playerCache) {
    while (isActive) {
      delay(500)
      playerCacheSize = tryOrNull { playerCache.cacheSpace } ?: 0
    }
  }
  LaunchedEffect(downloadCache) {
    while (isActive) {
      delay(500)
      downloadCacheSize = tryOrNull { downloadCache.cacheSpace } ?: 0
    }
  }

  if (clearDownloads) {
    ActionPromptDialog(
      title = stringResource(R.string.clear_all_downloads),
      onDismiss = { clearDownloads = false },
      onConfirm = {
        androidx.media3.exoplayer.offline.DownloadService.sendRemoveAllDownloads(
          context,
          com.aria.music.playback.ExoDownloadService::class.java,
          false,
        )
        clearDownloads = false
      },
      onCancel = { clearDownloads = false },
      content = { Text(text = stringResource(R.string.clear_downloads_dialog)) },
    )
  }
  if (clearCacheDialog) {
    ActionPromptDialog(
      title = stringResource(R.string.clear_song_cache),
      onDismiss = { clearCacheDialog = false },
      onConfirm = {
        coroutineScope.launch(Dispatchers.IO) {
          playerCache.keys.forEach { key -> playerCache.removeResource(key) }
        }
        clearCacheDialog = false
      },
      onCancel = { clearCacheDialog = false },
      content = { Text(text = stringResource(R.string.clear_song_cache_dialog)) },
    )
  }
  if (clearImageCacheDialog) {
    ActionPromptDialog(
      title = stringResource(R.string.clear_image_cache),
      onDismiss = { clearImageCacheDialog = false },
      onConfirm = {
        coroutineScope.launch(Dispatchers.IO) {
          val urlsToPreserve = mutableSetOf<String>()
          val downloadedSongs =
            try {
              database.downloadedSongsByNameAsc().first()
            } catch (e: Exception) {
              emptyList()
            }
          downloadedSongs.forEach { song ->
            song.thumbnailUrl?.let { urlsToPreserve.add(it.encodeUtf8().sha256().hex()) }
            song.album?.thumbnailUrl?.let { urlsToPreserve.add(it.encodeUtf8().sha256().hex()) }
          }
          val directory = imageDiskCache.directory.toFile()
          if (directory.exists() && directory.isDirectory) {
            directory.listFiles()?.forEach { file ->
              if (file.isFile && !file.name.startsWith("journal")) {
                val isPreserved = urlsToPreserve.any { hash -> file.name.startsWith(hash) }
                if (!isPreserved) {
                  file.delete()
                }
              }
            }
          }
        }
        clearImageCacheDialog = false
      },
      onCancel = { clearImageCacheDialog = false },
      content = { Text(text = stringResource(R.string.clear_image_cache_dialog)) },
    )
  }

  if (showCacheWarningDialog) {
    AlertDialog(
      onDismissRequest = { showCacheWarningDialog = false },
      title = { Text(stringResource(R.string.cache_size_warning_title)) },
      text = {
        Text(
          stringResource(
            R.string.cache_size_warning_message,
            formatFileSize(cacheUsage),
            cacheType,
          ),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            onConfirmAction()
            showCacheWarningDialog = false
          },
        ) {
          Text(
            stringResource(R.string.cache_size_warning_confirm),
            color = MaterialTheme.colorScheme.error,
          )
        }
      },
      dismissButton = {
        TextButton(onClick = { showCacheWarningDialog = false }) {
          Text(stringResource(id = android.R.string.cancel))
        }
      },
    )
  }

  Column(
    Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
      )
      .verticalScroll(scrollState)
      .padding(horizontal = 16.dp),
  ) {
    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
      ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    StorageUsageCard(
      downloads = downloadCacheSize,
      songs = playerCacheSize,
      images = imageCacheSize,
    )

    Spacer(modifier = Modifier.height(8.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.storage),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.downloaded_songs)),
            icon = painterResource(R.drawable.storage),
            title = { Text(stringResource(R.string.downloaded_songs)) },
            description = { Text(text = formatFileSize(downloadCacheSize)) },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.storage),
            title = { Text("Automatic cache clear") },
            description = {
              val lastClear =
                remember {
                  context
                    .getSharedPreferences("aria_cache", android.content.Context.MODE_PRIVATE)
                    .getLong("cleared_at", 0L)
                }
              Text(
                "Song and image cache are cleared about every 6 days. Last cleared: " +
                  if (lastClear == 0L) "not yet"
                  else
                    java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM,
                        java.text.DateFormat.SHORT,
                      )
                      .format(java.util.Date(lastClear)),
              )
            },
          ),
          Material3SettingsItem(
            icon = painterResource(R.drawable.storage),
            title = { Text("Copy debug log") },
            description = {
              Text("Copies recent app activity (no passwords or cookies) to share when something breaks")
            },
            onClick = {
              val clipboard =
                context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                  as android.content.ClipboardManager
              clipboard.setPrimaryClip(
                android.content.ClipData.newPlainText(
                  "Aria debug log",
                  com.aria.music.utils.LogBuffer.dump(),
                )
              )
              android.widget.Toast.makeText(context, "Debug log copied", android.widget.Toast.LENGTH_SHORT)
                .show()
            },
          ),
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.clear_all_downloads)),
            icon = painterResource(R.drawable.clear_all),
            title = { Text(stringResource(R.string.clear_all_downloads)) },
            description = { Text(stringResource(R.string.clear_all_downloads_desc)) },
            onClick = { clearDownloads = true },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.song_cache),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.clear_song_cache)),
            icon = painterResource(R.drawable.cached),
            title = { Text(stringResource(R.string.clear_song_cache)) },
            description = { Text("${formatFileSize(playerCacheSize)} used") },
            onClick = { clearCacheDialog = true },
          ),
        ),
    )

    Spacer(modifier = Modifier.height(16.dp))

    Material3SettingsGroup(
      scrollState = scrollState,
      title = stringResource(R.string.image_cache),
      items =
        listOf(
          Material3SettingsItem(
            isHighlighted = (highlightKey == stringResource(R.string.clear_image_cache)),
            icon = painterResource(R.drawable.image),
            title = { Text(stringResource(R.string.clear_image_cache)) },
            description = { Text("${formatFileSize(imageCacheSize)} used") },
            onClick = { clearImageCacheDialog = true },
          ),
        ),
    )
    Spacer(Modifier.padding(bottom = 30.dp))

    Spacer(
      Modifier.windowInsetsPadding(
        LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
      ),
    )
  }

  TopAppBar(
    title = { Text(stringResource(R.string.storage)) },
    navigationIcon = {
      IconButton(
        onClick = navController::navigateUp,
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )
}

/** Total space Aria uses, split into downloads, song cache and image cache. */
@Composable
private fun StorageUsageCard(downloads: Long, songs: Long, images: Long) {
  val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
  val colors =
    listOf(
      MaterialTheme.colorScheme.primary,
      MaterialTheme.colorScheme.tertiary,
      MaterialTheme.colorScheme.secondary,
    )
  val parts = listOf("Downloads" to downloads, "Songs" to songs, "Images" to images)
  val total = parts.sumOf { it.second }
  androidx.compose.foundation.layout.Column(
    modifier =
      Modifier.fillMaxWidth()
        .glassCard(shape)
        .padding(horizontal = 20.dp, vertical = 18.dp),
  ) {
    androidx.compose.foundation.layout.Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
    ) {
      Text("Used by Aria", style = MaterialTheme.typography.titleMedium)
      Text(
        formatFileSize(total),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    Spacer(Modifier.height(12.dp))
    androidx.compose.foundation.layout.Row(
      modifier =
        Modifier.fillMaxWidth()
          .height(10.dp)
          .clip(androidx.compose.foundation.shape.RoundedCornerShape(5.dp)),
      horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(3.dp),
    ) {
      if (total <= 0L) {
        androidx.compose.foundation.layout.Box(
          Modifier.weight(1f)
            .height(10.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        )
      } else {
        parts.forEachIndexed { i, (_, size) ->
          if (size > 0L) {
            androidx.compose.foundation.layout.Box(
              Modifier.weight(size.toFloat())
                .height(10.dp)
                .background(colors[i]),
            )
          }
        }
      }
    }
    Spacer(Modifier.height(12.dp))
    androidx.compose.foundation.layout.Row(
      horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp),
    ) {
      parts.forEachIndexed { i, (name, size) ->
        androidx.compose.foundation.layout.Row(
          verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
          androidx.compose.foundation.layout.Box(
            Modifier.size(8.dp).background(colors[i], androidx.compose.foundation.shape.CircleShape),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            "$name ${formatFileSize(size)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}
