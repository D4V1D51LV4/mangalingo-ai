package com.mangalingo.ai

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mangalingo.ai.storage.AppDatabase
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Fluxo real de ponta a ponta no navegador integrado: abre a página de teste embutida,
 * aguarda OCR + tradução das imagens e do HTML e alterna para o original.
 * Requer o modelo de tradução en→pt (baixado automaticamente na 1ª execução, precisa de internet).
 */
@RunWith(AndroidJUnit4::class)
class BrowserFlowInstrumentedTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun statusText(): String = runCatching {
        compose.onNodeWithTag("status_line", useUnmergedTree = true).fetchSemanticsNode().let { node ->
            val texts = mutableListOf<String>()
            fun collect(n: androidx.compose.ui.semantics.SemanticsNode) {
                n.config.getOrNull(SemanticsProperties.Text)?.forEach { texts.add(it.text) }
                n.children.forEach { collect(it) }
            }
            collect(node)
            texts.joinToString(" | ")
        }
    }.getOrDefault("")

    @Test fun demoPageIsTranslatedAndOriginalCanBeShown() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(AppDatabase.DEMO_URL)).setClass(ctx, MainActivity::class.java)
        ActivityScenario.launch<MainActivity>(intent).use {
            val deadline = System.currentTimeMillis() + 240_000
            var last = ""
            val counts = Regex("(\\d+) imagens · (\\d+) balões · (\\d+) textos")
            while (System.currentTimeMillis() < deadline) {
                last = statusText()
                val m = counts.find(last)
                if (m != null && m.groupValues[1].toInt() >= 1 && m.groupValues[2].toInt() >= 4 && m.groupValues[3].toInt() >= 2) break
                Thread.sleep(2000)
            }
            val m = counts.find(last)
            assertTrue("status: $last", m != null && m.groupValues[1].toInt() >= 1 && m.groupValues[2].toInt() >= 4 && m.groupValues[3].toInt() >= 2)

            compose.onNodeWithTag("toggle_original").performClick()
            compose.waitUntil(10_000) {
                compose.onAllNodesHelper(hasContentDescription("Mostrar tradução"))
            }
            compose.onNodeWithTag("toggle_original").performClick()
        }
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onAllNodesHelper(m: androidx.compose.ui.test.SemanticsMatcher): Boolean =
        onAllNodes(m, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
}
