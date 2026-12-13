package com.baiel.expressivefiles.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.archive.ArchiveEngine
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.theme.*
import com.baiel.expressivefiles.viewmodel.localizedArchiveError
import kotlinx.coroutines.*

private data class ActionSpec(
    val icon: ImageVector,
    val title: String,
    val action: (FileItem) -> Unit,
    val destructive: Boolean = false
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionSheet(
    targetItem: FileItem,
    onDismiss: () -> Unit,
    onOpen: (FileItem) -> Unit,
    onOpenWithExternalApp: (FileItem) -> Unit,
    onCopy: (FileItem) -> Unit,
    onCut: (FileItem) -> Unit,
    onRename: (FileItem) -> Unit,
    onDelete: (FileItem) -> Unit,
    onShare: (FileItem) -> Unit,
    onCompress: (FileItem) -> Unit,
    onExtract: (FileItem) -> Unit,
    onInspectArchive: (FileItem) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val (icon, color) = getFileIconAndColor(targetItem, MaterialTheme.colorScheme.primary)
    val isReadableArchive = targetItem.fileType == FileType.ARCHIVE && targetItem.archiveType != null && targetItem.archiveType != ArchiveType.OTHER
    val dateLoading = stringResource(R.string.list_date_loading)
    val infoDate = formatDate(targetItem.lastModified).takeUnless { it == DATE_LOADING_SENTINEL } ?: dateLoading
    val infoMeta = if (targetItem.isDirectory) {
        "${targetItem.childCount?.let { pluralStringResource(R.plurals.clipboard_items_suffix, it, it) } ?: stringResource(R.string.list_empty_dir)} • $infoDate"
    } else {
        "${targetItem.size?.let(::formatFileSize) ?: "..."} • $infoDate"
    }

    val actions = buildList {
        add(ActionSpec(Icons.AutoMirrored.Rounded.OpenInNew, stringResource(if (targetItem.isDirectory) R.string.sheet_open_folder else R.string.sheet_open_with_app), onOpen))
        if (!targetItem.isDirectory) add(ActionSpec(Icons.Rounded.Apps, stringResource(R.string.sheet_open_external), onOpenWithExternalApp))
        if (isReadableArchive) {
            add(ActionSpec(Icons.Rounded.Unarchive, stringResource(R.string.sheet_extract_all), onExtract))
            add(ActionSpec(Icons.Rounded.FolderZip, stringResource(R.string.sheet_inspect), onInspectArchive))
        }
        add(ActionSpec(Icons.Rounded.ContentCopy, stringResource(R.string.sheet_copy), onCopy))
        add(ActionSpec(Icons.Rounded.ContentCut, stringResource(R.string.sheet_cut), onCut))
        add(ActionSpec(Icons.Rounded.Archive, stringResource(R.string.sheet_compress), onCompress))
        add(ActionSpec(Icons.Rounded.DriveFileRenameOutline, stringResource(R.string.sheet_rename), onRename))
        if (!targetItem.isDirectory) add(ActionSpec(Icons.Rounded.Share, stringResource(R.string.sheet_share), onShare))
        add(ActionSpec(Icons.Rounded.Delete, stringResource(R.string.sheet_delete), onDelete, destructive = true))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = ChunkySheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = {
            Box(Modifier.padding(top = 16.dp).size(40.dp, 5.dp).clip(PillShape).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)))
        }
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 28.dp, start = 20.dp, end = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                CookieIconContainer(backgroundColor = color, size = 52.dp, shape = ChunkyIconShape) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(targetItem.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(infoMeta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                CloseIconButton(onClick = onDismiss)
            }
            Spacer(Modifier.height(20.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                actions.forEach { spec ->
                    val tint = if (spec.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    Surface(
                        modifier = Modifier.fillMaxWidth().clip(ChunkyTileShape).clickable { onDismiss(); spec.action(targetItem) },
                        shape = ChunkyTileShape,
                        color = Color.Transparent
                    ) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(spec.icon, null, tint = tint, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(12.dp))
                            Text(spec.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = tint, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArchiveViewerSheet(
    archiveItem: FileItem,
    onDismiss: () -> Unit,
    onExtractArchive: (FileItem) -> Unit
) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf<List<ArchiveEntryItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var loadFailed by remember { mutableStateOf(false) }
    var errorDetail by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(archiveItem.path) {
        isLoading = true
        loadFailed = false
        errorDetail = null
        try {
            entries = withContext(Dispatchers.IO) { ArchiveEngine.listArchiveEntries(archiveItem.file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadFailed = true
            errorDetail = e.message?.let { localizedArchiveError(context, it) }
        } finally {
            isLoading = false
        }
    }

    val filteredEntries = remember(entries, searchQuery) {
        if (searchQuery.isBlank()) entries else entries.filter { it.path.contains(searchQuery, ignoreCase = true) }
    }
    val totalUncompressed = remember(entries) { entries.sumOf { it.size } }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            var dragY by remember { mutableFloatStateOf(0f) }
            val smoothedY by animateFloatAsState(dragY, spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow), label = "archive_sheet_drag")
            val dismissThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }

            Surface(
                shape = ChunkySheetShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 16.dp,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.87f).graphicsLayer { translationY = smoothedY.coerceAtLeast(0f) }
            ) {
                Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp, start = 20.dp, end = 20.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onVerticalDrag = { change, dy -> change.consume(); dragY = (dragY + dy).coerceAtLeast(0f) },
                                onDragEnd = { if (dragY > dismissThresholdPx) onDismiss() else dragY = 0f },
                                onDragCancel = { dragY = 0f }
                            )
                        },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(Modifier.size(44.dp, 5.dp).clip(PillShape).background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)))
                        Spacer(Modifier.height(14.dp))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                val (icon, color) = getFileIconAndColor(archiveItem)
                                CookieIconContainer(backgroundColor = color, size = 48.dp, shape = ChunkyIconShape) {
                                    Icon(icon, null, tint = color, modifier = Modifier.size(26.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(archiveItem.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val subtitle = when {
                                        isLoading -> stringResource(R.string.viewer_reading_table)
                                        loadFailed -> null
                                        else -> "${pluralStringResource(R.plurals.viewer_entries_count, entries.size, entries.size)} • ${stringResource(R.string.viewer_uncompressed_size, formatFileSize(totalUncompressed))}"
                                    }
                                    if (subtitle != null) {
                                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            CloseIconButton(onClick = onDismiss)
                        }
                        Spacer(Modifier.height(14.dp))
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.viewer_filter_hint)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                            singleLine = true,
                            shape = ExpressiveRoundedShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when {
                            isLoading -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                Spacer(Modifier.height(12.dp))
                                Text(stringResource(R.string.viewer_reading_table), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            loadFailed -> Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                Text(stringResource(R.string.viewer_archive_error), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
                                if (!errorDetail.isNullOrBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(errorDetail!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                                }
                            }
                            filteredEntries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text(
                                    stringResource(if (entries.isEmpty()) R.string.viewer_archive_empty else R.string.viewer_no_matches),
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline
                                )
                            }
                            else -> LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                itemsIndexed(filteredEntries, key = { i, e -> "$i:${e.path}" }) { _, entry ->
                                    Surface(shape = ChunkyIconShape, color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), modifier = Modifier.fillMaxWidth()) {
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = if (entry.isDirectory) Icons.Rounded.Folder else fileTypeIcon(archiveEntryFileType(entry.name, false)),
                                                contentDescription = null,
                                                tint = if (entry.isDirectory) FolderColor else MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(entry.path, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (!entry.isDirectory) {
                                                    val compressed = entry.compressedSize
                                                    val sizeText = if (compressed in 1 until entry.size) {
                                                        stringResource(R.string.viewer_entry_sizes, formatFileSize(entry.size), formatFileSize(compressed))
                                                    } else {
                                                        stringResource(R.string.viewer_entry_size, formatFileSize(entry.size))
                                                    }
                                                    Text(sizeText, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    ChunkyButton(
                        text = stringResource(R.string.viewer_extract_all),
                        onClick = { onDismiss(); onExtractArchive(archiveItem) },
                        icon = Icons.Rounded.Unarchive,
                        enabled = !isLoading && !loadFailed,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
