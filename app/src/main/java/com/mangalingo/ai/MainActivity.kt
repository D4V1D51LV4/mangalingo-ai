package com.mangalingo.ai

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.mangalingo.ai.browser.TabManager
import com.mangalingo.ai.floating.FloatingConsentActivity
import com.mangalingo.ai.ui.BrowserScreen
import com.mangalingo.ai.ui.HistoryScreen
import com.mangalingo.ai.ui.HomeScreen
import com.mangalingo.ai.ui.InspectorSheet
import com.mangalingo.ai.ui.MangaLingoTheme
import com.mangalingo.ai.ui.SettingsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Screen { HOME, BROWSER, SETTINGS, HISTORY }

class MainActivity : ComponentActivity() {
    private lateinit var tabs: TabManager
    private var screen by mutableStateOf(Screen.HOME)
    private var previous = Screen.HOME

    private val graph get() = (application as MangaLingoApp).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        tabs = TabManager(this, graph) { }
        handleIntent(intent)
        setContent {
            val settings by graph.settings.flow.collectAsState(initial = graph.settings.state.value)
            var favVersion by remember { mutableIntStateOf(0) }
            val favorites = remember(favVersion, screen) { graph.db.favorites() }
            MangaLingoTheme(settings.theme) {
              androidx.compose.material3.Surface(color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
                when (screen) {
                    Screen.HOME -> HomeScreen(
                        settings = settings,
                        favorites = favorites,
                        hasTabs = tabs.tabs.isNotEmpty(),
                        onOpen = { openUrl(it) },
                        onResumeBrowser = { go(Screen.BROWSER) },
                        onRemoveFavorite = { graph.db.removeFavorite(it.url); favVersion++ },
                        onSettings = { go(Screen.SETTINGS) },
                        onHistory = { go(Screen.HISTORY) },
                        onFloating = { startActivity(Intent(this, FloatingConsentActivity::class.java)) },
                    )
                    Screen.BROWSER -> {
                        BackHandler {
                            val t = tabs.current
                            if (t != null && t.webView.canGoBack()) t.goBack() else go(Screen.HOME)
                        }
                        BrowserScreen(
                            tabs = tabs,
                            sourceLang = settings.sourceLang,
                            isFavorite = { graph.db.isFavorite(it) },
                            onToggleFavorite = { u, t ->
                                if (graph.db.isFavorite(u)) graph.db.removeFavorite(u) else graph.db.addFavorite(u, t.ifBlank { u })
                                favVersion++
                            },
                            onSourceLang = { code -> lifecycleScope.launch { graph.settings.update { it.copy(sourceLang = code) }; tabs.reloadConfigAll() } },
                            onHome = { go(Screen.HOME) },
                            onSettings = { go(Screen.SETTINGS) },
                            onNewTab = { tabs.open(com.mangalingo.ai.storage.AppDatabase.DEMO_URL, newTab = true) },
                        )
                    }
                    Screen.SETTINGS -> {
                        BackHandler { go(previous.takeIf { it != Screen.SETTINGS } ?: Screen.HOME) }
                        SettingsScreen(graph, settings, onBack = { go(previous.takeIf { it != Screen.SETTINGS } ?: Screen.HOME) }, onChanged = { tabs.reloadConfigAll() })
                    }
                    Screen.HISTORY -> {
                        BackHandler { go(Screen.HOME) }
                        HistoryScreen(graph.db, onBack = { go(Screen.HOME) }, onOpen = { openUrl(it) })
                    }
                }
              }
                tabs.lastTap?.let { tap ->
                    InspectorSheet(
                        tap = tap,
                        onDismiss = { tabs.lastTap = null },
                        onSave = { text ->
                            val lang = tap.language
                            lifecycleScope.launch {
                                if (lang != null) withContext(Dispatchers.IO) { graph.translation.saveCorrection(tap.original, lang, text) }
                                tabs.tabs.firstOrNull { it.id == tap.tabId }?.updateBlock(tap.imageId, tap.index, text)
                                Toast.makeText(this@MainActivity, "Correção salva", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onReport = { note ->
                            lifecycleScope.launch(Dispatchers.IO) { graph.db.addReport(tap.url, tap.original, tap.translation, note) }
                            Toast.makeText(this, "Relato salvo no Histórico", Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }
    }

    private fun go(s: Screen) { previous = screen; screen = s }

    private fun openUrl(url: String) {
        if (tabs.tabs.isEmpty()) tabs.open(url, newTab = true) else tabs.open(url)
        go(Screen.BROWSER)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val url = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Regex("https?://\\S+").find(t)?.value }
            else -> null
        } ?: return
        tabs.open(url, newTab = true)
        go(Screen.BROWSER)
    }

    override fun onPause() {
        super.onPause()
        tabs.tabs.forEach { it.webView.onPause() }
    }

    override fun onResume() {
        super.onResume()
        tabs.tabs.forEach { it.webView.onResume() }
        FloatingConsentActivity.resumeIfPending(this)
    }

    override fun onDestroy() {
        tabs.destroyAll()
        super.onDestroy()
    }
}
