package com.tongting.tv.domain

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import com.tongting.tv.data.db.CollectionDao
import com.tongting.tv.data.db.EpisodeDao
import com.tongting.tv.data.db.MediaCollectionEntity
import com.tongting.tv.data.db.MediaEpisodeEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ScanReport(
    val scannedRoots: List<String>,
    val collectionCount: Int,
    val episodeCount: Int
)

/**
 * Scans internal storage media directories and mounted USB drives (U盘) on FFALCON/TCL TVs.
 * Each folder containing video/audio files becomes a MediaCollection with natural-sorted episodes.
 */
class MediaScanner(
    private val context: Context,
    private val collectionDao: CollectionDao,
    private val episodeDao: EpisodeDao
) {
    companion object {
        val VIDEO_EXTS = setOf("mp4", "mkv", "avi", "mov", "ts", "webm", "m4v", "flv", "3gp")
        val AUDIO_EXTS = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus")
        private val IGNORED_DIR_NAMES = setOf(
            "android", ".android_secure", "lost.dir", "system volume information",
            "\$recycle.bin", "dcim", "alarms", "notifications", "ringtones", "cache", "temp"
        )
    }

    fun discoverStorageRoots(customPaths: List<String> = emptyList()): List<File> {
        val roots = linkedSetOf<String>()

        // 1. Custom user paths
        customPaths.forEach { if (it.isNotBlank()) roots.add(it) }

        // 2. StorageManager volumes (covers internal + USB OTG drives on Android 9-14)
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        sm?.storageVolumes?.forEach { vol ->
            val dir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                vol.directory
            } else {
                runCatching {
                    val m = vol.javaClass.getMethod("getPathFile")
                    m.invoke(vol) as? File
                }.getOrNull()
            }
            if (dir != null && dir.exists() && dir.canRead()) {
                if (vol.isPrimary) {
                    // For primary storage, scan common media folders instead of whole /sdcard junk
                    listOf("Movies", "Video", "Videos", "Kids", "启蒙", "动画", "Music", "Download", "Audio")
                        .map { File(dir, it) }
                        .filter { it.exists() && it.isDirectory && it.canRead() }
                        .forEach { roots.add(it.absolutePath) }
                } else {
                    // External USB drive: scan entire root!
                    roots.add(dir.absolutePath)
                }
            }
        }

        // 3. Fallback common mount points on TCL / FFALCON Android TVs
        listOf("/storage", "/mnt/usb", "/mnt/media_rw").forEach { mountParent ->
            val parent = File(mountParent)
            if (parent.exists() && parent.isDirectory) {
                parent.listFiles()?.forEach { child ->
                    val name = child.name.lowercase()
                    if (child.isDirectory && child.canRead() &&
                        name != "emulated" && name != "self" && name != "sdcard0"
                    ) {
                        roots.add(child.absolutePath)
                    }
                }
            }
        }

        // 4. Primary external storage common folders fallback
        @Suppress("DEPRECATION")
        val primary = Environment.getExternalStorageDirectory()
        if (primary != null && primary.exists()) {
            listOf("Movies", "Kids", "启蒙", "动画", "Download", "Music")
                .map { File(primary, it) }
                .filter { it.exists() && it.isDirectory && it.canRead() }
                .forEach { roots.add(it.absolutePath) }
        }

        return roots.map { File(it) }.filter { it.exists() && it.isDirectory && it.canRead() }
    }

    suspend fun scanAll(customPaths: List<String> = emptyList()): ScanReport = withContext(Dispatchers.IO) {
        val roots = discoverStorageRoots(customPaths)
        val thumbDir = File(context.filesDir, "thumbs").apply { mkdirs() }

        val existingCollections = collectionDao.getAll().associateBy { it.id }
        val existingEpisodes = mutableMapOf<String, MediaEpisodeEntity>()
        existingCollections.keys.forEach { cid ->
            episodeDao.getByCollection(cid).forEach { existingEpisodes[it.id] = it }
        }

        val folderMediaMap = linkedMapOf<File, MutableList<File>>()

        fun walk(dir: File, depth: Int) {
            if (depth > 5) return
            val lower = dir.name.lowercase()
            if (lower.startsWith(".") || lower in IGNORED_DIR_NAMES) return
            val children = dir.listFiles() ?: return
            for (child in children) {
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile && child.length() > 10_000L) {
                    val ext = child.extension.lowercase()
                    if (ext in VIDEO_EXTS || ext in AUDIO_EXTS) {
                        folderMediaMap.getOrPut(dir) { mutableListOf() }.add(child)
                    }
                }
            }
        }

        for (root in roots) {
            walk(root, 0)
        }

        val now = System.currentTimeMillis()
        val collectionsToSave = mutableListOf<MediaCollectionEntity>()
        val allEpisodesToSave = mutableListOf<MediaEpisodeEntity>()
        val keepCollectionIds = mutableListOf<String>()

        folderMediaMap.entries
            .sortedBy { it.key.name.lowercase() }
            .forEachIndexed { colOrder, (folder, files) ->
                val sortedFiles = files.sortedWith { a, b ->
                    NaturalEpisodeComparator.compare(a.name, b.name)
                }
                val colId = stableId(folder.absolutePath)
                keepCollectionIds.add(colId)

                val prevCol = existingCollections[colId]
                var hasVideo = false
                var hasAudio = false
                var coverPath: String? = prevCol?.coverPath?.takeIf { File(it).exists() }
                val keepEpisodeIds = mutableListOf<String>()

                sortedFiles.forEachIndexed { idx, file ->
                    val ext = file.extension.lowercase()
                    val isAudioOnly = ext in AUDIO_EXTS
                    if (isAudioOnly) hasAudio = true else hasVideo = true

                    val epId = stableId(file.absolutePath)
                    keepEpisodeIds.add(epId)
                    val prevEp = existingEpisodes[epId]

                    val durationMs = prevEp?.durationMs?.takeIf { it > 0L } ?: extractDurationMs(file)
                    val thumbPath = prevEp?.thumbnailPath?.takeIf { File(it).exists() }
                        ?: if (!isAudioOnly && idx < 40) extractThumbnail(file, File(thumbDir, "$epId.jpg")) else null

                    if (coverPath == null && thumbPath != null) {
                        coverPath = thumbPath
                    }

                    val ep = MediaEpisodeEntity(
                        id = epId,
                        collectionId = colId,
                        title = file.nameWithoutExtension,
                        filePath = file.absolutePath,
                        episodeIndex = idx + 1,
                        durationMs = durationMs,
                        isAudioOnly = isAudioOnly,
                        thumbnailPath = thumbPath,
                        watchCount = prevEp?.watchCount ?: 0,
                        listenCount = prevEp?.listenCount ?: 0,
                        watchSecondsTotal = prevEp?.watchSecondsTotal ?: 0,
                        listenSecondsTotal = prevEp?.listenSecondsTotal ?: 0,
                        lastPositionMs = prevEp?.lastPositionMs ?: 0L,
                        lastPlayedAt = prevEp?.lastPlayedAt ?: 0L
                    )
                    allEpisodesToSave.add(ep)
                }

                val kind = when {
                    hasVideo && hasAudio -> MediaCollectionEntity.MEDIA_KIND_MIXED
                    hasAudio -> MediaCollectionEntity.MEDIA_KIND_AUDIO
                    else -> MediaCollectionEntity.MEDIA_KIND_VIDEO
                }

                collectionsToSave.add(
                    MediaCollectionEntity(
                        id = colId,
                        title = folder.name,
                        folderPath = folder.absolutePath,
                        coverPath = coverPath,
                        mediaKind = kind,
                        episodeCount = sortedFiles.size,
                        enabledInFreeMode = prevCol?.enabledInFreeMode ?: true,
                        sortOrder = prevCol?.sortOrder ?: colOrder,
                        lastScannedAt = now
                    )
                )

                if (keepEpisodeIds.isNotEmpty()) {
                    episodeDao.deleteStaleInCollection(colId, keepEpisodeIds)
                }
            }

        if (collectionsToSave.isNotEmpty()) {
            collectionDao.upsertAll(collectionsToSave)
            episodeDao.upsertAll(allEpisodesToSave)
            collectionDao.deleteBySourceNotIn(MediaCollectionEntity.SOURCE_LOCAL, keepCollectionIds)
            episodeDao.deleteBySourceMissingCollections(MediaCollectionEntity.SOURCE_LOCAL, keepCollectionIds)
        } else {
            collectionDao.deleteBySource(MediaCollectionEntity.SOURCE_LOCAL)
            episodeDao.deleteBySource(MediaCollectionEntity.SOURCE_LOCAL)
        }

        ScanReport(
            scannedRoots = roots.map { it.absolutePath },
            collectionCount = collectionsToSave.size,
            episodeCount = allEpisodesToSave.size
        )
    }

    private fun extractDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Throwable) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun extractThumbnail(file: File, outFile: File): String? {
        if (outFile.exists() && outFile.length() > 0L) return outFile.absolutePath
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val raw = retriever.getFrameAtTime(2_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            val scaled = scaleBitmap(raw, 480)
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 78, fos)
            }
            if (scaled !== raw) scaled.recycle()
            raw.recycle()
            outFile.absolutePath
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun scaleBitmap(src: Bitmap, maxWidth: Int): Bitmap {
        if (src.width <= maxWidth) return src
        val ratio = maxWidth.toFloat() / src.width.toFloat()
        val targetH = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, maxWidth, targetH, true)
    }

    private fun stableId(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-1").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }.take(16)
    }
}
