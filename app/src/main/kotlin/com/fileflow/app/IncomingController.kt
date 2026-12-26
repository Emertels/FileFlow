package com.fileflow.app

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.DuplicatePolicy
import com.fileflow.core.model.FileMeta
import com.fileflow.core.model.TrustedDevice
import com.fileflow.app.ui.Format
import com.fileflow.core.protocol.ControlMsg
import com.fileflow.core.transport.IncomingDelegate
import com.fileflow.core.transport.OfferDecision
import com.fileflow.core.transport.TargetStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Liga o servidor de recebimento à interface: pede confirmação do usuário,
 * aplica políticas (espaço, duplicatas, confiança) e registra histórico.
 */
class IncomingController(private val graph: AppGraph) : IncomingDelegate {

    /** Pedido aguardando decisão do usuário na UI. */
    data class IncomingRequest(
        val transferId: String,
        val sender: DeviceInfo,
        val senderFingerprint: String,
        val files: List<FileMeta>,
        val trusted: Boolean,
        val hasDuplicates: Boolean,
        val sufficientSpace: Boolean,
    )

    private val _request = MutableStateFlow<IncomingRequest?>(null)
    val request = _request.asStateFlow()

    /** Arquivos recém-recebidos (para ações abrir/compartilhar na UI). */
    val savedFiles = MutableSharedFlow<SavedFile>(extraBufferCapacity = 32)

    data class SavedFile(
        val displayName: String,
        val mime: String,
        val uri: android.net.Uri?,
        val isApk: Boolean,
    )

    private val pendingDecisions = ConcurrentHashMap<String, CompletableDeferred<OfferDecision>>()

    override suspend fun onOffer(
        sender: DeviceInfo,
        senderIp: String,
        senderFingerprint: String,
        offer: ControlMsg.Offer,
    ): OfferDecision {
        graph.engine.enrichIncoming(offer.transferId, sender.name, senderIp, offer.files)
        AppLog.log(
            "RECV",
            "Oferta de ${sender.name} ($senderIp): ${offer.files.size} arquivo(s), " +
                Format.bytes(offer.files.sumOf { it.size }),
        )

        val settings = graph.settingsStore.current()
        val trusted = graph.trustedStore.findByFingerprint(senderFingerprint) != null
        val confirmed = graph.pendingStore.get(offer.transferId)?.confirmed ?: emptyMap()
        val needed = offer.files.sumOf { it.size } - confirmed.values.sum().coerceAtMost(offer.files.sumOf { it.size })
        val available = graph.destination.availableBytes()
        val enoughSpace = available == null || available >= needed

        if (!enoughSpace) {
            AppLog.log("RECV", "Recusado: espaço insuficiente")
            return OfferDecision(accept = false, reason = "Espaço insuficiente no destino")
        }

        val hasDuplicates = offer.files.any { graph.destination.exists(it.name) }
        if (settings.autoAcceptTrusted && trusted) {
            AppLog.log("RECV", "Aceito automaticamente (confiável)")
            return accept(offer, sender, senderFingerprint, policyOf(settings.duplicatePolicy), confirmed)
        }

        val deferred = CompletableDeferred<OfferDecision>()
        pendingDecisions[offer.transferId] = deferred
        _request.value = IncomingRequest(
            transferId = offer.transferId,
            sender = sender,
            senderFingerprint = senderFingerprint,
            files = offer.files,
            trusted = trusted,
            hasDuplicates = hasDuplicates,
            sufficientSpace = true,
        )
        val decision = try {
            deferred.await()
        } finally {
            pendingDecisions.remove(offer.transferId)
            _request.value = null
        }
        return decision
    }

    /** Resposta da interface: aceita com a política escolhida, ou recusa.
     *
     * Protegido contra exceção: roda no clique da UI e um erro aqui
     * (destino inacessível, por exemplo) derrubaria o app inteiro —
     * em vez disso, a oferta é recusada com o motivo.
     */
    fun respond(transferId: String, accept: Boolean, policy: DuplicatePolicy = DuplicatePolicy.RENAME) {
        val deferred = pendingDecisions[transferId] ?: return
        if (!accept) {
            AppLog.log("RECV", "Recusado pelo usuário")
            deferred.complete(OfferDecision(accept = false, reason = "Recusado pelo usuário"))
            return
        }
        AppLog.log("RECV", "Aceito pelo usuário (política: $policy)")
        val request = _request.value ?: return
        val confirmed = graph.pendingStore.get(transferId)?.confirmed ?: emptyMap()
        val offer = ControlMsg.Offer(transferId, request.files)
        val decision = runCatching {
            accept(offer, request.sender, request.senderFingerprint, policy, confirmed)
        }.getOrElse { e ->
            OfferDecision(accept = false, reason = "Erro ao preparar o destino: ${e.message}")
        }
        deferred.complete(decision)
    }

    /**
     * Monta a decisão de aceitação e registra o emissor como confiável —
     * aceitar uma transferência É o pareamento (nada é gravado sem isso).
     */
    private fun accept(
        offer: ControlMsg.Offer,
        sender: DeviceInfo,
        senderFingerprint: String,
        policy: DuplicatePolicy,
        confirmed: Map<String, Long>,
    ): OfferDecision {
        runCatching {
            graph.trustedStore.upsert(
                TrustedDevice(
                    deviceId = sender.id,
                    name = sender.name,
                    fingerprint = senderFingerprint,
                    pairedAt = System.currentTimeMillis(),
                    lastSeen = System.currentTimeMillis(),
                    favorite = false,
                )
            )
        }
        val skips = if (policy == DuplicatePolicy.SKIP) {
            offer.files.filter { graph.destination.exists(it.name) }.map { it.id }
        } else emptyList()
        val files = offer.files.filter { it.id !in skips }
        val (targets, resumes) = graph.destination.planIncoming(files, policy, confirmed)
        return OfferDecision(accept = true, skips = skips, resumes = resumes, targets = targets)
    }

    override suspend fun onFileResult(
        transferId: String,
        file: FileMeta,
        savedName: String?,
        verified: Boolean,
    ) {
        if (savedName.isNullOrBlank() || !verified) return
        val mime = mimeOf(savedName)
        savedFiles.tryEmit(
            SavedFile(
                displayName = savedName,
                mime = mime,
                uri = null, // resolvido pela UI via destino (SAF/MediaStore) quando possível
                isApk = savedName.endsWith(".apk", ignoreCase = true),
            )
        )
    }

    override suspend fun onSessionDone(
        transferId: String,
        sender: DeviceInfo,
        success: Boolean,
        message: String?,
    ) = Unit

    override suspend fun onPairComplete(sender: DeviceInfo, fingerprint: String) {
        graph.trustedStore.upsert(
            TrustedDevice(
                deviceId = sender.id,
                name = sender.name,
                fingerprint = fingerprint,
                pairedAt = System.currentTimeMillis(),
                lastSeen = System.currentTimeMillis(),
                favorite = false,
            )
        )
    }

    private fun policyOf(value: String): DuplicatePolicy =
        runCatching { DuplicatePolicy.valueOf(value) }.getOrDefault(DuplicatePolicy.RENAME)

    private fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
