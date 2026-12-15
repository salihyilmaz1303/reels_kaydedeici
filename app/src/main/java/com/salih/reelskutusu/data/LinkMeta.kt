package com.salih.reelskutusu.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Linkten başlık ve kapak resmi bulur. Kapak resmi küçültülüp base64 JPEG olarak saklanır. */
object LinkMeta {
    data class Meta(val url: String, val title: String, val thumb: String?)

    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"
    private const val CRAWLER_UA = "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)"

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(rawUrl: String): Meta = withContext(Dispatchers.IO) {
        val url = runCatching { resolveShort(rawUrl) }.getOrDefault(rawUrl)
        val (title, imageUrl) = runCatching {
            when (Platform.detect(url)) {
                Platform.YOUTUBE -> youtube(url)
                Platform.TIKTOK -> tiktok(url) ?: openGraph(url, BROWSER_UA)
                Platform.INSTAGRAM -> openGraph(url, CRAWLER_UA).let {
                    if (it.second == null) openGraph(url, BROWSER_UA) else it
                }
                Platform.OTHER -> openGraph(url, BROWSER_UA)
            }
        }.getOrDefault("" to null)
        val thumb = imageUrl?.let { runCatching { downloadThumb(it) }.getOrNull() }
        Meta(url, title.take(300), thumb)
    }

    /** vm.tiktok.com, youtu.be gibi kısa linkleri açar. */
    private fun resolveShort(url: String): String {
        val host = url.toHttpUrlOrNull()?.host ?: return url
        if (!(host.startsWith("vm.") || host.startsWith("vt.") || host == "youtu.be" || host == "instagr.am")) return url
        val req = Request.Builder().url(url).header("User-Agent", BROWSER_UA).build()
        client.newCall(req).execute().use { return it.request.url.toString() }
    }

    private fun get(url: String, ua: String): String? {
        val req = Request.Builder().url(url)
            .header("User-Agent", ua)
            .header("Accept-Language", "tr-TR,tr;q=0.9,en;q=0.8")
            .build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            return r.body?.string()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private val ytId = Regex("""(?:shorts/|v=|youtu\.be/|embed/|live/)([A-Za-z0-9_-]{11})""")

    private fun youtube(url: String): Pair<String, String?> {
        val id = ytId.find(url)?.groupValues?.get(1)
        val title = runCatching {
            get("https://www.youtube.com/oembed?format=json&url=" + enc(url), BROWSER_UA)
                ?.let { JSONObject(it).optString("title") }
        }.getOrNull() ?: ""
        return title to id?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
    }

    private fun tiktok(url: String): Pair<String, String?>? {
        val body = get("https://www.tiktok.com/oembed?url=" + enc(url), BROWSER_UA) ?: return null
        val j = JSONObject(body)
        val thumb = j.optString("thumbnail_url").ifBlank { null } ?: return null
        val author = j.optString("author_name")
        val title = j.optString("title").ifBlank { author }
        return title to thumb
    }

    private fun metaContent(html: String, key: String): String? {
        val k = Regex.escape(key)
        val patterns = listOf(
            Regex("""<meta[^>]+(?:property|name)=["']$k["'][^>]*content=["']([^"']*)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']*)["'][^>]*(?:property|name)=["']$k["']""", RegexOption.IGNORE_CASE),
        )
        for (p in patterns) p.find(html)?.groupValues?.get(1)?.let { return unescape(it) }
        return null
    }

    private fun unescape(s: String) = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#039;", "'").replace("&#39;", "'")
        .replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("&#x([0-9a-fA-F]+);")) { m -> m.groupValues[1].toInt(16).toChar().toString() }
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toInt().toChar().toString() }

    private fun openGraph(url: String, ua: String): Pair<String, String?> {
        val html = get(url, ua) ?: return "" to null
        val title = metaContent(html, "og:title") ?: metaContent(html, "og:description")
            ?: Regex("<title>([^<]*)</title>", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)?.let(::unescape)
            ?: ""
        val image = metaContent(html, "og:image") ?: metaContent(html, "twitter:image")
        return title.trim() to image
    }

    private fun downloadThumb(imageUrl: String): String? {
        val req = Request.Builder().url(imageUrl).header("User-Agent", BROWSER_UA).build()
        val bytes = client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null } ?: return null
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val maxW = 360f
        val maxH = 640f
        val scale = minOf(1f, maxW / src.width, maxH / src.height)
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt(), (src.height * scale).toInt(), true) else src
        var quality = 72
        var out: ByteArray
        do {
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos)
            out = bos.toByteArray()
            quality -= 12
        } while (out.size > 90_000 && quality > 20)
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }
}
