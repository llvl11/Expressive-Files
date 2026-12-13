package com.baiel.expressivefiles.ui.components

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.StorageStats
import com.baiel.expressivefiles.ui.theme.*
import java.io.File

private val HeroCardShape = RoundedCornerShape(30.dp)

@Composable
fun BreadcrumbBar(
    currentDirectory: File,
    rootDirectory: File,
    onNavigateToDir: (File) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (currentDirectory.absolutePath == rootDirectory.absolutePath) return
    val scrollState = rememberScrollState()
    LaunchedEffect(currentDirectory) { scrollState.scrollTo(scrollState.maxValue) }

    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ChunkyIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            onClick = onNavigateBack,
            size = 38.dp,
            contentDescription = stringResource(R.string.crumb_navigate_up)
        )
        Spacer(Modifier.width(8.dp))
        AnimatedContent(
            targetState = currentDirectory,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val deeper = targetState.absolutePath.count { it == File.separatorChar } >
                    initialState.absolutePath.count { it == File.separatorChar }
                (slideInHorizontally(tween(180)) { if (deeper) it / 4 else -it / 4 } + fadeIn(tween(140))) togetherWith fadeOut(tween(110))
            },
            label = "breadcrumb_transition"
        ) { dir ->
            val pathElements = remember(dir, rootDirectory) {
                buildList {
                    var d: File? = dir
                    while (d != null) {
                        add(0, d)
                        if (d.absolutePath == rootDirectory.absolutePath || d.parentFile == null) break
                        d = d.parentFile
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                pathElements.forEachIndexed { index, folder ->
                    val isLast = index == pathElements.lastIndex
                    val isRoot = folder.absolutePath == rootDirectory.absolutePath
                    val displayName = if (isRoot) stringResource(R.string.crumb_home) else folder.name.ifEmpty { stringResource(R.string.crumb_root) }
                    Box(
                        modifier = Modifier
                            .clip(PillShape)
                            .background(if (isLast) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                            .cookieClickable { onNavigateToDir(folder) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (isRoot) Icons.Rounded.Home else Icons.Rounded.Folder,
                                contentDescription = null,
                                tint = if (isLast) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = displayName,
                                fontWeight = if (isLast) FontWeight.ExtraBold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = if (isLast) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                    if (!isLast) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StorageHeroCard(
    stats: StorageStats,
    onAnalyzeStorageClick: () -> Unit,
    modifier: Modifier = Modifier,
    isCollapsed: Boolean = false,
    onToggleCollapse: () -> Unit = {}
) {
    val usedRatio = if (stats.totalBytes > 0) (stats.usedBytes.toFloat() / stats.totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
    val analysisLabel = stringResource(R.string.analysis_title)
    val animatedRatio by animateFloatAsState(usedRatio, tween(800), label = "storage_ratio")

    Surface(
        modifier = modifier.fillMaxWidth().clip(HeroCardShape),
        shape = HeroCardShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onToggleCollapse)
                ) {
                    Text(
                        text = formatFileSize(stats.usedBytes),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        letterSpacing = (-0.5).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.hero_used_suffix),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = ExpressiveCookieShape,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .size(56.dp)
                            .semantics { contentDescription = analysisLabel }
                            .cookieClickable(shape = ExpressiveCookieShape, onClick = onAnalyzeStorageClick)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { animatedRatio },
                                modifier = Modifier.size(24.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                trackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                strokeWidth = 3.dp,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                    Surface(
                        shape = PillShape,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
                        modifier = Modifier.size(48.dp).cookieClickable(shape = PillShape, onClick = onToggleCollapse)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isCollapsed) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                                contentDescription = stringResource(if (isCollapsed) R.string.hero_expand else R.string.hero_collapse),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
            AnimatedVisibility(
                visible = !isCollapsed,
                enter = expandVertically(spring(dampingRatio = 0.65f, stiffness = 350f)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(220)) + fadeOut(tween(160))
            ) {
                Column {
                    Spacer(Modifier.height(14.dp))
                    SquigglyProgressIndicator(progress = usedRatio, trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.hero_remaining_of, formatFileSize(stats.freeBytes), formatFileSize(stats.totalBytes)),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}
