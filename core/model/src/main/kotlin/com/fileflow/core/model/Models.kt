package com.fileflow.core.model

import kotlinx.serialization.Serializable

/** Identidade de um dispositivo FileFlow na rede local. */
@Serializable
data class DeviceInfo(
    /** Identificador estável gerado na primeira execução. */
    val id: String,
    val name: String,
    /** "phone" ou "tv". */
    val platform: String,
    val appVersion: Int,
)

/** Dispositivo encontrado pela descoberta ou digitado manualmente. */
data class DiscoveredDevice(
    val id: String,
    val name: String,
    val address: String,
    val port: Int,
    val isTv: Boolean,
)

/** Metadados de um arquivo dentro de uma oferta de transferência. */
@Serializable
data class FileMeta(
    /** Identificador único do arquivo dentro da transferência. */
    val id: String,
    /** Nome de exibição, com extensão. */
    val name: String,
    /** Caminho relativo quando a origem é uma pasta; nulo para arquivos avulsos. */
    val relativePath: String? = null,
    val size: Long,
    val lastModified: Long = 0L,
)

/** Estado de um item na fila de transferência. */
enum class TransferState {
    PENDING, CONNECTING, TRANSFERRING, PAUSED, COMPLETED, FAILED, CANCELED
}

/** Direção para o histórico. */
enum class TransferDirection { SENT, RECEIVED }

/** O que fazer quando o arquivo de destino já existe. */
enum class DuplicatePolicy { ASK, RENAME, OVERWRITE, SKIP }

/** Snapshot de progresso de um arquivo em transferência. */
data class FileProgress(
    val transferId: String,
    val fileId: String,
    val name: String,
    val bytesTotal: Long,
    val bytesDone: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
)

/** Item observável na fila de transferências. */
data class TransferItem(
    val transferId: String,
    val direction: TransferDirection,
    val peerName: String,
    val files: List<FileMeta>,
    val state: TransferState,
    val progress: Map<String, Long> = emptyMap(),
    val message: String? = null,
    /** IP do outro aparelho (origem no recebimento, destino no envio). */
    val peerIp: String = "",
    /** Início da transferência, para data/hora na lista. */
    val startedAt: Long = 0L,
)

/** Registro do histórico de transferências. */
data class HistoryEntry(
    val id: String,
    val direction: TransferDirection,
    val peerId: String,
    val peerName: String,
    val fileCount: Int,
    val totalBytes: Long,
    val state: TransferState,
    val startedAt: Long,
    val finishedAt: Long,
    /** Onde os arquivos foram salvos (recebidos) ou de onde partiram. */
    val location: String?,
)

/** Dispositivo pareado/confiável, persistido no aparelho. */
data class TrustedDevice(
    val deviceId: String,
    val name: String,
    /** SHA-256 do certificado TLS em hexadecimal, para fixação (pinning). */
    val fingerprint: String,
    val pairedAt: Long,
    val lastSeen: Long,
    val favorite: Boolean,
)
