package io.github.magiclin99.bibleloop.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import io.github.magiclin99.bibleloop.data.Track

/*
 * 閱讀配色。原則（數字是 WCAG 對比度，用 scratch 腳本實算過）：
 * - 不用純白底、純黑字：對比過高（21:1）在長時間閱讀時刺眼、字會「發光」。
 *   亮色主題經文約 11–13:1，夜間約 10–12:1，都遠高於 AA 的 4.5:1 又不刺眼。
 * - 暖色底：米白與護眼米黃少一點藍光成分，紙張感，適合長時間讀。
 * - 夜間不用純黑底配純白字（halation 字會暈開），用深暖灰底配米灰字；
 *   想省 OLED 電又不怕暗的，另有「純黑」，字刻意調暗到 10:1。
 * - 次要文字（經節號、註解標號、章標、範圍）是小字，一律 ≥ 4.5:1。
 * - 新舊約色、連結色在各自底色上 ≥ 5.5:1；夜間的彩度降低，避免在暗底上振動。
 */
@Immutable
data class Palette(
    val key: String,
    val label: String,
    val dark: Boolean,
    val bg: Color,
    val ink: Color,
    val soft: Color,
    val marker: Color,
    val primary: Color,
    val onPrimary: Color,
    val nt: Color,
    val ot: Color,
    val read: Color,
    val noteBg: Color,
    val link: Color,
    val flash: Color,
    val speaking: Color,
)

object Palettes {
    /** 米白：預設亮色。經文 13.3:1、次要 6.3:1、註標 4.6:1 */
    val Paper = Palette(
        "paper", "米白", false,
        bg = Color(0xFFF6F1E7), ink = Color(0xFF2B2620), soft = Color(0xFF5E574B), marker = Color(0xFF87683F),
        primary = Color(0xFF7A5C3E), onPrimary = Color.White,
        nt = Color(0xFF33614A), ot = Color(0xFF7E5226), read = Color(0xFF2F7D50),
        noteBg = Color(0xFFECE4D2), link = Color(0xFF6E5235),
        flash = Color(0xFFFFE4A1), speaking = Color(0x337A5C3E),
    )

    /** 護眼米黃：更暖、對比再低一點（經文 10.7:1），適合長時間或傍晚讀 */
    val Sepia = Palette(
        "sepia", "護眼", false,
        bg = Color(0xFFF1E7D0), ink = Color(0xFF3A2E20), soft = Color(0xFF63543F), marker = Color(0xFF80613A),
        primary = Color(0xFF75552F), onPrimary = Color.White,
        nt = Color(0xFF335C45), ot = Color(0xFF7A4F24), read = Color(0xFF2F7449),
        noteBg = Color(0xFFE6D9BC), link = Color(0xFF6A4E30),
        flash = Color(0xFFF5D88A), speaking = Color(0x3375552F),
    )

    /** 夜間：深暖灰底、米灰字（經文 11.9:1），不用純黑純白 */
    val Night = Palette(
        "night", "夜間", true,
        bg = Color(0xFF1C1A16), ink = Color(0xFFDCD5C7), soft = Color(0xFFA39A88), marker = Color(0xFFB89A6C),
        primary = Color(0xFFC9A878), onPrimary = Color(0xFF1A1710),
        nt = Color(0xFF79C39C), ot = Color(0xFFD6A066), read = Color(0xFF6CC28F),
        noteBg = Color(0xFF26231D), link = Color(0xFFD2B386),
        flash = Color(0xFF5A4718), speaking = Color(0x40C9A878),
    )

    /** 純黑：OLED 省電、全暗環境。字刻意調暗（10.4:1）避免在黑底上暈開 */
    val Black = Palette(
        "black", "純黑", true,
        bg = Color(0xFF000000), ink = Color(0xFFBDB6A8), soft = Color(0xFF8C8577), marker = Color(0xFF9C845F),
        primary = Color(0xFFB59769), onPrimary = Color(0xFF14110B),
        nt = Color(0xFF6AAE8A), ot = Color(0xFFC1905B), read = Color(0xFF5FAE80),
        noteBg = Color(0xFF14120F), link = Color(0xFFBFA27A),
        flash = Color(0xFF4A3A14), speaking = Color(0x38B59769),
    )

    val all = listOf(Paper, Sepia, Night, Black)

    /** "system" = 跟隨系統：亮→米白、暗→夜間 */
    fun resolve(key: String, systemDark: Boolean): Palette =
        all.firstOrNull { it.key == key } ?: if (systemDark) Night else Paper
}

private fun Palette.scheme(): ColorScheme {
    // 各層表面由底色往字色微微靠近：層次靠明度差，而不是加陰影或換色相
    fun tone(t: Float) = lerp(bg, ink, t)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = lerp(bg, primary, if (dark) 0.28f else 0.18f), onPrimaryContainer = ink,
        secondary = nt, onSecondary = onPrimary,
        secondaryContainer = lerp(bg, nt, if (dark) 0.28f else 0.16f), onSecondaryContainer = ink,
        tertiary = ot, tertiaryContainer = lerp(bg, ot, 0.18f), onTertiaryContainer = ink,
        background = bg, onBackground = ink,
        surface = bg, onSurface = ink,
        surfaceVariant = noteBg, onSurfaceVariant = soft,
        surfaceContainerLowest = bg,
        surfaceContainerLow = tone(0.03f),
        surfaceContainer = tone(0.05f),
        surfaceContainerHigh = tone(0.08f),
        surfaceContainerHighest = tone(0.11f),
        inverseSurface = ink, inverseOnSurface = bg,
        outline = tone(0.35f), outlineVariant = tone(0.13f),
    )
}

@Immutable
data class ReaderColors(
    val nt: Color,
    val ot: Color,
    val read: Color,
    val noteBg: Color,
    val flash: Color,
    val speaking: Color,
    val marker: Color,
    val link: Color,
) {
    fun track(t: Track) = if (t == Track.NT) nt else ot
}

private fun Palette.reader() = ReaderColors(nt, ot, read, noteBg, flash, speaking, marker, link)

/**
 * 經文排版。預設 18sp：中文字筆畫密，比 Material 內文的 16sp 大一級才不吃力，
 * 也是主流中文閱讀 App 的預設區間（17–19sp）。用 sp，所以跟著系統字體大小一起放大。
 * 行高 1.8 倍：中文沒有字間空白，行距要比英文（約 1.5）寬，W3C 中文排版需求建議 1.5–2。
 */
@Immutable
data class ReaderStyle(
    val size: TextUnit = 18.sp,
    val lineHeight: Float = 1.8f,
    val family: FontFamily = FontFamily.Default,
) {
    /** 註解是次要但也是長文，比經文小一級（約 16sp） */
    val noteSize get() = size * 0.88f
}

val LocalReaderColors = staticCompositionLocalOf { Palettes.Paper.reader() }
val LocalReaderStyle = staticCompositionLocalOf { ReaderStyle() }

@Composable
fun BibleTheme(themeKey: String = "system", style: ReaderStyle = ReaderStyle(), content: @Composable () -> Unit) {
    val p = Palettes.resolve(themeKey, isSystemInDarkTheme())
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        // 主題不一定跟系統同明暗，狀態列與導覽列圖示的深淺要跟著主題
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !p.dark
            isAppearanceLightNavigationBars = !p.dark
        }
    }
    CompositionLocalProvider(LocalReaderColors provides p.reader(), LocalReaderStyle provides style) {
        MaterialTheme(colorScheme = p.scheme(), content = content)
    }
}
