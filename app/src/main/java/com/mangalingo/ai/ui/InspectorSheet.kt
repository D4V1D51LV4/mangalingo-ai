package com.mangalingo.ai.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mangalingo.ai.browser.BlockTap
import com.mangalingo.core.translation.Languages

/** Painel discreto exibido ao tocar num balão: original, tradução, correção e relato de erro. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectorSheet(
    tap: BlockTap,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onReport: (String) -> Unit,
) {
    var edited by remember(tap) { mutableStateOf(tap.translation) }
    var note by remember(tap) { mutableStateOf("") }
    var reporting by remember(tap) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Original (${Languages.displayName(tap.language)})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            SelectionContainer { Text(tap.original, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag("inspector_original")) }
            Text("Tradução", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            OutlinedTextField(value = edited, onValueChange = { edited = it }, modifier = Modifier.fillMaxWidth().testTag("inspector_translation"), minLines = 2)
            if (reporting) {
                OutlinedTextField(value = note, onValueChange = { note = it }, modifier = Modifier.fillMaxWidth(), label = { Text("O que está errado? (opcional)") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onSave(edited.trim()); onDismiss() }, enabled = edited.isNotBlank() && edited != tap.translation) {
                    Text("Salvar correção", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { if (!reporting) reporting = true else { onReport(note); onDismiss() } }) {
                    Text(if (reporting) "Enviar relato" else "Reportar erro")
                }
            }
            Row {
                TextButton(onClick = { clipboard.setText(AnnotatedString(tap.original)) }) { Text("Copiar original") }
                TextButton(onClick = { clipboard.setText(AnnotatedString(edited)) }) { Text("Copiar tradução") }
            }
            Text(
                "Correções ficam salvas no aparelho e são reaplicadas sempre que este texto aparecer. Relatos ficam no Histórico › Relatos e podem ser exportados por você.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
