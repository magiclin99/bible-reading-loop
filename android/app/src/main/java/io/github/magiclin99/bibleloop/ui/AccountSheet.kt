package io.github.magiclin99.bibleloop.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import kotlinx.coroutines.launch

/** 帳號與同步：以 Google 登入後，已讀標記與每日讀經的位置跟網頁版、其他裝置同步。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(app: AppState, onDismiss: () -> Unit) {
    val status by app.sync.status.collectAsState()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val email = status.email
            Icon(
                when { email == null -> Icons.Default.CloudOff; status.error -> Icons.Default.CloudSync; else -> Icons.Default.CloudDone },
                null, tint = MaterialTheme.colorScheme.primary,
            )
            Text(if (email == null) "跨裝置同步" else email, style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    email == null -> "以 Google 登入後，已讀標記與每日讀經讀到哪裡，會和網頁版、其他裝置同步。沒登入也能照常使用，進度存在這台裝置上。"
                    status.busy -> "同步中…"
                    status.error -> "同步失敗，會自動重試"
                    else -> "已開啟跨裝置同步"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (email == null) Button(enabled = !working && activity != null, modifier = Modifier.fillMaxWidth(), onClick = {
                working = true
                scope.launch { app.sync.signIn(activity!!); working = false; if (app.sync.signedIn) onDismiss() }
            }) { Text("以 Google 登入") }
            else {
                Button(enabled = !status.busy, modifier = Modifier.fillMaxWidth(), onClick = { scope.launch { app.sync.syncNow() } }) { Text("立即同步") }
                OutlinedButton(enabled = activity != null, modifier = Modifier.fillMaxWidth(), onClick = {
                    scope.launch { app.sync.signOut(activity!!); onDismiss() }
                }) { Text("登出") }
            }
        }
    }
}

/** 剛登入、這台和帳號的位置不同時問一次（地雷 15）。已讀標記不受影響，兩邊照常合併。 */
@Composable
fun LinkDialog(app: AppState) {
    val q by app.sync.link.collectAsState()
    val it = q ?: return
    val idx = app.index.collectAsState().value
    fun label(day: Int, t: io.github.magiclin99.bibleloop.data.Track) =
        "第 $day 天 · " + (idx?.days?.getOrNull(day - 1)?.get(t)?.ref ?: t.label)
    AlertDialog(
        onDismissRequest = {},
        title = { Text("要接續哪裡的進度？") },
        text = { Text("這台裝置和帳號裡記的讀經位置不一樣。已讀標記會自動合併，不受影響。") },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { app.sync.chooseLink(false) }) { Text("帳號裡的：${label(it.remoteDay, it.remoteTrack)}") }
                TextButton(onClick = { app.sync.chooseLink(true) }) { Text("這台裝置：${label(it.localDay, it.localTrack)}") }
            }
        },
    )
}
