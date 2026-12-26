package com.fileflow.core.protocol

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Mensagens de controle trocadas como frames JSON.
 * O [OfferAck.resumes] informa, por arquivo, quantos bytes o receptor já
 * confirmou em tentativa anterior — a base para retomada.
 */
@Serializable
sealed class ControlMsg {

    @Serializable
    @SerialName("hello")
    data class Hello(
        val protocolVersion: Int,
        val device: DeviceInfo,
        /** Token de pareamento emitido pelo receptor (QR). */
        val token: String? = null,
        /** Código numérico de 6 dígitos para pareamento manual. */
        val pairCode: String? = null,
    ) : ControlMsg()

    @Serializable
    @SerialName("helloAck")
    data class HelloAck(
        val ok: Boolean,
        val reason: String? = null,
        val device: DeviceInfo? = null,
    ) : ControlMsg()

    @Serializable
    @SerialName("offer")
    data class Offer(
        val transferId: String,
        val files: List<FileMeta>,
    ) : ControlMsg()

    @Serializable
    @SerialName("offerAck")
    data class OfferAck(
        val accept: Boolean,
        val reason: String? = null,
        /** fileId -> bytes já recebidos e confirmados (retomada). */
        val resumes: Map<String, Long> = emptyMap(),
        /** Arquivos que o receptor optou por não receber. */
        val skips: List<String> = emptyList(),
    ) : ControlMsg()

    @Serializable
    @SerialName("begin")
    data class Begin(
        val fileId: String,
        val offset: Long,
    ) : ControlMsg()

    @Serializable
    @SerialName("end")
    data class End(
        val fileId: String,
        /** SHA-256 do arquivo completo calculado pelo emissor. */
        val sha256: String,
    ) : ControlMsg()

    @Serializable
    @SerialName("verify")
    data class Verify(
        val fileId: String,
        val ok: Boolean,
        /** Nome final salvo (após política de duplicados). */
        val savedName: String? = null,
    ) : ControlMsg()

    @Serializable
    @SerialName("progress")
    data class Progress(
        val fileId: String,
        val confirmed: Long,
    ) : ControlMsg()

    @Serializable
    @SerialName("pause")
    data class Pause(val transferId: String) : ControlMsg()

    @Serializable
    @SerialName("resume")
    data class Resume(val transferId: String) : ControlMsg()

    @Serializable
    @SerialName("cancel")
    data class Cancel(
        val transferId: String,
        val reason: String? = null,
    ) : ControlMsg()
}
