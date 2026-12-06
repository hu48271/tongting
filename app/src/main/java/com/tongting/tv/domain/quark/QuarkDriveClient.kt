package com.tongting.tv.domain.quark

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.tongting.tv.data.db.CollectionDao
import com.tongting.tv.data.db.EpisodeDao
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.data.prefs.ParentalPrefs
import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.domain.MediaScanner
import com.tongting.tv.domain.NaturalEpisodeComparator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.MessageDigest

/**
 * Quark Cloud Drive browser, collection importer/syncer, and dual-path stream resolver
 * (VIP original direct link + transcoded HLS multi-resolution fallback).
 */
class QuarkDriveClient(
    val httpClient: OkHttpClient,
    private val prefs: ParentalPrefs,
    private val collectionDao: CollectionDao,
    private val episodeDao: EpisodeDao
) {
    private val gson = Gson()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private suspend fun requireCookie(): String {
        val cookie = prefs.getSettings().quarkCookie
        if (cookie.isBlank()) throw QuarkAuthExpiredException("尚未登录夸克网盘")
        return cookie
    }

    private suspend fun buildHeaders(cookie: String? = null): Map<String, String> {
        val ck = cookie ?: requireCookie()
        return mapOf(
            "User-Agent" to QuarkAuthService.USER_AGENT,
            "Referer" to QuarkAuthService.REFERER,
            "Origin" to "https://pan.quark.cn",
            "Cookie" to ck
        )
    }

    private suspend fun executeJsonRequest(reqBuilder: Request.Builder): JsonObject {
        val currentCookie = requireCookie()
        val req = reqBuilder
            .header("User-Agent", QuarkAuthService.USER_AGENT)
            .header("Referer", QuarkAuthService.REFERER)
            .header("Origin", "https://pan.quark.cn")
            .header("Cookie", currentCookie)
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val setCookies = resp.headers("Set-Cookie")
            if (setCookies.isNotEmpty()) {
                val updated = QuarkCookieMerger.mergeSetCookieHeaders(currentCookie, setCookies)
                if (updated != currentCookie) {
                    prefs.updateQuarkCookieOnly(updated)
                }
            }
            val bodyStr = resp.body?.string().orEmpty()
            if (resp.code == 401) {
                throw QuarkAuthExpiredException()
            }
            val root = runCatching { JsonParser.parseString(bodyStr).asJsonObject }.getOrNull()
                ?: error("夸克接口返回格式异常（HTTP ${resp.code}）")
            val status = root.get("status")?.asInt ?: resp.code
            val code = root.get("code")?.asInt ?: 0
            if (status == 401 || code == 401 || code == 31001) {
                throw QuarkAuthExpiredException()
            }
            return root
        }
    }

    suspend fun listDirectory(pdirFid: String = "0"): List<QuarkFileItem> = withContext(Dispatchers.IO) {
        val all = mutableListOf<QuarkFileItem>()
        var page = 1
        val pageSize = 100

        while (page <= 10) {
            val url = "https://drive-pc.quark.cn/1/clouddrive/file/sort" +
                "?pr=ucpro&fr=pc&uc_param_str=" +
                "&pdir_fid=$pdirFid&_page=$page&_size=$pageSize" +
                "&_fetch_total=1&_fetch_sub_dirs=0&_sort=file_type:asc,file_name:asc"

            val root = executeJsonRequest(Request.Builder().url(url).get())
            val data = root.getAsJsonObject("data") ?: break
            val listArr = data.getAsJsonArray("list") ?: break
            if (listArr.size() == 0) break

            for (el in listArr) {
                val obj = el.asJsonObject
                val fid = obj.get("fid")?.asString.orEmpty()
                val name = obj.get("file_name")?.asString.orEmpty()
                if (fid.isBlank() || name.isBlank()) continue

                val isDir = obj.get("dir")?.asBoolean ?: (obj.get("file_type")?.asInt == 0)
                val size = obj.get("size")?.asLong ?: 0L
                val ext = name.substringAfterLast('.', "").lowercase()
                val isVideo = !isDir && (ext in MediaScanner.VIDEO_EXTS || obj.get("category")?.asInt == 1)
                val isAudio = !isDir && (ext in MediaScanner.AUDIO_EXTS || obj.get("category")?.asInt == 2)
                val thumb = obj.get("preview_url")?.asString?.takeIf { it.startsWith("http") }
                val durationMs = ((obj.get("duration")?.asDouble ?: 0.0) * 1000.0).toLong().coerceAtLeast(0L)

                if (isDir || isVideo || isAudio) {
                    all += QuarkFileItem(
                        fid = fid,
                        name = name,
                        isDir = isDir,
                        sizeBytes = size,
                        durationMs = durationMs,
                        thumbnailUrl = thumb,
                        isVideo = isVideo,
                        isAudio = isAudio
                    )
                }
            }

            val total = root.getAsJsonObject("metadata")?.get("_total")?.asInt ?: listArr.size()
            if (page * pageSize >= total || listArr.size() < pageSize) break
            page += 1
        }

        val dirs = all.filter { it.isDir }.sortedWith { a, b -> NaturalEpisodeComparator.compare(a.name, b.name) }
        val files = all.filter { !it.isDir }.sortedWith { a, b -> NaturalEpisodeComparator.compare(a.name, b.name) }
        dirs + files
    }

    suspend fun importFolderAsCollection(
        folderFid: String,
        folderName: String,
        folderPathDisplay: String = "/$folderName"
    ): QuarkImportResult = withContext(Dispatchers.IO) {
        val entries = listDirectory(folderFid)
        val mediaFiles = entries.filter { !it.isDir && (it.isVideo || it.isAudio) }
        if (mediaFiles.isEmpty()) {
            return@withContext QuarkImportResult(
                importedCollections = 0,
                importedEpisodes = 0,
                summary = "「$folderName」内未发现视频或音频文件（如果动画在子文件夹里，请使用“批量导入全部子文件夹”）"
            )
        }

        val colId = stableCloudCollectionId(folderFid)
        val prevCol = collectionDao.getById(colId)
        val prevEps = episodeDao.getByCollection(colId).associateBy { it.id }

        var hasVideo = false
        var hasAudio = false
        val keepIds = mutableListOf<String>()
        val epsToSave = mediaFiles.mapIndexed { idx, item ->
            if (item.isAudio && !item.isVideo) hasAudio = true else hasVideo = true
            val epId = stableCloudEpisodeId(item.fid)
            keepIds += epId
            val prev = prevEps[epId]
            MediaEpisodeEntity(
                id = epId,
                collectionId = colId,
                title = item.name.substringBeforeLast('.'),
                filePath = "quark://${item.fid}",
                episodeIndex = idx + 1,
                durationMs = if (item.durationMs > 0L) item.durationMs else (prev?.durationMs ?: 0L),
                isAudioOnly = item.isAudio && !item.isVideo,
                thumbnailPath = prev?.thumbnailPath,
                watchCount = prev?.watchCount ?: 0,
                listenCount = prev?.listenCount ?: 0,
                watchSecondsTotal = prev?.watchSecondsTotal ?: 0,
                listenSecondsTotal = prev?.listenSecondsTotal ?: 0,
                lastPositionMs = prev?.lastPositionMs ?: 0L,
                lastPlayedAt = prev?.lastPlayedAt ?: 0L,
                sourceType = MediaCollectionEntity.SOURCE_QUARK,
                cloudFid = item.fid,
                fileSizeBytes = item.sizeBytes,
                cloudThumbUrl = item.thumbnailUrl ?: prev?.cloudThumbUrl
            )
        }

        val kind = when {
            hasVideo && hasAudio -> MediaCollectionEntity.MEDIA_KIND_MIXED
            hasAudio -> MediaCollectionEntity.MEDIA_KIND_AUDIO
            else -> MediaCollectionEntity.MEDIA_KIND_VIDEO
        }

        val collection = MediaCollectionEntity(
            id = colId,
            title = folderName,
            folderPath = "夸克网盘:$folderPathDisplay",
            coverPath = prevCol?.coverPath,
            mediaKind = kind,
            episodeCount = epsToSave.size,
            enabledInFreeMode = prevCol?.enabledInFreeMode ?: true,
            sortOrder = prevCol?.sortOrder ?: 0,
            lastScannedAt = System.currentTimeMillis(),
            sourceType = MediaCollectionEntity.SOURCE_QUARK,
            cloudFolderFid = folderFid
        )

        collectionDao.upsert(collection)
        episodeDao.upsertAll(epsToSave)
        episodeDao.deleteStaleInCollection(colId, keepIds)

        QuarkImportResult(
            importedCollections = 1,
            importedEpisodes = epsToSave.size,
            summary = "已导入夸克合集「$folderName」（共 ${epsToSave.size} 集）"
        )
    }

    suspend fun batchImportSubfolders(
        parentFid: String,
        parentPathDisplay: String = ""
    ): QuarkImportResult = withContext(Dispatchers.IO) {
        val items = listDirectory(parentFid)
        val subDirs = items.filter { it.isDir }
        var totalCols = 0
        var totalEps = 0

        for (dir in subDirs) {
            val path = if (parentPathDisplay.isBlank()) "/${dir.name}" else "$parentPathDisplay/${dir.name}"
            val res = importFolderAsCollection(dir.fid, dir.name, path)
            totalCols += res.importedCollections
            totalEps += res.importedEpisodes
        }

        // If parent itself also has media directly and no subfolders had media, import parent directly
        if (totalCols == 0 && items.any { !it.isDir }) {
            val fallbackName = parentPathDisplay.substringAfterLast('/').ifBlank { "夸克根目录" }
            return@withContext importFolderAsCollection(parentFid, fallbackName, parentPathDisplay.ifBlank { "/" })
        }

        QuarkImportResult(
            importedCollections = totalCols,
            importedEpisodes = totalEps,
            summary = if (totalCols > 0) {
                "批量导入完成：成功导入 $totalCols 个夸克合集，共 $totalEps 集"
            } else {
                "未在子文件夹中发现音视频文件"
            }
        )
    }

    suspend fun syncAllQuarkCollections(): QuarkImportResult = withContext(Dispatchers.IO) {
        val quarkCols = collectionDao.getBySourceType(MediaCollectionEntity.SOURCE_QUARK)
        var syncedCols = 0
        var syncedEps = 0
        for (col in quarkCols) {
            val fid = col.cloudFolderFid ?: continue
            val resolved = fetchFolderTrueNameAndPath(fid)
            val finalName = resolved?.first ?: col.title
            val finalPath = resolved?.second ?: col.folderPath.removePrefix("夸克网盘:")
            val res = runCatching { importFolderAsCollection(fid, finalName, finalPath) }.getOrNull()
            if (res != null && res.importedCollections > 0) {
                syncedCols += 1
                syncedEps += res.importedEpisodes
            }
        }
        QuarkImportResult(
            importedCollections = syncedCols,
            importedEpisodes = syncedEps,
            summary = "同步完成：已刷新 $syncedCols 个夸克合集，共 $syncedEps 集"
        )
    }

    private suspend fun fetchFolderTrueNameAndPath(fid: String): Pair<String, String>? {
        if (fid == "0" || fid.isBlank()) return null
        return runCatching {
            val bodyJson = gson.toJson(mapOf("fids" to listOf(fid)))
            val reqBuilder = Request.Builder()
                .url("https://drive-pc.quark.cn/1/clouddrive/file/get_path?pr=ucpro&fr=pc&uc_param_str=")
                .post(bodyJson.toRequestBody(jsonMediaType))
            val root = executeJsonRequest(reqBuilder)
            val dataArr = root.getAsJsonArray("data") ?: return@runCatching null
            if (dataArr.size() == 0) return@runCatching null
            val first = dataArr[0]
            when {
                first.isJsonArray -> {
                    val names = first.asJsonArray.mapNotNull { node ->
                        node.asJsonObject.get("file_name")?.asString?.takeIf { it.isNotBlank() }
                    }
                    if (names.isEmpty()) null else names.last() to ("/" + names.joinToString("/"))
                }
                first.isJsonObject -> {
                    val name = first.asJsonObject.get("file_name")?.asString?.takeIf { it.isNotBlank() }
                    if (name == null) null else name to "/$name"
                }
                else -> null
            }
        }.getOrNull()
    }

    suspend fun deleteQuarkCollection(collectionId: String) = withContext(Dispatchers.IO) {
        episodeDao.deleteByCollection(collectionId)
        collectionDao.deleteById(collectionId)
    }

    suspend fun resolvePlayStream(
        cloudFid: String,
        preferredQuality: QuarkQuality,
        isAudioOnly: Boolean,
        isAudioOff: Boolean
    ): Result<ResolvedPlayStream> = withContext(Dispatchers.IO) {
        runCatching {
            val headers = buildHeaders()

            // 1. Fetch VIP direct download URL (original quality & audio files)
            val originalUrl = fetchOriginalDownloadUrl(cloudFid)

            // 2. Fetch transcoded HLS stream options (for multi-resolution switch, audio-off data saving, & fallback)
            val transcodedOptions = if (isAudioOnly) {
                emptyList()
            } else {
                fetchTranscodedVideoOptions(cloudFid)
            }

            // Re-read headers after requests in case Set-Cookie refreshed __puus!
            val freshHeaders = buildHeaders()

            QuarkStreamSelector.select(
                preferredQuality = preferredQuality,
                isAudioOnly = isAudioOnly,
                isAudioOff = isAudioOff,
                originalDownloadUrl = originalUrl,
                transcodedOptions = transcodedOptions,
                headers = freshHeaders
            ) ?: error("未能获取夸克播放地址（请检查网络或重新登录夸克网盘）")
        }
    }

    private suspend fun fetchOriginalDownloadUrl(fid: String): String? {
        return try {
            val bodyJson = gson.toJson(mapOf("fids" to listOf(fid)))
            val reqBuilder = Request.Builder()
                .url("https://drive-pc.quark.cn/1/clouddrive/file/download?pr=ucpro&fr=pc&uc_param_str=")
                .post(bodyJson.toRequestBody(jsonMediaType))
            val root = executeJsonRequest(reqBuilder)
            val dataArr = root.getAsJsonArray("data") ?: return null
            if (dataArr.size() == 0) return null
            dataArr[0].asJsonObject.get("download_url")?.asString?.takeIf { it.startsWith("http") }
        } catch (e: QuarkAuthExpiredException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun fetchTranscodedVideoOptions(fid: String): List<QuarkQualityOption> {
        return try {
            val payload = mapOf(
                "fid" to fid,
                "resolutions" to "normal,low,high,super,2k,4k",
                "supports" to "fmp4,m3u8"
            )
            val reqBuilder = Request.Builder()
                .url("https://drive-pc.quark.cn/1/clouddrive/file/v2/play?pr=ucpro&fr=pc&uc_param_str=")
                .post(gson.toJson(payload).toRequestBody(jsonMediaType))
            val root = executeJsonRequest(reqBuilder)
            val videoList = root.getAsJsonObject("data")?.getAsJsonArray("video_list") ?: return emptyList()

            val options = mutableListOf<QuarkQualityOption>()
            for (el in videoList) {
                val obj = el.asJsonObject
                val resCode = obj.get("resolution")?.asString?.lowercase().orEmpty()
                val videoInfo = obj.getAsJsonObject("video_info") ?: continue
                val url = videoInfo.get("url")?.asString?.takeIf { it.startsWith("http") } ?: continue

                val (quality, label, rank) = when (resCode) {
                    "4k", "2k", "super" -> Triple(QuarkQuality.SUPER, if (resCode == "4k") "4K 超清" else "超清 1080P", if (resCode == "4k") 90 else 80)
                    "high" -> Triple(QuarkQuality.HIGH, "高清 720P", 60)
                    "normal", "low" -> Triple(QuarkQuality.NORMAL, "流畅 480P", 40)
                    else -> Triple(QuarkQuality.HIGH, resCode.uppercase(), 50)
                }

                // Keep highest-rank variant if multiple codes map to SUPER (e.g. 4K > 1080P)
                val existingIdx = options.indexOfFirst { it.quality == quality }
                val opt = QuarkQualityOption(
                    quality = quality,
                    label = label,
                    url = url,
                    isHls = url.contains(".m3u8", ignoreCase = true) || videoInfo.get("format")?.asString?.contains("hls", true) == true,
                    resolutionRank = rank
                )
                if (existingIdx < 0) {
                    options += opt
                } else if (opt.resolutionRank > options[existingIdx].resolutionRank) {
                    options[existingIdx] = opt
                }
            }
            options.sortedByDescending { it.resolutionRank }
        } catch (e: QuarkAuthExpiredException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun stableCloudCollectionId(fid: String): String = "qk_col_" + sha1Short(fid)
    private fun stableCloudEpisodeId(fid: String): String = "qk_ep_" + sha1Short(fid)

    private fun sha1Short(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(14)
    }
}
