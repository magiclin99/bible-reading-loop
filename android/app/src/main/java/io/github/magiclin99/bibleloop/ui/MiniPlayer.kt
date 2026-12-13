package io.github.magiclin99.bibleloop.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.audio.AudioController

private fun fmt(s: Double): String {
    val n = s.toInt().coerceAtLeast(0)
    return "%d:%02d".format(n / 60, n % 60)
}

private fun rateLabel(r: Float) = (if (r % 1f == 0f) r.toInt().toString() else r.toString()) + "×"

/** 朗讀中才出現的播放列：播放/暫停、進度、語速、整段讀完自動接下一段、關閉。點標題回到正在唸的地方。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiniPlayer(app: AppState, onOpen: (String) -> Unit) {
    val session by app.audio.session.collectAsState()
    val s = session ?: return
    val pos by app.audio.pos.collectAsState()
    val rate by app.prefs.rate.collectAsState()
    val autoNext by app.prefs.autoNext.collectAsState()
    var drag by remember { mutableStateOf<Float?>(null) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(start = 8.dp, end = 4.dp, top = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = app.audio::toggle) {
                    Icon(if (pos.playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (pos.playing) "暫停" else "播放")
                }
                Column(Modifier.weight(1f).clickable { onOpen(s.key) }.padding(horizontal = 10.dp)) {
                    Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    val shown = drag?.let { it * pos.total } ?: pos.pos
                    Text(
                        "${fmt(shown)} / ${fmt(pos.total)}　${s.subtitle}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                TextButton(onClick = {
                    val r = AudioController.RATES[(AudioController.RATES.indexOf(rate) + 1) % AudioController.RATES.size]
                    app.prefs.setRate(r)
                    app.audio.setRate(r)
                }) { Text(rateLabel(rate)) }
                IconToggleButton(checked = autoNext, onCheckedChange = {
                    app.prefs.setAutoNext(it)
                    app.toast(if (it) "讀完會自動播下一段" else "已關閉自動播下一段")
                }) {
                    Icon(Icons.Default.PlaylistPlay, "自動播下一段",
                        tint = if (autoNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                }
                IconButton(onClick = app.audio::stop) { Icon(Icons.Default.Close, "關閉朗讀", Modifier.size(20.dp)) }
            }
            Slider(
                value = drag ?: if (pos.total > 0) (pos.pos / pos.total).toFloat().coerceIn(0f, 1f) else 0f,
                onValueChange = { drag = it },
                onValueChangeFinished = { drag?.let { app.audio.seekTotal(it * pos.total) }; drag = null },
                modifier = Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 8.dp),
                colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}
