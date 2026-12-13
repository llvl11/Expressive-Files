package com.baiel.expressivefiles

import android.Manifest
import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.baiel.expressivefiles.data.SettingsRepository
import com.baiel.expressivefiles.model.FileType
import com.baiel.expressivefiles.ui.components.*
import com.baiel.expressivefiles.ui.screens.*
import com.baiel.expressivefiles.ui.theme.ChunkyTileShape
import com.baiel.expressivefiles.ui.theme.ExpressiveFilesTheme
import com.baiel.expressivefiles.util.createSharedImageLoader
import com.baiel.expressivefiles.viewmodel.FileViewModel
import com.baiel.expressivefiles.viewmodel.localizedProgressOperation
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

class FilesApplication : Application(), ImageLoaderFactory {
    @Volatile private var cachedLoader: ImageLoader? = null

    override fun newImageLoader(): ImageLoader = createSharedImageLoader(this).also { cachedLoader = it }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            cachedLoader?.memoryCache?.clear()
        }
    }
}

class ArchiveActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_CANCEL_ARCHIVE) FileViewModel.cancelActiveArchive()
    }
    companion object {
        const val ACTION_CANCEL_ARCHIVE = "com.baiel.expressivefiles.action.CANCEL_ARCHIVE"
        const val EXTRA_SHOW_ARCHIVE_DIALOG = "com.baiel.expressivefiles.extra.SHOW_ARCHIVE_DIALOG"
    }
}

object Routes {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val STORAGE_ANALYSIS = "storage_analysis"
    const val STORAGE_CATEGORY_FILES = "storage_category_files/{category}"
    fun storageCategoryFiles(category: FileType) = "storage_category_files/${category.name}"
}

class MainActivity : ComponentActivity() {
    private val fileViewModel: FileViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        val locale = Locale.forLanguageTag(SettingsRepository(newBase).loadLanguageTag())
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration).apply { setLocale(locale); setLocales(LocaleList(locale)) }
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShowArchiveIntent(intent)
        setContent {
            val initialTheme = remember {
                val s = fileViewModel.settings.value
                Triple(s.themeMode, s.colorPalette, s.pitchBlack)
            }
            val themeState by remember(fileViewModel) {
                fileViewModel.settings
                    .map { Triple(it.themeMode, it.colorPalette, it.pitchBlack) }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = initialTheme)
            ExpressiveFilesTheme(themeState.first, themeState.second, themeState.third) { AppNavigation(fileViewModel) }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); handleShowArchiveIntent(intent) }
    override fun onResume() { super.onResume(); fileViewModel.refreshPermission() }

    private fun handleShowArchiveIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(ArchiveActionReceiver.EXTRA_SHOW_ARCHIVE_DIALOG, false) == true) fileViewModel.showArchiveDialogPopup()
    }
}

@Composable
fun AppNavigation(viewModel: FileViewModel) {
    val navController = rememberNavController()
    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            enterTransition = { slideInHorizontally(tween(300)) { it } },
            exitTransition = { slideOutHorizontally(tween(300)) { -it } },
            popEnterTransition = { slideInHorizontally(tween(300)) { -it } },
            popExitTransition = { slideOutHorizontally(tween(300)) { it } }
        ) {
            composable(Routes.HOME) {
                HomeScreen(viewModel, { navController.navigate(Routes.SETTINGS) }, { navController.navigate(Routes.STORAGE_ANALYSIS) })
            }
            composable(Routes.SETTINGS) {
                BackHandler { navController.popBackStack() }
                SettingsScreen(viewModel) { navController.popBackStack() }
            }
            composable(Routes.STORAGE_ANALYSIS) {
                BackHandler { navController.popBackStack() }
                StorageAnalysisScreen(viewModel, { navController.popBackStack() }) { navController.navigate(Routes.storageCategoryFiles(it)) }
            }
            composable(Routes.STORAGE_CATEGORY_FILES, listOf(navArgument("category") { type = NavType.StringType })) { entry ->
                val pop = { viewModel.clearSelection(); navController.popBackStack(); Unit }
                BackHandler(onBack = pop)
                val category = entry.arguments?.getString("category")?.let { runCatching { FileType.valueOf(it) }.getOrNull() }
                if (category == null) LaunchedEffect(Unit) { navController.popBackStack() }
                else StorageCategoryFilesScreen(viewModel, category, pop)
            }
        }
        GlobalFileDialogs(viewModel)
        ArchiveOperationDialog(viewModel)
    }
}

@Composable
private fun ArchiveOperationDialog(viewModel: FileViewModel) {
    if (!viewModel.showArchiveDialog.collectAsStateWithLifecycle().value) return
    val current = viewModel.archiveProgress.collectAsStateWithLifecycle().value ?: return
    val context = LocalContext.current
    var cancelHandled by remember(current.targetFile) { mutableStateOf(false) }
    val notifOffText = stringResource(R.string.progress_notifications_off)
    var wantsNotifPerm by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        viewModel.hideArchiveDialog()
        if (!granted) Toast.makeText(context, notifOffText, Toast.LENGTH_LONG).show()
    }
    LaunchedEffect(wantsNotifPerm) { if (wantsNotifPerm) { permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS); wantsNotifPerm = false } }

    Dialog(onDismissRequest = viewModel::hideArchiveDialog) {
        Surface(shape = ChunkyTileShape, color = MaterialTheme.colorScheme.surface, tonalElevation = 8.dp, shadowElevation = 16.dp, modifier = Modifier.fillMaxWidth(0.9f)) {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(strokeWidth = 3.dp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(localizedProgressOperation(context, current.operation), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val detail = current.currentFileName.ifBlank { stringResource(R.string.progress_working) }
                        Text(if (current.totalFiles > 0) "${current.filesProcessed}/${current.totalFiles} • $detail" else detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(12.dp))
                SquigglyProgressIndicator(progress = if (!current.isIndeterminate && (current.totalFiles > 0 || current.totalBytes > 0)) current.progressFloat else null)
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChunkyButton(
                        stringResource(R.string.progress_hide),
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) viewModel.hideArchiveDialog()
                            else wantsNotifPerm = true
                        },
                        Modifier.weight(1f), backgroundColor = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    ChunkyButton(
                        stringResource(R.string.progress_cancel),
                        onClick = { if (!cancelHandled) { cancelHandled = true; viewModel.cancelArchive() } },
                        Modifier.weight(1f), backgroundColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun GlobalFileDialogs(viewModel: FileViewModel) {
    val showCreateArchive by viewModel.showCreateArchiveDialog.collectAsStateWithLifecycle()
    val showNewItem by viewModel.showNewItemDialog.collectAsStateWithLifecycle()
    val renameTarget by viewModel.renameTargetItem.collectAsStateWithLifecycle()
    val inspectItem by viewModel.activeArchiveInspectItem.collectAsStateWithLifecycle()
    val sheetItem by viewModel.activeActionSheetItem.collectAsStateWithLifecycle()

    if (showCreateArchive) {
        val explicit by viewModel.explicitArchiveItems.collectAsStateWithLifecycle()
        val files by viewModel.files.collectAsStateWithLifecycle()
        val categoryFiles by viewModel.categoryFiles.collectAsStateWithLifecycle()
        val selectedPaths by viewModel.selectedPaths.collectAsStateWithLifecycle()
        val settings by viewModel.settings.collectAsStateWithLifecycle()
        val selectedFiles = remember(explicit, files, categoryFiles, selectedPaths) {
            explicit.ifEmpty { (files + categoryFiles).filter { it.path in selectedPaths }.distinctBy { it.path } }
        }
        CreateArchiveDialog(viewModel, selectedFiles, settings.defaultArchiveType, viewModel::dismissCreateArchive, viewModel::createArchive)
    }
    showNewItem?.let { type ->
        NewItemDialog(viewModel, type, viewModel::dismissNewItem) { name ->
            when (type) {
                DialogActionType.DELETE_CONFIRM -> viewModel.confirmDelete()
                DialogActionType.NEW_FOLDER -> viewModel.createFolder(name)
                DialogActionType.NEW_FILE -> viewModel.createNewFile(name)
            }
        }
    }
    renameTarget?.let { target -> RenameDialog(viewModel, target, viewModel::closeRename) { viewModel.renameFile(target, it) } }
    inspectItem?.let { ArchiveViewerSheet(it, viewModel::closeArchiveInspector, viewModel::extractArchive) }
    sheetItem?.let { item ->
        FileActionSheet(
            item, viewModel::closeActionSheet, viewModel::openFile, viewModel::openFileWithExternalApp,
            viewModel::copyFile, viewModel::cutFile, viewModel::startRename, viewModel::deleteSingleFile,
            viewModel::shareFile, viewModel::requestCreateArchiveFor, viewModel::extractArchive, viewModel::showArchiveInspector
        )
    }
}
