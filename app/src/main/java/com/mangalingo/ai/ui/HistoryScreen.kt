package com.mangalingo.ai.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalingo.ai.storage.AppDatabase
import com.mangalingo.ai.storage.ErrorReport
import com.mangalingo.ai.storage.HistoryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(db: AppDatabase, onBack: () -> Unit, onOpen: (String) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var history by remember { mutableStateOf<List<HistoryEntry>>(emptyList()) }
    var reports by remember { mutableStateOf<List<ErrorReport>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    val ctx = LocalContext.current
    LaunchedEffect(reload) {
        withContext(Dispatchers.IO) { history = db.history(); reports = db.reports() }
    }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Histórico", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                if (tab == 0) db.clearHistory() else db.clearReports()
                reload++
            }) { Text("Limpar") }
        }
        TabRow(selectedTabIndex = tab) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Páginas") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Relatos de erro") })
        }
        if (tab == 0) {
            LazyColumn {
                if (history.isEmpty()) item { Text("Nenhuma página ainda.", Modifier.padding(16.dp)) }
                items(history, key = { it.url }) { h ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(h.url) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(h.title.ifBlank { h.url }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(h.url, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${fmt.format(Date(h.lastVisit))} · ${h.images} imagens · ${h.texts} textos traduzidos", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    HorizontalDivider()
                }
            }
        } else {
            Column {
                if (reports.isNotEmpty()) TextButton(onClick = {
                    val text = reports.joinToString("\n\n") { r -> "URL: ${r.url}\nOriginal: ${r.original}\nTradução: ${r.translation}\nNota: ${r.note}" }
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
                    ctx.startActivity(Intent.createChooser(send, "Exportar relatos"))
                }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Exportar/compartilhar relatos") }
                LazyColumn {
                    if (reports.isEmpty()) item { Text("Nenhum relato. Toque num balão traduzido › Reportar erro.", Modifier.padding(16.dp)) }
                    items(reports, key = { it.id }) { r ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(r.original, fontWeight = FontWeight.SemiBold)
                            Text("→ ${r.translation}")
                            if (r.note.isNotBlank()) Text("Nota: ${r.note}", fontSize = 12.sp)
                            Text("${fmt.format(Date(r.created))} · ${r.url}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
