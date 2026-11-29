package ir.mariaplayer.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils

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
private val ObsidianSurface = Color(0xFF111520)
private val ObsidianSurfaceVariant = Color(0xFF1B2131)
private val ObsidianOutline = Color(0xFF39425A)
private val ObsidianOutlineVariant = Color(0xFF252D40)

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
    onBackground = Color(0xFFF2F4F8),
    surface = ObsidianSurface,
    onSurface = Color(0xFFF2F4F8),
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = Color(0xFFA7B1C9),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineVariant,
    error = Color(0xFFFF6B6B),
)

private val AlabasterBg = Color(0xFFF7F5F2)
private val AlabasterSurface = Color(0xFFFFFFFF)
private val AlabasterSurfaceVariant = Color(0xFFECE8E3)

private val StandardLight = lightColorScheme(
    primary = Color(0xFFD93B6B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE5EC),
    onPrimaryContainer = Color(0xFF2B0010),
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
    surfaceVariant = AlabasterSurfaceVariant,
    onSurfaceVariant = Color(0xFF535A6B),
    outline = Color(0xFFC5C0B8),
    outlineVariant = Color(0xFFE0DBD3),
    error = Color(0xFFD32F2F),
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
    dynamicAccent: Color? = null,
    content: @Composable () -> Unit,
) {
    val base = if (darkTheme) StandardDark else StandardLight
    val targetPrimary = if (dynamicAccent != null) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(dynamicAccent.toArgb(), hsl)
        hsl[1] = hsl[1].coerceIn(0.55f, 0.88f)
        hsl[2] = if (darkTheme) hsl[2].coerceIn(0.56f, 0.72f) else hsl[2].coerceIn(0.36f, 0.48f)
        Color(ColorUtils.HSLToColor(hsl))
    } else {
        base.primary
    }
    val animatedPrimary by animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(durationMillis = 450),
        label = "themePrimary",
    )
    val onPrimary = if (ColorUtils.calculateLuminance(animatedPrimary.toArgb()) > 0.42) {
        Color(0xFF171216)
    } else {
        Color.White
    }
    val blendedContainer = Color(
        ColorUtils.blendARGB(
            base.surface.toArgb(),
            animatedPrimary.toArgb(),
            if (darkTheme) 0.24f else 0.14f,
        )
    )
    val colorScheme = base.copy(
        primary = animatedPrimary,
        onPrimary = onPrimary,
        primaryContainer = blendedContainer,
        onPrimaryContainer = if (darkTheme) Color(0xFFF5F7FB) else Color(0xFF171923),
    )
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MikhakTypography,
        shapes = MariaShapes,
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
            content()
        }
    }
}
