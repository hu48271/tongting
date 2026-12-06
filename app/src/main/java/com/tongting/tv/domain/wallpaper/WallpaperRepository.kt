package com.tongting.tv.domain.wallpaper

import android.content.Context
import com.google.gson.JsonParser
import com.tongting.tv.domain.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

data class WallpaperFiles(
    val bingFile: File?,
    val bingCaption: String,
    val customFile: File?,
    val versionStamp: Long
)

/**
 * Fetches and caches Bing Daily 1080p scenic photography (cn.bing.com, direct in China)
 * and manages optional custom photo wallpapers uploaded from the phone admin page.
 */
class WallpaperRepository(
    private val context: Context,
    private val httpClient: OkHttpClient
) {
    private val dir: File get() = File(context.filesDir, "wallpapers").apply { mkdirs() }
    private val bingImageFile: File get() = File(dir, "bing_today.jpg")
    private val bingMetaFile: File get() = File(dir, "bing_meta.txt")
    private val customImageFile: File get() = File(dir, "custom_photo.jpg")

    fun currentSnapshot(): WallpaperFiles {
        val bing = bingImageFile.takeIf { it.exists() && it.length() > 10_000L }
        val custom = customImageFile.takeIf { it.exists() && it.length() > 5_000L }
        val caption = runCatching {
            bingMetaFile.takeIf { it.exists() }?.readLines()?.getOrNull(1).orEmpty()
        }.getOrDefault("")
        val stamp = maxOf(bing?.lastModified() ?: 0L, custom?.lastModified() ?: 0L)
        return WallpaperFiles(bing, caption, custom, stamp)
    }

    suspend fun refreshBingDaily(force: Boolean = false): Result<WallpaperFiles> = withContext(Dispatchers.IO) {
        runCatching {
            val today = DateUtils.todayKey()
            val savedDate = runCatching { bingMetaFile.takeIf { it.exists() }?.readLines()?.firstOrNull() }.getOrNull()
            if (!force && savedDate == today && bingImageFile.exists() && bingImageFile.length() > 20_000L) {
                return@runCatching currentSnapshot()
            }

            val apiUrl = "https://cn.bing.com/HPImageArchive.aspx?format=js&idx=0&n=1&mkt=zh-CN"
            val metaReq = Request.Builder()
                .url(apiUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 11) AppleWebKit/537.36")
                .get()
                .build()

            val (imgUrl, caption) = httpClient.newCall(metaReq).execute().use { resp ->
                if (!resp.isSuccessful) error("Bing 壁纸接口失败 (HTTP ${resp.code})")
                val body = resp.body?.string().orEmpty()
                val images = JsonParser.parseString(body).asJsonObject.getAsJsonArray("images")
                if (images == null || images.size() == 0) error("Bing 未返回壁纸数据")
                val first = images[0].asJsonObject
                val rel = first.get("url")?.asString.orEmpty()
                if (rel.isBlank()) error("Bing 壁纸链接为空")
                val full = if (rel.startsWith("http")) rel else "https://cn.bing.com$rel"
                val title = first.get("title")?.asString?.takeIf { it.isNotBlank() }
                    ?: first.get("copyright")?.asString?.substringBefore(" (").orEmpty()
                full to title
            }

            val imgReq = Request.Builder().url(imgUrl).get().build()
            httpClient.newCall(imgReq).execute().use { resp ->
                if (!resp.isSuccessful) error("下载必应壁纸失败 (HTTP ${resp.code})")
                val bytes = resp.body?.bytes() ?: error("壁纸数据为空")
                if (bytes.size < 10_000) error("壁纸文件异常")
                val tmp = File(dir, "bing_tmp.jpg")
                tmp.writeBytes(bytes)
                if (bingImageFile.exists()) bingImageFile.delete()
                tmp.renameTo(bingImageFile)
                bingMetaFile.writeText("$today\n$caption")
            }

            currentSnapshot()
        }
    }

    suspend fun saveCustomWallpaper(imageBytes: ByteArray): Result<WallpaperFiles> = withContext(Dispatchers.IO) {
        runCatching {
            if (imageBytes.size < 2_000) error("图片文件过小或无效")
            val tmp = File(dir, "custom_tmp.jpg")
            tmp.writeBytes(imageBytes)
            if (customImageFile.exists()) customImageFile.delete()
            tmp.renameTo(customImageFile)
            currentSnapshot()
        }
    }
}
