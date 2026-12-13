package com.baiel.expressivefiles.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import com.baiel.expressivefiles.R
import com.baiel.expressivefiles.model.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

// File Type Colors
val FolderColor = Color(0xFF6750A4)
val ArchiveColor = Color(0xFF005FB0)
val ArchiveZipColor = ArchiveColor
val Archive7zColor = ArchiveColor
val ArchiveTarColor = ArchiveColor
val ArchiveRarColor = ArchiveColor
val ImageColor = Color(0xFFBA1A1A)
val VideoColor = Color(0xFF9C4146)
val AudioColor = Color(0xFF7D5260)
val DocumentColor = Color(0xFF006399)
val CodeColor = Color(0xFF006A63)
val ApkColor = Color(0xFF386A20)
val OtherFileColor = Color(0xFF79747E)

// Color Schemes (all 6 static palettes + Material You Dynamic)
val VibrantLightScheme = lightColorScheme(
    primary = Color(0xFF6750A4), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEADDFF), onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF005FB0), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD1E1FF), onSecondaryContainer = Color(0xFF001D49),
    tertiary = Color(0xFFBA1A1A), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDAD6), onTertiaryContainer = Color(0xFF410002),
    background = Color(0xFFF3F4F9), onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE7E0EC), onSurfaceVariant = Color(0xFF49454F),
    outline = Color(0xFF79747E), outlineVariant = Color(0xFFE7E0EC)
)
val VibrantDarkScheme = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondary = Color(0xFF9ECAFF), onSecondary = Color(0xFF003258),
    secondaryContainer = Color(0xFF00497D), onSecondaryContainer = Color(0xFFD1E1FF),
    tertiary = Color(0xFFFFB4AB), onTertiary = Color(0xFF690005),
    tertiaryContainer = Color(0xFF93000A), onTertiaryContainer = Color(0xFFFFDAD6),
    background = Color(0xFF141218), onBackground = Color(0xFFE6E1E5),
    surface = Color(0xFF1D1B20), onSurface = Color(0xFFE6E1E5),
    surfaceVariant = Color(0xFF49454F), onSurfaceVariant = Color(0xFFCAC4D0),
    outline = Color(0xFF938F99), outlineVariant = Color(0xFF49454F)
)
val NeonVioletLightScheme = lightColorScheme(
    primary = Color(0xFF651FFF), onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE7F6), onPrimaryContainer = Color(0xFF311B92),
    secondary = Color(0xFF00B0FF), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE1F5FE), onSecondaryContainer = Color(0xFF01579B),
    tertiary = Color(0xFFFF4081), background = Color(0xFFF7F8FC), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFEEF0F8), onSurface = Color(0xFF191C20),
    onSurfaceVariant = Color(0xFF44474E), outline = Color(0xFF74777F)
)
val NeonVioletDarkScheme = darkColorScheme(
    primary = Color(0xFFB388FF), onPrimary = Color(0xFF311B92),
    primaryContainer = Color(0xFF512DA8), onPrimaryContainer = Color(0xFFEDE7F6),
    secondary = Color(0xFF80D8FF), onSecondary = Color(0xFF004D40),
    secondaryContainer = Color(0xFF006064), onSecondaryContainer = Color(0xFFE0F7FA),
    tertiary = Color(0xFFFF80AB), background = Color(0xFF12131A), surface = Color(0xFF1A1B24),
    surfaceVariant = Color(0xFF262734), onSurface = Color(0xFFE2E2EC),
    onSurfaceVariant = Color(0xFFC4C6D0), outline = Color(0xFF8E9099)
)
val CyberTealLightScheme = lightColorScheme(
    primary = Color(0xFF00838F), onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F7FA), onPrimaryContainer = Color(0xFF004D40),
    secondary = Color(0xFF00897B), tertiary = Color(0xFFE65100),
    background = Color(0xFFF4FAF9), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE0ECEB), onSurface = Color(0xFF111E1D)
)
val CyberTealDarkScheme = darkColorScheme(
    primary = Color(0xFF4DD0E1), onPrimary = Color(0xFF00363A),
    primaryContainer = Color(0xFF006064), onPrimaryContainer = Color(0xFFE0F7FA),
    secondary = Color(0xFF80CBC4), tertiary = Color(0xFFFFB74D),
    background = Color(0xFF0F1818), surface = Color(0xFF172424),
    surfaceVariant = Color(0xFF243636), onSurface = Color(0xFFE0EAEA)
)
val SunsetCoralLightScheme = lightColorScheme(
    primary = Color(0xFFE64A19), onPrimary = Color.White, primaryContainer = Color(0xFFFBE9E7),
    secondary = Color(0xFFFF6F00), tertiary = Color(0xFF6200EA),
    background = Color(0xFFFCF7F6), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF3E7E4), onSurface = Color(0xFF201A19)
)
val SunsetCoralDarkScheme = darkColorScheme(
    primary = Color(0xFFFF8A65), onPrimary = Color(0xFF4E1500), primaryContainer = Color(0xFF872300),
    secondary = Color(0xFFFFB74D), tertiary = Color(0xFFB388FF),
    background = Color(0xFF1A1312), surface = Color(0xFF241C1A),
    surfaceVariant = Color(0xFF382D2A), onSurface = Color(0xFFEDE0DE)
)
val EmeraldMintLightScheme = lightColorScheme(
    primary = Color(0xFF2E7D32), onPrimary = Color.White, primaryContainer = Color(0xFFE8F5E9),
    secondary = Color(0xFF00838F), tertiary = Color(0xFFF57F17),
    background = Color(0xFFF5F9F5), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2EBE2), onSurface = Color(0xFF161F17)
)
val EmeraldMintDarkScheme = darkColorScheme(
    primary = Color(0xFF81C784), onPrimary = Color(0xFF1B5E20), primaryContainer = Color(0xFF2E7D32),
    secondary = Color(0xFF4DD0E1), tertiary = Color(0xFFFFD54F),
    background = Color(0xFF101911), surface = Color(0xFF18241A),
    surfaceVariant = Color(0xFF253728), onSurface = Color(0xFFE0EAE1)
)
val CitrusSunLightScheme = lightColorScheme(
    primary = Color(0xFFF57F17), onPrimary = Color.White, primaryContainer = Color(0xFFFFFDE7),
    secondary = Color(0xFFE65100), tertiary = Color(0xFF00897B),
    background = Color(0xFFFCFAF4), surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF3EEE0), onSurface = Color(0xFF201D17)
)
val CitrusSunDarkScheme = darkColorScheme(
    primary = Color(0xFFFFD54F), onPrimary = Color(0xFF4E3400), primaryContainer = Color(0xFFF57F17),
    secondary = Color(0xFFFFB74D), tertiary = Color(0xFF80CBC4),
    background = Color(0xFF181711), surface = Color(0xFF252219),
    surfaceVariant = Color(0xFF383427), onSurface = Color(0xFFEAE7DC)
)

// M3 Expressive Cookie Shapes
private val PixelCookieShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp)
)
private val PixelTileShape: Shape = RoundedCornerShape(26.dp)
private val PixelSheetShape: Shape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)

val PillShape: Shape = RoundedCornerShape(100.dp)
val ExpressiveRoundedShape: Shape = RoundedCornerShape(16.dp)
val ExpressiveAsymmetricShape: Shape = RoundedCornerShape(topStart = 24.dp, topEnd = 10.dp, bottomEnd = 24.dp, bottomStart = 10.dp)
val ExpressiveLeafShape: Shape = RoundedCornerShape(topStart = 6.dp, topEnd = 24.dp, bottomEnd = 6.dp, bottomStart = 24.dp)

private val COOKIE_UNIT_X: FloatArray
private val COOKIE_UNIT_Y: FloatArray

private const val COOKIE_SEGMENTS = 80
private const val COOKIE_OUTLINE_CACHE_LIMIT = 16

private val cookieTableInit = run {
    val xs = FloatArray(COOKIE_SEGMENTS)
    val ys = FloatArray(COOKIE_SEGMENTS)
    for (i in 0 until COOKIE_SEGMENTS) {
        val angle = i * (2.0 * Math.PI / COOKIE_SEGMENTS) - Math.PI / 2.0
        val radius = 0.94 + 0.06 * cos(10.0 * angle)
        xs[i] = ((1.0 + radius * cos(angle)) * 0.5).toFloat()
        ys[i] = ((1.0 + radius * sin(angle)) * 0.5).toFloat()
    }
    COOKIE_UNIT_X = xs
    COOKIE_UNIT_Y = ys
}

val ExpressiveCookieShape: Shape = object : Shape {
    private val cache = ConcurrentHashMap<Long, Outline>()

    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val key = (size.width.toRawBits().toLong() shl 32) or (size.height.toRawBits().toLong() and 0xFFFF_FFFFL)
        cache[key]?.let { return it }
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * COOKIE_UNIT_X[0], h * COOKIE_UNIT_Y[0])
            for (i in 1 until COOKIE_SEGMENTS) lineTo(w * COOKIE_UNIT_X[i], h * COOKIE_UNIT_Y[i])
            close()
        }
        return Outline.Generic(path).also {
            if (cache.size >= COOKIE_OUTLINE_CACHE_LIMIT) cache.clear()
            cache[key] = it
        }
    }
}

private val PixelCardShape: Shape = RoundedCornerShape(24.dp)
private val PixelExpressiveCardShape: Shape = RoundedCornerShape(26.dp)

val CookieShapes: Shapes @Composable get() = PixelCookieShapes
val ChunkyTileShape: Shape @Composable get() = PixelTileShape
val ChunkyIconShape: Shape @Composable get() = ExpressiveCookieShape
val ChunkySheetShape: Shape @Composable get() = PixelSheetShape

@Composable fun osIconButtonShape(pixelShape: Shape = ExpressiveCookieShape): Shape = pixelShape
@Composable fun osCardShape(expressive: Boolean = false): Shape = if (expressive) PixelExpressiveCardShape else PixelCardShape

// Typography (bundled Google Sans Flex variable font: Latin + Cyrillic)
@OptIn(ExperimentalTextApi::class)
private fun googleSansFamily(width: Float, roundness: Float) = FontFamily(
    *listOf(400, 500, 600, 700, 800, 900).map { w ->
        Font(
            R.font.google_sans_flex,
            weight = FontWeight(w),
            variationSettings = FontVariation.Settings(
                FontVariation.weight(w), FontVariation.width(width), FontVariation.Setting("ROND", roundness)
            )
        )
    }.toTypedArray()
)

val GoogleSans = googleSansFamily(width = 100f, roundness = 20f)
val GoogleSansExpressive = googleSansFamily(width = 112f, roundness = 65f)

private fun ts(family: FontFamily, weight: FontWeight, size: TextUnit, line: TextUnit, track: TextUnit) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size, lineHeight = line, letterSpacing = track)

val ExpressiveTypography = Typography(
    displayLarge = ts(GoogleSansExpressive, FontWeight.Black, 44.sp, 52.sp, (-0.5).sp),
    displayMedium = ts(GoogleSansExpressive, FontWeight.ExtraBold, 36.sp, 44.sp, 0.sp),
    displaySmall = ts(GoogleSansExpressive, FontWeight.Bold, 28.sp, 36.sp, 0.sp),
    headlineLarge = ts(GoogleSansExpressive, FontWeight.Black, 26.sp, 34.sp, 0.2.sp),
    headlineMedium = ts(GoogleSansExpressive, FontWeight.Bold, 22.sp, 28.sp, 0.15.sp),
    headlineSmall = ts(GoogleSansExpressive, FontWeight.Bold, 19.sp, 26.sp, 0.15.sp),
    titleLarge = ts(GoogleSans, FontWeight.Bold, 18.sp, 24.sp, 0.1.sp),
    titleMedium = ts(GoogleSans, FontWeight.SemiBold, 15.sp, 22.sp, 0.1.sp),
    titleSmall = ts(GoogleSans, FontWeight.SemiBold, 13.sp, 18.sp, 0.1.sp),
    bodyLarge = ts(GoogleSans, FontWeight.Medium, 15.sp, 22.sp, 0.25.sp),
    bodyMedium = ts(GoogleSans, FontWeight.Normal, 13.sp, 19.sp, 0.25.sp),
    bodySmall = ts(GoogleSans, FontWeight.Normal, 12.sp, 16.sp, 0.4.sp),
    labelLarge = ts(GoogleSans, FontWeight.Bold, 14.sp, 20.sp, 0.5.sp),
    labelMedium = ts(GoogleSans, FontWeight.Bold, 12.sp, 16.sp, 0.5.sp),
    labelSmall = ts(GoogleSans, FontWeight.Bold, 10.sp, 14.sp, 0.5.sp)
)

@Composable
fun ExpressiveFilesTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    colorPalette: AppColorPalette = AppColorPalette.DYNAMIC,
    pitchBlack: Boolean = false,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val context = LocalContext.current
    val base: ColorScheme = when (colorPalette) {
        AppColorPalette.DYNAMIC -> if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        AppColorPalette.NEON_VIOLET -> if (isDark) NeonVioletDarkScheme else NeonVioletLightScheme
        AppColorPalette.CYBER_TEAL -> if (isDark) CyberTealDarkScheme else CyberTealLightScheme
        AppColorPalette.SUNSET_CORAL -> if (isDark) SunsetCoralDarkScheme else SunsetCoralLightScheme
        AppColorPalette.EMERALD_MINT -> if (isDark) EmeraldMintDarkScheme else EmeraldMintLightScheme
        AppColorPalette.CITRUS_SUN -> if (isDark) CitrusSunDarkScheme else CitrusSunLightScheme
        AppColorPalette.VIBRANT -> if (isDark) VibrantDarkScheme else VibrantLightScheme
    }
    val scheme = if (isDark && pitchBlack) base.copy(background = Color.Black) else base
    MaterialTheme(colorScheme = scheme, shapes = CookieShapes, typography = ExpressiveTypography, content = content)
}
