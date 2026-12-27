package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.DEFAULT_NOTES_FOLDER_ID
import com.example.data.DEFAULT_NOTES_FOLDER_NAME
import com.example.data.DateUtils
import com.example.data.Folder
import com.example.data.Note

@Composable
fun NotesScreen(
    notes: List<Note>,
    folders: List<Folder>,
    selectedFolderId: String?,
    searchQuery: String,
    onSelectFolder: (String?) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenNote: (Note) -> Unit,
    onCreateNote: (String) -> Unit,
    onCreateFolder: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onDeleteFolder: (Folder) -> Unit,
    onTogglePin: (Note) -> Unit,
    onRenameNote: (String, String) -> Unit,
    onMoveNote: (String, String) -> Unit,
    onDeleteNote: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val effectiveFolders = remember(folders) {
        if (folders.any { it.defaultFolder }) folders
        else listOf(Folder(id = DEFAULT_NOTES_FOLDER_ID, name = DEFAULT_NOTES_FOLDER_NAME, defaultFolder = true)) + folders
    }
    val foldersById = remember(effectiveFolders) { effectiveFolders.associateBy { it.id } }

    val filteredNotes = remember(notes, selectedFolderId, searchQuery) {
        val q = searchQuery.trim().lowercase()
        notes.filter { note ->
            val folderMatches = selectedFolderId == null || note.folderId == selectedFolderId
            val searchMatches = q.isEmpty() ||
                note.title.lowercase().contains(q) ||
                note.plainTextPreview.lowercase().contains(q)
            folderMatches && searchMatches
        }
    }
    val pinnedNotes = remember(filteredNotes) { filteredNotes.filter { it.pinned } }
    val regularNotes = remember(filteredNotes) { filteredNotes.filter { !it.pinned } }

    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var renamingNote by remember { mutableStateOf<Note?>(null) }
    var renameNoteText by remember { mutableStateOf("") }
    var movingNote by remember { mutableStateOf<Note?>(null) }
    var folderOptionsTarget by remember { mutableStateOf<Folder?>(null) }
    var renamingFolder by remember { mutableStateOf<Folder?>(null) }
    var renameFolderText by remember { mutableStateOf("") }

    val activeFolder = selectedFolderId?.let { foldersById[it] }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { onCreateNote(selectedFolderId ?: DEFAULT_NOTES_FOLDER_ID) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("notes_fab_create"),
            ) {
                Icon(imageVector = Icons.Outlined.Add, contentDescription = "New note")
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Header
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = activeFolder?.name ?: "Notes",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "${filteredNotes.size} ${if (filteredNotes.size == 1) "note" else "notes"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (activeFolder != null && !activeFolder.defaultFolder) {
                                IconButton(
                                    onClick = { folderOptionsTarget = activeFolder },
                                    modifier = Modifier.testTag("manage_folder_button"),
                                ) {
                                    Icon(Icons.Outlined.MoreVert, contentDescription = "Folder options")
                                }
                            }
                            IconButton(
                                onClick = { showCreateFolderDialog = true },
                                modifier = Modifier.testTag("notes_new_folder_button"),
                            ) {
                                Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Create folder")
                            }
                        }
                    }
                }

                // Search Bar
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search notes…") },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("notes_search_input"),
                    )
                }

                // Folder Filter Chips
                item {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = selectedFolderId == null,
                                onClick = { onSelectFolder(null) },
                                label = { Text("All (${notes.size})") },
                                modifier = Modifier.testTag("folder_chip_all"),
                            )
                        }
                        items(effectiveFolders, key = { it.id }) { folder ->
                            val cnt = notes.count { it.folderId == folder.id }
                            FilterChip(
                                selected = selectedFolderId == folder.id,
                                onClick = { onSelectFolder(folder.id) },
                                label = { Text("${folder.name} ($cnt)") },
                                modifier = Modifier.testTag("folder_chip_${folder.id}"),
                            )
                        }
                    }
                }

                // Empty State
                if (filteredNotes.isEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 56.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(44.dp),
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) "No matching notes" else "No notes here yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "Try another search term or switch folders."
                                } else {
                                    "Capture quick ideas, reading lists, and thoughts separately from your daily journal."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }

                // Pinned Section
                if (pinnedNotes.isNotEmpty()) {
                    item {
                        Text(
                            text = "Pinned",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(pinnedNotes, key = { "pin_${it.id}" }) { note ->
                        NoteCard(
                            note = note,
                            folderName = foldersById[note.folderId]?.name ?: DEFAULT_NOTES_FOLDER_NAME,
                            onClick = { onOpenNote(note) },
                            onTogglePin = { onTogglePin(note) },
                            onRename = {
                                renameNoteText = note.title
                                renamingNote = note
                            },
                            onMove = { movingNote = note },
                            onDelete = { onDeleteNote(note.id) },
                        )
                    }
                }

                // Regular Notes Section
                if (regularNotes.isNotEmpty()) {
                    if (pinnedNotes.isNotEmpty()) {
                        item {
                            Text(
                                text = "Others",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                    items(regularNotes, key = { it.id }) { note ->
                        NoteCard(
                            note = note,
                            folderName = foldersById[note.folderId]?.name ?: DEFAULT_NOTES_FOLDER_NAME,
                            onClick = { onOpenNote(note) },
                            onTogglePin = { onTogglePin(note) },
                            onRename = {
                                renameNoteText = note.title
                                renamingNote = note
                            },
                            onMove = { movingNote = note },
                            onDelete = { onDeleteNote(note.id) },
                        )
                    }
                }

                item { Spacer(modifier = Modifier.height(72.dp)) }
            }
        }
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            title = { Text("New Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it.take(80) },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateFolder(newFolderName)
                        newFolderName = ""
                        showCreateFolderDialog = false
                    },
                    enabled = newFolderName.isNotBlank(),
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") }
            },
        )
    }

    // Rename Note Dialog
    renamingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingNote = null },
            title = { Text("Rename Note") },
            text = {
                OutlinedTextField(
                    value = renameNoteText,
                    onValueChange = { renameNoteText = it.take(200) },
                    label = { Text("Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameNote(target.id, renameNoteText)
                        renamingNote = null
                    },
                    enabled = renameNoteText.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingNote = null }) { Text("Cancel") }
            },
        )
    }

    // Move Note Dialog
    movingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { movingNote = null },
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    effectiveFolders.forEach { folder ->
                        Surface(
                            onClick = {
                                onMoveNote(target.id, folder.id)
                                movingNote = null
                            },
                            shape = MaterialTheme.shapes.small,
                            color = if (folder.id == target.folderId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (folder.id == target.folderId) "✓ ${folder.name}" else folder.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { movingNote = null }) { Text("Close") }
            },
        )
    }

    // Manage Custom Folder Dialog
    folderOptionsTarget?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderOptionsTarget = null },
            title = { Text(folder.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            renameFolderText = folder.name
                            renamingFolder = folder
                            folderOptionsTarget = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Rename folder") }
                    TextButton(
                        onClick = {
                            onDeleteFolder(folder)
                            folderOptionsTarget = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Delete folder (keeps notes)",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { folderOptionsTarget = null }) { Text("Close") }
            },
        )
    }

    renamingFolder?.let { folder ->
        AlertDialog(
            onDismissRequest = { renamingFolder = null },
            title = { Text("Rename Folder") },
            text = {
                OutlinedTextField(
                    value = renameFolderText,
                    onValueChange = { renameFolderText = it.take(80) },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameFolder(folder.id, renameFolderText)
                        renamingFolder = null
                    },
                    enabled = renameFolderText.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingFolder = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun NoteCard(
    note: Note,
    folderName: String,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onRename: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (note.pinned) MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("note_card_${note.id}"),
    ) {
        Column(
            modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 14.dp, end = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (note.pinned) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = note.title.ifBlank { "Untitled Note" },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.testTag("note_menu_${note.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = "Note options",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (note.pinned) "Unpin" else "Pin note") },
                            leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                            onClick = { menuExpanded = false; onTogglePin() },
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                            onClick = { menuExpanded = false; onRename() },
                        )
                        DropdownMenuItem(
                            text = { Text("Move to folder") },
                            leadingIcon = { Icon(Icons.Outlined.DriveFileMove, contentDescription = null) },
                            onClick = { menuExpanded = false; onMove() },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = { menuExpanded = false; onDelete() },
                        )
                    }
                }
            }
            if (note.plainTextPreview.isNotBlank()) {
                Text(
                    text = note.plainTextPreview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(end = 12.dp, top = 2.dp),
            ) {
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
                Text(
                    text = DateUtils.formatTimestamp(note.updatedAt ?: note.createdAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (note.attachmentCount > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AttachFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "${note.attachmentCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
