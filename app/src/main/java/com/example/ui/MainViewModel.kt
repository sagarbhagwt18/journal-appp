package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Attachment
import com.example.data.AttachmentKind
import com.example.data.AttachmentOwnerType
import com.example.data.BackupFrequency
import com.example.data.BackupProvider
import com.example.data.BackupRecord
import com.example.data.BackupStatus
import com.example.data.DEFAULT_NOTES_FOLDER_ID
import com.example.data.DateUtils
import com.example.data.ExportItem
import com.example.data.ExportManager
import com.example.data.Folder
import com.example.data.JournalEntry
import com.example.data.JournalFontFamily
import com.example.data.JournalRepository
import com.example.data.JournalTextAlign
import com.example.data.JournalThemeMode
import com.example.data.MediaStorage
import com.example.data.Note
import com.example.data.RichTextState
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.YearMonthKey
import com.example.data.generateDocId
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

enum class AppTab {
    JOURNAL, NOTES, SETTINGS
}

enum class SaveStatus {
    SAVED, SAVING, UNSAVED, ERROR
}

enum class EditorTargetType {
    ENTRY, NOTE
}

enum class ExportFormat(val label: String, val mimeType: String, val ext: String) {
    PDF("PDF", "application/pdf", "pdf"),
    DOCX("DOCX", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx"),
}

enum class ExportScope(val label: String) {
    SINGLE_ENTRY("Current entry"),
    MONTH("Current month"),
    YEAR("Current year"),
    ALL_ENTRIES("All journal entries"),
    ALL_NOTES("All notes"),
}

data class ActiveEditorSession(
    val id: String,
    val type: EditorTargetType,
    val isNew: Boolean,
    val dateKey: String, // for ENTRY
    val folderId: String, // for NOTE
    val pinned: Boolean, // for NOTE
    val title: String,
    val richText: RichTextState,
    val fontFamily: JournalFontFamily,
    val fontSizeSp: Int,
    val textAlign: JournalTextAlign,
    val createdAtLabel: String,
    val updatedAtLabel: String,
    val saveStatus: SaveStatus = SaveStatus.SAVED,
)

class MainViewModel(
    private val repository: JournalRepository,
    val mediaStorage: MediaStorage,
    private val exportManager: ExportManager,
    private val currentUserId: String,
    initialDisplayName: String,
    initialEmail: String?,
    initialPhotoUrl: String?,
) : ViewModel() {

    private companion object {
        const val TAG = "MainVM"
        const val STOP_TIMEOUT_MS = 5000L
        const val AUTOSAVE_DEBOUNCE_MS = 850L
    }

    // --- Navigation State ---
    private val _selectedTab = MutableStateFlow(AppTab.JOURNAL)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _showBackupScreen = MutableStateFlow(false)
    val showBackupScreen: StateFlow<Boolean> = _showBackupScreen.asStateFlow()

    private val _displayedMonth = MutableStateFlow(YearMonthKey.current())
    val displayedMonth: StateFlow<YearMonthKey> = _displayedMonth.asStateFlow()

    private val _selectedFolderFilterId = MutableStateFlow<String?>(null)
    val selectedFolderFilterId: StateFlow<String?> = _selectedFolderFilterId.asStateFlow()

    private val _noteSearchQuery = MutableStateFlow("")
    val noteSearchQuery: StateFlow<String> = _noteSearchQuery.asStateFlow()

    private val _activeEditor = MutableStateFlow<ActiveEditorSession?>(null)
    val activeEditor: StateFlow<ActiveEditorSession?> = _activeEditor.asStateFlow()

    private val _datePickerSheetEntries = MutableStateFlow<Pair<String, List<JournalEntry>>?>(null)
    val datePickerSheetEntries: StateFlow<Pair<String, List<JournalEntry>>?> = _datePickerSheetEntries.asStateFlow()

    private val _isBusyExport = MutableStateFlow(false)
    val isBusyExport: StateFlow<Boolean> = _isBusyExport.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents = _snackbarEvents.asSharedFlow()

    private var autoSaveJob: Job? = null
    private var editorDirty = false

    // --- Real-Time Firestore Streams (Two-Tier Error Unwrapping) ---
    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { e -> emit(unwrapFlowError(e, "Failed to load profile")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val entriesState: StateFlow<UiState<List<JournalEntry>>> = repository.observeEntries(currentUserId)
        .map<List<JournalEntry>, UiState<List<JournalEntry>>> { UiState.Success(it) }
        .catch { e -> emit(unwrapFlowError(e, "Failed to load journal entries")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val notesState: StateFlow<UiState<List<Note>>> = repository.observeNotes(currentUserId)
        .map<List<Note>, UiState<List<Note>>> { UiState.Success(it) }
        .catch { e -> emit(unwrapFlowError(e, "Failed to load notes")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val foldersState: StateFlow<UiState<List<Folder>>> = repository.observeFolders(currentUserId)
        .map<List<Folder>, UiState<List<Folder>>> { UiState.Success(it) }
        .catch { e -> emit(unwrapFlowError(e, "Failed to load folders")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val attachmentsState: StateFlow<UiState<List<Attachment>>> = repository.observeAttachments(currentUserId)
        .map<List<Attachment>, UiState<List<Attachment>>> { UiState.Success(it) }
        .catch { e -> emit(unwrapFlowError(e, "Failed to load attachments")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val backupsState: StateFlow<UiState<List<BackupRecord>>> = repository.observeBackups(currentUserId)
        .map<List<BackupRecord>, UiState<List<BackupRecord>>> { UiState.Success(it) }
        .catch { e -> emit(unwrapFlowError(e, "Failed to load backup history")) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    init {
        viewModelScope.launch {
            val res = repository.ensureAccountInitialized(initialDisplayName, initialEmail, initialPhotoUrl)
            if (res.isFailure) {
                Log.w(TAG, "Profile initialization failed", res.exceptionOrNull())
            }
        }
    }

    private fun unwrapFlowError(error: Throwable, fallback: String): UiState.Error {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val root = firestoreError ?: error
        Log.w(TAG, fallback, root)
        return UiState.Error(root.message ?: fallback)
    }

    // --- Helpers to read current lists safely ---
    private fun currentProfile(): UserProfile? = (profileState.value as? UiState.Success)?.data
    private fun currentEntries(): List<JournalEntry> = (entriesState.value as? UiState.Success)?.data.orEmpty()
    private fun currentNotes(): List<Note> = (notesState.value as? UiState.Success)?.data.orEmpty()
    private fun currentFolders(): List<Folder> = (foldersState.value as? UiState.Success)?.data.orEmpty()
    private fun currentAttachments(): List<Attachment> = (attachmentsState.value as? UiState.Success)?.data.orEmpty()

    private fun defaultFontFamily(): JournalFontFamily =
        JournalFontFamily.safeValueOf(currentProfile()?.defaultFontFamily)

    private fun defaultFontSize(): Int =
        (currentProfile()?.defaultFontSizeSp ?: 16L).toInt().coerceIn(12, 28)

    // --- Navigation Actions ---
    fun selectTab(tab: AppTab) {
        _showBackupScreen.value = false
        _selectedTab.value = tab
    }

    fun openBackupExportScreen() {
        _showBackupScreen.value = true
    }

    fun closeBackupExportScreen() {
        _showBackupScreen.value = false
    }

    fun navigateMonth(delta: Int) {
        _displayedMonth.value = _displayedMonth.value.plusMonths(delta)
    }

    fun jumpToTodayMonth() {
        _displayedMonth.value = YearMonthKey.current()
    }

    fun openFolder(folderId: String?) {
        _selectedFolderFilterId.value = folderId
        _showBackupScreen.value = false
        _selectedTab.value = AppTab.NOTES
    }

    fun updateNoteSearch(query: String) {
        _noteSearchQuery.value = query
    }

    fun dismissDatePickerSheet() {
        _datePickerSheetEntries.value = null
    }

    // --- One-Click Journal Entry Opening (Duplicate Prevention) ---
    fun onDateTapped(dateKey: String) {
        val matching = currentEntries().filter { it.dateKey == dateKey }
        when {
            matching.isEmpty() -> openNewEntryForDate(dateKey)
            matching.size == 1 -> openExistingEntry(matching.first())
            else -> _datePickerSheetEntries.value = dateKey to matching
        }
    }

    fun openTodayEntry() {
        onDateTapped(DateUtils.todayKey())
    }

    fun openNewEntryForDate(dateKey: String) {
        _datePickerSheetEntries.value = null
        val newId = generateDocId("ent")
        val font = defaultFontFamily()
        val size = defaultFontSize()
        _activeEditor.value = ActiveEditorSession(
            id = newId,
            type = EditorTargetType.ENTRY,
            isNew = true,
            dateKey = dateKey,
            folderId = "",
            pinned = false,
            title = "",
            richText = RichTextState(),
            fontFamily = font,
            fontSizeSp = size,
            textAlign = JournalTextAlign.START,
            createdAtLabel = DateUtils.formatDateKeyFull(dateKey),
            updatedAtLabel = "Not saved yet",
            saveStatus = SaveStatus.SAVED,
        )
        editorDirty = false
    }

    fun openExistingEntry(entry: JournalEntry) {
        _datePickerSheetEntries.value = null
        _activeEditor.value = ActiveEditorSession(
            id = entry.id,
            type = EditorTargetType.ENTRY,
            isNew = false,
            dateKey = entry.dateKey,
            folderId = "",
            pinned = false,
            title = entry.title,
            richText = RichTextState.fromHtml(entry.contentHtml),
            fontFamily = JournalFontFamily.safeValueOf(entry.fontFamily),
            fontSizeSp = entry.fontSizeSp.toInt().coerceIn(12, 28),
            textAlign = JournalTextAlign.safeValueOf(entry.textAlign),
            createdAtLabel = DateUtils.formatTimestamp(entry.createdAt),
            updatedAtLabel = DateUtils.formatTimestamp(entry.updatedAt),
            saveStatus = SaveStatus.SAVED,
        )
        editorDirty = false
    }

    // --- Notes Opening ---
    fun openNewNote(folderId: String = _selectedFolderFilterId.value ?: DEFAULT_NOTES_FOLDER_ID) {
        val newId = generateDocId("note")
        val font = defaultFontFamily()
        val size = defaultFontSize()
        _activeEditor.value = ActiveEditorSession(
            id = newId,
            type = EditorTargetType.NOTE,
            isNew = true,
            dateKey = DateUtils.todayKey(),
            folderId = folderId.ifBlank { DEFAULT_NOTES_FOLDER_ID },
            pinned = false,
            title = "",
            richText = RichTextState(),
            fontFamily = font,
            fontSizeSp = size,
            textAlign = JournalTextAlign.START,
            createdAtLabel = "Just now",
            updatedAtLabel = "Not saved yet",
            saveStatus = SaveStatus.SAVED,
        )
        editorDirty = false
    }

    fun openExistingNote(note: Note) {
        _activeEditor.value = ActiveEditorSession(
            id = note.id,
            type = EditorTargetType.NOTE,
            isNew = false,
            dateKey = DateUtils.todayKey(),
            folderId = note.folderId,
            pinned = note.pinned,
            title = note.title,
            richText = RichTextState.fromHtml(note.contentHtml),
            fontFamily = JournalFontFamily.safeValueOf(note.fontFamily),
            fontSizeSp = note.fontSizeSp.toInt().coerceIn(12, 28),
            textAlign = JournalTextAlign.safeValueOf(note.textAlign),
            createdAtLabel = DateUtils.formatTimestamp(note.createdAt),
            updatedAtLabel = DateUtils.formatTimestamp(note.updatedAt),
            saveStatus = SaveStatus.SAVED,
        )
        editorDirty = false
    }

    // --- Editor Mutations & Reliable Auto-Save ---
    fun updateEditorTitle(title: String) {
        updateEditorSession { it.copy(title = title.take(200), saveStatus = SaveStatus.UNSAVED) }
    }

    fun updateEditorRichText(richText: RichTextState) {
        updateEditorSession { it.copy(richText = richText, saveStatus = SaveStatus.UNSAVED) }
    }

    fun updateEditorFontFamily(font: JournalFontFamily) {
        updateEditorSession { it.copy(fontFamily = font, saveStatus = SaveStatus.UNSAVED) }
    }

    fun updateEditorFontSize(sizeSp: Int) {
        updateEditorSession { it.copy(fontSizeSp = sizeSp.coerceIn(12, 28), saveStatus = SaveStatus.UNSAVED) }
    }

    fun updateEditorTextAlign(align: JournalTextAlign) {
        updateEditorSession { it.copy(textAlign = align, saveStatus = SaveStatus.UNSAVED) }
    }

    fun toggleEditorNotePin() {
        updateEditorSession {
            if (it.type == EditorTargetType.NOTE) it.copy(pinned = !it.pinned, saveStatus = SaveStatus.UNSAVED) else it
        }
    }

    private fun updateEditorSession(transform: (ActiveEditorSession) -> ActiveEditorSession) {
        val current = _activeEditor.value ?: return
        _activeEditor.value = transform(current)
        editorDirty = true
        scheduleAutoSave()
    }

    private fun scheduleAutoSave() {
        autoSaveJob?.cancel()
        autoSaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MS)
            persistActiveEditor(forceIfEmpty = false)
        }
    }

    fun flushAutoSave() {
        val session = _activeEditor.value ?: return
        if (!editorDirty) return
        autoSaveJob?.cancel()
        viewModelScope.launch {
            persistActiveEditor(forceIfEmpty = !session.isNew)
        }
    }

    fun closeEditor() {
        autoSaveJob?.cancel()
        val session = _activeEditor.value
        if (session != null && editorDirty) {
            viewModelScope.launch {
                persistActiveEditor(forceIfEmpty = !session.isNew)
                _activeEditor.value = null
            }
        } else {
            _activeEditor.value = null
        }
    }

    private suspend fun persistActiveEditor(forceIfEmpty: Boolean): Boolean {
        val session = _activeEditor.value ?: return true
        val attachmentCount = currentAttachments().count { it.ownerId == session.id }
        val hasContent = session.title.isNotBlank() || session.richText.text.isNotBlank() || attachmentCount > 0
        if (!hasContent && session.isNew && !forceIfEmpty) {
            editorDirty = false
            _activeEditor.update { it?.copy(saveStatus = SaveStatus.SAVED) }
            return true
        }

        _activeEditor.update { if (it?.id == session.id) it.copy(saveStatus = SaveStatus.SAVING) else it }
        val html = session.richText.toHtml()
        val preview = session.richText.plainTextPreview()
        val wordCount = session.richText.wordCount()

        val result = if (session.type == EditorTargetType.ENTRY) {
            if (session.isNew) {
                repository.createEntry(
                    entryId = session.id,
                    dateKey = session.dateKey,
                    title = session.title,
                    contentHtml = html,
                    plainTextPreview = preview,
                    wordCount = wordCount,
                    fontFamily = session.fontFamily,
                    fontSizeSp = session.fontSizeSp,
                    textAlign = session.textAlign,
                    attachmentCount = attachmentCount,
                )
            } else {
                repository.updateEntry(
                    entryId = session.id,
                    dateKey = session.dateKey,
                    title = session.title,
                    contentHtml = html,
                    plainTextPreview = preview,
                    wordCount = wordCount,
                    fontFamily = session.fontFamily,
                    fontSizeSp = session.fontSizeSp,
                    textAlign = session.textAlign,
                    attachmentCount = attachmentCount,
                )
            }
        } else {
            if (session.isNew) {
                repository.createNote(
                    noteId = session.id,
                    folderId = session.folderId,
                    title = session.title,
                    contentHtml = html,
                    plainTextPreview = preview,
                    wordCount = wordCount,
                    pinned = session.pinned,
                    fontFamily = session.fontFamily,
                    fontSizeSp = session.fontSizeSp,
                    textAlign = session.textAlign,
                    attachmentCount = attachmentCount,
                )
            } else {
                repository.updateNote(
                    noteId = session.id,
                    folderId = session.folderId,
                    title = session.title,
                    contentHtml = html,
                    plainTextPreview = preview,
                    wordCount = wordCount,
                    pinned = session.pinned,
                    fontFamily = session.fontFamily,
                    fontSizeSp = session.fontSizeSp,
                    textAlign = session.textAlign,
                    attachmentCount = attachmentCount,
                )
            }
        }

        return if (result.isSuccess) {
            editorDirty = false
            val nowLabel = "Just now"
            _activeEditor.update {
                if (it?.id == session.id) {
                    it.copy(
                        isNew = false,
                        updatedAtLabel = nowLabel,
                        saveStatus = SaveStatus.SAVED,
                    )
                } else it
            }
            true
        } else {
            _activeEditor.update {
                if (it?.id == session.id) it.copy(saveStatus = SaveStatus.ERROR) else it
            }
            _snackbarEvents.tryEmit("Auto-save failed. Changes are still open.")
            false
        }
    }

    fun deleteActiveItem() {
        val session = _activeEditor.value ?: return
        autoSaveJob?.cancel()
        viewModelScope.launch {
            val attached = currentAttachments().filter { it.ownerId == session.id }
            for (att in attached) {
                mediaStorage.deleteFile(att.localPath)
                repository.deleteAttachment(att.id)
            }
            val res = if (session.isNew) {
                Result.success(Unit)
            } else if (session.type == EditorTargetType.ENTRY) {
                repository.deleteEntry(session.id)
            } else {
                repository.deleteNote(session.id)
            }
            if (res.isSuccess) {
                editorDirty = false
                _activeEditor.value = null
                _snackbarEvents.tryEmit(if (session.type == EditorTargetType.ENTRY) "Entry deleted" else "Note deleted")
            } else {
                _snackbarEvents.tryEmit("Could not delete item.")
            }
        }
    }

    // --- Attachments ---
    fun addAttachmentFromUri(uri: Uri, kind: AttachmentKind) {
        val session = _activeEditor.value ?: return
        viewModelScope.launch {
            // Ensure parent document exists before attaching
            if (session.isNew) {
                persistActiveEditor(forceIfEmpty = true)
            }
            val fallbackName = if (kind == AttachmentKind.IMAGE) "journal_photo.jpg" else "attachment"
            val fallbackMime = if (kind == AttachmentKind.IMAGE) "image/jpeg" else "application/octet-stream"
            val stored = mediaStorage.copyFromUri(currentUserId, uri, fallbackName, fallbackMime)
            if (stored.isFailure) {
                _snackbarEvents.tryEmit("Failed to attach file.")
                return@launch
            }
            val info = stored.getOrThrow()
            val ownerType = if (session.type == EditorTargetType.ENTRY) AttachmentOwnerType.ENTRY else AttachmentOwnerType.NOTE
            val res = repository.createAttachment(
                attachmentId = generateDocId("att"),
                ownerType = ownerType,
                ownerId = session.id,
                kind = kind,
                fileName = info.fileName,
                mimeType = info.mimeType,
                sizeBytes = info.sizeBytes,
                localPath = info.localPath,
                widthFraction = if (kind == AttachmentKind.IMAGE) 1.0 else 1.0,
            )
            if (res.isSuccess) {
                editorDirty = true
                persistActiveEditor(forceIfEmpty = true)
                _snackbarEvents.tryEmit(if (kind == AttachmentKind.IMAGE) "Image added" else "File attached")
            } else {
                mediaStorage.deleteFile(info.localPath)
                _snackbarEvents.tryEmit("Could not save attachment metadata.")
            }
        }
    }

    fun resizeImageAttachment(attachmentId: String, widthFraction: Double) {
        viewModelScope.launch {
            val res = repository.resizeAttachment(attachmentId, widthFraction)
            if (res.isFailure) _snackbarEvents.tryEmit("Failed to resize image.")
        }
    }

    fun removeAttachment(attachment: Attachment) {
        viewModelScope.launch {
            mediaStorage.deleteFile(attachment.localPath)
            val res = repository.deleteAttachment(attachment.id)
            if (res.isSuccess) {
                editorDirty = true
                persistActiveEditor(forceIfEmpty = true)
                _snackbarEvents.tryEmit("Attachment removed")
            } else {
                _snackbarEvents.tryEmit("Failed to remove attachment.")
            }
        }
    }

    fun openAttachment(attachment: Attachment) {
        val res = mediaStorage.openAttachment(attachment.localPath, attachment.mimeType)
        if (res.isFailure) {
            _snackbarEvents.tryEmit("No app found to open ${attachment.fileName}.")
        }
    }

    // --- Folders & Notes Actions ---
    fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            val sortOrder = (currentFolders().maxOfOrNull { it.sortOrder } ?: 0L).toInt() + 1
            val res = repository.createFolder(generateDocId("fld"), clean, sortOrder)
            if (res.isSuccess) {
                _snackbarEvents.tryEmit("Folder \"$clean\" created")
            } else {
                _snackbarEvents.tryEmit("Failed to create folder.")
            }
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            val res = repository.renameFolder(folderId, newName)
            if (res.isSuccess) _snackbarEvents.tryEmit("Folder renamed")
            else _snackbarEvents.tryEmit("Failed to rename folder.")
        }
    }

    fun deleteFolder(folder: Folder) {
        if (folder.defaultFolder) {
            _snackbarEvents.tryEmit("The default Notes folder cannot be deleted.")
            return
        }
        viewModelScope.launch {
            val notesInFolder = currentNotes().filter { it.folderId == folder.id }
            val res = repository.deleteFolderAndMoveNotes(folder.id, notesInFolder)
            if (res.isSuccess) {
                if (_selectedFolderFilterId.value == folder.id) _selectedFolderFilterId.value = null
                _snackbarEvents.tryEmit("Folder deleted. Notes moved to Notes.")
            } else {
                _snackbarEvents.tryEmit("Failed to delete folder.")
            }
        }
    }

    fun toggleNotePin(note: Note) {
        viewModelScope.launch {
            val res = repository.setNotePinned(note.id, !note.pinned)
            if (res.isFailure) _snackbarEvents.tryEmit("Failed to update pin state.")
        }
    }

    fun renameNote(noteId: String, newTitle: String) {
        viewModelScope.launch {
            val res = repository.renameNote(noteId, newTitle)
            if (res.isSuccess) _snackbarEvents.tryEmit("Note renamed")
            else _snackbarEvents.tryEmit("Failed to rename note.")
        }
    }

    fun moveNote(noteId: String, targetFolderId: String) {
        viewModelScope.launch {
            val res = repository.moveNoteToFolder(noteId, targetFolderId)
            if (res.isSuccess) _snackbarEvents.tryEmit("Note moved")
            else _snackbarEvents.tryEmit("Failed to move note.")
        }
    }

    fun deleteNoteById(noteId: String) {
        viewModelScope.launch {
            val attached = currentAttachments().filter { it.ownerId == noteId }
            for (att in attached) {
                mediaStorage.deleteFile(att.localPath)
                repository.deleteAttachment(att.id)
            }
            val res = repository.deleteNote(noteId)
            if (res.isSuccess) _snackbarEvents.tryEmit("Note deleted")
            else _snackbarEvents.tryEmit("Failed to delete note.")
        }
    }

    // --- Settings Preferences ---
    fun setThemeMode(mode: JournalThemeMode) {
        viewModelScope.launch {
            repository.updateProfilePreferences(themeMode = mode)
        }
    }

    fun setDefaultFontFamily(font: JournalFontFamily) {
        viewModelScope.launch {
            repository.updateProfilePreferences(defaultFontFamily = font)
        }
    }

    fun setDefaultFontSize(sizeSp: Int) {
        viewModelScope.launch {
            repository.updateProfilePreferences(defaultFontSizeSp = sizeSp)
        }
    }

    fun setBackupFrequency(freq: BackupFrequency) {
        viewModelScope.launch {
            repository.updateProfilePreferences(backupFrequency = freq)
        }
    }

    fun updateDisplayName(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val res = repository.updateProfilePreferences(displayName = name)
            if (res.isSuccess) _snackbarEvents.tryEmit("Profile updated")
        }
    }

    fun clearLocalMediaCache() {
        viewModelScope.launch {
            mediaStorage.clearUserMedia(currentUserId)
            _snackbarEvents.tryEmit("Local attachment cache cleared.")
        }
    }

    // --- Exports & Full Backups ---
    fun suggestedExportFileName(scope: ExportScope, format: ExportFormat): String {
        val month = _displayedMonth.value
        val active = _activeEditor.value
        val base = when (scope) {
            ExportScope.SINGLE_ENTRY -> "journal_${active?.dateKey ?: DateUtils.todayKey()}"
            ExportScope.MONTH -> "journal_${month.prefix()}"
            ExportScope.YEAR -> "journal_${month.year}"
            ExportScope.ALL_ENTRIES -> "my_journal_all_entries"
            ExportScope.ALL_NOTES -> "my_journal_notes"
        }
        return "$base.${format.ext}"
    }

    fun runExport(outputUri: Uri, fileName: String, scope: ExportScope, format: ExportFormat) {
        viewModelScope.launch {
            _isBusyExport.value = true
            val allAttachments = currentAttachments()
            val items: List<ExportItem>
            val docTitle: String

            when (scope) {
                ExportScope.SINGLE_ENTRY -> {
                    val active = _activeEditor.value
                    if (active == null) {
                        _isBusyExport.value = false
                        _snackbarEvents.tryEmit("Open an entry first to export it.")
                        return@launch
                    }
                    docTitle = active.title.ifBlank { "Journal Entry" }
                    items = listOf(
                        ExportItem(
                            title = active.title.ifBlank { "Untitled Entry" },
                            subtitle = DateUtils.formatDateKeyFull(active.dateKey),
                            contentHtml = active.richText.toHtml(),
                            fontFamily = active.fontFamily,
                            fontSizeSp = active.fontSizeSp,
                            textAlign = active.textAlign,
                            attachments = allAttachments.filter { it.ownerId == active.id },
                        )
                    )
                }
                ExportScope.MONTH -> {
                    val monthPrefix = _displayedMonth.value.prefix()
                    docTitle = "My Journal — ${_displayedMonth.value.formatMonthYear()}"
                    items = currentEntries()
                        .filter { it.dateKey.startsWith(monthPrefix) }
                        .sortedBy { it.dateKey }
                        .map { it.toExportItem(allAttachments) }
                }
                ExportScope.YEAR -> {
                    val yearPrefix = String.format(Locale.US, "%04d-", _displayedMonth.value.year)
                    docTitle = "My Journal — ${_displayedMonth.value.year}"
                    items = currentEntries()
                        .filter { it.dateKey.startsWith(yearPrefix) }
                        .sortedBy { it.dateKey }
                        .map { it.toExportItem(allAttachments) }
                }
                ExportScope.ALL_ENTRIES -> {
                    docTitle = "My Journal — Complete Archive"
                    items = currentEntries()
                        .sortedBy { it.dateKey }
                        .map { it.toExportItem(allAttachments) }
                }
                ExportScope.ALL_NOTES -> {
                    docTitle = "My Journal — Notes"
                    val foldersById = currentFolders().associateBy { it.id }
                    items = currentNotes().map { note ->
                        ExportItem(
                            title = note.title.ifBlank { "Untitled Note" },
                            subtitle = foldersById[note.folderId]?.name ?: "Notes",
                            contentHtml = note.contentHtml,
                            fontFamily = JournalFontFamily.safeValueOf(note.fontFamily),
                            fontSizeSp = note.fontSizeSp.toInt().coerceIn(12, 28),
                            textAlign = JournalTextAlign.safeValueOf(note.textAlign),
                            attachments = allAttachments.filter { it.ownerId == note.id },
                        )
                    }
                }
            }

            if (items.isEmpty()) {
                _isBusyExport.value = false
                _snackbarEvents.tryEmit("No items found for ${scope.label.lowercase()}.")
                return@launch
            }

            val result = when (format) {
                ExportFormat.PDF -> exportManager.exportToPdf(outputUri, docTitle, items)
                ExportFormat.DOCX -> exportManager.exportToDocx(outputUri, docTitle, items)
            }
            val provider = if (format == ExportFormat.PDF) BackupProvider.PDF_EXPORT else BackupProvider.DOCX_EXPORT
            if (result.isSuccess) {
                val size = result.getOrThrow()
                repository.recordBackup(
                    provider = provider,
                    status = BackupStatus.COMPLETED,
                    itemCount = items.size,
                    fileName = fileName,
                    sizeBytes = size,
                    note = "${scope.label} exported (${items.size} item${if (items.size == 1) "" else "s"}).",
                )
                _snackbarEvents.tryEmit("Exported ${format.label} (${mediaStorage.formatFileSize(size)})")
            } else {
                repository.recordBackup(
                    provider = provider,
                    status = BackupStatus.FAILED,
                    itemCount = 0,
                    fileName = fileName,
                    sizeBytes = 0L,
                    note = result.exceptionOrNull()?.localizedMessage ?: "Export failed",
                )
                _snackbarEvents.tryEmit("Export failed: ${result.exceptionOrNull()?.localizedMessage ?: "Unknown error"}")
            }
            _isBusyExport.value = false
        }
    }

    fun exportFullBackupZip(outputUri: Uri, fileName: String) {
        viewModelScope.launch {
            _isBusyExport.value = true
            val entries = currentEntries()
            val notes = currentNotes()
            val folders = currentFolders()
            val attachments = currentAttachments()
            val result = exportManager.exportFullBackupZip(
                outputUri = outputUri,
                profile = currentProfile(),
                folders = folders,
                entries = entries,
                notes = notes,
                attachments = attachments,
            )
            if (result.isSuccess) {
                val size = result.getOrThrow()
                repository.recordBackup(
                    provider = BackupProvider.LOCAL_ZIP,
                    status = BackupStatus.COMPLETED,
                    itemCount = entries.size + notes.size + folders.size,
                    fileName = fileName,
                    sizeBytes = size,
                    note = "${entries.size} entries, ${notes.size} notes, ${attachments.size} attachments.",
                )
                _snackbarEvents.tryEmit("Full backup saved (${mediaStorage.formatFileSize(size)})")
            } else {
                _snackbarEvents.tryEmit("Backup failed: ${result.exceptionOrNull()?.localizedMessage ?: "Unknown error"}")
            }
            _isBusyExport.value = false
        }
    }

    fun restoreFromBackupZip(inputUri: Uri) {
        viewModelScope.launch {
            _isBusyExport.value = true
            val result = exportManager.restoreFromBackupZip(
                userId = currentUserId,
                inputUri = inputUri,
                repository = repository,
                existingFolderIds = currentFolders().map { it.id }.toSet(),
                existingEntryIds = currentEntries().map { it.id }.toSet(),
                existingNoteIds = currentNotes().map { it.id }.toSet(),
            )
            if (result.isSuccess) {
                val r = result.getOrThrow()
                _snackbarEvents.tryEmit(
                    "Restored ${r.entriesRestored} entries, ${r.notesRestored} notes, ${r.mediaRestored} files."
                )
            } else {
                _snackbarEvents.tryEmit("Restore failed: ${result.exceptionOrNull()?.localizedMessage ?: "Invalid archive"}")
            }
            _isBusyExport.value = false
        }
    }

    private fun JournalEntry.toExportItem(allAttachments: List<Attachment>) = ExportItem(
        title = title.ifBlank { "Journal Entry" },
        subtitle = DateUtils.formatDateKeyFull(dateKey),
        contentHtml = contentHtml,
        fontFamily = JournalFontFamily.safeValueOf(fontFamily),
        fontSizeSp = fontSizeSp.toInt().coerceIn(12, 28),
        textAlign = JournalTextAlign.safeValueOf(textAlign),
        attachments = allAttachments.filter { it.ownerId == id },
    )

    // --- Delete Account & All Associated Data ---
    fun deleteAccountAndData(onComplete: () -> Unit) {
        viewModelScope.launch {
            autoSaveJob?.cancel()
            val dataRes = repository.deleteAllUserData()
            mediaStorage.clearUserMedia(currentUserId)
            if (dataRes.isFailure) {
                _snackbarEvents.tryEmit("Could not delete cloud data. Please try again.")
                return@launch
            }
            try {
                Firebase.auth.currentUser?.delete()?.await()
                onComplete()
            } catch (e: Exception) {
                // Re-authentication may be required by Firebase Auth; sign out safely after data wipe
                Log.w(TAG, "Auth account deletion requires recent login", e)
                _snackbarEvents.tryEmit("All journal data deleted. Sign in again to remove your Google link.")
                onComplete()
            }
        }
    }
}
