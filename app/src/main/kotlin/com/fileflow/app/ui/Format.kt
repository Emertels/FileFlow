package com.fileflow.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.fileflow.app.R
import com.fileflow.core.model.TransferState
import java.util.Locale

/** Formatação de tamanhos, velocidade e estados para a UI. */
object Format {

    fun bytes(value: Long): String {
        if (value < 1024) return "$value B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var v = value.toDouble()
        var i = -1
        while (v >= 1024 && i < units.size - 1) {
            v /= 1024
            i++
        }
        return String.format(Locale.getDefault(), "%.1f %s", v, units[i])
    }

    fun speed(bytesPerSec: Long): String =
        if (bytesPerSec <= 0) "—" else bytes(bytesPerSec) + "/s"

    fun eta(seconds: Long): String = when {
        seconds < 0 -> "—"
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60}min"
        else -> "${seconds / 3600}h ${(seconds % 3600) / 60}min"
    }

    fun percent(done: Long, total: Long): Int =
        if (total <= 0) 0 else ((done * 100) / total).coerceIn(0, 100).toInt()
}

/** Rótulo traduzido do estado da transferência. */
@Composable
fun stateLabel(state: TransferState): String = when (state) {
    TransferState.PENDING -> stringResource(R.string.state_pending)
    TransferState.CONNECTING -> stringResource(R.string.state_connecting)
    TransferState.TRANSFERRING -> stringResource(R.string.state_transferring)
    TransferState.PAUSED -> stringResource(R.string.state_paused)
    TransferState.COMPLETED -> stringResource(R.string.state_completed)
    TransferState.FAILED -> stringResource(R.string.state_failed)
    TransferState.CANCELED -> stringResource(R.string.state_canceled)
}
