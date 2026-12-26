package com.fileflow.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.fileflow.app.R
import com.fileflow.core.model.FileMeta

/** Categorias de arquivo para organização visual e filtragem em Mobile e TV. */
enum class FileCategory {
    APPS,
    VIDEOS,
    IMAGES,
    AUDIO,
    DOCUMENTS,
    OTHER;

    fun icon(): ImageVector = when (this) {
        APPS -> Icons.Filled.Android
        VIDEOS -> Icons.Filled.Movie
        IMAGES -> Icons.Filled.Image
        AUDIO -> Icons.Filled.MusicNote
        DOCUMENTS -> Icons.Filled.Description
        OTHER -> Icons.Filled.InsertDriveFile
    }

    @Composable
    fun label(): String = when (this) {
        APPS -> stringResource(R.string.cat_apps)
        VIDEOS -> stringResource(R.string.cat_videos)
        IMAGES -> stringResource(R.string.cat_images)
        AUDIO -> stringResource(R.string.cat_audio)
        DOCUMENTS -> stringResource(R.string.cat_documents)
        OTHER -> stringResource(R.string.cat_other)
    }

    companion object {
        fun fromFileName(name: String): FileCategory {
            val ext = name.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "apk", "xapk", "apkm", "apks" -> APPS
                "mp4", "mkv", "avi", "mov", "webm", "3gp", "flv", "ts", "m4v" -> VIDEOS
                "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "svg" -> IMAGES
                "mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma" -> AUDIO
                "pdf", "doc", "docx", "txt", "xls", "xlsx", "ppt", "pptx", "csv", "zip", "rar", "7z", "tar", "gz" -> DOCUMENTS
                else -> OTHER
            }
        }

        fun fromFiles(files: List<FileMeta>): Set<FileCategory> =
            files.map { fromFileName(it.name) }.toSet()
    }
}
