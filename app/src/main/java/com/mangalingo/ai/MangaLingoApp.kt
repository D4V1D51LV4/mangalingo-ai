package com.mangalingo.ai

import android.app.Application
import com.mangalingo.ai.image.ImageLoader
import com.mangalingo.ai.image.ImagePipeline
import com.mangalingo.ai.ocr.OcrEngine
import com.mangalingo.ai.storage.AppDatabase
import com.mangalingo.ai.storage.ResultCache
import com.mangalingo.ai.storage.SecureStore
import com.mangalingo.ai.storage.SettingsRepository
import com.mangalingo.ai.translation.ClaudeTranslator
import com.mangalingo.ai.translation.MlKitTranslator
import com.mangalingo.ai.translation.OpenAiCompatibleTranslator
import com.mangalingo.ai.translation.TranslationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Injeção de dependência manual (grafo único por processo). */
class AppGraph(app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsRepository(app, scope)
    val db = AppDatabase(app)
    val secure = SecureStore(app)
    val resultCache = ResultCache(app.cacheDir)
    val ocr = OcrEngine()
    val mlkit = MlKitTranslator(wifiOnly = { settings.state.value.wifiOnlyModels })
    val claude = ClaudeTranslator(apiKey = { secure.get(SecureStore.CLAUDE_KEY) }, model = { settings.state.value.claudeModel })
    val openAi = OpenAiCompatibleTranslator(
        baseUrl = { settings.state.value.openAiBaseUrl },
        model = { settings.state.value.openAiModel },
        apiKey = { secure.get(SecureStore.OPENAI_KEY) },
    )
    val translation = TranslationService(db, { settings.state.value }, mlkit, claude, openAi)
    val images = ImageLoader(app)
    val pipeline = ImagePipeline(ocr, translation, resultCache, { settings.state.value })

    fun clearAllCaches(includeCorrections: Boolean) {
        scope.launch(Dispatchers.IO) {
            db.clearTranslations(includeCorrections)
            resultCache.clear()
        }
    }
}

class MangaLingoApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        graph.scope.launch(Dispatchers.IO) { runCatching { graph.db.trimTranslations() } }
    }
}
