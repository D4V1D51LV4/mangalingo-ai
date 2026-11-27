package com.mangalingo.ai.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mangalingo.ai.browser.BrowserTab
import com.mangalingo.ai.browser.Phase
import com.mangalingo.ai.browser.TabManager
import com.mangalingo.ai.browser.UrlUtils
import com.mangalingo.core.translation.Languages

@Composable
fun BrowserScreen(
    tabs: TabManager,
    sourceLang: String,
    isFavorite: (String) -> Boolean,
    onToggleFavorite: (String, String) -> Unit,
    onSourceLang: (String) -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit,
    onNewTab: () -> Unit,
) {
    val tab = tabs.current ?: run { onHome(); return }
    val url by tab.url.collectAsState()
    val title by tab.title.collectAsState()
    val progress by tab.progress.collectAsState()
    val canBack by tab.canGoBack.collectAsState()
    val canFwd by tab.canGoForward.collectAsState()
    val status by tab.status.collectAsState()
    val enabled by tab.enabled.collectAsState()
    val showOriginal by tab.showOriginal.collectAsState()
    var editing by remember { mutableStateOf(false) }
    var address by remember(url, editing) { mutableStateOf(if (editing) url else url) }
    var menu by remember { mutableStateOf(false) }
    var langMenu by remember { mutableStateOf(false) }
    var tabsDialog by remember { mutableStateOf(false) }
    var fav by remember(url) { mutableStateOf(isFavorite(url)) }
    val focus = LocalFocusManager.current

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        // ---- Barra de endereço ----
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onHome) { Icon(Icons.Default.Home, "Início") }
            Row(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val secure = UrlUtils.isSecure(url) || url.startsWith("https://appassets")
                Icon(
                    if (secure) Icons.Default.Lock else Icons.Default.LockOpen,
                    if (secure) "Conexão segura" else "Conexão não segura",
                    tint = if (secure) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = address,
                    onValueChange = { address = it },
                    singleLine = true,
                    textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { tab.load(address); focus.clearFocus() }),
                    modifier = Modifier.weight(1f).testTag("address_bar").onFocusChanged { editing = it.isFocused },
                )
            }
            IconButton(onClick = { tabsDialog = true }) {
                Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Text("${tabs.tabs.size}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Mais opções") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (fav) "Remover dos favoritos" else "Adicionar aos favoritos") },
                        leadingIcon = { Icon(if (fav) Icons.Default.Star else Icons.Default.StarBorder, null) },
                        onClick = { onToggleFavorite(url, title); fav = !fav; menu = false })
                    DropdownMenuItem(text = { Text("Refazer OCR e tradução") }, leadingIcon = { Icon(Icons.Default.Refresh, null) },
                        onClick = { tab.reprocess(); menu = false })
                    DropdownMenuItem(text = { Text("Nova aba") }, leadingIcon = { Icon(Icons.Default.Add, null) },
                        onClick = { onNewTab(); menu = false })
                    DropdownMenuItem(text = { Text("Configurações") }, onClick = { onSettings(); menu = false })
                }
            }
        }
        if (progress in 1..99) LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
        else Spacer(Modifier.height(2.dp))

        // ---- Conteúdo web ----
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val version = tabs.viewVersion
            AndroidView(
                factory = { ctx -> FrameLayout(ctx) },
                update = { frame ->
                    @Suppress("UNUSED_EXPRESSION") version
                    val wv = tab.webView
                    if (wv.parent !== frame) {
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        frame.removeAllViews()
                        frame.addView(wv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                    }
                },
                modifier = Modifier.fillMaxSize().testTag("webview_container"),
            )
        }

        // ---- Barra de tradução (uma linha em paisagem, duas em retrato) ----
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            val statusBlock: @Composable (Modifier) -> Unit = { m ->
                Box(m) { StatusLine(status.phase, status.message, status.images, status.blocks, status.texts, status.busy, enabled) }
            }
            val langBlock: @Composable () -> Unit = {
                Box {
                    TextButton(onClick = { langMenu = true }, modifier = Modifier.testTag("source_lang")) {
                        Text(Languages.displayName(sourceLang) + " → PT", fontSize = 12.sp, maxLines = 1)
                    }
                    DropdownMenu(expanded = langMenu, onDismissRequest = { langMenu = false }) {
                        Languages.sources.forEach { (code, name) ->
                            DropdownMenuItem(text = { Text(name) }, onClick = { onSourceLang(code); langMenu = false; tab.reprocess() })
                        }
                    }
                }
            }
            val controls: @Composable () -> Unit = {
                IconButton(onClick = { tab.goBack() }, enabled = canBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
                IconButton(onClick = { tab.goForward() }, enabled = canFwd) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Avançar") }
                IconButton(onClick = { tab.reload() }) { Icon(Icons.Default.Refresh, "Atualizar") }
                IconButton(onClick = { tab.setShowOriginal(!showOriginal) }, enabled = enabled || showOriginal, modifier = Modifier.testTag("toggle_original")) {
                    Icon(if (showOriginal) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (showOriginal) "Mostrar tradução" else "Mostrar original")
                }
            }
            val toggle: @Composable () -> Unit = {
                FilledTonalButton(
                    onClick = { tab.setEnabled(!enabled) },
                    modifier = Modifier.testTag("translate_toggle"),
                    colors = if (!enabled) ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary)
                    else ButtonDefaults.filledTonalButtonColors(),
                    shape = RoundedCornerShape(20.dp),
                ) {
                    Icon(if (enabled) Icons.Default.Pause else Icons.Default.Translate, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (enabled) "Pausar" else "Traduzir página", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
            if (landscape) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    controls()
                    statusBlock(Modifier.weight(1f))
                    langBlock()
                    toggle()
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        statusBlock(Modifier.weight(1f))
                        langBlock()
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        controls()
                        Spacer(Modifier.weight(1f))
                        toggle()
                    }
                }
            }
        }
    }

    if (tabsDialog) {
        AlertDialog(
            onDismissRequest = { tabsDialog = false },
            title = { Text("Abas") },
            text = {
                Column {
                    tabs.tabs.forEachIndexed { i, t ->
                        val tt by t.title.collectAsState()
                        val tu by t.url.collectAsState()
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { tabs.select(i); tabsDialog = false }, modifier = Modifier.weight(1f)) {
                                Text((if (i == tabs.currentIndex) "● " else "") + tt.ifBlank { tu }, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
                            }
                            IconButton(onClick = { tabs.close(i); if (tabs.tabs.isEmpty()) { tabsDialog = false; onHome() } }) { Icon(Icons.Default.Close, "Fechar aba") }
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = { TextButton(onClick = { tabsDialog = false; onNewTab() }) { Text("Nova aba") } },
            dismissButton = { TextButton(onClick = { tabsDialog = false }) { Text("Fechar") } },
        )
    }
}

@Composable
private fun StatusLine(phase: Phase, message: String, images: Int, blocks: Int, texts: Int, busy: Int, enabled: Boolean) {
    val color = when (phase) {
        Phase.ERROR -> MaterialTheme.colorScheme.error
        Phase.DONE -> Color(0xFF5BD68A)
        Phase.PAUSED, Phase.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).testTag("status_line"), verticalAlignment = Alignment.CenterVertically) {
        if (busy > 0) CircularProgressIndicator(Modifier.size(12.dp), strokeWidth = 2.dp, color = color)
        else Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(8.dp))
        val label = when (phase) {
            Phase.ANALYZING -> "Analisando"
            Phase.TRANSLATING -> "Traduzindo"
            Phase.DONE -> "Concluído"
            Phase.ERROR -> "Erro"
            Phase.PAUSED, Phase.OFF -> "Pausado"
            Phase.IDLE -> if (enabled) "Aguardando" else "Pausado"
        }
        Column(Modifier.weight(1f)) {
            val showMsg = message.isNotBlank() && (phase == Phase.ERROR || message.startsWith("Baixando"))
            Text(
                if (showMsg) "$label: $message" else label,
                color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text("$images imagens · $blocks balões · $texts textos", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

