package io.github.magiclin99.bibleloop.ui.bible

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.data.BookInfo
import io.github.magiclin99.bibleloop.data.Books
import io.github.magiclin99.bibleloop.data.ChapterKey
import io.github.magiclin99.bibleloop.ui.LocalChrome
import io.github.magiclin99.bibleloop.ui.daily.Loading
import io.github.magiclin99.bibleloop.ui.readerBottomPadding

/** 書卷目錄：舊約/新約分頁，點書卷展開章號格子，點章去讀。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BookPickerScreen(
    app: AppState,
    current: ChapterKey?,
    onBack: (() -> Unit)?,
    onOpenSearch: () -> Unit,
    onPick: (ChapterKey) -> Unit,
) {
    val books by produceState<List<BookInfo>?>(null) { value = app.repo.books() }
    val all = books ?: return Loading()
    var ot by remember { mutableStateOf(current?.let { Books.isOT(it.abbr) } ?: true) }
    var expanded by remember { mutableStateOf(current?.abbr) }
    val shown = all.filter { Books.isOT(it.abbr) == ot }
    val list = rememberLazyListState()
    val chrome = LocalChrome.current
    LaunchedEffect(ot) {
        val i = shown.indexOfFirst { it.abbr == expanded }
        list.scrollToItem(if (i >= 0) i else 0)
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("聖經") },
                    navigationIcon = { if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                    actions = { IconButton(onClick = onOpenSearch) { Icon(Icons.Default.Search, "搜尋") } },
                )
                PrimaryTabRow(selectedTabIndex = if (ot) 0 else 1) {
                    Tab(selected = ot, onClick = { ot = true }, text = { Text("舊約") })
                    Tab(selected = !ot, onClick = { ot = false }, text = { Text("新約") })
                }
            }
        },
    ) { inner ->
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(top = inner.calculateTopPadding(), bottom = if (onBack == null) readerBottomPadding(chrome) else inner.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(shown, key = { it.abbr }) { b ->
                val open = expanded == b.abbr
                Column {
                    Row(
                        Modifier.fillMaxWidth().clickable { expanded = if (open) null else b.abbr }.padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            b.abbr, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp),
                        )
                        Text(b.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${b.chapterCount} ${Books.unit(b.abbr)}", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.padding(start = 8.dp).size(20.dp))
                    }
                    AnimatedVisibility(open) {
                        FlowRow(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            maxItemsInEachRow = 6,
                        ) {
                            (1..b.chapterCount).forEach { ch ->
                                val k = ChapterKey(b.abbr, ch)
                                val mod = Modifier.weight(1f)
                                if (k == current) FilledTonalButton(onClick = { onPick(k) }, modifier = mod, contentPadding = PaddingValues(0.dp)) { Text("$ch") }
                                else OutlinedButton(onClick = { onPick(k) }, modifier = mod, contentPadding = PaddingValues(0.dp)) { Text("$ch") }
                            }
                            // 最後一排補空位，格子才不會被拉寬
                            repeat((6 - b.chapterCount % 6) % 6) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}
