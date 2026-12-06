package com.tongting.tv

import android.app.Application
import com.tongting.tv.data.db.AppDatabase
import com.tongting.tv.data.prefs.ParentalPrefs
import com.tongting.tv.domain.MediaScanner
import com.tongting.tv.domain.QuotaManager
import com.tongting.tv.domain.StatsRecorder
import com.tongting.tv.domain.quark.QuarkAuthService
import com.tongting.tv.domain.quark.QuarkDriveClient
import com.tongting.tv.domain.wallpaper.WallpaperRepository
import com.tongting.tv.guard.GuardSetup
import com.tongting.tv.web.LocalAdminServer
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class TongTingApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var parentalPrefs: ParentalPrefs
        private set
    lateinit var okHttpClient: OkHttpClient
        private set
    lateinit var mediaScanner: MediaScanner
        private set
    lateinit var quarkAuthService: QuarkAuthService
        private set
    lateinit var quarkDriveClient: QuarkDriveClient
        private set
    lateinit var wallpaperRepository: WallpaperRepository
        private set
    lateinit var quotaManager: QuotaManager
        private set
    lateinit var statsRecorder: StatsRecorder
        private set
    lateinit var localAdminServer: LocalAdminServer
        private set

    override fun onCreate() {
        super.onCreate()
        GuardSetup.ensureScreenStateWatcher(this)
        database = AppDatabase.getInstance(this)
        parentalPrefs = ParentalPrefs(this)
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        mediaScanner = MediaScanner(
            context = this,
            collectionDao = database.collectionDao(),
            episodeDao = database.episodeDao()
        )
        quarkAuthService = QuarkAuthService(
            httpClient = okHttpClient,
            prefs = parentalPrefs
        )
        quarkDriveClient = QuarkDriveClient(
            httpClient = okHttpClient,
            prefs = parentalPrefs,
            collectionDao = database.collectionDao(),
            episodeDao = database.episodeDao()
        )
        wallpaperRepository = WallpaperRepository(
            context = this,
            httpClient = okHttpClient
        )
        quotaManager = QuotaManager(
            prefs = parentalPrefs,
            playbackLogDao = database.playbackLogDao(),
            dailyBonusDao = database.dailyBonusDao()
        )
        statsRecorder = StatsRecorder(
            playbackLogDao = database.playbackLogDao(),
            episodeDao = database.episodeDao(),
            studyPlanDao = database.studyPlanDao()
        )
        localAdminServer = LocalAdminServer(
            context = this,
            database = database,
            parentalPrefs = parentalPrefs,
            mediaScanner = mediaScanner,
            quarkAuthService = quarkAuthService,
            quarkDriveClient = quarkDriveClient,
            quotaManager = quotaManager
        )
    }
}
