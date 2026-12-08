package io.github.ggang910.ytcutter

import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

/** 저장된 파일 */
data class Saved(val uri: Uri, val name: String, val mime: String, val local: File? = null)

/** 저장 폴더 (기본: 다운로드/YT Cutter, 설정에서 다른 폴더로 바꿀 수 있음) */
object Storage {
    const val FOLDER = "YT Cutter"
    private const val BUF = 1 shl 16

    private val authority get() = App.ctx.packageName + ".files"

    fun folderLabel(): String = Prefs.saveTree?.let { treeLabel(Uri.parse(it)) } ?: "다운로드/$FOLDER"

    private fun treeLabel(tree: Uri): String {
        val id = try {
            DocumentsContract.getTreeDocumentId(tree)
        } catch (e: Exception) {
            return tree.lastPathSegment ?: tree.toString()
        }
        if (id.startsWith("raw:")) return id.removePrefix("raw:")
        if (!id.contains(':')) return id
        val volume = id.substringBefore(':')
        val path = id.substringAfter(':')
        val volumeName = if (volume == "primary") "내장 저장공간" else "SD카드"
        return if (path.isEmpty()) volumeName else "$volumeName/$path"
    }

    fun mimeOf(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4" -> "video/mp4"
            "m4a" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "opus", "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            "flac" -> "audio/flac"
            "aac" -> "audio/aac"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun sanitize(name: String): String =
        name.replace(Regex("[\\u0000-\\u001f/\\\\]"), "_").trim().ifEmpty { "video" }

    /** 임시 파일을 저장 폴더로 복사 */
    fun save(src: File, displayName: String): Saved {
        val name = sanitize(displayName)
        val mime = mimeOf(name)
        val cr = App.ctx.contentResolver

        val tree = Prefs.saveTree
        if (tree != null) {
            try {
                val t = Uri.parse(tree)
                val dir = DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
                val doc = DocumentsContract.createDocument(cr, dir, mime, name)
                    ?: throw IOException("저장 폴더에 파일을 만들지 못했어요.")
                val out = cr.openOutputStream(doc) ?: throw IOException("저장 폴더에 쓸 수 없어요.")
                out.use { o -> src.inputStream().use { it.copyTo(o, BUF) } }
                return Saved(doc, displayName(doc) ?: name, mime)
            } catch (e: SecurityException) {
                throw IOException("저장 폴더에 접근할 수 없어요. 설정에서 폴더를 다시 골라 주세요.")
            } catch (e: FileNotFoundException) {
                throw IOException("저장 폴더를 찾을 수 없어요. 설정에서 폴더를 다시 골라 주세요.")
            }
        }

        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("다운로드 폴더에 저장할 수 없어요.")
            try {
                val out = cr.openOutputStream(uri) ?: throw IOException("다운로드 폴더에 쓸 수 없어요.")
                out.use { o -> src.inputStream().use { it.copyTo(o, BUF) } }
                cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                try { cr.delete(uri, null, null) } catch (e2: Exception) { }
                throw e
            }
            return Saved(uri, displayName(uri) ?: name, mime)
        }

        // 안드로이드 9 이하
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
        dir.mkdirs()
        val file = unique(dir, name)
        try {
            src.copyTo(file)
        } catch (e: Exception) {
            throw IOException("다운로드 폴더에 저장할 수 없어요. 저장 공간 권한을 확인해 주세요.")
        }
        MediaScannerConnection.scanFile(App.ctx, arrayOf(file.absolutePath), arrayOf(mime), null)
        return Saved(FileProvider.getUriForFile(App.ctx, authority, file), file.name, mime)
    }

    private fun unique(dir: File, name: String): File {
        var f = File(dir, name)
        val base = name.substringBeforeLast('.')
        val ext = name.substringAfterLast('.', "")
        var i = 2
        while (f.exists()) {
            f = File(dir, if (ext.isEmpty()) "$base $i" else "$base $i.$ext")
            i++
        }
        return f
    }

    fun displayName(uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return query(uri, OpenableColumns.DISPLAY_NAME)
    }

    private fun size(uri: Uri): Long {
        if (uri.scheme == "file") return File(uri.path ?: return -1).length()
        return query(uri, OpenableColumns.SIZE)?.toLongOrNull() ?: -1
    }

    private fun query(uri: Uri, column: String): String? = try {
        App.ctx.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    /** 고른 파일(content://)을 임시 파일로 복사 (ffmpeg는 실제 파일 경로가 필요함) */
    fun copyFromUri(uri: Uri, dest: File, canceled: () -> Boolean, onProgress: (Float) -> Unit) {
        val total = size(uri)
        val input = App.ctx.contentResolver.openInputStream(uri) ?: throw IOException("파일을 열 수 없어요.")
        input.use { inp ->
            dest.outputStream().use { out ->
                val buf = ByteArray(BUF)
                var done = 0L
                var reported = 0L
                while (true) {
                    if (canceled()) throw IOException("취소")
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (total > 0 && done - reported > 2_000_000) {
                        reported = done
                        onProgress(done.toFloat() / total)
                    }
                }
            }
        }
    }

    fun open(ctx: Context, s: Saved) {
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(s.uri, s.mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            ctx.startActivity(i)
        } catch (e: ActivityNotFoundException) {
            toast(ctx, "이 파일을 열 수 있는 앱이 없어요.")
        }
    }

    fun share(ctx: Context, s: Saved) {
        val send = Intent(Intent.ACTION_SEND)
            .setType(s.mime)
            .putExtra(Intent.EXTRA_STREAM, s.uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            ctx.startActivity(Intent.createChooser(send, "공유").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            toast(ctx, "공유할 수 없어요.")
        }
    }

    /** 저장 폴더 열기 (파일 앱이 폴더 열기를 지원하지 않으면 다운로드 목록으로) */
    fun openFolder(ctx: Context) {
        val tree = Prefs.saveTree
        val folderUri: Uri? = try {
            if (tree != null) {
                val t = Uri.parse(tree)
                DocumentsContract.buildDocumentUriUsingTree(t, DocumentsContract.getTreeDocumentId(t))
            } else {
                DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:" + Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER,
                )
            }
        } catch (e: Exception) {
            null
        }
        if (folderUri != null) {
            try {
                ctx.startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(folderUri, DocumentsContract.Document.MIME_TYPE_DIR)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return
            } catch (e: Exception) {
            }
        }
        try {
            ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            toast(ctx, "파일 앱에서 ${folderLabel()} 폴더를 열어 주세요.")
        }
    }

    /** 지난번 실행에서 남은 임시 파일 정리 */
    fun cleanTemp() {
        for (name in listOf("dl", "cut", "update")) File(App.ctx.cacheDir, name).deleteRecursively()
    }

    fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
}
