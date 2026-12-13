package com.baiel.expressivefiles.ui.screens

import android.app.Activity
import android.content.Intent
import android.os.SystemClock
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.components.*
import com.baiel.expressivefiles.ui.screens.home.DirectoryPage
import com.baiel.expressivefiles.ui.theme.*
import com.baiel.expressivefiles.viewmodel.FileViewModel
import dev.chrisbanes.haze.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import kotlin.math.roundToInt

private enum class TopBarMode { STANDARD, SEARCH, SELECTION }

private val FabMenuShape = RoundedCornerShape(26.dp)

private class HomeCallbacks(private val viewModel: FileViewModel) {
    val onFileClick: (FileItem) -> Unit = { item ->
        if (viewModel.selectedPaths.value.isNotEmpty()) viewModel.toggleSelection(item) else viewModel.openFile(item)
    }
    val onFileLongClick: (FileItem) -> Unit = { viewModel.toggleSelection(it) }
    val onFileMoreClick: (FileItem) -> Unit = { viewModel.showActionSheet(it) }
    val onNavigateToDir: (File) -> Unit = { viewModel.navigateToDirectory(it) }
    val onNavigateBack: () -> Unit = { viewModel.navigateBack() }
}

@Composable
fun HomeScreen(
    viewModel: FileViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToStorageAnalysis: () -> Unit,
) {
    val context = LocalContext.current
    val files by viewModel.files.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val currentDirectory by viewModel.currentDirectory.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedCategory by viewModel.selectedCategory.collectAsStateWithLifecycle()
    val selectedPaths by viewModel.selectedPaths.collectAsStateWithLifecycle()
    val isAllSelected by viewModel.isAllSelected.collectAsStateWithLifecycle()
    val filesDirectory by viewModel.filesDirectory.collectAsStateWithLifecycle()
    val unreadableFolder by viewModel.unreadableFolder.collectAsStateWithLifecycle()
    val categorySorts by viewModel.categorySorts.collectAsStateWithLifecycle()

    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var showSortBar by rememberSaveable { mutableStateOf(false) }
    var showFabMenu by remember { mutableStateOf(false) }
    val hazeState = rememberHazeState()
    val fabElastic = rememberElasticScrollState(maxOffset = 12.dp)
    val isSelectionMode = selectedPaths.isNotEmpty()

    var backProgress by remember { mutableFloatStateOf(0f) }
    var isBackInProgress by remember { mutableStateOf(false) }
    var lastBackExitAttempt by remember { mutableLongStateOf(0L) }
    val callbacks = remember(viewModel) { HomeCallbacks(viewModel) }
    val exitToastText = stringResource(R.string.back_press_again_to_exit)

    LaunchedEffect(isSelectionMode) { if (isSelectionMode) showFabMenu = false }
    LaunchedEffect(currentDirectory) { isSearchActive = false }

    PredictiveBackHandler(enabled = true) { progressFlow ->
        try {
            isBackInProgress = true
            progressFlow.collect { backProgress = it.progress }
            val hasSelection = viewModel.selectedPaths.value.isNotEmpty()
            val activeCategory = viewModel.selectedCategory.value
            val handled = when {
                showFabMenu -> { showFabMenu = false; true }
                hasSelection -> { viewModel.clearSelection(); true }
                isSearchActive -> { isSearchActive = false; viewModel.setSearchQuery(""); true }
                showSortBar -> { showSortBar = false; true }
                activeCategory != null -> { viewModel.setCategoryFilter(null); true }
                else -> viewModel.navigateBack()
            }
            if (!handled) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastBackExitAttempt < 2000L) (context as? Activity)?.finish()
                else {
                    lastBackExitAttempt = now
                    Toast.makeText(context, exitToastText, Toast.LENGTH_SHORT).show()
                }
            }
        } catch (_: CancellationException) {
            // Back gesture canceled by user.
        } finally {
            isBackInProgress = false
            backProgress = 0f
        }
    }

    Scaffold(
        floatingActionButton = {
            val hasClipboard by viewModel.clipboard.collectAsStateWithLifecycle()
            val fabOffset by animateDpAsState(if (isSelectionMode || hasClipboard != null) 92.dp else 0.dp, spring(0.85f, 340f), label = "fab_offset")
            Box(Modifier.padding(bottom = fabOffset.coerceAtLeast(0.dp)).offset { IntOffset(0, fabElastic.offsetPx.roundToInt()) }) {
                HomeFab(
                    hazeState = hazeState,
                    showFabMenu = showFabMenu,
                    onFabClick = { showFabMenu = !showFabMenu },
                    onNewFolder = { showFabMenu = false; viewModel.requestNewItem(DialogActionType.NEW_FOLDER) },
                    onNewFile = { showFabMenu = false; viewModel.requestNewItem(DialogActionType.NEW_FILE) }
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        val density = LocalDensity.current
        val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        var topChromeHeightPx by remember { mutableIntStateOf(0) }
        val topChromeHeight = if (topChromeHeightPx > 0) with(density) { topChromeHeightPx.toDp() } else statusBarTop + 64.dp
        val backShiftPx = with(density) { 16.dp.toPx() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown(requireUnconsumed = false); if (showFabMenu) showFabMenu = false }
                }
                .nestedScroll(remember {
                    object : NestedScrollConnection {
                        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                            if (showFabMenu) showFabMenu = false
                            return Offset.Zero
                        }
                    }
                })
                .elasticScrollObserver(fabElastic)
                .graphicsLayer {
                    if (isBackInProgress) {
                        translationX = backProgress * backShiftPx
                        alpha = 1f - (backProgress * 0.08f)
                        shape = RoundedCornerShape((backProgress * 14f).dp)
                        clip = true
                    } else {
                        translationX = 0f
                        alpha = 1f
                        clip = false
                    }
                }
        ) {
            Box(Modifier.fillMaxSize()) {
                DirectoryPage(
                    directory = currentDirectory,
                    rootDirectory = viewModel.rootDirectory,
                    files = files,
                    isLoading = isLoading,
                    showSortBar = showSortBar,
                    sortMode = selectedCategory?.let { categorySorts[it.name] }?.first ?: settings.sortMode,
                    sortOrder = selectedCategory?.let { categorySorts[it.name] }?.second ?: settings.sortOrder,
                    onSortChange = { mode, order ->
                        selectedCategory?.let { viewModel.setCategorySort(it, mode, order) } ?: viewModel.updateSort(mode, order)
                    },
                    showStorageOverview = settings.showStorageOverview,
                    storageOverviewCollapsed = settings.storageOverviewCollapsed,
                    storageStatsFlow = viewModel.storageStats,
                    hazeState = hazeState,
                    selectedCategory = selectedCategory,
                    searchQuery = searchQuery,
                    isSearchActive = isSearchActive,
                    viewMode = settings.viewMode,
                    isSelectionMode = isSelectionMode,
                    selectedPaths = selectedPaths,
                    filesDirectory = filesDirectory,
                    unreadableFolder = unreadableFolder,
                    topChromeHeight = topChromeHeight,
                    onNavigateToDir = callbacks.onNavigateToDir,
                    onNavigateBack = callbacks.onNavigateBack,
                    onToggleStorageCollapse = viewModel::toggleStorageOverviewCollapsed,
                    onCategoryClick = viewModel::setCategoryFilter,
                    onAnalyzeStorageClick = onNavigateToStorageAnalysis,
                    onFileClick = callbacks.onFileClick,
                    onFileLongClick = callbacks.onFileLongClick,
                    onFileMoreClick = callbacks.onFileMoreClick,
                    onRefresh = viewModel::refreshCurrentDirectory
                )
                PermissionGate(viewModel) {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply { data = "package:${context.packageName}".toUri() }
                    )
                }
                HomeBottomActionStrip(
                    clipboardFlow = viewModel.clipboard,
                    isSelectionMode = isSelectionMode,
                    selectedCount = selectedPaths.size,
                    onClearSelected = viewModel::clearSelection,
                    onPaste = viewModel::pasteToCurrentDirectory,
                    onClearClipboard = viewModel::clearClipboard,
                    onCopySelected = viewModel::copySelected,
                    onCutSelected = viewModel::cutSelected,
                    onCompressSelected = viewModel::requestCreateArchive,
                    onShareSelected = viewModel::shareSelectedFiles,
                    onDeleteSelected = viewModel::deleteSelectedFiles,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = padding.calculateBottomPadding())
                )
            }
            Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().onSizeChanged { topChromeHeightPx = it.height }) {
                HomeTopBar(
                    isSearchActive = isSearchActive,
                    onSearchActiveChange = { isSearchActive = it },
                    searchQuery = searchQuery,
                    onSearchQueryChange = viewModel::setSearchQuery,
                    isSelectionMode = isSelectionMode,
                    selectedPathsCount = selectedPaths.size,
                    isAllSelected = isAllSelected,
                    onSelectAll = viewModel::selectAll,
                    viewMode = settings.viewMode,
                    onViewModeChange = viewModel::updateViewMode,
                    showSortBar = showSortBar,
                    onToggleSortBar = { showSortBar = !showSortBar },
                    onNavigateToSettings = onNavigateToSettings
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopBar(
    isSearchActive: Boolean,
    onSearchActiveChange: (Boolean) -> Unit,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    isSelectionMode: Boolean,
    selectedPathsCount: Int,
    onSelectAll: () -> Unit,
    isAllSelected: Boolean,
    viewMode: ViewMode,
    onViewModeChange: (ViewMode) -> Unit,
    showSortBar: Boolean,
    onToggleSortBar: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    TopAppBar(
        title = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                AnimatedContent(
                    targetState = when {
                        isSearchActive -> TopBarMode.SEARCH
                        isSelectionMode -> TopBarMode.SELECTION
                        else -> TopBarMode.STANDARD
                    },
                    transitionSpec = {
                        if (targetState == TopBarMode.SEARCH) {
                            (fadeIn(tween(220)) + expandHorizontally(tween(220), Alignment.Start)) togetherWith
                                (fadeOut(tween(180)) + shrinkHorizontally(tween(180), Alignment.Start))
                        } else {
                            (fadeIn(tween(220)) + scaleIn(tween(220), 0.92f)) togetherWith
                                (fadeOut(tween(180)) + scaleOut(tween(180), 0.92f))
                        }
                    },
                    label = "topbar_title"
                ) { mode ->
                    when (mode) {
                        TopBarMode.SEARCH -> SearchTextField(searchQuery, onSearchQueryChange, { onSearchQueryChange("") }, focusRequester)
                        TopBarMode.SELECTION -> Text(
                            pluralStringResource(R.plurals.topbar_selected_count, selectedPathsCount, selectedPathsCount),
                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        TopBarMode.STANDARD -> Text(
                            stringResource(R.string.app_title), style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        actions = {
            AnimatedContent(
                targetState = isSearchActive,
                transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = 0.85f)) togetherWith (fadeOut(tween(180)) + scaleOut(targetScale = 0.85f)) },
                label = "topbar_actions_search"
            ) { searching ->
                if (searching) {
                    ChunkyIconButton(Icons.Rounded.Close, { onSearchQueryChange(""); onSearchActiveChange(false) }, contentDescription = stringResource(R.string.topbar_clear_search))
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ChunkyIconButton(Icons.Rounded.Search, { onSearchActiveChange(true) }, contentDescription = stringResource(R.string.topbar_search), shape = osIconButtonShape(CircleShape))
                        ChunkyIconButton(
                            icon = when (viewMode) {
                                ViewMode.LIST -> Icons.AutoMirrored.Rounded.ViewList
                                ViewMode.GRID -> Icons.Rounded.GridView
                                ViewMode.EXPRESSIVE_CARDS -> Icons.Rounded.Dashboard
                            },
                            onClick = { onViewModeChange(ViewMode.entries[(viewMode.ordinal + 1) % ViewMode.entries.size]) },
                            contentDescription = stringResource(R.string.topbar_switch_view),
                            shape = osIconButtonShape(ExpressiveRoundedShape)
                        )
                        ChunkyIconButton(
                            icon = Icons.AutoMirrored.Rounded.Sort,
                            onClick = onToggleSortBar,
                            contentDescription = stringResource(R.string.topbar_sort),
                            shape = osIconButtonShape(ExpressiveAsymmetricShape),
                            backgroundColor = if (showSortBar) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant,
                            tint = if (showSortBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        AnimatedContent(
                            targetState = isSelectionMode,
                            transitionSpec = { (fadeIn(tween(220)) + scaleIn(initialScale = 0.85f)) togetherWith (fadeOut(tween(180)) + scaleOut(targetScale = 0.85f)) },
                            label = "topbar_actions_dynamic"
                        ) { selecting ->
                            if (selecting) {
                                ChunkyIconButton(
                                    icon = if (isAllSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                                    onClick = onSelectAll,
                                    shape = osIconButtonShape(PillShape),
                                    contentDescription = stringResource(if (isAllSelected) R.string.topbar_deselect_all else R.string.topbar_select_all)
                                )
                            } else {
                                ChunkyIconButton(Icons.Rounded.Settings, onNavigateToSettings, contentDescription = stringResource(R.string.topbar_settings))
                            }
                        }
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
    )
}

@Composable
private fun SearchTextField(query: String, onQueryChange: (String) -> Unit, onClear: () -> Unit, focusRequester: FocusRequester) {
    LaunchedEffect(focusRequester) { runCatching { focusRequester.requestFocus() } }
    Surface(
        shape = ExpressiveRoundedShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth().height(44.dp).padding(end = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) Text(stringResource(R.string.topbar_search_hint), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.topbar_clear_search), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
internal fun HomeBottomActionStrip(
    clipboardFlow: StateFlow<ClipboardState?>,
    isSelectionMode: Boolean,
    selectedCount: Int,
    onClearSelected: () -> Unit,
    onPaste: (() -> Unit)?,
    onClearClipboard: () -> Unit,
    onCopySelected: () -> Unit,
    onCutSelected: () -> Unit,
    onCompressSelected: () -> Unit,
    onShareSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard by clipboardFlow.collectAsStateWithLifecycle()
    Box(modifier) {
        AnimatedVisibility(
            visible = clipboard != null && !isSelectionMode && onPaste != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
        ) {
            clipboard?.let { clip ->
                Surface(shape = ChunkyTileShape, color = MaterialTheme.colorScheme.primaryContainer, tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (clip.action == ClipboardAction.COPY) Icons.Rounded.ContentCopy else Icons.Rounded.ContentCut, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    stringResource(if (clip.action == ClipboardAction.COPY) R.string.clipboard_copy_action else R.string.clipboard_move_action) + " " +
                                        pluralStringResource(R.plurals.clipboard_items_suffix, clip.items.size, clip.items.size),
                                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(stringResource(R.string.clipboard_paste_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ChunkyIconButton(Icons.Rounded.ContentPaste, { onPaste?.invoke() }, size = 40.dp, shape = PillShape, backgroundColor = MaterialTheme.colorScheme.primary, tint = MaterialTheme.colorScheme.onPrimary, contentDescription = stringResource(R.string.clipboard_paste))
                            ChunkyIconButton(Icons.Rounded.Close, onClearClipboard, size = 40.dp, shape = PillShape, backgroundColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.1f), tint = MaterialTheme.colorScheme.onPrimaryContainer, contentDescription = stringResource(R.string.clipboard_clear))
                        }
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = isSelectionMode && selectedCount > 0,
            enter = slideInVertically { it } + fadeIn(tween(250)),
            exit = slideOutVertically { it } + fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
        ) {
            Surface(shape = ChunkyTileShape, color = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 8.dp, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    val accent = MaterialTheme.colorScheme.primary
                    val accentBg = accent.copy(alpha = 0.2f)
                    ChunkyIconButton(Icons.Rounded.ContentCopy, onCopySelected, size = 44.dp, shape = osIconButtonShape(CircleShape), backgroundColor = accentBg, tint = accent, contentDescription = stringResource(R.string.strip_copy))
                    ChunkyIconButton(Icons.Rounded.ContentCut, onCutSelected, size = 44.dp, shape = osIconButtonShape(ExpressiveRoundedShape), backgroundColor = accentBg, tint = accent, contentDescription = stringResource(R.string.strip_move))
                    ChunkyIconButton(Icons.Rounded.Archive, onCompressSelected, size = 44.dp, shape = osIconButtonShape(ExpressiveAsymmetricShape), backgroundColor = accentBg, tint = accent, contentDescription = stringResource(R.string.strip_compress))
                    ChunkyIconButton(Icons.Rounded.Share, onShareSelected, size = 44.dp, shape = osIconButtonShape(PillShape), backgroundColor = accentBg, tint = accent, contentDescription = stringResource(R.string.strip_share))
                    ChunkyIconButton(Icons.Rounded.Delete, onDeleteSelected, size = 44.dp, backgroundColor = MaterialTheme.colorScheme.error.copy(alpha = 0.15f), tint = MaterialTheme.colorScheme.error, contentDescription = stringResource(R.string.strip_delete))
                    ChunkyIconButton(Icons.Rounded.Close, onClearSelected, size = 44.dp, shape = osIconButtonShape(ExpressiveLeafShape), backgroundColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), contentDescription = stringResource(R.string.strip_clear_selection))
                }
            }
        }
    }
}

@Composable
private fun PermissionGate(viewModel: FileViewModel, onGrant: () -> Unit) {
    val hasPermission by viewModel.hasStoragePermission.collectAsStateWithLifecycle()
    var dismissed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(hasPermission) { if (hasPermission) dismissed = false }
    if (!hasPermission && !dismissed) {
        ChunkyDialogShell(
            onDismiss = { dismissed = true },
            icon = Icons.Rounded.FolderZip,
            iconBackgroundColor = MaterialTheme.colorScheme.error,
            iconTint = MaterialTheme.colorScheme.onError,
            iconShape = ChunkyIconShape,
            title = stringResource(R.string.perm_all_files_access_title),
            confirmText = stringResource(R.string.action_grant),
            cancelText = stringResource(R.string.action_not_now),
            onConfirm = onGrant,
            confirmBackgroundColor = MaterialTheme.colorScheme.error,
            confirmContentColor = MaterialTheme.colorScheme.onError,
            confirmWeight = 1f
        ) {
            Text(stringResource(R.string.perm_all_files_access_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HomeFab(
    hazeState: HazeState,
    showFabMenu: Boolean,
    onFabClick: () -> Unit,
    onNewFolder: () -> Unit,
    onNewFile: () -> Unit
) {
    val view = LocalView.current
    val buttonWidth = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.width * 0.65f).toDp().coerceAtMost(280.dp) }
    val fabScale by animateFloatAsState(if (showFabMenu) 0.92f else 1f, spring(0.45f, 380f), label = "fab_scale")
    val fabRotation by animateFloatAsState(if (showFabMenu) 45f else 0f, spring(0.5f, 380f), label = "fab_rot")

    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AnimatedVisibility(
            visible = showFabMenu,
            enter = fadeIn(tween(160)) + slideInVertically(spring(0.6f, 380f)) { it / 3 },
            exit = fadeOut(tween(120)) + slideOutVertically(tween(160)) { it / 6 }
        ) {
            Surface(shape = FabMenuShape, color = Color.Transparent, modifier = Modifier.frostedGlass(hazeState, frostedGlassTint(), blur = 12.dp, shape = FabMenuShape)) {
                Column(Modifier.padding(10.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChunkyButton(stringResource(R.string.fab_new_folder), onNewFolder, Modifier.width(buttonWidth), Icons.Rounded.CreateNewFolder, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, height = 56.dp)
                    ChunkyButton(stringResource(R.string.fab_new_file), onNewFile, Modifier.width(buttonWidth), Icons.AutoMirrored.Rounded.NoteAdd, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer, height = 56.dp)
                }
            }
        }
        // Cast the hardware drop shadow from a convex CircleShape rather than the concave cookie Path
        // so Skia takes its fast analytical oval shadow path instead of CPU-bound computeConcaveShadow.
        Box(
            modifier = Modifier
                .size(80.dp)
                .graphicsLayer { scaleX = fabScale; scaleY = fabScale }
                .shadow(elevation = 6.dp, shape = CircleShape, clip = false)
        ) {
            FloatingActionButton(
                onClick = { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onFabClick() },
                shape = osIconButtonShape(),
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                elevation = FloatingActionButtonDefaults.elevation(
                    defaultElevation = 0.dp,
                    pressedElevation = 0.dp,
                    focusedElevation = 0.dp,
                    hoveredElevation = 0.dp
                ),
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = stringResource(if (showFabMenu) R.string.fab_close_actions else R.string.fab_add_actions),
                    modifier = Modifier.size(32.dp).graphicsLayer { rotationZ = fabRotation }
                )
            }
        }
    }
}
