package com.mangalingo.ai.browser

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.mangalingo.ai.AppGraph
import com.mangalingo.ai.image.ImageLoadException
import com.mangalingo.ai.image.ImagePipeline
import com.mangalingo.ai.image.PageContext
import com.mangalingo.ai.image.Timings
import com.mangalingo.ai.translation.TranslationException
import com.mangalingo.core.translation.Languages
import com.mangalingo.core.translation.TranslationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class Phase { OFF, IDLE, ANALYZING, TRANSLATING, DONE, ERROR, PAUSED }

data class TranslationStatus(
    val phase: Phase = Phase.IDLE,
    val message: String = "",
    val images: Int = 0,
    val blocks: Int = 0,
    val texts: Int = 0,
    val busy: Int = 0,
    val lastMs: Long = 0,
)

data class BlockTap(val tabId: Long, val imageId: String, val index: Int, val original: String, val translation: String, val language: String?, val url: String)

interface TabListener {
    fun onBlockTap(tap: BlockTap)
    fun onTabChanged(tab: BrowserTab)
}

/**
 * Uma aba do navegador integrado: WebView configurado com segurança, injeção do script de
 * tradução e a ponte JS -> app (autenticada por token aleatório por aba).
 */
@SuppressLint("SetJavaScriptEnabled")
class BrowserTab(
    val id: Long,
    private val activity: Activity,
    private val graph: AppGraph,
    private val listener: TabListener,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val token = randomToken()
    private val bridgeName = "__ml_" + randomToken().take(10)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val generation = AtomicInteger(0)
    private val active = AtomicInteger(0)
    @Volatile private var page = PageContext("", "", null)
    @Volatile var currentUrl: String = ""; private set
    private var imageSemaphore = Semaphore(graph.settings.state.value.ocrQuality.concurrency)
    private val textSemaphore = Semaphore(2)

    val url = MutableStateFlow("")
    val title = MutableStateFlow("")
    val progress = MutableStateFlow(0)
    val canGoBack = MutableStateFlow(false)
    val canGoForward = MutableStateFlow(false)
    val status = MutableStateFlow(TranslationStatus())
    val enabled = MutableStateFlow(graph.settings.state.value.autoTranslate)
    val showOriginal = MutableStateFlow(false)

    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(activity))
        .build()

    private val script: String by lazy {
        activity.assets.open("mangalingo.js").bufferedReader().use { it.readText() }
            .replace("__TOKEN__", token).replace("__BRIDGE__", bridgeName)
    }

    var webView: WebView = createWebView(); private set

    init {
        scope.launch {
            graph.mlkit.modelStatus.collect { m ->
                if (m != null) status.value = status.value.copy(phase = Phase.TRANSLATING, message = m)
            }
        }
    }

    private fun createWebView(): WebView = WebView(activity).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION") allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION") allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = true
            safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            @Suppress("DEPRECATION") saveFormData = false
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
        addJavascriptInterface(JsBridge(), bridgeName)
        webViewClient = Client()
        webChromeClient = Chrome()
        setBackgroundColor(android.graphics.Color.WHITE)
    }

    fun load(input: String) {
        val target = UrlUtils.toUrl(input)
        webView.loadUrl(target)
    }

    fun reload() = webView.reload()
    fun goBack() { if (webView.canGoBack()) webView.goBack() }
    fun goForward() { if (webView.canGoForward()) webView.goForward() }

    fun setEnabled(on: Boolean) {
        enabled.value = on
        js("window.__mangalingo&&window.__mangalingo.setEnabled($on)")
        if (!on) {
            cancelAll()
            status.value = status.value.copy(phase = Phase.PAUSED, message = "Tradução pausada", busy = 0)
        } else {
            if (showOriginal.value) setShowOriginal(false)
            status.value = status.value.copy(phase = Phase.IDLE, message = "Procurando conteúdo…")
            inject()
        }
    }

    fun setShowOriginal(on: Boolean) {
        showOriginal.value = on
        js("window.__mangalingo&&window.__mangalingo.setShowOriginal($on)")
    }

    /** Refaz OCR/tradução da página atual ignorando o cache. */
    fun reprocess() {
        cancelAll()
        scope.launch(Dispatchers.IO) { graph.resultCache.clear() }
        page = PageContext(page.url, page.title, page.langHint)
        status.value = TranslationStatus(phase = if (enabled.value) Phase.IDLE else Phase.PAUSED, message = "Reprocessando…")
        js("window.__mangalingo&&window.__mangalingo.reprocess()")
    }

    fun reloadConfig() {
        imageSemaphore = Semaphore(graph.settings.state.value.ocrQuality.concurrency)
        js("window.__mangalingo&&window.__mangalingo.reloadConfig()")
    }

    fun updateBlock(imageId: String, index: Int, text: String) {
        js("window.__mangalingo&&window.__mangalingo.updateBlock(${JSONObject.quote(imageId)},$index,${JSONObject.quote(text)})")
    }

    fun pageLanguage(): String? = page.language

    fun destroy() {
        cancelAll()
        scope.cancel()
        webView.stopLoading()
        webView.removeJavascriptInterface(bridgeName)
        (webView.parent as? android.view.ViewGroup)?.removeView(webView)
        webView.destroy()
    }

    private fun cancelAll() {
        jobs.values.forEach { it.cancel() }
        jobs.clear()
        active.set(0)
    }

    private fun js(code: String) {
        if (Looper.myLooper() == Looper.getMainLooper()) webView.evaluateJavascript(code, null)
        else webView.post { webView.evaluateJavascript(code, null) }
    }

    private fun inject() {
        if (!currentUrl.startsWith("http")) return
        webView.evaluateJavascript(script, null)
    }

    private fun configJson(): String {
        val s = graph.settings.state.value
        return buildJsonObject {
            put("enabled", enabled.value)
            put("translateHtml", s.translateHtml)
            put("translateImages", s.translateImages)
            put("showOriginalOnTap", s.showOriginalOnTap)
            put("fontScale", s.fontScale)
            put("fontCss", s.font.css)
        }.toString()
    }

    private fun updateBusy(delta: Int, phase: Phase? = null) {
        val n = active.addAndGet(delta).coerceAtLeast(0)
        val cur = status.value
        status.value = when {
            !enabled.value -> cur.copy(phase = Phase.PAUSED, busy = 0)
            n > 0 -> cur.copy(phase = phase ?: cur.phase.takeIf { it == Phase.ANALYZING || it == Phase.TRANSLATING } ?: Phase.ANALYZING,
                busy = n, message = if ((phase ?: cur.phase) == Phase.TRANSLATING) "Traduzindo…" else "Analisando imagens…")
            cur.phase == Phase.ERROR -> cur.copy(busy = 0)
            else -> cur.copy(phase = Phase.DONE, busy = 0, message = "Concluído")
        }
    }

    private fun reportError(msg: String) {
        status.value = status.value.copy(phase = Phase.ERROR, message = msg)
    }

    // ------------------------------------------------------------------
    inner class JsBridge {
        private fun valid(t: String?): Boolean = t == token

        @android.webkit.JavascriptInterface
        fun getConfig(t: String?): String = if (valid(t)) configJson() else "{}"

        @android.webkit.JavascriptInterface
        fun translateTexts(t: String?, reqId: String?, payload: String?, lang: String?, pageTitle: String?) {
            if (!valid(t) || reqId == null || payload == null) return
            val gen = generation.get()
            val texts = runCatching { JSONArray(payload) }.getOrNull()?.let { a -> List(a.length()) { a.optString(it) } } ?: return
            if (texts.size > 200) return
            val job = scope.launch {
                updateBusy(+1, Phase.TRANSLATING)
                try {
                    val res = textSemaphore.withPermit {
                        graph.translation.translate(texts, lang ?: page.langHint, TranslationContext(pageTitle = pageTitle))
                    }
                    if (gen != generation.get()) return@launch
                    val arr = JSONArray().apply { res.translations.forEach { put(it ?: JSONObject.NULL) } }
                    if (res.sourceLang != null && page.language == null) page.language = res.sourceLang
                    js("window.__mangalingo&&window.__mangalingo.onTexts(${JSONObject.quote(reqId)},$arr,null)")
                    val translated = res.translations.count { it != null }
                    status.value = status.value.copy(texts = status.value.texts + translated)
                    if (translated > 0) recordStats(0, translated)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = (e as? TranslationException)?.message ?: "Falha na tradução"
                    reportError(msg)
                    js("window.__mangalingo&&window.__mangalingo.onTexts(${JSONObject.quote(reqId)},null,${JSONObject.quote(msg)})")
                } finally {
                    jobs.remove(reqId)
                    updateBusy(-1)
                }
            }
            jobs[reqId] = job
        }

        @android.webkit.JavascriptInterface
        fun processImage(t: String?, imgId: String?, src: String?, dataUrl: String?, lang: String?, pageTitle: String?) {
            if (!valid(t) || imgId == null || src == null) return
            val gen = generation.get()
            val pageUrl = currentUrl
            val job = scope.launch {
                updateBusy(+1, Phase.ANALYZING)
                try {
                    val timings = Timings()
                    val result = imageSemaphore.withPermit {
                        val bytes = try {
                            withContext(Dispatchers.IO) { graph.images.load(src, dataUrl, pageUrl, ua) }
                        } catch (e: Exception) {
                            // Download bloqueado (ex.: proteção contra hotlink): tenta captura da área visível.
                            if (gen == generation.get()) js("window.__mangalingo&&window.__mangalingo.onImage(${JSONObject.quote(imgId)},null,null,true)")
                            return@withPermit null
                        }
                        graph.pipeline.processBytes(bytes, pageFor(lang, pageTitle), timings)
                    } ?: return@launch
                    if (gen != generation.get()) return@launch
                    ImagePipeline.logTimings(timings, result.blocks.size)
                    deliverImage(imgId, result)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = when (e) {
                        is TranslationException -> e.message ?: "Falha na tradução"
                        is ImageLoadException -> "Imagem: ${e.message}"
                        else -> "Falha ao processar imagem"
                    }
                    Log.w(TAG, "processImage: ${e.javaClass.simpleName}")
                    reportError(msg)
                    js("window.__mangalingo&&window.__mangalingo.onImage(${JSONObject.quote(imgId)},null,${JSONObject.quote(msg)},false)")
                } finally {
                    jobs.remove(imgId)
                    updateBusy(-1)
                }
            }
            jobs[imgId] = job
        }

        @android.webkit.JavascriptInterface
        fun captureRegion(t: String?, imgId: String?, left: Double, top: Double, width: Double, height: Double, dpr: Double, lang: String?, pageTitle: String?) {
            if (!valid(t) || imgId == null) return
            val gen = generation.get()
            webView.postDelayed({ capture(imgId, left, top, width, height, dpr, lang, pageTitle, gen) }, 120)
        }

        @android.webkit.JavascriptInterface
        fun cancelImage(t: String?, imgId: String?) {
            if (!valid(t) || imgId == null) return
            jobs.remove(imgId)?.cancel()
        }

        @android.webkit.JavascriptInterface
        fun onBlockTap(t: String?, imgId: String?, index: Int, src: String?, tr: String?, lang: String?) {
            if (!valid(t) || imgId == null) return
            val tap = BlockTap(id, imgId, index, src.orEmpty(), tr.orEmpty(), lang?.takeIf { it.isNotBlank() } ?: page.language, currentUrl)
            activity.runOnUiThread { listener.onBlockTap(tap) }
        }
    }

    @Volatile private var ua: String? = null

    private fun pageFor(lang: String?, pageTitle: String?): PageContext {
        val p = page
        if (p.langHint == null && !lang.isNullOrBlank()) {
            page = PageContext(p.url, pageTitle ?: p.title, Languages.normalize(lang)).also {
                it.script = p.script; it.language = p.language; it.addContext(p.contextSnapshot())
            }
        }
        return page
    }

    private fun deliverImage(imgId: String, result: com.mangalingo.ai.image.ImageResult) {
        val json = graph.pipeline.json.encodeToString(com.mangalingo.ai.image.ImageResult.serializer(), result)
        js("window.__mangalingo&&window.__mangalingo.onImage(${JSONObject.quote(imgId)},$json,null,false)")
        val s = status.value
        status.value = s.copy(images = s.images + 1, blocks = s.blocks + result.blocks.size, lastMs = result.ms)
        result.error?.let { reportError(it) }
        if (!result.cached) recordStats(1, 0)
    }

    private fun recordStats(images: Int, texts: Int) {
        if (!graph.settings.state.value.saveHistory) return
        val u = currentUrl
        graph.scope.launch(Dispatchers.IO) { runCatching { graph.db.addStats(u, images, texts) } }
    }

    private fun capture(imgId: String, left: Double, top: Double, width: Double, height: Double, dpr: Double, lang: String?, pageTitle: String?, gen: Int) {
        if (gen != generation.get()) return
        val loc = IntArray(2)
        webView.getLocationInWindow(loc)
        val r = Rect(
            (loc[0] + left * dpr).toInt(), (loc[1] + top * dpr).toInt(),
            (loc[0] + (left + width) * dpr).toInt(), (loc[1] + (top + height) * dpr).toInt(),
        )
        val wr = Rect(loc[0], loc[1], loc[0] + webView.width, loc[1] + webView.height)
        if (!r.intersect(wr) || r.width() < 40 || r.height() < 40) {
            js("window.__mangalingo&&window.__mangalingo.onImage(${JSONObject.quote(imgId)},null,'Região fora da tela',false)")
            return
        }
        val bmp = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        PixelCopy.request(activity.window, r, bmp, { result ->
            if (result != PixelCopy.SUCCESS) {
                bmp.recycle()
                js("window.__mangalingo&&window.__mangalingo.onImage(${JSONObject.quote(imgId)},null,'Captura não permitida',false)")
                return@request
            }
            val job = scope.launch {
                updateBusy(+1, Phase.ANALYZING)
                try {
                    val res = imageSemaphore.withPermit { graph.pipeline.processBitmap(bmp, pageFor(lang, pageTitle)) }
                    if (gen == generation.get()) deliverImage(imgId, res)
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) {
                    val msg = (e as? TranslationException)?.message ?: "Falha ao processar captura"
                    reportError(msg)
                    js("window.__mangalingo&&window.__mangalingo.onImage(${JSONObject.quote(imgId)},null,${JSONObject.quote(msg)},false)")
                } finally {
                    bmp.recycle(); jobs.remove(imgId + "c"); updateBusy(-1)
                }
            }
            jobs[imgId + "c"] = job
        }, Handler(Looper.getMainLooper()))
    }

    // ------------------------------------------------------------------
    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            assetLoader.shouldInterceptRequest(request.url)

        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https") return false
            if (scheme == "about" || scheme == "javascript" || scheme == "data" || scheme == "blob") return false
            // Outros esquemas (intent:, mailto:, market:): abrir fora apenas com gesto do usuário.
            if (request.hasGesture()) openExternal(uri)
            return true
        }

        override fun onPageStarted(view: WebView, u: String, favicon: Bitmap?) {
            generation.incrementAndGet()
            cancelAll()
            currentUrl = u
            url.value = u
            ua = view.settings.userAgentString
            page = PageContext(u, "", null)
            showOriginal.value = false
            status.value = TranslationStatus(phase = if (enabled.value) Phase.IDLE else Phase.PAUSED,
                message = if (enabled.value) "Carregando…" else "Tradução pausada")
            canGoBack.value = view.canGoBack(); canGoForward.value = view.canGoForward()
            listener.onTabChanged(this@BrowserTab)
        }

        override fun onPageCommitVisible(view: WebView, u: String) { inject() }

        override fun onPageFinished(view: WebView, u: String) {
            currentUrl = u
            url.value = u
            canGoBack.value = view.canGoBack(); canGoForward.value = view.canGoForward()
            inject()
            val t = view.title.orEmpty()
            if (graph.settings.state.value.saveHistory && u.startsWith("http")) {
                graph.scope.launch(Dispatchers.IO) { runCatching { graph.db.recordVisit(u, t) } }
            }
            graph.scope.launch { graph.settings.update { it.copy(lastUrl = u) } }
            if (status.value.busy == 0 && enabled.value && status.value.phase == Phase.IDLE) {
                status.value = status.value.copy(message = "Procurando conteúdo…")
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, u: String, isReload: Boolean) {
            currentUrl = u
            url.value = u
            canGoBack.value = view.canGoBack(); canGoForward.value = view.canGoForward()
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
            if (request.isForMainFrame) reportError("Erro ao carregar a página: ${error.description}")
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // Recupera a aba sem fechar o app.
            val last = currentUrl
            (view.parent as? android.view.ViewGroup)?.removeView(view)
            view.destroy()
            webView = createWebView()
            listener.onTabChanged(this@BrowserTab)
            if (last.startsWith("http")) webView.loadUrl(last)
            reportError("A página travou e foi recarregada")
            return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) { progress.value = newProgress }
        override fun onReceivedTitle(view: WebView, t: String?) {
            title.value = t.orEmpty()
            listener.onTabChanged(this@BrowserTab)
        }
        // Privacidade: o navegador não concede câmera, microfone nem localização aos sites.
        override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
        override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback) {
            callback.invoke(origin, false, false)
        }
    }

    private fun openExternal(uri: Uri) {
        try {
            val intent = if (uri.scheme == "intent") Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME).apply {
                addCategory(Intent.CATEGORY_BROWSABLE); component = null; selector = null
            } else Intent(Intent.ACTION_VIEW, uri)
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "BrowserTab"
        private val rnd = SecureRandom()
        fun randomToken(): String {
            val b = ByteArray(18); rnd.nextBytes(b)
            return b.joinToString("") { "%02x".format(it) }
        }
    }
}

object UrlUtils {
    /** Converte o texto digitado em URL: endereço direto, domínio sem esquema ou busca. */
    fun toUrl(input: String): String {
        val t = input.trim()
        if (t.isEmpty()) return "about:blank"
        if (t.startsWith("http://", true) || t.startsWith("https://", true)) return t
        if (!t.contains(' ') && (t.contains('.') || t.startsWith("localhost")) && !t.endsWith('.')) return "https://$t"
        return "https://duckduckgo.com/?q=" + java.net.URLEncoder.encode(t, "UTF-8")
    }

    fun isSecure(url: String) = url.startsWith("https://")
}
