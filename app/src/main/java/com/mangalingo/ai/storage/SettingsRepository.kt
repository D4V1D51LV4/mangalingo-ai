package com.mangalingo.ai.storage

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.mangalingo.core.translation.Languages
import com.mangalingo.core.translation.TranslationStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CoroutineScope

private val Context.dataStore by preferencesDataStore(name = "settings")

enum class ProviderType(val label: String, val remote: Boolean) {
    MLKIT("No aparelho (ML Kit, offline)", false),
    CLAUDE("Claude (Anthropic) — sua chave de API", true),
    OPENAI_COMPAT("Servidor compatível com OpenAI (ex.: LM Studio/Ollama)", true),
}

enum class OcrQuality(val label: String, val maxWidth: Int, val tileHeight: Int, val concurrency: Int) {
    ECONOMY("Econômico", 900, 1400, 1),
    BALANCED("Equilibrado", 1200, 1800, 1),
    HIGH("Alta qualidade", 1600, 2200, 2),
}

enum class FontChoice(val label: String, val css: String) {
    SANS("Sem serifa", "'Roboto','Noto Sans',sans-serif"),
    COMIC("Estilo HQ", "'Comic Neue','Comic Sans MS','Chalkboard SE','Noto Sans',sans-serif"),
    SERIF("Serifada", "'Noto Serif',serif"),
    CONDENSED("Condensada", "'Roboto Condensed','Noto Sans',sans-serif-condensed,sans-serif"),
}

enum class ThemeChoice(val label: String) { DARK("Escuro"), LIGHT("Claro"), SYSTEM("Sistema") }

data class AppSettings(
    val sourceLang: String = Languages.AUTO,
    val targetLang: String = "pt",
    val translateHtml: Boolean = true,
    val translateImages: Boolean = true,
    val autoTranslate: Boolean = true,
    val showOriginalOnTap: Boolean = true,
    val removeOriginalText: Boolean = true,
    val ocrQuality: OcrQuality = OcrQuality.BALANCED,
    val minConfidence: Float = 0.45f,
    val fontScale: Float = 1.0f,
    val font: FontChoice = FontChoice.COMIC,
    val style: TranslationStyle = TranslationStyle.NATURAL,
    val keepHonorifics: Boolean = true,
    val translateSfx: Boolean = true,
    val provider: ProviderType = ProviderType.MLKIT,
    val remoteConsent: Boolean = false,
    val claudeModel: String = DEFAULT_CLAUDE_MODEL,
    val openAiBaseUrl: String = "http://192.168.0.10:1234/v1",
    val openAiModel: String = "",
    val wifiOnlyModels: Boolean = false,
    val saveHistory: Boolean = true,
    val glossary: String = "",
    val theme: ThemeChoice = ThemeChoice.DARK,
    val lastUrl: String = "",
) {
    companion object { const val DEFAULT_CLAUDE_MODEL = "claude-opus-5-5" }
}

class SettingsRepository(private val context: Context, scope: CoroutineScope) {

    private object K {
        val source = stringPreferencesKey("source")
        val target = stringPreferencesKey("target")
        val html = booleanPreferencesKey("html")
        val images = booleanPreferencesKey("images")
        val auto = booleanPreferencesKey("auto")
        val tap = booleanPreferencesKey("tap")
        val remove = booleanPreferencesKey("remove")
        val quality = stringPreferencesKey("quality")
        val minConf = floatPreferencesKey("minConf")
        val fontScale = floatPreferencesKey("fontScale")
        val font = stringPreferencesKey("font")
        val style = stringPreferencesKey("style")
        val honor = booleanPreferencesKey("honor")
        val sfx = booleanPreferencesKey("sfx")
        val provider = stringPreferencesKey("provider")
        val consent = booleanPreferencesKey("consent")
        val claudeModel = stringPreferencesKey("claudeModel")
        val oaUrl = stringPreferencesKey("oaUrl")
        val oaModel = stringPreferencesKey("oaModel")
        val wifi = booleanPreferencesKey("wifi")
        val history = booleanPreferencesKey("history")
        val glossary = stringPreferencesKey("glossary")
        val theme = stringPreferencesKey("theme")
        val lastUrl = stringPreferencesKey("lastUrl")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }
    val state: StateFlow<AppSettings> = flow.stateIn(scope, SharingStarted.Eagerly, AppSettings())

    private inline fun <reified E : Enum<E>> enumOr(v: String?, d: E): E = v?.let { s -> enumValues<E>().firstOrNull { it.name == s } } ?: d

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            sourceLang = this[K.source] ?: d.sourceLang,
            targetLang = this[K.target] ?: d.targetLang,
            translateHtml = this[K.html] ?: d.translateHtml,
            translateImages = this[K.images] ?: d.translateImages,
            autoTranslate = this[K.auto] ?: d.autoTranslate,
            showOriginalOnTap = this[K.tap] ?: d.showOriginalOnTap,
            removeOriginalText = this[K.remove] ?: d.removeOriginalText,
            ocrQuality = enumOr(this[K.quality], d.ocrQuality),
            minConfidence = this[K.minConf] ?: d.minConfidence,
            fontScale = this[K.fontScale] ?: d.fontScale,
            font = enumOr(this[K.font], d.font),
            style = enumOr(this[K.style], d.style),
            keepHonorifics = this[K.honor] ?: d.keepHonorifics,
            translateSfx = this[K.sfx] ?: d.translateSfx,
            provider = enumOr(this[K.provider], d.provider),
            remoteConsent = this[K.consent] ?: d.remoteConsent,
            claudeModel = this[K.claudeModel] ?: d.claudeModel,
            openAiBaseUrl = this[K.oaUrl] ?: d.openAiBaseUrl,
            openAiModel = this[K.oaModel] ?: d.openAiModel,
            wifiOnlyModels = this[K.wifi] ?: d.wifiOnlyModels,
            saveHistory = this[K.history] ?: d.saveHistory,
            glossary = this[K.glossary] ?: d.glossary,
            theme = enumOr(this[K.theme], d.theme),
            lastUrl = this[K.lastUrl] ?: d.lastUrl,
        )
    }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val s = transform(p.toSettings())
            p[K.source] = s.sourceLang
            p[K.target] = s.targetLang
            p[K.html] = s.translateHtml
            p[K.images] = s.translateImages
            p[K.auto] = s.autoTranslate
            p[K.tap] = s.showOriginalOnTap
            p[K.remove] = s.removeOriginalText
            p[K.quality] = s.ocrQuality.name
            p[K.minConf] = s.minConfidence
            p[K.fontScale] = s.fontScale
            p[K.font] = s.font.name
            p[K.style] = s.style.name
            p[K.honor] = s.keepHonorifics
            p[K.sfx] = s.translateSfx
            p[K.provider] = s.provider.name
            p[K.consent] = s.remoteConsent
            p[K.claudeModel] = s.claudeModel
            p[K.oaUrl] = s.openAiBaseUrl
            p[K.oaModel] = s.openAiModel
            p[K.wifi] = s.wifiOnlyModels
            p[K.history] = s.saveHistory
            p[K.glossary] = s.glossary
            p[K.theme] = s.theme.name
            p[K.lastUrl] = s.lastUrl
        }
    }
}
