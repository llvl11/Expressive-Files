package com.baiel.expressivefiles.archive

import com.baiel.expressivefiles.data.pruneNestedSources
import com.baiel.expressivefiles.model.*
import com.github.junrar.Archive
import kotlinx.coroutines.*
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.*
import org.apache.commons.compress.archivers.zip.ZipSplitReadOnlySeekableByteChannel
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.utils.MultiReadOnlySeekableByteChannel
import java.io.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.SeekableByteChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.apache.commons.compress.archivers.zip.ZipFile as CommonsZipFile

class MissingArchivePartException(val missingPartName: String) :
    IOException("${ArchiveEngine.MISSING_PART_PREFIX}$missingPartName")

class UnsupportedArchiveEntryException(val entryName: String) :
    IOException("${ArchiveEngine.UNSUPPORTED_ENTRY_PREFIX}$entryName")

object ArchiveEngine {
    internal const val MISSING_PART_PREFIX = "MISSING_PART:"
    internal const val UNSUPPORTED_ENTRY_PREFIX = "UNSUPPORTED_ENTRY:"
    private const val BUFFER_SIZE = 64 * 1024
    private const val CHECKPOINT_CHUNKS = 128
    private const val MAX_EOCD_SCAN = 65_536 + 22 + 20

    private fun checkAlive(job: Job?) {
        if (job != null && !job.isActive) throw CancellationException("Archive job cancelled")
    }

    private class CancellableOutput(dst: OutputStream, private val job: Job?) : FilterOutputStream(dst) {
        private var chunks = 0
        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
            if (len > 0 && ++chunks >= CHECKPOINT_CHUNKS) { chunks = 0; checkAlive(job) }
        }
    }

    private inline fun pump(job: Job?, read: (ByteArray) -> Int, write: (ByteArray, Int) -> Unit) {
        val buf = ByteArray(BUFFER_SIZE)
        var chunks = 0
        var n: Int
        while (read(buf).also { n = it } > 0) {
            write(buf, n)
            if (++chunks >= CHECKPOINT_CHUNKS) { chunks = 0; checkAlive(job) }
        }
    }

    private inline fun writeEntryFile(outFile: File, write: (OutputStream) -> Unit) {
        outFile.parentFile?.mkdirs()
        try {
            FileOutputStream(outFile).use { fos -> BufferedOutputStream(fos, BUFFER_SIZE).use(write) }
        } catch (t: Throwable) {
            runCatching { if (outFile.exists()) outFile.delete() }
            throw t
        }
    }

    private fun entryItem(
        rawPath: String, isDir: Boolean, size: Long, compressed: Long = -1L, mtime: Long = 0L, crc: Long = 0L
    ): ArchiveEntryItem {
        val clean = rawPath.replace('\\', '/')
        return ArchiveEntryItem(clean, clean.trimEnd('/').substringAfterLast('/'), isDir, size, compressed, mtime, crc)
    }

    private fun readZipDiskCount(file: File): Int {
        val len = file.length()
        if (len < 22L) return -1
        val scanLen = minOf(len, MAX_EOCD_SCAN.toLong()).toInt()
        val buf = ByteArray(scanLen)
        RandomAccessFile(file, "r").use { it.seek(len - scanLen); it.readFully(buf) }
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        for (pos in scanLen - 22 downTo 0) {
            if (bb.getInt(pos) == 0x06054b50 && pos + 22 + (bb.getShort(pos + 20).toInt() and 0xFFFF) == scanLen) {
                val diskNum = bb.getShort(pos + 4).toInt() and 0xFFFF
                if (diskNum == 0xFFFF && pos >= 20 && bb.getInt(pos - 20) == 0x07064b50) {
                    val totalDisks = bb.getInt(pos - 4)
                    return if (totalDisks > 0) totalDisks - 1 else 0
                }
                return diskNum
            }
        }
        return -1
    }

    private fun startsWithZipLocalHeader(file: File): Boolean {
        if (file.length() < 4L) return false
        val sig = ByteArray(4)
        FileInputStream(file).use { if (it.read(sig) < 4) return false }
        return sig[0] == 0x50.toByte() && sig[1] == 0x4B.toByte() && sig[2] == 0x03.toByte() && sig[3] == 0x04.toByte()
    }

    private fun findSibling(dir: File, exactName: String): File? =
        File(dir, exactName).takeIf { it.isFile }
            ?: dir.listFiles()?.firstOrNull { it.isFile && it.name.equals(exactName, ignoreCase = true) }

    private fun openZipChannel(channel: SeekableByteChannel, onError: (Throwable) -> Unit = {}): CommonsZipFile =
        try {
            CommonsZipFile.builder().setSeekableByteChannel(channel).get()
        } catch (t: Throwable) {
            runCatching { channel.close() }
            onError(t)
            throw t
        }

    private fun openZipArchive(archiveFile: File): CommonsZipFile {
        val parent = archiveFile.parentFile ?: File(".")

        CONCAT_ZIP_PART_REGEX.matchEntire(archiveFile.name)?.let { m ->
            val base = m.groupValues[1]
            val width = m.groupValues[2].length
            val partRegex = Regex("^${Regex.escape(base)}\\.(\\d{2,})$", RegexOption.IGNORE_CASE)
            val byIndex = LinkedHashMap<Int, File>()
            parent.listFiles().orEmpty().filter { it.isFile }
                .sortedBy { it.name.length != base.length + 1 + width }
                .forEach { f ->
                    val idx = partRegex.matchEntire(f.name)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it >= 1 }
                    if (idx != null) byIndex.putIfAbsent(idx, f)
                }
            val maxPart = byIndex.keys.maxOrNull() ?: 1
            val ordered = (1..maxPart).map { i ->
                byIndex[i] ?: throw MissingArchivePartException("$base.${i.toString().padStart(width, '0')}")
            }
            return openZipChannel(MultiReadOnlySeekableByteChannel.forFiles(*ordered.toTypedArray())) {
                if (startsWithZipLocalHeader(ordered.first()) && readZipDiskCount(ordered.last()) < 0) {
                    throw MissingArchivePartException("$base.${(maxPart + 1).toString().padStart(width, '0')}")
                }
            }
        }

        val lastSegment = SPLIT_ZIP_PART_REGEX.matchEntire(archiveFile.name)?.let { m ->
            val expected = "${m.groupValues[1]}.zip"
            findSibling(parent, expected) ?: throw MissingArchivePartException(expected)
        } ?: archiveFile

        val diskCount = readZipDiskCount(lastSegment)
        if (diskCount <= 0 && lastSegment == archiveFile) return CommonsZipFile.builder().setFile(archiveFile).get()

        val base = lastSegment.name.substringBeforeLast('.')
        val siblings = parent.listFiles().orEmpty().filter { it.isFile }
        val splitParts = (1..diskCount.coerceAtLeast(1)).map { i ->
            val expected = "$base.z${if (i < 100) "%02d".format(i) else i}"
            siblings.firstOrNull { f ->
                SPLIT_ZIP_PART_REGEX.matchEntire(f.name)
                    ?.takeIf { it.groupValues[1].equals(base, ignoreCase = true) }
                    ?.groupValues?.get(2)?.toIntOrNull() == i
            } ?: throw MissingArchivePartException(expected)
        } + lastSegment
        return openZipChannel(ZipSplitReadOnlySeekableByteChannel.forFiles(*splitParts.toTypedArray()))
    }

    suspend fun listArchiveEntries(archiveFile: File): List<ArchiveEntryItem> = withContext(Dispatchers.IO) {
        val out = mutableListOf<ArchiveEntryItem>()
        when (ArchiveType.fromFileName(archiveFile.name)) {
            ArchiveType.ZIP -> openZipArchive(archiveFile).use { zip ->
                for (e in zip.entries) {
                    out += entryItem(e.name, e.isDirectory, e.size.coerceAtLeast(0L), e.compressedSize.coerceAtLeast(0L), e.time.coerceAtLeast(0L), e.crc)
                }
            }
            ArchiveType.SEVEN_Z -> SevenZFile.builder().setFile(archiveFile).get().use { sz ->
                var e = sz.nextEntry
                while (e != null) {
                    out += entryItem(e.name, e.isDirectory, e.size, -1L, e.lastModifiedDate?.time ?: 0L, e.crcValue)
                    e = sz.nextEntry
                }
            }
            ArchiveType.TAR, ArchiveType.TAR_GZ -> createTarInputStream(archiveFile).use { tar ->
                var e = tar.nextEntry
                while (e != null) {
                    out += entryItem(e.name, e.isDirectory, e.size, -1L, e.lastModifiedDate?.time ?: 0L)
                    e = tar.nextEntry
                }
            }
            ArchiveType.RAR -> Archive(archiveFile).use { rar ->
                for (h in rar.fileHeaders) {
                    out += entryItem(h.fileName, h.isDirectory, h.unpSize, h.packSize, h.mTime?.time ?: 0L, h.fileCRC.toLong() and 0xFFFFFFFFL)
                }
            }
            ArchiveType.OTHER -> throw UnsupportedOperationException("Unsupported archive format: ${archiveFile.name}")
        }
        out
    }

    suspend fun extractArchive(
        archiveFile: File,
        targetDir: File,
        onProgress: (ArchiveProgress) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        val type = ArchiveType.fromFileName(archiveFile.name)
        val job = currentCoroutineContext()[Job]
        val existedBefore = targetDir.exists()
        var processed = 0
        var skipped = 0

        fun ensureTargetDir() { if (!targetDir.exists()) targetDir.mkdirs() }
        fun handleEntry(rawPath: String, isDir: Boolean, writeContent: (OutputStream) -> Unit, onDone: (String) -> Unit) {
            val outFile = safeFileResolve(targetDir, rawPath, isDir) ?: return
            when {
                isDir -> outFile.mkdirs()
                outFile.exists() || runCatching { Files.exists(outFile.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrDefault(false) -> skipped++
                else -> writeEntryFile(outFile, writeContent)
            }
            processed++
            onDone(outFile.name)
        }

        try {
            when (type) {
                ArchiveType.ZIP -> openZipArchive(archiveFile).use { zip ->
                    ensureTargetDir()
                    val all = zip.entries.toList()
                    for (entry in all) {
                        checkAlive(job)
                        if (!entry.isDirectory && !zip.canReadEntryData(entry)) throw UnsupportedArchiveEntryException(entry.name)
                        handleEntry(entry.name, entry.isDirectory, { out ->
                            zip.getInputStream(entry).use { input -> pump(job, input::read) { b, n -> out.write(b, 0, n) } }
                        }) { name ->
                            onProgress(ArchiveProgress("Extracting ZIP", name, processed, all.size, targetFile = targetDir))
                        }
                    }
                }
                ArchiveType.SEVEN_Z, ArchiveType.TAR, ArchiveType.TAR_GZ, ArchiveType.RAR -> {
                    val op = when (type) {
                        ArchiveType.SEVEN_Z -> "Extracting 7Z"
                        ArchiveType.RAR -> "Extracting RAR"
                        else -> "Extracting TAR"
                    }
                    fun emitSeq(name: String = "") = onProgress(ArchiveProgress(op, name, processed, isIndeterminate = true, targetFile = targetDir))
                    when (type) {
                        ArchiveType.SEVEN_Z -> SevenZFile.builder().setFile(archiveFile).get().use { sz ->
                            ensureTargetDir(); emitSeq()
                            var e = sz.nextEntry
                            while (e != null) {
                                checkAlive(job)
                                handleEntry(e.name, e.isDirectory, { out -> pump(job, sz::read) { b, n -> out.write(b, 0, n) } }, ::emitSeq)
                                e = sz.nextEntry
                            }
                        }
                        ArchiveType.RAR -> Archive(archiveFile).use { rar ->
                            ensureTargetDir(); emitSeq()
                            for (h in rar.fileHeaders) {
                                checkAlive(job)
                                handleEntry(h.fileName, h.isDirectory, { out -> rar.extractFile(h, CancellableOutput(out, job)) }, ::emitSeq)
                            }
                        }
                        else -> createTarInputStream(archiveFile).use { tar ->
                            ensureTargetDir(); emitSeq()
                            var e = tar.nextEntry
                            while (e != null) {
                                checkAlive(job)
                                handleEntry(e.name, e.isDirectory, { out -> pump(job, tar::read) { b, n -> out.write(b, 0, n) } }, ::emitSeq)
                                e = tar.nextEntry
                            }
                        }
                    }
                }
                ArchiveType.OTHER -> throw UnsupportedOperationException("Unsupported archive format: ${archiveFile.name}")
            }
            onProgress(ArchiveProgress("Extraction Complete", filesProcessed = processed, totalFiles = processed.coerceAtLeast(1), isComplete = true, targetFile = targetDir, skippedExisting = skipped))
            true
        } catch (e: Exception) {
            if (!existedBefore && targetDir.isDirectory && targetDir.list().isNullOrEmpty()) runCatching { targetDir.delete() }
            if (e is CancellationException) throw e
            e.printStackTrace()
            onProgress(ArchiveProgress("Extraction Failed", isComplete = true, error = e.message ?: "Unknown error while extracting"))
            false
        }
    }

    suspend fun createArchive(
        sourceFiles: List<File>,
        destinationArchive: File,
        format: ArchiveType,
        onProgress: (ArchiveProgress) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (destinationArchive.exists() || runCatching { Files.exists(destinationArchive.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrDefault(false)) return@withContext false
        val destCanonical = runCatching { destinationArchive.canonicalFile }.getOrElse { destinationArchive.absoluteFile }
        val visitedDirs = HashSet<File>()
        val allFiles = mutableListOf<Pair<File, String>>()

        fun collect(file: File, base: String) {
            val canonical = runCatching { file.canonicalFile }.getOrElse { file.absoluteFile }
            if (canonical == destCanonical) return
            val rel = if (base.isEmpty()) file.name else "$base/${file.name}"
            if (file.isDirectory) {
                if (Files.isSymbolicLink(file.toPath()) || !visitedDirs.add(canonical)) return
                val children = file.listFiles() ?: emptyArray()
                if (children.isEmpty()) allFiles += file to "$rel/" else for (c in children) collect(c, rel)
            } else if (file.exists()) allFiles += file to rel
        }

        for (src in pruneNestedSources(sourceFiles)) collect(src, "")
        if (allFiles.isEmpty()) return@withContext false

        val usedEntries = HashSet<String>()
        val usedFilePaths = HashSet<String>()
        val usedDirPrefixes = HashSet<String>()
        fun conflicts(rel: String, isDir: Boolean): Boolean {
            val norm = rel.trimEnd('/')
            if (norm in usedEntries || (!isDir && norm in usedDirPrefixes)) return true
            var slash = norm.indexOf('/')
            while (slash != -1) {
                if (norm.substring(0, slash) in usedFilePaths) return true
                slash = norm.indexOf('/', slash + 1)
            }
            return false
        }
        fun record(rel: String, isDir: Boolean) {
            val norm = rel.trimEnd('/')
            usedEntries += norm
            if (isDir) usedDirPrefixes += norm else usedFilePaths += norm
            var slash = norm.indexOf('/')
            while (slash != -1) {
                usedDirPrefixes += norm.substring(0, slash)
                slash = norm.indexOf('/', slash + 1)
            }
        }
        for (i in allFiles.indices) {
            val (file, rel) = allFiles[i]
            val isDir = rel.endsWith("/")
            if (!conflicts(rel, isDir)) { record(rel, isDir); continue }
            val parent = file.parentFile?.name.orEmpty()
            var candidate = if (parent.isNotEmpty()) "$parent/$rel" else rel
            var attempt = 2
            while (conflicts(candidate, isDir)) {
                candidate = if (parent.isNotEmpty()) "$parent ($attempt)/$rel" else "$attempt/$rel"
                attempt++
            }
            record(candidate, isDir)
            allFiles[i] = file to candidate
        }

        val total = allFiles.size.coerceAtLeast(1)
        var processed = 0
        val job = currentCoroutineContext()[Job]
        destinationArchive.parentFile?.mkdirs()
        fun emitCreate(op: String, fileName: String) {
            processed++
            onProgress(ArchiveProgress(op, fileName, processed, total, targetFile = destinationArchive))
        }

        try {
            when (format) {
                ArchiveType.SEVEN_Z -> SevenZOutputFile(destinationArchive).use { sz ->
                    for ((file, rel) in allFiles) {
                        checkAlive(job)
                        sz.putArchiveEntry(sz.createArchiveEntry(file, rel))
                        if (!file.isDirectory) FileInputStream(file).use { fis -> pump(job, fis::read) { b, n -> sz.write(b, 0, n) } }
                        sz.closeArchiveEntry()
                        emitCreate("Creating 7Z", file.name)
                    }
                }
                ArchiveType.TAR, ArchiveType.TAR_GZ -> {
                    val raw = BufferedOutputStream(FileOutputStream(destinationArchive), BUFFER_SIZE)
                    val stream = if (format == ArchiveType.TAR_GZ) GzipCompressorOutputStream(raw) else raw
                    val op = if (format == ArchiveType.TAR_GZ) "Creating TAR.GZ" else "Creating TAR"
                    TarArchiveOutputStream(stream).use { tar ->
                        tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        for ((file, rel) in allFiles) {
                            checkAlive(job)
                            tar.putArchiveEntry(TarArchiveEntry(file, rel))
                            if (!file.isDirectory) FileInputStream(file).use { fis -> pump(job, fis::read) { b, n -> tar.write(b, 0, n) } }
                            tar.closeArchiveEntry()
                            emitCreate(op, file.name)
                        }
                    }
                }
                else -> ZipOutputStream(BufferedOutputStream(FileOutputStream(destinationArchive), BUFFER_SIZE)).use { zos ->
                    for ((file, rel) in allFiles) {
                        checkAlive(job)
                        zos.putNextEntry(ZipEntry(rel).apply { time = file.lastModified() })
                        if (!file.isDirectory) FileInputStream(file).use { fis -> pump(job, fis::read) { b, n -> zos.write(b, 0, n) } }
                        zos.closeEntry()
                        emitCreate("Creating ZIP", file.name)
                    }
                }
            }
            onProgress(ArchiveProgress("Compression Complete", filesProcessed = total, totalFiles = total, isComplete = true, targetFile = destinationArchive))
            true
        } catch (e: Exception) {
            runCatching { if (destinationArchive.exists()) destinationArchive.delete() }
            if (e is CancellationException) throw e
            e.printStackTrace()
            onProgress(ArchiveProgress("Compression Failed", isComplete = true, error = e.message ?: "Unknown compression error"))
            false
        }
    }

    private fun createTarInputStream(archiveFile: File): TarArchiveInputStream {
        val raw = BufferedInputStream(FileInputStream(archiveFile), BUFFER_SIZE)
        val name = archiveFile.name.lowercase()
        return try {
            val stream = when {
                name.endsWith(".tar.gz") || name.endsWith(".tgz") -> GzipCompressorInputStream(raw)
                name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> BZip2CompressorInputStream(raw)
                name.endsWith(".tar.xz") || name.endsWith(".txz") -> XZCompressorInputStream(raw)
                else -> raw
            }
            TarArchiveInputStream(stream)
        } catch (t: Throwable) {
            runCatching { raw.close() }
            throw t
        }
    }

    private fun safeFileResolve(targetDir: File, rawPath: String, isDirectory: Boolean): File? {
        val normalized = rawPath.replace('\\', '/').trimStart('/')
        if (normalized.isEmpty()) return null
        val dest = File(targetDir, normalized)
        val canonicalDest = dest.canonicalPath
        val canonicalTarget = targetDir.canonicalPath
        val targetPrefix = if (canonicalTarget.endsWith(File.separator)) canonicalTarget else canonicalTarget + File.separator
        return when {
            canonicalDest.startsWith(targetPrefix) -> dest
            isDirectory && canonicalDest == canonicalTarget -> dest
            else -> null
        }
    }
}
