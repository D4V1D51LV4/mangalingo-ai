package com.mangalingo.ai.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalingo.ai.storage.AppDatabase
import com.mangalingo.ai.storage.AppSettings
import com.mangalingo.ai.storage.Favorite
import com.mangalingo.core.translation.Languages

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    settings: AppSettings,
    favorites: List<Favorite>,
    hasTabs: Boolean,
    onOpen: (String) -> Unit,
    onResumeBrowser: () -> Unit,
    onRemoveFavorite: (Favorite) -> Unit,
    onSettings: () -> Unit,
    onHistory: () -> Unit,
    onFloating: () -> Unit,
) {
    var address by rememberSaveable { mutableStateOf("") }
    var toRemove by remember { mutableStateOf<Favorite?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF3A1230), Color(0xFF1C1B3A))))
                    .padding(20.dp)
            ) {
                Column {
                    Text("MangaLingo AI", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Abra um capítulo e leia em ${Languages.targets[settings.targetLang] ?: settings.targetLang}. " +
                            "A tradução aparece direto nos balões.",
                        color = Color(0xFFE6DDEB), fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Tradução: ${settings.provider.label}\nOrigem: ${Languages.displayName(settings.sourceLang)}",
                        color = Color(0xFFFFB3C1), fontSize = 12.sp,
                    )
                }
            }
        }
        item {
            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                modifier = Modifier.fillMaxWidth().testTag("home_address"),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
                placeholder = { Text("Digite um endereço ou pesquise") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (address.isNotBlank()) onOpen(address) }),
                shape = RoundedCornerShape(16.dp),
            )
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { if (address.isNotBlank()) onOpen(address) else if (hasTabs) onResumeBrowser() else onOpen(AppDatabase.DEMO_URL) },
                    modifier = Modifier.weight(1f).height(52.dp).testTag("open_browser"),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Default.OpenInBrowser, null); Spacer(Modifier.width(8.dp))
                    Text(if (address.isBlank() && hasTabs) "Voltar ao navegador" else "Abrir navegador", fontWeight = FontWeight.Bold)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickCard("Página de teste", Icons.Default.Science, Modifier.weight(1f)) { onOpen(AppDatabase.DEMO_URL) }
                QuickCard("Modo flutuante", Icons.Default.PictureInPicture, Modifier.weight(1f), onFloating)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickCard("Histórico", Icons.Default.History, Modifier.weight(1f), onHistory)
                QuickCard("Configurações", Icons.Default.Settings, Modifier.weight(1f), onSettings)
            }
        }
        item { Text("Favoritos", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (favorites.isEmpty()) item { Text("Toque na estrela do navegador para salvar um site.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(favorites, key = { it.url }) { fav ->
            Card(
                modifier = Modifier.fillMaxWidth().combinedClickable(onClick = { onOpen(fav.url) }, onLongClick = { toRemove = fav }),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(16.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Bookmark, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(fav.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fav.url, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item {
            Text(
                "Privacidade: com o tradutor no aparelho, OCR e tradução acontecem localmente. " +
                    "Provedores remotos só são usados se você configurar e autorizar.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    toRemove?.let { fav ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Remover favorito?") },
            text = { Text(fav.title) },
            confirmButton = { TextButton(onClick = { onRemoveFavorite(fav); toRemove = null }) { Text("Remover") } },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun QuickCard(label: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = modifier.height(76.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        }
    }
}
