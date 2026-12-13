package com.baiel.expressivefiles.viewmodel

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.baiel.expressivefiles.ArchiveActionReceiver
import com.baiel.expressivefiles.MainActivity
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.archive.ArchiveEngine
import com.baiel.expressivefiles.data.*
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.components.DialogActionType
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import kotlin.time.Duration.Companion.milliseconds

enum class NameError { EMPTY, INVALID, EXISTS, FAILED }

private val PROGRESS_OP_RES = mapOf(
    "extracting zip" to R.string.op_extracting_zip,
    "extracting 7z" to R.string.op_extracting_7z,
    "extracting tar" to R.string.op_extracting_tar,
    "extracting rar" to R.string.op_extracting_rar,
    "extracting archive" to R.string.op_extracting_archive,
    "extraction complete" to R.string.op_extraction_complete,
    "compression complete" to R.string.op_compression_complete,
    "extraction failed" to R.string.op_extraction_failed,
    "compression failed" to R.string.op_compression_failed
)

internal fun localizedProgressOperation(context: Context, raw: String): String {
    val lower = raw.lowercase()
    PROGRESS_OP_RES[lower]?.let { return context.getString(it) }
    if (lower.startsWith("creating ")) return context.getString(R.string.op_creating, raw.substring(9).uppercase())
    return raw
}

internal fun localizedArchiveError(context: Context, raw: String): String = when {
    raw.startsWith(ArchiveEngine.MISSING_PART_PREFIX) ->
        context.getString(R.string.archive_error_missing_part, raw.removePrefix(ArchiveEngine.MISSING_PART_PREFIX))
    raw.startsWith(ArchiveEngine.UNSUPPORTED_ENTRY_PREFIX) -> context.getString(R.string.archive_error_encrypted)
    raw == "Unknown error while extracting" || raw == "Unknown compression error" -> context.getString(R.string.archive_error_unknown)
    else -> raw
}

class FileViewModel(application: Application) : AndroidViewModel(application) {

    companion object ArchiveSession {
        const val NOTIF_ID = 4242
        const val CHANNEL_ID = "archive_operations"
        @Volatile private var activeArchiveJob: Job? = null
        fun cancelActiveArchive() { activeArchiveJob?.cancel(); activeArchiveJob = null }
    }

    private val repository = FileManagerRepository(application)
    private val settingsRepository = SettingsRepository(application)
    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepository.settings.value)

    val rootDirectory: File = Environment.getExternalStorageDirectory()
    private val _currentDirectory = MutableStateFlow(rootDirectory)
    val currentDirectory: StateFlow<File> = _currentDirectory.asStateFlow()
    private val directoryBackstack = mutableListOf<File>()
    val hasBackStack: Boolean get() = directoryBackstack.isNotEmpty()

    private val _files = MutableStateFlow<List<FileItem>>(emptyList()); val files = _files.asStateFlow()
    private val _isLoading = MutableStateFlow(false); val isLoading = _isLoading.asStateFlow()
    private val _searchQuery = MutableStateFlow(""); val searchQuery = _searchQuery.asStateFlow()
    private val _selectedCategory = MutableStateFlow<FileType?>(null); val selectedCategory = _selectedCategory.asStateFlow()
    private val _categorySorts = MutableStateFlow<Map<String, Pair<SortMode, SortOrder>>>(emptyMap()); val categorySorts = _categorySorts.asStateFlow()
    private val _selectedPaths = MutableStateFlow<Set<String>>(emptySet()); val selectedPaths = _selectedPaths.asStateFlow()
    val isSelectionMode: Boolean get() = _selectedPaths.value.isNotEmpty()
    private val _clipboard = MutableStateFlow<ClipboardState?>(null); val clipboard = _clipboard.asStateFlow()
    private val _storageStats = MutableStateFlow(StorageStats()); val storageStats = _storageStats.asStateFlow()
    private val _categoryFiles = MutableStateFlow<List<FileItem>>(emptyList()); val categoryFiles = _categoryFiles.asStateFlow()
    private val _filesDirectory = MutableStateFlow<File?>(null); val filesDirectory = _filesDirectory.asStateFlow()
    private val _unreadableFolder = MutableStateFlow(false); val unreadableFolder = _unreadableFolder.asStateFlow()
    private val _isCategoryLoading = MutableStateFlow(false); val isCategoryLoading = _isCategoryLoading.asStateFlow()
    private val _showCreateArchiveDialog = MutableStateFlow(false); val showCreateArchiveDialog = _showCreateArchiveDialog.asStateFlow()
    private val _explicitArchiveItems = MutableStateFlow<List<FileItem>>(emptyList()); val explicitArchiveItems = _explicitArchiveItems.asStateFlow()
    private val _showNewItemDialog = MutableStateFlow<DialogActionType?>(null); val showNewItemDialog = _showNewItemDialog.asStateFlow()
    private val _activeActionSheetItem = MutableStateFlow<FileItem?>(null); val activeActionSheetItem = _activeActionSheetItem.asStateFlow()
    private val _activeArchiveInspectItem = MutableStateFlow<FileItem?>(null); val activeArchiveInspectItem = _activeArchiveInspectItem.asStateFlow()
    private val _renameTargetItem = MutableStateFlow<FileItem?>(null); val renameTargetItem = _renameTargetItem.asStateFlow()
    private val _renameSiblingNames = MutableStateFlow<Set<String>>(emptySet()); val renameSiblingNames = _renameSiblingNames.asStateFlow()
    private val _pendingDeleteItems = MutableStateFlow<List<FileItem>>(emptyList()); val pendingDeleteItems = _pendingDeleteItems.asStateFlow()
    private val _nameError = MutableStateFlow<NameError?>(null); val nameError = _nameError.asStateFlow()
    private val _archiveProgress = MutableStateFlow<ArchiveProgress?>(null); val archiveProgress = _archiveProgress.asStateFlow()
    private val _showArchiveDialog = MutableStateFlow(false); val showArchiveDialog = _showArchiveDialog.asStateFlow()
    private val _hasStoragePermission = MutableStateFlow(checkStoragePermission()); val hasStoragePermission = _hasStoragePermission.asStateFlow()

    private var activeCategoryDrill: FileType? = null
    private var directoryLoadJob: Job? = null
    private var categoryLoadJob: Job? = null
    private var storageStatsJob: Job? = null
    private var videoMetaJob: Job? = null
    private var categoryVideoMetaJob: Job? = null
    private var renameSiblingsJob: Job? = null
    private var archiveJob: Job? = null

    init {
        _categorySorts.value = settingsRepository.getCategorySorts()
        loadCurrentDirectory()
        loadStorageStats()
    }

    private fun toast(msg: String) {
        val show = { Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show() }
        if (Looper.myLooper() == Looper.getMainLooper()) show() else Handler(Looper.getMainLooper()).post(show)
    }

    fun categorySortFor(category: FileType?): Pair<SortMode, SortOrder> =
        category?.let { _categorySorts.value[it.name] } ?: (settings.value.sortMode to settings.value.sortOrder)

    fun setCategorySort(category: FileType, mode: SortMode, order: SortOrder) {
        val next = _categorySorts.value + (category.name to (mode to order))
        _categorySorts.value = next
        settingsRepository.saveCategorySorts(next)
        if (_selectedCategory.value == category) loadCurrentDirectory()
        if (activeCategoryDrill == category) loadCategoryFiles(category)
    }

    fun markCategoryDrillActive(category: FileType?) { activeCategoryDrill = category }
    fun checkStoragePermission(): Boolean = runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
    fun refreshPermission() { _hasStoragePermission.value = checkStoragePermission(); refreshCurrentDirectory() }
    fun refreshCurrentDirectory() { repository.invalidateDirectoryCache(); loadCurrentDirectory(); loadStorageStats(false) }

    private fun switchDirectory(dir: File) {
        _currentDirectory.value = dir
        clearSelection()
        _selectedCategory.value = null
        _searchQuery.value = ""
        loadCurrentDirectory()
    }

    fun navigateToDirectory(directory: File) {
        val target = runCatching {
            val norm = directory.toPath().normalize().toFile()
            if (norm.path == directory.path) directory else norm
        }.getOrElse { directory }
        if (!target.exists() || !target.isDirectory || target.absolutePath == _currentDirectory.value.absolutePath) return
        val chain = buildList {
            var c: File? = target
            while (c != null) { add(c); if (c.absolutePath == rootDirectory.absolutePath) break; c = c.parentFile }
        }
        directoryBackstack.clear()
        for (i in chain.lastIndex downTo 1) directoryBackstack += chain[i]
        switchDirectory(target)
    }

    fun navigateBack(): Boolean {
        if (isSelectionMode) { clearSelection(); return true }
        if (_searchQuery.value.isNotEmpty()) { _searchQuery.value = ""; loadCurrentDirectory(); return true }
        if (_selectedCategory.value != null) { _selectedCategory.value = null; loadCurrentDirectory(); return true }
        directoryBackstack.removeLastOrNull()?.let { switchDirectory(it); return true }
        val parent = _currentDirectory.value.parentFile ?: return false
        if (!parent.canRead() || _currentDirectory.value.absolutePath == rootDirectory.absolutePath) return false
        switchDirectory(parent)
        return true
    }

    fun loadCurrentDirectory() {
        directoryLoadJob?.cancel()
        directoryLoadJob = viewModelScope.launch {
            val s = settings.value; val category = _selectedCategory.value; val query = _searchQuery.value
            val dir = _currentDirectory.value; val myJob = coroutineContext[Job]
            fun markUnreadable() {
                if (directoryLoadJob === myJob && _filesDirectory.value?.absolutePath != dir.absolutePath) {
                    _files.value = emptyList(); _filesDirectory.value = dir; _unreadableFolder.value = true
                }
            }
            if (query.isNotBlank()) delay(200.milliseconds)
            _isLoading.value = true
            try {
                suspend fun probe() = withContext(Dispatchers.IO) { dir.exists() && dir.canRead() }
                var ready = probe(); var retries = 0
                while (!ready && retries < 3 && checkStoragePermission()) { retries++; delay(250.milliseconds); ready = probe() }
                if (!ready) { markUnreadable(); return@launch }
                val loaded = when {
                    query.isNotBlank() -> repository.searchFiles(dir, query, true, s.showHiddenFiles, s.sortMode, s.sortOrder)
                    category != null -> categorySortFor(category).let { (m, o) -> repository.getFilesByCategory(category, dir, s.showHiddenFiles, m, o) }
                    else -> repository.listFiles(dir, s.showHiddenFiles, s.sortMode, s.sortOrder)
                }
                if (directoryLoadJob !== myJob || dir.absolutePath != _currentDirectory.value.absolutePath) return@launch
                _files.value = loaded; _filesDirectory.value = dir; _unreadableFolder.value = false
                pruneSelection()
                startVideoDurationEnrichment(_files, loaded)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { markUnreadable() }
            finally { if (directoryLoadJob === myJob) _isLoading.value = false }
        }
    }

    private fun startVideoDurationEnrichment(target: MutableStateFlow<List<FileItem>>, items: List<FileItem>) {
        val isCat = target === _categoryFiles
        (if (isCat) categoryVideoMetaJob else videoMetaJob)?.cancel()
        if (isCat) categoryVideoMetaJob = null else videoMetaJob = null
        val pending = items.filter { !it.isDirectory && it.fileType == FileType.VIDEO && it.duration == null }
        if (pending.isEmpty()) return
        val job = viewModelScope.launch {
            val batch = HashMap<String, Long>(8)
            fun flush() {
                if (batch.isEmpty()) return
                val cur = target.value
                var changed = false
                val updated = cur.map { item ->
                    val dur = if (item.duration == null) batch[item.path] else null
                    if (dur != null) { changed = true; item.copy(duration = dur) } else item
                }
                if (changed) target.value = updated
                batch.clear()
            }
            for (v in pending) {
                ensureActive()
                val dur = repository.resolveVideoDuration(v.file, v.lastModified ?: 0L) ?: continue
                batch[v.path] = dur
                if (batch.size >= 8) flush()
            }
            flush()
        }
        if (isCat) categoryVideoMetaJob = job else videoMetaJob = job
    }

    fun setSearchQuery(query: String) { if (query != _searchQuery.value) { clearSelection(); _searchQuery.value = query; loadCurrentDirectory() } }
    fun setCategoryFilter(category: FileType?) { if (category != _selectedCategory.value) { clearSelection(); _selectedCategory.value = category; loadCurrentDirectory() } }

    fun loadStorageStats(deepScan: Boolean = false) {
        if (!deepScan && storageStatsJob?.isActive == true) return
        if (deepScan) storageStatsJob?.cancel()
        storageStatsJob = viewModelScope.launch {
            try {
                _storageStats.value = if (deepScan) repository.getStorageStats() else {
                    val cap = repository.getStorageCapacity()
                    _storageStats.value.copy(totalBytes = cap.totalBytes, freeBytes = cap.freeBytes, usedBytes = cap.usedBytes)
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        }
    }

    fun loadCategoryFiles(category: FileType) {
        activeCategoryDrill = category
        categoryLoadJob?.cancel()
        categoryLoadJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            _isCategoryLoading.value = true
            try {
                val (m, o) = categorySortFor(category)
                val loaded = repository.getFilesByCategory(category, rootDirectory, settings.value.showHiddenFiles, m, o)
                if (categoryLoadJob !== myJob) return@launch
                _categoryFiles.value = loaded
                pruneSelection()
                startVideoDurationEnrichment(_categoryFiles, loaded)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {}
            finally { if (categoryLoadJob === myJob) _isCategoryLoading.value = false }
        }
    }

    fun toggleSelection(item: FileItem) {
        val next = _selectedPaths.value.toMutableSet()
        if (!next.add(item.path)) next.remove(item.path)
        _selectedPaths.value = if (next.isEmpty()) emptySet() else next
    }

    fun selectAll() {
        val all = _files.value.mapTo(mutableSetOf()) { it.path }
        _selectedPaths.value = if (all.isNotEmpty() && _selectedPaths.value.containsAll(all)) emptySet() else all
    }

    val isAllSelected: StateFlow<Boolean> = combine(_files, _selectedPaths) { files, selected ->
        files.isNotEmpty() && selected.size >= files.size && files.all { it.path in selected }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun clearSelection() { _selectedPaths.value = emptySet() }

    private fun resolveSelection(): List<FileItem> =
        _selectedPaths.value.takeIf { it.isNotEmpty() }?.let { paths ->
            (_files.value + _categoryFiles.value).filter { it.path in paths }.distinctBy { it.path }
        }.orEmpty()

    private fun pruneSelection() {
        val paths = _selectedPaths.value.takeIf { it.isNotEmpty() } ?: return
        val present = (_files.value + _categoryFiles.value).mapTo(HashSet()) { it.path }
        _selectedPaths.value = paths.filterTo(mutableSetOf()) { it in present }
    }

    fun copyFile(item: FileItem) { _clipboard.value = ClipboardState(listOf(item), ClipboardAction.COPY) }
    fun cutFile(item: FileItem) { _clipboard.value = ClipboardState(listOf(item), ClipboardAction.CUT) }
    fun copySelected() = resolveSelection().takeIf { it.isNotEmpty() }?.let { _clipboard.value = ClipboardState(it, ClipboardAction.COPY); clearSelection() }
    fun cutSelected() = resolveSelection().takeIf { it.isNotEmpty() }?.let { _clipboard.value = ClipboardState(it, ClipboardAction.CUT); clearSelection() }
    fun clearClipboard() { _clipboard.value = null }

    fun pasteToCurrentDirectory() {
        val state = _clipboard.value ?: return
        val targetDir = _currentDirectory.value
        _clipboard.value = null
        val app = getApplication<Application>()
        val count = state.items.size
        viewModelScope.launch {
            val files = state.items.map { it.file }
            val ok = if (state.action == ClipboardAction.COPY) repository.copyFiles(files, targetDir) else repository.moveFiles(files, targetDir)
            if (ok) toast(app.resources.getQuantityString(R.plurals.toast_pasted_n, count, count))
            else { if (_clipboard.value == null) _clipboard.value = state; toast(app.getString(R.string.toast_paste_failed)) }
            reloadSurfaces()
        }
    }

    private fun runNameMutation(rawName: String, op: suspend () -> Result<File>, onSuccessClose: () -> Unit) {
        if (rawName.isBlank()) { _nameError.value = NameError.EMPTY; return }
        viewModelScope.launch {
            op().onSuccess { _nameError.value = null; onSuccessClose(); reloadSurfaces() }.onFailure { err ->
                _nameError.value = when (err) {
                    is InvalidNameException -> NameError.INVALID
                    is NameConflictException -> NameError.EXISTS
                    else -> NameError.FAILED
                }
            }
        }
    }

    fun createFolder(name: String) = runNameMutation(name, { repository.createDirectory(_currentDirectory.value, name) }) { _showNewItemDialog.value = null }
    fun createNewFile(name: String) = runNameMutation(name, { repository.createNewFile(_currentDirectory.value, name) }) { _showNewItemDialog.value = null }
    fun renameFile(item: FileItem, newName: String) = runNameMutation(newName, { repository.rename(item.file, newName) }) { _renameTargetItem.value = null }
    fun clearNameError() { _nameError.value = null }

    fun deleteSelectedFiles() = resolveSelection().takeIf { it.isNotEmpty() }?.let(::deleteConfirmed)
    fun deleteSingleFile(item: FileItem) = deleteConfirmed(listOf(item))
    private fun deleteConfirmed(items: List<FileItem>) { _pendingDeleteItems.value = items; _showNewItemDialog.value = DialogActionType.DELETE_CONFIRM }

    fun confirmDelete() {
        val items = _pendingDeleteItems.value.takeIf { it.isNotEmpty() } ?: return
        _pendingDeleteItems.value = emptyList(); _showNewItemDialog.value = null
        viewModelScope.launch {
            val ok = repository.deleteFiles(items.map { it.file })
            _selectedPaths.value -= items.mapTo(HashSet()) { it.path }
            if (!ok) toast(getApplication<Application>().getString(R.string.toast_delete_failed))
            reloadSurfaces()
        }
    }

    private fun isSupportedArchive(item: FileItem) = item.fileType == FileType.ARCHIVE && item.archiveType != null && item.archiveType != ArchiveType.OTHER

    fun openFile(item: FileItem) = when {
        item.isDirectory -> navigateToDirectory(item.file)
        isSupportedArchive(item) -> _activeArchiveInspectItem.value = item
        else -> repository.openFile(item.file)
    }

    fun shareFile(item: FileItem) = repository.shareFiles(listOf(item.file))
    fun openFileWithExternalApp(item: FileItem) = repository.openFileWithChooser(item.file)
    fun shareSelectedFiles() = resolveSelection().takeIf { it.isNotEmpty() }?.let { repository.shareFiles(it.map { f -> f.file }) }
    fun showActionSheet(item: FileItem) { _activeActionSheetItem.value = item }
    fun closeActionSheet() { _activeActionSheetItem.value = null }
    fun showArchiveInspector(item: FileItem) { if (isSupportedArchive(item)) _activeArchiveInspectItem.value = item else openFile(item) }
    fun closeArchiveInspector() { _activeArchiveInspectItem.value = null }

    fun startRename(item: FileItem) {
        _nameError.value = null; _renameTargetItem.value = item; _renameSiblingNames.value = emptySet()
        renameSiblingsJob?.cancel()
        renameSiblingsJob = viewModelScope.launch {
            val parent = item.file.parentFile ?: return@launch
            _renameSiblingNames.value = repository.siblingNamesIn(parent).filter { it != item.name }.mapTo(HashSet()) { it.lowercase() }
        }
    }

    fun closeRename() {
        renameSiblingsJob?.cancel(); renameSiblingsJob = null
        _nameError.value = null; _renameTargetItem.value = null; _renameSiblingNames.value = emptySet()
    }

    fun requestCreateArchive() {
        _explicitArchiveItems.value = emptyList()
        if (resolveSelection().isEmpty()) return
        _nameError.value = null; _showCreateArchiveDialog.value = true
    }

    fun requestCreateArchiveFor(item: FileItem) { _explicitArchiveItems.value = listOf(item); _nameError.value = null; _showCreateArchiveDialog.value = true }
    fun dismissCreateArchive() { _explicitArchiveItems.value = emptyList(); _nameError.value = null; _showCreateArchiveDialog.value = false }
    fun requestNewItem(type: DialogActionType) { if (type != DialogActionType.DELETE_CONFIRM) { _nameError.value = null; _showNewItemDialog.value = type } }
    fun dismissNewItem() { _nameError.value = null; _showNewItemDialog.value = null }

    private fun reloadSurfaces() {
        repository.invalidateDirectoryCache(); loadCurrentDirectory(); activeCategoryDrill?.let(::loadCategoryFiles); loadStorageStats()
    }

    private fun launchArchiveOp(
        initial: ArchiveProgress, fallbackOpRes: Int, fallbackError: String, cancelMsgRes: Int,
        run: suspend ((ArchiveProgress) -> Unit) -> Boolean, successMessage: (ArchiveProgress?) -> String
    ) {
        val app = getApplication<Application>()
        _showArchiveDialog.value = true; _archiveProgress.value = initial
        archiveJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            var last: ArchiveProgress? = null
            try {
                val ok = run { p -> last = p; _archiveProgress.value = p; if (!_showArchiveDialog.value) postArchiveNotification(p) }
                if (!ok && last?.error == null) last = ArchiveProgress(app.getString(fallbackOpRes), isComplete = true, error = fallbackError)
                reloadSurfaces()
                val finalState = last ?: ArchiveProgress(app.getString(R.string.op_done), isComplete = true)
                toast(if (finalState.error.isNullOrBlank()) successMessage(last) else "${localizedProgressOperation(app, finalState.operation)}: ${localizedArchiveError(app, finalState.error)}")
                teardownArchive(myJob)
            } catch (_: CancellationException) {
                reloadSurfaces(); toast(app.getString(cancelMsgRes)); teardownArchive(myJob)
            }
        }
        activeArchiveJob = archiveJob
    }

    fun createArchive(name: String, format: ArchiveType) {
        val app = getApplication<Application>()
        if (archiveJob?.isActive == true) { dismissCreateArchive(); toast(app.getString(R.string.toast_archive_busy)); return }
        val explicit = _explicitArchiveItems.value
        val selected = explicit.ifEmpty { resolveSelection() }
        val cleanName = stripTypedExtension(name.trim(), format.extension)
        val destDir = if (activeCategoryDrill != null) commonParentOf(selected.map { it.file }) ?: _currentDirectory.value else _currentDirectory.value
        val destFile = File(destDir, "$cleanName.${format.extension}")
        when {
            selected.isEmpty() -> { dismissCreateArchive(); return }
            cleanName.isBlank() -> { _nameError.value = NameError.EMPTY; return }
            !repository.isValidItemName(cleanName) -> { _nameError.value = NameError.INVALID; return }
            destFile.exists() -> { _nameError.value = NameError.EXISTS; return }
        }
        val sources = selected.map { it.file }
        _nameError.value = null; _showCreateArchiveDialog.value = false
        if (explicit.isNotEmpty()) _explicitArchiveItems.value = emptyList() else clearSelection()
        launchArchiveOp(
            ArchiveProgress(app.getString(R.string.op_creating, format.label), isIndeterminate = true, targetFile = destFile),
            R.string.op_compression_failed, "Unknown compression error", R.string.toast_compress_cancelled,
            run = { ArchiveEngine.createArchive(sources, destFile, format, it) },
            successMessage = { app.getString(R.string.toast_archive_created, destFile.name) }
        )
    }

    fun extractArchive(archiveItem: FileItem) {
        val app = getApplication<Application>()
        if (archiveJob?.isActive == true) { toast(app.getString(R.string.toast_archive_busy)); return }
        val parentDir = archiveItem.file.parentFile ?: _currentDirectory.value
        val stem = extractStemOf(archiveItem.name)
        val targetDir = if (settings.value.autoCreateExtractFolder) uniqueExtractTarget(File(parentDir, stem)) else parentDir
        launchArchiveOp(
            ArchiveProgress(app.getString(R.string.op_extracting_name, stem), isIndeterminate = true, targetFile = targetDir),
            R.string.op_extraction_failed, "Unknown error while extracting", R.string.toast_extract_cancelled,
            run = { ArchiveEngine.extractArchive(archiveItem.file, targetDir, it) },
            successMessage = { last ->
                val kept = last?.skippedExisting ?: 0
                if (kept > 0) app.resources.getQuantityString(R.plurals.toast_extraction_kept, kept, kept) else app.getString(R.string.toast_extraction_complete)
            }
        )
    }

    private fun commonParentOf(files: List<File>): File? {
        if (files.isEmpty()) return null
        val chains = files.map { f -> buildList { var c: File? = f.parentFile; while (c != null) { add(c.absolutePath); c = c.parentFile } } }
        return chains.first().firstOrNull { cand -> chains.all { cand in it } }?.let(::File)
    }

    fun cancelArchive() { removeArchiveNotification(); _showArchiveDialog.value = false; _archiveProgress.value = null; activeArchiveJob?.cancel(); activeArchiveJob = null; archiveJob = null }
    fun hideArchiveDialog() {
        _showArchiveDialog.value = false
        if (archiveJob?.isActive == true && _archiveProgress.value?.isComplete != true) postArchiveNotification(_archiveProgress.value)
    }
    fun showArchiveDialogPopup() { removeArchiveNotification(); _showArchiveDialog.value = true }

    private fun teardownArchive(sourceJob: Job?) {
        if (sourceJob == null || archiveJob === sourceJob) {
            removeArchiveNotification(); _showArchiveDialog.value = false; _archiveProgress.value = null; archiveJob = null; activeArchiveJob = null
        }
    }

    private fun postArchiveNotification(progress: ArchiveProgress?) {
        val p = progress ?: return
        val app = getApplication<Application>()
        try {
            val mgr = app.getSystemService(Application.NOTIFICATION_SERVICE) as NotificationManager
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                mgr.createNotificationChannel(NotificationChannel(CHANNEL_ID, app.getString(R.string.notif_archive_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    description = app.getString(R.string.notif_archive_channel_desc); setShowBadge(false)
                })
            }
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val showPi = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(ArchiveActionReceiver.EXTRA_SHOW_ARCHIVE_DIALOG, true), flags)
            val cancelPi = PendingIntent.getBroadcast(app, 1, Intent(app, ArchiveActionReceiver::class.java).setAction(ArchiveActionReceiver.ACTION_CANCEL_ARCHIVE), flags)
            val indeterminate = p.isIndeterminate || p.totalFiles <= 0
            val text = buildString {
                if (!p.error.isNullOrBlank()) append(localizedArchiveError(app, p.error)) else if (p.currentFileName.isNotBlank()) append(p.currentFileName)
                if (!indeterminate) append(" (${p.filesProcessed}/${p.totalFiles})")
            }.ifBlank { null }
            val notif = NotificationCompat.Builder(app, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle(localizedProgressOperation(app, p.operation))
                .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setContentIntent(showPi)
                .addAction(android.R.drawable.ic_menu_view, app.getString(R.string.progress_show), showPi)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, app.getString(R.string.progress_cancel), cancelPi)
                .setProgress(if (indeterminate) 0 else p.totalFiles.coerceAtLeast(1), if (indeterminate) 0 else p.filesProcessed, indeterminate)
                .build()
            NotificationManagerCompat.from(app).notify(NOTIF_ID, notif)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied; progress remains visible in-app.
        } catch (_: Exception) {
        }
    }

    private fun removeArchiveNotification() { runCatching { NotificationManagerCompat.from(getApplication()).cancel(NOTIF_ID) } }

    fun updateThemeMode(themeMode: AppThemeMode) = settingsRepository.updateThemeMode(themeMode)
    fun updateAppLanguage(tag: String) = settingsRepository.saveLanguageTag(tag)
    fun updateColorPalette(palette: AppColorPalette) = settingsRepository.updateColorPalette(palette)
    fun updatePitchBlack(pitchBlack: Boolean) = settingsRepository.updatePitchBlack(pitchBlack)
    fun toggleShowHiddenFiles() { settingsRepository.toggleShowHiddenFiles(); loadCurrentDirectory() }
    fun toggleShowStorageOverview() = settingsRepository.toggleShowStorageOverview()
    fun updateSort(mode: SortMode, order: SortOrder) { settingsRepository.updateSortMode(mode); settingsRepository.updateSortOrder(order); loadCurrentDirectory() }
    fun updateViewMode(viewMode: ViewMode) = settingsRepository.updateViewMode(viewMode)
    fun toggleStorageOverviewCollapsed() = settingsRepository.toggleStorageOverviewCollapsed()
    fun updateDefaultArchiveType(type: ArchiveType) = settingsRepository.updateDefaultArchiveType(type)
    fun updateAutoCreateExtractFolder(auto: Boolean) = settingsRepository.updateAutoCreateExtractFolder(auto)
}

private fun pathOccupied(f: File): Boolean =
    f.exists() || runCatching { Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrDefault(false)

internal fun uniqueExtractTarget(preferred: File): File {
    if (!pathOccupied(preferred)) return preferred
    if (preferred.isDirectory && !Files.isSymbolicLink(preferred.toPath()) && preferred.listFiles()?.isEmpty() == true) return preferred
    val parent = preferred.parentFile ?: return preferred
    for (i in 1..999) File(parent, "${preferred.name} ($i)").takeIf { !pathOccupied(it) }?.let { return it }
    return preferred
}

private val MULTI_PART_ZIP_SUFFIX = Regex("(\\.zip\\.\\d{2,}|\\.z\\d{2,})$", RegexOption.IGNORE_CASE)

internal fun extractStemOf(name: String): String {
    val stem = when {
        name.endsWith(".tar.gz", ignoreCase = true) -> name.dropLast(7)
        name.endsWith(".tar.bz2", ignoreCase = true) -> name.dropLast(8)
        name.endsWith(".tar.xz", ignoreCase = true) -> name.dropLast(7)
        isMultiPartZipName(name) || MULTI_PART_ZIP_SUFFIX.matches(name) -> name.replaceFirst(MULTI_PART_ZIP_SUFFIX, "")
        else -> name.substringBeforeLast('.')
    }
    return if (stem.isEmpty() || stem == "." || stem == "..") name else stem
}

internal fun stripTypedExtension(name: String, extension: String): String {
    if (extension.isEmpty() || name.length <= extension.length || !name.endsWith(extension, ignoreCase = true)) return name
    return if (name[name.length - extension.length - 1] == '.') name.dropLast(extension.length + 1) else name
}
