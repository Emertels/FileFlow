package com.fileflow.app.ui.mobile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding as layoutPadding
import com.fileflow.app.R
import com.fileflow.app.ui.AppViewModel

/** Ajustes: tema, idioma, nome do aparelho, destino e políticas. */
@Composable
fun SettingsScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val settings by vm.settings.collectAsState()
    // A recriação aplica o novo idioma; a rota da tela é restaurada via
    // rememberSaveable, então o usuário permanece aqui nos Ajustes.
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity

    // Confirmações discretas em verde (nome salvo, destino atualizado).
    var nameSaved by remember { mutableStateOf(false) }
    var destSaved by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(nameSaved) {
        if (nameSaved) {
            kotlinx.coroutines.delay(2500)
            nameSaved = false
        }
    }
    androidx.compose.runtime.LaunchedEffect(destSaved) {
        if (destSaved) {
            kotlinx.coroutines.delay(2500)
            destSaved = false
        }
    }

    val pickDestination = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        vm.setDestination(uri)
        destSaved = true
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineSmall)
        }

        // ------------------------------------------------------ idioma (1º)
        item {
            var showLanguage by remember { mutableStateOf(false) }
            SettingsCard(title = stringResource(R.string.settings_language)) {
                Text(
                    text = com.fileflow.app.ui.common.languageDisplayName(settings.language),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLanguage = true }
                        .padding(vertical = 8.dp),
                )
            }
            if (showLanguage) {
                com.fileflow.app.ui.common.LanguageDialog(
                    currentTag = settings.language,
                    onLanguageChosen = { tag ->
                        if (tag != settings.language) {
                            vm.setLanguage(tag)
                            // Aplica na hora; fora do clique e do diálogo — o
                            // recreate no meio da composição fechava o app.
                            activity?.window?.decorView?.post {
                                runCatching { activity?.recreate() }
                            }
                        }
                    },
                    onDismiss = { showLanguage = false },
                )
            }
        }

        // ------------------------------------------------------ tema
        item {
            SettingsCard(title = stringResource(R.string.settings_theme)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.themeMode == "dark",
                        onClick = { vm.setThemeMode("dark") },
                        label = { Text(stringResource(R.string.theme_dark)) },
                    )
                    FilterChip(
                        selected = settings.themeMode == "light",
                        onClick = { vm.setThemeMode("light") },
                        label = { Text(stringResource(R.string.theme_light)) },
                    )
                    FilterChip(
                        selected = settings.themeMode == "auto",
                        onClick = { vm.setThemeMode("auto") },
                        label = { Text(stringResource(R.string.theme_auto)) },
                    )
                }
            }
        }

        // ------------------------------------------------- nome do aparelho
        item {
            var name by remember(settings.deviceName) {
                mutableStateOf(settings.deviceName.orEmpty())
            }
            SettingsCard(title = stringResource(R.string.settings_device_name)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("FileFlow") },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = {
                        vm.setDeviceName(name.takeIf { it.isNotBlank() })
                        nameSaved = true
                    }) {
                        Text(stringResource(R.string.common_save))
                    }
                    androidx.compose.animation.AnimatedVisibility(nameSaved) {
                        Text(
                            "✓ " + stringResource(R.string.saved_ok),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.layoutPadding(start = 8.dp),
                        )
                    }
                }
            }
        }

        // ----------------------------------------------------- destino
        item {
            SettingsCard(title = stringResource(R.string.settings_destination)) {
                Text(
                    stringResource(R.string.settings_destination_current, vm.destinationLabel()),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        pickDestination.launch(null)
                    }) { Text(stringResource(R.string.settings_destination_pick)) }
                    TextButton(onClick = {
                        vm.setDestination(null)
                        destSaved = true
                    }) {
                        Text(stringResource(R.string.settings_destination_default))
                    }
                    androidx.compose.animation.AnimatedVisibility(destSaved) {
                        Text(
                            "✓ " + stringResource(R.string.saved_ok),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
            }
        }

        // ---------------------------------------------------- duplicatas
        item {
            SettingsCard(title = stringResource(R.string.settings_duplicates)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.duplicatePolicy == "ASK",
                            onClick = { vm.setDuplicatePolicy("ASK") },
                            label = { Text(stringResource(R.string.policy_ask)) },
                        )
                        FilterChip(
                            selected = settings.duplicatePolicy == "RENAME",
                            onClick = { vm.setDuplicatePolicy("RENAME") },
                            label = { Text(stringResource(R.string.policy_rename)) },
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.duplicatePolicy == "OVERWRITE",
                            onClick = { vm.setDuplicatePolicy("OVERWRITE") },
                            label = { Text(stringResource(R.string.policy_overwrite)) },
                        )
                        FilterChip(
                            selected = settings.duplicatePolicy == "SKIP",
                            onClick = { vm.setDuplicatePolicy("SKIP") },
                            label = { Text(stringResource(R.string.policy_skip)) },
                        )
                    }
                }
            }
        }

        // --------------------------------------------- aceitar automáticos
        item {
            SettingsCard(title = stringResource(R.string.settings_auto_accept)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.settings_auto_accept_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.autoAcceptTrusted,
                        onCheckedChange = { vm.setAutoAcceptTrusted(it) },
                    )
                }
            }
        }

        // ------------------------------------------------------- relatório
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            SettingsCard(title = stringResource(R.string.report_send)) {
                TextButton(onClick = {
                    val text = vm.diagnosticsText() ?: "FileFlow — sem registros de erro"
                    runCatching {
                        ctx.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_TEXT, text)
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                        )
                    }
                }) { Text(stringResource(R.string.report_send)) }
            }
        }

        item {
            Text(
                "FileFlow v" + com.fileflow.app.BuildConfig.VERSION_NAME,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            Text(
                stringResource(R.string.settings_about),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}
