package com.fileflow.core.transport

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import com.fileflow.core.protocol.ControlMsg
import kotlinx.serialization.Serializable

/** Persistência dos dispositivos confiáveis (implementada pelo app com SQLite). */
interface TrustedStore {
    fun all(): List<com.fileflow.core.model.TrustedDevice>
    fun upsert(device: com.fileflow.core.model.TrustedDevice)
    fun findByFingerprint(fingerprint: String): com.fileflow.core.model.TrustedDevice?
    fun remove(deviceId: String)
}

/** Estado de uma transferência interrompida, para retomada futura. */
@Serializable
data class PendingState(
    val transferId: String,
    val peerId: String,
    val peerName: String,
    val direction: String,
    val files: List<FileMeta>,
    /** fileId -> bytes confirmados pelo receptor. */
    val confirmed: Map<String, Long>,
    val updatedAt: Long,
)

/** Persistência de transferências interrompidas (implementada pelo app). */
interface PendingStore {
    fun save(state: PendingState)
    fun get(transferId: String): PendingState?
    fun remove(transferId: String)
}

/**
 * Decisões e destinos do lado receptor, fornecidos pelo app (UI + armazenamento).
 * Mantém o módulo de transporte livre de dependências do Android.
 */
interface IncomingDelegate {
    /**
     * Pergunta ao usuário (ou aplica política) se a oferta será aceita.
     *
     * Ao aceitar, o app também decide por onde cada arquivo recomeça:
     * [OfferDecision.resumes] informa os offsets efetivos (o backend de
     * armazenamento pode não conseguir retomar e devolver 0) e [OfferDecision.targets]
     * traz os destinos já criados, prontos para escrever nesses offsets.
     */
    suspend fun onOffer(
        sender: DeviceInfo,
        senderIp: String,
        senderFingerprint: String,
        offer: ControlMsg.Offer,
    ): OfferDecision

    /** Chamado quando cada arquivo termina (verificado ou não). */
    suspend fun onFileResult(
        transferId: String,
        file: FileMeta,
        savedName: String?,
        verified: Boolean,
    )

    /** Fim da sessão de recebimento. */
    suspend fun onSessionDone(transferId: String, sender: DeviceInfo, success: Boolean, message: String?)

    /** Novo dispositivo pareado (QR ou código) — registrar como confiável. */
    suspend fun onPairComplete(sender: DeviceInfo, fingerprint: String)
}

class OfferDecision(
    val accept: Boolean,
    val reason: String? = null,
    /** Arquivos que o receptor optou por não receber. */
    val skips: List<String> = emptyList(),
    /** fileId -> offset de retomada efetivo (0 quando recomeça do zero). */
    val resumes: Map<String, Long> = emptyMap(),
    /** fileId -> destino já criado e posicionado. */
    val targets: Map<String, TargetStream> = emptyMap(),
)

/**
 * Destino de escrita de um arquivo recebido.
 *
 * Enquanto o arquivo chega, os bytes vão para um nome provisório (`.part`);
 * [finalize] renomeia para o nome definitivo — já resolvido na criação, com
 * a política de duplicados aplicada — e fecha o fluxo.
 */
interface TargetStream : java.io.Closeable {
    val output: java.io.OutputStream

    /** Nome definitivo do arquivo (política de duplicados já aplicada). */
    val finalName: String

    /** Offset em que este destino efetivamente começa a escrever. */
    val effectiveResume: Long

    /** Bytes já gravados no destino (parcial + correntes). */
    fun bytesWritten(): Long

    /** SHA-256 do arquivo completo gravado em disco (para verificar retomadas). */
    fun fullHash(): String?

    /** Confirma o arquivo: fecha o fluxo e renomeia do provisório. */
    fun commit()

    /** Descarta o parcial (cancelamento explícito). */
    fun discard()
}
