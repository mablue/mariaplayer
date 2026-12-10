package ir.mariaplayer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val VelvetPrimary = Color(0xFFFF5C8A)
private val VelvetOnPrimary = Color.White
private val VelvetPrimaryContainer = Color(0xFF3E182A)
private val VelvetOnPrimaryContainer = Color(0xFFFFD9E2)

private val VelvetSecondary = Color(0xFF38D9C0)
private val VelvetOnSecondary = Color(0xFF00251F)
private val VelvetSecondaryContainer = Color(0xFF103E37)
private val VelvetOnSecondaryContainer = Color(0xFFB5F7EB)

private val VelvetTertiary = Color(0xFFF5B971)
private val VelvetOnTertiary = Color(0xFF2B1800)

private val ObsidianBg = Color(0xFF0A0D14)
private val ObsidianSurface = Color(0xFF121723)
private val ObsidianSurfaceContainerLow = Color(0xFF10141F)
private val ObsidianSurfaceContainer = Color(0xFF161B29)
private val ObsidianSurfaceContainerHigh = Color(0xFF1D2436)
private val ObsidianSurfaceContainerHighest = Color(0xFF252D42)
private val ObsidianSurfaceVariant = Color(0xFF1B2131)
private val ObsidianOutline = Color(0xFF3B455E)
private val ObsidianOutlineVariant = Color(0xFF262F44)

private val StandardDark = darkColorScheme(
    primary = VelvetPrimary,
    onPrimary = VelvetOnPrimary,
    primaryContainer = VelvetPrimaryContainer,
    onPrimaryContainer = VelvetOnPrimaryContainer,
    secondary = VelvetSecondary,
    onSecondary = VelvetOnSecondary,
    secondaryContainer = VelvetSecondaryContainer,
    onSecondaryContainer = VelvetOnSecondaryContainer,
    tertiary = VelvetTertiary,
    onTertiary = VelvetOnTertiary,
    background = ObsidianBg,
    onBackground = Color(0xFFF4F6FA),
    surface = ObsidianSurface,
    onSurface = Color(0xFFF4F6FA),
    surfaceContainerLowest = Color(0xFF080A10),
    surfaceContainerLow = ObsidianSurfaceContainerLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceContainerHigh,
    surfaceContainerHighest = ObsidianSurfaceContainerHighest,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = Color(0xFFABB5CD),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3A0005),
    errorContainer = Color(0xFF4F161D),
    onErrorContainer = Color(0xFFFFD9DC),
)

private val AlabasterBg = Color(0xFFF7F5F2)
private val AlabasterSurface = Color(0xFFFFFFFF)
private val AlabasterSurfaceVariant = Color(0xFFECE8E3)

private val StandardLight = lightColorScheme(
    primary = Color(0xFFD93B6B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5EC),
    onPrimaryContainer = Color(0xFF3A0717),
    secondary = Color(0xFF0D8E7A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFF6EE),
    onSecondaryContainer = Color(0xFF002922),
    tertiary = Color(0xFFA66310),
    onTertiary = Color.White,
    background = AlabasterBg,
    onBackground = Color(0xFF171923),
    surface = AlabasterSurface,
    onSurface = Color(0xFF171923),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFBF9F7),
    surfaceContainer = Color(0xFFF3EFEA),
    surfaceContainerHigh = Color(0xFFECE8E2),
    surfaceContainerHighest = Color(0xFFE5E0D8),
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = Color(0xFF535A6B),
    outline = Color(0xFFC5C0B8),
    outlineVariant = Color(0xFFE0DBD3),
    error = Color(0xFFD32F2F),
    onError = Color.White,
    errorContainer = Color(0xFFFFE5E5),
    onErrorContainer = Color(0xFF5F0A0A),
)

val MariaShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun MariaPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    isRtl: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) StandardDark else StandardLight
    val typography = remember(isRtl) { mariaTypography(isRtl) }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = MariaShapes,
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
            content()
        }
    }
}
