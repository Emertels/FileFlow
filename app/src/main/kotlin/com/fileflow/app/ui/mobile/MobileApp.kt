package com.fileflow.app.ui.mobile

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Computer

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fileflow.app.R
import com.fileflow.app.ui.AppViewModel
import com.fileflow.core.model.DiscoveredDevice
import com.fileflow.core.model.TransferState

/** Telas de nível superior no celular. */
sealed class Dest {
    data object Home : Dest()
    data object Send : Dest()
    data object Receive : Dest()
    data object Transfers : Dest()
    data object History : Dest()
    data object Settings : Dest()
}

/** URIs vindas do menu Compartilhar, aguardando o fluxo de envio. */
object ShareIntake {
    @Volatile
    var pendingUris: List<Uri>? = null
}

/** Mapeia a rota salva (saveable) para a tela correspondente. */
private fun routeToDest(route: String): Dest = when (route) {
    "send" -> Dest.Send
    "receive" -> Dest.Receive
    "transfers" -> Dest.Transfers
    "history" -> Dest.History
    "settings" -> Dest.Settings

    else -> Dest.Home
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileApp(vm: AppViewModel) {
    // rememberSaveable: a tela corrente sobrevive à recriação da Activity
    // (troca de idioma nos Ajustes não joga o usuário para a Home).
    var route by rememberSaveable { mutableStateOf("home") }
    var tab by rememberSaveable { mutableStateOf(0) }
    val dest = routeToDest(route)

    // Abre o fluxo de envio quando o app recebe um compartilhamento
    // (funciona mesmo com o app já aberto em segundo plano — onNewIntent).
    val sharedUris by vm.sharedUris.collectAsState()
    LaunchedEffect(sharedUris) {
        if (sharedUris != null) route = "send"
    }
    LaunchedEffect(Unit) {
        if (ShareIntake.pendingUris != null) route = "send"
    }

    // Alguém começou a enviar para este aparelho → mostra a porcentagem
    // na hora, sem o usuário precisar navegar até Transferências.
    val transfers by vm.transfers.collectAsState()
    LaunchedEffect(transfers) {
        val receiving = transfers.any {
            it.direction == com.fileflow.core.model.TransferDirection.RECEIVED &&
                (it.state == com.fileflow.core.model.TransferState.CONNECTING ||
                    it.state == com.fileflow.core.model.TransferState.TRANSFERRING)
        }
        if (receiving && (route == "home" || route == "receive")) route = "transfers"
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(500)
        vm.startDiscovery()
    }

    // Confirmação de chegada: cada arquivo verificado aparece como aviso,
    // para nunca ficar a dúvida de "baixou ou não baixou".
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        vm.savedFiles.collect { f ->
            snackbar.showSnackbar(context.getString(R.string.receive_saved_snackbar, f.displayName))
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                val items = listOf(
                    TabItem(Icons.Filled.Home, stringResource(R.string.nav_home)),
                    TabItem(Icons.Filled.SwapVert, stringResource(R.string.nav_transfers)),
                    TabItem(Icons.Filled.Settings, stringResource(R.string.nav_settings)),
                )
                items.forEachIndexed { index, item ->
                    NavigationBarItem(
                        selected = tab == index && dest != Dest.Send && dest != Dest.Receive,
                        onClick = {
                            tab = index
                            route = when (index) {
                                0 -> "home"
                                1 -> "transfers"
                                else -> "settings"
                            }
                        },
                        icon = { Icon(item.icon, contentDescription = item.label) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Progresso ao vivo em qualquer tela (menos na fila, que já mostra
            // tudo): a porcentagem fica à vista durante todo o envio/recebimento.
            if (dest != Dest.Transfers) {
                LiveTransferBanner(vm)
            }
            Box(Modifier.fillMaxSize().weight(1f)) {
                when (dest) {
                    Dest.Home -> HomeScreen(vm, Modifier,
                        onSend = { route = "send" },
                        onReceive = { route = "receive" },
                    )
                    Dest.Send -> SendScreen(vm, Modifier, onDone = { route = "transfers" })
                    Dest.Receive -> ReceiveScreen(vm, Modifier, onClose = { route = "home" })
                    Dest.Transfers -> TransfersScreen(vm, Modifier)
                    Dest.History -> TransfersScreen(vm, Modifier)
                    Dest.Settings -> SettingsScreen(vm, Modifier)
                    else -> HomeScreen(vm, Modifier,
                        onSend = { route = "send" },
                        onReceive = { route = "receive" },
                    )
                }
            }
        }
    }

    IncomingRequestDialog(vm)
}

private data class TabItem(val icon: ImageVector, val label: String)

/**
 * Progresso ao vivo das transferências em andamento, visível em qualquer
 * tela — no estilo do Send Files to TV, a porcentagem fica sempre à vista
 * tanto no aparelho que envia quanto no que recebe.
 */
@Composable
private fun LiveTransferBanner(vm: AppViewModel) {
    val transfers by vm.transfers.collectAsState()
    val active = transfers.filter {
        it.state == TransferState.CONNECTING ||
            it.state == TransferState.TRANSFERRING ||
            it.state == TransferState.PAUSED
    }
    if (active.isEmpty()) return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        active.forEach { item ->
            TransferCard(item = item, vm = vm, expanded = false, onToggle = {})
        }
    }
}

@Composable
private fun HomeScreen(
    vm: AppViewModel,
    modifier: Modifier = Modifier,
    onSend: () -> Unit,
    onReceive: () -> Unit,
) {
    val devices by vm.devices.collectAsState()
    val receiving by vm.isReceiving.collectAsState()
    val online by vm.networkOnline.collectAsState()

    LazyColumn(
        modifier = modifier.fillMaxSize().animateContentSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineMedium,
            )
            // Este aparelho fica explícito à parte — nunca entra na lista de
            // dispositivos disponíveis (que são os OUTROS aparelhos).
            Text(
                stringResource(R.string.home_this_device) + ": " + vm.selfName +
                    " · " + (vm.localAddresses().firstOrNull() ?: "—"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary,
            )
            if (!online) {
                Text(
                    stringResource(R.string.error_no_network),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ActionCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.Upload,
                    title = stringResource(R.string.home_send),
                    subtitle = stringResource(R.string.home_send_desc),
                    onClick = onSend,
                )
                ActionCard(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.Download,
                    title = stringResource(R.string.home_receive),
                    subtitle = stringResource(R.string.home_receive_desc),
                    onClick = onReceive,
                )
            }
        }
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                Text(
                    stringResource(R.string.home_devices),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.refreshDevicesNow() }) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                    )
                }
            }
        }
        if (devices.isEmpty()) {
            item {
                var showManual by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.home_no_devices), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.home_no_devices_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(6.dp))
                        TextButton(onClick = { showManual = true }) {
                            Text(stringResource(R.string.home_manual_ip))
                        }
                    }
                }
                if (showManual) {
                    ManualIpDialog(
                        onDismiss = { showManual = false },
                        onConnect = { host, port ->
                            vm.addManualDevice(host, port)
                        },
                    )
                }
            }
        } else {
            items(devices.filter { it.address.isNotBlank() }, key = { it.id + it.address }) { device ->
                DeviceRow(device)
            }
        }
    }
}

@Composable
private fun ActionCard(
    modifier: Modifier,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = modifier.height(140.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun DeviceRow(device: DiscoveredDevice) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (device.isTv) Icons.Filled.Tv else Icons.Filled.Smartphone,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Text(device.name, style = MaterialTheme.typography.titleMedium)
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

/** Diálogo global: alguém quer enviar arquivos para este aparelho. */
@Composable
fun IncomingRequestDialog(vm: AppViewModel) {
    val request by vm.incomingRequest.collectAsState()
    val current = request ?: return
    val showDuplicateOptions = current.hasDuplicates

    AlertDialog(
        onDismissRequest = { vm.respondIncoming(false) },
        title = { Text(stringResource(R.string.receive_incoming_title)) },
        text = {
            Column {
                Text(stringResource(R.string.receive_incoming_from, current.sender.name))
                Text(
                    "${current.files.size} ${stringResource(R.string.receive_incoming_files)} · " +
                        com.fileflow.app.ui.Format.bytes(current.files.sumOf { it.size }),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!current.trusted) {
                    Text(
                        stringResource(R.string.receive_incoming_untrusted),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (showDuplicateOptions) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.receive_duplicate_ask), style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Row {
                if (showDuplicateOptions) {
                    TextButton(onClick = {
                        vm.respondIncoming(true, com.fileflow.core.model.DuplicatePolicy.SKIP)
                    }) { Text(stringResource(R.string.policy_skip)) }
                    TextButton(onClick = {
                        vm.respondIncoming(true, com.fileflow.core.model.DuplicatePolicy.OVERWRITE)
                    }) { Text(stringResource(R.string.policy_overwrite)) }
                    TextButton(onClick = {
                        vm.respondIncoming(true, com.fileflow.core.model.DuplicatePolicy.RENAME)
                    }) { Text(stringResource(R.string.policy_rename)) }
                } else {
                    TextButton(onClick = {
                        vm.respondIncoming(true, com.fileflow.core.model.DuplicatePolicy.RENAME)
                    }) { Text(stringResource(R.string.receive_accept)) }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.respondIncoming(false) }) {
                Text(stringResource(R.string.receive_reject))
            }
        },
    )
}
