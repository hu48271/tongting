package com.tongting.tv.web

import android.content.Context
import android.graphics.Bitmap
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.tongting.tv.data.db.AppDatabase
import com.tongting.tv.data.db.StudyPlanEntity
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.data.prefs.HomeMode
import com.tongting.tv.data.prefs.ParentalPrefs
import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.data.prefs.SourceFilter
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.ExtendResult
import com.tongting.tv.domain.MediaScanner
import com.tongting.tv.domain.PlanScheduler
import com.tongting.tv.domain.QuotaManager
import com.tongting.tv.domain.apps.AppSchedulePolicy
import com.tongting.tv.domain.apps.AppTimeWindow
import com.tongting.tv.domain.apps.InstalledAppsCatalog
import com.tongting.tv.domain.quark.QuarkAuthService
import com.tongting.tv.domain.quark.QuarkDriveClient
import com.tongting.tv.domain.quark.QuarkQrPollResult
import com.tongting.tv.domain.quark.QuarkQrSession
import com.tongting.tv.guard.GuardSetup
import com.tongting.tv.ui.home.EyeCareWallpapers
import com.tongting.tv.ui.parent.QrCodeHelper
import fi.iki.elonen.NanoHTTPD
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface

class LocalAdminServer(
    private val context: Context,
    private val database: AppDatabase,
    private val parentalPrefs: ParentalPrefs,
    private val mediaScanner: MediaScanner,
    private val quarkAuthService: QuarkAuthService,
    private val quarkDriveClient: QuarkDriveClient,
    private val quotaManager: QuotaManager,
    private val port: Int = 8899
) : NanoHTTPD(port) {

    private val gson = Gson()
    @Volatile
    private var started = false
    @Volatile
    private var activeQuarkQrSession: QuarkQrSession? = null

    fun startAndGetUrl(): String {
        if (!started) {
            runCatching {
                start(SOCKET_READ_TIMEOUT, false)
                started = true
            }
        }
        val ip = findLanIpv4() ?: "127.0.0.1"
        return "http://$ip:$port"
    }

    fun stopSafely() {
        if (started) {
            runCatching { stop() }
            started = false
        }
    }

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        val method = session.method

        return try {
            when {
                method == Method.GET && (uri == "/" || uri == "/index.html") -> serveIndexHtml()
                method == Method.GET && uri == "/api/state" -> jsonOk(buildStatePayload())
                method == Method.GET && uri == "/api/plans/preview" -> handlePlanPreview(session)
                method == Method.GET && uri == "/api/report/csv" -> handleExportCsv()
                method == Method.POST && uri == "/api/scan" -> { readJsonBody(session); handleScan() }
                method == Method.POST && uri == "/api/extend" -> handleExtend(readJsonBody(session))
                method == Method.POST && uri == "/api/settings" -> handleUpdateSettings(readJsonBody(session))
                method == Method.POST && uri == "/api/plans" -> handleSavePlan(readJsonBody(session))
                method == Method.POST && uri == "/api/plans/action" -> handlePlanAction(readJsonBody(session))
                method == Method.POST && uri == "/api/collections/toggle" -> handleToggleCollection(readJsonBody(session))
                method == Method.POST && uri == "/api/collections/delete" -> handleDeleteCollection(readJsonBody(session))

                // Quark Cloud Drive Endpoints
                method == Method.POST && uri == "/api/quark/qr/start" -> { readJsonBody(session); handleQuarkQrStart() }
                method == Method.GET && uri == "/api/quark/qr/image" -> handleQuarkQrImage()
                method == Method.GET && uri == "/api/quark/qr/poll" -> handleQuarkQrPoll()
                method == Method.POST && uri == "/api/quark/login/cookie" -> handleQuarkCookieLogin(readJsonBody(session))
                method == Method.POST && uri == "/api/quark/logout" -> { readJsonBody(session); handleQuarkLogout() }
                method == Method.GET && uri == "/api/quark/files" -> handleQuarkListFiles(session)
                method == Method.POST && uri == "/api/quark/import" -> handleQuarkImport(readJsonBody(session))
                method == Method.POST && uri == "/api/quark/sync" -> { readJsonBody(session); handleQuarkSync() }

                // Apps, Time Windows & Sleep/Wake Guard Endpoints
                method == Method.GET && uri == "/api/apps" -> handleGetApps()
                method == Method.POST && uri == "/api/apps/windows" -> handleSaveAppWindows(readJsonBody(session))
                method == Method.POST && uri == "/api/apps/policy" -> handleUpdateAppPolicy(readJsonBody(session))

                else -> newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain; charset=utf-8", "Not Found")
            }
        } catch (t: Throwable) {
            newFixedLengthResponse(
                Response.Status.INTERNAL_ERROR,
                "application/json; charset=utf-8",
                gson.toJson(mapOf("ok" to false, "error" to (t.message ?: "Server error")))
            )
        }
    }

    private fun serveIndexHtml(): Response {
        val bytes = context.assets.open("web/index.html").use { it.readBytes() }
        return newFixedLengthResponse(
            Response.Status.OK,
            "text/html; charset=utf-8",
            ByteArrayInputStream(bytes),
            bytes.size.toLong()
        )
    }

    private fun readJsonBody(session: IHTTPSession): JsonObject {
        val contentLength = session.headers["content-length"]?.trim()?.toIntOrNull() ?: 0
        val raw = if (contentLength > 0) {
            val buf = ByteArray(contentLength)
            var offset = 0
            val input = session.inputStream
            while (offset < contentLength) {
                val read = input.read(buf, offset, contentLength - offset)
                if (read <= 0) break
                offset += read
            }
            String(buf, 0, offset, Charsets.UTF_8)
        } else {
            val map = HashMap<String, String>()
            session.parseBody(map)
            map["postData"].orEmpty()
        }
        return gson.fromJson(raw.ifBlank { "{}" }, JsonObject::class.java) ?: JsonObject()
    }

    private fun jsonOk(data: Any): Response {
        val bytes = gson.toJson(data).toByteArray(Charsets.UTF_8)
        return newFixedLengthResponse(
            Response.Status.OK,
            "application/json; charset=utf-8",
            ByteArrayInputStream(bytes),
            bytes.size.toLong()
        )
    }

    private fun buildStatePayload(): Map<String, Any?> = runBlocking {
        val settings = parentalPrefs.getSettings()
        val quota = quotaManager.getTodayQuota()
        val collections = database.collectionDao().getAll()
        val plans = database.studyPlanDao().getAll()
        val colMap = collections.associateBy { it.id }

        val todaySchedule = plans.filter { it.isActive }.flatMap { plan ->
            val col = colMap[plan.collectionId] ?: return@flatMap emptyList()
            val eps = database.episodeDao().getByCollection(plan.collectionId)
            PlanScheduler.scheduleForDay(plan, col.title, eps).map { item ->
                mapOf(
                    "planId" to item.planId,
                    "planName" to item.planName,
                    "collectionTitle" to item.collectionTitle,
                    "episodeId" to item.episode.id,
                    "episodeIndex" to item.episode.episodeIndex,
                    "title" to item.episode.title,
                    "sourceType" to item.episode.sourceType,
                    "tag" to item.tag.label,
                    "cycleLabel" to item.cycleLabel,
                    "watchCount" to item.episode.watchCount,
                    "listenCount" to item.episode.listenCount
                )
            }
        }

        val summaries = database.playbackLogDao().getDailySummariesSince(DateUtils.daysAgoKey(29))
        val episodeStats = database.episodeDao().getTopEpisodeStats(100)

        mapOf(
            "ok" to true,
            "settings" to mapOf(
                "homeMode" to settings.homeMode.name,
                "sourceFilter" to settings.sourceFilter.name,
                "pin" to DpadDirection.serializePin(settings.pin),
                "dailyWatchLimitMinutes" to settings.dailyWatchLimitMinutes,
                "countAudioInLimit" to settings.countAudioInLimit,
                "elderQuickExtendEnabled" to settings.elderQuickExtendEnabled,
                "elderDailyMaxMinutes" to settings.elderDailyMaxMinutes,
                "sleepStartHour" to settings.sleepStartHour,
                "sleepEndHour" to settings.sleepEndHour,
                "autoPlayNext" to settings.autoPlayNext,
                "audioOffLoopPlaylist" to settings.audioOffLoopPlaylist,
                "resumePlaybackEnabled" to settings.resumePlaybackEnabled,
                "customScanPaths" to settings.customScanPaths,
                "isQuarkLoggedIn" to settings.isQuarkLoggedIn,
                "quarkNickname" to settings.quarkNickname,
                "quarkMemberLabel" to settings.quarkMemberLabel,
                "quarkPreferredQuality" to settings.quarkPreferredQuality.code,
                "wallpaperId" to settings.wallpaperId,
                "appTimeWindows" to settings.appTimeWindows,
                "hiddenAppPackages" to settings.hiddenAppPackages.toList(),
                "alwaysBlockedAppPackages" to settings.alwaysBlockedAppPackages.toList(),
                "guardEnabled" to settings.guardEnabled,
                "guardFilterHomeKey" to settings.guardFilterHomeKey
            ),
            "guardStatus" to mapOf(
                "guardRunning" to GuardSetup.isGuardServiceRunning,
                "revivalBound" to GuardSetup.isNotificationListenerBound,
                "hasWriteSecure" to GuardSetup.hasWriteSecureSettings(context),
                "appWindowStatus" to AppSchedulePolicy.evaluateNow(settings.appTimeWindows)
            ),
            "wallpapers" to EyeCareWallpapers.all.map { mapOf("id" to it.id, "name" to it.name) },
            "quota" to quota,
            "collections" to collections,
            "plans" to plans,
            "todaySchedule" to todaySchedule,
            "presets" to PlanScheduler.presets,
            "dailySummaries" to summaries,
            "episodeStats" to episodeStats
        )
    }

    private fun handleScan(): Response = runBlocking {
        val customPaths = parentalPrefs.getSettings().customScanPaths
        val report = mediaScanner.scanAll(customPaths)
        jsonOk(mapOf("ok" to true, "report" to report))
    }

    private fun handleExtend(body: JsonObject): Response = runBlocking {
        val minutes = body.get("minutes")?.asInt ?: 0
        when (val res = quotaManager.addTemporaryMinutes(minutes, isElderQuickMode = false)) {
            is ExtendResult.Success -> jsonOk(
                mapOf(
                    "ok" to true,
                    "addedMinutes" to res.addedMinutes,
                    "totalBonusMinutes" to res.newTotalBonusMinutes
                )
            )
            is ExtendResult.Denied -> jsonOk(mapOf("ok" to false, "error" to res.reason))
        }
    }

    private fun handleUpdateSettings(body: JsonObject): Response = runBlocking {
        body.get("homeMode")?.asString?.let { raw ->
            val mode = if (raw == HomeMode.FREE.name) HomeMode.FREE else HomeMode.PLAN
            parentalPrefs.setHomeMode(mode)
        }
        body.get("sourceFilter")?.asString?.let { raw ->
            runCatching { SourceFilter.valueOf(raw) }.getOrNull()?.let { parentalPrefs.setSourceFilter(it) }
        }
        body.get("dailyWatchLimitMinutes")?.asInt?.let {
            parentalPrefs.setDailyWatchLimitMinutes(it)
        }
        body.get("countAudioInLimit")?.asBoolean?.let {
            parentalPrefs.setCountAudioInLimit(it)
        }
        body.get("resumePlaybackEnabled")?.asBoolean?.let {
            parentalPrefs.setResumePlayback(it)
        }
        body.get("quarkPreferredQuality")?.asString?.let {
            parentalPrefs.setQuarkPreferredQuality(QuarkQuality.fromCode(it))
        }
        if (body.has("elderQuickExtendEnabled")) {
            val enabled = body.get("elderQuickExtendEnabled").asBoolean
            val maxMin = body.get("elderDailyMaxMinutes")?.asInt
            parentalPrefs.setElderQuickExtend(enabled, maxMin)
        }
        if (body.has("sleepStartHour") && body.has("sleepEndHour")) {
            parentalPrefs.setSleepWindow(
                body.get("sleepStartHour").asInt,
                body.get("sleepEndHour").asInt
            )
        }
        body.get("pin")?.asString?.let { pinStr ->
            val parsed = pinStr.split(",").mapNotNull { DpadDirection.fromCode(it.trim().uppercase()) }
            if (parsed.size == 4) {
                parentalPrefs.setPin(parsed)
            }
        }
        body.get("customScanPaths")?.asString?.let { raw ->
            val list = raw.split("\n", ";", "|").map { it.trim() }.filter { it.isNotEmpty() }
            parentalPrefs.setCustomScanPaths(list)
        }
        body.get("wallpaperId")?.asString?.let {
            parentalPrefs.setWallpaperId(it)
        }
        if (body.has("guardEnabled") || body.has("guardFilterHomeKey")) {
            parentalPrefs.setGuardOptions(
                enabled = if (body.has("guardEnabled")) body.get("guardEnabled").asBoolean else null,
                filterHomeKey = if (body.has("guardFilterHomeKey")) body.get("guardFilterHomeKey").asBoolean else null
            )
        }
        jsonOk(mapOf("ok" to true))
    }

    private fun handleSavePlan(body: JsonObject): Response = runBlocking {
        val collectionId = body.get("collectionId")?.asString.orEmpty()
        val col = database.collectionDao().getById(collectionId)
            ?: return@runBlocking jsonOk(mapOf("ok" to false, "error" to "合集不存在"))

        val name = body.get("name")?.asString?.takeIf { it.isNotBlank() } ?: "${col.title} 启蒙计划"
        val strategy = body.get("strategy")?.asString?.takeIf {
            it == StudyPlanEntity.STRATEGY_SLIDING_WINDOW || it == StudyPlanEntity.STRATEGY_BATCH_CYCLE
        } ?: StudyPlanEntity.STRATEGY_BATCH_CYCLE
        val startEp = (body.get("startEpisodeIndex")?.asInt ?: 1).coerceAtLeast(1)
        val endEp = (body.get("endEpisodeIndex")?.asInt ?: col.episodeCount).coerceAtLeast(0)
        val batchSize = (body.get("batchSize")?.asInt ?: 3).coerceIn(1, 20)
        val cycleDays = (body.get("cycleDays")?.asInt ?: 7).coerceIn(1, 30)
        val reviewCsv = body.get("reviewIntervalsCsv")?.asString ?: "7,14"
        val autoAdvance = body.get("autoAdvanceByCalendar")?.asBoolean ?: false

        val plan = StudyPlanEntity(
            name = name,
            collectionId = col.id,
            startEpisodeIndex = startEp,
            endEpisodeIndex = endEp,
            strategy = strategy,
            batchSize = batchSize,
            cycleDays = cycleDays,
            reviewIntervalsCsv = reviewCsv,
            currentDay = 1,
            lastAdvancedDate = DateUtils.todayKey(),
            autoAdvanceByCalendar = autoAdvance,
            isActive = true
        )
        val id = database.studyPlanDao().insert(plan)
        parentalPrefs.setHomeMode(HomeMode.PLAN)
        jsonOk(mapOf("ok" to true, "id" to id))
    }

    private fun handlePlanAction(body: JsonObject): Response = runBlocking {
        val id = body.get("id")?.asLong ?: return@runBlocking jsonOk(mapOf("ok" to false, "error" to "缺少计划ID"))
        val action = body.get("action")?.asString.orEmpty()
        val plan = database.studyPlanDao().getById(id)
            ?: return@runBlocking jsonOk(mapOf("ok" to false, "error" to "计划不存在"))

        when (action) {
            "advance" -> database.studyPlanDao().updateProgress(id, plan.currentDay + 1, DateUtils.todayKey())
            "rewind" -> database.studyPlanDao().updateProgress(id, (plan.currentDay - 1).coerceAtLeast(1), DateUtils.todayKey())
            "toggle" -> database.studyPlanDao().setActive(id, !plan.isActive)
            "delete" -> database.studyPlanDao().deleteById(id)
            else -> return@runBlocking jsonOk(mapOf("ok" to false, "error" to "不支持的操作"))
        }
        jsonOk(mapOf("ok" to true))
    }

    private fun handlePlanPreview(session: IHTTPSession): Response = runBlocking {
        val id = session.parameters["id"]?.firstOrNull()?.toLongOrNull()
            ?: return@runBlocking jsonOk(mapOf("ok" to false, "error" to "缺少计划ID"))
        val days = session.parameters["days"]?.firstOrNull()?.toIntOrNull() ?: 7
        val plan = database.studyPlanDao().getById(id)
            ?: return@runBlocking jsonOk(mapOf("ok" to false, "error" to "计划不存在"))
        val col = database.collectionDao().getById(plan.collectionId)
        val eps = database.episodeDao().getByCollection(plan.collectionId)
        val preview = PlanScheduler.previewUpcomingDays(plan, col?.title ?: "", eps, days).map { (dayNum, items) ->
            mapOf(
                "day" to dayNum,
                "episodes" to items.map {
                    mapOf(
                        "index" to it.episode.episodeIndex,
                        "title" to it.episode.title,
                        "tag" to it.tag.label,
                        "cycleLabel" to it.cycleLabel
                    )
                }
            )
        }
        jsonOk(mapOf("ok" to true, "preview" to preview))
    }

    private fun handleToggleCollection(body: JsonObject): Response = runBlocking {
        val id = body.get("id")?.asString.orEmpty()
        val enabled = body.get("enabled")?.asBoolean ?: true
        database.collectionDao().setEnabled(id, enabled)
        jsonOk(mapOf("ok" to true))
    }

    private fun handleDeleteCollection(body: JsonObject): Response = runBlocking {
        val id = body.get("id")?.asString.orEmpty()
        if (id.isNotBlank()) {
            quarkDriveClient.deleteQuarkCollection(id)
        }
        jsonOk(mapOf("ok" to true))
    }

    // ---- Quark Cloud Drive API Handlers ----

    private fun handleQuarkQrStart(): Response = runBlocking {
        quarkAuthService.createQrLoginSession().fold(
            onSuccess = { qr ->
                activeQuarkQrSession = qr
                jsonOk(mapOf("ok" to true, "qrUrl" to qr.qrContentUrl, "imageUrl" to "/api/quark/qr/image?t=${qr.createdAt}"))
            },
            onFailure = { err ->
                jsonOk(mapOf("ok" to false, "error" to (err.message ?: "生成二维码失败")))
            }
        )
    }

    private fun handleQuarkQrImage(): Response {
        val qr = activeQuarkQrSession
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, "text/plain", "No active QR session")
        val bmp = QrCodeHelper.generate(qr.qrContentUrl, 360)
            ?: return newFixedLengthResponse(Response.Status.INTERNAL_ERROR, "text/plain", "QR generation failed")
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
        val bytes = baos.toByteArray()
        return newFixedLengthResponse(Response.Status.OK, "image/png", ByteArrayInputStream(bytes), bytes.size.toLong())
    }

    private fun handleQuarkQrPoll(): Response = runBlocking {
        val qr = activeQuarkQrSession ?: return@runBlocking jsonOk(mapOf("ok" to true, "status" to "idle"))
        when (val res = quarkAuthService.pollQrStatus(qr)) {
            QuarkQrPollResult.Waiting -> jsonOk(mapOf("ok" to true, "status" to "waiting"))
            QuarkQrPollResult.Expired -> {
                activeQuarkQrSession = null
                jsonOk(mapOf("ok" to true, "status" to "expired"))
            }
            is QuarkQrPollResult.Error -> jsonOk(mapOf("ok" to false, "status" to "error", "error" to res.message))
            is QuarkQrPollResult.Confirmed -> {
                activeQuarkQrSession = null
                quarkAuthService.completeLoginWithTicket(res.serviceTicket).fold(
                    onSuccess = { info ->
                        jsonOk(mapOf("ok" to true, "status" to "logged_in", "account" to info))
                    },
                    onFailure = { err ->
                        jsonOk(mapOf("ok" to false, "status" to "error", "error" to (err.message ?: "换取登录态失败")))
                    }
                )
            }
        }
    }

    private fun handleQuarkCookieLogin(body: JsonObject): Response = runBlocking {
        val cookie = body.get("cookie")?.asString.orEmpty()
        quarkAuthService.loginWithCookie(cookie).fold(
            onSuccess = { info -> jsonOk(mapOf("ok" to true, "account" to info)) },
            onFailure = { err -> jsonOk(mapOf("ok" to false, "error" to (err.message ?: "Cookie 登录失败"))) }
        )
    }

    private fun handleQuarkLogout(): Response = runBlocking {
        activeQuarkQrSession = null
        quarkAuthService.logout()
        jsonOk(mapOf("ok" to true))
    }

    private fun handleQuarkListFiles(session: IHTTPSession): Response = runBlocking {
        val pdirFid = session.parameters["pdir_fid"]?.firstOrNull().orEmpty().ifBlank { "0" }
        runCatching { quarkDriveClient.listDirectory(pdirFid) }.fold(
            onSuccess = { files -> jsonOk(mapOf("ok" to true, "files" to files)) },
            onFailure = { err -> jsonOk(mapOf("ok" to false, "error" to (err.message ?: "读取网盘目录失败"))) }
        )
    }

    private fun handleQuarkImport(body: JsonObject): Response = runBlocking {
        val folderFid = body.get("fid")?.asString.orEmpty().ifBlank { "0" }
        val folderName = body.get("name")?.asString.orEmpty().ifBlank { "夸克目录" }
        val pathDisplay = body.get("path")?.asString.orEmpty().ifBlank { "/$folderName" }
        val batch = body.get("batchSubfolders")?.asBoolean ?: false

        runCatching {
            if (batch) {
                quarkDriveClient.batchImportSubfolders(folderFid, pathDisplay.trimEnd('/'))
            } else {
                quarkDriveClient.importFolderAsCollection(folderFid, folderName, pathDisplay)
            }
        }.fold(
            onSuccess = { res -> jsonOk(mapOf("ok" to true, "result" to res)) },
            onFailure = { err -> jsonOk(mapOf("ok" to false, "error" to (err.message ?: "导入失败"))) }
        )
    }

    private fun handleQuarkSync(): Response = runBlocking {
        runCatching { quarkDriveClient.syncAllQuarkCollections() }.fold(
            onSuccess = { res -> jsonOk(mapOf("ok" to true, "result" to res)) },
            onFailure = { err -> jsonOk(mapOf("ok" to false, "error" to (err.message ?: "同步失败"))) }
        )
    }

    // ---- Installed Apps & Open Time Window Handlers ----

    private fun handleGetApps(): Response = runBlocking {
        val settings = parentalPrefs.getSettings()
        val apps = InstalledAppsCatalog.loadApps(context).map { app ->
            mapOf(
                "packageName" to app.packageName,
                "label" to app.label,
                "isSystemApp" to app.isSystemApp,
                "hidden" to (app.packageName in settings.hiddenAppPackages),
                "alwaysBlocked" to (app.packageName in settings.alwaysBlockedAppPackages)
            )
        }
        jsonOk(
            mapOf(
                "ok" to true,
                "apps" to apps,
                "windows" to settings.appTimeWindows,
                "status" to AppSchedulePolicy.evaluateNow(settings.appTimeWindows)
            )
        )
    }

    private fun handleSaveAppWindows(body: JsonObject): Response = runBlocking {
        val action = body.get("action")?.asString.orEmpty()
        val current = parentalPrefs.getSettings().appTimeWindows.toMutableList()
        when (action) {
            "add" -> {
                val label = body.get("label")?.asString?.takeIf { it.isNotBlank() } ?: "应用开放时段"
                val startMin = (body.get("startMinute")?.asInt ?: (19 * 60)).coerceIn(0, 1439)
                val endMin = (body.get("endMinute")?.asInt ?: (20 * 60)).coerceIn(0, 1439)
                val daysArr = body.getAsJsonArray("daysOfWeek")
                val days = if (daysArr != null && daysArr.size() > 0) {
                    daysArr.mapNotNull { it.asInt.takeIf { d -> d in 1..7 } }.toSet()
                } else {
                    setOf(1, 2, 3, 4, 5, 6, 7)
                }
                current += AppTimeWindow(
                    label = label,
                    daysOfWeek = days,
                    startMinute = startMin,
                    endMinute = endMin,
                    enabled = true
                )
            }
            "toggle" -> {
                val id = body.get("id")?.asString.orEmpty()
                for (i in current.indices) {
                    if (current[i].id == id) current[i] = current[i].copy(enabled = !current[i].enabled)
                }
            }
            "delete" -> {
                val id = body.get("id")?.asString.orEmpty()
                current.removeAll { it.id == id }
            }
            "clear" -> current.clear()
        }
        parentalPrefs.setAppTimeWindows(current)
        jsonOk(mapOf("ok" to true, "windows" to current))
    }

    private fun handleUpdateAppPolicy(body: JsonObject): Response = runBlocking {
        val pkg = body.get("packageName")?.asString.orEmpty()
        if (pkg.isBlank()) return@runBlocking jsonOk(mapOf("ok" to false, "error" to "缺少包名"))
        val settings = parentalPrefs.getSettings()
        if (body.has("hidden")) {
            val set = settings.hiddenAppPackages.toMutableSet()
            if (body.get("hidden").asBoolean) set.add(pkg) else set.remove(pkg)
            parentalPrefs.setHiddenAppPackages(set)
        }
        if (body.has("alwaysBlocked")) {
            val set = settings.alwaysBlockedAppPackages.toMutableSet()
            if (body.get("alwaysBlocked").asBoolean) set.add(pkg) else set.remove(pkg)
            parentalPrefs.setAlwaysBlockedAppPackages(set)
        }
        jsonOk(mapOf("ok" to true))
    }

    private fun handleExportCsv(): Response = runBlocking {
        val stats = database.episodeDao().getTopEpisodeStats(500)
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine("合集,集号,标题,观看遍数,熏听遍数,观看时长(分),熏听时长(分)")
        for (s in stats) {
            val colSafe = s.collectionTitle.replace(",", " ")
            val titleSafe = s.episodeTitle.replace(",", " ")
            sb.appendLine(
                "$colSafe,${s.episodeIndex},$titleSafe,${s.watchCount},${s.listenCount}," +
                    "${s.watchSecondsTotal / 60},${s.listenSecondsTotal / 60}"
            )
        }
        newFixedLengthResponse(Response.Status.OK, "text/csv; charset=utf-8", sb.toString()).apply {
            addHeader("Content-Disposition", "attachment; filename=\"tongting_report_${DateUtils.todayKey()}.csv\"")
        }
    }

    private fun findLanIpv4(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            var fallback: String? = null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        if (ip.startsWith("192.168.") || ip.startsWith("10.") || ip.startsWith("172.")) {
                            return ip
                        }
                        fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }
}
