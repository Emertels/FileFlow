package com.fileflow.core.storage

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.fileflow.core.model.DuplicatePolicy
import com.fileflow.core.model.FileMeta
import com.fileflow.core.protocol.Hashing
import com.fileflow.core.transport.TargetStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile

/**
 * Gerencia onde os arquivos recebidos são gravados e a política de duplicatas.
 *
 * Backends, em ordem de preferência:
 * 1. Pasta escolhida pelo usuário (SAF tree URI) — retomada só quando o
 *    parcial em disco está exatamente no ponto confirmado (SAF não trunca).
 * 2. Downloads públicos via MediaStore (Android 10+) — sempre recomeça do zero.
 * 3. Pasta própria do app (antes do Android 10) — retomada completa via truncate.
 */
class DestinationManager(private val context: Context) {

    private var treeUri: Uri? = null

    fun setDestination(uri: Uri?) {
        treeUri = uri
    }

    fun hasUserDestination(): Boolean = treeUri != null

    /** Pasta humana de exibição no histórico. */
    fun describeDestination(): String {
        treeUri?.let { uri ->
            return DocumentFile.fromTreeUri(context, uri)?.name ?: uri.lastPathSegment ?: "SAF"
        }
        return if (Build.VERSION.SDK_INT >= 29) "Downloads" else "Pasta do app"
    }

    /** Bytes livres no destino; nulo quando o provedor não informa. */
    fun availableBytes(): Long? {
        treeUri?.let { uri ->
            val tree = DocumentFile.fromTreeUri(context, uri) ?: return null
            return runCatching {
                context.contentResolver.query(
                    tree.uri, arrayOf("available_bytes"), null, null, null,
                )?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L }
            }.getOrNull()?.takeIf { it >= 0 }
        }
        return runCatching {
            StatFs(appFallbackDir().absolutePath).availableBytes
        }.getOrNull()
    }

    fun appFallbackDir(): File {
        // Android 9 e anteriores: pasta Downloads PÚBLICA (visível ao usuário),
        // com a permissão de escrita concedida na abertura do app.
        if (Build.VERSION.SDK_INT < 29) {
            val pub = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            if (pub != null) {
                if (!pub.exists()) pub.mkdirs()
                return pub
            }
        }
        val dir = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "recebidos",
        )
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    /** Verifica existência de arquivo com o mesmo nome no destino. */
    fun exists(name: String): Boolean {
        treeUri?.let { uri ->
            val tree = DocumentFile.fromTreeUri(context, uri) ?: return false
            return tree.findFile(name) != null
        }
        if (Build.VERSION.SDK_INT >= 29) return queryMediaStore(name) != null
        return File(appFallbackDir(), name).exists()
    }

    /**
     * Cria os destinos de uma oferta de entrada, resolvendo duplicatas e
     * offsets de retomada por arquivo. Chamado pelo delegate quando o usuário
     * (ou a política) aceita a transferência.
     */
    fun planIncoming(
        files: List<FileMeta>,
        policy: DuplicatePolicy,
        confirmedByFile: Map<String, Long>,
    ): Pair<Map<String, TargetStream>, Map<String, Long>> {
        val tree = treeUri?.let { DocumentFile.fromTreeUri(context, it) }
        val targets = HashMap<String, TargetStream>()
        val resumes = HashMap<String, Long>()
        for (file in files) {
            val confirmed = (confirmedByFile[file.id] ?: 0L).coerceIn(0L, file.size)
            val target: TargetStream? = runCatching {
                when {
                    tree != null -> SafTarget(context, tree, file, policy, confirmed)
                    Build.VERSION.SDK_INT >= 29 -> MediaStoreTarget(context, file, policy)
                    else -> FileTarget(appFallbackDir(), file, policy, confirmed)
                }
            }.getOrNull()
            if (target != null) {
                targets[file.id] = target
                resumes[file.id] = target.effectiveResume
            }
        }
        return targets to resumes
    }

    private fun queryMediaStore(name: String): Uri? {
        if (Build.VERSION.SDK_INT < 29) return null
        val uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(name),
            null,
        )?.use { c ->
            if (c.moveToFirst()) {
                return ContentUris.withAppendedId(uri, c.getLong(0))
            }
        }
        return null
    }

    // ------------------------------------------------------------- backends

    /** Pasta do app (java.io) — retomada completa via truncate. */
    private class FileTarget(
        dir: File,
        meta: FileMeta,
        policy: DuplicatePolicy,
        confirmedBytes: Long,
    ) : TargetStream {
        private val final = File(dir, uniqueName(dir, meta.name, policy))
        private val part = File(dir, final.name + ".part")
        override val effectiveResume: Long
        override val output: OutputStream

        init {
            if (confirmedBytes > 0 && part.exists() && part.length() >= confirmedBytes) {
                RandomAccessFile(part, "rw").use { it.setLength(confirmedBytes) }
                output = FileOutputStream(part, true)
                effectiveResume = confirmedBytes
            } else {
                output = FileOutputStream(part, false)
                effectiveResume = 0L
            }
        }

        override val finalName: String = final.name

        override fun bytesWritten(): Long = part.length()
        override fun fullHash(): String? = runCatching { Hashing.sha256(part) }.getOrNull()

        override fun commit() {
            output.close()
            if (final.exists()) final.delete()
            if (!part.renameTo(final)) {
                FileOutputStream(final).use { out ->
                    part.inputStream().use { it.copyTo(out) }
                }
                part.delete()
            }
        }

        override fun discard() {
            runCatching { output.close() }
            part.delete()
        }

        override fun close() {
            runCatching { output.close() }
        }

        private fun uniqueName(dir: File, name: String, policy: DuplicatePolicy): String {
            if (policy == DuplicatePolicy.OVERWRITE || !File(dir, name).exists()) return name
            val base = name.substringBeforeLast('.', name)
            val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
            var i = 2
            while (File(dir, "$base ($i)$ext").exists()) i++
            return "$base ($i)$ext"
        }
    }

    /** Pasta SAF escolhida pelo usuário — documento provisório + renomeação. */
    private class SafTarget(
        private val context: Context,
        private val tree: DocumentFile,
        meta: FileMeta,
        policy: DuplicatePolicy,
        confirmedBytes: Long,
    ) : TargetStream {
        private val part: DocumentFile
        private val mime = guessMime(meta.name)
        private val finalDocName: String
        override val effectiveResume: Long
        override val output: OutputStream
        override val finalName: String

        init {
            var candidate = tree.findFile(meta.name + ".part")
            val partialLen = candidate?.length() ?: 0L
            val canResume = confirmedBytes > 0 &&
                partialLen == confirmedBytes &&
                candidate != null

            if (canResume) {
                part = candidate!!
                effectiveResume = confirmedBytes
            } else {
                // Recomeça: remove parcial velho e cria um novo (.part).
                candidate?.delete()
                part = tree.createFile("application/octet-stream", meta.name + ".part")!!
                effectiveResume = 0L
            }

            finalDocName = resolveFinalName(tree, meta.name, policy)
            finalName = finalDocName
            output = context.contentResolver.openOutputStream(
                part.uri,
                if (effectiveResume > 0) "wa" else "w",
            ) ?: throw java.io.IOException("Não foi possível abrir o destino")
        }

        override fun bytesWritten(): Long = runCatching { part.length() }.getOrDefault(0L)

        override fun fullHash(): String? = runCatching {
            context.contentResolver.openInputStream(part.uri)?.use { Hashing.sha256Hex(it) }
        }.getOrNull()

        override fun commit() {
            output.close()
            val renamed = runCatching {
                DocumentsContract.renameDocument(
                    context.contentResolver, part.uri, finalDocName,
                )
            }.getOrNull()
            if (renamed == null) {
                // Fallback: copia o conteúdo para um documento com o nome final.
                val doc = tree.createFile(mime, finalDocName)
                doc?.let {
                    context.contentResolver.openOutputStream(it.uri)?.use { out ->
                        context.contentResolver.openInputStream(part.uri)?.copyTo(out)
                    }
                }
                part.delete()
            }
        }

        override fun discard() {
            runCatching { output.close() }
            part.delete()
        }

        override fun close() {
            runCatching { output.close() }
        }

        private fun resolveFinalName(
            tree: DocumentFile,
            name: String,
            policy: DuplicatePolicy,
        ): String {
            if (policy == DuplicatePolicy.OVERWRITE) {
                tree.findFile(name)?.delete()
                return name
            }
            if (tree.findFile(name) == null) return name
            val base = name.substringBeforeLast('.', name)
            val ext = if (name.contains('.')) "." + name.substringAfterLast('.') else ""
            var i = 2
            while (tree.findFile("$base ($i)$ext") != null) i++
            return "$base ($i)$ext"
        }

        private fun guessMime(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    /** Coleção Downloads via MediaStore (Android 10+) — sempre do zero. */
    private class MediaStoreTarget(
        private val context: Context,
        meta: FileMeta,
        policy: DuplicatePolicy,
    ) : TargetStream {
        private val uri: Uri
        override val effectiveResume: Long = 0L
        override val finalName: String
        override val output: OutputStream

        init {
            val resolver = context.contentResolver
            var name = meta.name
            if (policy != DuplicatePolicy.OVERWRITE && resolver.nameExists(name)) {
                val base = meta.name.substringBeforeLast('.', meta.name)
                val ext = if (meta.name.contains('.')) "." + meta.name.substringAfterLast('.') else ""
                var i = 2
                while (resolver.nameExists("$base ($i)$ext")) i++
                name = "$base ($i)$ext"
            }
            finalName = name
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, guessMime(name))
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
            output = resolver.openOutputStream(uri, "w")!!
        }

        override fun bytesWritten(): Long = 0L

        override fun fullHash(): String? = runCatching {
            context.contentResolver.openInputStream(uri)?.use { Hashing.sha256Hex(it) }
        }.getOrNull()

        override fun commit() {
            output.close()
            context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
        }

        override fun discard() {
            runCatching { output.close() }
            context.contentResolver.delete(uri, null, null)
        }

        override fun close() {
            runCatching { output.close() }
        }

        private fun android.content.ContentResolver.nameExists(name: String): Boolean {
            query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.IS_PENDING} = 0",
                arrayOf(name),
                null,
            )?.use { return it.count > 0 }
            return false
        }

        private fun guessMime(name: String): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }
}

/** Fonte de envio baseada em content URIs (SAF/Compartilhar/MediaStore). */
class UriSendSource(
    private val context: Context,
    private val files: Map<String, Uri>,
) : com.fileflow.core.transport.SendSource {

    override fun open(fileId: String, offset: Long): InputStream? {
        val uri = files[fileId] ?: return null
        val input = context.contentResolver.openInputStream(uri) ?: return null
        var toSkip = offset
        while (toSkip > 0) {
            val skipped = input.skip(toSkip)
            if (skipped <= 0) break
            toSkip -= skipped
        }
        return input
    }

    override fun hashAll(fileId: String): String? {
        val uri = files[fileId] ?: return null
        return context.contentResolver.openInputStream(uri)?.use { Hashing.sha256Hex(it) }
    }
}

/** Intents utilitários para ações sobre arquivos recebidos. */
object FileActions {

    fun open(context: Context, uri: Uri, mime: String): Boolean =
        start(
            context,
            android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime.ifBlank { "application/octet-stream" })
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )

    fun share(context: Context, uri: Uri, mime: String): Boolean =
        start(
            context,
            android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = mime.ifBlank { "application/octet-stream" }
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )

    /**
     * Envia o APK ao instalador do sistema. Nada é instalado sem confirmação
     * explícita do usuário nas telas do Android.
     */
    fun installApk(context: Context, uri: Uri): Boolean = start(
        context,
        android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        },
    )

    private fun start(context: Context, intent: android.content.Intent): Boolean =
        runCatching {
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
}
