package com.fileflow.core.protocol

/** Constantes do protocolo de transferência do FileFlow (v1). */
object Protocol {
    /** Versão do protocolo no fio. Mudanças incompatíveis exigem incremento. */
    const val VERSION: Int = 1

    /** Tipo de frame: mensagem de controle JSON. */
    const val TYPE_CONTROL: Int = 1

    /** Tipo de frame: bytes de conteúdo do arquivo corrente. */
    const val TYPE_CHUNK: Int = 2

    /** Tamanho do chunk de payload (1 MiB) — menos overhead por frame, sem estourar memória. */
    const val CHUNK_SIZE: Int = 1024 * 1024

    /** Limite de segurança de um frame (4 MiB). */
    const val MAX_FRAME: Int = 4 * 1024 * 1024

    /** Emissor envia ack de progresso a cada ~1 MiB confirmado. */
    const val ACK_INTERVAL: Long = 1024 * 1024

    /** Número mágico no cabeçalho de pareamento QR. */
    const val QR_PREFIX: String = "FF1:"
}

/** Erro de protocolo — fecha a sessão. */
class ProtocolException(message: String, cause: Throwable? = null) : Exception(message, cause)
