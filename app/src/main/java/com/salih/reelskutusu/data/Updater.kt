package com.salih.reelskutusu.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.salih.reelskutusu.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/** GitHub'daki son sürümü kontrol eder, APK'yı indirip kurulum ekranını açar. */
object Updater {
    private const val LATEST = "https://api.github.com/repos/salihyilmaz1303/reels_kaydedeici/releases/latest"

    data class Update(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String)

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Daha yeni bir sürüm varsa döner; yoksa veya ulaşılamazsa null. */
    suspend fun check(): Update? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val j = JSONObject(r.body?.string() ?: return@use null)
                val tag = j.optString("tag_name") // v1.0.N
                val code = tag.substringAfterLast('.').toIntOrNull() ?: return@use null
                if (code <= BuildConfig.VERSION_CODE) return@use null
                val assets = j.optJSONArray("assets") ?: return@use null
                val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                    .firstOrNull { it.optString("name").endsWith(".apk") } ?: return@use null
                Update(code, tag.removePrefix("v"), apk.getString("browser_download_url"), j.optString("body"))
            }
        }.getOrNull()
    }

    /** İndirir; ilerlemeyi 0..1 olarak bildirir. */
    suspend fun download(ctx: Context, u: Update, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "ReelsKutusu-${u.versionName}.apk")
        val req = Request.Builder().url(u.apkUrl).build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("İndirme başarısız (${r.code})")
            val body = r.body ?: error("Boş yanıt")
            val total = body.contentLength().toFloat()
            body.byteStream().use { input ->
                out.outputStream().use { os ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        read += n
                        if (total > 0) progress(read / total)
                    }
                }
            }
        }
        out
    }

    /** Bilinmeyen kaynaklardan kurulum izni var mı? */
    fun canInstall(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || ctx.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(ctx: Context) {
        ctx.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", apk)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
