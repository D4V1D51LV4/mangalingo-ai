package com.mangalingo.ai.browser

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mangalingo.ai.AppGraph

/** Gerencia as abas simples do navegador (vivem enquanto a Activity existir). */
class TabManager(private val activity: Activity, private val graph: AppGraph, private val onTap: (BlockTap) -> Unit) : TabListener {
    val tabs = mutableStateListOf<BrowserTab>()
    var currentIndex by mutableIntStateOf(-1)
        private set
    /** Incrementado quando o WebView de uma aba é recriado, para a UI reanexar a view. */
    var viewVersion by mutableIntStateOf(0)
        private set
    var lastTap by mutableStateOf<BlockTap?>(null)

    private var nextId = 1L

    val current: BrowserTab? get() = tabs.getOrNull(currentIndex)

    fun open(url: String, newTab: Boolean = false): BrowserTab {
        val tab = if (newTab || tabs.isEmpty()) {
            BrowserTab(nextId++, activity, graph, this).also { tabs.add(it); currentIndex = tabs.lastIndex }
        } else current!!
        tab.load(url)
        return tab
    }

    fun select(index: Int) { if (index in tabs.indices) currentIndex = index }

    fun close(index: Int) {
        if (index !in tabs.indices) return
        tabs.removeAt(index).destroy()
        currentIndex = when {
            tabs.isEmpty() -> -1
            index <= currentIndex -> (currentIndex - 1).coerceAtLeast(0)
            else -> currentIndex
        }
    }

    fun reloadConfigAll() = tabs.forEach { it.reloadConfig() }

    fun destroyAll() { tabs.forEach { it.destroy() }; tabs.clear(); currentIndex = -1 }

    override fun onBlockTap(tap: BlockTap) { lastTap = tap; onTap(tap) }

    override fun onTabChanged(tab: BrowserTab) { viewVersion++ }
}
