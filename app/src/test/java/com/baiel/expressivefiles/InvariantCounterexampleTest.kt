package com.baiel.expressivefiles

import android.app.Application
import android.graphics.Bitmap
import android.os.Environment
import androidx.compose.animation.core.Animatable
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil.size.Size
import com.baiel.expressivefiles.archive.ArchiveEngine
import com.baiel.expressivefiles.data.FileManagerRepository
import com.baiel.expressivefiles.data.NameConflictException
import com.baiel.expressivefiles.data.pruneNestedSources
import com.baiel.expressivefiles.model.ArchiveType
import com.baiel.expressivefiles.model.FileType
import com.baiel.expressivefiles.ui.components.ElasticScrollState
import com.baiel.expressivefiles.ui.components.formatDate
import com.baiel.expressivefiles.ui.components.formatFileSize
import com.baiel.expressivefiles.util.ApkIconFetcher
import com.baiel.expressivefiles.viewmodel.FileViewModel
import com.baiel.expressivefiles.viewmodel.extractStemOf
import com.baiel.expressivefiles.viewmodel.uniqueExtractTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/**
 * Executable regression tests for concrete counterexamples discovered during the
 * implicit-invariant audit of the codebase.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InvariantCounterexampleTest {

    @get:Rule val temp = TemporaryFolder()

    @Test fun concatSplitIgnoresOneDigitStrayAndPrefersMatchingWidth() = runBlocking {
        val dir = temp.newFolder("concat-width")
        val raw = buildZipBytes(
            "hello.txt" to "split-payload-alpha".repeat(32).toByteArray(),
            "nested/data.txt" to "split-payload-beta".repeat(32).toByteArray()
        )
        val cut = raw.size / 2
        val part1 = File(dir, "pack.zip.001").apply { writeBytes(raw.copyOfRange(0, cut)) }
        File(dir, "pack.zip.002").apply { writeBytes(raw.copyOfRange(cut, raw.size)) }
        // Corrupt stray siblings with 1-digit and mismatched zero-pad width.
        File(dir, "pack.zip.1").writeBytes("CORRUPT-1".toByteArray())
        File(dir, "pack.zip.01").writeBytes("CORRUPT-01".toByteArray())

        val listed = ArchiveEngine.listArchiveEntries(part1)
        assertEquals(setOf("hello.txt", "nested/data.txt"), listed.map { it.path }.toSet())

        val outDir = temp.newFolder("concat-out")
        val ok = ArchiveEngine.extractArchive(part1, outDir) {}
        assertTrue("Extraction must ignore stray 1-digit / mismatched-width siblings", ok)
        assertEquals("split-payload-alpha".repeat(32), File(outDir, "hello.txt").readText())
        assertEquals("split-payload-beta".repeat(32), File(outDir, "nested/data.txt").readText())
    }

    @Test fun createArchivePreventsFileVsDirCollisionsAndExtractsCleanly() = runBlocking {
        val dirA = temp.newFolder("srcA")
        val dirB = temp.newFolder("srcB")
        val dirC = temp.newFolder("srcC")
        val fileFoo = File(dirA, "foo").apply { writeText("regular-file") }
        val emptyDirFoo = File(dirB, "foo").apply { mkdirs() }
        val nonEmptyDirFoo = File(dirC, "foo").apply { mkdirs() }
        File(nonEmptyDirFoo, "nested.txt").writeText("inside-dir")

        val destZip = File(temp.root, "collision-free.zip")
        val created = ArchiveEngine.createArchive(
            listOf(fileFoo, emptyDirFoo, nonEmptyDirFoo), destZip, ArchiveType.ZIP
        ) {}
        assertTrue(created)

        val entries = ArchiveEngine.listArchiveEntries(destZip)
        val normalized = entries.map { it.path.trimEnd('/') }
        assertEquals("Normalized entry paths must be unique", normalized.size, normalized.toSet().size)
        val filePaths = entries.filter { !it.isDirectory }.map { it.path.trimEnd('/') }.toSet()
        for (entry in entries) {
            val parts = entry.path.trimEnd('/').split('/')
            for (i in 1 until parts.size) {
                val ancestor = parts.subList(0, i).joinToString("/")
                assertFalse("Regular file '$ancestor' collides with ancestor of '${entry.path}'", ancestor in filePaths)
            }
        }

        val extractDir = temp.newFolder("extract-collision-free")
        var lastSkipped = -1
        val extracted = ArchiveEngine.extractArchive(destZip, extractDir) { p ->
            if (p.isComplete) lastSkipped = p.skippedExisting
        }
        assertTrue(extracted)
        assertEquals("No entry should be skipped due to archive-internal collision", 0, lastSkipped)
        val texts = extractDir.walkTopDown().filter { it.isFile }.map { it.readText() }.toSet()
        assertEquals(setOf("regular-file", "inside-dir"), texts)
    }

    @Test fun createArchiveSkipsDanglingRegularFileSymlink() = runBlocking {
        val src = temp.newFolder("dangling-src")
        val real = File(src, "real.txt").apply { writeText("ok") }
        val dangling = File(src, "broken-link.txt")
        val symlinkOk = runCatching {
            Files.createSymbolicLink(dangling.toPath(), File(src, "does-not-exist").toPath())
        }.isSuccess
        assumeTrue("OS environment cannot create symlinks", symlinkOk)

        val dest = File(temp.root, "dangling.zip")
        val created = ArchiveEngine.createArchive(listOf(src), dest, ArchiveType.ZIP) {}
        assertTrue("Dangling symlink inside source tree must be skipped, not abort archive", created)
        val entries = ArchiveEngine.listArchiveEntries(dest)
        assertEquals(listOf("${src.name}/${real.name}"), entries.map { it.path })
    }

    @Test fun pruneNestedSourcesDeduplicatesCanonicalAndRedundantPaths() {
        val root = temp.newFolder("prune")
        val file = File(root, "a.txt").apply { writeText("x") }
        val dotRef = File(File(root, "."), "a.txt")
        val childDir = File(root, "sub").apply { mkdirs() }
        val nested = File(childDir, "b.txt").apply { writeText("y") }

        val dedupFiles = pruneNestedSources(listOf(file, file, dotRef))
        assertEquals("Duplicate canonical file paths must collapse to 1", 1, dedupFiles.size)

        val prunedTree = pruneNestedSources(listOf(nested, childDir, childDir, root, file))
        assertEquals("Ancestor root must prune duplicates and all descendants", listOf(root), prunedTree)
    }

    @Test fun extractStemOfNeverEscapesViaDotOrDotDotAndHonorsMultiPartValidation() {
        assertEquals("..zip", extractStemOf("..zip"))
        assertEquals("...zip", extractStemOf("...zip"))
        assertEquals(".zip", extractStemOf(".zip"))
        assertEquals("..tar.gz", extractStemOf("..tar.gz"))
        assertEquals("...tar.gz", extractStemOf("...tar.gz"))
        assertEquals("..tar.bz2", extractStemOf("..tar.bz2"))
        assertEquals("...tar.xz", extractStemOf("...tar.xz"))
        assertEquals("bundle", extractStemOf("bundle.zip.001"))
        assertEquals("bundle", extractStemOf("bundle.z01"))
        assertEquals("bundle.zip", extractStemOf("bundle.zip.000"))
    }

    @Test fun uniqueExtractTargetAvoidsDanglingSymlink() {
        val parent = temp.newFolder("extract-target")
        val preferred = File(parent, "archive")
        val symlinkOk = runCatching {
            Files.createSymbolicLink(preferred.toPath(), File(parent, "missing-target").toPath())
        }.isSuccess
        assumeTrue("OS environment cannot create symlinks", symlinkOk)

        val chosen = uniqueExtractTarget(preferred)
        assertEquals("archive (1)", chosen.name)
    }

    @Test fun elasticScrollStateIgnoresNaNInfAndNonPositiveSpeed() {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher())
        try {
            val zeroSpeed = ElasticScrollState(
                maxOffsetPx = 50f, fullDriftSpeedPxPerMs = 0f,
                settleDelay = 60.seconds, settleStiffness = 300f,
                offset = Animatable(0f), scope = scope
            )
            zeroSpeed.onScroll(25f)
            zeroSpeed.onScroll(Float.NaN)
            zeroSpeed.onScroll(Float.POSITIVE_INFINITY)
            assertTrue(zeroSpeed.offsetPx.isFinite())
            assertEquals(0, zeroSpeed.offsetPx.roundToInt())

            val normal = ElasticScrollState(
                maxOffsetPx = 50f, fullDriftSpeedPxPerMs = 2f,
                settleDelay = 60.seconds, settleStiffness = 300f,
                offset = Animatable(0f), scope = scope
            )
            normal.onScroll(40f)
            normal.onScroll(Float.NaN)
            normal.onScroll(Float.NEGATIVE_INFINITY)
            assertTrue("NaN/Inf delta must never poison ElasticScrollState.offsetPx", normal.offsetPx.isFinite())
            normal.offsetPx.roundToInt() // must not throw IllegalArgumentException
        } finally {
            scope.cancel()
        }
    }

    @Test fun formatDateIsThreadSafeAndFormatFileSizeClampsNegative() {
        assertEquals("0 B", formatFileSize(-1L))
        assertEquals("0 B", formatFileSize(Long.MIN_VALUE))
        assertEquals("0 B", formatFileSize(0L))

        val baseTs = 1_700_000_000_000L
        val expected = (0 until 50).map { i -> formatDate(baseTs + i * 86_400_000L) }
        val pool = Executors.newFixedThreadPool(8)
        try {
            val futures = (0 until 8).map {
                pool.submit(Callable {
                    repeat(20) {
                        for (i in 0 until 50) {
                            assertEquals(expected[i], formatDate(baseTs + i * 86_400_000L))
                        }
                    }
                    true
                })
            }
            for (f in futures) assertTrue(f.get())
        } finally {
            pool.shutdownNow()
        }
    }

    private fun buildZipBytes(vararg entries: Pair<String, ByteArray>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class InvariantAndroidCounterexampleTest {

    @get:Rule val temp = TemporaryFolder()

    private lateinit var root: File
    private lateinit var child: File
    private lateinit var grand: File
    private lateinit var viewModel: FileViewModel

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        root = Environment.getExternalStorageDirectory().apply { mkdirs() }
        child = File(root, "inv_child").apply { mkdirs() }
        grand = File(child, "inv_grand").apply { mkdirs() }
        viewModel = FileViewModel(ApplicationProvider.getApplicationContext())
    }

    @After fun tearDown() {
        runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.cancelAndJoin() }
        Dispatchers.resetMain()
    }

    @Test fun apkIconScaleDownNeverUpscalesOnOneSidedRequest() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val fetcher = ApkIconFetcher(File(temp.root, "sample.apk"), app, Size.ORIGINAL)
        val source = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)

        val oneSidedWidth = fetcher.scaleDown(source, 200, -1)
        assertSame("One-sided larger width must return source unchanged", source, oneSidedWidth)
        assertEquals(48, oneSidedWidth.width)
        assertEquals(48, oneSidedWidth.height)

        val oneSidedHeight = fetcher.scaleDown(source, -1, 200)
        assertSame("One-sided larger height must return source unchanged", source, oneSidedHeight)

        val downscaledW = fetcher.scaleDown(source, 24, -1)
        assertEquals(24, downscaledW.width)
        assertEquals(24, downscaledW.height)

        val downscaledBoth = fetcher.scaleDown(source, 24, 12)
        assertEquals(12, downscaledBoth.width)
        assertEquals(12, downscaledBoth.height)
    }

    @Test fun navigateToDirectoryNormalizesDotDotSoBackstackStaysClean() {
        viewModel.navigateToDirectory(child)
        assertEquals(child.toPath().normalize().toFile(), viewModel.currentDirectory.value)

        // Navigating via unnormalized `grand/..` resolves to `child` and must not push bogus stack entries.
        viewModel.navigateToDirectory(File(grand, ".."))
        assertEquals(child.toPath().normalize().toFile(), viewModel.currentDirectory.value)

        viewModel.navigateToDirectory(File(child, "./inv_grand"))
        assertEquals(grand.toPath().normalize().toFile(), viewModel.currentDirectory.value)

        assertTrue(viewModel.navigateBack())
        assertEquals(child.toPath().normalize().toFile(), viewModel.currentDirectory.value)
        assertTrue(viewModel.navigateBack())
        assertEquals(root.toPath().normalize().toFile(), viewModel.currentDirectory.value)
        assertFalse(viewModel.hasBackStack)
    }

    @Test fun walkTreeTerminatesOnCyclicSymlinkAndDeleteDoesNotFollowSymlink() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = FileManagerRepository(app)

        val scanRoot = temp.newFolder("cyclic-root")
        val sub = File(scanRoot, "sub").apply { mkdirs() }
        File(sub, "hit.txt").writeText("match")
        val loopLink = File(sub, "loop")

        val outside = temp.newFolder("precious-outside")
        val precious = File(outside, "keep.txt").apply { writeText("do-not-delete") }
        val toDelete = temp.newFolder("folder-to-delete")
        val externalLink = File(toDelete, "escape-link")

        val symlinkOk = runCatching {
            Files.createSymbolicLink(loopLink.toPath(), scanRoot.toPath())
            Files.createSymbolicLink(externalLink.toPath(), outside.toPath())
        }.isSuccess
        assumeTrue("OS environment cannot create symlinks", symlinkOk)

        val searchHits = withTimeout(5_000L) { repo.searchFiles(scanRoot, "hit") }
        assertEquals(listOf("hit.txt"), searchHits.map { it.name })

        val docHits = withTimeout(5_000L) { repo.getFilesByCategory(FileType.DOCUMENT, scanRoot) }
        assertEquals(listOf("hit.txt"), docHits.map { it.name })

        assertTrue(repo.deleteFiles(listOf(toDelete)))
        assertFalse("Deleted folder must be removed", toDelete.exists())
        assertTrue("Symlink target outside deleted folder must remain intact", precious.exists())
        assertEquals("do-not-delete", precious.readText())
    }

    @Test fun renameRejectsDistinctHardLinkCollision() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val repo = FileManagerRepository(app)
        val dir = temp.newFolder("hardlink-rename")
        val a = File(dir, "a.txt").apply { writeText("shared-inode") }
        val b = File(dir, "b.txt")
        val linkOk = runCatching { Files.createLink(b.toPath(), a.toPath()) }.isSuccess
        assumeTrue("OS environment cannot create hard links", linkOk)

        val result = repo.rename(a, "b.txt")
        assertTrue("Renaming onto a distinct hard link must fail with NameConflictException", result.isFailure)
        assertTrue(result.exceptionOrNull() is NameConflictException)
        assertTrue(a.exists())
        assertTrue(b.exists())
    }
}
