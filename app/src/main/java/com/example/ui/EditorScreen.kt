package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.Attachment
import com.example.data.AttachmentKind
import com.example.data.DateUtils
import com.example.data.InlineStyle
import com.example.data.JournalFontFamily
import com.example.data.JournalTextAlign
import com.example.data.JournalThemeMode
import com.example.data.ListType
import com.example.data.MediaStorage
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LoraFontFamily
import com.example.ui.theme.PlayfairFontFamily
import java.io.File

@Composable
fun EditorScreen(
    session: ActiveEditorSession,
    attachments: List<Attachment>,
    mediaStorage: MediaStorage,
    themeMode: JournalThemeMode,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onRichTextChange: (com.example.data.RichTextState) -> Unit,
    onFontFamilyChange: (JournalFontFamily) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    onTextAlignChange: (JournalTextAlign) -> Unit,
    onTogglePin: () -> Unit,
    onAddAttachment: (android.net.Uri, AttachmentKind) -> Unit,
    onResizeImage: (String, Double) -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    onOpenAttachment: (Attachment) -> Unit,
    onExportCurrent: (ExportFormat) -> Unit,
    onCreateAnotherForDate: (String) -> Unit,
    onDeleteItem: () -> Unit,
) {
    BackHandler { onBack() }

    val isDark = when (themeMode) {
        JournalThemeMode.LIGHT -> false
        JournalThemeMode.DARK -> true
        JournalThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    // Selection + typing style state keyed per editor session ID
    var selection by remember(session.id) { mutableStateOf(TextRange(session.richText.text.length)) }
    var typingStyle by remember(session.id) { mutableStateOf(InlineStyle()) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let { onAddAttachment(it, AttachmentKind.IMAGE) } },
    )

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let { onAddAttachment(it, AttachmentKind.FILE) } },
    )

    val composeFont = when (session.fontFamily) {
        JournalFontFamily.SERIF -> LoraFontFamily
        JournalFontFamily.SANS -> InterFontFamily
        JournalFontFamily.CLASSIC -> PlayfairFontFamily
        JournalFontFamily.MONO -> JetBrainsMonoFontFamily
    }
    val composeAlign = when (session.textAlign) {
        JournalTextAlign.START -> TextAlign.Start
        JournalTextAlign.CENTER -> TextAlign.Center
        JournalTextAlign.END -> TextAlign.End
    }

    val defaultInk = MaterialTheme.colorScheme.onBackground
    val visualTransformation = remember(session.richText, defaultInk, isDark) {
        VisualTransformation {
            TransformedText(
                session.richText.toAnnotatedString(defaultInk, isDark),
                OffsetMapping.Identity,
            )
        }
    }

    val wordCount = remember(session.richText.text) { session.richText.wordCount() }
    val imageAttachments = remember(attachments) { attachments.filter { it.kind == AttachmentKind.IMAGE.name } }
    val fileAttachments = remember(attachments) { attachments.filter { it.kind == AttachmentKind.FILE.name } }

    val currentValue = TextFieldValue(
        text = session.richText.text,
        selection = TextRange(
            selection.start.coerceIn(0, session.richText.text.length),
            selection.end.coerceIn(0, session.richText.text.length),
        ),
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Back",
                        )
                    }

                    // Auto-save Status Pill
                    SaveStatusChip(status = session.saveStatus)

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (session.type == EditorTargetType.NOTE) {
                            IconButton(
                                onClick = onTogglePin,
                                modifier = Modifier.testTag("editor_pin_button"),
                            ) {
                                Icon(
                                    imageVector = if (session.pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = if (session.pinned) "Unpin note" else "Pin note",
                                    tint = if (session.pinned) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier.testTag("editor_more_menu"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.MoreVert,
                                    contentDescription = "More options",
                                )
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Export as PDF") },
                                    leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onExportCurrent(ExportFormat.PDF)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as DOCX") },
                                    leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                    onClick = {
                                        menuExpanded = false
                                        onExportCurrent(ExportFormat.DOCX)
                                    },
                                )
                                if (session.type == EditorTargetType.ENTRY) {
                                    DropdownMenuItem(
                                        text = { Text("Add another entry for this date") },
                                        leadingIcon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            onCreateAnotherForDate(session.dateKey)
                                        },
                                    )
                                }
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        menuExpanded = false
                                        showDeleteConfirm = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            EditorFormattingToolbar(
                activeStyle = typingStyle,
                fontFamily = session.fontFamily,
                fontSizeSp = session.fontSizeSp,
                textAlign = session.textAlign,
                onToggleBold = {
                    val s = minOf(selection.start, selection.end)
                    val e = maxOf(selection.start, selection.end)
                    if (s != e) {
                        onRichTextChange(session.richText.toggleBold(s, e))
                    } else {
                        typingStyle = typingStyle.copy(bold = !typingStyle.bold)
                    }
                },
                onToggleItalic = {
                    val s = minOf(selection.start, selection.end)
                    val e = maxOf(selection.start, selection.end)
                    if (s != e) {
                        onRichTextChange(session.richText.toggleItalic(s, e))
                    } else {
                        typingStyle = typingStyle.copy(italic = !typingStyle.italic)
                    }
                },
                onToggleUnderline = {
                    val s = minOf(selection.start, selection.end)
                    val e = maxOf(selection.start, selection.end)
                    if (s != e) {
                        onRichTextChange(session.richText.toggleUnderline(s, e))
                    } else {
                        typingStyle = typingStyle.copy(underline = !typingStyle.underline)
                    }
                },
                onSelectColor = { hex ->
                    val s = minOf(selection.start, selection.end)
                    val e = maxOf(selection.start, selection.end)
                    if (s != e) {
                        onRichTextChange(session.richText.applyColor(s, e, hex))
                    } else {
                        typingStyle = typingStyle.copy(colorHex = hex)
                    }
                },
                onSelectFontFamily = onFontFamilyChange,
                onSelectFontSize = onFontSizeChange,
                onCycleAlignment = {
                    val next = when (session.textAlign) {
                        JournalTextAlign.START -> JournalTextAlign.CENTER
                        JournalTextAlign.CENTER -> JournalTextAlign.END
                        JournalTextAlign.END -> JournalTextAlign.START
                    }
                    onTextAlignChange(next)
                },
                onToggleBulletList = {
                    val (updated, cursor) = session.richText.toggleListOnCurrentLines(
                        selection.start,
                        selection.end,
                        ListType.BULLET,
                    )
                    selection = TextRange(cursor)
                    onRichTextChange(updated)
                },
                onToggleNumberedList = {
                    val (updated, cursor) = session.richText.toggleListOnCurrentLines(
                        selection.start,
                        selection.end,
                        ListType.NUMBERED,
                    )
                    selection = TextRange(cursor)
                    onRichTextChange(updated)
                },
                onInsertImage = {
                    photoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onAttachFile = {
                    filePicker.launch(arrayOf("*/*"))
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Date / Context Label
                Text(
                    text = if (session.type == EditorTargetType.ENTRY) {
                        DateUtils.formatDateKeyFull(session.dateKey)
                    } else {
                        "Note"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                )

                // Entry Title Input
                BasicTextField(
                    value = session.title,
                    onValueChange = onTitleChange,
                    textStyle = TextStyle(
                        fontFamily = LoraFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp,
                        lineHeight = 34.sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = composeAlign,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    singleLine = false,
                    maxLines = 3,
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (session.title.isEmpty()) {
                                Text(
                                    text = if (session.type == EditorTargetType.ENTRY) "Title your day…" else "Note title…",
                                    style = TextStyle(
                                        fontFamily = LoraFontFamily,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 26.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        textAlign = composeAlign,
                                    ),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_title_input"),
                )

                // Timestamps & Word Count Meta Strip
                Text(
                    text = "$wordCount ${if (wordCount == 1) "word" else "words"} · Created ${session.createdAtLabel} · Modified ${session.updatedAtLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Rich-Text Writing Canvas
                BasicTextField(
                    value = currentValue,
                    onValueChange = { incoming ->
                        selection = incoming.selection
                        if (incoming.text != session.richText.text) {
                            val updated = session.richText.onTextChanged(
                                newText = incoming.text,
                                changeCursorEnd = incoming.selection.end,
                                typingStyle = typingStyle,
                            )
                            onRichTextChange(updated)
                        }
                    },
                    visualTransformation = visualTransformation,
                    textStyle = TextStyle(
                        fontFamily = composeFont,
                        fontSize = session.fontSizeSp.sp,
                        lineHeight = (session.fontSizeSp * 1.58f).sp,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = composeAlign,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.secondary),
                    decorationBox = { inner ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                        ) {
                            if (session.richText.text.isEmpty()) {
                                Text(
                                    text = "Start writing…",
                                    style = TextStyle(
                                        fontFamily = composeFont,
                                        fontSize = session.fontSizeSp.sp,
                                        lineHeight = (session.fontSizeSp * 1.58f).sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        textAlign = composeAlign,
                                    ),
                                )
                            }
                            inner()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .testTag("editor_body_input"),
                )

                // Inline Embedded Images (Resizable & Removable)
                if (imageAttachments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Images",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    imageAttachments.forEach { att ->
                        val fraction = att.widthFraction.toFloat().coerceIn(0.45f, 1f)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                            ) {
                                AsyncImage(
                                    model = File(att.localPath),
                                    contentDescription = att.fileName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(4f / 3f)
                                        .clickable { onOpenAttachment(att) },
                                )
                                IconButton(
                                    onClick = { onRemoveAttachment(att) },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(4.dp)
                                        .testTag("remove_attachment_${att.id}"),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Close,
                                            contentDescription = "Remove image",
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                listOf("S" to 0.5, "M" to 0.75, "Full" to 1.0).forEach { (label, w) ->
                                    val selected = kotlin.math.abs(att.widthFraction - w) < 0.08
                                    Surface(
                                        onClick = { onResizeImage(att.id, w) },
                                        shape = MaterialTheme.shapes.small,
                                        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant,
                                        ),
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // External File Attachments
                if (fileAttachments.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Attachments",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    fileAttachments.forEach { att ->
                        Surface(
                            onClick = { onOpenAttachment(att) },
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = att.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = mediaStorage.formatFileSize(att.sizeBytes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveAttachment(att) },
                                    modifier = Modifier.testTag("remove_file_${att.id}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Remove attachment",
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${if (session.type == EditorTargetType.ENTRY) "entry" else "note"}?") },
            text = { Text("This action cannot be undone and removes attached files from this device.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteItem()
                    },
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SaveStatusChip(status: SaveStatus) {
    val (label, icon, bg, fg) = when (status) {
        SaveStatus.SAVED -> Quad("Saved", Icons.Outlined.CheckCircle, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.tertiary)
        SaveStatus.SAVING -> Quad("Saving…", Icons.Outlined.Sync, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        SaveStatus.UNSAVED -> Quad("Unsaved", Icons.Outlined.Sync, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary)
        SaveStatus.ERROR -> Quad("Save failed", Icons.Outlined.ErrorOutline, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.error)
    }
    Surface(
        shape = CircleShape,
        color = bg,
        modifier = Modifier.testTag("editor_save_status"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = fg, modifier = Modifier.size(14.dp))
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
