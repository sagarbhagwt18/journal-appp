package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.BackupFrequency
import com.example.data.ExportManager
import com.example.data.JournalRepository
import com.example.data.JournalThemeMode
import com.example.data.MediaStorage
import com.example.data.UiState
import com.example.ui.theme.MyJournalTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    LaunchedEffect(Unit) {
        if (currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { currentUser = Firebase.auth.currentUser },
                onUnauthenticated = {},
                scope = scope,
            )
        }
    }

    val user = currentUser
    if (user == null) {
        MyJournalTheme(themeMode = JournalThemeMode.SYSTEM) {
            AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
        }
    } else {
        key(user.uid) {
            AuthenticatedJournalApp(
                user = user,
                onPerformSignOut = {
                    signOut(credentialManager, scope) {
                        currentUser = null
                    }
                },
            )
        }
    }
}

@Composable
private fun AuthenticatedJournalApp(
    user: FirebaseUser,
    onPerformSignOut: () -> Unit,
) {
    val viewModel: MainViewModel = viewModel(
        key = user.uid,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val mediaStorage = MediaStorage(app)
                val exportManager = ExportManager(app, mediaStorage)
                MainViewModel(
                    repository = JournalRepository(db),
                    mediaStorage = mediaStorage,
                    exportManager = exportManager,
                    currentUserId = user.uid,
                    initialDisplayName = user.displayName ?: "",
                    initialEmail = user.email,
                    initialPhotoUrl = user.photoUrl?.toString(),
                )
            }
        },
    )

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.flushAutoSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(viewModel) {
        viewModel.snackbarEvents.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val entriesState by viewModel.entriesState.collectAsStateWithLifecycle()
    val notesState by viewModel.notesState.collectAsStateWithLifecycle()
    val foldersState by viewModel.foldersState.collectAsStateWithLifecycle()
    val attachmentsState by viewModel.attachmentsState.collectAsStateWithLifecycle()
    val backupsState by viewModel.backupsState.collectAsStateWithLifecycle()

    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val showBackup by viewModel.showBackupScreen.collectAsStateWithLifecycle()
    val displayedMonth by viewModel.displayedMonth.collectAsStateWithLifecycle()
    val selectedFolderFilter by viewModel.selectedFolderFilterId.collectAsStateWithLifecycle()
    val noteSearchQuery by viewModel.noteSearchQuery.collectAsStateWithLifecycle()
    val activeEditor by viewModel.activeEditor.collectAsStateWithLifecycle()
    val dateSheet by viewModel.datePickerSheetEntries.collectAsStateWithLifecycle()
    val isBusyExport by viewModel.isBusyExport.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val entries = (entriesState as? UiState.Success)?.data.orEmpty()
    val notes = (notesState as? UiState.Success)?.data.orEmpty()
    val folders = (foldersState as? UiState.Success)?.data.orEmpty()
    val attachments = (attachmentsState as? UiState.Success)?.data.orEmpty()
    val backups = (backupsState as? UiState.Success)?.data.orEmpty()
    val themeMode = JournalThemeMode.safeValueOf(profile?.themeMode)

    // SAF Launchers for real PDF / DOCX / ZIP Export & Restore
    var pendingExport by remember { mutableStateOf<Pair<ExportScope, ExportFormat>?>(null) }
    var pendingExportName by remember { mutableStateOf("export.pdf") }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
        val req = pendingExport
        if (uri != null && req != null) {
            viewModel.runExport(uri, pendingExportName, req.first, req.second)
        }
        pendingExport = null
    }

    val docxExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    ) { uri ->
        val req = pendingExport
        if (uri != null && req != null) {
            viewModel.runExport(uri, pendingExportName, req.first, req.second)
        }
        pendingExport = null
    }

    var pendingZipName by remember { mutableStateOf("my_journal_backup.zip") }
    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) viewModel.exportFullBackupZip(uri, pendingZipName)
    }

    val zipRestoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.restoreFromBackupZip(uri)
    }

    fun triggerExport(scope: ExportScope, format: ExportFormat) {
        val suggested = viewModel.suggestedExportFileName(scope, format)
        pendingExport = scope to format
        pendingExportName = suggested
        if (format == ExportFormat.PDF) {
            pdfExportLauncher.launch(suggested)
        } else {
            docxExportLauncher.launch(suggested)
        }
    }

    MyJournalTheme(themeMode = themeMode) {
        val editor = activeEditor
        if (editor != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                EditorScreen(
                    session = editor,
                    attachments = attachments.filter { it.ownerId == editor.id },
                    mediaStorage = viewModel.mediaStorage,
                    themeMode = themeMode,
                    onBack = viewModel::closeEditor,
                    onTitleChange = viewModel::updateEditorTitle,
                    onRichTextChange = viewModel::updateEditorRichText,
                    onFontFamilyChange = viewModel::updateEditorFontFamily,
                    onFontSizeChange = viewModel::updateEditorFontSize,
                    onTextAlignChange = viewModel::updateEditorTextAlign,
                    onTogglePin = viewModel::toggleEditorNotePin,
                    onAddAttachment = viewModel::addAttachmentFromUri,
                    onResizeImage = viewModel::resizeImageAttachment,
                    onRemoveAttachment = viewModel::removeAttachment,
                    onOpenAttachment = viewModel::openAttachment,
                    onExportCurrent = { fmt -> triggerExport(ExportScope.SINGLE_ENTRY, fmt) },
                    onCreateAnotherForDate = { dk ->
                        viewModel.flushAutoSave()
                        viewModel.openNewEntryForDate(dk)
                    },
                    onDeleteItem = viewModel::deleteActiveItem,
                )
            }
        } else if (showBackup) {
            BackupExportScreen(
                displayedMonth = displayedMonth,
                entryCount = entries.size,
                noteCount = notes.size,
                attachmentCount = attachments.size,
                backupFrequency = BackupFrequency.safeValueOf(profile?.backupFrequency),
                backups = backups,
                isBusy = isBusyExport,
                mediaStorage = viewModel.mediaStorage,
                onBack = viewModel::closeBackupExportScreen,
                onExportScope = { scope, fmt -> triggerExport(scope, fmt) },
                onExportFullZip = {
                    val name = "my_journal_backup_${displayedMonth.prefix()}.zip"
                    pendingZipName = name
                    zipExportLauncher.launch(name)
                },
                onRestoreZip = {
                    zipRestoreLauncher.launch(arrayOf("application/zip", "application/octet-stream"))
                },
                onSetBackupFrequency = viewModel::setBackupFrequency,
            )
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets.navigationBars,
                            ) {
                                NavigationBarItem(
                                    selected = selectedTab == AppTab.JOURNAL,
                                    onClick = { viewModel.selectTab(AppTab.JOURNAL) },
                                    icon = {
                                        Icon(
                                            if (selectedTab == AppTab.JOURNAL) Icons.Filled.Book else Icons.Outlined.Book,
                                            contentDescription = "Journal",
                                        )
                                    },
                                    label = { Text("Journal") },
                                    modifier = Modifier.testTag("nav_journal"),
                                )
                                NavigationBarItem(
                                    selected = selectedTab == AppTab.NOTES,
                                    onClick = { viewModel.selectTab(AppTab.NOTES) },
                                    icon = {
                                        Icon(
                                            if (selectedTab == AppTab.NOTES) Icons.Filled.Description else Icons.Outlined.Description,
                                            contentDescription = "Notes",
                                        )
                                    },
                                    label = { Text("Notes") },
                                    modifier = Modifier.testTag("nav_notes"),
                                )
                                NavigationBarItem(
                                    selected = selectedTab == AppTab.SETTINGS,
                                    onClick = { viewModel.selectTab(AppTab.SETTINGS) },
                                    icon = {
                                        Icon(
                                            if (selectedTab == AppTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                            contentDescription = "Settings",
                                        )
                                    },
                                    label = { Text("Settings") },
                                    modifier = Modifier.testTag("nav_settings"),
                                )
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (useRail) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                            ) {
                                NavigationRailItem(
                                    selected = selectedTab == AppTab.JOURNAL,
                                    onClick = { viewModel.selectTab(AppTab.JOURNAL) },
                                    icon = {
                                        Icon(
                                            if (selectedTab == AppTab.JOURNAL) Icons.Filled.Book else Icons.Outlined.Book,
                                            contentDescription = "Journal",
                                        )
                                    },
                                    label = { Text("Journal") },
                                )
                                NavigationRailItem(
                                    selected = selectedTab == AppTab.NOTES,
                                    onClick = { viewModel.selectTab(AppTab.NOTES) },
                                    icon = {
                                        Icon(
                                            if (selectedTab == AppTab.NOTES) Icons.Filled.Description else Icons.Outlined.Description,
                                            contentDescription = "Notes",
                                        )
                                    },
                                    label = { Text("Notes") },
                                )
                                NavigationRailItem(
                                    selected = selectedTab == AppTab.SETTINGS,
                                    onClick = { viewModel.selectTab(AppTab.SETTINGS) },
                                    icon = {
                                        Icon(
                                            if (selectedTab == AppTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                                            contentDescription = "Settings",
                                        )
                                    },
                                    label = { Text("Settings") },
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f)) {
                            when (selectedTab) {
                                AppTab.JOURNAL -> DashboardScreen(
                                    displayName = profile?.displayName ?: user.displayName ?: "",
                                    displayedMonth = displayedMonth,
                                    entries = entries,
                                    notes = notes,
                                    folders = folders,
                                    dateSheetEntries = dateSheet,
                                    onOpenSettings = { viewModel.selectTab(AppTab.SETTINGS) },
                                    onCreateEntry = viewModel::openTodayEntry,
                                    onCreateNote = { viewModel.openNewNote() },
                                    onPrevMonth = { viewModel.navigateMonth(-1) },
                                    onNextMonth = { viewModel.navigateMonth(1) },
                                    onJumpToday = viewModel::jumpToTodayMonth,
                                    onDateTap = viewModel::onDateTapped,
                                    onOpenEntry = viewModel::openExistingEntry,
                                    onCreateAdditionalEntryForDate = viewModel::openNewEntryForDate,
                                    onDismissDateSheet = viewModel::dismissDatePickerSheet,
                                    onOpenFolder = viewModel::openFolder,
                                    onCreateFolder = viewModel::createFolder,
                                )

                                AppTab.NOTES -> NotesScreen(
                                    notes = notes,
                                    folders = folders,
                                    selectedFolderId = selectedFolderFilter,
                                    searchQuery = noteSearchQuery,
                                    onSelectFolder = viewModel::openFolder,
                                    onSearchChange = viewModel::updateNoteSearch,
                                    onOpenNote = viewModel::openExistingNote,
                                    onCreateNote = viewModel::openNewNote,
                                    onCreateFolder = viewModel::createFolder,
                                    onRenameFolder = viewModel::renameFolder,
                                    onDeleteFolder = viewModel::deleteFolder,
                                    onTogglePin = viewModel::toggleNotePin,
                                    onRenameNote = viewModel::renameNote,
                                    onMoveNote = viewModel::moveNote,
                                    onDeleteNote = viewModel::deleteNoteById,
                                )

                                AppTab.SETTINGS -> {
                                    val cacheBytes = remember(attachments.size) {
                                        viewModel.mediaStorage.getCacheBytes(user.uid)
                                    }
                                    SettingsScreen(
                                        profile = profile,
                                        fallbackName = user.displayName ?: "",
                                        fallbackEmail = user.email,
                                        fallbackPhotoUrl = user.photoUrl?.toString(),
                                        cacheSizeLabel = viewModel.mediaStorage.formatFileSize(cacheBytes),
                                        onSetThemeMode = viewModel::setThemeMode,
                                        onSetDefaultFontFamily = viewModel::setDefaultFontFamily,
                                        onSetDefaultFontSize = viewModel::setDefaultFontSize,
                                        onUpdateDisplayName = viewModel::updateDisplayName,
                                        onOpenBackupExport = viewModel::openBackupExportScreen,
                                        onClearLocalCache = viewModel::clearLocalMediaCache,
                                        onSignOut = onPerformSignOut,
                                        onDeleteAccountAndData = {
                                            viewModel.deleteAccountAndData(onPerformSignOut)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
