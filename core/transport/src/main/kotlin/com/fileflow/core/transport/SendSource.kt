package com.fileflow.core.transport

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import java.io.InputStream

/**
 * Fonte dos arquivos que serão enviados, implementada pelo app
 * (arquivo local, documento SAF ou MediaStore).
 */
interface SendSource {
    /** Fluxo de leitura do arquivo posicionado em [offset]; nulo se indisponível. */
    fun open(fileId: String, offset: Long): InputStream?

    /** SHA-256 do arquivo completo (passada extra, usada só em retomadas). */
    fun hashAll(fileId: String): String?
}

/** Eventos observados pelo app durante um envio. */
interface OutgoingListener {
    fun onState(transferId: String, state: com.fileflow.core.model.TransferState, message: String?)
    fun onProgress(transferId: String, fileId: String, done: Long, speed: Long, eta: Long)
    fun onFileDone(transferId: String, fileId: String, ok: Boolean)
    fun onPairComplete(peer: DeviceInfo, fingerprint: String)
}
