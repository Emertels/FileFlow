package com.fileflow.core.protocol

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import kotlinx.serialization.json.Json

/**
 * Leitura/escrita de frames na conexão.
 *
 * Formato do frame: `[u8 tipo][u32 tamanho BE][payload]`.
 * Frames de controle carregam JSON UTF-8; frames de chunk carregam bytes crus.
 * O receptor responde a cada bloco confirmado, o que também funciona como
 * controle de fluxo da aplicação.
 */
class FrameIO(input: InputStream, output: OutputStream) {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    private val input = DataInputStream(BufferedInputStream(input, 64 * 1024))
    private val output = DataOutputStream(BufferedOutputStream(output, 64 * 1024))

    /** Lê o próximo frame; retorna tipo e payload. Bloqueia até chegar. */
    fun readFrame(): Frame {
        val type = input.readUnsignedByte()
        val length = input.readInt()
        if (length < 0 || length > Protocol.MAX_FRAME) {
            throw ProtocolException("Frame inválido: tamanho $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)
        return Frame(type, payload)
    }

    fun readControl(): ControlMsg {
        val frame = readFrame()
        if (frame.type != Protocol.TYPE_CONTROL) {
            throw ProtocolException("Frame inesperado tipo ${frame.type}, esperado controle")
        }
        return decodeControl(frame)
    }

    /** Decodifica um frame de controle já lido (via [readFrame]). */
    fun decodeControl(frame: Frame): ControlMsg {
        val text = frame.payload.toString(Charsets.UTF_8)
        return try {
            json.decodeFromString(ControlMsg.serializer(), text)
        } catch (e: Exception) {
            throw ProtocolException("Mensagem de controle inválida", e)
        }
    }

    fun writeControl(msg: ControlMsg) {
        val text = json.encodeToString(ControlMsg.serializer(), msg)
        writeFrame(Protocol.TYPE_CONTROL, text.toByteArray(Charsets.UTF_8))
    }

    fun writeChunk(payload: ByteArray, length: Int) {
        writeFrame(Protocol.TYPE_CHUNK, payload, length)
    }

    private fun writeFrame(type: Int, payload: ByteArray, length: Int = payload.size) {
        output.writeByte(type)
        output.writeInt(length)
        output.write(payload, 0, length)
        output.flush()
    }

    fun close() {
        input.close()
        output.close()
    }

    data class Frame(val type: Int, val payload: ByteArray)
}
