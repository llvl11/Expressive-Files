package com.baiel.expressivefiles.ui.components

import android.os.SystemClock
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.theme.*
import com.baiel.expressivefiles.viewmodel.*

enum class DialogActionType { NEW_FOLDER, NEW_FILE, DELETE_CONFIRM }

private val WarningAmberLight = Color(0xFF9A6A00)
private val WarningAmberDark = Color(0xFFFFC24B)

@Composable
fun Modifier.dialogEnterMotion(scaleFrom: Float = 0.96f): Modifier {
    val enter = remember(scaleFrom) { Animatable(scaleFrom) }
    LaunchedEffect(scaleFrom) { enter.animateTo(1f, tween(180)) }
    return graphicsLayer {
        scaleX = enter.value
        scaleY = enter.value
        val span = 1f - scaleFrom
        val progress = if (span <= 0f) 1f else ((enter.value - scaleFrom) / span).coerceIn(0f, 1f)
        alpha = 0.5f + 0.5f * progress
    }
}

@Composable
private fun rememberBufferedAction(key: Any?, nameError: NameError?): ((() -> Unit) -> Unit) {
    var lastAt by remember(key) { mutableLongStateOf(0L) }
    LaunchedEffect(nameError) { if (nameError != null) lastAt = 0L }
    return { action ->
        val now = SystemClock.elapsedRealtime()
        if (now - lastAt >= 500L) {
            lastAt = now
            action()
        }
    }
}

@Composable
private fun NameError?.toMessage(): String? = when (this) {
    null -> null
    NameError.EMPTY -> stringResource(R.string.rename_error_empty)
    NameError.INVALID -> stringResource(R.string.rename_error_invalid)
    NameError.EXISTS -> stringResource(R.string.rename_error_exists)
    NameError.FAILED -> stringResource(R.string.rename_error_failed)
}

@Composable
fun ChunkyDialogShell(
    onDismiss: () -> Unit,
    icon: ImageVector,
    iconBackgroundColor: Color,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    iconShape: Shape = ExpressiveRoundedShape,
    widthFraction: Float = 0.92f,
    confirmText: String,
    confirmIcon: ImageVector? = null,
    confirmEnabled: Boolean = true,
    onConfirm: () -> Unit,
    confirmBackgroundColor: Color = MaterialTheme.colorScheme.primary,
    confirmContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    cancelWeight: Float = 1f,
    confirmWeight: Float = 1.3f,
    cancelText: String = stringResource(R.string.dialog_cancel),
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        val shadow = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) 0.dp else 16.dp
        Surface(
            shape = ChunkyTileShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            shadowElevation = shadow,
            modifier = Modifier.fillMaxWidth(widthFraction).dialogEnterMotion()
        ) {
            Column(Modifier.padding(24.dp).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        CookieIconContainer(backgroundColor = iconBackgroundColor, size = 44.dp, shape = iconShape) {
                            Icon(icon, null, tint = iconTint, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                            if (subtitle != null) {
                                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    CloseIconButton(onClick = onDismiss)
                }
                Spacer(Modifier.height(20.dp))
                content()
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChunkyButton(
                        text = cancelText,
                        onClick = onDismiss,
                        backgroundColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(cancelWeight)
                    )
                    ChunkyButton(
                        text = confirmText,
                        onClick = onConfirm,
                        icon = confirmIcon,
                        backgroundColor = confirmBackgroundColor,
                        contentColor = confirmContentColor,
                        enabled = confirmEnabled,
                        modifier = Modifier.weight(confirmWeight)
                    )
                }
            }
        }
    }
}

@Composable
fun CursorScrollingTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholderText: String,
    focusRequester: FocusRequester,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
    initialSelection: TextRange? = null,
    fieldKey: Any? = null
) {
    var fieldValue by remember(fieldKey) { mutableStateOf(TextFieldValue(value, initialSelection ?: TextRange(value.length))) }
    LaunchedEffect(value, fieldKey) { if (value != fieldValue.text) fieldValue = fieldValue.copy(text = value) }
    val interactionSource = remember(fieldKey) { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    LaunchedEffect(fieldKey) { runCatching { focusRequester.requestFocus() } }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = ExpressiveRoundedShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (isFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
            val fieldWidth = maxWidth
            Box(Modifier.fillMaxWidth()) {
                if (fieldValue.text.isEmpty()) {
                    Text(placeholderText, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), maxLines = 1)
                }
                BasicTextField(
                    value = fieldValue,
                    onValueChange = { fieldValue = it; onValueChange(it.text) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    singleLine = true,
                    maxLines = 1,
                    keyboardOptions = keyboardOptions,
                    keyboardActions = keyboardActions,
                    interactionSource = interactionSource,
                    modifier = Modifier.width(fieldWidth).focusRequester(focusRequester)
                )
            }
        }
    }
}

@Composable
fun NewItemDialog(
    viewModel: FileViewModel,
    type: DialogActionType,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val pendingItems by viewModel.pendingDeleteItems.collectAsStateWithLifecycle()
    val nameError by viewModel.nameError.collectAsStateWithLifecycle()
    val nameErrorText = nameError.toMessage()
    var textValue by remember(type) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val buffered = rememberBufferedAction(type, nameError)
    val isDelete = type == DialogActionType.DELETE_CONFIRM

    if (!isDelete) {
        LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() }; keyboard?.show() }
    }

    val icon = when (type) {
        DialogActionType.NEW_FOLDER -> Icons.Rounded.CreateNewFolder
        DialogActionType.NEW_FILE -> Icons.AutoMirrored.Rounded.NoteAdd
        DialogActionType.DELETE_CONFIRM -> Icons.Rounded.Delete
    }
    val title = stringResource(
        when (type) {
            DialogActionType.NEW_FOLDER -> R.string.new_folder_title
            DialogActionType.NEW_FILE -> R.string.new_file_title
            DialogActionType.DELETE_CONFIRM -> R.string.delete_confirm_title
        }
    )

    ChunkyDialogShell(
        onDismiss = { buffered(onDismiss) },
        icon = icon,
        iconBackgroundColor = if (isDelete) MaterialTheme.colorScheme.error else FolderColor,
        iconTint = if (isDelete) MaterialTheme.colorScheme.error else FolderColor,
        title = title,
        widthFraction = if (isDelete) 0.95f else 0.92f,
        confirmText = stringResource(if (isDelete) R.string.dialog_delete else R.string.dialog_create),
        confirmEnabled = isDelete || textValue.isNotBlank(),
        onConfirm = { if (isDelete || textValue.isNotBlank()) buffered { onConfirm(textValue.trim()) } },
        confirmBackgroundColor = if (isDelete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        confirmContentColor = if (isDelete) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
        confirmWeight = if (isDelete) 1.5f else 1.3f
    ) {
        if (isDelete) {
            val message = when (pendingItems.size) {
                0 -> pluralStringResource(R.plurals.delete_many_message, 0, 0)
                1 -> stringResource(R.string.delete_single_message, pendingItems.first().name)
                else -> pluralStringResource(R.plurals.delete_many_message, pendingItems.size, pendingItems.size)
            }
            Text(message, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
        } else {
            CursorScrollingTextField(
                value = textValue,
                onValueChange = { textValue = it; if (nameError != null) viewModel.clearNameError() },
                placeholderText = stringResource(if (type == DialogActionType.NEW_FOLDER) R.string.new_folder_placeholder else R.string.new_file_placeholder),
                focusRequester = focusRequester,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (textValue.isNotBlank()) buffered { onConfirm(textValue.trim()) } })
            )
            if (nameErrorText != null) {
                Spacer(Modifier.height(8.dp))
                Text(nameErrorText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
fun RenameDialog(
    viewModel: FileViewModel,
    item: FileItem,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val siblingNames by viewModel.renameSiblingNames.collectAsStateWithLifecycle()
    val nameError by viewModel.nameError.collectAsStateWithLifecycle()
    var text by remember(item.path) { mutableStateOf(item.name) }
    var everEdited by remember(item.path) { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val validation = validateNewName(text, item.name, item.isDirectory, siblingNames)
    val canConfirm = validation.rejection == null
    val buffered = rememberBufferedAction(item.path, nameError)
    fun confirmIfValid() { if (canConfirm) buffered { onConfirm(validation.trimmedName) } }

    LaunchedEffect(item.path) { runCatching { focusRequester.requestFocus() }; keyboard?.show() }

    ChunkyDialogShell(
        onDismiss = { buffered(onDismiss) },
        icon = Icons.Rounded.DriveFileRenameOutline,
        iconBackgroundColor = FolderColor,
        iconTint = FolderColor,
        title = stringResource(R.string.rename_title),
        subtitle = item.file.parent,
        confirmText = stringResource(R.string.dialog_rename),
        confirmEnabled = canConfirm,
        onConfirm = ::confirmIfValid
    ) {
        val initialSelection = remember(item.path) {
            val dot = if (item.isDirectory) -1 else item.name.lastIndexOf('.')
            if (dot > 0) TextRange(0, dot) else TextRange(0, item.name.length)
        }
        CursorScrollingTextField(
            value = text,
            onValueChange = { text = it; everEdited = true; if (nameError != null) viewModel.clearNameError() },
            placeholderText = stringResource(R.string.rename_placeholder),
            focusRequester = focusRequester,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { confirmIfValid() }),
            initialSelection = initialSelection,
            fieldKey = item.path
        )
        val serverErr = nameError.toMessage()
        val liveErr = when (validation.rejection) {
            RenameRejection.EMPTY -> stringResource(R.string.rename_error_empty)
            RenameRejection.INVALID_CHARACTERS -> stringResource(R.string.rename_error_invalid)
            RenameRejection.RESERVED_NAME -> stringResource(R.string.rename_error_reserved)
            RenameRejection.UNCHANGED -> stringResource(R.string.rename_hint_unchanged)
            RenameRejection.NAME_TAKEN -> stringResource(R.string.rename_error_exists)
            null -> null
        }
        val supporting = when {
            serverErr != null -> serverErr
            !everEdited -> null
            liveErr != null -> liveErr
            validation.extensionChanged -> stringResource(R.string.rename_warning_extension)
            else -> null
        }
        if (supporting != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = when {
                    serverErr != null -> MaterialTheme.colorScheme.error
                    validation.rejection == RenameRejection.UNCHANGED -> MaterialTheme.colorScheme.onSurfaceVariant
                    validation.rejection != null -> MaterialTheme.colorScheme.error
                    MaterialTheme.colorScheme.background.luminance() < 0.5f -> WarningAmberDark
                    else -> WarningAmberLight
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun CreateArchiveDialog(
    viewModel: FileViewModel,
    selectedFiles: List<FileItem>,
    defaultFormat: ArchiveType,
    onDismiss: () -> Unit,
    onCompress: (name: String, format: ArchiveType) -> Unit
) {
    val initialName = if (selectedFiles.size == 1) {
        val first = selectedFiles.first()
        val dot = if (first.isDirectory) -1 else first.name.lastIndexOf('.')
        (if (dot > 0) first.name.substring(0, dot) else first.name) + "_archive"
    } else {
        val parent = selectedFiles.firstOrNull()?.file?.parentFile?.name?.takeIf { it.isNotBlank() && it != "/" }
        if (parent != null) "${parent}_archive" else "archive"
    }
    val nameError by viewModel.nameError.collectAsStateWithLifecycle()
    val nameErrorText = nameError.toMessage()
    var archiveName by remember { mutableStateOf(initialName) }
    var selectedFormat by remember { mutableStateOf(if (defaultFormat.canCreate) defaultFormat else ArchiveType.ZIP) }
    val buffered = rememberBufferedAction(Unit, nameError)

    ChunkyDialogShell(
        onDismiss = { buffered(onDismiss) },
        icon = Icons.Rounded.FolderZip,
        iconBackgroundColor = ArchiveZipColor,
        iconTint = ArchiveZipColor,
        iconShape = ChunkyIconShape,
        title = stringResource(R.string.archive_create_title),
        subtitle = pluralStringResource(R.plurals.archive_items_selected, selectedFiles.size, selectedFiles.size),
        widthFraction = 0.98f,
        confirmText = stringResource(R.string.archive_compress),
        confirmIcon = Icons.Rounded.Archive,
        confirmEnabled = archiveName.isNotBlank(),
        onConfirm = { if (archiveName.isNotBlank()) buffered { onCompress(archiveName.trim(), selectedFormat) } },
        cancelWeight = 1.3f,
        confirmWeight = 2f
    ) {
        Text(stringResource(R.string.archive_name_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = archiveName,
            onValueChange = { archiveName = it; if (nameError != null) viewModel.clearNameError() },
            singleLine = true,
            isError = nameError != null,
            supportingText = nameErrorText?.let { { Text(it) } },
            shape = ExpressiveRoundedShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            ),
            trailingIcon = {
                Text(".${selectedFormat.extension}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 12.dp))
            },
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (archiveName.isNotBlank()) buffered { onCompress(archiveName.trim(), selectedFormat) } })
        )
        Spacer(Modifier.height(20.dp))
        Text(stringResource(R.string.archive_format_label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        SegmentedPillRow(
            options = CREATABLE_ARCHIVE_FORMATS,
            label = { it.label },
            isSelected = { selectedFormat == it },
            onSelect = { selectedFormat = it; if (nameError != null) viewModel.clearNameError() },
            unselectedColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    }
}
