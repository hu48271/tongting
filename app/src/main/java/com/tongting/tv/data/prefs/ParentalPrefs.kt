package com.tongting.tv.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.tongting.tv.domain.apps.AppSchedulePolicy
import com.tongting.tv.domain.apps.AppTimeWindow
import com.tongting.tv.domain.apps.InstalledAppsCatalog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.parentalDataStore: DataStore<Preferences> by preferencesDataStore(name = "parental_prefs")

enum class HomeMode {
    PLAN,
    FREE
}

enum class SourceFilter(val label: String) {
    ALL("全部片库"),
    QUARK("☁️ 夸克网盘"),
    LOCAL("💾 本地/U盘")
}

enum class QuarkQuality(val code: String, val label: String) {
    ORIGINAL("original", "会员原画"),
    SUPER("super", "超清 1080P"),
    HIGH("high", "高清 720P"),
    NORMAL("normal", "流畅 480P");

    companion object {
        fun fromCode(code: String?): QuarkQuality =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ORIGINAL
    }
}

enum class DpadDirection(val code: String, val label: String) {
    UP("U", "上"),
    DOWN("D", "下"),
    LEFT("L", "左"),
    RIGHT("R", "右");

    companion object {
        fun fromCode(code: String): DpadDirection? = entries.firstOrNull { it.code == code }
        fun parsePin(raw: String): List<DpadDirection> {
            val parsed = raw.split(",").mapNotNull { fromCode(it.trim().uppercase()) }
            return if (parsed.size == 4) parsed else DEFAULT_PIN
        }

        fun serializePin(pin: List<DpadDirection>): String = pin.joinToString(",") { it.code }

        val DEFAULT_PIN = listOf(UP, UP, DOWN, DOWN)
    }
}

data class ParentalSettings(
    val homeMode: HomeMode = HomeMode.PLAN,
    val sourceFilter: SourceFilter = SourceFilter.ALL,
    val pin: List<DpadDirection> = DpadDirection.DEFAULT_PIN,
    val dailyWatchLimitMinutes: Int = 30,
    val countAudioInLimit: Boolean = false,
    val elderQuickExtendEnabled: Boolean = true,
    val elderDailyMaxMinutes: Int = 30,
    val sleepStartHour: Int = -1,
    val sleepEndHour: Int = 7,
    val autoPlayNext: Boolean = true,
    val audioOffLoopPlaylist: Boolean = true,
    val resumePlaybackEnabled: Boolean = true,
    val customScanPaths: List<String> = emptyList(),
    val quarkCookie: String = "",
    val quarkNickname: String = "",
    val quarkMemberLabel: String = "",
    val quarkPreferredQuality: QuarkQuality = QuarkQuality.ORIGINAL,
    // v1.2.0+ Aerial wallpaper, App time windows, and FFALCON sleep/wake guard
    val wallpaperId: String = "bing_daily",
    val appTimeWindows: List<AppTimeWindow> = emptyList(),
    val hiddenAppPackages: Set<String> = emptySet(),
    val alwaysBlockedAppPackages: Set<String> = emptySet(),
    val guardEnabled: Boolean = true,
    val guardFilterHomeKey: Boolean = false
) {
    val isQuarkLoggedIn: Boolean get() = quarkCookie.isNotBlank()
}

class ParentalPrefs(private val context: Context) {
    private object Keys {
        val HOME_MODE = stringPreferencesKey("home_mode")
        val SOURCE_FILTER = stringPreferencesKey("source_filter")
        val PIN = stringPreferencesKey("pin_directions")
        val DAILY_LIMIT_MIN = intPreferencesKey("daily_watch_limit_minutes")
        val COUNT_AUDIO_IN_LIMIT = booleanPreferencesKey("count_audio_in_limit")
        val ELDER_QUICK_EXTEND = booleanPreferencesKey("elder_quick_extend_enabled")
        val ELDER_DAILY_MAX_MIN = intPreferencesKey("elder_daily_max_minutes")
        val SLEEP_START_HOUR = intPreferencesKey("sleep_start_hour")
        val SLEEP_END_HOUR = intPreferencesKey("sleep_end_hour")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val AUDIO_OFF_LOOP = booleanPreferencesKey("audio_off_loop")
        val RESUME_PLAYBACK = booleanPreferencesKey("resume_playback")
        val CUSTOM_SCAN_PATHS = stringPreferencesKey("custom_scan_paths")
        val QUARK_COOKIE = stringPreferencesKey("quark_cookie")
        val QUARK_NICKNAME = stringPreferencesKey("quark_nickname")
        val QUARK_MEMBER_LABEL = stringPreferencesKey("quark_member_label")
        val QUARK_QUALITY = stringPreferencesKey("quark_preferred_quality")
        val WALLPAPER_ID = stringPreferencesKey("wallpaper_id")
        val APP_TIME_WINDOWS_JSON = stringPreferencesKey("app_time_windows_json")
        val HIDDEN_APP_PKGS = stringPreferencesKey("hidden_app_packages")
        val ALWAYS_BLOCKED_APP_PKGS = stringPreferencesKey("always_blocked_app_packages")
        val GUARD_ENABLED = booleanPreferencesKey("guard_enabled")
        val GUARD_FILTER_HOME_KEY = booleanPreferencesKey("guard_filter_home_key")
    }

    val settingsFlow: Flow<ParentalSettings> = context.parentalDataStore.data.map { prefs ->
        val mode = when (prefs[Keys.HOME_MODE]) {
            HomeMode.FREE.name -> HomeMode.FREE
            else -> HomeMode.PLAN
        }
        val filter = runCatching {
            SourceFilter.valueOf(prefs[Keys.SOURCE_FILTER] ?: SourceFilter.ALL.name)
        }.getOrDefault(SourceFilter.ALL)

        val pin = prefs[Keys.PIN]?.let { DpadDirection.parsePin(it) } ?: DpadDirection.DEFAULT_PIN
        val paths = prefs[Keys.CUSTOM_SCAN_PATHS]
            ?.split("|")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?: emptyList()
        val hiddenPkgs = prefs[Keys.HIDDEN_APP_PKGS]?.let { raw ->
            raw.split(",")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        } ?: InstalledAppsCatalog.defaultHiddenNoisePackages
        val blockedPkgs = prefs[Keys.ALWAYS_BLOCKED_APP_PKGS]
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.toSet()
            ?: emptySet()

        ParentalSettings(
            homeMode = mode,
            sourceFilter = filter,
            pin = pin,
            dailyWatchLimitMinutes = (prefs[Keys.DAILY_LIMIT_MIN] ?: 30).coerceIn(5, 360),
            countAudioInLimit = prefs[Keys.COUNT_AUDIO_IN_LIMIT] ?: false,
            elderQuickExtendEnabled = prefs[Keys.ELDER_QUICK_EXTEND] ?: true,
            elderDailyMaxMinutes = (prefs[Keys.ELDER_DAILY_MAX_MIN] ?: 30).coerceIn(5, 180),
            sleepStartHour = prefs[Keys.SLEEP_START_HOUR] ?: -1,
            sleepEndHour = prefs[Keys.SLEEP_END_HOUR] ?: 7,
            autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            audioOffLoopPlaylist = prefs[Keys.AUDIO_OFF_LOOP] ?: true,
            resumePlaybackEnabled = prefs[Keys.RESUME_PLAYBACK] ?: true,
            customScanPaths = paths,
            quarkCookie = prefs[Keys.QUARK_COOKIE].orEmpty(),
            quarkNickname = prefs[Keys.QUARK_NICKNAME].orEmpty(),
            quarkMemberLabel = prefs[Keys.QUARK_MEMBER_LABEL].orEmpty(),
            quarkPreferredQuality = QuarkQuality.fromCode(prefs[Keys.QUARK_QUALITY]),
            wallpaperId = when (val rawWp = prefs[Keys.WALLPAPER_ID]) {
                null, "", "forest_mist", "warm_sunset", "starry_night", "aurora_calm", "ocean_moon", "amber_dusk" -> "bing_daily"
                else -> rawWp
            },
            appTimeWindows = AppSchedulePolicy.parseWindows(prefs[Keys.APP_TIME_WINDOWS_JSON]),
            hiddenAppPackages = hiddenPkgs,
            alwaysBlockedAppPackages = blockedPkgs,
            guardEnabled = prefs[Keys.GUARD_ENABLED] ?: true,
            guardFilterHomeKey = prefs[Keys.GUARD_FILTER_HOME_KEY] ?: false
        )
    }

    suspend fun getSettings(): ParentalSettings = settingsFlow.first()

    suspend fun setHomeMode(mode: HomeMode) {
        context.parentalDataStore.edit { it[Keys.HOME_MODE] = mode.name }
    }

    suspend fun setSourceFilter(filter: SourceFilter) {
        context.parentalDataStore.edit { it[Keys.SOURCE_FILTER] = filter.name }
    }

    suspend fun setPin(pin: List<DpadDirection>) {
        require(pin.size == 4) { "PIN must contain exactly 4 directions" }
        context.parentalDataStore.edit { it[Keys.PIN] = DpadDirection.serializePin(pin) }
    }

    suspend fun setDailyWatchLimitMinutes(minutes: Int) {
        context.parentalDataStore.edit { it[Keys.DAILY_LIMIT_MIN] = minutes.coerceIn(5, 360) }
    }

    suspend fun setCountAudioInLimit(enabled: Boolean) {
        context.parentalDataStore.edit { it[Keys.COUNT_AUDIO_IN_LIMIT] = enabled }
    }

    suspend fun setElderQuickExtend(enabled: Boolean, maxMinutes: Int? = null) {
        context.parentalDataStore.edit {
            it[Keys.ELDER_QUICK_EXTEND] = enabled
            if (maxMinutes != null) {
                it[Keys.ELDER_DAILY_MAX_MIN] = maxMinutes.coerceIn(5, 180)
            }
        }
    }

    suspend fun setSleepWindow(startHour: Int, endHour: Int) {
        context.parentalDataStore.edit {
            it[Keys.SLEEP_START_HOUR] = startHour
            it[Keys.SLEEP_END_HOUR] = endHour
        }
    }

    suspend fun setResumePlayback(enabled: Boolean) {
        context.parentalDataStore.edit { it[Keys.RESUME_PLAYBACK] = enabled }
    }

    suspend fun setCustomScanPaths(paths: List<String>) {
        context.parentalDataStore.edit {
            it[Keys.CUSTOM_SCAN_PATHS] = paths.map { p -> p.trim() }.filter { p -> p.isNotEmpty() }.joinToString("|")
        }
    }

    suspend fun saveQuarkSession(cookie: String, nickname: String, memberLabel: String) {
        context.parentalDataStore.edit {
            it[Keys.QUARK_COOKIE] = cookie.trim()
            it[Keys.QUARK_NICKNAME] = nickname
            it[Keys.QUARK_MEMBER_LABEL] = memberLabel
        }
    }

    suspend fun updateQuarkCookieOnly(cookie: String) {
        context.parentalDataStore.edit { it[Keys.QUARK_COOKIE] = cookie.trim() }
    }

    suspend fun clearQuarkSession() {
        context.parentalDataStore.edit {
            it[Keys.QUARK_COOKIE] = ""
            it[Keys.QUARK_NICKNAME] = ""
            it[Keys.QUARK_MEMBER_LABEL] = ""
        }
    }

    suspend fun setQuarkPreferredQuality(quality: QuarkQuality) {
        context.parentalDataStore.edit { it[Keys.QUARK_QUALITY] = quality.code }
    }

    suspend fun setWallpaperId(id: String) {
        context.parentalDataStore.edit { it[Keys.WALLPAPER_ID] = id }
    }

    suspend fun setAppTimeWindows(windows: List<AppTimeWindow>) {
        context.parentalDataStore.edit {
            it[Keys.APP_TIME_WINDOWS_JSON] = AppSchedulePolicy.serializeWindows(windows)
        }
    }

    suspend fun setHiddenAppPackages(packages: Set<String>) {
        context.parentalDataStore.edit {
            it[Keys.HIDDEN_APP_PKGS] = packages.joinToString(",")
        }
    }

    suspend fun setAlwaysBlockedAppPackages(packages: Set<String>) {
        context.parentalDataStore.edit {
            it[Keys.ALWAYS_BLOCKED_APP_PKGS] = packages.joinToString(",")
        }
    }

    suspend fun setGuardOptions(enabled: Boolean? = null, filterHomeKey: Boolean? = null) {
        context.parentalDataStore.edit {
            if (enabled != null) it[Keys.GUARD_ENABLED] = enabled
            if (filterHomeKey != null) it[Keys.GUARD_FILTER_HOME_KEY] = filterHomeKey
        }
    }
}
