package com.mangalingo.ai.storage

import java.io.File

/**
 * Cache em disco (diretório de cache do app) dos resultados de OCR/tradução por imagem,
 * incluindo os pequenos recortes restaurados. Limitado por tamanho; apagável pelo usuário.
 * A chave já inclui hash da imagem, idiomas, provedor e versão do pipeline.
 */
class ResultCache(root: File, private val maxBytes: Long = 80L * 1024 * 1024) {
    private val dir = File(root, "results").apply { mkdirs() }

    private fun file(key: String) = File(dir, "$key.json")

    @Synchronized
    fun get(key: String): String? {
        val f = file(key)
        if (!f.exists()) return null
        f.setLastModified(System.currentTimeMillis())
        return runCatching { f.readText() }.getOrNull()
    }

    @Synchronized
    fun put(key: String, json: String) {
        runCatching { file(key).writeText(json) }
        trim()
    }

    @Synchronized
    fun remove(key: String) { file(key).delete() }

    @Synchronized
    fun clear() { dir.listFiles()?.forEach { it.delete() } }

    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    private fun trim() {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= maxBytes) break
            total -= f.length(); f.delete()
        }
    }
}
