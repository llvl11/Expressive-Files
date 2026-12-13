package com.baiel.expressivefiles.ui.screens.home

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.components.*
import com.baiel.expressivefiles.ui.theme.*
import dev.chrisbanes.haze.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import kotlin.math.*
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectoryPage(
    directory: File,
    rootDirectory: File,
    files: List<FileItem>,
    isLoading: Boolean,
    showStorageOverview: Boolean,
    storageOverviewCollapsed: Boolean,
    storageStatsFlow: StateFlow<StorageStats>,
    hazeState: HazeState,
    selectedCategory: FileType?,
    searchQuery: String,
    isSearchActive: Boolean = false,
    showSortBar: Boolean,
    sortMode: SortMode,
    sortOrder: SortOrder,
    onSortChange: (SortMode, SortOrder) -> Unit,
    viewMode: ViewMode,
    isSelectionMode: Boolean,
    selectedPaths: Set<String>,
    filesDirectory: File?,
    unreadableFolder: Boolean = false,
    topChromeHeight: Dp,
    onNavigateToDir: (File) -> Unit,
    onNavigateBack: () -> Unit,
    onToggleStorageCollapse: () -> Unit,
    onCategoryClick: (FileType?) -> Unit,
    onAnalyzeStorageClick: () -> Unit,
    onFileClick: (FileItem) -> Unit,
    onFileLongClick: (FileItem) -> Unit,
    onFileMoreClick: (FileItem) -> Unit,
    onRefresh: () -> Unit = {}
) {
    val storageStats by storageStatsFlow.collectAsStateWithLifecycle()
    var isRefreshing by remember { mutableStateOf(false) }
    var chromeHeightPx by remember { mutableIntStateOf(0) }

    val isAtRoot = directory.absolutePath == rootDirectory.absolutePath
    val heroVisible = showStorageOverview && isAtRoot && searchQuery.isEmpty() && selectedCategory == null
    val sortBarVisible = showSortBar && searchQuery.isEmpty()

    var lastDirPath by remember { mutableStateOf<String?>(null) }
    val navDirection = remember(directory.path) {
        val prev = lastDirPath
        if (prev != null && directory.path.count { it == '/' } < prev.count { it == '/' }) -1 else 1
    }
    LaunchedEffect(directory.path) { lastDirPath = directory.path }

    val glassTint = frostedGlassTint()
    val stripGap = 12.dp
    val folderGap = 24.dp
    val density = LocalDensity.current
    val chromeHeight = with(density) { chromeHeightPx.toDp() }
    val riseBudgetPx = with(density) { 4.dp.toPx() }.roundToInt()
    val stripElastic = rememberElasticScrollState()

    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pathEnterSlide(directory.path, navDirection)
                .clipToBounds()
                .elasticScrollObserver(stripElastic)
        ) {
            val maxChromeHeight = (maxHeight - topChromeHeight - stripGap * 2).coerceAtLeast(0.dp)
            val usedChromeHeight = minOf(chromeHeight, maxChromeHeight)
            val driftFor: (Float) -> Int = { weight -> (stripElastic.offsetPx * weight).roundToInt().coerceAtLeast(-riseBudgetPx) }

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { isRefreshing = true; onRefresh() },
                modifier = Modifier.fillMaxSize()
            ) {
                val scrollPositions = remember { boundedLruMap<String, Pair<Int, Int>>() }
                val scrollKey = "${viewMode.name}:${directory.absolutePath}:${selectedCategory?.name ?: "ALL"}:$searchQuery"
                key(directory.absolutePath, selectedCategory?.name ?: "ALL", viewMode.name, searchQuery) {
                    FileListContent(
                        directory = directory,
                        filesDirectory = filesDirectory,
                        unreadableFolder = unreadableFolder,
                        files = files,
                        isLoading = isLoading,
                        searchQuery = searchQuery,
                        topContentPadding = topChromeHeight + stripGap + usedChromeHeight + folderGap,
                        loadingBarTopPadding = topChromeHeight + stripGap + usedChromeHeight + 8.dp,
                        viewMode = viewMode,
                        isSelectionMode = isSelectionMode,
                        selectedPaths = selectedPaths,
                        scrollPositions = scrollPositions,
                        scrollKey = scrollKey,
                        hazeState = hazeState,
                        onFileClick = onFileClick,
                        onFileLongClick = onFileLongClick,
                        onFileMoreClick = onFileMoreClick
                    )
                }
            }
            LaunchedEffect(isLoading) { if (!isLoading) isRefreshing = false }

            if (!isSearchActive) {
                HazeFadeBand(hazeState, topChromeHeight + 96.dp, top = true, modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth())
            }
            HazeFadeBand(hazeState, 96.dp, top = false, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth())

            val driftHeadroom = 16.dp
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .testTag("chrome_stack")
                    .padding(start = 12.dp, top = topChromeHeight + stripGap - driftHeadroom, end = 12.dp)
                    .heightIn(max = maxChromeHeight)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = driftHeadroom)
                    .onSizeChanged { chromeHeightPx = it.height },
                verticalArrangement = Arrangement.spacedBy(stripGap)
            ) {
                if (!isAtRoot) {
                    FrostedStrip(
                        tag = "breadcrumb_strip",
                        popKey = directory.path,
                        driftPx = { driftFor(0.4f) },
                        hazeState = hazeState,
                        glassTint = glassTint
                    ) {
                        Column(Modifier.fillMaxWidth().pathEnterSlide(directory.path, navDirection).clipToBounds()) {
                            BreadcrumbBar(directory, rootDirectory, onNavigateToDir, onNavigateBack)
                        }
                    }
                }
                if (heroVisible) {
                    StorageHeroCard(
                        stats = storageStats,
                        isCollapsed = storageOverviewCollapsed,
                        onToggleCollapse = onToggleStorageCollapse,
                        onAnalyzeStorageClick = onAnalyzeStorageClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("storage_hero")
                            .offset { IntOffset(0, driftFor(0.3f)) }
                            .pathEnterSlide(directory.path, navDirection)
                            .clipToBounds()
                    )
                }
                if (searchQuery.isEmpty()) {
                    Column {
                        FrostedStrip(
                            tag = "filter_strip",
                            popKey = directory.path,
                            driftPx = { driftFor(0.65f) },
                            hazeState = hazeState,
                            glassTint = glassTint
                        ) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                categoryFilters().forEach { (type, label) ->
                                    ChunkyChip(label, selectedCategory == type, { onCategoryClick(type) }, icon = type?.let(::fileTypeIcon))
                                }
                            }
                        }
                        AnimatedVisibility(
                            visible = sortBarVisible,
                            enter = expandVertically(spring(1f, 380f), expandFrom = Alignment.Top) +
                                fadeIn(tween(160)) +
                                scaleIn(spring(0.62f, 380f), initialScale = 0.86f, transformOrigin = TransformOrigin(0.5f, 0f)),
                            exit = shrinkVertically(tween(180), shrinkTowards = Alignment.Top) +
                                fadeOut(tween(120)) +
                                scaleOut(tween(180), targetScale = 0.94f, transformOrigin = TransformOrigin(0.5f, 0f)),
                            label = "sort_strip_reveal"
                        ) {
                            FrostedStrip(
                                tag = "sort_strip",
                                popKey = null,
                                driftPx = { driftFor(1f) },
                                hazeState = hazeState,
                                glassTint = glassTint,
                                modifier = Modifier.padding(top = stripGap)
                            ) {
                                CategorySortBar(sortMode, sortOrder, onSortChange, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedStrip(
    tag: String,
    popKey: Any?,
    driftPx: () -> Int,
    hazeState: HazeState,
    glassTint: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val scale = if (popKey != null) {
        remember { Animatable(0.94f) }.also { anim ->
            LaunchedEffect(popKey) {
                anim.snapTo(0.94f)
                anim.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 380f))
            }
        }
    } else null
    Surface(
        shape = PillShape,
        color = Color.Transparent,
        modifier = modifier
            .fillMaxWidth()
            .testTag(tag)
            .let { m -> if (scale != null) m.graphicsLayer { scaleX = scale.value; scaleY = scale.value } else m }
            .offset { IntOffset(0, driftPx()) }
            .frostedGlass(hazeState, glassTint, blur = 16.dp, shape = PillShape),
        content = content
    )
}

@Composable
private fun Modifier.pathEnterSlide(key: Any?, direction: Int = 1): Modifier {
    val distancePx = with(LocalDensity.current) { 48.dp.toPx() }
    val slide = remember(key, direction) { Animatable(direction * distancePx) }
    LaunchedEffect(key, direction) {
        try { slide.animateTo(0f, tween(220, easing = FastOutSlowInEasing)) }
        finally { withContext(NonCancellable) { slide.snapTo(0f) } }
    }
    return graphicsLayer {
        translationX = slide.value
        alpha = 1f - (abs(slide.value) / distancePx).coerceIn(0f, 1f)
    }
}

@Composable
private fun Modifier.elasticEnterSlide(key: Any?): Modifier {
    val distancePx = with(LocalDensity.current) { 36.dp.toPx() }
    val slide = remember(key) { Animatable(distancePx) }
    val fade = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        try {
            launch { slide.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 380f)) }
            fade.animateTo(1f, tween(140))
        } finally {
            withContext(NonCancellable) { slide.snapTo(0f); fade.snapTo(1f) }
        }
    }
    return graphicsLayer { translationY = slide.value; alpha = fade.value }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileListContent(
    directory: File,
    filesDirectory: File?,
    unreadableFolder: Boolean,
    files: List<FileItem>,
    isLoading: Boolean,
    searchQuery: String,
    topContentPadding: Dp,
    loadingBarTopPadding: Dp,
    viewMode: ViewMode,
    isSelectionMode: Boolean,
    selectedPaths: Set<String>,
    scrollPositions: MutableMap<String, Pair<Int, Int>>,
    scrollKey: String,
    hazeState: HazeState,
    onFileClick: (FileItem) -> Unit,
    onFileLongClick: (FileItem) -> Unit,
    onFileMoreClick: (FileItem) -> Unit
) {
    var showLoadCue by remember { mutableStateOf(false) }
    LaunchedEffect(isLoading) {
        if (isLoading) { delay(150.milliseconds); showLoadCue = true } else showLoadCue = false
    }
    val isStaleFolder = filesDirectory != null && filesDirectory.absolutePath != directory.absolutePath
    val bottomPadding = 100.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize().hazeSource(hazeState).elasticEnterSlide(directory.path to viewMode.name)) {
        when {
            isStaleFolder || (isLoading && files.isEmpty()) -> Box(Modifier.fillMaxSize()) {
                SquigglyProgressIndicator(
                    showTrack = false,
                    modifier = Modifier.fillMaxWidth().padding(top = topContentPadding, start = 24.dp, end = 24.dp).align(Alignment.TopCenter)
                )
            }
            files.isEmpty() -> EmptyFolderView(searchQuery.isNotEmpty(), unreadableFolder)
            viewMode == ViewMode.LIST -> {
                val listState = rememberLazyListState()
                FolderScrollPersistence(scrollPositions, scrollKey, files.size, { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }) { i, o -> listState.scrollToItem(i, o) }
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topContentPadding, bottom = bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(files, key = { it.path }, contentType = { it.fileType }) { item ->
                        FileListCard(
                            item = item, isSelected = item.path in selectedPaths, isSelectionMode = isSelectionMode,
                            onClick = { onFileClick(item) }, onLongClick = { onFileLongClick(item) }, onMoreClick = { onFileMoreClick(item) },
                            modifier = Modifier.animateItem()
                        )
                    }
                }
            }
            viewMode == ViewMode.GRID -> FileLazyGrid(files, scrollPositions, scrollKey, 3, 10.dp, topContentPadding, bottomPadding) { item ->
                FileGridCard(
                    item = item, isSelected = item.path in selectedPaths, isSelectionMode = isSelectionMode,
                    onClick = { onFileClick(item) }, onLongClick = { onFileLongClick(item) }, modifier = Modifier.animateItem()
                )
            }
            else -> FileLazyGrid(files, scrollPositions, scrollKey, 2, 12.dp, topContentPadding, bottomPadding) { item ->
                FileExpressiveCard(
                    item = item, isSelected = item.path in selectedPaths, isSelectionMode = isSelectionMode,
                    onClick = { onFileClick(item) }, onLongClick = { onFileLongClick(item) }, onMoreClick = { onFileMoreClick(item) },
                    modifier = Modifier.animateItem()
                )
            }
        }
        if (showLoadCue && files.isNotEmpty() && !isStaleFolder) {
            SquigglyProgressIndicator(
                showTrack = false,
                modifier = Modifier.fillMaxWidth().padding(top = loadingBarTopPadding, start = 12.dp, end = 12.dp).align(Alignment.TopCenter)
            )
        }
    }
}

@Composable
private fun EmptyFolderView(isSearch: Boolean, isUnreadable: Boolean) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CookieIconContainer(MaterialTheme.colorScheme.primary, size = 72.dp, shape = ChunkyIconShape) {
            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(when { isUnreadable -> R.string.list_no_access; isSearch -> R.string.list_no_matches; else -> R.string.list_folder_empty }),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(when { isUnreadable -> R.string.list_no_access_hint; isSearch -> R.string.list_no_matches_hint; else -> R.string.list_empty_hint }),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
        )
    }
}

private fun <K, V> boundedLruMap(): MutableMap<K, V> = object : LinkedHashMap<K, V>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>): Boolean = size > 32
}

@Composable
private fun categoryFilters(): List<Pair<FileType?, String>> = listOf(
    null to stringResource(R.string.filter_all),
    FileType.IMAGE to stringResource(R.string.filter_images),
    FileType.VIDEO to stringResource(R.string.filter_videos),
    FileType.AUDIO to stringResource(R.string.filter_audio),
    FileType.DOCUMENT to stringResource(R.string.filter_docs),
    FileType.ARCHIVE to stringResource(R.string.filter_archives),
    FileType.CODE to stringResource(R.string.filter_code),
    FileType.APK to stringResource(R.string.filter_apk)
)

@Composable
private fun FolderScrollPersistence(
    scrollPositions: MutableMap<String, Pair<Int, Int>>,
    scrollKey: String,
    itemCount: Int,
    currentPosition: () -> Pair<Int, Int>,
    scrollToPosition: suspend (Int, Int) -> Unit
) {
    var restored by remember(scrollKey) { mutableStateOf(false) }
    LaunchedEffect(scrollKey, itemCount) {
        if (!restored && itemCount > 0) {
            restored = true
            scrollPositions.remove(scrollKey)?.let { (idx, off) -> runCatching { scrollToPosition(idx.coerceAtMost(itemCount - 1), off) } }
        }
    }
    LaunchedEffect(scrollKey) {
        snapshotFlow(currentPosition).dropWhile { !restored }.collect { scrollPositions[scrollKey] = it }
    }
}

@Composable
private fun FileLazyGrid(
    files: List<FileItem>,
    scrollPositions: MutableMap<String, Pair<Int, Int>>,
    scrollKey: String,
    columns: Int,
    cellSpacing: Dp,
    topContentPadding: Dp,
    bottomPadding: Dp,
    card: @Composable LazyGridItemScope.(FileItem) -> Unit
) {
    val gridState = rememberLazyGridState()
    FolderScrollPersistence(scrollPositions, scrollKey, files.size, { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }) { i, o -> gridState.scrollToItem(i, o) }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Fixed(columns),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topContentPadding, bottom = bottomPadding),
        horizontalArrangement = Arrangement.spacedBy(cellSpacing),
        verticalArrangement = Arrangement.spacedBy(cellSpacing),
        modifier = Modifier.fillMaxSize()
    ) {
        items(files, key = { it.path }, contentType = { it.fileType }, itemContent = card)
    }
}
