package com.baiel.expressivefiles.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.util.LruCache
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import kotlinx.coroutines.*
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

class InvalidNameException : Exception("Invalid item name")
class NameConflictException : Exception("An item with this name already exists")

internal fun pruneNestedSources(files: List<File>): List<File> {
    if (files.size < 2) return files
    val paths = files.map { file -> runCatching { file.canonicalFile.path }.getOrElse { file.absoluteFile.path } }
    val seen = HashSet<String>(files.size)
    return files.filterIndexed { i, _ ->
        val c = paths[i]
        seen.add(c) && paths.none { o ->
            c.length > o.length && c.startsWith(o) && (o.endsWith(File.separator) || c[o.length] == File.separatorChar)
        }
    }
}

class FileManagerRepository(private val context: Context) {

    private companion object {
        const val MAX_SCAN_RESULTS = 1_000
        const val COPY_BUFFER = 64 * 1024
        val SKIP_DIRS = setOf("data", "obb", "sandbox")
        val ANALYSIS_SKIP_PREFIXES = setOf("Android", ".")
        val DURATION_CACHE = LruCache<String, Long>(600)
        val MIME_MAP: Map<String, String> = buildMap {
            fun add(mime: String, vararg exts: String) = exts.forEach { put(it, mime) }
            add("image/jpeg", "jpg", "jpeg"); add("image/png", "png"); add("image/webp", "webp"); add("image/gif", "gif")
            add("image/svg+xml", "svg"); add("image/bmp", "bmp"); add("image/heif", "heic", "heif"); add("image/avif", "avif")
            add("video/mp4", "mp4", "m4v"); add("video/x-matroska", "mkv"); add("video/x-msvideo", "avi"); add("video/quicktime", "mov")
            add("video/webm", "webm"); add("video/x-flv", "flv"); add("video/x-ms-wmv", "wmv"); add("video/3gpp", "3gp")
            add("video/mpeg", "mpg", "mpeg"); add("video/mp2t", "mts", "m2ts")
            add("audio/mpeg", "mp3"); add("audio/wav", "wav"); add("audio/flac", "flac"); add("audio/mp4", "m4a")
            add("audio/aac", "aac"); add("audio/ogg", "ogg", "opus"); add("audio/x-ms-wma", "wma"); add("audio/x-mpegurl", "m3u", "m3u8")
            add("application/pdf", "pdf"); add("application/msword", "doc"); add("application/vnd.ms-excel", "xls")
            add("application/vnd.ms-powerpoint", "ppt"); add("application/epub+zip", "epub"); add("application/rtf", "rtf")
            add("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "docx")
            add("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "xlsx")
            add("application/vnd.openxmlformats-officedocument.presentationml.presentation", "pptx")
            add("application/json", "json"); add("text/xml", "xml"); add("text/html", "html", "htm")
            add("text/plain", "txt", "log", "md", "csv", "kt", "kts", "java", "py", "js", "mjs", "ts", "css", "sh", "rs",
                "go", "sql", "yaml", "yml", "toml", "ini", "properties", "gradle", "bat", "c", "cpp", "h", "hpp", "cs", "php", "rb", "swift", "dart", "asm", "s")
            add("application/zip", "zip", "jar", "cbz", "xapk", "apks", "aab"); add("application/x-7z-compressed", "7z", "cb7")
            add("application/vnd.rar", "rar", "cbr"); add("application/x-tar", "tar"); add("application/gzip", "gz", "tgz")
            add("application/x-bzip2", "bz2", "tbz2"); add("application/x-xz", "xz", "txz"); add("application/zstd", "zst")
            add("application/x-iso9660-image", "iso"); add("application/vnd.android.package-archive", "apk")
        }
    }

    internal class Entry(@JvmField val file: File, @JvmField val isDir: Boolean, @JvmField val size: Long, @JvmField val mtime: Long)

    private val directoryCache = LruCache<String, List<FileItem>>(32)
    @OptIn(ExperimentalCoroutinesApi::class)
    private val backgroundScanDispatcher = Dispatchers.IO.limitedParallelism(1)

    val rootStorageDirectory: File
        get() = runCatching {
            Environment.getExternalStorageDirectory()?.takeIf { it.exists() && it.canRead() } ?: context.filesDir
        }.getOrDefault(context.filesDir)

    suspend fun getStorageCapacity(): StorageStats = withContext(Dispatchers.IO) {
        val root = rootStorageDirectory
        val total = root.totalSpace
        val free = root.freeSpace
        StorageStats(totalBytes = total, freeBytes = free, usedBytes = (total - free).coerceAtLeast(0L))
    }

    private fun listEntries(dir: File, showHidden: Boolean): ArrayList<Entry>? {
        if (!dir.exists() || !dir.canRead()) return null
        val out = ArrayList<Entry>()
        val nioOk = runCatching {
            Files.newDirectoryStream(dir.toPath()).use { stream ->
                for (path in stream) {
                    if (!showHidden && path.fileName.toString().startsWith(".")) continue
                    val attrs = runCatching { Files.readAttributes(path, BasicFileAttributes::class.java) }.getOrElse {
                        runCatching { Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS) }.getOrNull() ?: continue
                    }
                    out += Entry(path.toFile(), attrs.isDirectory, if (attrs.isDirectory) 0L else attrs.size(), attrs.lastModifiedTime().toMillis())
                }
            }
        }.isSuccess
        if (nioOk) return out
        out.clear()
        return runCatching {
            val raw = dir.listFiles() ?: return null
            for (file in raw) {
                if (!showHidden && file.name.startsWith(".")) continue
                out += Entry(file, file.isDirectory, if (file.isDirectory) 0L else file.length(), file.lastModified())
            }
            out
        }.getOrNull()
    }

    private fun countChildren(dir: File): Int = runCatching {
        var n = 0
        Files.newDirectoryStream(dir.toPath()).use { for (ignored in it) n++ }
        n
    }.getOrDefault(0)

    private fun itemOf(e: Entry): FileItem =
        if (e.isDir) FileItem.fromAttrs(e.file, true, 0L, e.mtime, countChildren(e.file))
        else FileItem.fromAttrs(e.file, false, e.size, e.mtime)

    fun sortItems(items: List<FileItem>, sortMode: SortMode, sortOrder: SortOrder): List<FileItem> {
        if (items.size < 2) return items
        val (dirs, files) = items.partition { it.isDirectory }
        val byName = compareBy(String.CASE_INSENSITIVE_ORDER, FileItem::name)
        val base = when (sortMode) {
            SortMode.DEFAULT, SortMode.NAME -> byName
            SortMode.DATE -> compareBy<FileItem> { it.lastModified ?: 0L }.then(byName)
            SortMode.SIZE -> compareBy<FileItem> { it.size ?: 0L }.then(byName)
        }
        val cmp = if (sortOrder == SortOrder.ASCENDING) base else base.reversed()
        return dirs.sortedWith(cmp) + files.sortedWith(cmp)
    }

    private inline fun walkTree(
        root: File, job: Job?, showHidden: Boolean, maxDepth: Int,
        crossinline done: () -> Boolean, crossinline enter: (String, Int) -> Boolean, crossinline visit: (Entry) -> Unit
    ) {
        val visited = HashSet<File>().apply { add(runCatching { root.canonicalFile }.getOrElse { root.absoluteFile }) }
        val stack = ArrayDeque<Pair<File, Int>>().apply { addLast(root to 0) }
        while (stack.isNotEmpty()) {
            if ((job != null && !job.isActive) || done()) return
            val (dir, depth) = stack.removeLast()
            for (e in listEntries(dir, showHidden) ?: continue) {
                if ((job != null && !job.isActive) || done()) return
                visit(e)
                if (e.isDir && depth < maxDepth && enter(e.file.name, depth) && !Files.isSymbolicLink(e.file.toPath())) {
                    val canonical = runCatching { e.file.canonicalFile }.getOrElse { e.file.absoluteFile }
                    if (visited.add(canonical)) stack.addLast(e.file to (depth + 1))
                }
            }
        }
    }

    suspend fun listFiles(directory: File, showHidden: Boolean, sortMode: SortMode, sortOrder: SortOrder, useCache: Boolean = true): List<FileItem> =
        withContext(Dispatchers.IO) {
            val key = "${directory.absolutePath}:$showHidden"
            if (useCache) directoryCache.get(key)?.let { return@withContext sortItems(it, sortMode, sortOrder) }
            val items = listEntries(directory, showHidden)?.map(::itemOf) ?: return@withContext emptyList()
            directoryCache.put(key, items)
            sortItems(items, sortMode, sortOrder)
        }

    suspend fun searchFiles(
        startDir: File, query: String, recursive: Boolean = true, showHidden: Boolean = false,
        sortMode: SortMode = SortMode.NAME, sortOrder: SortOrder = SortOrder.ASCENDING, maxResults: Int = MAX_SCAN_RESULTS
    ): List<FileItem> = withContext(backgroundScanDispatcher) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return@withContext emptyList()
        val results = ArrayList<FileItem>()
        walkTree(startDir, coroutineContext[Job], showHidden, if (recursive) Int.MAX_VALUE else 0,
            done = { results.size >= maxResults },
            enter = { name, depth -> !(depth > 0 && name in SKIP_DIRS) },
            visit = { e -> if (e.file.name.contains(q, ignoreCase = true)) results += itemOf(e) }
        )
        sortItems(results, sortMode, sortOrder)
    }

    suspend fun getFilesByCategory(
        category: FileType, baseDir: File = rootStorageDirectory, showHidden: Boolean = false,
        sortMode: SortMode = SortMode.DATE, sortOrder: SortOrder = SortOrder.DESCENDING, maxResults: Int = MAX_SCAN_RESULTS
    ): List<FileItem> = withContext(backgroundScanDispatcher) {
        val results = ArrayList<FileItem>()
        walkTree(baseDir, coroutineContext[Job], showHidden, Int.MAX_VALUE,
            done = { results.size >= maxResults },
            enter = { name, depth -> !(depth > 0 && name in SKIP_DIRS) },
            visit = { e ->
                if (!e.isDir && determineFileType(e.file.name, e.file.extension.lowercase(), false) == category) {
                    results += FileItem.fromAttrs(e.file, false, e.size, e.mtime)
                }
            }
        )
        sortItems(results, sortMode, sortOrder)
    }

    suspend fun getStorageStats(maxDepth: Int = 2, maxEntries: Int = 1_200): StorageStats =
        withContext(backgroundScanDispatcher) {
            val cap = getStorageCapacity()
            var inspected = 0
            val totals = LongArray(FileType.entries.size)
            walkTree(rootStorageDirectory, coroutineContext[Job], false, maxDepth,
                done = { inspected >= maxEntries },
                enter = { name, depth -> !(depth > 0 && name in SKIP_DIRS) && ANALYSIS_SKIP_PREFIXES.none(name::startsWith) },
                visit = { e ->
                    inspected++
                    if (!e.isDir) totals[determineFileType(e.file.name, e.file.extension.lowercase(), false).ordinal] += e.size
                }
            )
            StorageStats(
                cap.totalBytes, cap.freeBytes, cap.usedBytes,
                imagesBytes = totals[FileType.IMAGE.ordinal], videosBytes = totals[FileType.VIDEO.ordinal],
                audioBytes = totals[FileType.AUDIO.ordinal], documentsBytes = totals[FileType.DOCUMENT.ordinal],
                archivesBytes = totals[FileType.ARCHIVE.ordinal], apkBytes = totals[FileType.APK.ordinal],
                othersBytes = totals[FileType.CODE.ordinal] + totals[FileType.OTHER.ordinal]
            )
        }

    fun invalidateDirectoryCache() = directoryCache.evictAll()

    fun isValidItemName(name: String): Boolean =
        name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }

    private fun isSameFile(a: File, b: File): Boolean =
        a.name.equals(b.name, ignoreCase = true) &&
            runCatching { a.exists() && b.exists() && Files.isSameFile(a.toPath(), b.toPath()) }.getOrDefault(false)

    private fun renameOnDisk(target: File, newFile: File): Boolean {
        if (!target.name.equals(newFile.name, ignoreCase = true) && target.renameTo(newFile)) return true
        val parent = newFile.parentFile ?: return false
        var temp = File(parent, ".${newFile.name}.rename-tmp")
        var idx = 1
        while (pathExists(temp)) temp = File(parent, ".${newFile.name}.rename-tmp-${idx++}")
        if (!target.renameTo(temp)) return false
        return if (temp.renameTo(newFile)) true else { temp.renameTo(target); false }
    }

    private suspend fun createItem(parentDir: File, rawName: String, isDir: Boolean): Result<File> =
        withContext(Dispatchers.IO) {
            val clean = rawName.trim()
            runCatching {
                val target = File(parentDir, clean)
                when {
                    !isValidItemName(clean) -> throw InvalidNameException()
                    pathExists(target) -> throw NameConflictException()
                    if (isDir) target.mkdirs() else target.createNewFile() -> { invalidateDirectoryCache(); target }
                    else -> throw Exception(if (isDir) "Failed to create folder" else "Failed to create file")
                }
            }
        }

    suspend fun createDirectory(parentDir: File, folderName: String) = createItem(parentDir, folderName, true)
    suspend fun createNewFile(parentDir: File, fileName: String) = createItem(parentDir, fileName, false)

    suspend fun rename(target: File, newName: String): Result<File> = withContext(Dispatchers.IO) {
        val clean = newName.trim()
        val parent = target.parentFile ?: return@withContext Result.failure(Exception("No parent directory"))
        runCatching {
            when {
                !isValidItemName(clean) -> throw InvalidNameException()
                clean == target.name -> target
                else -> {
                    val newFile = File(parent, clean)
                    when {
                        pathExists(newFile) && !isSameFile(target, newFile) -> throw NameConflictException()
                        renameOnDisk(target, newFile) -> { invalidateDirectoryCache(); newFile }
                        else -> throw Exception("Rename operation failed")
                    }
                }
            }
        }
    }

    suspend fun siblingNamesIn(dir: File): List<String> = withContext(Dispatchers.IO) {
        runCatching { dir.list()?.toList().orEmpty() }.getOrDefault(emptyList())
    }

    private fun deleteEntrySafely(target: File): Boolean = runCatching {
        val root = target.toPath()
        if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return@runCatching true
        if (Files.isSymbolicLink(root) || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return@runCatching Files.deleteIfExists(root)
        }
        Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.deleteIfExists(file); return FileVisitResult.CONTINUE
            }
            override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                Files.deleteIfExists(dir); return FileVisitResult.CONTINUE
            }
        })
        !Files.exists(root, LinkOption.NOFOLLOW_LINKS)
    }.getOrDefault(false)

    suspend fun deleteFiles(files: List<File>): Boolean = withContext(Dispatchers.IO) {
        val pruned = pruneNestedSources(files)
        pruned.forEach(::deleteEntrySafely)
        invalidateDirectoryCache()
        pruned.none(::pathExists)
    }

    suspend fun copyFiles(sources: List<File>, destinationDir: File) = transfer(sources, destinationDir, false)
    suspend fun moveFiles(sources: List<File>, destinationDir: File) = transfer(sources, destinationDir, true)

    private suspend fun transfer(sources: List<File>, destinationDir: File, move: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val pruned = pruneNestedSources(sources)
                val destPath = destinationDir.canonicalFile.toPath()
                if (pruned.any { !it.exists() || (it.isDirectory && destPath.startsWith(it.canonicalFile.toPath())) }) return@withContext false
                if (!destinationDir.isDirectory && !destinationDir.mkdirs()) return@withContext false
                for (src in pruned) {
                    if (move && src.parentFile?.canonicalFile == destinationDir.canonicalFile) continue
                    val dest = uniqueDest(destinationDir, src.name)
                    if (move && src.renameTo(dest)) continue
                    val destExisted = dest.exists()
                    if (src.isDirectory) {
                        if (!runCatching { src.copyRecursively(dest, overwrite = false) }.getOrDefault(false)) {
                            if (!destExisted) deleteEntrySafely(dest)
                            return@withContext false
                        }
                        if (move && !deleteEntrySafely(src)) return@withContext false
                    } else {
                        try { src.copyTo(dest, overwrite = false, bufferSize = COPY_BUFFER) }
                        catch (e: Exception) { if (!destExisted) runCatching { dest.delete() }; throw e }
                        if (move && !src.delete()) return@withContext false
                    }
                }
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            } finally {
                invalidateDirectoryCache()
            }
        }

    suspend fun resolveVideoDuration(file: File, mtime: Long): Long? = withContext(Dispatchers.IO) {
        val key = "${file.absolutePath}:$mtime"
        DURATION_CACHE.get(key)?.let { return@withContext it }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.times(1000)?.takeIf { it > 0 }?.also { DURATION_CACHE.put(key, it) }
        } catch (_: Exception) { null } finally { retriever.release() }
    }

    fun openFile(file: File) = launchViewIntent(file, false)
    fun openFileWithChooser(file: File) = launchViewIntent(file, true)

    private fun launchViewIntent(file: File, alwaysChooser: Boolean) {
        runCatching {
            if (file.extension.lowercase() == "apk" && !ensureApkInstallPermissionAllowed()) return
            val base = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(getFileUri(file), getMimeType(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            fun chooser() = runCatching {
                context.startActivity(Intent.createChooser(base, context.getString(R.string.chooser_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.onFailure { Toast.makeText(context, context.getString(R.string.apk_no_handler_toast), Toast.LENGTH_SHORT).show() }
            if (alwaysChooser) chooser() else try { context.startActivity(base) } catch (_: ActivityNotFoundException) { chooser() }
        }.onFailure { it.printStackTrace() }
    }

    private fun ensureApkInstallPermissionAllowed(): Boolean {
        if (context.packageManager.canRequestPackageInstalls()) return true
        return runCatching {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = "package:${context.packageName}".toUri(); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            Toast.makeText(context, context.getString(R.string.apk_unknown_sources_toast), Toast.LENGTH_LONG).show()
            false
        }.getOrDefault(false)
    }

    fun shareFiles(files: List<File>) {
        if (files.isEmpty()) return
        runCatching {
            val uris = files.map(::getFileUri)
            val intent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply { type = getMimeType(files.first()); putExtra(Intent.EXTRA_STREAM, uris.first()) }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)) }
            }.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, context.getString(R.string.chooser_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { it.printStackTrace() }
    }

    private fun getFileUri(file: File): Uri =
        runCatching { FileProvider.getUriForFile(context, "${context.packageName}.provider", file) }.getOrElse { Uri.fromFile(file) }

    fun getMimeType(file: File): String {
        if (isMultiPartZipName(file.name)) return "application/zip"
        val ext = file.extension.lowercase()
        return MIME_MAP[ext] ?: if (ext in VIDEO_EXTENSIONS) "video/*" else "*/*"
    }

    private fun pathExists(f: File): Boolean =
        f.exists() || runCatching { Files.exists(f.toPath(), LinkOption.NOFOLLOW_LINKS) }.getOrDefault(false)

    private fun uniqueDest(parent: File, originalName: String): File {
        var file = File(parent, originalName)
        if (!pathExists(file)) return file
        val dotfile = originalName.startsWith(".")
        val base = if (dotfile) originalName else file.nameWithoutExtension
        val ext = if (!dotfile && file.extension.isNotEmpty()) ".${file.extension}" else ""
        var count = 1
        while (pathExists(file)) file = File(parent, "${base}_${count++}$ext")
        return file
    }
}
