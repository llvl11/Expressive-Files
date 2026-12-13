@file:Suppress("SpellCheckingInspection")

package com.baiel.expressivefiles.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import coil.request.*
import coil.size.Precision
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.theme.*
import com.baiel.expressivefiles.util.DirectVideoDecoderFactory
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.*
import kotlin.math.*

fun getFileIconAndColor(item: FileItem, themedFolderColor: Color? = null): Pair<ImageVector, Color> {
    if (item.isDirectory) return Icons.Rounded.Folder to (themedFolderColor ?: FolderColor)
    return when (item.fileType) {
        FileType.ARCHIVE -> when (item.archiveType) {
            ArchiveType.SEVEN_Z -> Icons.Rounded.Archive to Archive7zColor
            ArchiveType.TAR, ArchiveType.TAR_GZ -> Icons.Rounded.Unarchive to ArchiveTarColor
            ArchiveType.RAR -> Icons.Rounded.Archive to ArchiveRarColor
            else -> Icons.Rounded.FolderZip to ArchiveZipColor
        }
        FileType.IMAGE -> fileTypeIcon(FileType.IMAGE) to ImageColor
        FileType.VIDEO -> fileTypeIcon(FileType.VIDEO) to VideoColor
        FileType.AUDIO -> fileTypeIcon(FileType.AUDIO) to AudioColor
        FileType.DOCUMENT -> fileTypeIcon(FileType.DOCUMENT) to DocumentColor
        FileType.CODE -> fileTypeIcon(FileType.CODE) to CodeColor
        FileType.APK -> fileTypeIcon(FileType.APK) to ApkColor
        else -> fileTypeIcon(FileType.OTHER) to OtherFileColor
    }
}

fun fileTypeIcon(type: FileType): ImageVector = when (type) {
    FileType.FOLDER -> Icons.Rounded.Folder
    FileType.ARCHIVE -> Icons.Rounded.FolderZip
    FileType.IMAGE -> Icons.Rounded.Image
    FileType.VIDEO -> Icons.Rounded.Movie
    FileType.AUDIO -> Icons.Rounded.Audiotrack
    FileType.DOCUMENT -> Icons.Rounded.Description
    FileType.CODE -> Icons.Rounded.Code
    FileType.APK -> Icons.Rounded.Android
    FileType.OTHER -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

fun formatFileSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    if (safe < 1024) return "$safe B"
    val exp = (ln(safe.toDouble()) / ln(1024.0)).toInt().coerceIn(1, 6)
    return String.format(Locale.getDefault(), "%.1f %sB", safe / 1024.0.pow(exp.toDouble()), "KMGTPE"[exp - 1])
}

const val DATE_LOADING_SENTINEL = "Loading..."

@Volatile private var sharedDateFmt: Pair<Locale, DateTimeFormatter>? = null

fun formatDate(timestamp: Long?): String {
    if (timestamp == null || timestamp <= 0) return DATE_LOADING_SENTINEL
    val locale = Locale.getDefault()
    val fmt = sharedDateFmt?.takeIf { it.first == locale }?.second
        ?: DateTimeFormatter.ofPattern("MMM d, yyyy  h:mm a", locale).also { sharedDateFmt = locale to it }
    return fmt.format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))
}

val CREATABLE_ARCHIVE_FORMATS = listOf(ArchiveType.ZIP, ArchiveType.SEVEN_Z, ArchiveType.TAR_GZ, ArchiveType.TAR)

private fun thumbnailData(item: FileItem): File? = when (item.fileType) {
    FileType.IMAGE, FileType.VIDEO -> item.file
    FileType.APK -> item.file.takeIf { it.extension.equals("apk", ignoreCase = true) }
    else -> null
}

private fun FileItem.readableArchiveLabel(): String? =
    archiveType?.takeIf { fileType == FileType.ARCHIVE && it != ArchiveType.OTHER }?.label

@Composable
private fun rememberIconTint(item: FileItem): Pair<ImageVector, Color> {
    val folderColor = MaterialTheme.colorScheme.primary
    return remember(item.fileType, item.archiveType, folderColor) { getFileIconAndColor(item, folderColor) }
}

private class CardGestures(val click: () -> Unit, val longClick: () -> Unit)

@Composable
private fun rememberCardGestures(onClick: () -> Unit, onLongClick: () -> Unit): CardGestures {
    val view = LocalView.current
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    return remember {
        CardGestures(
            click = { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); click() },
            longClick = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); longClick() }
        )
    }
}

@Composable
private fun rememberMetaSizeText(item: FileItem): String {
    val empty = stringResource(R.string.list_empty_dir)
    val unknown = stringResource(R.string.list_size_unknown)
    return if (item.isDirectory) {
        item.childCount?.let { pluralStringResource(R.plurals.list_items_suffix, it, it) } ?: empty
    } else {
        remember(item.size, unknown) { item.size?.let(::formatFileSize) ?: unknown }
    }
}

@Composable
private fun rememberMetaDateText(item: FileItem): String {
    val loading = stringResource(R.string.list_date_loading)
    return remember(item.lastModified, loading) {
        formatDate(item.lastModified).takeUnless { it == DATE_LOADING_SENTINEL } ?: loading
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCardSurface(
    isSelected: Boolean,
    gestures: CardGestures,
    modifier: Modifier,
    expressive: Boolean = false,
    content: @Composable () -> Unit
) {
    val shape: Shape = osCardShape(expressive)
    val shadow by animateDpAsState(if (isSelected) (if (expressive) 4.dp else 3.dp) else (if (expressive) 2.dp else 1.dp), label = "card_shadow")
    Surface(
        modifier = modifier.fillMaxWidth().clip(shape).combinedClickable(onClick = gestures.click, onLongClick = gestures.longClick),
        shape = shape,
        color = if (isSelected) lerp(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.surface, if (expressive) 0.25f else 0.3f)
        else MaterialTheme.colorScheme.surface,
        border = if (isSelected) BorderStroke(if (expressive) 2.dp else 1.dp, MaterialTheme.colorScheme.primary) else null,
        shadowElevation = shadow,
        content = content
    )
}

private val Corner16Shape = RoundedCornerShape(16.dp)
private val Corner20Shape = RoundedCornerShape(20.dp)
private val Corner24Shape = RoundedCornerShape(24.dp)

private fun cornerShape(corner: Dp): Shape = when (corner) {
    16.dp -> Corner16Shape
    20.dp -> Corner20Shape
    24.dp -> Corner24Shape
    else -> RoundedCornerShape(corner)
}

@Composable
private fun FileVisual(
    item: FileItem,
    icon: ImageVector,
    color: Color,
    boxSize: Dp,
    corner: Dp,
    iconSize: Dp,
    decodeSizePx: Int,
    modifier: Modifier = Modifier
) {
    val shape = cornerShape(corner)
    if (thumbnailData(item) != null) {
        val context = LocalContext.current
        val request = remember(item.path, item.lastModified, decodeSizePx, item.duration) {
            val frameMicros = if (item.fileType != FileType.VIDEO) 0L else (item.duration?.div(2) ?: 1_000_000L)
            ImageRequest.Builder(context)
                .data(item.file)
                .size(decodeSizePx * 2)
                .precision(Precision.INEXACT)
                .crossfade(120)
                .apply {
                    if (item.fileType == FileType.VIDEO) {
                        videoFrameMicros(frameMicros)
                        decoderFactory(DirectVideoDecoderFactory)
                    }
                }
                .build()
        }
        val boxMod = if (modifier === Modifier) Modifier.size(boxSize) else modifier
        Box(boxMod.clip(shape).background(color.copy(alpha = 0.16f))) {
            Icon(icon, null, tint = color.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.Center).size(36.dp))
            AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    } else {
        CookieIconContainer(backgroundColor = color, size = boxSize, shape = shape) {
            Icon(icon, null, tint = color, modifier = Modifier.size(iconSize))
        }
    }
}

@Composable
private fun SelectionCheckbox(isSelected: Boolean, onTap: () -> Unit) = Checkbox(
    checked = isSelected,
    onCheckedChange = { onTap() },
    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary, checkmarkColor = MaterialTheme.colorScheme.onPrimary)
)

@Composable
private fun FileMetaRow(item: FileItem, spacing: Dp, dateSize: TextUnit = TextUnit.Unspecified) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
        Text(rememberMetaSizeText(item), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("•", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        Text(
            text = rememberMetaDateText(item),
            style = MaterialTheme.typography.bodySmall,
            fontSize = dateSize,
            color = MaterialTheme.colorScheme.outline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

@Composable
fun FileListCard(
    item: FileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    isSelectionMode: Boolean,
    modifier: Modifier = Modifier,
    showParentPath: Boolean = false
) {
    val (icon, color) = rememberIconTint(item)
    val gestures = rememberCardGestures(onClick, onLongClick)
    FileCardSurface(isSelected, gestures, modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            FileVisual(item, icon, color, boxSize = 48.dp, corner = 16.dp, iconSize = 24.dp, decodeSizePx = 64)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.readableArchiveLabel()?.let {
                        Spacer(Modifier.width(6.dp))
                        CookieBadge(it, backgroundColor = color.copy(alpha = 0.15f), contentColor = color)
                    }
                }
                Spacer(Modifier.height(2.dp))
                FileMetaRow(item, spacing = 8.dp)
                if (showParentPath) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.file.parentFile?.absolutePath ?: item.path.substringBeforeLast('/', "/"),
                        style = MaterialTheme.typography.labelSmall, fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isSelectionMode) {
                SelectionCheckbox(isSelected, gestures.click)
            } else {
                ChunkyIconButton(
                    icon = Icons.Rounded.MoreVert, onClick = onMoreClick, size = 36.dp, shape = PillShape,
                    backgroundColor = Color.Transparent, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
fun FileGridCard(
    item: FileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    isSelectionMode: Boolean,
    modifier: Modifier = Modifier
) {
    val (icon, color) = rememberIconTint(item)
    val gestures = rememberCardGestures(onClick, onLongClick)
    FileCardSurface(isSelected, gestures, modifier) {
        Box(Modifier.padding(12.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                FileVisual(item, icon, color, boxSize = 68.dp, corner = 20.dp, iconSize = 34.dp, decodeSizePx = 88)
                Spacer(Modifier.height(10.dp))
                Text(
                    item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    rememberMetaSizeText(item), style = MaterialTheme.typography.bodySmall, fontSize = 11.sp,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelectionMode) {
                Box(Modifier.align(Alignment.TopEnd)) { SelectionCheckbox(isSelected, gestures.click) }
            } else item.readableArchiveLabel()?.let {
                Box(Modifier.align(Alignment.TopEnd)) { CookieBadge(it, backgroundColor = color.copy(alpha = 0.15f), contentColor = color) }
            }
        }
    }
}

@Composable
fun FileExpressiveCard(
    item: FileItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    isSelectionMode: Boolean,
    modifier: Modifier = Modifier
) {
    val (icon, color) = rememberIconTint(item)
    val gestures = rememberCardGestures(onClick, onLongClick)
    FileCardSurface(isSelected, gestures, modifier, expressive = true) {
        Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(115.dp).background(color.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                FileVisual(
                    item, icon, color, boxSize = 60.dp, corner = if (thumbnailData(item) != null) 24.dp else 20.dp,
                    iconSize = 32.dp, decodeSizePx = 144, modifier = Modifier.fillMaxWidth().height(115.dp)
                )
                if (isSelectionMode) {
                    Box(Modifier.align(Alignment.TopStart).padding(8.dp)) { SelectionCheckbox(isSelected, gestures.click) }
                }
                item.readableArchiveLabel()?.let {
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        CookieBadge(it, backgroundColor = color.copy(alpha = 0.15f), contentColor = color)
                    }
                } ?: if (item.isDirectory) {
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                        CookieBadge(stringResource(R.string.badge_folder), backgroundColor = color.copy(alpha = 0.18f), contentColor = color)
                    }
                } else Unit
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!isSelectionMode) {
                        ChunkyIconButton(
                            icon = Icons.Rounded.MoreVert, onClick = onMoreClick, size = 32.dp, shape = PillShape,
                            backgroundColor = Color.Transparent, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                FileMetaRow(item, spacing = 6.dp, dateSize = 10.sp)
            }
        }
    }
}
