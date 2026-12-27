package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.EditorInkColor
import com.example.data.InlineStyle
import com.example.data.JournalFontFamily
import com.example.data.JournalTextAlign

@Composable
fun EditorFormattingToolbar(
    activeStyle: InlineStyle,
    fontFamily: JournalFontFamily,
    fontSizeSp: Int,
    textAlign: JournalTextAlign,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onSelectColor: (String) -> Unit,
    onSelectFontFamily: (JournalFontFamily) -> Unit,
    onSelectFontSize: (Int) -> Unit,
    onCycleAlignment: () -> Unit,
    onToggleBulletList: () -> Unit,
    onToggleNumberedList: () -> Unit,
    onInsertImage: () -> Unit,
    onAttachFile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showColorRow by remember { mutableStateOf(false) }
    var showFontMenu by remember { mutableStateOf(false) }
    var showSizeMenu by remember { mutableStateOf(false) }

    val fontSizes = remember { listOf(14, 16, 18, 22) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .navigationBarsPadding(),
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Expandable Ink Color Swatch Row
            AnimatedVisibility(visible = showColorRow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Ink",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    EditorInkColor.entries.forEach { ink ->
                        val selected = activeStyle.colorHex.equals(ink.hex, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(ink.color)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    onSelectColor(ink.hex)
                                    showColorRow = false
                                }
                                .testTag("ink_color_${ink.name.lowercase()}"),
                        )
                    }
                }
            }

            // Primary scrollable toolbar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ToolbarIconButton(
                    icon = Icons.Outlined.FormatBold,
                    contentDescription = "Bold",
                    active = activeStyle.bold,
                    onClick = onToggleBold,
                    testTag = "toolbar_bold",
                )
                ToolbarIconButton(
                    icon = Icons.Outlined.FormatItalic,
                    contentDescription = "Italic",
                    active = activeStyle.italic,
                    onClick = onToggleItalic,
                    testTag = "toolbar_italic",
                )
                ToolbarIconButton(
                    icon = Icons.Outlined.FormatUnderlined,
                    contentDescription = "Underline",
                    active = activeStyle.underline,
                    onClick = onToggleUnderline,
                    testTag = "toolbar_underline",
                )
                ToolbarIconButton(
                    icon = Icons.Outlined.FormatColorText,
                    contentDescription = "Text color",
                    active = showColorRow,
                    onClick = { showColorRow = !showColorRow },
                    testTag = "toolbar_color",
                )

                // Font Family Dropdown
                Box {
                    IconButton(
                        onClick = { showFontMenu = true },
                        modifier = Modifier.testTag("toolbar_font_family"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.TextFields,
                            contentDescription = "Font family",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = showFontMenu,
                        onDismissRequest = { showFontMenu = false },
                    ) {
                        JournalFontFamily.entries.forEach { family ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (family == fontFamily) "✓ ${family.label}" else family.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                },
                                onClick = {
                                    onSelectFontFamily(family)
                                    showFontMenu = false
                                },
                            )
                        }
                    }
                }

                // Font Size Dropdown
                Box {
                    Surface(
                        onClick = { showSizeMenu = true },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("toolbar_font_size"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FormatSize,
                                contentDescription = "Font size",
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "$fontSizeSp",
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showSizeMenu,
                        onDismissRequest = { showSizeMenu = false },
                    ) {
                        fontSizes.forEach { size ->
                            DropdownMenuItem(
                                text = { Text(if (size == fontSizeSp) "✓ ${size} pt" else "$size pt") },
                                onClick = {
                                    onSelectFontSize(size)
                                    showSizeMenu = false
                                },
                            )
                        }
                    }
                }

                // Alignment cycle button
                val alignIcon = when (textAlign) {
                    JournalTextAlign.START -> Icons.AutoMirrored.Outlined.FormatAlignLeft
                    JournalTextAlign.CENTER -> Icons.Outlined.FormatAlignCenter
                    JournalTextAlign.END -> Icons.AutoMirrored.Outlined.FormatAlignRight
                }
                ToolbarIconButton(
                    icon = alignIcon,
                    contentDescription = "Text alignment: ${textAlign.label}",
                    active = false,
                    onClick = onCycleAlignment,
                    testTag = "toolbar_align",
                )

                ToolbarIconButton(
                    icon = Icons.AutoMirrored.Outlined.FormatListBulleted,
                    contentDescription = "Bullet list",
                    active = false,
                    onClick = onToggleBulletList,
                    testTag = "toolbar_bullet_list",
                )
                ToolbarIconButton(
                    icon = Icons.Outlined.FormatListNumbered,
                    contentDescription = "Numbered list",
                    active = false,
                    onClick = onToggleNumberedList,
                    testTag = "toolbar_numbered_list",
                )
                ToolbarIconButton(
                    icon = Icons.Outlined.Image,
                    contentDescription = "Insert image",
                    active = false,
                    onClick = onInsertImage,
                    testTag = "toolbar_insert_image",
                )
                ToolbarIconButton(
                    icon = Icons.Outlined.AttachFile,
                    contentDescription = "Attach file",
                    active = false,
                    onClick = onAttachFile,
                    testTag = "toolbar_attach_file",
                )
            }
        }
    }
}

@Composable
private fun ToolbarIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    IconButton(
        onClick = onClick,
        colors = if (active) {
            IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.secondary,
            )
        } else {
            IconButtonDefaults.iconButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = Modifier.testTag(testTag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
        )
    }
}
