package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CodeHighlightUtils
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.BorderHairline
import com.example.ui.theme.CyanContainer
import com.example.ui.theme.CyanOnPrimary
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ElevatedCard
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.PanelSurface
import com.example.ui.theme.RoseError
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.IdeUiState
import com.stugem.workspace.WorkspaceFileEntry

@Composable
fun FilesTabScreen(
    state: IdeUiState,
    onOpenFile: (String) -> Unit,
    onCreateEntry: (String, Boolean) -> Unit,
    onRenameEntry: (String, String) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onOpenWebPreview: () -> Unit
) {
    var createDialogIsDir by remember { mutableStateOf<Boolean?>(null) }
    var createPathDraft by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<String?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
    ) {
        // Explorer action bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "EXPLORER (${state.fileTree.size})",
                fontFamily = MonoFontFamily,
                fontSize = 11.sp,
                color = TextSecondary,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = {
                    createPathDraft = ""
                    createDialogIsDir = false
                },
                modifier = Modifier.testTag("new_file_button"),
                border = BorderStroke(1.dp, BorderHairline),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.Add, null, tint = CyanPrimary, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("File", fontSize = 12.sp, color = TextPrimary)
            }
            OutlinedButton(
                onClick = {
                    createPathDraft = ""
                    createDialogIsDir = true
                },
                modifier = Modifier.testTag("new_folder_button"),
                border = BorderStroke(1.dp, BorderHairline),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.CreateNewFolder, null, tint = AmberWarning, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Folder", fontSize = 12.sp, color = TextPrimary)
            }
            if (state.fileTree.any { it.relativePath.endsWith(".html") }) {
                IconButton(
                    onClick = onOpenWebPreview,
                    modifier = Modifier.testTag("files_preview_button")
                ) {
                    Icon(Icons.Default.Preview, "Open Localhost Web Preview", tint = EmeraldSuccess)
                }
            }
        }
        HorizontalDivider(color = BorderHairline)

        if (state.fileTree.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Workspace is empty. Create a file or import code from Chat.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(state.fileTree, key = { it.relativePath }) { entry ->
                    FileTreeRow(
                        entry = entry,
                        isSelected = state.codeEditor.openFilePath == entry.relativePath,
                        onOpen = { if (!entry.isDirectory) onOpenFile(entry.relativePath) },
                        onRename = {
                            renameTarget = entry.relativePath
                            renameDraft = entry.relativePath
                        },
                        onDelete = { deleteTarget = entry.relativePath }
                    )
                }
            }
        }
    }

    createDialogIsDir?.let { isDir ->
        AlertDialog(
            onDismissRequest = { createDialogIsDir = null },
            containerColor = ElevatedCard,
            title = { Text(if (isDir) "Create Folder" else "Create File", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = createPathDraft,
                    onValueChange = { createPathDraft = it },
                    label = { Text("Relative path (e.g., src/App.kt)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateEntry(createPathDraft, isDir)
                        createDialogIsDir = null
                    },
                    enabled = createPathDraft.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { createDialogIsDir = null }) { Text("Cancel") }
            }
        )
    }

    renameTarget?.let { oldPath ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = ElevatedCard,
            title = { Text("Rename Path", color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    label = { Text("New relative path") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameEntry(oldPath, renameDraft)
                        renameTarget = null
                    },
                    enabled = renameDraft.isNotBlank() && renameDraft != oldPath
                ) { Text("Rename") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = ElevatedCard,
            title = { Text("Delete '$target'?", color = RoseError) },
            text = { Text("An automatic checkpoint is created before deletion so you can undo anytime.", color = TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteEntry(target)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError, contentColor = ObsidianCanvas)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun FileTreeRow(
    entry: WorkspaceFileEntry,
    isSelected: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isSelected) CyanContainer.copy(alpha = 0.6f) else ElevatedCard.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, if (isSelected) CyanPrimary.copy(alpha = 0.6f) else BorderHairline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(start = (10 + entry.depth * 14).dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (entry.isDirectory) Icons.Default.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                contentDescription = null,
                tint = if (entry.isDirectory) AmberWarning else CyanPrimary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    fontFamily = MonoFontFamily,
                    fontSize = 12.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!entry.isDirectory) {
                    Text(
                        text = "${entry.sizeBytes} bytes",
                        fontFamily = MonoFontFamily,
                        fontSize = 10.sp,
                        color = TextMuted
                    )
                }
            }
            IconButton(onClick = onRename) {
                Icon(
                    Icons.Default.DriveFileRenameOutline,
                    contentDescription = "Rename ${entry.name}",
                    tint = TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Delete ${entry.name}",
                    tint = RoseError.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun CodeTabScreen(
    state: IdeUiState,
    onContentChange: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit
) {
    val editor = state.codeEditor
    var highlightReadMode by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
    ) {
        // Code editor toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(PanelSurface)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (editor.isDirty) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(AmberWarning)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = editor.openFilePath ?: "No file open",
                    fontFamily = MonoFontFamily,
                    fontSize = 12.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = { highlightReadMode = !highlightReadMode },
                modifier = Modifier.testTag("code_toggle_highlight")
            ) {
                Icon(
                    Icons.Default.Visibility,
                    contentDescription = "Toggle syntax-highlighted view",
                    tint = if (highlightReadMode) CyanPrimary else TextSecondary,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = onUndo,
                enabled = editor.canUndo,
                modifier = Modifier.testTag("code_undo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo edit",
                    tint = if (editor.canUndo) TextPrimary else TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(
                onClick = onRedo,
                enabled = editor.canRedo,
                modifier = Modifier.testTag("code_redo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo edit",
                    tint = if (editor.canRedo) TextPrimary else TextMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
            Button(
                onClick = onSave,
                enabled = editor.isDirty,
                modifier = Modifier.testTag("code_save_button"),
                colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = CyanOnPrimary),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Icon(Icons.Default.Save, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Save", fontSize = 12.sp)
            }
        }
        HorizontalDivider(color = BorderHairline)

        if (editor.openFilePath == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Select a file from the Files tab to edit with syntax highlighting.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted
                )
            }
        } else {
            val lines = remember(editor.content) { editor.content.split("\n") }
            val vScroll = rememberScrollState()
            val hScroll = rememberScrollState()

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .padding(vertical = 8.dp)
            ) {
                // Line number gutter
                Column(
                    modifier = Modifier
                        .background(PanelSurface.copy(alpha = 0.55f))
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    lines.indices.forEach { idx ->
                        Text(
                            text = "${idx + 1}",
                            fontFamily = MonoFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            color = TextMuted
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(hScroll)
                        .padding(horizontal = 10.dp)
                ) {
                    if (highlightReadMode) {
                        Column {
                            lines.forEach { line ->
                                Text(
                                    text = CodeHighlightUtils.highlightLine(line),
                                    fontFamily = MonoFontFamily,
                                    fontSize = 12.sp,
                                    lineHeight = 19.sp
                                )
                            }
                        }
                    } else {
                        BasicTextField(
                            value = editor.content,
                            onValueChange = onContentChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("code_editor_textfield"),
                            textStyle = TextStyle(
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 19.sp,
                                color = TextPrimary
                            ),
                            cursorBrush = SolidColor(CyanPrimary)
                        )
                    }
                }
            }
        }
    }
}
