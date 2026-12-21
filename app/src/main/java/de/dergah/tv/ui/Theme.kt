package de.dergah.tv.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

object Pal {
    val Bg = Color(0xFF070B11)
    val Surface = Color(0xFF111824)
    val Surface2 = Color(0xFF1A2333)
    val Focus = Color(0xFF26355A)
    val Gold = Color(0xFFE8B54D)
    val GoldDark = Color(0xFFB8862B)
    val Emerald = Color(0xFF22B07D)
    val Text = Color(0xFFF2F4F7)
    val Sub = Color(0xFF98A2B3)
    val Red = Color(0xFFE5484D)
    val Blue = Color(0xFF3E8BFF)
    val bgBrush: Brush = Brush.radialGradient(
        colors = listOf(Color(0xFF17294A), Color(0xFF0B1220), Bg),
        center = Offset(300f, 0f),
        radius = 2000f,
    )
}

@Composable
fun DergahTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Pal.Gold,
            onPrimary = Color.Black,
            background = Pal.Bg,
            surface = Pal.Surface,
            onSurface = Pal.Text,
            onBackground = Pal.Text,
        ),
        content = content,
    )
}

object DIcons {
    private fun icon(name: String, d: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            pathFillType = PathFillType.NonZero,
            fill = SolidColor(Color.White),
        ).build()

    val Tv: ImageVector by lazy {
        icon("tv", "M21,3H3C1.9,3 1,3.9 1,5v12c0,1.1 0.9,2 2,2h5v2h8v-2h5c1.1,0 2,-0.9 2,-2V5C23,3.9 22.1,3 21,3zM21,17H3V5h18V17z")
    }
    val Movie: ImageVector by lazy {
        icon("movie", "M18,4l2,4h-3l-2,-4h-2l2,4h-3l-2,-4H8l2,4H7L5,4H4C2.9,4 2,4.9 2,6v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V4H18z")
    }
    val Series: ImageVector by lazy {
        icon("series", "M4,6H2v14c0,1.1 0.9,2 2,2h14v-2H4V6zM20,2H8C6.9,2 6,2.9 6,4v12c0,1.1 0.9,2 2,2h12c1.1,0 2,-0.9 2,-2V4C22,2.9 21.1,2 20,2zM12,14.5v-9l6,4.5L12,14.5z")
    }
    val Mic: ImageVector by lazy {
        icon("mic", "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z")
    }
    val Pause: ImageVector by lazy { icon("pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z") }
    val Audio: ImageVector by lazy {
        icon("audio", "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05C15.48,15.29 16.5,13.77 16.5,12z")
    }
    val Subtitles: ImageVector by lazy {
        icon("subs", "M20,4H4C2.9,4 2,4.9 2,6v12c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V6C22,4.9 21.1,4 20,4zM4,12h4v2H4V12zM14,18H4v-2h10V18zM20,18h-4v-2h4V18zM20,14H10v-2h10V14z")
    }
    val Archive: ImageVector by lazy {
        icon("archive", "M13,3c-4.97,0 -9,4.03 -9,9H1l3.89,3.89 0.07,0.14L9,12H6c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9zM12,8v5l4.28,2.54 0.72,-1.21 -3.5,-2.08V8H12z")
    }
}
