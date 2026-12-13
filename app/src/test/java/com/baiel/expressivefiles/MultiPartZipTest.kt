package com.baiel.expressivefiles

import com.baiel.expressivefiles.archive.ArchiveEngine
import com.baiel.expressivefiles.archive.MissingArchivePartException
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.viewmodel.extractStemOf
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

class MultiPartZipTest {

    @get:Rule val temporaryFolder = TemporaryFolder()
    private val quiet: (ArchiveProgress) -> Unit = {}

    private fun randomBytes(seed: Long, size: Int): ByteArray =
        ByteArray(size).also { Random(seed).nextBytes(it) }

    /** Creates a real PKWARE split ZIP (.z01, .z02, ..., .zip) via Commons Compress. */
    private fun createPkwareSplitZip(dir: File, baseName: String, payloads: Map<String, ByteArray>): File {
        val zipFile = File(dir, "$baseName.zip")
        // 65_536 is the minimum valid PKWARE split segment size; incompressible random bytes
        // force multiple segments cleanly.
        ZipArchiveOutputStream(zipFile, 65_536L).use { zos ->
            for ((path, data) in payloads) {
                val entry = ZipArchiveEntry(path).apply { size = data.size.toLong() }
                zos.putArchiveEntry(entry)
                zos.write(data)
                zos.closeArchiveEntry()
            }
        }
        return zipFile
    }

    /** Creates a byte-split concatenated ZIP (.zip.001, .zip.002, ...). */
    private fun createConcatSplitZip(dir: File, baseName: String, payloads: Map<String, ByteArray>, cutPoints: List<Int>): List<File> {
        val raw = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                for ((path, data) in payloads) {
                    zos.putNextEntry(ZipEntry(path))
                    zos.write(data)
                    zos.closeEntry()
                }
            }
        }.toByteArray()

        val bounds = listOf(0) + cutPoints + listOf(raw.size)
        return (0 until bounds.lastIndex).map { i ->
            val part = File(dir, "$baseName.zip.${(i + 1).toString().padStart(3, '0')}")
            part.writeBytes(raw.copyOfRange(bounds[i], bounds[i + 1]))
            part
        }
    }

    @Test fun pkwareSplitZipListsAndExtractsFromAnyPart() = runBlocking {
        val dir = temporaryFolder.newFolder("pkware")
        val payloads = linkedMapOf(
            "docs/readme.bin" to randomBytes(1L, 70_000),
            "media/clip.bin" to randomBytes(2L, 75_000),
            "notes.txt" to "hello split zip".toByteArray()
        )
        val mainZip = createPkwareSplitZip(dir, "bundle", payloads)
        val z01 = File(dir, "bundle.z01")
        val z02 = File(dir, "bundle.z02")
        assertTrue("expected .z01 segment", z01.isFile)
        assertTrue("expected .z02 segment", z02.isFile)
        assertTrue("expected .zip final segment", mainZip.isFile)

        for (entryPoint in listOf(mainZip, z01, z02)) {
            val entries = ArchiveEngine.listArchiveEntries(entryPoint)
            assertEquals(
                "entry names from ${entryPoint.name}",
                payloads.keys,
                entries.filter { !it.isDirectory }.map { it.path }.toSet()
            )
            val outDir = temporaryFolder.newFolder("out-pkware-${entryPoint.extension}")
            assertTrue("extract from ${entryPoint.name}", ArchiveEngine.extractArchive(entryPoint, outDir, quiet))
            for ((rel, expected) in payloads) {
                assertArrayEquals("bytes for $rel via ${entryPoint.name}", expected, File(outDir, rel).readBytes())
            }
        }
    }

    @Test fun concatenatedSplitZipListsAndExtractsFromAnyPart() = runBlocking {
        val dir = temporaryFolder.newFolder("concat")
        val payloads = linkedMapOf(
            "alpha.txt" to "alpha-content ".repeat(400).toByteArray(),
            "nested/beta.bin" to randomBytes(42L, 32_000)
        )
        val parts = createConcatSplitZip(dir, "archive", payloads, listOf(10_000, 22_000))
        assertEquals(3, parts.size)

        for (entryPoint in parts) {
            val entries = ArchiveEngine.listArchiveEntries(entryPoint)
            assertEquals(payloads.keys, entries.filter { !it.isDirectory }.map { it.path }.toSet())
            val outDir = temporaryFolder.newFolder("out-concat-${entryPoint.extension}")
            assertTrue("extract from ${entryPoint.name}", ArchiveEngine.extractArchive(entryPoint, outDir, quiet))
            for ((rel, expected) in payloads) {
                assertArrayEquals("bytes for $rel via ${entryPoint.name}", expected, File(outDir, rel).readBytes())
            }
        }
    }

    @Test fun concatenatedSplitZipHandlesEocdSpanningLastPartBoundary() = runBlocking {
        val dir = temporaryFolder.newFolder("concat-eocd")
        val payloads = mapOf("small.txt" to "eocd boundary test payload".toByteArray())
        val rawSize = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("small.txt"))
                zos.write(payloads["small.txt"]!!)
                zos.closeEntry()
            }
        }.size()
        // Cut 10 bytes before EOF so the 22-byte EOCD spans .zip.001 and .zip.002.
        val parts = createConcatSplitZip(dir, "boundary", payloads, listOf(rawSize - 10))
        assertEquals(10L, parts.last().length())

        val outDir = temporaryFolder.newFolder("out-eocd")
        assertTrue(ArchiveEngine.extractArchive(parts.first(), outDir, quiet))
        assertArrayEquals(payloads["small.txt"], File(outDir, "small.txt").readBytes())
    }

    @Test fun pkwareSplitZipReportsExactMissingPartName() = runBlocking {
        val dir = temporaryFolder.newFolder("pkware-missing")
        val payloads = linkedMapOf(
            "a.bin" to randomBytes(7L, 70_000),
            "b.bin" to randomBytes(8L, 75_000)
        )
        val mainZip = createPkwareSplitZip(dir, "pack", payloads)
        val z01 = File(dir, "pack.z01")
        val z02 = File(dir, "pack.z02")
        assertTrue(z02.delete())

        val exFromZip = assertThrows(MissingArchivePartException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(mainZip) }
        }
        assertEquals("pack.z02", exFromZip.missingPartName)
        assertEquals("MISSING_PART:pack.z02", exFromZip.message)

        val exFromZ01 = assertThrows(MissingArchivePartException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(z01) }
        }
        assertEquals("pack.z02", exFromZ01.missingPartName)

        // Extraction fails cleanly and must not leave behind a newly created empty directory.
        val target = File(temporaryFolder.root, "should-not-remain")
        var reportedError: String? = null
        assertFalse(ArchiveEngine.extractArchive(mainZip, target) { if (it.error != null) reportedError = it.error })
        assertEquals("MISSING_PART:pack.z02", reportedError)
        assertFalse("empty target dir must be cleaned up on failure", target.exists())

        // Missing final .zip when opening .z01
        assertTrue(mainZip.delete())
        val exMissingMain = assertThrows(MissingArchivePartException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(z01) }
        }
        assertEquals("pack.zip", exMissingMain.missingPartName)
    }

    @Test fun concatenatedSplitZipReportsMissingGapFirstOrTrailingPart() {
        val dir = temporaryFolder.newFolder("concat-missing")
        val payloads = mapOf("blob.bin" to randomBytes(99L, 25_000))
        val parts = createConcatSplitZip(dir, "dump", payloads, listOf(8_000, 16_000))

        // 1. Delete middle gap (.zip.002)
        val p2Backup = parts[1].readBytes()
        assertTrue(parts[1].delete())
        val gapEx = assertThrows(MissingArchivePartException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(parts[0]) }
        }
        assertEquals("dump.zip.002", gapEx.missingPartName)
        parts[1].writeBytes(p2Backup)

        // 2. Delete first part (.zip.001) and open from .zip.002
        val p1Backup = parts[0].readBytes()
        assertTrue(parts[0].delete())
        val firstEx = assertThrows(MissingArchivePartException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(parts[1]) }
        }
        assertEquals("dump.zip.001", firstEx.missingPartName)
        parts[0].writeBytes(p1Backup)

        // 3. Delete trailing part (.zip.003)
        assertTrue(parts[2].delete())
        val tailEx = assertThrows(MissingArchivePartException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(parts[0]) }
        }
        assertEquals("dump.zip.003", tailEx.missingPartName)
    }

    @Test fun singlePartZipNextToStaleZ01StillOpensCleanly() = runBlocking {
        val dir = temporaryFolder.newFolder("stale-z01")
        val solo = File(dir, "solo.zip")
        ZipOutputStream(solo.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("hello.txt"))
            zos.write("standalone".toByteArray())
            zos.closeEntry()
        }
        File(dir, "solo.z01").writeText("unrelated garbage")

        val entries = ArchiveEngine.listArchiveEntries(solo)
        assertEquals(listOf("hello.txt"), entries.map { it.path })
        val outDir = temporaryFolder.newFolder("out-solo")
        assertTrue(ArchiveEngine.extractArchive(solo, outDir, quiet))
        assertEquals("standalone", File(outDir, "hello.txt").readText())
    }

    @Test fun multiPartClassificationAndStemHelpers() {
        for (name in listOf("game.z01", "game.z10", "GAME.Z99", "backup.zip.001", "BACKUP.ZIP.002", "big.zip.1000")) {
            assertEquals("ArchiveType for $name", ArchiveType.ZIP, ArchiveType.fromFileName(name))
            assertEquals("FileType for $name", FileType.ARCHIVE, determineFileType(name, fileExtensionOf(name), false))
            assertTrue("isMultiPartZipName for $name", isMultiPartZipName(name))
        }
        for (nonPart in listOf("foo.z00", "foo.zip.000", "foo.z1", "foo.zip", ".z01", ".zip.001")) {
            assertFalse("not a multi-part zip: $nonPart", isMultiPartZipName(nonPart))
        }
        assertEquals("game", extractStemOf("game.z01"))
        assertEquals("backup", extractStemOf("backup.zip.001"))
        assertEquals(".z01", extractStemOf(".z01"))
        assertEquals(".zip.001", extractStemOf(".zip.001"))
    }

    @Test fun zipSlipWithBackslashesAndDotDotIsBlocked() = runBlocking {
        val archive = File(temporaryFolder.root, "slip.zip")
        ZipOutputStream(archive.outputStream()).use { zos ->
            zos.putNextEntry(ZipEntry("..\\..\\evil-win.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("../evil-posix.txt"))
            zos.write("bad".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("safe/ok.txt"))
            zos.write("good".toByteArray())
            zos.closeEntry()
        }
        val parent = temporaryFolder.newFolder("sandbox")
        val target = File(parent, "extract").apply { mkdirs() }

        assertTrue(ArchiveEngine.extractArchive(archive, target, quiet))
        assertEquals("good", File(target, "safe/ok.txt").readText())
        assertFalse(File(parent, "evil-posix.txt").exists())
        assertFalse(File(temporaryFolder.root, "evil-win.txt").exists())
    }

    @Test fun encryptedZipEntryReportsUnsupportedEntryError() = runBlocking {
        val zipFile = File(temporaryFolder.root, "encrypted.zip")
        val bytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("secret.txt"))
                zos.write("top secret".toByteArray())
                zos.closeEntry()
            }
        }.toByteArray()
        // Set bit 0 (encryption flag) in both local file header (offset 6) and central directory header.
        bytes[6] = (bytes[6].toInt() or 0x01).toByte()
        for (i in 0 until bytes.size - 10) {
            if (bytes[i] == 0x50.toByte() && bytes[i + 1] == 0x4B.toByte() &&
                bytes[i + 2] == 0x01.toByte() && bytes[i + 3] == 0x02.toByte()
            ) {
                bytes[i + 8] = (bytes[i + 8].toInt() or 0x01).toByte()
                break
            }
        }
        zipFile.writeBytes(bytes)

        val target = File(temporaryFolder.root, "enc-out")
        var err: String? = null
        assertFalse(ArchiveEngine.extractArchive(zipFile, target) { if (it.error != null) err = it.error })
        assertEquals("UNSUPPORTED_ENTRY:secret.txt", err)
        assertFalse("empty target dir must not remain after encrypted failure", target.exists())
    }

    @Test fun createArchivePrunesNestedSourcesAndOtherTypeFailsExplicitly() = runBlocking {
        val parent = temporaryFolder.newFolder("nested-pack")
        val child = File(parent, "inner.txt").apply { writeText("only-once") }
        val dest = File(temporaryFolder.root, "dedup.zip")

        assertTrue(ArchiveEngine.createArchive(listOf(parent, child), dest, ArchiveType.ZIP, quiet))
        val fileEntries = ZipFile(dest).use { z -> z.entries().asSequence().filter { !it.isDirectory }.map { it.name }.toList() }
        assertEquals(listOf("nested-pack/inner.txt"), fileEntries)

        val unknown = File(temporaryFolder.root, "raw.bz2").apply { writeText("not supported") }
        assertThrows(UnsupportedOperationException::class.java) {
            runBlocking { ArchiveEngine.listArchiveEntries(unknown) }
        }
        val existingTarget = temporaryFolder.newFolder("existing-target")
        assertFalse(ArchiveEngine.extractArchive(unknown, existingTarget, quiet))
        assertTrue("pre-existing target dir must NOT be deleted on failure", existingTarget.exists())
    }
}
