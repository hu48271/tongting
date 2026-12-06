package com.tongting.tv.ui.player

import android.app.Activity
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import android.view.KeyEvent
import android.view.WindowManager
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tongting.tv.data.db.MediaEpisodeEntity
import com.tongting.tv.data.prefs.DpadDirection
import com.tongting.tv.data.prefs.QuarkQuality
import com.tongting.tv.domain.DateUtils
import com.tongting.tv.domain.QuotaSnapshot
import com.tongting.tv.domain.StatsRecorder
import com.tongting.tv.domain.quark.QuarkDriveClient
import com.tongting.tv.domain.quark.QuarkQualityOption
import com.tongting.tv.domain.quark.ResolvedPlayStream
import com.tongting.tv.ui.StatusPill
import com.tongting.tv.ui.TvActionButton
import com.tongting.tv.ui.lock.DpadLockDialog
import com.tongting.tv.ui.theme.TongTingColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private data class TrackChoice(
    val group: TrackGroup,
    val trackIndex: Int,
    val label: String
)

private val PLAYBACK_SPEEDS = listOf(0.75f, 1.0f, 1.25f, 1.5f)

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    queue: List<MediaEpisodeEntity>,
    startIndex: Int,
    startInAudioOffMode: Boolean,
    autoPlayNext: Boolean,
    audioOffLoopPlaylist: Boolean,
    resumePlaybackEnabled: Boolean,
    preferredQuarkQuality: QuarkQuality,
    expectedPin: List<DpadDirection>,
    quarkDriveClient: QuarkDriveClient,
    quota: QuotaSnapshot?,
    statsRecorder: StatsRecorder,
    onRegisterKeyHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onExit: () -> Unit,
    onTimeUp: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var currentIndex by remember { mutableIntStateOf(startIndex.coerceIn(0, queue.lastIndex)) }
    val currentEpisode = queue[currentIndex]

    var isAudioOff by remember { mutableStateOf(startInAudioOffMode || currentEpisode.isAudioOnly) }
    var showAudioOffHint by remember { mutableStateOf(true) }
    var showAudioOffExitPin by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(!isAudioOff) }
    var lastInteractionAt by remember { mutableLongStateOf(System.currentTimeMillis()) }

    var isPlaying by remember { mutableStateOf(false) }
    var isLoadingStream by remember { mutableStateOf(false) }
    var loadStatusText by remember { mutableStateOf("正在加载...") }
    var streamError by remember { mutableStateOf<String?>(null) }
    var bannerHint by remember { mutableStateOf<String?>(null) }

    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(currentEpisode.durationMs) }

    // Cloud stream & quality state
    var selectedQuality by remember { mutableStateOf(preferredQuarkQuality) }
    var resolvedStream by remember { mutableStateOf<ResolvedPlayStream?>(null) }
    var reloadTrigger by remember { mutableIntStateOf(0) }
    var pendingSeekOverrideMs by remember { mutableLongStateOf(-1L) }
    var autoRetryCount by remember { mutableIntStateOf(0) }

    // Playback speed, audio track, subtitle track state
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var audioTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var activeAudioIdx by remember { mutableIntStateOf(0) }
    var subtitleTracks by remember { mutableStateOf<List<TrackChoice>>(emptyList()) }
    var activeSubtitleIdx by remember { mutableIntStateOf(-1) } // -1 = disabled

    // Dual-track heartbeat buffers
    var pendingSeconds by remember { mutableIntStateOf(0) }
    var pendingModeAudio by remember { mutableStateOf(isAudioOff) }
    var completedMarkedForIndex by remember { mutableIntStateOf(-1) }

    val audioOffFocus = remember { FocusRequester() }
    val osdPlayPauseFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            playWhenReady = true
        }
    }

    fun showBanner(msg: String) {
        bannerHint = msg
    }

    LaunchedEffect(bannerHint) {
        if (bannerHint != null) {
            delay(3800L)
            bannerHint = null
        }
    }

    fun flushStats(episode: MediaEpisodeEntity, markCompleted: Boolean = false) {
        val sec = pendingSeconds
        val audioFlag = pendingModeAudio
        val pos = positionMs
        pendingSeconds = 0
        if (sec > 0 || markCompleted) {
            scope.launch {
                statsRecorder.recordHeartbeat(
                    episodeId = episode.id,
                    collectionId = episode.collectionId,
                    isAudioListenMode = audioFlag,
                    deltaSeconds = sec,
                    positionMs = pos,
                    markCompleted = markCompleted
                )
            }
        }
    }

    fun switchToIndex(newIdx: Int) {
        val clamped = newIdx.coerceIn(0, queue.lastIndex)
        if (clamped == currentIndex) return
        flushStats(queue[currentIndex])
        currentIndex = clamped
        completedMarkedForIndex = -1
        autoRetryCount = 0
        pendingSeekOverrideMs = -1L
        if (queue[clamped].isAudioOnly) {
            isAudioOff = true
        }
    }

    fun applyQualityOption(option: QuarkQualityOption, headers: Map<String, String>) {
        val resumeAt = exoPlayer.currentPosition.coerceAtLeast(0L)
        selectedQuality = option.quality
        resolvedStream = resolvedStream?.copy(
            primaryUrl = option.url,
            isHls = option.isHls,
            activeQuality = option.quality,
            activeQualityLabel = option.label
        )
        val dsFactory = OkHttpDataSource.Factory(quarkDriveClient.httpClient)
            .setDefaultRequestProperties(headers)
        val itemBuilder = MediaItem.Builder().setUri(option.url)
        if (option.isHls) itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
        val source = DefaultMediaSourceFactory(dsFactory).createMediaSource(itemBuilder.build())
        exoPlayer.setMediaSource(source, resumeAt)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        showBanner("📺 已切换清晰度：${option.label}")
    }

    fun cycleAudioTrack() {
        if (audioTracks.size <= 1) return
        val nextIdx = (activeAudioIdx + 1) % audioTracks.size
        val pick = audioTracks[nextIdx]
        val params = exoPlayer.trackSelectionParameters.buildUpon()
            .setOverrideForType(TrackSelectionOverride(pick.group, listOf(pick.trackIndex)))
            .build()
        exoPlayer.trackSelectionParameters = params
        activeAudioIdx = nextIdx
        showBanner("🗣 已切换音轨：${pick.label}")
    }

    fun cycleSubtitleTrack() {
        if (subtitleTracks.isEmpty()) return
        val nextIdx = if (activeSubtitleIdx + 1 >= subtitleTracks.size) -1 else activeSubtitleIdx + 1
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (nextIdx < 0) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            showBanner("💬 已关闭字幕")
        } else {
            val pick = subtitleTracks[nextIdx]
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(TrackSelectionOverride(pick.group, listOf(pick.trackIndex)))
            showBanner("💬 已切换字幕：${pick.label}")
        }
        exoPlayer.trackSelectionParameters = builder.build()
        activeSubtitleIdx = nextIdx
    }

    fun cyclePlaybackSpeed() {
        val idx = PLAYBACK_SPEEDS.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.05f }
        val next = PLAYBACK_SPEEDS[(idx + 1) % PLAYBACK_SPEEDS.size]
        playbackSpeed = next
        exoPlayer.setPlaybackSpeed(next)
        showBanner("⚡ 播放倍速：${next}x")
    }

    // Load current episode (local file OR dynamically resolved Quark Cloud Drive stream)
    LaunchedEffect(currentIndex, reloadTrigger) {
        val ep = queue[currentIndex]
        streamError = null
        resolvedStream = null
        audioTracks = emptyList()
        subtitleTracks = emptyList()
        activeAudioIdx = 0
        activeSubtitleIdx = -1
        durationMs = ep.durationMs

        val startPosMs = when {
            pendingSeekOverrideMs >= 0L -> pendingSeekOverrideMs.also { pendingSeekOverrideMs = -1L }
            resumePlaybackEnabled && ep.lastPositionMs > 10_000L &&
                (ep.durationMs <= 0L || ep.lastPositionMs < (ep.durationMs * 0.90).toLong()) -> {
                showBanner("⏩ 已自动续播至 ${DateUtils.formatMs(ep.lastPositionMs)}")
                ep.lastPositionMs
            }
            else -> 0L
        }

        if (!ep.isQuarkCloud) {
            isLoadingStream = false
            val file = File(ep.filePath)
            if (!file.exists()) {
                streamError = "本地文件不存在（请检查 U 盘是否插好）：${ep.title}"
                return@LaunchedEffect
            }
            val source = DefaultMediaSourceFactory(context)
                .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
            exoPlayer.setMediaSource(source, startPosMs)
            exoPlayer.setPlaybackSpeed(playbackSpeed)
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        } else {
            isLoadingStream = true
            loadStatusText = if (autoRetryCount > 0) {
                "☁️ 播放链接已过期，正在自动续签夸克直链..."
            } else {
                "☁️ 正在连接夸克会员高速通道..."
            }
            val result = quarkDriveClient.resolvePlayStream(
                cloudFid = ep.cloudFid!!,
                preferredQuality = selectedQuality,
                isAudioOnly = ep.isAudioOnly,
                isAudioOff = isAudioOff
            )
            isLoadingStream = false
            result.onSuccess { stream ->
                resolvedStream = stream
                if (stream.fallbackUsed) {
                    showBanner("☁️ 已自动切换为云端 ${stream.activeQualityLabel} 流畅播放")
                }
                val dsFactory = OkHttpDataSource.Factory(quarkDriveClient.httpClient)
                    .setDefaultRequestProperties(stream.headers)
                val itemBuilder = MediaItem.Builder().setUri(stream.primaryUrl)
                if (stream.isHls) {
                    itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                }
                val source = DefaultMediaSourceFactory(dsFactory).createMediaSource(itemBuilder.build())
                exoPlayer.setMediaSource(source, startPosMs)
                exoPlayer.setPlaybackSpeed(playbackSpeed)
                exoPlayer.prepare()
                exoPlayer.playWhenReady = true
            }.onFailure { err ->
                streamError = err.message ?: "无法获取夸克播放地址，请检查网络或重新扫码登录"
            }
        }
    }

    // Track Media3 playback state, embedded tracks, errors, and auto-next
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_BUFFERING && !isLoadingStream) {
                    loadStatusText = "正在缓冲..."
                }
                if (playbackState == Player.STATE_ENDED) {
                    val ep = queue[currentIndex]
                    val needComplete = completedMarkedForIndex != currentIndex
                    if (needComplete) completedMarkedForIndex = currentIndex
                    flushStats(ep, markCompleted = needComplete)

                    when {
                        currentIndex < queue.lastIndex && autoPlayNext -> {
                            switchToIndex(currentIndex + 1)
                        }
                        isAudioOff && audioOffLoopPlaylist && queue.isNotEmpty() -> {
                            if (queue.size == 1) {
                                exoPlayer.seekTo(0L)
                                exoPlayer.playWhenReady = true
                            } else {
                                switchToIndex(0)
                            }
                        }
                        else -> onExit()
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val foundAudio = mutableListOf<TrackChoice>()
                val foundSubs = mutableListOf<TrackChoice>()
                var selAudio = 0
                var selSub = -1

                for (group in tracks.groups) {
                    when (group.type) {
                        C.TRACK_TYPE_AUDIO -> {
                            for (i in 0 until group.length) {
                                if (!group.isTrackSupported(i)) continue
                                val fmt = group.getTrackFormat(i)
                                val label = formatTrackLabel(fmt.language, fmt.label, "音轨 ${foundAudio.size + 1}")
                                if (group.isTrackSelected(i)) selAudio = foundAudio.size
                                foundAudio += TrackChoice(group.mediaTrackGroup, i, label)
                            }
                        }
                        C.TRACK_TYPE_TEXT -> {
                            for (i in 0 until group.length) {
                                if (!group.isTrackSupported(i)) continue
                                val fmt = group.getTrackFormat(i)
                                val label = formatTrackLabel(fmt.language, fmt.label, "字幕 ${foundSubs.size + 1}")
                                if (group.isTrackSelected(i)) selSub = foundSubs.size
                                foundSubs += TrackChoice(group.mediaTrackGroup, i, label)
                            }
                        }
                    }
                }
                audioTracks = foundAudio
                activeAudioIdx = selAudio.coerceIn(0, (foundAudio.size - 1).coerceAtLeast(0))
                subtitleTracks = foundSubs
                activeSubtitleIdx = selSub
            }

            override fun onPlayerError(error: PlaybackException) {
                val ep = queue[currentIndex]
                // Auto-heal expired Quark URLs (HTTP 403/410) or transient network errors
                if (ep.isQuarkCloud && autoRetryCount < 2) {
                    autoRetryCount += 1
                    pendingSeekOverrideMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                    // On second retry, fall back from ORIGINAL to SUPER HLS automatically
                    if (autoRetryCount == 2 && selectedQuality == QuarkQuality.ORIGINAL) {
                        selectedQuality = QuarkQuality.SUPER
                    }
                    reloadTrigger += 1
                } else {
                    streamError = "播放遇到问题（${error.errorCodeName}），可点下方重试或切换画质"
                }
            }
        }
        exoPlayer.addListener(listener)

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "TongTingTV:AudioOffWakeLock")
        runCatching { wakeLock?.acquire(4 * 60 * 60 * 1000L) }
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        onDispose {
            flushStats(queue[currentIndex])
            exoPlayer.removeListener(listener)
            exoPlayer.release()
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.window?.attributes = activity?.window?.attributes?.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
    }

    // Register Activity-level hardware remote key handler so Back / Menu / D-pad NEVER get lost
    // even when OSD auto-hides or PlayerView is visible!
    DisposableEffect(Unit) {
        val keyHandler: (KeyEvent) -> Boolean = { ev ->
            val keyCode = ev.keyCode
            val isDown = ev.action == KeyEvent.ACTION_DOWN
            val isUp = ev.action == KeyEvent.ACTION_UP

            // Always let volume & mute keys pass straight through to the TV system
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ||
                keyCode == KeyEvent.KEYCODE_VOLUME_MUTE
            ) {
                false
            } else if (isAudioOff) {
                // When the blind 4-direction PIN dialog is open, let Compose DpadLockDialog handle all D-pad & Back keys!
                if (showAudioOffExitPin) {
                    false
                } else {
                    // Pure-black screen-off audio listening blind controls
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                            if (isDown && currentIndex > 0) switchToIndex(currentIndex - 1)
                            if (isDown) showAudioOffHint = true
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_NEXT -> {
                            if (isDown && currentIndex < queue.lastIndex) switchToIndex(currentIndex + 1)
                            if (isDown) showAudioOffHint = true
                            true
                        }
                        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                            if (isDown) {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                            true
                        }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_INFO,
                        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                            // Require parent 4-direction blind PIN before waking screen or exiting audio-off mode!
                            if (isDown) {
                                showAudioOffExitPin = true
                            }
                            true
                        }
                        else -> isDown || isUp
                    }
                }
            } else {
                // Normal video playback mode
                lastInteractionAt = System.currentTimeMillis()
                when (keyCode) {
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                        if (isDown) {
                            if (showControls && streamError == null) {
                                showControls = false
                                showBanner("再按一次【返回键】退出播放")
                            } else {
                                flushStats(queue[currentIndex])
                                onExit()
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_INFO -> {
                        if (isDown) {
                            isAudioOff = true
                        }
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (isDown) {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            showControls = true
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
                    KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!showControls && streamError == null) {
                            // Wake OSD cleanly on first key press instead of getting dropped!
                            if (isDown) {
                                showControls = true
                            }
                            true
                        } else {
                            // OSD is visible: let Compose move focus & activate focused OSD buttons!
                            false
                        }
                    }
                    else -> false
                }
            }
        }
        onRegisterKeyHandler(keyHandler)
        onDispose { onRegisterKeyHandler(null) }
    }

    // Focus Play/Pause button cleanly whenever OSD pops up, or Retry button on error
    LaunchedEffect(showControls, isAudioOff, streamError) {
        if (!isAudioOff && streamError != null) {
            delay(60L)
            runCatching { errorRetryFocus.requestFocus() }
        } else if (showControls && !isAudioOff) {
            delay(60L)
            runCatching { osdPlayPauseFocus.requestFocus() }
        }
    }

    // Adjust screen brightness when toggling screen-off audio listening ("一键关屏熏听")
    LaunchedEffect(isAudioOff) {
        if (pendingModeAudio != isAudioOff) {
            flushStats(queue[currentIndex])
            pendingModeAudio = isAudioOff
        }

        val win = activity?.window
        if (win != null) {
            val lp = win.attributes
            lp.screenBrightness = if (isAudioOff) 0.01f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            win.attributes = lp
        }

        if (isAudioOff) {
            showControls = false
            showAudioOffHint = true
            runCatching { audioOffFocus.requestFocus() }
            delay(5000L)
            showAudioOffHint = false
        } else {
            showControls = true
            lastInteractionAt = System.currentTimeMillis()
        }
    }

    // Auto-hide video OSD after 5s of inactivity
    LaunchedEffect(showControls, lastInteractionAt, isAudioOff) {
        if (showControls && !isAudioOff) {
            delay(5000L)
            if (System.currentTimeMillis() - lastInteractionAt >= 4800L && isPlaying && streamError == null) {
                showControls = false
            }
        }
    }

    // 1-second playback ticker: progress UI, 80% completion check, 10s heartbeat commit
    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(1000L)
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val dur = exoPlayer.duration
            if (dur > 0L) durationMs = dur

            if (exoPlayer.isPlaying) {
                pendingModeAudio = isAudioOff
                pendingSeconds += 1

                val reached80Pct = durationMs > 10_000L && positionMs >= (durationMs * 0.80).toLong()
                if (reached80Pct && completedMarkedForIndex != currentIndex) {
                    completedMarkedForIndex = currentIndex
                    flushStats(queue[currentIndex], markCompleted = true)
                } else if (pendingSeconds >= 10) {
                    flushStats(queue[currentIndex])
                }
            }
        }
    }

    // Enforce daily watch quota in real time
    LaunchedEffect(quota?.shouldLockVideo, isAudioOff, quota?.countAudioInLimit, quota?.isInSleepWindow) {
        if (quota != null) {
            val blocked = when {
                quota.isInSleepWindow -> true
                quota.isTimeUp && (!isAudioOff || quota.countAudioInLimit) -> true
                else -> false
            }
            if (blocked) {
                exoPlayer.pause()
                flushStats(queue[currentIndex])
                onTimeUp()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Video rendering surface (detached in audio-off mode; non-focusable so it never steals D-pad focus!)
        if (!isAudioOff) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        player = exoPlayer
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) {
                        view.player = exoPlayer
                    }
                },
                onRelease = { view ->
                    view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Loading / Buffering overlay for cloud streaming
        if (!isAudioOff && isLoadingStream && streamError == null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)),
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(18.dp), color = TongTingColors.Surface) {
                    Row(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = TongTingColors.WarmAmber)
                        Text(loadStatusText, color = TongTingColors.TextPrimary, fontSize = 18.sp)
                    }
                }
            }
        }

        // Error card with one-click retry & quality fallback
        if (!isAudioOff && streamError != null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xCC0B111E)),
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(20.dp), color = TongTingColors.Surface) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("播放未能启动", color = TongTingColors.DangerRed, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Text(streamError.orEmpty(), color = TongTingColors.TextSecondary, fontSize = 15.sp)
                        Spacer(Modifier.height(22.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            TvActionButton(
                                text = "🔄 重试播放",
                                accent = true,
                                modifier = Modifier.focusRequester(errorRetryFocus),
                                onClick = {
                                    autoRetryCount = 0
                                    reloadTrigger += 1
                                }
                            )
                            if (currentEpisode.isQuarkCloud && selectedQuality == QuarkQuality.ORIGINAL) {
                                TvActionButton(
                                    text = "📺 改用云端超清播放",
                                    teal = true,
                                    onClick = {
                                        selectedQuality = QuarkQuality.SUPER
                                        autoRetryCount = 0
                                        reloadTrigger += 1
                                    }
                                )
                            }
                            TvActionButton(text = "← 返回", onClick = {
                                flushStats(currentEpisode)
                                onExit()
                            })
                        }
                    }
                }
            }
        }

        // Top-center subtle feedback banner (resume / speed / quality / track)
        AnimatedVisibility(
            visible = !isAudioOff && bannerHint != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)
        ) {
            StatusPill(
                text = bannerHint.orEmpty(),
                backgroundColor = Color(0xD91E293B),
                textColor = TongTingColors.WarmAmber,
                horizontalPadding = 16.dp
            )
        }

        // Gentle warning badge when <= 2 min remaining
        if (!isAudioOff && quota != null && quota.remainingSeconds in 1..120) {
            StatusPill(
                text = "⏰ 护眼提醒：今日观影还剩 ${DateUtils.formatClockMmSs(quota.remainingSeconds)}",
                backgroundColor = Color(0xCC7C2D12),
                textColor = Color(0xFFFDE68A),
                modifier = Modifier.align(Alignment.TopEnd).padding(28.dp)
            )
        }

        // Video OSD Control Overlay
        AnimatedVisibility(
            visible = !isAudioOff && showControls && streamError == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0xC0000000), Color.Transparent, Color(0xE0000000))
                        )
                    )
                    .padding(32.dp)
            ) {
                // Top title & one-click Audio-Off switch
                Row(
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (currentEpisode.isQuarkCloud) {
                                StatusPill(
                                    text = "☁️ 夸克 · ${resolvedStream?.activeQualityLabel ?: selectedQuality.label}",
                                    backgroundColor = Color(0xCC1E3A5F),
                                    textColor = Color(0xFF7DD3FC)
                                )
                            }
                            Text(
                                text = currentEpisode.title,
                                color = Color.White,
                                fontSize = 23.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "第 ${currentIndex + 1} / ${queue.size} 集 · 按【菜单键】或【0键】秒切关屏熏听",
                            color = Color(0xFFCBD5E1),
                            fontSize = 13.sp
                        )
                    }

                    TvActionButton(
                        text = "🎧 一键关屏熏听",
                        teal = true,
                        fontSize = 16.sp,
                        onClick = { isAudioOff = true }
                    )
                }

                // Bottom playback bar + advanced controls
                Column(modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.fillMaxWidth().height(7.dp),
                        color = TongTingColors.WarmAmber,
                        trackColor = Color(0x66FFFFFF)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(DateUtils.formatMs(positionMs), color = Color.White, fontSize = 14.sp)
                        Text(DateUtils.formatMs(durationMs), color = Color(0xFFCBD5E1), fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(14.dp))

                    // Row 1: Transport controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvActionButton(
                            text = "← 退出",
                            padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            onClick = {
                                flushStats(currentEpisode)
                                onExit()
                            }
                        )
                        TvActionButton(
                            text = "⏮ 上一集",
                            enabled = currentIndex > 0,
                            padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                switchToIndex(currentIndex - 1)
                            }
                        )
                        TvActionButton(
                            text = if (isPlaying) "⏸ 暂停" else "▶ 继续",
                            accent = true,
                            padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            modifier = Modifier.focusRequester(osdPlayPauseFocus),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                            }
                        )
                        TvActionButton(
                            text = "⏭ 下一集",
                            enabled = currentIndex < queue.lastIndex,
                            padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                switchToIndex(currentIndex + 1)
                            }
                        )
                        TvActionButton(
                            text = "⏪ -15s",
                            padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                exoPlayer.seekTo((exoPlayer.currentPosition - 15_000L).coerceAtLeast(0L))
                            }
                        )
                        TvActionButton(
                            text = "⏩ +15s",
                            padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                exoPlayer.seekTo(exoPlayer.currentPosition + 15_000L)
                            }
                        )
                        TvActionButton(
                            text = "⟲ 从头播",
                            padding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                exoPlayer.seekTo(0L)
                                showBanner("已从头开始播放")
                            }
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    // Row 2: Quality, Audio Track, Subtitle, Speed
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val stream = resolvedStream
                        if (stream != null && stream.availableQualities.size > 1) {
                            TvActionButton(
                                text = "📺 画质：${stream.activeQualityLabel}",
                                fontSize = 14.sp,
                                padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                onClick = {
                                    lastInteractionAt = System.currentTimeMillis()
                                    val opts = stream.availableQualities
                                    val cur = opts.indexOfFirst { it.quality == stream.activeQuality }
                                    val next = opts[(cur + 1) % opts.size]
                                    applyQualityOption(next, stream.headers)
                                }
                            )
                        }

                        if (audioTracks.size > 1) {
                            val label = audioTracks.getOrNull(activeAudioIdx)?.label ?: "默认"
                            TvActionButton(
                                text = "🗣 音轨：$label",
                                fontSize = 14.sp,
                                padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                onClick = {
                                    lastInteractionAt = System.currentTimeMillis()
                                    cycleAudioTrack()
                                }
                            )
                        }

                        if (subtitleTracks.isNotEmpty()) {
                            val subLabel = if (activeSubtitleIdx < 0) "关闭" else (subtitleTracks.getOrNull(activeSubtitleIdx)?.label ?: "开启")
                            TvActionButton(
                                text = "💬 字幕：$subLabel",
                                fontSize = 14.sp,
                                padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                onClick = {
                                    lastInteractionAt = System.currentTimeMillis()
                                    cycleSubtitleTrack()
                                }
                            )
                        }

                        TvActionButton(
                            text = "⚡ 倍速：${playbackSpeed}x",
                            fontSize = 14.sp,
                            padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            onClick = {
                                lastInteractionAt = System.currentTimeMillis()
                                cyclePlaybackSpeed()
                            }
                        )
                    }
                }
            }
        }

        // Pure-black Screen-Off Listening Overlay ("一键关屏熏听，磨耳朵不伤眼")
        if (isAudioOff) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .focusRequester(audioOffFocus)
                    .focusable(),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = showAudioOffHint,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF0A0D12)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 36.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = if (currentEpisode.isQuarkCloud) "🎧 夸克云端熏听中 · 磨耳朵不伤眼" else "🎧 关屏熏听中 · 磨耳朵不伤眼",
                                color = Color(0xFF4B5563),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "正在播放：${currentEpisode.title}（${currentIndex + 1}/${queue.size}）",
                                color = Color(0xFF374151),
                                fontSize = 15.sp
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "5秒后进入纯黑省电 · 【确认/返回键】需密码亮屏 · 【左右键】切集 · 【音量键】调声",
                                color = Color(0xFF374151),
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Blind 4-direction PIN gate before exiting Screen-Off Audio Listening
        if (isAudioOff && showAudioOffExitPin) {
            DpadLockDialog(
                expectedPin = expectedPin,
                title = "退出关屏熏听",
                subtitle = "请用遥控器【上 / 下 / 左 / 右】盲按 4 位家长密码（按返回键继续黑屏熏听）",
                onUnlocked = {
                    showAudioOffExitPin = false
                    if (queue[currentIndex].isAudioOnly) {
                        flushStats(queue[currentIndex])
                        onExit()
                    } else {
                        isAudioOff = false
                    }
                },
                onDismiss = {
                    showAudioOffExitPin = false
                    runCatching { audioOffFocus.requestFocus() }
                }
            )
        }
    }
}

private fun formatTrackLabel(lang: String?, rawLabel: String?, fallback: String): String {
    val cleanLabel = rawLabel?.trim().orEmpty()
    val langCode = lang?.lowercase(Locale.ROOT)?.trim().orEmpty()
    val friendlyLang = when {
        langCode.startsWith("en") -> "英语"
        langCode.startsWith("zh") || langCode == "chi" || langCode == "zho" -> "中文"
        langCode.startsWith("ja") || langCode == "jpn" -> "日语"
        langCode.isNotEmpty() && langCode != "und" -> langCode.uppercase(Locale.ROOT)
        else -> ""
    }
    return when {
        friendlyLang.isNotEmpty() && cleanLabel.isNotEmpty() && !cleanLabel.equals(langCode, true) -> "$friendlyLang($cleanLabel)"
        friendlyLang.isNotEmpty() -> friendlyLang
        cleanLabel.isNotEmpty() -> cleanLabel
        else -> fallback
    }
}
