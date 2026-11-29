package ir.mariaplayer.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.ColorUtils

/**
 * Lightweight zero-dependency dominant accent extractor from an album art bitmap.
 * Samples a coarse grid and boosts saturation/luminance for crisp dark-UI legibility.
 */
object ArtColorExtractor {
    fun extractAccent(bitmap: Bitmap?): Color? {
        if (bitmap == null || bitmap.width < 8 || bitmap.height < 8) return null
        val stepX = (bitmap.width / 12).coerceAtLeast(1)
        val stepY = (bitmap.height / 12).coerceAtLeast(1)
        var bestScore = -1f
        var bestColor = 0
        val hsl = FloatArray(3)

        var y = stepY
        while (y < bitmap.height - stepY) {
            var x = stepX
            while (x < bitmap.width - stepX) {
                val px = bitmap.getPixel(x, y)
                ColorUtils.colorToHSL(px, hsl)
                val sat = hsl[1]
                val lum = hsl[2]
                if (sat > 0.22f && lum in 0.18f..0.82f) {
                    val lumWeight = 1f - kotlin.math.abs(lum - 0.54f)
                    val score = sat * 1.4f + lumWeight * 0.6f
                    if (score > bestScore) {
                        bestScore = score
                        bestColor = px
                    }
                }
                x += stepX
            }
            y += stepY
        }
        if (bestScore < 0f) return null
        ColorUtils.colorToHSL(bestColor, hsl)
        hsl[1] = hsl[1].coerceIn(0.55f, 0.88f)
        hsl[2] = hsl[2].coerceIn(0.56f, 0.72f)
        return Color(ColorUtils.HSLToColor(hsl))
    }
}
