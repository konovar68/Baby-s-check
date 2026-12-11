package ru.babycheck

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class DiaryTint(val surface: Color, val sticker: Color, val ink: Color)

internal val Lilac = DiaryTint(Color(0xFFF0E7FF), Color(0xFFDCC9FD), Color(0xFF56368A))
internal val Peach = DiaryTint(Color(0xFFFFEADD), Color(0xFFFBD0B2), Color(0xFF813A25))
internal val Mint = DiaryTint(Color(0xFFE7F4D6), Color(0xFFCDE6AD), Color(0xFF345426))
internal val Rose = DiaryTint(Color(0xFFFDE6EE), Color(0xFFF6C5D8), Color(0xFF823353))
internal val Butter = DiaryTint(Color(0xFFFFF1CA), Color(0xFFF6DE94), Color(0xFF644811))
internal val Sky = DiaryTint(Color(0xFFE5F0FF), Color(0xFFC8DCFA), Color(0xFF304F81))

private val Cream = Color(0xFFFFFAF5)
private val Ink = Color(0xFF2C2137)
private val Muted = Color(0xFF64556D)
private val Paper = Color(0xFFFFFDFB)

private val diaryColors = lightColorScheme(
    primary = Color(0xFF643DA1),
    onPrimary = Color.White,
    primaryContainer = Lilac.sticker,
    onPrimaryContainer = Color(0xFF301857),
    secondary = Rose.ink,
    onSecondary = Color.White,
    secondaryContainer = Rose.surface,
    onSecondaryContainer = Color(0xFF492339),
    tertiary = Mint.ink,
    onTertiary = Color.White,
    tertiaryContainer = Mint.surface,
    onTertiaryContainer = Color(0xFF223916),
    background = Cream,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFF3EDF7),
    onSurfaceVariant = Muted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAF1F8),
    surfaceContainer = Color(0xFFF6EEF7),
    surfaceContainerHigh = Color(0xFFF1E7F5),
    surfaceContainerHighest = Color(0xFFECE2F0),
    outline = Color(0xFF81708B),
    outlineVariant = Color(0xFFE1D2E5),
    inverseSurface = Color(0xFF372B40),
    inverseOnSurface = Color(0xFFFFF1FF),
    error = Color(0xFF9A2C44),
    errorContainer = Color(0xFFFFDCE3),
    onErrorContainer = Color(0xFF42091B),
    scrim = Color(0xFF291E36),
)

private val defaults = Typography()
private val diaryTypography = Typography(
    headlineLarge = defaults.headlineLarge.copy(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp),
    headlineSmall = defaults.headlineSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    titleLarge = defaults.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = defaults.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = defaults.labelLarge.copy(fontWeight = FontWeight.SemiBold),
)

private val diaryShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
internal fun BabyDiaryTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = diaryColors, typography = diaryTypography, shapes = diaryShapes, content = content)
}
