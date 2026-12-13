package io.github.magiclin99.bibleloop.ui.bible

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.magiclin99.bibleloop.AppState
import io.github.magiclin99.bibleloop.data.BookInfo
import io.github.magiclin99.bibleloop.data.RefParser
import io.github.magiclin99.bibleloop.data.SearchHit
import io.github.magiclin99.bibleloop.data.Track
import io.github.magiclin99.bibleloop.data.VerseRef
import io.github.magiclin99.bibleloop.ui.theme.LocalReaderColors
import kotlinx.coroutines.delay

private const val SHOW_MAX = 500

/**
 * 搜尋經文。多個詞用空白隔開＝都要出現。輸入「約3:16」「詩23」這類位置則直接給「前往」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(app: AppState, onBack: () -> Unit, onOpen: (VerseRef) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf<String?>(null) }
    val books by produceState<List<BookInfo>?>(null) { value = app.repo.books() }
    val index = app.index.value
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }

    val results by produceState<List<SearchHit>?>(null, query, scope) {
        if (query.isBlank()) { value = null; return@produceState }
        delay(250)
        value = app.repo.search(query, scope?.let { Track.of(it) })
    }
    val jump = remember(query, books, index) {
        val bs = books ?: return@remember null
        val idx = index ?: return@remember null
        RefParser.parse(query, idx.abbr,
            chapterCount = { ab -> bs.firstOrNull { it.abbr == ab }?.chapterCount ?: 0 },
            verseCount = { ab, ch -> bs.firstOrNull { it.abbr == ab }?.chapters?.getOrNull(ch - 1) ?: 0 })
    }
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val rc = LocalReaderColors.current

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
                    title = {
                        TextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("搜尋經文，或輸入「約3:16」") },
                            singleLine = true,
                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "清除") } },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { kb?.hide() }),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    },
                )
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = scope == null, onClick = { scope = null }, label = { Text("全部") })
                    FilterChip(selected = scope == "ot", onClick = { scope = "ot" }, label = { Text("舊約") })
                    FilterChip(selected = scope == "nt", onClick = { scope = "nt" }, label = { Text("新約") })
                }
                HorizontalDivider()
            }
        },
    ) { inner ->
        LazyColumn(contentPadding = inner, modifier = Modifier.fillMaxSize().imePadding()) {
            jump?.let { r ->
                item(key = "jump") {
                    ListItem(
                        leadingContent = { Icon(Icons.AutoMirrored.Filled.MenuBook, null, tint = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text("前往 ${index?.abbr?.get(r.abbr)} ${r.ch}:${r.v}", fontWeight = FontWeight.Bold) },
                        modifier = Modifier.clickable { onOpen(r) },
                    )
                    HorizontalDivider()
                }
            }
            val rs = results
            if (rs != null) {
                item(key = "count") {
                    Text(
                        if (rs.isEmpty()) "找不到「${query.trim()}」" else "共 ${rs.size} 節" + if (rs.size > SHOW_MAX) "，顯示前 $SHOW_MAX 節" else "",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                items(rs.take(SHOW_MAX), key = { "${it.line.abbr}${it.line.ch}:${it.line.v}" }) { h ->
                    ListItem(
                        overlineContent = { Text("${h.book} ${h.line.ch}:${h.line.v}", color = MaterialTheme.colorScheme.primary) },
                        headlineContent = { Text(highlight(h.line.text, terms, rc.flash), style = MaterialTheme.typography.bodyLarge) },
                        modifier = Modifier.clickable { onOpen(VerseRef(h.line.abbr, h.line.ch, h.line.v)) },
                    )
                }
            }
        }
    }
}

private fun highlight(text: String, terms: List<String>, bg: Color): AnnotatedString = buildAnnotatedString {
    append(text)
    for (t in terms) {
        var i = text.indexOf(t)
        while (i >= 0) {
            addStyle(SpanStyle(background = bg, fontWeight = FontWeight.Bold), i, i + t.length)
            i = text.indexOf(t, i + t.length)
        }
    }
}

