package io.github.magiclin99.bibleloop.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.magiclin99.bibleloop.data.Track

/** 沿用網頁版的紙張色系（style.css 的 :root），不跟動態取色：讀經器要的是穩定的閱讀底色。 */
private val Light = lightColorScheme(
    primary = Color(0xFF7A5C3E),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEBDDC8),
    onPrimaryContainer = Color(0xFF2B2620),
    secondary = Color(0xFF3A6B53),
    secondaryContainer = Color(0xFFD5E8DC),
    onSecondaryContainer = Color(0xFF13261C),
    tertiary = Color(0xFF8A5A2B),
    tertiaryContainer = Color(0xFFF3DDC4),
    background = Color(0xFFF5F0E6),
    onBackground = Color(0xFF2B2620),
    surface = Color(0xFFF5F0E6),
    onSurface = Color(0xFF2B2620),
    surfaceVariant = Color(0xFFECE3D0),
    onSurfaceVariant = Color(0xFF6B6357),
    surfaceContainerLowest = Color(0xFFFBF8F2),
    surfaceContainerLow = Color(0xFFF1EBDF),
    surfaceContainer = Color(0xFFEFE8D8),
    surfaceContainerHigh = Color(0xFFE9E1CF),
    surfaceContainerHighest = Color(0xFFE3DAC6),
    outline = Color(0xFFB9AE98),
    outlineVariant = Color(0xFFDDD3BF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFC9A878),
    onPrimary = Color(0xFF1A1710),
    primaryContainer = Color(0xFF4A3B27),
    onPrimaryContainer = Color(0xFFECE5D6),
    secondary = Color(0xFF6BBF93),
    secondaryContainer = Color(0xFF1F3B2C),
    onSecondaryContainer = Color(0xFFCDEBD9),
    tertiary = Color(0xFFD29A5C),
    tertiaryContainer = Color(0xFF4A321A),
    background = Color(0xFF17150F),
    onBackground = Color(0xFFECE5D6),
    surface = Color(0xFF17150F),
    onSurface = Color(0xFFECE5D6),
    surfaceVariant = Color(0xFF241F14),
    onSurfaceVariant = Color(0xFFA49B88),
    surfaceContainerLowest = Color(0xFF110F0A),
    surfaceContainerLow = Color(0xFF1C1912),
    surfaceContainer = Color(0xFF201D15),
    surfaceContainerHigh = Color(0xFF2A261C),
    surfaceContainerHighest = Color(0xFF353022),
    outline = Color(0xFF6E6553),
    outlineVariant = Color(0xFF35301F),
)

@Immutable
data class ReaderColors(
    val nt: Color,
    val ot: Color,
    val read: Color,
    val noteBg: Color,
    val flash: Color,
    val speaking: Color,
    val marker: Color,
) {
    fun track(t: Track) = if (t == Track.NT) nt else ot
}

private val LightReader = ReaderColors(
    nt = Color(0xFF3A6B53), ot = Color(0xFF8A5A2B), read = Color(0xFF3A8F5E),
    noteBg = Color(0xFFECE3D0), flash = Color(0xFFFFE4A1), speaking = Color(0x3D7A5C3E),
    marker = Color(0xFFA0805C),
)
private val DarkReader = ReaderColors(
    nt = Color(0xFF6BBF93), ot = Color(0xFFD29A5C), read = Color(0xFF5FC487),
    noteBg = Color(0xFF241F14), flash = Color(0xFF5A4718), speaking = Color(0x40C9A878),
    marker = Color(0xFFB59563),
)

val LocalReaderColors = staticCompositionLocalOf { LightReader }

@Composable
fun BibleTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalReaderColors provides if (dark) DarkReader else LightReader) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
