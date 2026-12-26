package com.fileflow.app.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import com.fileflow.app.R
import com.fileflow.app.ui.AppViewModel
import com.fileflow.app.ui.FileCategory
import com.fileflow.app.ui.Format
import com.fileflow.app.ui.stateLabel
import com.fileflow.core.model.TransferDirection
import com.fileflow.core.model.TransferItem
import com.fileflow.core.model.TransferState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val dateFmt = SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault())

/**
 * Transferências: lista viva em andamento + registro das antigas (data,
 * aparelho, IP, tamanho) — tudo em um só lugar, com cores por direção.
 */
@Composable
fun TransfersScreen(vm: AppViewModel, modifier: Modifier = Modifier) {
    val transfers by vm.transfers.collectAsState()
    val history by vm.history.collectAsState()
    val expandedIds = remember { mutableStateOf(setOf<String>()) }
    var selectedCategory by remember { mutableStateOf<FileCategory?>(null) }
    fun toggle(id: String) {
        expandedIds.value = if (id in expandedIds.value) expandedIds.value - id else expandedIds.value + id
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

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 840.dp).fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.nav_transfers),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (finished.isNotEmpty() || history.isNotEmpty()) {
                        TextButton(onClick = { vm.clearTransfers() }) {
                            Icon(Icons.Filled.Delete, contentDescription = null, Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.action_clear_all))
                        }
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text(stringResource(R.string.cat_all)) },
                        )
                    }
                    items(FileCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                            leadingIcon = { Icon(cat.icon(), contentDescription = null, Modifier.size(16.dp)) },
                            label = { Text(cat.label()) },
                        )
                    }
                }
            }
            if (active.isEmpty() && finished.isEmpty() && (selectedCategory != null || history.isEmpty())) {
                item { Text(stringResource(R.string.transfers_empty)) }
            }

        // Passado mesclado (fila viva + histórico), SEM duplicar, mais recente primeiro.
        val historyById = history.associateBy { it.id }
        val past = finished.map { it to historyById[it.transferId] } +
            history.filter { h -> finished.none { it.transferId == h.id } }.map { null to it }

        // Lista única cronológica: recebimento e envio intercalados.
        items(active, key = { it.transferId }) { item ->
            TransferCard(item = item, vm = vm, expanded = item.transferId in expandedIds.value,
                onToggle = { toggle(item.transferId) })
        }

        items(past.sortedByDescending { it.second?.finishedAt ?: 0L },
            key = { "p" + (it.first?.transferId ?: it.second!!.id) }) { (item, entry) ->
            if (item != null) {
                TransferCard(item = item, vm = vm, expanded = item.transferId in expandedIds.value,
                    onToggle = { toggle(item.transferId) })
            } else if (entry != null) {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        TransferTitleRow(
                            direction = entry.direction,
                            peerName = entry.peerName.ifBlank { "—" },
                            stateText = stateLabel(entry.state),
                            stateColor = if (entry.state == TransferState.COMPLETED)
                                MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            dateFmt.format(Date(entry.finishedAt)) + " · " +
                                stringResource(R.string.transfers_files_summary, entry.fileCount, Format.bytes(entry.totalBytes)),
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
}

@Composable
private fun TransferTitleRow(
    direction: TransferDirection,
    peerName: String,
    stateText: String,
    stateColor: androidx.compose.ui.graphics.Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (direction == TransferDirection.SENT) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
            contentDescription = null,
            // Cores por direção: envio violeta, recepção turquesa.
            tint = if (direction == TransferDirection.SENT)
                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        )
        Spacer(Modifier.size(10.dp))
        Text(
            if (direction == TransferDirection.SENT)
                stringResource(R.string.transfers_peer, peerName)
            else
                stringResource(R.string.transfers_peer_received, peerName),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        Text(stateText, style = MaterialTheme.typography.labelLarge, color = stateColor)
    }
}

@Composable
fun TransferCard(
    item: TransferItem,
    vm: AppViewModel,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val total = item.files.sumOf { it.size }
    val done = item.progress.values.sum().coerceAtMost(total)
    val active = item.state == TransferState.TRANSFERRING
    val isTerminal = item.state == TransferState.COMPLETED ||
        item.state == TransferState.FAILED || item.state == TransferState.CANCELED

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            Modifier
                .padding(14.dp)
                .clickable(enabled = isTerminal && item.files.isNotEmpty()) { onToggle() },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            TransferTitleRow(
                direction = item.direction,
                peerName = item.peerName,
                stateText = stateLabel(item.state),
                stateColor = when (item.state) {
                    TransferState.COMPLETED -> MaterialTheme.colorScheme.secondary
                    TransferState.FAILED -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            // Máximo de informação: IP, data/hora, arquivo(s), categoria e tamanho.
            val timeText = if (item.startedAt > 0L) dateFmt.format(Date(item.startedAt)) else ""
            val ipAndTime = buildString {
                if (item.peerIp.isNotBlank()) {
                    append(stringResource(R.string.receive_ip_label)).append(" ").append(item.peerIp)
                }
                if (timeText.isNotBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(timeText)
                }
            }
            if (ipAndTime.isNotBlank()) {
                Text(
                    ipAndTime,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val first = item.files.firstOrNull()
            if (first != null) {
                val category = FileCategory.fromFileName(first.name)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        category.icon(),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        first.name + if (item.files.size > 1) " (+" + (item.files.size - 1) + ")" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
                Text(
                    category.label() + " · " + stringResource(
                        R.string.transfers_files_summary,
                        item.files.size,
                        Format.bytes(total),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (item.state != TransferState.COMPLETED && total > 0) {
                LinearProgressIndicator(
                    progress = { Format.percent(done, total) / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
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
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (item.state == TransferState.TRANSFERRING) {
                    TextButton(onClick = { vm.pauseTransfer(item.transferId) }) {
                        Text(stringResource(R.string.action_pause))
                    }
                }
                if (item.state == TransferState.PAUSED) {
                    TextButton(onClick = { vm.resumeTransfer(item.transferId) }) {
                        Text(stringResource(R.string.action_resume))
                    }
                }
                if (item.state in setOf(
                        TransferState.TRANSFERRING, TransferState.PAUSED,
                        TransferState.CONNECTING, TransferState.PENDING,
                    )
                ) {
                    TextButton(onClick = { vm.cancelTransfer(item.transferId) }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
                val apkFiles = if (item.direction == TransferDirection.RECEIVED && item.state == TransferState.COMPLETED) {
                    item.files.filter { it.name.endsWith(".apk", ignoreCase = true) }
                } else emptyList()
                if (apkFiles.isNotEmpty() && !expanded) {
                    FilledTonalButton(onClick = { vm.installReceivedApk(apkFiles.first().name) }) {
                        Text(stringResource(R.string.action_install))
                    }
                }
            }
            // Lista expansível: toque no cartão encerrado mostra todos os
            // arquivos; cada APK recebido tem seu próprio Instalar.
            if (expanded && isTerminal) {
                Spacer(Modifier.size(6.dp))
                item.files.forEach { f ->
                    val canInstall = item.direction == TransferDirection.RECEIVED &&
                        item.state == TransferState.COMPLETED &&
                        f.name.endsWith(".apk", ignoreCase = true)
                    val fileCat = FileCategory.fromFileName(f.name)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            fileCat.icon(),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            Text(
                                fileCat.label() + " · " + Format.bytes(f.size),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (canInstall) {
                            FilledTonalButton(onClick = { vm.installReceivedApk(f.name) }) {
                                Text(stringResource(R.string.action_install))
                            }
                        }
                    }
                }
            }
        }
    }
}
