package com.baiel.expressivefiles.model

import androidx.compose.runtime.Immutable
import java.io.File
import java.io.Serializable

enum class FileType { FOLDER, ARCHIVE, IMAGE, VIDEO, AUDIO, DOCUMENT, CODE, APK, OTHER }

internal val SPLIT_ZIP_PART_REGEX = Regex("^(.+)\\.z(\\d{2,})$", RegexOption.IGNORE_CASE)
internal val CONCAT_ZIP_PART_REGEX = Regex("^(.+\\.zip)\\.(\\d{2,})$", RegexOption.IGNORE_CASE)

internal fun isMultiPartZipName(name: String): Boolean =
    (SPLIT_ZIP_PART_REGEX.matchEntire(name) ?: CONCAT_ZIP_PART_REGEX.matchEntire(name))
        ?.groupValues?.get(2)?.toIntOrNull()?.let { it >= 1 } == true

enum class ArchiveType(val extension: String, val canCreate: Boolean) {
    ZIP("zip", true),
    SEVEN_Z("7z", true),
    TAR("tar", true),
    TAR_GZ("tar.gz", true),
    RAR("rar", false),
    OTHER("", false);

    companion object {
        fun fromFileName(name: String): ArchiveType {
            val lower = name.lowercase()
            return when {
                lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> TAR_GZ
                lower.endsWith(".zip") || lower.endsWith(".jar") || lower.endsWith(".cbz") ||
                    isMultiPartZipName(name) -> ZIP
                lower.endsWith(".7z") || lower.endsWith(".cb7") -> SEVEN_Z
                lower.endsWith(".tar") || lower.endsWith(".tar.bz2") || lower.endsWith(".tbz2") ||
                    lower.endsWith(".tar.xz") || lower.endsWith(".txz") -> TAR
                lower.endsWith(".rar") || lower.endsWith(".cbr") -> RAR
                else -> OTHER
            }
        }
    }
}

val ArchiveType.label: String
    get() = when (this) {
        ArchiveType.ZIP -> "ZIP"
        ArchiveType.SEVEN_Z -> "7Z"
        ArchiveType.TAR -> "TAR"
        ArchiveType.TAR_GZ -> "TAR.GZ"
        ArchiveType.RAR -> "RAR"
        ArchiveType.OTHER -> ""
    }

@Immutable
data class FileItem(
    val file: File,
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long? = null,
    val lastModified: Long? = null,
    val isHidden: Boolean,
    val extension: String,
    val fileType: FileType,
    val archiveType: ArchiveType? = null,
    val childCount: Int? = null,
    val duration: Long? = null
) : Serializable {
    companion object {
        fun fromAttrs(
            file: File,
            isDir: Boolean,
            size: Long,
            mtime: Long,
            childCount: Int? = null,
            duration: Long? = null
        ): FileItem {
            val name = file.name
            val extension = if (isDir) "" else file.extension.lowercase()
            val type = determineFileType(name, extension, isDir)
            return FileItem(
                file = file,
                name = name,
                path = file.absolutePath,
                isDirectory = isDir,
                size = if (isDir) null else size,
                lastModified = mtime,
                isHidden = name.startsWith("."),
                extension = extension,
                fileType = type,
                archiveType = if (type == FileType.ARCHIVE) ArchiveType.fromFileName(name) else null,
                childCount = childCount,
                duration = duration
            )
        }
    }
}

val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "wmv", "3gp", "m4v", "mpg", "mpeg", "mts", "m2ts")
private val archiveExtensions = setOf("zip", "7z", "rar", "tar", "gz", "bz2", "xz", "zst", "cbz", "cbr", "cb7", "iso", "jar", "tbz2", "txz")
private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic", "avif")
private val audioExtensions = setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "wma")
private val documentExtensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "md", "csv", "rtf")
private val codeExtensions = setOf("kt", "java", "py", "js", "ts", "html", "css", "xml", "json", "c", "cpp", "h", "sh", "rs", "go", "sql", "yaml", "yml", "gradle", "properties")
private val apkExtensions = setOf("apk", "aab", "xapk", "apks")

fun determineFileType(name: String, extension: String, isDirectory: Boolean): FileType {
    if (isDirectory) return FileType.FOLDER
    val lowerName = name.lowercase()
    return when {
        lowerName.endsWith(".tar.gz") || lowerName.endsWith(".tgz") || isMultiPartZipName(name) -> FileType.ARCHIVE
        extension in archiveExtensions -> FileType.ARCHIVE
        extension in imageExtensions -> FileType.IMAGE
        extension in VIDEO_EXTENSIONS -> FileType.VIDEO
        extension in audioExtensions -> FileType.AUDIO
        extension in documentExtensions -> FileType.DOCUMENT
        extension in codeExtensions -> FileType.CODE
        extension in apkExtensions -> FileType.APK
        else -> FileType.OTHER
    }
}

fun archiveEntryFileType(name: String, isDirectory: Boolean): FileType =
    determineFileType(name, name.substringAfterLast('.', "").lowercase(), isDirectory)

data class ArchiveEntryItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val compressedSize: Long,
    val lastModified: Long,
    val crc: Long = 0L
) : Serializable

enum class SortMode { DEFAULT, NAME, DATE, SIZE }
enum class SortOrder { ASCENDING, DESCENDING }
enum class ViewMode { GRID, LIST, EXPRESSIVE_CARDS }
enum class AppThemeMode { SYSTEM, LIGHT, DARK }

enum class AppColorPalette(val title: String) {
    DYNAMIC("Dynamic Material You"),
    VIBRANT("Vibrant Palette"),
    NEON_VIOLET("Neon Violet"),
    CYBER_TEAL("Cyber Teal"),
    SUNSET_CORAL("Sunset Coral"),
    EMERALD_MINT("Emerald Mint"),
    CITRUS_SUN("Citrus Gold")
}

enum class AppLanguage(val tag: String, val title: String) {
    RUSSIAN("ru", "Русский"),
    ENGLISH("en", "English");

    companion object {
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: RUSSIAN
    }
}

data class AppSettings(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val colorPalette: AppColorPalette = AppColorPalette.DYNAMIC,
    val pitchBlack: Boolean = false,
    val showHiddenFiles: Boolean = false,
    val showStorageOverview: Boolean = true,
    val storageOverviewCollapsed: Boolean = false,
    val sortMode: SortMode = SortMode.DEFAULT,
    val sortOrder: SortOrder = SortOrder.ASCENDING,
    val viewMode: ViewMode = ViewMode.LIST,
    val defaultArchiveType: ArchiveType = ArchiveType.ZIP,
    val autoCreateExtractFolder: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.RUSSIAN
)

data class ArchiveProgress(
    val operation: String = "",
    val currentFileName: String = "",
    val filesProcessed: Int = 0,
    val totalFiles: Int = 0,
    val bytesProcessed: Long = 0L,
    val totalBytes: Long = 0L,
    val isIndeterminate: Boolean = false,
    val isComplete: Boolean = false,
    val error: String? = null,
    val targetFile: File? = null,
    val skippedExisting: Int = 0
) {
    val progressFloat: Float
        get() = when {
            totalFiles > 0 -> (filesProcessed.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
            totalBytes > 0 -> (bytesProcessed.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class StorageStats(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val imagesBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val documentsBytes: Long = 0L,
    val archivesBytes: Long = 0L,
    val apkBytes: Long = 0L,
    val othersBytes: Long = 0L
)

enum class ClipboardAction { COPY, CUT }

data class ClipboardState(
    val items: List<FileItem> = emptyList(),
    val action: ClipboardAction = ClipboardAction.COPY
)

enum class RenameRejection { EMPTY, INVALID_CHARACTERS, RESERVED_NAME, UNCHANGED, NAME_TAKEN }

data class RenameValidation(
    val rejection: RenameRejection?,
    val trimmedName: String,
    val extensionChanged: Boolean
)

fun fileExtensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

fun validateNewName(
    rawName: String,
    currentName: String,
    isDirectory: Boolean,
    siblingNamesLowercase: Set<String>
): RenameValidation {
    val trimmed = rawName.trim()
    val rejection = when {
        trimmed.isEmpty() -> RenameRejection.EMPTY
        trimmed.any { it == '/' || it == '\\' || it == '\u0000' } -> RenameRejection.INVALID_CHARACTERS
        trimmed == "." || trimmed == ".." -> RenameRejection.RESERVED_NAME
        trimmed == currentName -> RenameRejection.UNCHANGED
        trimmed.lowercase() in siblingNamesLowercase -> RenameRejection.NAME_TAKEN
        else -> null
    }
    return RenameValidation(
        rejection = rejection,
        trimmedName = trimmed,
        extensionChanged = rejection == null && !isDirectory &&
            fileExtensionOf(trimmed) != fileExtensionOf(currentName)
    )
}
