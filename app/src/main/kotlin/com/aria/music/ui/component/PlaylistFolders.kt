package com.aria.music.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.aria.music.ui.component.GlassAlertDialog as AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aria.music.R
import com.aria.music.constants.ListThumbnailSize
import com.aria.music.constants.ThumbnailCornerRadius
import com.aria.music.db.entities.Playlist
import com.aria.music.db.entities.PlaylistFolderEntity

private fun folderSubtitle(count: Int) = if (count == 1) "1 playlist" else "$count playlists"

@Composable
private fun FolderMenu(
  expanded: Boolean,
  onDismiss: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
) {
  DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
    DropdownMenuItem(
      text = { Text("Rename folder") },
      leadingIcon = { Icon(painterResource(R.drawable.edit), contentDescription = null) },
      onClick = {
        onDismiss()
        onRename()
      },
    )
    DropdownMenuItem(
      text = { Text("Delete folder") },
      leadingIcon = { Icon(painterResource(R.drawable.delete), contentDescription = null) },
      onClick = {
        onDismiss()
        onDelete()
      },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderListItem(
  folder: PlaylistFolderEntity,
  playlistCount: Int,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  ListItem(
    title = folder.name,
    subtitle = folderSubtitle(playlistCount),
    thumbnailContent = {
      Box(
        contentAlignment = Alignment.Center,
        modifier =
          Modifier.size(ListThumbnailSize)
            .clip(RoundedCornerShape(ThumbnailCornerRadius))
            .background(MaterialTheme.colorScheme.secondaryContainer),
      ) {
        Icon(
          painter = painterResource(R.drawable.folder),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.size(ListThumbnailSize / 2),
        )
      }
    },
    trailingContent = {
      Box {
        IconButton(onClick = { menuExpanded = true }) {
          Icon(painter = painterResource(R.drawable.more_vert), contentDescription = null)
        }
        FolderMenu(menuExpanded, { menuExpanded = false }, onRename, onDelete)
      }
    },
    modifier =
      modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true }),
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FolderGridItem(
  folder: PlaylistFolderEntity,
  playlistCount: Int,
  onClick: () -> Unit,
  onRename: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var menuExpanded by remember { mutableStateOf(false) }
  Box(modifier = modifier) {
    GridItem(
      title = {
        Text(
          text = folder.name,
          style = MaterialTheme.typography.bodyLarge,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      subtitle = {
        Text(
          text = folderSubtitle(playlistCount),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.secondary,
          maxLines = 1,
        )
      },
      thumbnailContent = {
        Box(
          contentAlignment = Alignment.Center,
          modifier =
            Modifier.fillMaxSize()
              .clip(RoundedCornerShape(ThumbnailCornerRadius))
              .background(MaterialTheme.colorScheme.secondaryContainer),
        ) {
          Icon(
            painter = painterResource(R.drawable.folder),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxSize(0.4f),
          )
        }
      },
      fillMaxWidth = true,
      modifier =
        Modifier.fillMaxWidth()
          .combinedClickable(onClick = onClick, onLongClick = { menuExpanded = true }),
    )
    FolderMenu(menuExpanded, { menuExpanded = false }, onRename, onDelete)
  }
}

@Composable
private fun SelectionCheck(selected: Boolean, modifier: Modifier = Modifier) {
  Box(
    contentAlignment = Alignment.Center,
    modifier =
      modifier
        .size(26.dp)
        .clip(CircleShape)
        .background(
          if (selected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        ),
  ) {
    if (selected) {
      Icon(
        painter = painterResource(R.drawable.check),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}

/** Playlist row used while multi-select is active: tapping toggles selection. */
@Composable
fun SelectablePlaylistListItem(
  playlist: Playlist,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) =
  PlaylistListItem(
    playlist = playlist,
    trailingContent = { SelectionCheck(selected, Modifier.padding(end = 12.dp)) },
    color =
      if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
    modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
  )

/** Playlist tile used while multi-select is active: tapping toggles selection. */
@Composable
fun SelectablePlaylistGridItem(
  playlist: Playlist,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.clickable(onClick = onClick)) {
    PlaylistGridItem(playlist = playlist, fillMaxWidth = true)
    SelectionCheck(selected, Modifier.align(Alignment.TopEnd).padding(18.dp))
  }
}

data class SelectionAction(val icon: Int, val label: String, val onClick: () -> Unit)

/** Floating bar shown at the bottom of the screen while playlists are being selected. */
@Composable
fun PlaylistSelectionBar(
  selectedCount: Int,
  onSelectAll: () -> Unit,
  onClose: () -> Unit,
  actions: List<SelectionAction>,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(28.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    tonalElevation = 6.dp,
    shadowElevation = 6.dp,
    modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
      IconButton(onClick = onClose) {
        Icon(painterResource(R.drawable.close), contentDescription = "Cancel selection")
      }
      Text(
        text = "$selectedCount selected",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.weight(1f),
      )
      IconButton(onClick = onSelectAll) {
        Icon(painterResource(R.drawable.select_all), contentDescription = "Select all")
      }
      actions.forEach { action ->
        IconButton(onClick = action.onClick, enabled = selectedCount > 0) {
          Icon(painterResource(action.icon), contentDescription = action.label)
        }
      }
    }
  }
}

/** Dialog to name a new folder or rename an existing one. */
@Composable
fun FolderNameDialog(
  title: String,
  initialName: String = "",
  onDismiss: () -> Unit,
  onDone: (String) -> Unit,
) {
  TextFieldDialog(
    icon = { Icon(painterResource(R.drawable.folder), contentDescription = null) },
    title = { Text(title) },
    initialTextFieldValue = TextFieldValue(initialName),
    placeholder = { Text("Folder name") },
    isInputValid = { it.isNotBlank() },
    onDone = onDone,
    onDismiss = onDismiss,
  )
}

/** Lets the user pick a destination folder, or create a new one. */
@Composable
fun MoveToFolderDialog(
  folders: List<PlaylistFolderEntity>,
  onDismiss: () -> Unit,
  onPick: (PlaylistFolderEntity) -> Unit,
  onNewFolder: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(painterResource(R.drawable.folder), contentDescription = null) },
    title = { Text("Move to folder") },
    text = {
      LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
        item {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onNewFolder)
                .padding(vertical = 12.dp, horizontal = 8.dp),
          ) {
            Icon(painterResource(R.drawable.add), contentDescription = null)
            Text("New folder", style = MaterialTheme.typography.bodyLarge)
          }
        }
        items(folders, key = { it.id }) { folder ->
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { onPick(folder) }
                .padding(vertical = 12.dp, horizontal = 8.dp),
          ) {
            Icon(painterResource(R.drawable.folder), contentDescription = null)
            Text(folder.name, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
    },
  )
}

/** Confirmation before deleting several playlists. */
@Composable
fun DeletePlaylistsDialog(
  playlists: List<Playlist>,
  onDismiss: () -> Unit,
  onConfirm: () -> Unit,
) {
  val synced = playlists.count { it.playlist.browseId != null }
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = { Icon(painterResource(R.drawable.delete), contentDescription = null) },
    title = {
      Text(if (playlists.size == 1) "Delete 1 playlist?" else "Delete ${playlists.size} playlists?")
    },
    text = {
      Column {
        Text(playlists.take(5).joinToString("\n") { "• " + it.playlist.name })
        if (playlists.size > 5) Text("…and ${playlists.size - 5} more")
        if (synced > 0) {
          Text(
            text =
              "\n$synced of these are linked to your YouTube Music account and will be " +
                "removed there too (same as deleting them one by one).",
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.delete)) } },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
    },
  )
}
