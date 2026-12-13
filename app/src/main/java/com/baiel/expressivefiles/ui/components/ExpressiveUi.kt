package com.baiel.expressivefiles.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import com.baiel.expressivefiles.ui.theme.*
import dev.chrisbanes.haze.*
import dev.chrisbanes.haze.blur.*
import kotlinx.coroutines.*
import kotlin.math.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@Composable
private fun rememberPressSpring(
    enabled: Boolean,
    pressedScale: Float,
    damping: Float,
    stiffness: Float,
    role: Role? = Role.Button,
    onClick: () -> Unit
): Pair<Modifier, Float> {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val latestClick by rememberUpdatedState(onClick)
    val view = LocalView.current
    val scale by animateFloatAsState(
        if (pressed && enabled) pressedScale else 1f,
        spring(dampingRatio = damping, stiffness = stiffness),
        label = "press_scale"
    )
    val tap = Modifier.clickable(source, indication = null, enabled = enabled, role = role) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        latestClick()
    }
    return tap to scale
}

@Composable
fun Modifier.cookieClickable(
    enabled: Boolean = true,
    shape: Shape = ChunkyTileShape,
    onClick: () -> Unit
): Modifier {
    val (tap, scale) = rememberPressSpring(enabled, 0.93f, 0.6f, 600f, role = null, onClick = onClick)
    return graphicsLayer { scaleX = scale; scaleY = scale }.clip(shape).then(tap)
}

@Composable
fun CookieIconContainer(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: Shape = ChunkyIconShape,
    content: @Composable () -> Unit
) = Box(
    modifier.size(size).clip(shape).background(backgroundColor.copy(alpha = 0.16f)),
    contentAlignment = Alignment.Center
) { content() }

@Composable
fun CookieBadge(
    text: String,
    modifier: Modifier = Modifier,
    backgroundColor: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer
) = Box(
    modifier.clip(PillShape).background(backgroundColor).padding(horizontal = 8.dp, vertical = 3.dp),
    contentAlignment = Alignment.Center
) {
    Text(text, color = contentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
}

@Composable
fun ChunkyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    shape: Shape? = null,
    height: Dp = Dp.Unspecified,
    enabled: Boolean = true
) {
    val (tap, scale) = rememberPressSpring(enabled, 0.92f, 0.48f, 500f, onClick = onClick)
    val resolvedHeight = if (height.value.isNaN()) 58.dp else height.coerceAtLeast(48.dp)
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = resolvedHeight)
            .clip(shape ?: ChunkyTileShape)
            .background(if (enabled) backgroundColor else backgroundColor.copy(alpha = 0.4f))
            .then(tap)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                Icon(icon, null, tint = contentColor, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, color = contentColor, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, letterSpacing = 0.2.sp)
        }
    }
}

@Composable
fun CloseIconButton(onClick: () -> Unit, modifier: Modifier = Modifier) = ChunkyIconButton(
    icon = Icons.Rounded.Close,
    onClick = onClick,
    modifier = modifier,
    contentDescription = stringResource(R.string.fab_close_actions),
    size = 36.dp,
    shape = PillShape,
    backgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
)

@Composable
fun ChunkyIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    backgroundColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 48.dp,
    shape: Shape? = null,
    enabled: Boolean = true
) {
    val (tap, scale) = rememberPressSpring(enabled, 0.90f, 0.55f, 800f, onClick = onClick)
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .size(size.coerceAtLeast(48.dp))
            .clip(shape ?: osIconButtonShape())
            .background(if (enabled) backgroundColor else backgroundColor.copy(alpha = 0.4f))
            .then(tap),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size((size.value * 0.5f).dp))
    }
}

@Composable
fun ChunkyChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    badgeText: String? = null
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val latestClick by rememberUpdatedState(onClick)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val pulse = remember { Animatable(1f) }
    val scale by animateFloatAsState(
        if (pressed) 0.92f else if (selected) 1.05f else 1f,
        spring(dampingRatio = 0.45f, stiffness = 500f),
        label = "chunky_chip_scale"
    )
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bg by animateColorAsState(
        when {
            selected -> MaterialTheme.colorScheme.primary
            isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "chip_bg"
    )
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "chip_content"
    )
    Box(
        modifier
            .graphicsLayer { scaleX = scale * pulse.value; scaleY = scale * pulse.value }
            .height(48.dp)
            .semantics { this.selected = selected }
            .clip(PillShape)
            .background(bg)
            .clickable(source, indication = null, role = Role.Button) {
                view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                scope.launch {
                    pulse.snapTo(0.82f)
                    pulse.animateTo(1f, spring(dampingRatio = 0.28f, stiffness = 460f))
                }
                latestClick()
            }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (icon != null) {
                Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            if (badgeText != null) {
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(PillShape)
                        .background(if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        badgeText,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    }
}

@Composable
fun <T> SegmentedPillRow(
    options: List<T>,
    label: (T) -> String,
    isSelected: (T) -> Boolean,
    onSelect: (T) -> Unit,
    height: Dp = 44.dp,
    fontSize: TextUnit = 12.sp,
    unselectedColor: Color = MaterialTheme.colorScheme.surfaceVariant
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val selected = isSelected(option)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(height)
                    .clip(PillShape)
                    .background(if (selected) MaterialTheme.colorScheme.primary else unselectedColor)
                    .clickable { onSelect(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(option),
                    fontSize = fontSize,
                    fontWeight = if (selected) FontWeight.Black else FontWeight.Bold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private val SORT_METRICS = listOf(
    Triple(SortMode.NAME, R.string.sort_metric_name, PillShape),
    Triple(SortMode.SIZE, R.string.sort_metric_size, ExpressiveRoundedShape),
    Triple(SortMode.DATE, R.string.sort_metric_date, ExpressiveAsymmetricShape)
)

@Composable
fun CategorySortBar(
    mode: SortMode,
    order: SortOrder,
    onChange: (SortMode, SortOrder) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(contentPadding)) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .width(maxWidth.coerceAtLeast(48.dp * 4 + 8.dp * 3)),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SORT_METRICS.forEach { (metric, labelRes, shape) ->
                val active = mode == metric
                SortMetricButton(
                    text = stringResource(labelRes),
                    selected = active,
                    shape = shape,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        if (active) onChange(SortMode.DEFAULT, SortOrder.ASCENDING) else onChange(metric, order)
                    }
                )
            }
            val asc = order == SortOrder.ASCENDING
            ChunkyIconButton(
                icon = if (asc) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                onClick = { onChange(mode, if (asc) SortOrder.DESCENDING else SortOrder.ASCENDING) },
                contentDescription = stringResource(if (asc) R.string.sort_order_ascending else R.string.sort_order_descending),
                backgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun SortMetricButton(
    text: String,
    selected: Boolean,
    shape: Shape,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val (tap, scale) = rememberPressSpring(true, 0.90f, 0.55f, 800f, onClick = onClick)
    val bg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        label = "sort_bg"
    )
    val fg by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "sort_fg"
    )
    Box(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .semantics { this.selected = selected }
            .then(tap)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(shape)
            .background(bg)
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 12.sp, fontWeight = if (selected) FontWeight.Black else FontWeight.Bold, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun SquigglyProgressIndicator(
    modifier: Modifier = Modifier,
    progress: Float? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    showTrack: Boolean = true
) {
    val normalized = progress?.let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
    val animatedProgress by animateFloatAsState(normalized ?: 1f, tween(350), label = "wave_progress")
    val phase = if (normalized == null) {
        rememberInfiniteTransition(label = "wave").animateFloat(
            0f, (2 * PI).toFloat(),
            infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
            label = "wave_phase"
        )
    } else null
    val wavePath = remember { Path() }
    Canvas(
        modifier.fillMaxWidth().height(20.dp).then(
            if (normalized == null) Modifier.progressSemantics() else Modifier.progressSemantics(normalized)
        )
    ) {
        val stroke = 4.dp.toPx().coerceAtMost(size.height / 3)
        val inset = stroke / 2
        val width = (size.width - stroke).coerceAtLeast(0f)
        val middle = size.height / 2
        val amplitude = 3.dp.toPx().coerceAtMost((size.height - stroke) / 2)
        val wavelength = 28.dp.toPx()
        fun x(d: Float) = if (layoutDirection == LayoutDirection.Rtl) size.width - inset - d else inset + d
        if (showTrack) drawLine(trackColor, Offset(x(0f), middle), Offset(x(width), middle), stroke, StrokeCap.Round)
        val activeWidth = width * animatedProgress.coerceAtLeast(0f).coerceAtMost(1f)
        if (activeWidth > 0f) {
            val points = (activeWidth / 2.dp.toPx()).toInt().coerceAtLeast(2)
            wavePath.reset()
            val phaseVal = phase?.value ?: 0f
            val freq = (2 * PI).toFloat() / wavelength
            for (i in 0..points) {
                val dist = activeWidth * i / points
                val y = middle + sin(dist * freq - phaseVal) * amplitude
                if (i == 0) wavePath.moveTo(x(dist), y) else wavePath.lineTo(x(dist), y)
            }
            drawPath(wavePath, color, style = Stroke(stroke, cap = StrokeCap.Round))
        }
    }
}

@Composable
fun frostedGlassTint(darkAlpha: Float = 0.55f, lightAlpha: Float = 0.5f): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = darkAlpha)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = lightAlpha)
    }

@Composable
fun Modifier.frostedGlass(
    hazeState: HazeState,
    tint: Color,
    blur: Dp = 16.dp,
    shape: Shape? = PillShape,
    performanceMode: HazePerformanceMode = HazePerformanceMode.Balanced
): Modifier {
    val input = remember(hazeState) { HazeInput.Sources(hazeState) }
    val style = remember(blur, tint) {
        HazeBlurStyle {
            blurRadius(blur)
            colorEffects(listOf(HazeColorEffect.tint(tint)))
            noiseFactor(0f)
        }
    }
    return (if (shape != null) clip(shape) else this).hazeBlur(
        input = input,
        style = style,
        performanceMode = performanceMode
    )
}

@Composable
fun HazeFadeBand(
    hazeState: HazeState,
    height: Dp,
    top: Boolean,
    modifier: Modifier = Modifier,
    blur: Dp = 26.dp
) {
    val heightPx = with(LocalDensity.current) { height.toPx() }.coerceAtLeast(1f)
    val input = remember(hazeState) { HazeInput.Sources(hazeState) }
    val style = remember(blur, top, heightPx) {
        HazeBlurStyle {
            blurRadius(blur)
            noiseFactor(0f)
            progressive(
                HazeProgressive.verticalGradient(
                    startIntensity = if (top) 1f else 0f,
                    endIntensity = if (top) 0f else 1f,
                    startY = 0f,
                    endY = heightPx
                )
            )
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .testTag(if (top) "fade_band_top" else "fade_band_bottom")
            .hazeBlur(input = input, style = style, performanceMode = HazePerformanceMode.Balanced)
    )
}

@Stable
class ElasticScrollState internal constructor(
    private val maxOffsetPx: Float,
    private val fullDriftSpeedPxPerMs: Float,
    private val settleDelay: Duration,
    private val settleStiffness: Float,
    private val scope: CoroutineScope
) {
    private var _offsetPx by mutableFloatStateOf(0f)
    val offsetPx: Float get() = _offsetPx
    private var settleJob: Job? = null
    private var lastScrollTsMs = 0L
    private var smoothedSpeed = 0f

    internal fun onScroll(deltaY: Float) {
        if (!deltaY.isFinite() || deltaY == 0f || maxOffsetPx <= 0f || fullDriftSpeedPxPerMs <= 0f) return
        settleJob?.cancel()
        val nowMs = System.nanoTime() / 1_000_000L
        val dtMs = if (lastScrollTsMs == 0L) 16f else (nowMs - lastScrollTsMs).coerceIn(1L, 100L).toFloat()
        lastScrollTsMs = nowMs
        smoothedSpeed += (abs(deltaY) / dtMs - smoothedSpeed) * 0.3f
        val speedFactor = (smoothedSpeed / fullDriftSpeedPxPerMs).coerceIn(0.02f, 1f)
        _offsetPx = (_offsetPx + deltaY * 0.05f * speedFactor).coerceIn(-maxOffsetPx, maxOffsetPx)
        settleJob = scope.launch {
            delay(settleDelay)
            smoothedSpeed = 0f
            animate(_offsetPx, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = settleStiffness)) { v, _ -> _offsetPx = v }
        }
    }

    internal fun settle() {
        settleJob?.cancel()
        smoothedSpeed = 0f
        lastScrollTsMs = 0L
        if (_offsetPx == 0f) return
        settleJob = scope.launch {
            animate(_offsetPx, 0f, animationSpec = spring(dampingRatio = 0.8f, stiffness = settleStiffness)) { v, _ -> _offsetPx = v }
        }
    }
}

@Composable
fun rememberElasticScrollState(
    maxOffset: Dp = 14.dp,
    fullDriftSpeed: Dp = 1500.dp,
    settleDelay: Duration = 120.milliseconds,
    settleStiffness: Float = 120f
): ElasticScrollState {
    val density = LocalDensity.current
    val maxPx = with(density) { maxOffset.toPx() }
    val fullSpeedPx = with(density) { fullDriftSpeed.toPx() } / 1000f
    val scope = rememberCoroutineScope()
    return remember(maxPx, fullSpeedPx, settleDelay, settleStiffness) {
        ElasticScrollState(maxPx, fullSpeedPx, settleDelay, settleStiffness, scope)
    }
}

@Composable
fun Modifier.elasticScrollObserver(state: ElasticScrollState): Modifier = nestedScroll(
    remember(state) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                state.onScroll(available.y)
                return Offset.Zero
            }
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                state.settle()
                return Velocity.Zero
            }
        }
    }
)
