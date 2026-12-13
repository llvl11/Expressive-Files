package com.baiel.expressivefiles.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.components.*
import com.baiel.expressivefiles.ui.theme.*
import com.baiel.expressivefiles.viewmodel.FileViewModel

private data class StorageCategorySpec(
    val titleRes: Int,
    val bytes: (StorageStats) -> Long,
    val color: Color,
    val type: FileType
)

private val STORAGE_CATEGORIES = listOf(
    StorageCategorySpec(R.string.analysis_cat_archives, { it.archivesBytes }, ArchiveZipColor, FileType.ARCHIVE),
    StorageCategorySpec(R.string.analysis_cat_images, { it.imagesBytes }, ImageColor, FileType.IMAGE),
    StorageCategorySpec(R.string.analysis_cat_videos, { it.videosBytes }, VideoColor, FileType.VIDEO),
    StorageCategorySpec(R.string.analysis_cat_documents, { it.documentsBytes }, DocumentColor, FileType.DOCUMENT),
    StorageCategorySpec(R.string.analysis_cat_audio, { it.audioBytes }, AudioColor, FileType.AUDIO),
    StorageCategorySpec(R.string.analysis_cat_apks, { it.apkBytes }, ApkColor, FileType.APK)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalysisScreen(
    viewModel: FileViewModel,
    onNavigateBack: () -> Unit,
    onOpenCategory: (FileType) -> Unit
) {
    LaunchedEffect(Unit) { viewModel.loadStorageStats(deepScan = true) }
    val stats by viewModel.storageStats.collectAsStateWithLifecycle()
    val usedRatio = (stats.usedBytes.toFloat() / stats.totalBytes.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)

    Scaffold(
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.analysis_title), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black) },
                navigationIcon = {
                    ChunkyIconButton(Icons.AutoMirrored.Rounded.ArrowBack, onNavigateBack, Modifier.padding(start = 8.dp), stringResource(R.string.breadcrumb_back), size = 40.dp, shape = ChunkyIconShape)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(shape = ChunkyTileShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp)) {
                    Text(stringResource(R.string.analysis_total_used_label), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                    Spacer(Modifier.height(4.dp))
                    Text(formatFileSize(stats.usedBytes), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        stringResource(R.string.analysis_free_of_total, formatFileSize(stats.freeBytes), formatFileSize(stats.totalBytes)),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Spacer(Modifier.height(14.dp))
                    SquigglyProgressIndicator(
                        progress = usedRatio,
                        modifier = Modifier.fillMaxWidth().height(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.4f),
                        showTrack = false
                    )
                }
            }
            Text(stringResource(R.string.analysis_breakdown_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Text(stringResource(R.string.analysis_breakdown_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp))
            STORAGE_CATEGORIES.forEach { spec ->
                Surface(
                    shape = ChunkyTileShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth().clip(ChunkyTileShape).clickable { onOpenCategory(spec.type) }
                ) {
                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        CookieIconContainer(spec.color, size = 46.dp, shape = ChunkyIconShape) {
                            Icon(fileTypeIcon(spec.type), null, tint = spec.color, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(spec.titleRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(2.dp))
                            Text(formatFileSize(spec.bytes(stats)), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), modifier = Modifier.size(22.dp))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun categoryTitle(type: FileType): String = when (type) {
    FileType.IMAGE -> stringResource(R.string.filter_images)
    FileType.VIDEO -> stringResource(R.string.filter_videos)
    FileType.AUDIO -> stringResource(R.string.filter_audio)
    FileType.DOCUMENT -> stringResource(R.string.filter_docs)
    FileType.ARCHIVE -> stringResource(R.string.filter_archives)
    FileType.APK -> stringResource(R.string.filter_apk)
    FileType.CODE -> stringResource(R.string.filter_code)
    else -> type.name
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun StorageCategoryFilesScreen(
    viewModel: FileViewModel,
    category: FileType,
    onNavigateBack: () -> Unit
) {
    LaunchedEffect(category) { viewModel.clearSelection(); viewModel.loadCategoryFiles(category) }
    DisposableEffect(category) { onDispose { viewModel.markCategoryDrillActive(null) } }

    val files by viewModel.categoryFiles.collectAsStateWithLifecycle()
    val isLoading by viewModel.isCategoryLoading.collectAsStateWithLifecycle()
    val selectedPaths by viewModel.selectedPaths.collectAsStateWithLifecycle()
    val isSelectionMode = selectedPaths.isNotEmpty()
    var isRefreshing by remember { mutableStateOf(false) }
    val title = categoryTitle(category)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (!isLoading) {
                            Text(pluralStringResource(R.plurals.list_items_suffix, files.size, files.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                        }
                    }
                },
                navigationIcon = {
                    ChunkyIconButton(Icons.AutoMirrored.Rounded.ArrowBack, { viewModel.clearSelection(); onNavigateBack() }, Modifier.padding(start = 8.dp), size = 40.dp, shape = ChunkyIconShape)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val sorts by viewModel.categorySorts.collectAsStateWithLifecycle()
            val effectiveSort = sorts[category.name] ?: viewModel.categorySortFor(category)
            CategorySortBar(effectiveSort.first, effectiveSort.second, { mode, order -> viewModel.setCategorySort(category, mode, order) })
            Box(Modifier.weight(1f).fillMaxSize()) {
                PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { isRefreshing = true; viewModel.loadCategoryFiles(category) },
                    modifier = Modifier.fillMaxSize()
                ) {
                    AnimatedContent(
                        targetState = isLoading to files.isEmpty(),
                        transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(150)) },
                        label = "category_content"
                    ) { (loading, empty) ->
                        when {
                            loading && empty -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                                    Spacer(Modifier.height(12.dp))
                                    Text(stringResource(R.string.category_loading, title), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            empty -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(fileTypeIcon(category), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
                                    Spacer(Modifier.height(12.dp))
                                    Text(stringResource(R.string.category_none_found, title.lowercase()), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                                    Spacer(Modifier.height(6.dp))
                                    Text(stringResource(R.string.category_none_found_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            else -> LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 100.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(files, key = { it.path }, contentType = { it.fileType }) { item ->
                                    FileListCard(
                                        item = item,
                                        isSelected = item.path in selectedPaths,
                                        isSelectionMode = isSelectionMode,
                                        showParentPath = true,
                                        onClick = { if (viewModel.selectedPaths.value.isNotEmpty()) viewModel.toggleSelection(item) else viewModel.openFile(item) },
                                        onLongClick = { viewModel.toggleSelection(item) },
                                        onMoreClick = { viewModel.showActionSheet(item) },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                        }
                    }
                }
                LaunchedEffect(isLoading) { if (!isLoading) isRefreshing = false }
                HomeBottomActionStrip(
                    clipboardFlow = viewModel.clipboard,
                    isSelectionMode = isSelectionMode,
                    selectedCount = selectedPaths.size,
                    onClearSelected = viewModel::clearSelection,
                    onPaste = null,
                    onClearClipboard = viewModel::clearClipboard,
                    onCopySelected = viewModel::copySelected,
                    onCutSelected = viewModel::cutSelected,
                    onCompressSelected = viewModel::requestCreateArchive,
                    onShareSelected = viewModel::shareSelectedFiles,
                    onDeleteSelected = viewModel::deleteSelectedFiles,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
