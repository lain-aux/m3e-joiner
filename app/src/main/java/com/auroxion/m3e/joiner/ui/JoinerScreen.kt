package com.auroxion.m3e.joiner.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.auroxion.m3e.joiner.JoinStage
import com.auroxion.m3e.joiner.JoinState
import com.auroxion.m3e.joiner.JoinerViewModel
import com.auroxion.m3e.joiner.PartItem
import com.auroxion.m3e.joiner.formatBytes
import com.auroxion.m3e.joiner.formatRate

/** The system picker, several documents at once, with the write grant the delete step needs. */
class OpenMultipleDocuments : ActivityResultContract<Unit, List<Uri>>() {

    override fun createIntent(context: Context, input: Unit): Intent =
        Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        }

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        val uris = ArrayList<Uri>()
        val clip = intent.clipData
        if (clip != null) {
            for (index in 0 until clip.itemCount) {
                clip.getItemAt(index).uri?.let { uris += it }
            }
        }
        if (uris.isEmpty()) intent.data?.let { uris += it }
        return uris
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JoinerApp(viewModel: JoinerViewModel) {
    val context = LocalContext.current
    val parts by viewModel.parts.collectAsState()
    val state by viewModel.state.collectAsState()
    val busy = state is JoinState.Running

    var confirming by rememberSaveable { mutableStateOf(false) }
    var deleteAfter by rememberSaveable { mutableStateOf(true) }

    val pickFiles = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.addUris(uris)
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.addFolder(uri)
        }
    }
    val createOutput = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        if (uri != null) viewModel.start(uri, deleteAfter)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Joiner", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
        bottomBar = {
            if (parts.isNotEmpty()) {
                BottomPanel(
                    parts = parts,
                    state = state,
                    total = viewModel.totalKnownBytes(),
                    unknownSizes = viewModel.anySizeUnknown(),
                    onSort = viewModel::sortNaturally,
                    onClear = viewModel::clear,
                    onJoin = { confirming = true },
                    onCancel = viewModel::cancel,
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                is JoinState.Finished -> ResultBanner(current, viewModel::dismissResult)
                is JoinState.Failed -> ResultBanner(current, viewModel::dismissResult)
                is JoinState.Cancelled -> ResultBanner(current, viewModel::dismissResult)
                else -> Unit
            }
            if (parts.isEmpty()) {
                EmptyState(
                    onPickFiles = { pickFiles.launch(Unit) },
                    onPickFolder = { pickFolder.launch(null) },
                )
            } else {
                PartsList(
                    parts = parts,
                    busy = busy,
                    onMove = viewModel::move,
                    onRemove = viewModel::remove,
                    onAddFiles = { pickFiles.launch(Unit) },
                )
            }
        }
    }

    if (confirming) {
        JoinDialog(
            parts = parts,
            suggestedName = viewModel.suggestedName(),
            deleteAfter = deleteAfter,
            onDeleteChange = { deleteAfter = it },
            onDismiss = { confirming = false },
            onConfirm = {
                confirming = false
                createOutput.launch(viewModel.suggestedName())
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyState(onPickFiles: () -> Unit, onPickFolder: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(88.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Join split files",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Pick the parts of a split file, or a whole folder. They are sorted by number, " +
                "you can reorder them by hand, and the parts are deleted only after the join is checked.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onPickFiles,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text("Add files")
        }
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(
            onClick = onPickFolder,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) {
            Text("Add a folder")
        }
    }
}

@Composable
private fun PartsList(
    parts: List<PartItem>,
    busy: Boolean,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onAddFiles: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "hint") {
            Text(
                text = "Sorted by number. The arrow buttons change the order the parts are joined in.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        itemsIndexed(parts, key = { _, part -> part.uri.toString() }) { index, part ->
            PartRow(
                index = index,
                part = part,
                lastIndex = parts.lastIndex,
                enabled = !busy,
                onMove = onMove,
                onRemove = onRemove,
            )
        }
        item(key = "add") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                TextButton(onClick = onAddFiles, enabled = !busy) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Add more files")
                }
            }
        }
    }
}

@Composable
private fun PartRow(
    index: Int,
    part: PartItem,
    lastIndex: Int,
    enabled: Boolean,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = part.name,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = part.size?.let { formatBytes(it) } ?: "size unknown",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { onMove(index, -1) }, enabled = enabled && index > 0) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move up")
            }
            IconButton(onClick = { onMove(index, 1) }, enabled = enabled && index < lastIndex) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move down")
            }
            IconButton(onClick = { onRemove(index) }, enabled = enabled) {
                Icon(Icons.Filled.Close, contentDescription = "Remove")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BottomPanel(
    parts: List<PartItem>,
    state: JoinState,
    total: Long,
    unknownSizes: Boolean,
    onSort: () -> Unit,
    onClear: () -> Unit,
    onJoin: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (state is JoinState.Running) {
                ProgressBlock(state, onCancel)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (parts.size == 1) "1 part" else "${parts.size} parts",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (unknownSizes) {
                                formatBytes(total) + " plus parts with no reported size"
                            } else {
                                formatBytes(total)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onSort) { Text("Sort") }
                    TextButton(onClick = onClear) { Text("Clear") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onJoin,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                    ) {
                        Text("Join")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressBlock(running: JoinState.Running, onCancel: () -> Unit) {
    val fraction = if (running.bytesTotal > 0L) {
        (running.bytesDone.toFloat() / running.bytesTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stageLabel(running),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            if (running.bytesTotal > 0L) {
                Text(
                    text = "${(fraction * 100f).toInt()}%",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (running.bytesTotal > 0L) {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                strokeCap = StrokeCap.Round,
            )
        } else {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(8.dp),
                strokeCap = StrokeCap.Round,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (running.bytesTotal > 0L) {
                    formatBytes(running.bytesDone) + " / " + formatBytes(running.bytesTotal)
                } else {
                    formatBytes(running.bytesDone)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = formatRate(running.bytesPerSecond),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = running.currentName,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onCancel) { Text("Cancel") }
    }
}

private fun stageLabel(running: JoinState.Running): String = when (running.stage) {
    JoinStage.JOINING -> {
        val index = (running.partIndex + 1).coerceAtMost(running.partCount)
        "Joining part $index of ${running.partCount}"
    }

    JoinStage.WRITING -> "Writing the destination"
    JoinStage.VERIFYING -> "Checking the sizes"
    JoinStage.DELETING -> "Deleting the parts"
}

@Composable
private fun ResultBanner(state: JoinState, onDismiss: () -> Unit) {
    val container: Color
    val content: Color
    when (state) {
        is JoinState.Finished -> {
            container = MaterialTheme.colorScheme.primaryContainer
            content = MaterialTheme.colorScheme.onPrimaryContainer
        }

        is JoinState.Failed -> {
            container = MaterialTheme.colorScheme.errorContainer
            content = MaterialTheme.colorScheme.onErrorContainer
        }

        else -> {
            container = MaterialTheme.colorScheme.secondaryContainer
            content = MaterialTheme.colorScheme.onSecondaryContainer
        }
    }

    Surface(
        color = container,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = resultTitle(state),
                    style = MaterialTheme.typography.titleSmall,
                    color = content,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = resultBody(state),
                    style = MaterialTheme.typography.bodySmall,
                    color = content,
                )
                if (state is JoinState.Finished && state.deleteFailures.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Could not delete: " + state.deleteFailures.joinToString(", ") +
                            ". Those parts are still in the list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = content,
                    )
                }
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = content)
            }
        }
    }
}

private fun resultTitle(state: JoinState): String = when (state) {
    is JoinState.Finished -> "Joined into " + state.outputName
    is JoinState.Failed -> "Join failed"
    is JoinState.Cancelled -> "Cancelled"
    else -> ""
}

private fun resultBody(state: JoinState): String = when (state) {
    is JoinState.Finished -> {
        val sizeLine = when (val destination = state.destinationBytes) {
            null -> formatBytes(state.outputBytes) + " written, and the byte count was checked against the parts."
            else -> formatBytes(destination) + " written, and the destination reports the same size."
        }
        val deleteLine = when {
            !state.deleteRequested -> "The parts were left in place."
            state.deletedParts == 0 -> "No part was deleted."
            state.deletedParts == 1 -> "1 part was deleted."
            else -> "${state.deletedParts} parts were deleted."
        }
        sizeLine + " " + deleteLine
    }

    is JoinState.Failed -> state.message
    is JoinState.Cancelled -> if (state.outputRemoved) {
        "The destination file was removed and no part was deleted."
    } else {
        "The destination file could not be removed, so delete it by hand. No part was deleted."
    }

    else -> ""
}

@Composable
private fun JoinDialog(
    parts: List<PartItem>,
    suggestedName: String,
    deleteAfter: Boolean,
    onDeleteChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val total = parts.sumOf { it.size ?: 0L }
    val unknown = parts.any { it.size == null }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Check, contentDescription = null) },
        title = { Text(if (parts.size == 1) "Join 1 part?" else "Join ${parts.size} parts?") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Output name", style = MaterialTheme.typography.labelLarge)
                Text(suggestedName, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(10.dp))
                Text("Total size", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = if (unknown) {
                        formatBytes(total) + " plus parts with no reported size"
                    } else {
                        formatBytes(total)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = deleteAfter, onCheckedChange = onDeleteChange)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (parts.size == 1) {
                            "Delete the part after the join"
                        } else {
                            "Delete the ${parts.size} parts after the join"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Parts are deleted only if the join finishes and the written file matches the " +
                        "total size of the parts. If anything fails, nothing is deleted.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (deleteAfter) {
                    Spacer(Modifier.height(14.dp))
                    Text("Will be deleted", style = MaterialTheme.typography.labelLarge)
                    parts.take(6).forEach { part ->
                        Text(
                            text = "· " + part.name,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (parts.size > 6) {
                        Text(
                            text = "· and ${parts.size - 6} more",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Choose destination") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
