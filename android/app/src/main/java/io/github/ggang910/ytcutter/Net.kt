package io.github.ggang910.ytcutter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Http {
    const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun open(url: String, ua: String = BROWSER_UA, accept: String? = null): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 20_000
        c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", ua)
        c.setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9,en;q=0.8")
        if (accept != null) c.setRequestProperty("Accept", accept)
        return c
    }

    fun bytes(url: String, ua: String = BROWSER_UA, accept: String? = null): ByteArray {
        val c = open(url, ua, accept)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    fun text(url: String, ua: String = BROWSER_UA, accept: String? = null): String =
        String(bytes(url, ua, accept), Charsets.UTF_8)
}

/** 링크 미리보기 (썸네일·제목·채널·길이) */
object YouTube {
    private val idRegex = Regex("""(?:v=|youtu\.be/|shorts/|embed/|live/)([A-Za-z0-9_-]{11})""")
    private val urlRegex = Regex("""https?://\S+""")
    private val lengthRegex = Regex(""""lengthSeconds":"(\d+)"""")

    fun extractId(url: String): String? = idRegex.find(url)?.groupValues?.get(1)

    /** 공유로 받은 글에서 링크만 꺼냄 ("제목 https://youtu.be/..." 같은 경우) */
    fun findUrl(text: String): String? = urlRegex.find(text)?.value

    suspend fun thumbnail(id: String): Bitmap? = withContext(Dispatchers.IO) {
        for (name in listOf("maxresdefault", "hqdefault")) {
            try {
                val b = Http.bytes("https://i.ytimg.com/vi/$id/$name.jpg")
                val bmp = BitmapFactory.decodeByteArray(b, 0, b.size)
                if (bmp != null) return@withContext bmp
            } catch (e: IOException) {
            }
        }
        null
    }

    suspend fun info(url: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        try {
            val json = Http.text("https://www.youtube.com/oembed?format=json&url=" + URLEncoder.encode(url, "UTF-8"))
            val j = JSONObject(json)
            j.optString("title") to j.optString("author_name")
        } catch (e: Exception) {
            null
        }
    }

    /** 영상 길이(초). 유튜브 페이지에서 먼저 찾아보고, 안 되면 yt-dlp로 물어봄 */
    suspend fun duration(url: String, id: String?): Double {
        if (id != null) {
            val fromPage = withContext(Dispatchers.IO) {
                try {
                    lengthRegex.find(Http.text("https://www.youtube.com/watch?v=$id&hl=ko"))
                        ?.groupValues?.get(1)?.toDoubleOrNull()
                } catch (e: Exception) {
                    null
                }
            }
            if (fromPage != null && fromPage > 0) return fromPage
        }
        return Engine.probeDuration(url)
    }
}
