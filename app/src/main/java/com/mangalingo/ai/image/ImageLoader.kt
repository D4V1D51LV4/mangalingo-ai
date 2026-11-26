package com.mangalingo.ai.image

import android.content.Context
import android.util.Base64
import android.webkit.CookieManager
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class ImageLoadException(message: String) : IOException(message)

/**
 * Obtém os bytes de uma imagem da página:
 * - data: URL (enviado pelo script quando a imagem é da mesma origem ou blob);
 * - arquivos de demonstração empacotados no APK (appassets);
 * - download direto com os mesmos cabeçalhos do WebView (Referer, User-Agent, cookies do site),
 *   sem contornar autenticação: só obtém o que o próprio WebView já exibe ao usuário.
 */
class ImageLoader(private val context: Context) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun load(src: String, dataUrl: String?, pageUrl: String, userAgent: String?): ByteArray {
        if (!dataUrl.isNullOrEmpty()) return decodeDataUrl(dataUrl)
        if (src.startsWith("data:")) return decodeDataUrl(src)
        if (src.startsWith(ASSET_PREFIX)) {
            val path = src.removePrefix(ASSET_PREFIX).substringBefore('?').substringBefore('#')
            if (path.contains("..")) throw ImageLoadException("Caminho inválido")
            return context.assets.open(path).use { it.readBytes() }
        }
        if (!src.startsWith("https://") && !src.startsWith("http://")) throw ImageLoadException("Esquema de URL não suportado")
        val req = Request.Builder().url(src)
            .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
            .apply {
                if (pageUrl.startsWith("http")) header("Referer", pageUrl)
                userAgent?.let { header("User-Agent", it) }
                CookieManager.getInstance().getCookie(src)?.let { header("Cookie", it) }
            }
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ImageLoadException("HTTP ${r.code}")
            val type = r.header("Content-Type").orEmpty()
            if (type.isNotEmpty() && !type.startsWith("image/") && !type.startsWith("application/octet-stream") && !type.startsWith("binary/")) {
                throw ImageLoadException("Conteúdo não é imagem")
            }
            val len = r.body?.contentLength() ?: -1
            if (len > MAX_BYTES) throw ImageLoadException("Imagem muito grande")
            val bytes = r.body?.bytes() ?: throw ImageLoadException("Resposta vazia")
            if (bytes.size > MAX_BYTES) throw ImageLoadException("Imagem muito grande")
            return bytes
        }
    }

    private fun decodeDataUrl(url: String): ByteArray {
        val comma = url.indexOf(',')
        if (!url.startsWith("data:") || comma < 0) throw ImageLoadException("data URL inválida")
        val meta = url.substring(5, comma)
        if (!meta.startsWith("image/")) throw ImageLoadException("data URL não é imagem")
        val payload = url.substring(comma + 1)
        val bytes = if (meta.endsWith(";base64")) Base64.decode(payload, Base64.DEFAULT) else java.net.URLDecoder.decode(payload, "UTF-8").toByteArray()
        if (bytes.size > MAX_BYTES) throw ImageLoadException("Imagem muito grande")
        return bytes
    }

    companion object {
        const val ASSET_PREFIX = "https://appassets.androidplatform.net/assets/"
        const val MAX_BYTES = 30L * 1024 * 1024
    }
}
