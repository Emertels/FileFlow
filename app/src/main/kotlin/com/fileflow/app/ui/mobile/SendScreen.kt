package com.fileflow.app.ui.mobile

import android.net.Uri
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fileflow.app.R
import com.fileflow.app.ui.AppViewModel
import com.fileflow.app.ui.Format
import com.fileflow.app.ui.SendTarget
import com.fileflow.core.model.DiscoveredDevice
import com.fileflow.core.model.FileMeta
import kotlinx.coroutines.launch

/**
 * Fluxo de envio: escolher arquivos → escolher destino → enviar.
 *
 * Ao entrar pelo menu Compartilhar, os arquivos já vêm selecionados e, se
 * houver um único aparelho na rede, o envio parte sozinho — zero toques
 * extras, no estilo do Send Files to TV.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val devices by vm.devices.collectAsState()

    var files by remember { mutableStateOf<List<Pair<FileMeta, Uri>>>(emptyList()) }
    var target by remember { mutableStateOf<SendTarget?>(null) }
    var manualDialog by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var fromShare by remember { mutableStateOf(false) }
    var autoSendTried by remember { mutableStateOf(false) }

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            scope.launch { files = vm.resolveFiles(uris) }
        }
    }
    val pickMedia = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(50)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch { files = vm.resolveFiles(uris) }
        }
    }

    // Arquivos vindos do menu Compartilhar entram pré-selecionados — tanto
    // no arranque a frio quanto quando o app já estava aberto (onNewIntent).
    LaunchedEffect(Unit) {
        val uris = vm.consumeSharedUris()
            ?: ShareIntake.pendingUris?.also { ShareIntake.pendingUris = null }
        if (uris != null) {
            fromShare = true
            files = vm.resolveFiles(uris)
        }
    }

    // Envio automático ao compartilhar: um único aparelho conhecido → vai direto.
    LaunchedEffect(files, devices) {
        if (fromShare && !autoSendTried && files.isNotEmpty()) {
            val candidates = devices.filter { it.address.isNotBlank() }
            if (candidates.size == 1) {
                autoSendTried = true
                val d = candidates.first()
                val t = SendTarget(
                    host = d.address,
                    port = d.port,
                    name = d.name,
                    pinFingerprint = vm.fingerprintFor(d.id),
                )
                target = t
                vm.send(t, files)
                onDone()
            } else if (candidates.isNotEmpty()) {
                autoSendTried = true // mais de um: o usuário escolhe na lista
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.send_title), style = MaterialTheme.typography.headlineSmall)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                pickFiles.launch(arrayOf("*/*"))
            }) {
                Icon(Icons.Filled.Folder, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.send_pick))
            }
            OutlinedButton(onClick = {
                pickMedia.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        ActivityResultContracts.PickVisualMedia.ImageAndVideo
                    )
                )
            }) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text(stringResource(R.string.send_pick_media))
            }
        }

        if (files.isNotEmpty()) {
            Text(
                stringResource(R.string.send_selected, files.size, Format.bytes(files.sumOf { it.first.size })),
                style = MaterialTheme.typography.titleMedium,
            )
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(files, key = { it.first.id }) { (meta, _) ->
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(meta.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                                Text(
                                    Format.bytes(meta.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = {
                                files = files.filterNot { it.first.id == meta.id }
                            }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.common_remove))
                            }
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        error?.let {
            if (it.isNotBlank()) {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }

        Text(stringResource(R.string.send_to), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { manualDialog = true }) {
            Text(stringResource(R.string.home_manual_ip))
        }

        if (devices.none { it.address.isNotBlank() }) {
            Text(
                stringResource(R.string.home_no_devices_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(devices.filter { it.address.isNotBlank() }, key = { it.id + it.address }) { device ->
                    Card(
                        onClick = {
                            // Um toque no aparelho = enviar na hora (arquivos
                            // já selecionados), no estilo direto que o usuário
                            // espera do compartilhamento.
                            val t = SendTarget(
                                host = device.address,
                                port = device.port,
                                name = device.name,
                                pinFingerprint = vm.fingerprintFor(device.id),
                            )
                            target = t
                            if (files.isNotEmpty()) {
                                vm.send(t, files)
                                onDone()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (target?.host == device.address)
                                MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface
                        ),
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(device.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    device.address,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        Button(
            onClick = {
                val t = target
                if (t != null && files.isNotEmpty()) {
                    vm.send(t, files)
                    onDone()
                }
            },
            enabled = files.isNotEmpty() && target != null,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Text(stringResource(R.string.send_start))
        }
    }

    if (manualDialog) {
        ManualIpDialog(
            onDismiss = { manualDialog = false },
            onConnect = { host, port ->
                target = SendTarget(host = host, port = port, name = host)
            },
        )
    }
}

/** Conexão manual: basta o IP — o destino pede confirmação na primeira vez. */
@Composable
fun ManualIpDialog(
    onDismiss: () -> Unit,
    onConnect: (host: String, port: Int) -> Unit,
) {
    var host by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("41747") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manual_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.manual_hint), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = host,
                    onValueChange = { host = it },
                    label = { Text(stringResource(R.string.manual_ip)) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = port,
                    onValueChange = { port = it.filter { c -> c.isDigit() } },
                    label = { Text(stringResource(R.string.manual_port)) },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val p = port.toIntOrNull() ?: 41747
                if (host.isNotBlank()) {
                    onConnect(host.trim(), p)
                    onDismiss()
                }
            }) { Text(stringResource(R.string.common_connect)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
        },
    )
}
