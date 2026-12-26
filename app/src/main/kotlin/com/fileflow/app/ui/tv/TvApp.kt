package com.fileflow.app.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.fileflow.app.R
import com.fileflow.app.ui.AppViewModel
import com.fileflow.app.ui.FileCategory
import com.fileflow.app.ui.Format
import com.fileflow.app.ui.MediaEntry
import com.fileflow.app.ui.SendTarget
import com.fileflow.app.ui.common.LanguageDialog
import com.fileflow.app.ui.mobile.IncomingRequestDialog
import com.fileflow.app.ui.stateLabel
import com.fileflow.core.model.TransferState

/**
 * Interface para TV — espelho da interface do celular:
 * Início com Enviar/Receber e dispositivos, Transferências e Configurações.
 * Compacta, leve, navegável por setas + OK + Voltar.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvApp(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    com.fileflow.app.ui.theme.TvFileFlowTheme(themeMode = settings.themeMode) {
        // Surface pinta o fundo PELO TEMA e define a cor de conteúdo padrão —
        // sem isso, textos sem cor explícita nasciam pretos sobre escuro.
        androidx.tv.material3.Surface(
            colors = androidx.tv.material3.SurfaceDefaults.colors(
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            var route by rememberSaveable { mutableStateOf("home") }

            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(500)
                vm.startDiscovery()
            }

            BackHandler(enabled = route != "home") { route = "home" }

            // Alguém começou a enviar para a TV → mostra a porcentagem na hora.
            val transfers by vm.transfers.collectAsState()
            LaunchedEffect(transfers) {
                val receiving = transfers.any {
                    it.direction == com.fileflow.core.model.TransferDirection.RECEIVED &&
                        (it.state == com.fileflow.core.model.TransferState.CONNECTING ||
                            it.state == com.fileflow.core.model.TransferState.TRANSFERRING)
                }
                if (receiving && route == "home") route = "transfers"
            }

            when (route) {
                "send" -> TvSend(vm) { route = "home" }
                "receive" -> TvReceive { route = "home" }
                "transfers" -> TvTransfers(vm) { route = "home" }
                "settings" -> TvSettings(vm) { route = "home" }
                else -> TvHome(vm) { route = it }
            }

            IncomingRequestDialog(vm)
        }
    }
}

/** Borda de FOCO forte (roxo 2dp) — posição do D-pad sempre visível. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun tvCardBorder() = CardDefaults.border(
    focusedBorder = androidx.tv.material3.Border(
        androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    ),
)

private data class TvSection(val route: String, val icon: ImageVector, val label: Int)

private val NAV_SECTIONS = listOf(
    TvSection("transfers", Icons.Filled.SwapVert, R.string.nav_transfers),
    TvSection("settings", Icons.Filled.Settings, R.string.nav_settings),
)

/** "Chip" escuro no estilo do app de celular (o chip padrão da TV é claro). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvChip(
    label: String,
    icon: ImageVector? = null,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        border = tvCardBorder(),
        colors = CardDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let {
                Icon(
                    it,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/**
 * Barra ao vivo da TV: aparece em qualquer tela (Início, Enviar) enquanto
 * houver transferência ativa — enviando ou recebendo, com % e progresso.
 */
@Composable
private fun TvLiveTransfers(vm: AppViewModel) {
    val transfers by vm.transfers.collectAsState()
    val active = transfers.filter {
        it.state == TransferState.CONNECTING ||
            it.state == TransferState.TRANSFERRING ||
            it.state == TransferState.PAUSED
    }
    if (active.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        active.forEach { item ->
            val total = item.files.sumOf { it.size }
            val done = item.progress.values.sum().coerceAtMost(total)
            val fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
            Column {
                Text(
                    (if (item.direction == com.fileflow.core.model.TransferDirection.RECEIVED)
                        stringResource(R.string.transfers_peer_received, item.peerName)
                    else
                        stringResource(R.string.transfers_peer, item.peerName)) +
                        " · " + Format.percent(done, total) + "%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    Modifier
                        .fillMaxWidth(0.7f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvHome(vm: AppViewModel, onNavigate: (String) -> Unit) {
    val devices by vm.devices.collectAsState()
    val online by vm.networkOnline.collectAsState()

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            NAV_SECTIONS.forEachIndexed { index, section ->
                if (index > 0) Spacer(Modifier.width(10.dp))
                TvChip(
                    label = stringResource(section.label),
                    icon = section.icon,
                    onClick = { onNavigate(section.route) },
                )
            }
        }

        if (!online) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.error_no_network),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        // Este aparelho é exibido à parte — nunca aparece como "dispositivo".
        Spacer(Modifier.height(10.dp))
        val selfIp = remember { vm.localAddresses().firstOrNull() }
        Text(
            stringResource(R.string.home_this_device) + ": " + vm.selfName +
                (selfIp?.let { " · $it" } ?: ""),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.secondary,
        )

        // Barra ao vivo na Início: envia OU recebe, o andamento fica à vista.
        TvLiveTransfers(vm)

        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ActionCard(Icons.Filled.Upload, stringResource(R.string.home_send), 158.dp) {
                onNavigate("send")
            }
            ActionCard(Icons.Filled.Download, stringResource(R.string.home_receive), 158.dp) {
                onNavigate("receive")
            }
        }

        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.home_devices),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TvChip(
                label = stringResource(R.string.action_refresh),
                icon = Icons.Filled.Refresh,
                onClick = { vm.refreshDevicesNow() },
            )
        }

        if (devices.isEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.home_no_devices_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Spacer(Modifier.height(6.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(devices, key = { _, d -> d.id + d.address }) { _, device ->
                    Card(
                        onClick = { onNavigate("send") },
                        modifier = Modifier.fillMaxWidth(0.8f),
                        scale = CardDefaults.scale(1f, 1f, 1f),
                        border = tvCardBorder(),
                        colors = CardDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                        ),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (device.isTv) Icons.Filled.Tv else Icons.Filled.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    device.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (device.address.isNotBlank()) {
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
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ActionCard(icon: ImageVector, label: String, width: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.size(width, 86.dp),
        scale = CardDefaults.scale(1f, 1f, 1f),
        border = tvCardBorder(),
        colors = CardDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
        ),
    ) {
        Column(
            Modifier.padding(14.dp).fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Envio a partir da TV: coleções de mídia à esquerda, destinos à direita. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSend(vm: AppViewModel, onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var category by remember { mutableStateOf(0) }
    var entries by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var selected by remember { mutableStateOf(setOf<MediaEntry>()) }
    var showManualIp by remember { mutableStateOf(false) }
    val devices by vm.devices.collectAsState()
    var target by remember { mutableStateOf<SendTarget?>(null) }

    LaunchedEffect(category) { entries = loadMedia(context, category) }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.home_send),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TvChip(label = stringResource(R.string.common_back), onClick = onBack)
        }
        Spacer(Modifier.height(10.dp))
        TvLiveTransfers(vm)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                stringResource(R.string.media_video),
                stringResource(R.string.media_photo),
                stringResource(R.string.media_audio),
                stringResource(R.string.media_download),
            ).forEachIndexed { index, label ->
                FilterChipSafe(
                    selected = category == index,
                    onClick = { category = index; selected = emptySet() },
                    label = label,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Row(Modifier.weight(1f)) {
            LazyColumn(
                modifier = Modifier.weight(1.2f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(entries, key = { _, e -> e.uri.toString() }) { _, entry ->
                    val isSel = selected.contains(entry)
                    Card(
                        onClick = {
                            selected = if (isSel) selected - entry else selected + entry
                        },
                        modifier = Modifier.fillMaxWidth(0.88f),
                        scale = CardDefaults.scale(1f, 1f, 1f),
                        border = tvCardBorder(),
                        colors = CardDefaults.colors(
                            containerColor = if (isSel) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                        ),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSel) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    Format.bytes(entry.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (isSel) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.width(18.dp))

            // Coluna de destinos: selecionou arquivo → OK no aparelho = envia direto.
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item { TvLiveTransfers(vm) }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.send_to),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TvChip(
                            label = "IP",
                            onClick = { showManualIp = true },
                        )
                        Spacer(Modifier.width(6.dp))
                        TvChip(
                            label = stringResource(R.string.action_refresh),
                            icon = Icons.Filled.Refresh,
                            onClick = { vm.refreshDevicesNow() },
                        )
                    }
                }
                if (showManualIp) {
                    item {
                        com.fileflow.app.ui.mobile.ManualIpDialog(
                            onDismiss = { showManualIp = false },
                            onConnect = { host, port ->
                                vm.addManualDevice(host, port)
                                showManualIp = false
                            },
                        )
                    }
                }
                item {
                    Text(
                        if (selected.isEmpty()) stringResource(R.string.tv_pick_files_hint)
                        else stringResource(R.string.tv_selected_count, selected.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val targets = devices.filter { it.address.isNotBlank() }
                if (targets.isEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.home_no_devices_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(targets, key = { _, d -> d.id + d.address }) { _, device ->
                    Card(
                        onClick = {
                            if (selected.isNotEmpty()) {
                                // Objetivo: OK no aparelho = envia direto.
                                vm.sendTv(
                                    SendTarget(
                                        host = device.address,
                                        port = device.port,
                                        name = device.name,
                                        pinFingerprint = vm.fingerprintFor(device.id),
                                    ),
                                    selected.toList(),
                                )
                                selected = emptySet()
                                target = null
                                onBack()
                            } else {
                                target = SendTarget(
                                    host = device.address,
                                    port = device.port,
                                    name = device.name,
                                    pinFingerprint = vm.fingerprintFor(device.id),
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(0.88f),
                        scale = CardDefaults.scale(1f, 1f, 1f),
                        border = tvCardBorder(),
                        colors = CardDefaults.colors(
                            containerColor = if (target?.host == device.address)
                                MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                        ),
                    ) {
                        Text(
                            device.name,
                            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }
}

/** FilterChip da TV com rótulo simples (assina o experimental da lib). */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun FilterChipSafe(selected: Boolean, onClick: () -> Unit, label: String) {
    androidx.tv.material3.FilterChip(
        selected = selected,
        onClick = onClick,
    ) {
        Text(label)
    }
}

/** Recepção na TV: status simples, sem QR nem código (estilo direto). */
@Composable
private fun TvReceive(onBack: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(36.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            stringResource(R.string.receive_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.receive_waiting),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.receive_always_on_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = onBack) {
            Text(stringResource(R.string.common_back))
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvTransfers(vm: AppViewModel, onBack: () -> Unit) {
    val transfers by vm.transfers.collectAsState()
    val history by vm.history.collectAsState()
    val dateFmt = remember {
        java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.getDefault())
    }
    // Cartões encerrados clicados expandem a lista completa de arquivos.
    var expandedIds by remember { mutableStateOf(setOf<String>()) }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }
    fun toggle(id: String) {
        expandedIds = if (id in expandedIds) expandedIds - id else expandedIds + id
    }

    val filteredTransfers = if (selectedCategory == null) {
        transfers
    } else {
        transfers.filter { item ->
            item.files.any { FileCategory.fromFileName(it.name) == selectedCategory }
        }
    }

    val active = filteredTransfers.filter {
        it.state == TransferState.PENDING || it.state == TransferState.CONNECTING ||
            it.state == TransferState.TRANSFERRING || it.state == TransferState.PAUSED
    }
    val finished = filteredTransfers.filter { it !in active }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nav_transfers),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            if (finished.isNotEmpty() || history.isNotEmpty()) {
                TvChip(
                    label = stringResource(R.string.action_clear_all),
                    icon = Icons.Filled.Delete,
                    onClick = { vm.clearTransfers() },
                )
            }
            Spacer(Modifier.width(10.dp))
            TvChip(label = stringResource(R.string.common_back), onClick = onBack)
        }
        Spacer(Modifier.height(10.dp))
        androidx.compose.foundation.lazy.LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                TvChip(
                    label = stringResource(R.string.cat_all),
                    onClick = { selectedCategory = null },
                )
            }
            itemsIndexed(FileCategory.entries) { _, cat ->
                TvChip(
                    label = cat.label(),
                    icon = cat.icon(),
                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        // Lista única cronológica: recebimento e envio intercalados, sem seções.
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (active.isEmpty() && finished.isEmpty() && (selectedCategory != null || history.isEmpty())) {
                item { Text(stringResource(R.string.transfers_empty)) }
            }
            itemsIndexed(active, key = { _, t -> t.transferId }) { _, item ->
                TvTransferCard(item, dateFmt, expanded = false, onToggle = {}, onInstall = { vm.installReceivedApk(it) })
            }
            itemsIndexed(finished, key = { _, t -> "f" + t.transferId }) { _, item ->
                TvTransferCard(
                    item, dateFmt,
                    expanded = item.transferId in expandedIds,
                    onToggle = { toggle(item.transferId) },
                    onInstall = { vm.installReceivedApk(it) },
                )
            }
            itemsIndexed(history, key = { _, h -> "h" + h.id + h.finishedAt }) { _, entry ->
                Card(
                    onClick = {},
                    scale = CardDefaults.scale(1f, 1f, 1f),
                    colors = CardDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                    ),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth(0.7f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (entry.direction == com.fileflow.core.model.TransferDirection.SENT)
                                    Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                contentDescription = null,
                                tint = if (entry.direction == com.fileflow.core.model.TransferDirection.SENT)
                                    MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (entry.direction == com.fileflow.core.model.TransferDirection.RECEIVED)
                                    stringResource(R.string.transfers_peer_received, entry.peerName.ifBlank { "—" })
                                else
                                    stringResource(R.string.transfers_peer, entry.peerName.ifBlank { "—" }),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                stateLabel(entry.state),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (entry.state == TransferState.COMPLETED)
                                    MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                            )
                        }
                        Text(
                            dateFmt.format(java.util.Date(entry.finishedAt)) + " · " +
                                stringResource(
                                    R.string.transfers_files_summary,
                                    entry.fileCount, Format.bytes(entry.totalBytes),
                                ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        entry.location?.let {
                            Text(
                                stringResource(R.string.history_location, it),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Cartão de transferência na TV: lista expansível e instalação por OK. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvTransferCard(
    item: com.fileflow.core.model.TransferItem,
    dateFmt: java.text.SimpleDateFormat,
    expanded: Boolean,
    onToggle: () -> Unit,
    onInstall: (String) -> Unit,
) {
    val total = item.files.sumOf { it.size }
    val done = item.progress.values.sum().coerceAtMost(total)
    val firstApk = item.files.firstOrNull { it.name.endsWith(".apk", ignoreCase = true) }
    val isTerminal = item.state == TransferState.COMPLETED ||
        item.state == TransferState.FAILED || item.state == TransferState.CANCELED
    // 1 único APK recebido e concluído: OK instala direto (estilo SFTTV).
    val directInstall = isTerminal && item.direction == com.fileflow.core.model.TransferDirection.RECEIVED &&
        item.files.size == 1 && firstApk != null
    Card(
        modifier = Modifier.fillMaxWidth(0.7f),
        scale = CardDefaults.scale(1f, 1f, 1f),
        border = tvCardBorder(),
        onClick = {
            when {
                directInstall -> onInstall(firstApk.name)
                isTerminal && item.files.isNotEmpty() -> onToggle()
            }
        },
        colors = CardDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
        ),
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (item.direction == com.fileflow.core.model.TransferDirection.SENT)
                        Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                    contentDescription = null,
                    tint = if (item.direction == com.fileflow.core.model.TransferDirection.SENT)
                        MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (item.direction == com.fileflow.core.model.TransferDirection.RECEIVED)
                        stringResource(R.string.transfers_peer_received, item.peerName)
                    else
                        stringResource(R.string.transfers_peer, item.peerName),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stateLabel(item.state),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (item.state == TransferState.COMPLETED)
                        MaterialTheme.colorScheme.secondary
                    else if (item.state == TransferState.FAILED) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.peerIp.isNotBlank()) {
                Text(
                    stringResource(R.string.receive_ip_label) + " " + item.peerIp + " · " +
                        dateFmt.format(java.util.Date(item.startedAt)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item.files.firstOrNull()?.let { first ->
                Text(
                    first.name + if (item.files.size > 1) " (+" + (item.files.size - 1) + ")" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                Text(
                    stringResource(R.string.transfers_files_summary, item.files.size, Format.bytes(total)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.state == TransferState.TRANSFERRING && total > 0) {
                val fraction = (done.toFloat() / total).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(
                        R.string.transfers_progress_detail,
                        Format.bytes(done), Format.bytes(total), Format.percent(done, total),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item.message?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            // Lista expansiva: 2+ arquivos → OK no cartão abre todos, e cada
            // APK recebido instala com OK na própria linha.
            if (expanded && isTerminal) {
                Spacer(Modifier.height(8.dp))
                item.files.forEach { f ->
                    val canInstall = item.direction == com.fileflow.core.model.TransferDirection.RECEIVED &&
                        item.state == TransferState.COMPLETED &&
                        f.name.endsWith(".apk", ignoreCase = true)
                    Card(
                        onClick = { if (canInstall) onInstall(f.name) },
                        modifier = Modifier.fillMaxWidth(),
                        scale = CardDefaults.scale(1f, 1f, 1f),
                        border = tvCardBorder(),
                        colors = CardDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
                        ),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp).fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    f.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                )
                                Text(
                                    Format.bytes(f.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (canInstall) {
                                Text(
                                    stringResource(R.string.action_install),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }
    }
}

/** Configurações na TV: idioma, tema e relatório. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvSettings(vm: AppViewModel, onBack: () -> Unit) {
    val settings by vm.settings.collectAsState()
    var showLanguage by remember { mutableStateOf(false) }
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity

    if (showLanguage) {
        LanguageDialog(
            currentTag = settings.language,
            onLanguageChosen = { tag ->
                if (tag != settings.language) {
                    vm.setLanguage(tag)
                    activity?.window?.decorView?.post {
                        runCatching { activity?.recreate() }
                    }
                }
            },
            onDismiss = { showLanguage = false },
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.nav_settings),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TvChip(label = stringResource(R.string.common_back), onClick = onBack)
        }
        Spacer(Modifier.height(14.dp))

        // Idioma em primeiro, tema logo abaixo.
        Text(
            stringResource(R.string.settings_language),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Card(
            onClick = { showLanguage = true },
            scale = CardDefaults.scale(1f, 1f, 1f),
            border = tvCardBorder(),
            colors = CardDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                focusedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f),
            ),
        ) {
            Text(
                com.fileflow.app.ui.common.languageDisplayName(settings.language),
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.settings_theme),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvChip(
                label = stringResource(R.string.theme_dark),
                selected = settings.themeMode == "dark",
                onClick = { vm.setThemeMode("dark") },
            )
            TvChip(
                label = stringResource(R.string.theme_light),
                selected = settings.themeMode == "light",
                onClick = { vm.setThemeMode("light") },
            )
            TvChip(
                label = stringResource(R.string.theme_auto),
                selected = settings.themeMode == "auto",
                onClick = { vm.setThemeMode("auto") },
            )
        }

        Spacer(Modifier.height(18.dp))

        val ctx = androidx.compose.ui.platform.LocalContext.current
        TvChip(
            label = stringResource(R.string.report_send),
            onClick = {
                val text = vm.diagnosticsText()
                runCatching {
                    ctx.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, text)
                            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    )
                }
            },
        )

        Spacer(Modifier.height(18.dp))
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

private fun loadMedia(context: android.content.Context, category: Int): List<MediaEntry> {
    val out = ArrayList<MediaEntry>()
    runCatching {
        if (category == 3 && android.os.Build.VERSION.SDK_INT < 29) {
            // Android 9: MediaStore.Downloads não existe — lista a pasta
            // pública de Downloads direto do disco.
            val dir = android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS
            )
            dir?.listFiles()
                ?.sortedByDescending { it.lastModified() }
                ?.take(200)
                ?.forEach { f ->
                    out.add(
                        MediaEntry(
                            uri = android.net.Uri.fromFile(f),
                            name = f.name,
                            size = f.length(),
                        )
                    )
                }
            return out.distinctBy { it.uri }
        }

        val collection = when (category) {
            0 -> android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            1 -> android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            2 -> android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            else -> {
                // Guarda extra: só toca no campo MediaStore.Downloads no 29+.
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI
                } else {
                    android.provider.MediaStore.Files.getContentUri("external")
                }
            }
        }
        context.contentResolver.query(
            collection,
            arrayOf(
                android.provider.MediaStore.MediaColumns._ID,
                android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                android.provider.MediaStore.MediaColumns.SIZE,
            ),
            null, null,
            android.provider.MediaStore.MediaColumns.DATE_MODIFIED + " DESC",
        )?.use { c ->
            while (c.moveToNext() && out.size < 200) {
                val id = c.getLong(0)
                out.add(
                    MediaEntry(
                        uri = android.content.ContentUris.withAppendedId(collection, id),
                        name = c.getString(1) ?: "?",
                        size = c.getLong(2),
                    )
                )
            }
        }
    }
    return out.distinctBy { it.uri }
}
