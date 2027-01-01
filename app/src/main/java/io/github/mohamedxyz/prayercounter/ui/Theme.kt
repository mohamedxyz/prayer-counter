package io.github.mohamedxyz.prayercounter.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mohamedxyz.prayercounter.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

val DeepGreen = Color(0xFF0B4A33)
val Gold = Color(0xFFE2C070)

private val Light = lightColorScheme(
    primary = Color(0xFF0E6244), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE8DA), onPrimaryContainer = Color(0xFF06301F),
    secondary = Color(0xFF7A5B10), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E3B5), onSecondaryContainer = Color(0xFF3B2B00),
    tertiary = Color(0xFF7A5B10), onTertiary = Color.White,
    background = Color(0xFFFBF7EC), onBackground = Color(0xFF1B211D),
    surface = Color(0xFFFBF7EC), onSurface = Color(0xFF1B211D),
    surfaceVariant = Color(0xFFEDE7D5), onSurfaceVariant = Color(0xFF4D4A3D),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF6F1E3), surfaceContainer = Color(0xFFF2ECDC),
    surfaceContainerHigh = Color(0xFFEFE8D6), surfaceContainerHighest = Color(0xFFE9E2CE),
    outline = Color(0xFF7D7967), outlineVariant = Color(0xFFD3CCB6),
    error = Color(0xFFA5352A),
    inverseSurface = Color(0xFF1D3329), inverseOnSurface = Color(0xFFF1EFE4), inversePrimary = Gold,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FD3B0), onPrimary = Color(0xFF00382A),
    primaryContainer = Color(0xFF14503A), onPrimaryContainer = Color(0xFFCFE8DA),
    secondary = Gold, onSecondary = Color(0xFF3B2B00),
    secondaryContainer = Color(0xFF55420F), onSecondaryContainer = Color(0xFFF3E3B5),
    tertiary = Gold, onTertiary = Color(0xFF3B2B00),
    background = Color(0xFF0B1712), onBackground = Color(0xFFE6E8E1),
    surface = Color(0xFF0B1712), onSurface = Color(0xFFE6E8E1),
    surfaceVariant = Color(0xFF24332C), onSurfaceVariant = Color(0xFFC0C8BE),
    surfaceContainerLowest = Color(0xFF07110D),
    surfaceContainerLow = Color(0xFF111F19), surfaceContainer = Color(0xFF15251E),
    surfaceContainerHigh = Color(0xFF1B2D25), surfaceContainerHighest = Color(0xFF22362D),
    outline = Color(0xFF8A9389), outlineVariant = Color(0xFF3A4A42),
    error = Color(0xFFFFB4A8),
    inverseSurface = Color(0xFFE6E8E1), inverseOnSurface = Color(0xFF15251E), inversePrimary = Color(0xFF7A5B10),
)

val Amiri = FontFamily(Font(R.font.amiri_bold, FontWeight.Bold))

private val Type = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontFamily = Amiri, fontWeight = FontWeight.Bold),
        headlineMedium = headlineMedium.copy(fontFamily = Amiri, fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontFamily = Amiri, fontWeight = FontWeight.Bold),
        titleLarge = titleLarge.copy(fontFamily = Amiri, fontWeight = FontWeight.Bold),
    )
}

@Composable
fun AppTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}

/** A tiled eight-pointed star, drawn as two overlapping squares joined by a lattice. */
fun Modifier.starPattern(color: Color): Modifier = clipToBounds().drawWithCache {
    val tile = 56.dp.toPx()
    val radius = tile * 0.36f
    val stroke = Stroke(1.dp.toPx())
    val path = Path()
    var y = 0f
    while (y < size.height + tile) {
        var x = 0f
        while (x < size.width + tile) {
            path.star(Offset(x, y), radius)
            // Arms reaching from each star to its neighbours.
            path.moveTo(x + radius, y); path.lineTo(x + tile - radius, y)
            path.moveTo(x, y + radius); path.lineTo(x, y + tile - radius)
            // A small diamond in the gap between four stars.
            val c = Offset(x + tile / 2, y + tile / 2)
            val r = tile * 0.16f
            path.moveTo(c.x, c.y - r); path.lineTo(c.x + r, c.y)
            path.lineTo(c.x, c.y + r); path.lineTo(c.x - r, c.y); path.close()
            x += tile
        }
        y += tile
    }
    onDrawBehind { drawPath(path, color, style = stroke) }
}

private fun Path.star(center: Offset, radius: Float) {
    for (start in listOf(0.0, PI / 4)) {
        for (i in 0..3) {
            val a = start + i * PI / 2
            val x = center.x + radius * cos(a).toFloat()
            val y = center.y + radius * sin(a).toFloat()
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
    }
}
