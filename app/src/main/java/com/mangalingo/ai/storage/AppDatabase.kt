package com.mangalingo.ai.storage

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class HistoryEntry(val url: String, val title: String, val lastVisit: Long, val images: Int, val texts: Int)
data class Favorite(val url: String, val title: String)
data class ErrorReport(val id: Long, val url: String, val original: String, val translation: String, val note: String, val created: Long)

/**
 * Persistência local: cache de traduções, correções manuais, histórico, favoritos e
 * relatórios de erro. Não armazena páginas nem imagens completas.
 */
class AppDatabase(context: Context) : SQLiteOpenHelper(context, "mangalingo.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE translations(k TEXT PRIMARY KEY, src TEXT NOT NULL, tr TEXT NOT NULL, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE corrections(k TEXT PRIMARY KEY, src TEXT NOT NULL, tr TEXT NOT NULL, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE history(url TEXT PRIMARY KEY, title TEXT, last_visit INTEGER NOT NULL, images INTEGER DEFAULT 0, texts INTEGER DEFAULT 0)")
        db.execSQL("CREATE TABLE favorites(url TEXT PRIMARY KEY, title TEXT, created INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE reports(id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT, src TEXT, tr TEXT, note TEXT, created INTEGER NOT NULL)")
        seedFavorites(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    private fun seedFavorites(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        listOf(
            DEMO_URL to "Página de teste MangaLingo (balões EN/JA/KO)",
            "https://en.wikipedia.org/wiki/Manga" to "Wikipedia — Manga (texto HTML em inglês)",
        ).forEachIndexed { i, (u, t) ->
            db.insertWithOnConflict("favorites", null, ContentValues().apply {
                put("url", u); put("title", t); put("created", now - i)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }

    // ---- Cache de traduções ----
    fun getTranslation(key: String): String? =
        readableDatabase.rawQuery("SELECT tr FROM corrections WHERE k=? UNION ALL SELECT tr FROM translations WHERE k=? LIMIT 1", arrayOf(key, key)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    fun putTranslation(key: String, src: String, tr: String) {
        writableDatabase.insertWithOnConflict("translations", null, ContentValues().apply {
            put("k", key); put("src", src); put("tr", tr); put("created", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun putCorrection(key: String, src: String, tr: String) {
        writableDatabase.insertWithOnConflict("corrections", null, ContentValues().apply {
            put("k", key); put("src", src); put("tr", tr); put("created", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getCorrection(key: String): String? =
        readableDatabase.rawQuery("SELECT tr FROM corrections WHERE k=?", arrayOf(key)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun countTranslations(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM translations", null).use { it.moveToFirst(); it.getInt(0) }

    /** Limita o tamanho do cache mantendo as entradas mais recentes. */
    fun trimTranslations(max: Int = 50_000) {
        writableDatabase.execSQL("DELETE FROM translations WHERE k NOT IN (SELECT k FROM translations ORDER BY created DESC LIMIT $max)")
    }

    fun clearTranslations(includeCorrections: Boolean) {
        writableDatabase.delete("translations", null, null)
        if (includeCorrections) writableDatabase.delete("corrections", null, null)
    }

    // ---- Histórico ----
    fun recordVisit(url: String, title: String) {
        val db = writableDatabase
        val cv = ContentValues().apply { put("url", url); put("title", title); put("last_visit", System.currentTimeMillis()) }
        if (db.update("history", cv, "url=?", arrayOf(url)) == 0) db.insert("history", null, cv)
    }

    fun addStats(url: String, images: Int, texts: Int) {
        writableDatabase.execSQL("UPDATE history SET images=images+?, texts=texts+? WHERE url=?", arrayOf<Any>(images, texts, url))
    }

    fun history(limit: Int = 200): List<HistoryEntry> =
        readableDatabase.rawQuery("SELECT url,title,last_visit,images,texts FROM history ORDER BY last_visit DESC LIMIT $limit", null).use { c ->
            buildList { while (c.moveToNext()) add(HistoryEntry(c.getString(0), c.getString(1) ?: "", c.getLong(2), c.getInt(3), c.getInt(4))) }
        }

    fun clearHistory() { writableDatabase.delete("history", null, null) }

    // ---- Favoritos ----
    fun favorites(): List<Favorite> =
        readableDatabase.rawQuery("SELECT url,title FROM favorites ORDER BY created DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(Favorite(c.getString(0), c.getString(1) ?: c.getString(0))) }
        }

    fun isFavorite(url: String): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM favorites WHERE url=?", arrayOf(url)).use { it.moveToFirst() }

    fun addFavorite(url: String, title: String) {
        writableDatabase.insertWithOnConflict("favorites", null, ContentValues().apply {
            put("url", url); put("title", title); put("created", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun removeFavorite(url: String) { writableDatabase.delete("favorites", "url=?", arrayOf(url)) }

    // ---- Relatórios de erro (locais; o usuário pode exportar/compartilhar) ----
    fun addReport(url: String, src: String, tr: String, note: String) {
        writableDatabase.insert("reports", null, ContentValues().apply {
            put("url", url); put("src", src); put("tr", tr); put("note", note); put("created", System.currentTimeMillis())
        })
    }

    fun reports(): List<ErrorReport> =
        readableDatabase.rawQuery("SELECT id,url,src,tr,note,created FROM reports ORDER BY created DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(ErrorReport(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getString(3) ?: "", c.getString(4) ?: "", c.getLong(5))) }
        }

    fun clearReports() { writableDatabase.delete("reports", null, null) }

    companion object {
        const val DEMO_URL = "https://appassets.androidplatform.net/assets/demo/index.html"
    }
}
