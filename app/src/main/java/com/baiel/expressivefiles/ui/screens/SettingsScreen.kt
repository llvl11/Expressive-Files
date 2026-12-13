package com.baiel.expressivefiles.ui.screens

import android.app.Activity
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.components.*
import com.baiel.expressivefiles.ui.theme.*
import com.baiel.expressivefiles.viewmodel.FileViewModel
import dev.chrisbanes.haze.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: FileViewModel, onNavigateBack: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var palettesExpanded by remember { mutableStateOf(false) }
    val hazeState = rememberHazeState()
    val glassTint = frostedGlassTint(darkAlpha = 0.32f, lightAlpha = 0.28f)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black) },
                navigationIcon = {
                    ChunkyIconButton(Icons.AutoMirrored.Rounded.ArrowBack, onNavigateBack, Modifier.padding(start = 8.dp), stringResource(R.string.breadcrumb_back), size = 40.dp)
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                modifier = Modifier.frostedGlass(hazeState, glassTint, blur = 8.dp, shape = null)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            SettingsSectionHeader(stringResource(R.string.settings_section_appearance), Icons.Rounded.ColorLens)
            SettingsTile {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(ChunkyTileShape).clickable { palettesExpanded = !palettesExpanded },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(stringResource(R.string.settings_color_palette_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Icon(if (palettesExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                AnimatedVisibility(palettesExpanded, enter = expandVertically(), exit = shrinkVertically()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                        AppColorPalette.entries.forEach { palette ->
                            val selected = settings.colorPalette == palette
                            Surface(
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = ChunkyTileShape,
                                modifier = Modifier.fillMaxWidth().clip(ChunkyTileShape).clickable { viewModel.updateColorPalette(palette) }
                            ) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        palette.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (selected) FontWeight.Black else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                    )
                                    if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
            }

            SettingsTile {
                val context = LocalContext.current
                Text(stringResource(R.string.settings_language_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(12.dp))
                SegmentedPillRow(
                    options = AppLanguage.entries.toList(),
                    label = { it.title },
                    isSelected = { settings.appLanguage == it },
                    onSelect = { lang ->
                        if (settings.appLanguage != lang) {
                            viewModel.updateAppLanguage(lang.tag)
                            (context as? Activity)?.recreate()
                        }
                    },
                    height = 40.dp
                )
                SettingsDivider()
                Text(stringResource(R.string.settings_theme_mode_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(12.dp))
                val themeLabels = mapOf(
                    AppThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                    AppThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                    AppThemeMode.DARK to stringResource(R.string.settings_theme_dark)
                )
                SegmentedPillRow(AppThemeMode.entries.toList(), { themeLabels.getValue(it) }, { settings.themeMode == it }, viewModel::updateThemeMode)
                if (settings.themeMode != AppThemeMode.LIGHT) {
                    SettingsDivider()
                    ToggleRow(stringResource(R.string.settings_pitch_black_title), stringResource(R.string.settings_pitch_black_subtitle), settings.pitchBlack, viewModel::updatePitchBlack)
                }
            }

            SettingsSectionHeader(stringResource(R.string.settings_section_files), Icons.Rounded.Visibility)
            SettingsTile {
                ToggleRow(stringResource(R.string.settings_storage_overview_title), stringResource(R.string.settings_storage_overview_subtitle), settings.showStorageOverview) { viewModel.toggleShowStorageOverview() }
                SettingsDivider()
                ToggleRow(stringResource(R.string.settings_hidden_files_title), stringResource(R.string.settings_hidden_files_subtitle), settings.showHiddenFiles) { viewModel.toggleShowHiddenFiles() }
                SettingsDivider()
                Text(stringResource(R.string.settings_view_mode_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                val viewLabels = mapOf(
                    ViewMode.LIST to stringResource(R.string.settings_view_list),
                    ViewMode.GRID to stringResource(R.string.settings_view_grid),
                    ViewMode.EXPRESSIVE_CARDS to stringResource(R.string.settings_view_cards)
                )
                SegmentedPillRow(ViewMode.entries.toList(), { viewLabels.getValue(it) }, { settings.viewMode == it }, viewModel::updateViewMode, height = 40.dp)
            }

            SettingsSectionHeader(stringResource(R.string.settings_section_archive), Icons.Rounded.Archive)
            SettingsTile {
                ToggleRow(stringResource(R.string.settings_extract_subfolder_title), stringResource(R.string.settings_extract_subfolder_subtitle), settings.autoCreateExtractFolder, viewModel::updateAutoCreateExtractFolder)
                SettingsDivider()
                Text(stringResource(R.string.settings_default_format_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(8.dp))
                SegmentedPillRow(CREATABLE_ARCHIVE_FORMATS, { it.label }, { settings.defaultArchiveType == it }, viewModel::updateDefaultArchiveType, height = 40.dp, fontSize = 11.sp)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SettingsDivider() = HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))

@Composable
private fun SettingsTile(content: @Composable () -> Unit) = Surface(
    shape = ChunkyTileShape,
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
    modifier = Modifier.fillMaxWidth()
) { Column(Modifier.padding(16.dp)) { content() } }

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = MaterialTheme.colorScheme.primary, checkedTrackColor = MaterialTheme.colorScheme.primaryContainer)
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, top = 6.dp)) {
        CookieIconContainer(MaterialTheme.colorScheme.primary, size = 32.dp, shape = ChunkyIconShape) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
    }
}
