package io.github.ggang910.ytcutter

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.File

/** 자르기 화면에 열린 파일 */
data class CutSource(
    val uri: Uri,
    val name: String,
    val local: File?,
    val hasVideo: Boolean,
    val durationMs: Long,
)

/** 영상 정보·타임라인 미리보기 그림 */
object Media {
    private fun retriever(uri: Uri, local: File?): MediaMetadataRetriever {
        val r = MediaMetadataRetriever()
        if (local != null && local.isFile) r.setDataSource(local.absolutePath)
        else r.setDataSource(App.ctx, uri)
        return r
    }

    fun probe(uri: Uri, name: String?, local: File?): CutSource? {
        var r: MediaMetadataRetriever? = null
        return try {
            r = retriever(uri, local)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val hasVideo = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
            val n = name ?: Storage.displayName(uri) ?: uri.lastPathSegment ?: "video.mp4"
            CutSource(uri, n, local, hasVideo, dur)
        } catch (e: Exception) {
            Log.w(Engine.TAG, "probe failed: $uri", e)
            null
        } finally {
            try { r?.release() } catch (e: Exception) { }
        }
    }

    /** 타임라인 뒤에 깔 장면 그림들 */
    fun frames(src: CutSource, count: Int, height: Int): List<Bitmap> {
        if (!src.hasVideo || src.durationMs <= 0) return emptyList()
        var r: MediaMetadataRetriever? = null
        return try {
            val ret = retriever(src.uri, src.local)
            r = ret
            var w = ret.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 16
            var h = ret.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 9
            val rot = ret.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rot == 90 || rot == 270) w = h.also { h = w }
            if (w <= 0 || h <= 0) { w = 16; h = 9 }
            val outH = height
            val outW = (height * w / h.toFloat()).toInt().coerceAtLeast(1)
            val list = ArrayList<Bitmap>(count)
            for (i in 0 until count) {
                val us = (src.durationMs * 1000.0 * (i + 0.5) / count).toLong()
                val bmp = if (Build.VERSION.SDK_INT >= 27) {
                    ret.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, outW, outH)
                } else {
                    ret.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?.let { Bitmap.createScaledBitmap(it, outW, outH, true) }
                }
                if (bmp != null) list += bmp
            }
            list
        } catch (e: Exception) {
            Log.w(Engine.TAG, "frames failed", e)
            emptyList()
        } finally {
            try { r?.release() } catch (e: Exception) { }
        }
    }
}
