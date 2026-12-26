package com.fileflow.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fileflow.app.R

private val LANGUAGE_OPTIONS = listOf(
    "system", "pt-BR", "en", "es", "it", "de", "fr", "ru", "zh-CN", "ja",
)

/** Nome de exibição do idioma, na própria língua. */
@Composable
fun languageDisplayName(tag: String): String = when (tag) {
    "system" -> stringResource(R.string.language_system)
    "pt-BR" -> "Português (Brasil)"
    "en" -> "English"
    "es" -> "Español"
    "it" -> "Italiano"
    "de" -> "Deutsch"
    "fr" -> "Français"
    "ru" -> "Русский"
    "zh-CN" -> "中文（简体）"
    "ja" -> "日本語"
    else -> tag
}

/**
 * Diálogo de idioma DIRETO: tocar num idioma marca a bolinha roxa e aplica
 * na hora (sem Salvar). OK/Cancelar apenas fecham.
 */
@Composable
fun LanguageDialog(
    currentTag: String,
    onLanguageChosen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var selected by remember { mutableStateOf(currentTag) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                LANGUAGE_OPTIONS.forEach { tag ->
                    val isSelected = selected == tag
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selected = tag
                                onLanguageChosen(tag)
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isSelected,
                            onClick = {
                                selected = tag
                                onLanguageChosen(tag)
                            },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = MaterialTheme.colorScheme.primary,
                            ),
                        )
                        Text(
                            languageDisplayName(tag),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
