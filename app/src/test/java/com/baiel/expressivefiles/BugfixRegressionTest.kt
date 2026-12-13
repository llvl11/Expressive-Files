package com.baiel.expressivefiles

import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.baiel.expressivefiles.data.FileManagerRepository
import com.baiel.expressivefiles.data.SettingsRepository
import com.baiel.expressivefiles.model.AppColorPalette
import com.baiel.expressivefiles.model.ArchiveType
import com.baiel.expressivefiles.model.ClipboardAction
import com.baiel.expressivefiles.model.FileType
import com.baiel.expressivefiles.viewmodel.FileViewModel
import com.baiel.expressivefiles.viewmodel.localizedArchiveError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BugfixRegressionTest {

    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun localizedArchiveErrorMapsMissingPartAndEncryptedCodes() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        assertEquals(
            app.getString(R.string.archive_error_missing_part, "pack.z02"),
            localizedArchiveError(app, "MISSING_PART:pack.z02")
        )
        assertEquals(
            app.getString(R.string.archive_error_encrypted),
            localizedArchiveError(app, "UNSUPPORTED_ENTRY:secret.txt")
        )
    }

    @Test fun settingsRepositoryFallsBackToDynamicForUnknownColorPalette() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("expressive_files_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("color_palette", "REMOVED_LEGACY_PALETTE")
            .commit()

        val repo = SettingsRepository(app)
        assertEquals(AppColorPalette.DYNAMIC, repo.settings.value.colorPalette)
    }

    @Test fun repositoryRenamePreservesPreExistingTmpFileAndRecognizesMultiPartMime() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = FileManagerRepository(app)
        val dir = temporaryFolder.newFolder("rename-hop")
        val target = File(dir, "notes.txt").apply { writeText("body") }
        val preExistingTmp = File(dir, ".NOTES.txt.rename-tmp").apply { writeText("keep-me") }

        val renamed = repo.rename(target, "NOTES.txt")
        assertTrue("case-only rename with pre-existing temp file failed: ${renamed.exceptionOrNull()}", renamed.isSuccess)
        assertEquals("body", File(dir, "NOTES.txt").readText())
        assertEquals("pre-existing temp file must not be overwritten", "keep-me", preExistingTmp.readText())
        assertEquals(setOf("NOTES.txt", ".NOTES.txt.rename-tmp"), dir.list()!!.toSet())

        assertEquals("application/zip", repo.getMimeType(File(dir, "game.z01")))
        assertEquals("application/zip", repo.getMimeType(File(dir, "backup.zip.001")))
    }

    @Test fun repositorySearchAndCategoryQueriesCapResults() = runBlocking {
        val repo = FileManagerRepository(ApplicationProvider.getApplicationContext())
        val searchDir = temporaryFolder.newFolder("search_cap")
        for (i in 1..1500) File(searchDir, "test_file_$i.txt").createNewFile()
        assertEquals(1000, repo.searchFiles(startDir = searchDir, query = "test", recursive = false, maxResults = 1000).size)

        val catDir = temporaryFolder.newFolder("category_cap")
        for (i in 1..1500) File(catDir, "img_$i.jpg").createNewFile()
        assertEquals(500, repo.getFilesByCategory(category = FileType.IMAGE, baseDir = catDir, maxResults = 500).size)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SheetIsolationViewModelTest {

    private lateinit var root: File
    private lateinit var viewModel: FileViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        root = Environment.getExternalStorageDirectory()
        root.mkdirs()
        File(root, "keep-selected.txt").writeText("selected")
        File(root, "sheet-target.txt").writeText("sheet")
        File(root, "disposable.txt").writeText("bye")
        viewModel = FileViewModel(ApplicationProvider.getApplicationContext())
    }

    @After fun tearDown() {
        runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.cancelAndJoin() }
        Dispatchers.resetMain()
    }

    private fun awaitUntil(timeoutMs: Long = 15_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("condition not met within ${timeoutMs}ms")
            Thread.sleep(25)
        }
    }

    @Test fun sheetActionsDoNotClobberActiveMultiSelection() {
        viewModel.loadCurrentDirectory()
        awaitUntil { viewModel.files.value.size >= 3 }

        val keep = viewModel.files.value.first { it.name == "keep-selected.txt" }
        val sheetItem = viewModel.files.value.first { it.name == "sheet-target.txt" }
        val disposable = viewModel.files.value.first { it.name == "disposable.txt" }

        viewModel.toggleSelection(keep)
        assertEquals(setOf(keep.path), viewModel.selectedPaths.value)

        // Single-item copy & cut must NOT clear or overwrite selectedPaths.
        viewModel.copyFile(sheetItem)
        assertEquals(setOf(keep.path), viewModel.selectedPaths.value)
        assertEquals(ClipboardAction.COPY, viewModel.clipboard.value?.action)
        assertEquals(listOf(sheetItem.path), viewModel.clipboard.value?.items?.map { it.path })

        viewModel.cutFile(sheetItem)
        assertEquals(setOf(keep.path), viewModel.selectedPaths.value)
        assertEquals(ClipboardAction.CUT, viewModel.clipboard.value?.action)
        assertEquals(listOf(sheetItem.path), viewModel.clipboard.value?.items?.map { it.path })

        // Single-item compress must archive ONLY sheetItem while keeping keep-selected.txt selected.
        viewModel.requestCreateArchiveFor(sheetItem)
        assertTrue(viewModel.showCreateArchiveDialog.value)
        viewModel.createArchive("only-sheet", ArchiveType.ZIP)
        awaitUntil(30_000) { viewModel.files.value.any { it.name == "only-sheet.zip" } }
        assertEquals(setOf(keep.path), viewModel.selectedPaths.value)

        // Single-item delete must delete ONLY disposable.txt and keep keep-selected.txt selected.
        viewModel.deleteSingleFile(disposable)
        viewModel.confirmDelete()
        awaitUntil { viewModel.files.value.none { it.name == "disposable.txt" } && !viewModel.isLoading.value }
        assertEquals(setOf(keep.path), viewModel.selectedPaths.value)
    }
}
