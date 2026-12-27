package com.example.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.BackupFrequency
import com.example.data.BackupProvider
import com.example.data.BackupRecord
import com.example.data.BackupStatus
import com.example.data.DateUtils
import com.example.data.MediaStorage
import com.example.data.YearMonthKey

@Composable
fun BackupExportScreen(
    displayedMonth: YearMonthKey,
    entryCount: Int,
    noteCount: Int,
    attachmentCount: Int,
    backupFrequency: BackupFrequency,
    backups: List<BackupRecord>,
    isBusy: Boolean,
    mediaStorage: MediaStorage,
    onBack: () -> Unit,
    onExportScope: (ExportScope, ExportFormat) -> Unit,
    onExportFullZip: () -> Unit,
    onRestoreZip: () -> Unit,
    onSetBackupFrequency: (BackupFrequency) -> Unit,
) {
    BackHandler { onBack() }

    val lastCompletedBackup = backups.firstOrNull {
        it.status == BackupStatus.COMPLETED.name && it.provider == BackupProvider.LOCAL_ZIP.name
    }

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
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("backup_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "Backup & Export",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = 16.dp)
                                .size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                }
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
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Full Local Backup ZIP + Restore
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Outlined.Archive, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                Text("Full Archive Backup (ZIP)", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "Bundles $entryCount entries, $noteCount notes, folders, preferences, and $attachmentCount local attachment files into one portable archive.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (lastCompletedBackup != null) {
                                    "Last full backup: ${DateUtils.formatTimestamp(lastCompletedBackup.createdAt)}"
                                } else {
                                    "No full ZIP backup created yet."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = onExportFullZip,
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("export_full_zip_button"),
                                ) {
                                    Icon(Icons.Outlined.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Export ZIP")
                                }
                                OutlinedButton(
                                    onClick = onRestoreZip,
                                    enabled = !isBusy,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("restore_zip_button"),
                                ) {
                                    Icon(Icons.Outlined.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Restore")
                                }
                            }
                        }
                    }
                }

                // Document Export Section (PDF & DOCX)
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Export Documents (PDF / DOCX)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Preserves rich formatting, fonts, colors, alignment, lists, and embedded images (PDF).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            ExportOptionRow(
                                title = "Month: ${displayedMonth.formatMonthYear()}",
                                enabled = !isBusy,
                                onPdf = { onExportScope(ExportScope.MONTH, ExportFormat.PDF) },
                                onDocx = { onExportScope(ExportScope.MONTH, ExportFormat.DOCX) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            ExportOptionRow(
                                title = "Year: ${displayedMonth.year}",
                                enabled = !isBusy,
                                onPdf = { onExportScope(ExportScope.YEAR, ExportFormat.PDF) },
                                onDocx = { onExportScope(ExportScope.YEAR, ExportFormat.DOCX) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            ExportOptionRow(
                                title = "All Journal Entries ($entryCount)",
                                enabled = !isBusy,
                                onPdf = { onExportScope(ExportScope.ALL_ENTRIES, ExportFormat.PDF) },
                                onDocx = { onExportScope(ExportScope.ALL_ENTRIES, ExportFormat.DOCX) },
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            ExportOptionRow(
                                title = "All Notes Separately ($noteCount)",
                                enabled = !isBusy,
                                onPdf = { onExportScope(ExportScope.ALL_NOTES, ExportFormat.PDF) },
                                onDocx = { onExportScope(ExportScope.ALL_NOTES, ExportFormat.DOCX) },
                            )
                        }
                    }
                }

                // Honest Google Drive Status Card (NO FAKE SUCCESS!)
                item {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Google Drive Backup", style = MaterialTheme.typography.titleMedium)
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        text = "Setup required",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                            Text(
                                text = "Direct Google Drive uploads require enabling the Google Drive API and authorizing the drive.appdata OAuth scope in your Google Cloud project. Until configured, use Full Archive Backup (ZIP) above to save backups directly to Google Drive via Android's file picker.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Preferred backup schedule",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                BackupFrequency.entries.forEachIndexed { idx, freq ->
                                    SegmentedButton(
                                        selected = backupFrequency == freq,
                                        onClick = { onSetBackupFrequency(freq) },
                                        shape = SegmentedButtonDefaults.itemShape(idx, BackupFrequency.entries.size),
                                    ) {
                                        Text(
                                            text = when (freq) {
                                                BackupFrequency.OFF -> "Off"
                                                else -> freq.label
                                            },
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Backup & Export History Log
                if (backups.isNotEmpty()) {
                    item {
                        Text(
                            text = "Recent Activity",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    items(backups.take(10), key = { it.id }) { record ->
                        val provider = BackupProvider.safeValueOf(record.provider)
                        val status = BackupStatus.safeValueOf(record.status)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${provider.label} · ${record.fileName}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${DateUtils.formatTimestamp(record.createdAt)} · ${mediaStorage.formatFileSize(record.sizeBytes)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = status.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (status == BackupStatus.COMPLETED) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(24.dp)) }
            }
        }
    }
}

@Composable
private fun ExportOptionRow(
    title: String,
    enabled: Boolean,
    onPdf: () -> Unit,
    onDocx: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onPdf,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("PDF") }
            OutlinedButton(
                onClick = onDocx,
                enabled = enabled,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text("DOCX") }
        }
    }
}
