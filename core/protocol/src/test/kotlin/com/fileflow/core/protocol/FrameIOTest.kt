package com.fileflow.core.protocol

import java.io.PipedInputStream
import java.io.PipedOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameIOTest {

    @Test
    fun `round trip de mensagens de controle`() = runBlocking {
        val in1 = PipedInputStream()
        val out1 = PipedOutputStream(in1)
        val in2 = PipedInputStream()
        val out2 = PipedOutputStream(in2)

        val a = FrameIO(in2, out1)
        val b = FrameIO(in1, out2)

        val messages = listOf(
            ControlMsg.Hello(1, com.fileflow.core.model.DeviceInfo("d1", "TV Sala", "tv", 1), token = "tok"),
            ControlMsg.HelloAck(true, null, com.fileflow.core.model.DeviceInfo("d2", "Celular", "phone", 1)),
            ControlMsg.Offer("t1", listOf(com.fileflow.core.model.FileMeta("f1", "video.mp4", size = 123L))),
            ControlMsg.OfferAck(true, null, resumes = mapOf("f1" to 456L), skips = listOf("f2")),
            ControlMsg.Begin("f1", 0),
            ControlMsg.End("f1", "ab".repeat(32)),
            ControlMsg.Verify("f1", true, "video.mp4"),
            ControlMsg.Cancel("t1", "usuario"),
        )
        for (m in messages) a.writeControl(m)

        withTimeout(5000) {
            for (m in messages) assertEquals(m, b.readControl())
        }
    }

    @Test
    fun `chunks binarios preservam bytes`() = runBlocking {
        val in1 = PipedInputStream()
        val out1 = PipedOutputStream(in1)
        val in2 = PipedInputStream()
        val out2 = PipedOutputStream(in2)
        val a = FrameIO(in2, out1)
        val b = FrameIO(in1, out2)

        val payload = ByteArray(Protocol.CHUNK_SIZE) { (it % 251).toByte() }

        // A escrita de 1 MiB bloqueia no pipe até alguém ler — escrever em outra thread.
        val writer = Thread {
            a.writeChunk(payload, payload.size)
        }
        writer.start()

        withTimeout(5000) {
            val frame = b.readFrame()
            assertEquals(Protocol.TYPE_CHUNK, frame.type)
            assertTrue(payload.contentEquals(frame.payload))
        }
        writer.join(3000)
    }

    @Test
    fun `sha256 reconhecido`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Hashing.sha256Hex("".byteInputStream()),
        )
    }
}
