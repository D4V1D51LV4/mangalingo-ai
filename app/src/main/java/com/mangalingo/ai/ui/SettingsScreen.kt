package com.mangalingo.ai.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mangalingo.ai.AppGraph
import com.mangalingo.ai.BuildConfig
import com.mangalingo.ai.storage.AppSettings
import com.mangalingo.ai.storage.FontChoice
import com.mangalingo.ai.storage.OcrQuality
import com.mangalingo.ai.storage.ProviderType
import com.mangalingo.ai.storage.SecureStore
import com.mangalingo.ai.storage.ThemeChoice
import com.mangalingo.core.translation.Languages
import com.mangalingo.core.translation.TranslationStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(graph: AppGraph, settings: AppSettings, onBack: () -> Unit, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    fun upd(f: (AppSettings) -> AppSettings) { scope.launch { graph.settings.update(f); onChanged() } }
    var confirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var cacheInfo by remember { mutableStateOf("") }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(refresh) {
        cacheInfo = withContext(Dispatchers.IO) {
            "${graph.db.countTranslations()} traduções em cache · ${graph.resultCache.sizeBytes() / 1024} KB de resultados de imagem"
        }
        models = graph.mlkit.downloadedModels()
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
            Text("Configurações", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Section("Idiomas") {
                Choice("Idioma de origem", Languages.sources.toList(), settings.sourceLang) { v -> upd { it.copy(sourceLang = v) } }
                Choice("Idioma de destino", Languages.targets.toList(), settings.targetLang) { v -> upd { it.copy(targetLang = v) } }
            }
            Section("Tradução") {
                Toggle("Traduzir automaticamente ao abrir páginas", settings.autoTranslate) { v -> upd { it.copy(autoTranslate = v) } }
                Toggle("Traduzir texto HTML", settings.translateHtml) { v -> upd { it.copy(translateHtml = v) } }
                Toggle("Traduzir texto nas imagens (OCR)", settings.translateImages) { v -> upd { it.copy(translateImages = v) } }
                Choice("Estilo", TranslationStyle.entries.map { it.name to it.label }, settings.style.name) { v -> upd { it.copy(style = TranslationStyle.valueOf(v)) } }
                Toggle("Manter honoríficos (-san, -kun, -nim…)", settings.keepHonorifics) { v -> upd { it.copy(keepHonorifics = v) } }
                Toggle("Traduzir onomatopeias", settings.translateSfx) { v -> upd { it.copy(translateSfx = v) } }
                Text("Honoríficos e onomatopeias são aplicados plenamente pelos provedores com IA; o tradutor no aparelho traduz balão a balão.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                var glossary by remember(settings.glossary) { mutableStateOf(settings.glossary) }
                OutlinedTextField(
                    value = glossary, onValueChange = { glossary = it },
                    label = { Text("Glossário (um por linha: original = tradução)") },
                    modifier = Modifier.fillMaxWidth(), minLines = 3,
                )
                TextButton(onClick = { upd { it.copy(glossary = glossary) } }, enabled = glossary != settings.glossary) { Text("Salvar glossário") }
            }
            Section("Imagens e exibição") {
                Choice("Qualidade do OCR", OcrQuality.entries.map { it.name to it.label }, settings.ocrQuality.name) { v -> upd { it.copy(ocrQuality = OcrQuality.valueOf(v)) } }
                Toggle("Remover texto original dos balões (restauração local)", settings.removeOriginalText) { v -> upd { it.copy(removeOriginalText = v) } }
                Toggle("Mostrar original ao tocar no balão", settings.showOriginalOnTap) { v -> upd { it.copy(showOriginalOnTap = v) } }
                Text("Confiança mínima do OCR: ${(settings.minConfidence * 100).toInt()}%", fontSize = 14.sp)
                Slider(value = settings.minConfidence, onValueChange = { v -> upd { it.copy(minConfidence = v) } }, valueRange = 0f..0.9f, steps = 8)
                Text("Tamanho da fonte: ${(settings.fontScale * 100).toInt()}%", fontSize = 14.sp)
                Slider(value = settings.fontScale, onValueChange = { v -> upd { it.copy(fontScale = v) } }, valueRange = 0.6f..1.6f, steps = 9)
                Choice("Fonte da tradução", FontChoice.entries.map { it.name to it.label }, settings.font.name) { v -> upd { it.copy(font = FontChoice.valueOf(v)) } }
                Choice("Tema do app", ThemeChoice.entries.map { it.name to it.label }, settings.theme.name) { v -> upd { it.copy(theme = ThemeChoice.valueOf(v)) } }
            }
            Section("Provedor de tradução") {
                Choice("Provedor", ProviderType.entries.map { it.name to it.label }, settings.provider.name) { v -> upd { it.copy(provider = ProviderType.valueOf(v)) } }
                when (settings.provider) {
                    ProviderType.MLKIT -> {
                        Toggle("Baixar modelos somente via Wi‑Fi", settings.wifiOnlyModels) { v -> upd { it.copy(wifiOnlyModels = v) } }
                        Text("Modelos baixados: " + (models.joinToString { Languages.displayName(it) }.ifBlank { "nenhum" }), fontSize = 13.sp)
                        Text("Cada idioma usa ~30 MB, baixado do Google na primeira tradução. Depois funciona offline.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (models.isNotEmpty()) OutlinedButton(onClick = {
                            confirm = "Apagar os modelos de tradução baixados?" to {
                                scope.launch { models.filter { it != "en" }.forEach { graph.mlkit.deleteModel(it) }; refresh++ }
                            }
                        }) { Text("Apagar modelos baixados") }
                    }
                    ProviderType.CLAUDE -> {
                        SecretField("Chave de API da Anthropic", graph, SecureStore.CLAUDE_KEY)
                        var model by remember(settings.claudeModel) { mutableStateOf(settings.claudeModel) }
                        OutlinedTextField(value = model, onValueChange = { model = it }, label = { Text("Modelo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { upd { it.copy(claudeModel = model.trim()) } }, enabled = model.trim() != settings.claudeModel && model.isNotBlank()) { Text("Salvar modelo") }
                        Text("Padrão: ${AppSettings.DEFAULT_CLAUDE_MODEL}. Cobrança por uso na sua conta Anthropic; uma página costuma usar poucos milhares de tokens. Requer internet.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    ProviderType.OPENAI_COMPAT -> {
                        var u by remember(settings.openAiBaseUrl) { mutableStateOf(settings.openAiBaseUrl) }
                        var m by remember(settings.openAiModel) { mutableStateOf(settings.openAiModel) }
                        OutlinedTextField(value = u, onValueChange = { u = it }, label = { Text("URL base (…/v1)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = m, onValueChange = { m = it }, label = { Text("Modelo") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        TextButton(onClick = { upd { it.copy(openAiBaseUrl = u.trim(), openAiModel = m.trim()) } }) { Text("Salvar servidor") }
                        SecretField("Chave de API (opcional)", graph, SecureStore.OPENAI_KEY)
                    }
                }
                if (settings.provider.remote) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "Este provedor envia o TEXTO reconhecido (não as imagens) e o título da página para o servidor configurado. O OCR continua no aparelho.",
                                fontSize = 13.sp, color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Toggle("Autorizo o envio de texto para este provedor", settings.remoteConsent) { v -> upd { it.copy(remoteConsent = v) } }
                        }
                    }
                }
            }
            Section("Privacidade e dados") {
                Toggle("Salvar histórico local de páginas", settings.saveHistory) { v -> upd { it.copy(saveHistory = v) } }
                Text(cacheInfo, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { confirm = "Apagar o cache de traduções e resultados de imagem? (correções manuais são mantidas)" to { graph.clearAllCaches(false); refresh++ } }) { Text("Limpar cache") }
                    OutlinedButton(onClick = { confirm = "Apagar também suas correções manuais?" to { graph.clearAllCaches(true); refresh++ } }) { Text("Limpar correções") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { confirm = "Apagar histórico de navegação do MangaLingo?" to { scope.launch(Dispatchers.IO) { graph.db.clearHistory() } } }) { Text("Limpar histórico") }
                    OutlinedButton(onClick = {
                        confirm = "Apagar cookies e dados de sites do navegador integrado?" to {
                            android.webkit.CookieManager.getInstance().removeAllCookies(null)
                            android.webkit.WebStorage.getInstance().deleteAllData()
                        }
                    }) { Text("Limpar dados de sites") }
                }
                Text(
                    "O app não registra o conteúdo lido em logs, não coleta credenciais e não contorna paywalls, DRM ou login. Use apenas com conteúdo que você tem direito de acessar.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Section("Sobre") {
                Text("MangaLingo AI ${BuildConfig.VERSION_NAME} (${BuildConfig.APPLICATION_ID})", fontSize = 13.sp)
                Text("OCR: ML Kit Text Recognition v2 (latim, japonês, coreano, chinês) no aparelho. Tradução: ML Kit Translate no aparelho, ou Claude / servidor compatível com OpenAI configurados por você.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    confirm?.let { (msg, action) ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { action(); confirm = null }) { Text("Confirmar") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
private fun Choice(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
        Box {
            TextButton(onClick = { open = true }) {
                Text(options.firstOrNull { it.first == selected }?.second ?: selected, fontSize = 13.sp)
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (k, v) -> DropdownMenuItem(text = { Text(v) }, onClick = { onSelect(k); open = false }) }
            }
        }
    }
}

@Composable
private fun SecretField(label: String, graph: AppGraph, name: String) {
    var value by remember { mutableStateOf("") }
    var has by remember { mutableStateOf(graph.secure.has(name)) }
    OutlinedTextField(
        value = value, onValueChange = { value = it },
        label = { Text(if (has) "$label (salva — digite para substituir)" else label) },
        singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
    )
    Row {
        TextButton(onClick = { graph.secure.put(name, value.trim()); value = ""; has = graph.secure.has(name) }, enabled = value.isNotBlank()) { Text("Salvar chave") }
        if (has) TextButton(onClick = { graph.secure.put(name, null); has = false }) { Text("Remover chave") }
    }
}
