package com.aria.music.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import com.aria.music.ui.component.glassCard
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.aria.music.LocalPlayerAwareWindowInsets
import com.aria.music.R
import com.aria.music.db.entities.Song
import com.aria.music.ui.component.IconButton
import com.aria.music.ui.component.Material3SettingsGroup
import com.aria.music.ui.component.Material3SettingsItem
import com.aria.music.ui.menu.AddToPlaylistDialogOnline
import com.aria.music.ui.menu.CsvColumnMappingDialog
import com.aria.music.ui.menu.CsvImportProgressDialog
import com.aria.music.ui.menu.LoadingScreen
import com.aria.music.ui.utils.backToMain
import com.aria.music.utils.launchSafely
import com.aria.music.viewmodels.BackupRestoreViewModel
import com.aria.music.viewmodels.ConvertedSongLog
import com.aria.music.viewmodels.CsvImportState
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class BackupSubScreen {
  MAIN,
  IMPORT,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupAndRestore(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  viewModel: BackupRestoreViewModel = hiltViewModel(),
  highlightKey: String? = null,
) {
  var importedTitle by remember { mutableStateOf("") }
  val importedSongs = remember { mutableStateListOf<Song>() }
  var showChoosePlaylistDialogOnline by rememberSaveable { mutableStateOf(false) }

  var isProgressStarted by rememberSaveable { mutableStateOf(false) }

  var progressPercentage by rememberSaveable { mutableIntStateOf(0) }

  var csvImportState by remember { mutableStateOf<CsvImportState?>(null) }
  var showCsvColumnMapping by rememberSaveable { mutableStateOf(false) }
  var showCsvImportProgress by rememberSaveable { mutableStateOf(false) }
  var csvImportProgress by rememberSaveable { mutableIntStateOf(0) }
  val csvRecentLogs = remember { mutableStateListOf<ConvertedSongLog>() }
  var pendingCsvUri by remember { mutableStateOf<android.net.Uri?>(null) }

  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  val backupLauncher =
    rememberLauncherForActivityResult(
      ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { uri ->
      if (uri != null) {
        coroutineScope.launch { viewModel.backup(context, uri) }
      }
    }
  val restoreLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri != null) {
        coroutineScope.launch { viewModel.restore(context, uri) }
      }
    }
  val importPlaylistFromCsv =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      pendingCsvUri = uri
      coroutineScope.launch {
        val previewState = viewModel.previewCsvFile(context, uri)
        csvImportState = previewState
        showCsvColumnMapping = true
      }
    }
  val importM3uLauncherOnline =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      coroutineScope.launch {
        val result = viewModel.loadM3UOnline(context, uri)
        importedSongs.clear()
        importedSongs.addAll(result)

        if (importedSongs.isNotEmpty()) {
          showChoosePlaylistDialogOnline = true
        }
      }
    }

  var currentScreen by rememberSaveable { mutableStateOf(BackupSubScreen.MAIN) }

  val (autoFolder, setAutoFolder) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.AutoBackupFolderKey, "")
  val (autoEnabled, setAutoEnabled) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.AutoBackupEnabledKey, true)
  val (includeSettings, setIncludeSettings) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.BackupIncludeSettingsKey, false)
  val (includeLogins, setIncludeLogins) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.BackupIncludeLoginsKey, false)
  val (autoIncludeLogins, setAutoIncludeLogins) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.AutoBackupIncludeLoginsKey, false)
  val (lastBackup, _) =
    com.aria.music.utils.rememberPreference(com.aria.music.constants.LastBackupKey, 0L)
  val folderLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.takePersistableUriPermission(
            uri,
            android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
              android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
          )
        }
        setAutoFolder(uri.toString())
        coroutineScope.launch {
          val ok = com.aria.music.utils.AutoBackup.runNow(context, viewModel.database)
          android.widget.Toast.makeText(
              context,
              if (ok) "Backup saved to that folder" else "Couldn't write to that folder",
              android.widget.Toast.LENGTH_SHORT,
            )
            .show()
        }
      }
    }

  BackHandler(enabled = currentScreen != BackupSubScreen.MAIN) {
    currentScreen = BackupSubScreen.MAIN
  }

  Crossfade(targetState = currentScreen, label = "BackupSubScreen") { screen ->
    Column(
      Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal),
        )
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp),
    ) {
      Spacer(
        Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top),
        ),
      )

      when (screen) {
        BackupSubScreen.MAIN -> {
          Spacer(modifier = Modifier.height(12.dp))

          BackupCard {
            Text(
              "LAST BACKUP",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              if (lastBackup == 0L) "No backup yet"
              else java.text.DateFormat.getDateTimeInstance().format(java.util.Date(lastBackup)),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              if (includeSettings && includeLogins) "Playlists, history, stats, settings and logins"
              else if (includeSettings) "Playlists, history, stats and settings"
              else "Playlists, history and stats",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.material3.Button(
              onClick = {
                if (autoFolder.isNotBlank()) {
                  coroutineScope.launch {
                    val ok = com.aria.music.utils.AutoBackup.runNow(context, viewModel.database)
                    android.widget.Toast.makeText(
                        context,
                        if (ok) "Backup saved" else "Couldn't write to the backup folder",
                        android.widget.Toast.LENGTH_SHORT,
                      )
                      .show()
                  }
                } else {
                  val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                  backupLauncher.launchSafely(
                    "${context.getString(R.string.app_name)}_${LocalDateTime.now().format(formatter)}.backup",
                    context,
                  )
                }
              },
              modifier = Modifier.weight(1f).height(52.dp),
            ) {
              Text("Back up now")
            }
            androidx.compose.material3.OutlinedButton(
              onClick = { restoreLauncher.launchSafely(arrayOf("application/octet-stream"), context) },
              modifier = Modifier.weight(1f).height(52.dp),
            ) {
              Text("Restore")
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          BackupCard {
            Text(
              "INCLUDE",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            BackupToggleRow(
              title = "Playlists, library, history and stats",
              subtitle = "Always included",
              checked = true,
              enabled = false,
              onChange = {},
            )
            BackupToggleRow(
              title = "Settings and theme",
              subtitle = "Settings only. Your Spotify and YouTube Music accounts are not saved",
              checked = includeSettings,
              onChange = setIncludeSettings,
            )
            BackupToggleRow(
              title = "Full backup: include logins",
              subtitle = "Also saves your Spotify and YouTube Music logins, so keep the file private",
              checked = includeLogins && includeSettings,
              enabled = includeSettings,
              onChange = setIncludeLogins,
            )
          }

          Spacer(modifier = Modifier.height(12.dp))
          BackupCard {
            BackupToggleRow(
              title = "Auto backup",
              subtitle = "Weekly, saved to the folder below",
              checked = autoEnabled && autoFolder.isNotBlank(),
              onChange = {
                if (autoFolder.isBlank()) folderLauncher.launch(null) else setAutoEnabled(it)
              },
            )
            BackupToggleRow(
              title = "Auto backup: include logins",
              subtitle = "Full backup. Also saves your Spotify and YouTube Music logins, so keep the folder private",
              checked = autoIncludeLogins && includeSettings,
              enabled = includeSettings,
              onChange = setAutoIncludeLogins,
            )
            androidx.compose.foundation.layout.Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier =
                Modifier.fillMaxWidth()
                  .clickable { folderLauncher.launch(null) }
                  .padding(vertical = 10.dp),
            ) {
              Column(Modifier.weight(1f)) {
                Text("Save to", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                  if (autoFolder.isBlank()) "Choose a folder"
                  else android.net.Uri.parse(autoFolder).lastPathSegment.orEmpty(),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          Spacer(modifier = Modifier.height(12.dp))
          Material3SettingsGroup(
            items =
              listOf(
                Material3SettingsItem(
                  title = { Text("Import") },
                  description = { Text("Playlists from m3u / csv files, or another backup") },
                  icon = painterResource(R.drawable.restore),
                  onClick = { currentScreen = BackupSubScreen.IMPORT },
                ),
              ),
          )
        }
        BackupSubScreen.IMPORT -> {

          Spacer(modifier = Modifier.height(16.dp))

          Material3SettingsGroup(
            title = "Import Data",
            items =
              listOf(
                Material3SettingsItem(
                  title = { Text("Import from local file") },
                  icon = painterResource(R.drawable.restore),
                  onClick = {
                    restoreLauncher.launchSafely(arrayOf("application/octet-stream"), context)
                  },
                ),
                Material3SettingsItem(
                  title = { Text("Import 'm3u' Playlist") },
                  icon = painterResource(R.drawable.playlist_add),
                  onClick = { importM3uLauncherOnline.launchSafely(arrayOf("audio/*"), context) },
                ),
                Material3SettingsItem(
                  title = { Text("Import 'csv' Playlist") },
                  icon = painterResource(R.drawable.playlist_add),
                  onClick = {
                    importPlaylistFromCsv.launchSafely(
                      arrayOf(
                        "text/csv",
                        "text/comma-separated-values",
                        "application/csv",
                        "text/plain",
                      ),
                      context,
                    )
                  },
                ),
              ),
          )
        }
      }

      Spacer(
        Modifier.windowInsetsPadding(
          LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom),
        ),
      )
    }
  }
  val titleRes =
    when (currentScreen) {
      BackupSubScreen.MAIN -> stringResource(R.string.backup_restore)
      BackupSubScreen.IMPORT -> "Import"
    }

  TopAppBar(
    title = { Text(titleRes) },
    navigationIcon = {
      IconButton(
        onClick = {
          if (currentScreen != BackupSubScreen.MAIN) {
            currentScreen = BackupSubScreen.MAIN
          } else {
            navController.navigateUp()
          }
        },
        onLongClick = navController::backToMain,
      ) {
        Icon(
          painterResource(R.drawable.arrow_back),
          contentDescription = null,
        )
      }
    },
  )

  AddToPlaylistDialogOnline(
    isVisible = showChoosePlaylistDialogOnline,
    allowSyncing = false,
    initialTextFieldValue = importedTitle,
    songs = importedSongs,
    onDismiss = { showChoosePlaylistDialogOnline = false },
    onProgressStart = { newVal -> isProgressStarted = newVal },
    onPercentageChange = { newPercentage -> progressPercentage = newPercentage },
  )

  LaunchedEffect(progressPercentage, isProgressStarted) {
    if (isProgressStarted && progressPercentage == 99) {
      delay(10000)
      if (progressPercentage == 99) {
        isProgressStarted = false
        progressPercentage = 0
      }
    }
  }

  LoadingScreen(
    isVisible = isProgressStarted,
    value = progressPercentage,
  )

  csvImportState?.let { state ->
    CsvColumnMappingDialog(
      isVisible = showCsvColumnMapping,
      csvState = state,
      onDismiss = {
        showCsvColumnMapping = false
        csvImportState = null
      },
      onConfirm = { mappingState ->
        showCsvColumnMapping = false
        csvImportState = mappingState
        pendingCsvUri?.let { uri ->
          showCsvImportProgress = true
          coroutineScope.launch(Dispatchers.Default) {
            val result =
              viewModel.importPlaylistFromCsv(
                context,
                uri,
                mappingState,
                onProgress = { progress -> csvImportProgress = progress },
                onLogUpdate = { logs ->
                  csvRecentLogs.clear()
                  csvRecentLogs.addAll(logs)
                },
              )
            importedSongs.clear()
            importedSongs.addAll(result)
            if (result.isNotEmpty()) {
              showCsvImportProgress = false
              csvImportProgress = 0
              csvRecentLogs.clear()
              showChoosePlaylistDialogOnline = true
            }
          }
        }
      },
    )
  }

  CsvImportProgressDialog(
    isVisible = showCsvImportProgress,
    progress = csvImportProgress,
    recentLogs = csvRecentLogs.toList(),
    onDismiss = {},
  )
}


@Composable
private fun BackupCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
  val glass = com.aria.music.ui.component.useGlassSurfaces()
  androidx.compose.foundation.layout.Column(
    verticalArrangement = Arrangement.spacedBy(4.dp),
    modifier =
      Modifier.fillMaxWidth()
        .then(
          Modifier.glassCard(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)),
        )
        .padding(horizontal = 20.dp, vertical = 16.dp),
    content = content,
  )
}

@Composable
private fun BackupToggleRow(
  title: String,
  subtitle: String?,
  checked: Boolean,
  onChange: (Boolean) -> Unit,
  enabled: Boolean = true,
) {
  androidx.compose.foundation.layout.Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
  ) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
      Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
      if (subtitle != null) {
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    androidx.compose.material3.Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
  }
}
