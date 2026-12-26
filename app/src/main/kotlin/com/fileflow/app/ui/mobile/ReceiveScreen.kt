package com.fileflow.app.ui.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.fileflow.app.R
import com.fileflow.app.ui.AppViewModel

/**
 * Recepção: status simples, no estilo direto — sem QR nem código.
 * A recepção fica ativa sempre que o app está aberto (serviço em primeiro
 * plano); este aviso é dispensável.
 */
@Composable
fun ReceiveScreen(vm: AppViewModel, modifier: Modifier = Modifier, onClose: () -> Unit) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.receive_title), style = MaterialTheme.typography.headlineSmall)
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
        val ip = vm.localAddresses().firstOrNull()
        if (!ip.isNullOrBlank()) {
            Text(
                stringResource(R.string.receive_ip_label) + " " + ip,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.weight(1f))
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.common_back))
        }
    }
}
