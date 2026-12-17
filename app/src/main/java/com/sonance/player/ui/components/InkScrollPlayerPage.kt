package com.sonance.player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.zIndex
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.InkLyricVariant
import com.sonance.player.data.InkPaperTheme
import com.sonance.player.data.InkSwitchMotion
import com.sonance.player.data.InkTabletLyricAlign
import com.sonance.player.data.LyricLine
import com.sonance.player.data.Lyrics
import com.sonance.player.data.LyricsRepository
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Prefs
import com.sonance.player.data.Song
import com.sonance.player.data.formatDuration
import com.sonance.player.data.indexAt
import com.sonance.player.data.poeticTimeOfDayLabel
import com.sonance.player.playback.PlayMode
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalSkin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 「宣纸诗画」播放主界面（[com.sonance.player.data.PlayerLayoutStyle.INK_SCROLL]）：
 * - 全屏生宣素笺 / 磁青洒金底纹 + 底部活水国画远山（切歌 520ms 矿物色渐染、暂停 0.8s 惯性风停入画）；
 * - 装裱圆角画芯封面 + 极简金边 Hi-Res 小印；
 * - 题跋歌名 + 朱砂落印收藏动画 + 2 行润墨内嵌歌词（点击直达全屏宣纸诗笺）；
 * - 古琴拨弦游丝进度条 + 滴墨涟漪主播放钮 + 偶发飞鸟/暗金流星彩蛋。
 */
@Composable
internal fun InkScrollPlayerPage(
    song: Song,
    isFavorite: Boolean,
    showDownloadButton: Boolean,
    isDownloading: Boolean,
    isDownloaded: Boolean,
    onDownload: () -> Unit,
    positionMsProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    controlsPlaying: Boolean,
    playMode: PlayMode,
    onToggleFavorite: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    onOpenCover: () -> Unit,
    onOpenArtist: ((String) -> Unit)?,
    playbackSpeed: Float = 1f,
    onSetSpeed: (Float) -> Unit = {},
    abLoopStartMs: Long = -1L,
    abLoopEndMs: Long = -1L,
    onToggleAbLoop: () -> Unit = {},
    prefs: Prefs,
    streamQuality: String?,
    hiResBadgeEnabled: Boolean,
    hiResBadgeSize: com.sonance.player.ui.theme.HiResBadgeSize = com.sonance.player.ui.theme.HiResBadgeSize.MEDIUM,
    inkSwitchMotion: InkSwitchMotion = InkSwitchMotion.SCROLL_MIST,
    activeSwitch: ButtonSwitchState? = null,
    switchProgress: () -> Float = { 1f },
    prevKickPx: () -> Float = { 0f },
    nextKickPx: () -> Float = { 0f },
    playButtonPaletteProvider: (() -> PlayButtonPalette)? = null,
    onCoverBounds: (Rect) -> Unit = {}
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    var showInlineLyrics by remember { mutableStateOf(prefs.inkPlayerShowLyrics) }
    val coverLyricFontSp by rememberPlayerCoverLyricFontSp(prefs)
    var tabletLyricAlign by rememberInkTabletLyricAlign(prefs)

    // 加载高清封面并后台提取封面色带，映射为国画矿物色盘：
    // 首帧同步命中 activeSwitch 内存快照或 ArtworkLoader RAM 缓存，彻底消除快速连切落定到目标页时
    // 因 activeSwitch 已置空而出现的 1 帧空占位（闪一下）问题。
    val coverKey = remember(song.title, song.artist) { OnlineCover.keyOf(song.title, song.artist) }
    val syncPeekedArt = remember(song.id, song.albumId, song.uri, coverKey, activeSwitch?.toBitmap) {
        activeSwitch?.toBitmap
            ?: ArtworkLoader.peekSelected(song.albumId, 512, song.uri, song.id)
            ?: ArtworkLoader.peekSelected(song.albumId, 900, song.uri, song.id)
            ?: ArtworkLoader.online(song.id)
            ?: ArtworkLoader.peekAny(song.albumId, 512, song.uri, coverKey)
            ?: ArtworkLoader.peekAny(song.albumId, 900, song.uri, coverKey)
    }
    var art by remember(song.id) { mutableStateOf<ImageBitmap?>(syncPeekedArt) }
    var artBands by remember(song.id) { mutableStateOf<List<Color>?>(null) }
    LaunchedEffect(song.albumId, song.id, song.title, song.artist) {
        val loaded = ArtworkLoader.load(
            context = context,
            albumId = song.albumId,
            sizePx = 512,
            sourceUri = song.uri,
            coverKey = coverKey
        ) ?: ArtworkLoader.online(song.id)
        if (loaded != null) {
            art = loaded
        }
        val forPalette = loaded ?: art ?: syncPeekedArt
        artBands = if (forPalette == null) null else withContext(Dispatchers.Default) {
            artBandColors(forPalette)
        }
    }
    val resolvedArt = art ?: syncPeekedArt
    val qualityBadge = rememberAudioQualityBadge(song = song, streamQuality = streamQuality)
    val displayedBadge = rememberEffectiveQualityBadge(
        song = song,
        streamQuality = streamQuality,
        forceGoldBadge = hiResBadgeEnabled
    )

    val targetPalette = remember(prefs.lyricsInkPaper, skin, artBands) {
        resolveInkPoemPalette(prefs.lyricsInkPaper, skin, artBands, InkLyricVariant.SCROLL)
    }
    // 矿物色渐染切歌：520ms 柔和晕染过渡
    val colorSpec = remember { tween<Color>(520, easing = FastOutSlowInEasing) }
    val animAccent by animateColorAsState(targetPalette.accentLine, colorSpec, label = "inkAccent")
    val animWashFar by animateColorAsState(targetPalette.washFar, colorSpec, label = "inkWashFar")
    val animWashMid by animateColorAsState(targetPalette.washMid, colorSpec, label = "inkWashMid")
    val animWashNear by animateColorAsState(targetPalette.washNear, colorSpec, label = "inkWashNear")
    val palette = remember(targetPalette, animAccent, animWashFar, animWashMid, animWashNear) {
        targetPalette.copy(
            accentLine = animAccent,
            washFar = animWashFar,
            washMid = animWashMid,
            washNear = animWashNear
        )
    }

    val motion = rememberInkMotion(isPlaying = isPlaying, fps = 15)
    val mountainPaths = remember { List(3) { Path() } }
    val flecks = remember {
        val rng = Random(20260707)
        List(38) {
            Triple(
                Offset(rng.nextFloat(), rng.nextFloat()),
                0.9f + rng.nextFloat() * 1.8f,
                Pair(rng.nextFloat() * (PI.toFloat() * 2f), 0.65f + rng.nextFloat() * 1.3f)
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        val isTabletLandscape = isLandscape && maxWidth >= 760.dp && maxHeight >= 520.dp
        val mtnHeightDp = if (isTabletLandscape) {
            (maxHeight * 0.185f).coerceIn(132.dp, 162.dp)
        } else {
            (maxHeight * 0.28f).coerceIn(148.dp, 230.dp)
        }

        // 1A) 夜间细碎洒金微闪（仅夜间才挂载整屏 Canvas，日间 0 全屏重绘）
        if (palette.isNight) {
            Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
                val t = motion.floatValue
                flecks.forEach { (pos, sz, phaseSpeed) ->
                    val alpha = 0.12f + 0.28f * (0.5f + 0.5f * sin(t * phaseSpeed.second + phaseSpeed.first))
                    val px = pos.x * size.width
                    val py = pos.y * size.height
                    val s = sz.dp.toPx()
                    rotate(phaseSpeed.first * 28f, pivot = Offset(px, py)) {
                        drawRect(
                            color = Color(0xFFEEC67A).copy(alpha = alpha),
                            topLeft = Offset(px - s * 0.5f, py - s * 0.4f),
                            size = Size(s, s * 0.8f)
                        )
                    }
                }
            }
        }

        // 1B) 底部三层活水远山：收缩至实际所在的底部 148~230dp 区域 + 独立 graphicsLayer 隔离脏区
        Canvas(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(mtnHeightDp)
                .graphicsLayer()
                .clearAndSetSemantics { }
        ) {
            val t = motion.floatValue
            val mtnH = size.height
            val w = size.width
            val cols = arrayOf(palette.washFar, palette.washMid, palette.washNear)
            val alphas = when {
                palette.isNight -> floatArrayOf(0.36f, 0.48f, 0.62f)
                isTabletLandscape -> floatArrayOf(0.13f, 0.20f, 0.27f)
                else -> floatArrayOf(0.18f, 0.26f, 0.34f)
            }
            val bases = floatArrayOf(mtnH * 0.44f, mtnH * 0.62f, mtnH * 0.78f)
            val amps = floatArrayOf(16.dp.toPx(), 13.dp.toPx(), 10.dp.toPx())
            val freqs = floatArrayOf(0.0085f, 0.0115f, 0.0145f)
            val speeds = floatArrayOf(0.20f, -0.16f, 0.12f)
            val step = (w / 36f).coerceAtLeast(10f)
            for (idx in 0..2) {
                val base = bases[idx]
                val amp = amps[idx]
                val freq = freqs[idx]
                val speed = speeds[idx]
                val path = mountainPaths[idx]
                path.reset()
                path.moveTo(0f, mtnH)
                var x = 0f
                while (x <= w + step) {
                    val cx = x.coerceAtMost(w)
                    val py = base -
                        sin(cx * freq + t * speed + idx * 1.6f) * amp -
                        cos(cx * freq * 0.5f - t * speed * 0.5f) * (amp * 0.45f)
                    path.lineTo(cx, py)
                    x += step
                }
                path.lineTo(w, mtnH)
                path.close()
                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colors = listOf(cols[idx].copy(alpha = alphas[idx]), Color.Transparent),
                        startY = (base - amp * 1.5f).coerceAtLeast(0f),
                        endY = mtnH
                    )
                )
            }
        }

        // 2) 偶发氛围彩蛋：日间飞鸟掠山 / 夜间暗金流星
        InkAmbientEasterEgg(
            isNight = palette.isNight,
            isPlaying = isPlaying,
            accentColor = palette.accentLine,
            modifier = Modifier.fillMaxSize()
        )

        // 3) 内容布局：横屏双栏电子画卷 / 竖屏经典三段诗画
        val inkInlineSkin = remember(skin, palette) {
            skin.copy(
                isLight = !palette.isNight,
                bg = palette.paperMid,
                text = palette.inkCurrent,
                textDim = palette.inkSub,
                textMuted = palette.inkUnsung,
                accent = palette.accentLine
            )
        }

        if (isTabletLandscape) {
            // 平板大屏横版专属「宣纸画卷」布局（完全独立于手机竖屏与手机横屏）：
            // - 展开歌词：左 43% 居中画芯与等宽控件轴线 + 乌丝栏极细竖线 + 右 57% 无框宣纸诗笺滚轴（支持「左齐 / 居中」即时切换）；
            // - 收起歌词：优雅退回画卷正中单栏静赏，绝不整屏拉伸。
            val horizPad = (maxWidth * 0.045f).coerceIn(42.dp, 64.dp)
            val colophonQuality = qualityBadge?.detailLabel
            val availH = maxHeight

            AnimatedContent(
                targetState = showInlineLyrics,
                transitionSpec = {
                    fadeIn(tween(260, easing = FastOutSlowInEasing))
                        .togetherWith(fadeOut(tween(180, easing = FastOutSlowInEasing)))
                },
                label = "inkTabletLayoutMode",
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(start = horizPad, end = horizPad, top = 6.dp, bottom = 40.dp)
            ) { lyricsVisible ->
                if (lyricsVisible) {
                    val coverSize = (availH * 0.42f).coerceIn(244.dp, 354.dp)
                    val axisWidth = (coverSize + 38.dp).coerceIn(282.dp, 396.dp)
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(0.43f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            InkScrollHeaderMotif(
                                palette = palette,
                                modifier = Modifier.padding(bottom = 16.dp)
                            )
                            InkMountedCover(
                                art = resolvedArt,
                                palette = palette,
                                qualityBadge = displayedBadge,
                                badgeSize = hiResBadgeSize,
                                inkSwitchMotion = inkSwitchMotion,
                                activeSwitch = activeSwitch,
                                switchProgress = switchProgress,
                                onOpenCover = onOpenCover,
                                onCoverBounds = onCoverBounds,
                                modifier = Modifier.size(coverSize)
                            )
                            Spacer(Modifier.height(22.dp))
                            Box(Modifier.width(axisWidth)) {
                                InkTitleAndActions(
                                    song = song,
                                    palette = palette,
                                    isFavorite = isFavorite,
                                    showInlineLyrics = showInlineLyrics,
                                    showDownloadButton = showDownloadButton,
                                    isDownloading = isDownloading,
                                    isDownloaded = isDownloaded,
                                    onDownload = onDownload,
                                    onToggleFavorite = onToggleFavorite,
                                    onToggleLyrics = {
                                        showInlineLyrics = !showInlineLyrics
                                        prefs.inkPlayerShowLyrics = showInlineLyrics
                                    },
                                    onOpenArtist = onOpenArtist,
                                    inkSwitchMotion = inkSwitchMotion,
                                    activeSwitch = activeSwitch,
                                    switchProgress = switchProgress,
                                    titleFontSizeSp = 23f,
                                    artistFontSizeSp = 13.5f
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Box(Modifier.width(axisWidth)) {
                                PluckedSilkProgressBar(
                                    positionMsProvider = positionMsProvider,
                                    durationMs = durationMs,
                                    palette = palette,
                                    onSeek = onSeek,
                                    playbackSpeed = playbackSpeed,
                                    onSetSpeed = onSetSpeed,
                                    abLoopStartMs = abLoopStartMs,
                                    abLoopEndMs = abLoopEndMs,
                                    onToggleAbLoop = onToggleAbLoop
                                )
                            }
                            Spacer(Modifier.height(14.dp))
                            Box(Modifier.width(axisWidth)) {
                                InkPlaybackControls(
                                    isPlaying = controlsPlaying,
                                    playMode = playMode,
                                    palette = palette,
                                    prefs = prefs,
                                    playButtonPaletteProvider = playButtonPaletteProvider,
                                    onCyclePlayMode = onCyclePlayMode,
                                    onPrev = onPrev,
                                    onPlayPause = onPlayPause,
                                    onNext = onNext,
                                    onOpenQueue = onOpenQueue,
                                    prevTranslationX = prevKickPx,
                                    nextTranslationX = nextKickPx
                                )
                            }
                        }

                        // 中缝乌丝栏极细笔线（取代生硬圆角矩形外框）
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 24.dp)
                                .width(0.8.dp)
                                .fillMaxHeight(0.72f)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color.Transparent,
                                            palette.inkBorder,
                                            palette.inkBorder,
                                            Color.Transparent
                                        )
                                    )
                                )
                        )

                        // 右栏：平板专属宣纸诗笺滚轴歌词（独立切换「左齐 / 居中」，不影响手机三种全屏模式）
                        InkTabletScrollLyrics(
                            song = song,
                            positionMsProvider = positionMsProvider,
                            durationMs = durationMs,
                            isPlaying = isPlaying,
                            prefs = prefs,
                            hiResLabel = colophonQuality,
                            palette = palette,
                            align = tabletLyricAlign,
                            onChangeAlign = { next ->
                                tabletLyricAlign = next
                                prefs.inkTabletLyricAlign = next
                            },
                            onSeek = onSeek,
                            onOpenFullLyrics = onOpenLyrics,
                            modifier = Modifier
                                .weight(0.57f)
                                .fillMaxHeight()
                        )
                    }
                } else {
                    // 隐藏歌词时优雅居中单栏静赏，保持书画留白比例
                    val coverSize = (availH * 0.44f).coerceIn(260.dp, 376.dp)
                    val axisWidth = (coverSize + 44.dp).coerceIn(304.dp, 420.dp)
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        InkScrollHeaderMotif(
                            palette = palette,
                            modifier = Modifier.padding(bottom = 14.dp)
                        )
                        InkMountedCover(
                            art = resolvedArt,
                            palette = palette,
                            qualityBadge = displayedBadge,
                            badgeSize = hiResBadgeSize,
                            inkSwitchMotion = inkSwitchMotion,
                            activeSwitch = activeSwitch,
                            switchProgress = switchProgress,
                            onOpenCover = onOpenCover,
                            onCoverBounds = onCoverBounds,
                            modifier = Modifier.size(coverSize)
                        )
                        Spacer(Modifier.height(14.dp))
                        InkNoLyricsColophon(
                            song = song,
                            durationMs = durationMs,
                            hiResLabel = colophonQuality,
                            palette = palette,
                            modifier = Modifier.width(axisWidth)
                        )
                        Spacer(Modifier.height(18.dp))
                        Box(Modifier.width(axisWidth)) {
                            InkTitleAndActions(
                                song = song,
                                palette = palette,
                                isFavorite = isFavorite,
                                showInlineLyrics = showInlineLyrics,
                                showDownloadButton = showDownloadButton,
                                isDownloading = isDownloading,
                                isDownloaded = isDownloaded,
                                onDownload = onDownload,
                                onToggleFavorite = onToggleFavorite,
                                onToggleLyrics = {
                                    showInlineLyrics = !showInlineLyrics
                                    prefs.inkPlayerShowLyrics = showInlineLyrics
                                },
                                onOpenArtist = onOpenArtist,
                                inkSwitchMotion = inkSwitchMotion,
                                activeSwitch = activeSwitch,
                                switchProgress = switchProgress,
                                titleFontSizeSp = 23f,
                                artistFontSizeSp = 13.5f
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.width(axisWidth)) {
                            PluckedSilkProgressBar(
                                positionMsProvider = positionMsProvider,
                                durationMs = durationMs,
                                palette = palette,
                                onSeek = onSeek,
                                playbackSpeed = playbackSpeed,
                                onSetSpeed = onSetSpeed,
                                abLoopStartMs = abLoopStartMs,
                                abLoopEndMs = abLoopEndMs,
                                onToggleAbLoop = onToggleAbLoop
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.width(axisWidth)) {
                            InkPlaybackControls(
                                isPlaying = controlsPlaying,
                                playMode = playMode,
                                palette = palette,
                                prefs = prefs,
                                playButtonPaletteProvider = playButtonPaletteProvider,
                                onCyclePlayMode = onCyclePlayMode,
                                onPrev = onPrev,
                                onPlayPause = onPlayPause,
                                onNext = onNext,
                                onOpenQueue = onOpenQueue,
                                prevTranslationX = prevKickPx,
                                nextTranslationX = nextKickPx
                            )
                        }
                    }
                }
            }
        } else if (isLandscape) {
            // VerticalPager 已位于顶栏下方，这里不再叠加 statusBarsPadding() 和顶部大留白
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(top = 6.dp, start = 28.dp, end = 28.dp, bottom = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    InkMountedCover(
                        art = resolvedArt,
                        palette = palette,
                        qualityBadge = displayedBadge,
                        badgeSize = hiResBadgeSize,
                        inkSwitchMotion = inkSwitchMotion,
                        activeSwitch = activeSwitch,
                        switchProgress = switchProgress,
                        onOpenCover = onOpenCover,
                        onCoverBounds = onCoverBounds,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .widthIn(max = 220.dp)
                            .aspectRatio(1f)
                    )
                    Spacer(Modifier.height(10.dp))
                    InkTitleAndActions(
                        song = song,
                        palette = palette,
                        isFavorite = isFavorite,
                        showInlineLyrics = showInlineLyrics,
                        showDownloadButton = showDownloadButton,
                        isDownloading = isDownloading,
                        isDownloaded = isDownloaded,
                        onDownload = onDownload,
                        onToggleFavorite = onToggleFavorite,
                        onToggleLyrics = {
                            showInlineLyrics = !showInlineLyrics
                            prefs.inkPlayerShowLyrics = showInlineLyrics
                        },
                        onOpenArtist = onOpenArtist,
                        inkSwitchMotion = inkSwitchMotion,
                        activeSwitch = activeSwitch,
                        switchProgress = switchProgress
                    )
                    Spacer(Modifier.height(8.dp))
                    PluckedSilkProgressBar(
                        positionMsProvider = positionMsProvider,
                        durationMs = durationMs,
                        palette = palette,
                        onSeek = onSeek,
                        playbackSpeed = playbackSpeed,
                        onSetSpeed = onSetSpeed,
                        abLoopStartMs = abLoopStartMs,
                        abLoopEndMs = abLoopEndMs,
                        onToggleAbLoop = onToggleAbLoop
                    )
                    Spacer(Modifier.height(6.dp))
                    InkPlaybackControls(
                        isPlaying = controlsPlaying,
                        playMode = playMode,
                        palette = palette,
                        prefs = prefs,
                        playButtonPaletteProvider = playButtonPaletteProvider,
                        onCyclePlayMode = onCyclePlayMode,
                        onPrev = onPrev,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        onOpenQueue = onOpenQueue,
                        prevTranslationX = prevKickPx,
                        nextTranslationX = nextKickPx
                    )
                }

                // 右栏常驻宣纸内嵌歌词（点「词」按钮可收放显示）
                if (showInlineLyrics) {
                    androidx.compose.runtime.CompositionLocalProvider(LocalSkin provides inkInlineSkin) {
                        Box(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(18.dp))
                                .border(0.8.dp, palette.inkBorder, RoundedCornerShape(18.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onOpenLyrics
                                )
                                .padding(horizontal = 8.dp, vertical = 10.dp)
                        ) {
                            InlineLyrics(
                                song = song,
                                positionMsProvider = positionMsProvider,
                                prefs = prefs,
                                onSeek = onSeek,
                                isPlaying = isPlaying,
                                compact = false,
                                seekEnabled = true,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        } else {
            // 竖屏主布局（「画心稳固 + 固定诗塘舞台」）：
            // 1) 无论开关「词」还是切歌/歌词异步加载，封面尺寸与所有垂直锚点完全锁定，0 闪动、0 位移；
            // 2) 中段固定共享舞台高度（仅随设置的「封面下歌词字号」变化），内部原地交叉溶解切换「2.5 行滚轴歌词」与「画芯题跋落款」。
            val fixedCoverMaxDp = minOf(326.dp, maxHeight * 0.43f)
            val middleStageHeightDp by animateDpAsState(
                targetValue = ((coverLyricFontSp.toFloat() * 2.02f).dp * 2.82f).coerceIn(82.dp, 138.dp),
                animationSpec = tween(220, easing = FastOutSlowInEasing),
                label = "inkMidStageH"
            )
            val colophonQuality = qualityBadge?.detailLabel

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .padding(horizontal = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.weight(0.11f))

                // 诗塘卷眉：极轻时辰引首，稳住上半屏视觉锚点
                InkScrollHeaderMotif(
                    palette = palette,
                    modifier = Modifier.padding(bottom = 11.dp)
                )

                // 上：装裱圆角画芯封面（尺寸与坐标恒定，支持宣纸诗画三套专属切歌动效与分级音质印章）
                InkMountedCover(
                    art = resolvedArt,
                    palette = palette,
                    qualityBadge = displayedBadge,
                    badgeSize = hiResBadgeSize,
                    inkSwitchMotion = inkSwitchMotion,
                    activeSwitch = activeSwitch,
                    switchProgress = switchProgress,
                    onOpenCover = onOpenCover,
                    onCoverBounds = onCoverBounds,
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = fixedCoverMaxDp)
                        .aspectRatio(1f)
                )

                Spacer(Modifier.weight(0.26f))

                // 中：固定高度共享诗塘舞台（原地显墨/隐墨切换歌词与题跋落款，彻底杜绝布局跳动）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(middleStageHeightDp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = showInlineLyrics,
                        transitionSpec = {
                            (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                                slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 18 })
                                .togetherWith(fadeOut(tween(180, easing = FastOutSlowInEasing)))
                                .using(SizeTransform(clip = false))
                        },
                        label = "inkMidStageMode"
                    ) { lyricsVisible ->
                        if (lyricsVisible) {
                            InkSmoothCompactLyrics(
                                song = song,
                                positionMsProvider = positionMsProvider,
                                durationMs = durationMs,
                                isPlaying = isPlaying,
                                prefs = prefs,
                                coverLyricFontSp = coverLyricFontSp,
                                hiResLabel = colophonQuality,
                                palette = palette,
                                onClickOpenFull = onOpenLyrics,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (activeSwitch != null) {
                                            val p = switchProgress().coerceIn(0f, 1f)
                                            val d = activeSwitch.dir.toFloat()
                                            when (inkSwitchMotion) {
                                                InkSwitchMotion.SCROLL_MIST -> {
                                                    val inP = ((p - 0.18f) / 0.68f).coerceIn(0f, 1f)
                                                    alpha = inP
                                                    translationX = d * 10.dp.toPx() * (1f - inP)
                                                }
                                                InkSwitchMotion.PAPER_PEEL -> {
                                                    val inP = ((p - 0.16f) / 0.66f).coerceIn(0f, 1f)
                                                    alpha = inP
                                                    translationY = 8.dp.toPx() * (1f - inP)
                                                }
                                                InkSwitchMotion.CLOUD_WASH -> {
                                                    val inP = ((p - 0.26f) / 0.66f).coerceIn(0f, 1f)
                                                    alpha = inP
                                                }
                                            }
                                        }
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                InkNoLyricsColophon(
                                    song = song,
                                    durationMs = durationMs,
                                    hiResLabel = colophonQuality,
                                    palette = palette,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.weight(0.32f))

                // 下：题跋曲名 + 「词」显示开关 + 朱砂落印收藏
                InkTitleAndActions(
                    song = song,
                    palette = palette,
                    isFavorite = isFavorite,
                    showInlineLyrics = showInlineLyrics,
                    showDownloadButton = showDownloadButton,
                    isDownloading = isDownloading,
                    isDownloaded = isDownloaded,
                    onDownload = onDownload,
                    onToggleFavorite = onToggleFavorite,
                    onToggleLyrics = {
                        showInlineLyrics = !showInlineLyrics
                        prefs.inkPlayerShowLyrics = showInlineLyrics
                    },
                    onOpenArtist = onOpenArtist,
                    inkSwitchMotion = inkSwitchMotion,
                    activeSwitch = activeSwitch,
                    switchProgress = switchProgress
                )

                Spacer(Modifier.height(14.dp))

                // 古琴拨弦游丝进度条（内置倍速切换与 A-B 循环胶囊）
                PluckedSilkProgressBar(
                    positionMsProvider = positionMsProvider,
                    durationMs = durationMs,
                    palette = palette,
                    onSeek = onSeek,
                    playbackSpeed = playbackSpeed,
                    onSetSpeed = onSetSpeed,
                    abLoopStartMs = abLoopStartMs,
                    abLoopEndMs = abLoopEndMs,
                    onToggleAbLoop = onToggleAbLoop
                )

                Spacer(Modifier.height(16.dp))

                // 温润墨玉播控 + 滴墨涟漪主钮（支持设置中的「水滴按钮」流动形态）+ 上下曲物理轻弹
                InkPlaybackControls(
                    isPlaying = controlsPlaying,
                    playMode = playMode,
                    palette = palette,
                    prefs = prefs,
                    playButtonPaletteProvider = playButtonPaletteProvider,
                    onCyclePlayMode = onCyclePlayMode,
                    onPrev = onPrev,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onOpenQueue = onOpenQueue,
                    prevTranslationX = prevKickPx,
                    nextTranslationX = nextKickPx
                )

                Spacer(Modifier.weight(0.31f))
            }
        }
    }
}

/** 封面正上方「诗塘卷眉」：以极轻时辰引首与渐隐发丝线锚定上半屏，平衡头轻脚重。 */
@Composable
private fun InkScrollHeaderMotif(
    palette: InkPoemPalette,
    modifier: Modifier = Modifier
) {
    val timeLabel = remember { poeticTimeOfDayLabel() }
    val lineColor = palette.inkSub.copy(alpha = if (palette.isNight) 0.28f else 0.24f)
    val textColor = palette.inkSub.copy(alpha = if (palette.isNight) 0.72f else 0.68f)
    val sealDotColor = palette.sealRed.copy(alpha = if (palette.isNight) 0.78f else 0.72f)

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(0.8.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, lineColor)
                    )
                )
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = timeLabel,
            color = textColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Serif,
            letterSpacing = 2.4.sp,
            maxLines = 1
        )
        Spacer(Modifier.width(7.dp))
        Box(
            modifier = Modifier
                .size(3.dp)
                .clip(CircleShape)
                .background(sealDotColor)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = "宣纸清音",
            color = textColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Serif,
            letterSpacing = 2.4.sp,
            maxLines = 1
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(0.8.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(lineColor, Color.Transparent)
                    )
                )
        )
    }
}

/** 无歌词态「画芯题跋落款」：展示专辑名与音质/时长轻款，收起歌词后优雅填补封面下方留白。 */
@Composable
private fun InkNoLyricsColophon(
    song: Song,
    durationMs: Long,
    hiResLabel: String?,
    palette: InkPoemPalette,
    modifier: Modifier = Modifier
) {
    val cleanAlbum = remember(song.album) {
        song.album.trim().takeIf {
            it.isNotEmpty() &&
                !it.equals("<unknown>", ignoreCase = true) &&
                !it.equals("unknown", ignoreCase = true)
        }
    }
    val primaryLine = remember(cleanAlbum) {
        if (cleanAlbum != null) "《$cleanAlbum》" else "一曲清音"
    }
    val durationText = remember(durationMs) { formatDuration(durationMs) }
    val secondaryLine = remember(hiResLabel, durationText) {
        if (!hiResLabel.isNullOrBlank()) "$hiResLabel · $durationText" else "静赏 · $durationText"
    }

    Column(
        modifier = modifier.padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 极细墨韵分界微饰
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(0.9.dp)
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            palette.accentLine.copy(alpha = if (palette.isNight) 0.42f else 0.34f),
                            Color.Transparent
                        )
                    )
                )
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = primaryLine,
            color = palette.inkSub.copy(alpha = if (palette.isNight) 0.88f else 0.84f),
            fontSize = 13.5.sp,
            fontFamily = FontFamily.Serif,
            letterSpacing = 1.4.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(5.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(3.5.dp)
                    .clip(CircleShape)
                    .background(palette.accentLine.copy(alpha = if (palette.isNight) 0.65f else 0.55f))
            )
            Spacer(Modifier.width(7.dp))
            Text(
                text = secondaryLine,
                color = palette.inkUnsung.copy(alpha = if (palette.isNight) 0.80f else 0.78f),
                fontSize = 11.sp,
                fontFamily = FontFamily.Serif,
                letterSpacing = 1.2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(7.dp))
            Box(
                modifier = Modifier
                    .size(3.5.dp)
                    .clip(CircleShape)
                    .background(palette.accentLine.copy(alpha = if (palette.isNight) 0.65f else 0.55f))
            )
        }
    }
}

/**
 * 装裱圆角画芯封面：支持「宣纸诗画」三套专属切歌动效：
 * 1) [InkSwitchMotion.SCROLL_MIST] 展卷墨雾：外框稳重微呼吸，画芯宽柔水墨雾边揭幕 + 薄岚掠过；
 * 2) [InkSwitchMotion.PAPER_PEEL] 翻笺轻揭：底层新画温润浮升，上层旧画轻掀微倾飘落；
 * 3) [InkSwitchMotion.CLOUD_WASH] 云岚化景：画框纹丝不动，薄岚斜掠过画心，新画润墨显影。
 */
@Composable
private fun InkMountedCover(
    art: ImageBitmap?,
    palette: InkPoemPalette,
    qualityBadge: AudioQualityBadgeInfo?,
    badgeSize: com.sonance.player.ui.theme.HiResBadgeSize,
    inkSwitchMotion: InkSwitchMotion,
    activeSwitch: ButtonSwitchState?,
    switchProgress: () -> Float,
    onOpenCover: () -> Unit,
    onCoverBounds: (Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    val outerShape = RoundedCornerShape(24.dp)
    val innerShape = RoundedCornerShape(17.dp)
    val shadowColor = if (palette.isNight) {
        Color.Black.copy(alpha = 0.60f)
    } else {
        Color(0xFF3E3022).copy(alpha = 0.26f)
    }
    val matBg = if (palette.isNight) {
        Color(0xFF14212E).copy(alpha = 0.88f)
    } else {
        Color(0xFFFCF8F0).copy(alpha = 0.94f)
    }
    val paperUnderlay = if (palette.isNight) Color(0xFF0F1A24) else Color(0xFFF3EBDD)
    val colorFilter = remember(palette.isNight) {
        val m = ColorMatrix()
        m.setToSaturation(if (palette.isNight) 0.84f else 0.82f)
        val sc = if (palette.isNight) 0.94f else 0.99f
        m.timesAssign(
            ColorMatrix(
                floatArrayOf(
                    sc * 1.01f, 0f, 0f, 0f, if (palette.isNight) 0f else 3f,
                    0f, sc, 0f, 0f, if (palette.isNight) 0f else 1.5f,
                    0f, 0f, sc * 0.96f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        ColorFilter.colorMatrix(m)
    }

    val effectiveMotion = when {
        activeSwitch == null -> inkSwitchMotion
        activeSwitch.trigger == SwitchTrigger.AUTO_ADVANCE -> InkSwitchMotion.CLOUD_WASH
        // 播放列表（队列）点歌切换同步走用户选中的「宣纸诗画专属切歌动效」
        else -> inkSwitchMotion
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords -> onCoverBounds(coords.boundsInRoot()) }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onOpenCover
            ),
        contentAlignment = Alignment.Center
    ) {
        if (activeSwitch == null) {
            InkMountedCoverCard(
                art = art,
                palette = palette,
                colorFilter = colorFilter,
                qualityBadge = qualityBadge,
                badgeSize = badgeSize,
                modifier = Modifier.fillMaxSize()
            )
        } else if (effectiveMotion == InkSwitchMotion.PAPER_PEEL) {
            // === 方案二：翻笺轻揭（底层新画浮升，上层旧画轻掀微倾飘落）===
            InkMountedCoverCard(
                art = art,
                palette = palette,
                colorFilter = colorFilter,
                qualityBadge = qualityBadge,
                badgeSize = badgeSize,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = switchProgress().coerceIn(0f, 1f)
                        val sc = 0.962f + 0.038f * p
                        scaleX = sc
                        scaleY = sc
                        alpha = 0.50f + 0.50f * p
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
            )
            InkMountedCoverCard(
                art = activeSwitch.fromBitmap,
                palette = palette,
                colorFilter = colorFilter,
                qualityBadge = null,
                badgeSize = badgeSize,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = switchProgress().coerceIn(0f, 1f)
                        val d = activeSwitch.dir.toFloat()
                        val outP = (p / 0.86f).coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin.Center
                        translationX = -d * 52.dp.toPx() * outP
                        translationY = -10.dp.toPx() * outP
                        rotationZ = -d * 3.4f * outP
                        alpha = 1f - outP
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    }
            )
        } else if (effectiveMotion == InkSwitchMotion.SCROLL_MIST) {
            // === 方案一：展卷墨雾（装裱外框稳重微呼吸，画芯内部宽柔羽化水墨雾边揭幕）===
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = switchProgress().coerceIn(0f, 1f)
                        val breath = 1f - sin(p * PI.toFloat()) * 0.015f
                        scaleX = breath
                        scaleY = breath
                    }
                    .shadow(
                        elevation = if (palette.isNight) 20.dp else 14.dp,
                        shape = outerShape,
                        ambientColor = shadowColor,
                        spotColor = shadowColor
                    )
                    .clip(outerShape)
                    .background(matBg)
                    .border(1.dp, palette.inkBorder, outerShape)
                    .padding(7.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(innerShape)
                        .background(paperUnderlay)
                ) {
                    // 底层旧画芯：反向微漂 12dp 并柔化退入宣纸底色
                    InkArtworkCore(
                        art = activeSwitch.fromBitmap,
                        palette = palette,
                        colorFilter = colorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = switchProgress().coerceIn(0f, 1f)
                                val d = activeSwitch.dir.toFloat()
                                translationX = -d * 12.dp.toPx() * p
                                scaleX = 1.04f
                                scaleY = 1.04f
                                alpha = 1f - 0.48f * p
                            }
                    )

                    // 新画芯：带约 36% 宽柔羽化水墨雾边揭幕 + 1.045 -> 1.00 落墨定焦
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val w = size.width
                                if (w > 1f) {
                                    val p = switchProgress().coerceIn(0f, 1f)
                                    val sweep = -(cos(PI.toFloat() * p) - 1f) * 0.5f
                                    val softW = w * 0.36f
                                    val maskBrush = if (activeSwitch.dir > 0) {
                                        val edge = w + softW - sweep * (w + softW * 2f)
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, Color.Black),
                                            startX = edge - softW,
                                            endX = edge + softW
                                        )
                                    } else {
                                        val edge = -softW + sweep * (w + softW * 2f)
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Black, Color.Transparent),
                                            startX = edge - softW,
                                            endX = edge + softW
                                        )
                                    }
                                    drawRect(brush = maskBrush, blendMode = BlendMode.DstIn)
                                }
                            }
                    ) {
                        InkArtworkCore(
                            art = art,
                            palette = palette,
                            colorFilter = colorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val p = switchProgress().coerceIn(0f, 1f)
                                    val d = activeSwitch.dir.toFloat()
                                    val sc = 1.045f - 0.045f * p
                                    scaleX = sc
                                    scaleY = sc
                                    translationX = d * 8.dp.toPx() * (1f - p)
                                }
                        )
                    }

                    // 雾边交界一缕青绿 / 泥金薄岚光气掠过
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        if (w > 1f) {
                            val p = switchProgress().coerceIn(0f, 1f)
                            val sweep = -(cos(PI.toFloat() * p) - 1f) * 0.5f
                            val softW = w * 0.36f
                            val bandHalf = 42.dp.toPx()
                            val edgeX = if (activeSwitch.dir > 0) {
                                w + softW * 0.4f - sweep * (w + softW * 0.8f)
                            } else {
                                -softW * 0.4f + sweep * (w + softW * 0.8f)
                            }
                            val peakA = sin(p * PI.toFloat()) * (if (palette.isNight) 0.24f else 0.20f)
                            val glowCol = if (palette.isNight) Color(0xFFF0D399) else palette.accentLine
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.Transparent, glowCol.copy(alpha = peakA), Color.Transparent),
                                    startX = edgeX - bandHalf,
                                    endX = edgeX + bandHalf
                                )
                            )
                        }
                    }

                    // 内画芯微边框
                    Box(
                        Modifier
                            .fillMaxSize()
                            .border(0.5.dp, palette.inkBorder, innerShape)
                    )
                }

                if (qualityBadge != null) {
                    TieredAudioQualityBadge(
                        info = qualityBadge,
                        badgeSize = badgeSize,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .graphicsLayer {
                                val p = switchProgress().coerceIn(0f, 1f)
                                alpha = ((p - 0.45f) / 0.45f).coerceIn(0f, 1f)
                            }
                    )
                }
            }
        } else {
            // === 方案三：云岚化景（画框纹丝不动，薄岚斜掠过画心，旧画退淡、新画润墨显影）===
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .shadow(
                        elevation = if (palette.isNight) 20.dp else 14.dp,
                        shape = outerShape,
                        ambientColor = shadowColor,
                        spotColor = shadowColor
                    )
                    .clip(outerShape)
                    .background(matBg)
                    .border(1.dp, palette.inkBorder, outerShape)
                    .padding(7.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(innerShape)
                        .background(paperUnderlay)
                ) {
                    // 旧画芯微缩后退融进宣纸底色
                    InkArtworkCore(
                        art = activeSwitch.fromBitmap,
                        palette = palette,
                        colorFilter = colorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = switchProgress().coerceIn(0f, 1f)
                                val sc = 1f - 0.032f * p
                                scaleX = sc
                                scaleY = sc
                                alpha = (1f - p / 0.62f).coerceIn(0f, 1f)
                            }
                    )

                    // 新画芯从云岚中 1.032 -> 1.00 润墨显影
                    InkArtworkCore(
                        art = art,
                        palette = palette,
                        colorFilter = colorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = switchProgress().coerceIn(0f, 1f)
                                val inA = ((p - 0.22f) / 0.68f).coerceIn(0f, 1f)
                                val smoothA = -(cos(PI.toFloat() * inA) - 1f) * 0.5f
                                val sc = 1.032f - 0.032f * inA
                                scaleX = sc
                                scaleY = sc
                                alpha = smoothA
                            }
                    )

                    // 柔和斜掠画心的宣纸薄岚雾带
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        if (w > 1f && h > 1f) {
                            val p = switchProgress().coerceIn(0f, 1f)
                            val fogP = -(cos(PI.toFloat() * p) - 1f) * 0.5f
                            val pad = 80.dp.toPx()
                            val fogCenter = if (activeSwitch.dir > 0) {
                                w + pad - fogP * (w + pad * 2f)
                            } else {
                                -pad + fogP * (w + pad * 2f)
                            }
                            val fogPeak = sin(p * PI.toFloat()) * (if (palette.isNight) 0.34f else 0.36f)
                            val fogColor = if (palette.isNight) Color(0xFFB6CAD2) else Color(0xFFFCF6EC)
                            val halfBand = 90.dp.toPx()
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(Color.Transparent, fogColor.copy(alpha = fogPeak), Color.Transparent),
                                    start = Offset(fogCenter - halfBand, 0f),
                                    end = Offset(fogCenter + halfBand, h)
                                )
                            )
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxSize()
                            .border(0.5.dp, palette.inkBorder, innerShape)
                    )
                }

                if (qualityBadge != null) {
                    TieredAudioQualityBadge(
                        info = qualityBadge,
                        badgeSize = badgeSize,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .graphicsLayer {
                                val p = switchProgress().coerceIn(0f, 1f)
                                alpha = ((p - 0.50f) / 0.42f).coerceIn(0f, 1f)
                            }
                    )
                }
            }
        }
    }
}

/** 画芯纯图像 / 无封面孤月青山占位，供稳框切歌与整卡切歌复用。 */
@Composable
private fun InkArtworkCore(
    art: ImageBitmap?,
    palette: InkPoemPalette,
    colorFilter: ColorFilter,
    modifier: Modifier = Modifier
) {
    if (art != null) {
        Image(
            bitmap = art,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = colorFilter,
            modifier = modifier
        )
    } else {
        Canvas(modifier) {
            val cw = size.width
            val ch = size.height
            drawRect(if (palette.isNight) Color(0xFF192B3A) else Color(0xFFE3DAC9))
            drawCircle(
                color = palette.accentLine.copy(alpha = 0.38f),
                radius = size.minDimension * 0.22f,
                center = Offset(cw * 0.58f, ch * 0.40f)
            )
            val hill = Path().apply {
                moveTo(0f, ch)
                lineTo(0f, ch * 0.72f)
                quadraticTo(cw * 0.34f, ch * 0.46f, cw * 0.68f, ch * 0.65f)
                quadraticTo(cw * 0.88f, ch * 0.74f, cw, ch * 0.58f)
                lineTo(cw, ch)
                close()
            }
            drawPath(hill, color = palette.washMid.copy(alpha = 0.78f))
        }
    }
}

/** 单个宣纸托裱圆角画芯卡片。 */
@Composable
private fun InkMountedCoverCard(
    art: ImageBitmap?,
    palette: InkPoemPalette,
    colorFilter: ColorFilter,
    qualityBadge: AudioQualityBadgeInfo?,
    badgeSize: com.sonance.player.ui.theme.HiResBadgeSize,
    modifier: Modifier = Modifier
) {
    val outerShape = RoundedCornerShape(24.dp)
    val innerShape = RoundedCornerShape(17.dp)
    val shadowColor = if (palette.isNight) {
        Color.Black.copy(alpha = 0.60f)
    } else {
        Color(0xFF3E3022).copy(alpha = 0.26f)
    }
    val matBg = if (palette.isNight) {
        Color(0xFF14212E).copy(alpha = 0.88f)
    } else {
        Color(0xFFFCF8F0).copy(alpha = 0.94f)
    }

    Box(
        modifier = modifier
            .shadow(elevation = if (palette.isNight) 20.dp else 14.dp, shape = outerShape, ambientColor = shadowColor, spotColor = shadowColor)
            .clip(outerShape)
            .background(matBg)
            .border(1.dp, palette.inkBorder, outerShape)
            .padding(7.dp)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(innerShape)
                .border(0.5.dp, palette.inkBorder, innerShape)
        ) {
            InkArtworkCore(
                art = art,
                palette = palette,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
        }

        val usbBadgeInk = LocalUsbExclusiveBadge.current
        if (qualityBadge != null || usbBadgeInk.active) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (usbBadgeInk.active) {
                    UsbExclusiveDacBadge(
                        badgeSize = badgeSize,
                        onClick = usbBadgeInk.onClick
                    )
                }
                if (qualityBadge != null) {
                    TieredAudioQualityBadge(
                        info = qualityBadge,
                        badgeSize = badgeSize
                    )
                }
            }
        }
    }
}

/** 题跋曲名、歌手跳转、「词」页内歌词开关与「朱砂落印」收藏动画按钮。 */
@Composable
private fun InkTitleAndActions(
    song: Song,
    palette: InkPoemPalette,
    isFavorite: Boolean,
    showInlineLyrics: Boolean,
    showDownloadButton: Boolean,
    isDownloading: Boolean,
    isDownloaded: Boolean,
    onDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLyrics: () -> Unit,
    onOpenArtist: ((String) -> Unit)?,
    inkSwitchMotion: InkSwitchMotion = InkSwitchMotion.SCROLL_MIST,
    activeSwitch: ButtonSwitchState? = null,
    switchProgress: () -> Float = { 1f },
    titleFontSizeSp: Float = 21f,
    artistFontSizeSp: Float = 12.5f
) {
    val context = LocalContext.current
    var stampBurstTick by remember { mutableIntStateOf(0) }
    val stampBurst = remember { Animatable(1f) }
    LaunchedEffect(stampBurstTick) {
        if (stampBurstTick == 0) return@LaunchedEffect
        stampBurst.snapTo(0f)
        stampBurst.animateTo(1f, tween(420, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
    }
    val heartScale by animateFloatAsState(
        targetValue = if (isFavorite) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = 420f),
        label = "inkFavScale"
    )
    val heartRot by animateFloatAsState(
        targetValue = if (isFavorite) -6f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 360f),
        label = "inkFavRot"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .clipToBounds()
                .then(
                    if (onOpenArtist != null && song.artist.isNotBlank()) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onOpenArtist(song.artist) }
                    } else Modifier
                )
        ) {
            if (activeSwitch != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val p = switchProgress().coerceIn(0f, 1f)
                            val d = activeSwitch.dir.toFloat()
                            when (inkSwitchMotion) {
                                InkSwitchMotion.SCROLL_MIST -> {
                                    val outP = (p / 0.52f).coerceIn(0f, 1f)
                                    alpha = 1f - outP
                                    translationX = -d * 10.dp.toPx() * outP
                                }
                                InkSwitchMotion.PAPER_PEEL -> {
                                    val outP = (p / 0.50f).coerceIn(0f, 1f)
                                    alpha = 1f - outP
                                    translationY = -8.dp.toPx() * outP
                                }
                                InkSwitchMotion.CLOUD_WASH -> {
                                    val outP = (p / 0.48f).coerceIn(0f, 1f)
                                    alpha = 1f - outP
                                }
                            }
                        }
                ) {
                    Text(
                        text = activeSwitch.fromSong.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = titleFontSizeSp.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                        color = palette.inkCurrent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = activeSwitch.fromSong.artist,
                        fontFamily = FontFamily.Serif,
                        fontSize = artistFontSizeSp.sp,
                        letterSpacing = 0.6.sp,
                        color = palette.inkSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        if (activeSwitch != null) {
                            val p = switchProgress().coerceIn(0f, 1f)
                            val d = activeSwitch.dir.toFloat()
                            when (inkSwitchMotion) {
                                InkSwitchMotion.SCROLL_MIST -> {
                                    val inP = ((p - 0.18f) / 0.68f).coerceIn(0f, 1f)
                                    alpha = inP
                                    translationX = d * 11.dp.toPx() * (1f - inP)
                                }
                                InkSwitchMotion.PAPER_PEEL -> {
                                    val inP = ((p - 0.16f) / 0.66f).coerceIn(0f, 1f)
                                    alpha = inP
                                    translationY = 9.dp.toPx() * (1f - inP)
                                }
                                InkSwitchMotion.CLOUD_WASH -> {
                                    val inP = ((p - 0.28f) / 0.64f).coerceIn(0f, 1f)
                                    alpha = -(cos(PI.toFloat() * inP) - 1f) * 0.5f
                                }
                            }
                        }
                    }
            ) {
                Text(
                    text = song.title,
                    fontFamily = FontFamily.Serif,
                    fontSize = titleFontSizeSp.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = palette.inkCurrent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = song.artist,
                    fontFamily = FontFamily.Serif,
                    fontSize = artistFontSizeSp.sp,
                    letterSpacing = 0.6.sp,
                    color = palette.inkSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showDownloadButton) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !isDownloading && !isDownloaded, onClick = onDownload),
                contentAlignment = Alignment.Center
            ) {
                if (isDownloading) {
                    CircularProgressIndicator(
                        color = palette.accentLine,
                        strokeWidth = 1.8.dp,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = SonanceIcons.Download,
                        contentDescription = "下载",
                        tint = palette.inkSub,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // 「词」当前页歌词显隐开关（开启带极淡青绿/泥金底色，关闭呈素淡描边）
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(if (showInlineLyrics) palette.accentLine.copy(alpha = 0.14f) else Color.Transparent)
                .border(
                    width = 1.dp,
                    color = if (showInlineLyrics) palette.accentLine.copy(alpha = 0.78f) else palette.inkBorder,
                    shape = RoundedCornerShape(5.dp)
                )
                .clickable {
                    hapticTick(context)
                    onToggleLyrics()
                }
                .padding(horizontal = 7.dp, vertical = 2.5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "词",
                fontFamily = FontFamily.Serif,
                fontSize = 11.sp,
                fontWeight = if (showInlineLyrics) FontWeight.SemiBold else FontWeight.Normal,
                color = if (showInlineLyrics) palette.accentLine else palette.inkSubDim
            )
        }

        // 朱砂落印收藏钮（点击盖印微倾 + 散出朱砂细墨点）
        Box(
            modifier = Modifier
                .size(36.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    hapticTick(context)
                    if (!isFavorite) stampBurstTick++
                    onToggleFavorite()
                },
            contentAlignment = Alignment.Center
        ) {
            val bp = stampBurst.value
            if (bp < 0.99f) {
                Canvas(Modifier.fillMaxSize()) {
                    val alpha = (1f - bp).coerceIn(0f, 1f) * 0.78f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val r = 9.dp.toPx() + 11.dp.toPx() * bp
                    val angles = listOf(-40f, 80f, 200f)
                    angles.forEach { deg ->
                        val rad = deg * PI.toFloat() / 180f
                        drawCircle(
                            color = palette.sealRed.copy(alpha = alpha),
                            radius = (2.2f * (1f - bp * 0.6f)).dp.toPx(),
                            center = Offset(center.x + cos(rad) * r, center.y + sin(rad) * r)
                        )
                    }
                }
            }
            Icon(
                imageVector = if (isFavorite) SonanceIcons.HeartFilled else SonanceIcons.Heart,
                contentDescription = if (isFavorite) "取消收藏" else "收藏",
                tint = if (isFavorite) palette.sealRed else palette.inkSub,
                modifier = Modifier
                    .size(21.dp)
                    .graphicsLayer {
                        scaleX = heartScale
                        scaleY = heartScale
                        rotationZ = heartRot
                    }
            )
        }
    }
}

/**
 * 古琴拨弦游丝进度条：
 * 拖动时墨珠/金珠微微放大并带柔光；松手落位时整根细丝像被轻拨的琴弦产生阻尼余震。
 */
@Composable
private fun PluckedSilkProgressBar(
    positionMsProvider: () -> Long,
    durationMs: Long,
    palette: InkPoemPalette,
    onSeek: (Long) -> Unit,
    playbackSpeed: Float = 1f,
    onSetSpeed: (Float) -> Unit = {},
    abLoopStartMs: Long = -1L,
    abLoopEndMs: Long = -1L,
    onToggleAbLoop: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(0f) }
    val pluckAnim = remember { Animatable(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val abHasA = abLoopStartMs >= 0L
    val abLooping = abHasA && abLoopEndMs > abLoopStartMs
    val beadRadius by animateDpAsState(if (dragging) 6.5.dp else 4.8.dp, tween(160), label = "beadR")
    val bgPath = remember { Path() }
    val fgPath = remember { Path() }

    fun triggerPluck() {
        scope.launch {
            pluckAnim.snapTo(1f)
            pluckAnim.animateTo(0f, tween(460, easing = FastOutSlowInEasing))
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(safeDuration) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        hapticTick(context)
                        onSeek((f * safeDuration).toLong())
                        triggerPluck()
                    }
                }
                .pointerInput(safeDuration) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFrac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            hapticTick(context)
                        },
                        onDragEnd = {
                            dragging = false
                            hapticTick(context)
                            onSeek((dragFrac * safeDuration).toLong())
                            triggerPluck()
                        },
                        onDragCancel = { dragging = false }
                    ) { change, _ ->
                        change.consume()
                        dragFrac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    }
                }
        ) {
            val cometGlow = LocalProgressBarGlowEnabled.current
            val glowStyle = LocalProgressGlowStyle.current
            val glowPlaying = LocalProgressGlowPlaying.current
            val glowPhase = rememberProgressGlowPhase(cometGlow, glowStyle, glowPlaying)
            val isLightInkBackdrop = LocalSkin.current.isLight
            // 将 positionMsProvider() 读取完全下沉至 Canvas 绘制期，播放中零重组 + 复用 Path 零 GC
            Canvas(Modifier.fillMaxSize()) {
                val livePos = positionMsProvider().coerceIn(0L, safeDuration)
                val shownFrac = if (dragging) dragFrac else (livePos.toFloat() / safeDuration).coerceIn(0f, 1f)
                val cy = size.height / 2f
                val w = size.width
                val beadR = beadRadius.toPx()
                val beadX = (w * shownFrac).coerceIn(beadR, (w - beadR).coerceAtLeast(beadR))
                val pluck = pluckAnim.value
                // 琴弦微震弯曲（松手瞬间阻尼正弦余震）
                val bowY = if (pluck > 0.01f) {
                    sin(pluck * PI.toFloat() * 3.5f) * pluck * 3.6.dp.toPx()
                } else 0f

                // 底层素丝轨道
                bgPath.reset()
                bgPath.moveTo(0f, cy)
                bgPath.quadraticTo(beadX, cy + bowY, w, cy)
                drawPath(bgPath, color = palette.inkBorder, style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round))

                // 已播青绿/泥金游丝
                if (cometGlow && shownFrac > 0.005f) {
                    drawProgressCometGlow(
                        tipX = beadX,
                        centerY = cy + bowY * 0.35f,
                        trackHeight = 2.4.dp.toPx(),
                        baseColor = palette.accentLine,
                        isLightBackdrop = isLightInkBackdrop,
                        style = glowStyle,
                        phaseSec = glowPhase.value,
                        isPlaying = glowPlaying
                    )
                }
                fgPath.reset()
                fgPath.moveTo(0f, cy)
                fgPath.quadraticTo(beadX * 0.5f, cy + bowY * 0.65f, beadX, cy + bowY * 0.35f)
                drawPath(fgPath, color = palette.accentLine, style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round))

                // 墨珠柔光与珠体
                val beadCenter = Offset(beadX, cy + bowY * 0.35f)
                drawCircle(
                    color = palette.accentLine.copy(alpha = if (dragging) 0.32f else 0.18f),
                    radius = beadR * 2.1f,
                    center = beadCenter
                )
                drawCircle(
                    color = palette.accentLine,
                    radius = beadR,
                    center = beadCenter
                )

                // A-B 循环区间起止竖标
                if (durationMs > 0L && abHasA) {
                    val tickH = 8.dp.toPx()
                    val aFrac = (abLoopStartMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    val ax = (w * aFrac).coerceIn(beadR, (w - beadR).coerceAtLeast(beadR))
                    drawLine(
                        color = palette.sealRed.copy(alpha = 0.85f),
                        start = Offset(ax, cy - tickH / 2f),
                        end = Offset(ax, cy + tickH / 2f),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    if (abLooping) {
                        val bFrac = (abLoopEndMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                        val bx = (w * bFrac).coerceIn(beadR, (w - beadR).coerceAtLeast(beadR))
                        drawLine(
                            color = palette.sealRed.copy(alpha = 0.85f),
                            start = Offset(bx, cy - tickH / 2f),
                            end = Offset(bx, cy + tickH / 2f),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.CenterStart)) {
                InkElapsedTimeText(
                    dragging = dragging,
                    dragFracProvider = { dragFrac },
                    safeDuration = safeDuration,
                    positionMsProvider = positionMsProvider,
                    color = palette.inkSubDim
                )
            }
            // 倍速切换 + A-B 循环胶囊并排居于游丝进度条下方中轴（与经典模式一致）
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val speedActive = abs(playbackSpeed - 1f) > 0.005f
                Text(
                    text = formatSpeed(playbackSpeed),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = if (speedActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (speedActive) palette.accentLine else palette.inkSubDim,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (speedActive) {
                                Modifier.background(palette.accentLine.copy(alpha = 0.14f))
                            } else Modifier
                        )
                        .clickable {
                            hapticTick(context)
                            onSetSpeed(nextSpeed(playbackSpeed))
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
                Text(
                    text = when {
                        abLooping -> "A-B"
                        abHasA -> "A→"
                        else -> "A-B"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    fontWeight = if (abHasA) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (abHasA) palette.accentLine else palette.inkSubDim,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (abHasA) {
                                Modifier.background(palette.accentLine.copy(alpha = if (abLooping) 0.18f else 0.11f))
                            } else Modifier
                        )
                        .clickable {
                            hapticTick(context)
                            onToggleAbLoop()
                        }
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
            Text(
                text = formatDuration(durationMs),
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = palette.inkSubDim,
                modifier = Modifier.align(Alignment.CenterEnd)
            )
        }
    }
}

@Composable
private fun InkElapsedTimeText(
    dragging: Boolean,
    dragFracProvider: () -> Float,
    safeDuration: Long,
    positionMsProvider: () -> Long,
    color: Color
) {
    // 仅在整秒数变化时触发 Text 重组（1Hz 而非 5Hz）；拖动时通过 State 回调即时跟随
    val elapsedSec by remember(dragging, safeDuration, positionMsProvider) {
        derivedStateOf {
            val ms = if (dragging) {
                (dragFracProvider() * safeDuration).toLong()
            } else {
                positionMsProvider().coerceIn(0L, safeDuration)
            }
            ms / 1000L
        }
    }
    Text(
        text = formatDuration(elapsedSec * 1000L),
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        color = color
    )
}

/** 温润墨玉/泥金主播放钮（带「滴墨同心涟漪」，并支持设置中的「水滴按钮」流动形态）与极简播控栏。 */
@Composable
private fun InkPlaybackControls(
    isPlaying: Boolean,
    playMode: PlayMode,
    palette: InkPoemPalette,
    prefs: Prefs,
    playButtonPaletteProvider: (() -> PlayButtonPalette)?,
    onCyclePlayMode: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    prevTranslationX: () -> Float = { 0f },
    nextTranslationX: () -> Float = { 0f }
) {
    val context = LocalContext.current
    var playPrefsTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (Prefs.isPlayButtonPrefKey(key)) playPrefsTick++
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    val useDropletButton = remember(playPrefsTick, prefs) {
        prefs.playBtnShape == com.sonance.player.data.PlayButtonShape.DROPLET
    }
    var rippleTick by remember { mutableIntStateOf(0) }
    val ripple = remember { Animatable(1f) }
    LaunchedEffect(rippleTick) {
        if (rippleTick == 0) return@LaunchedEffect
        ripple.snapTo(0f)
        ripple.animateTo(1f, tween(520, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
    }

    val playBg = if (palette.isNight) Color(0xFFE7C27E) else Color(0xFF1E1A16)
    val playFg = if (palette.isNight) Color(0xFF121A22) else Color(0xFFFBF6EC)
    val modeIcon = when (playMode) {
        PlayMode.SHUFFLE -> SonanceIcons.Shuffle
        PlayMode.REPEAT_ONE -> SonanceIcons.RepeatOne
        PlayMode.REPEAT_ALL, PlayMode.SEQUENTIAL -> SonanceIcons.Repeat
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { hapticTick(context); onCyclePlayMode() }, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = modeIcon,
                contentDescription = "播放模式",
                tint = if (playMode == PlayMode.REPEAT_ALL) palette.inkSub else palette.accentLine,
                modifier = Modifier.size(20.dp)
            )
        }

        IconButton(
            onClick = { hapticTick(context); onPrev() },
            modifier = Modifier
                .size(48.dp)
                .graphicsLayer { translationX = prevTranslationX() }
        ) {
            Icon(
                imageVector = SonanceIcons.Prev,
                contentDescription = "上一曲",
                tint = palette.inkCurrent,
                modifier = Modifier.size(26.dp)
            )
        }

        // 中央墨玉圆钮 + 滴墨同心细环涟漪
        Box(
            modifier = Modifier.size(84.dp),
            contentAlignment = Alignment.Center
        ) {
            val rp = ripple.value
            if (rp < 0.99f) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val baseR = 29.dp.toPx()
                    val r1 = baseR + 16.dp.toPx() * rp
                    val a1 = (1f - rp).coerceIn(0f, 1f) * 0.48f
                    drawCircle(
                        color = palette.accentLine.copy(alpha = a1),
                        radius = r1,
                        center = c,
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                    if (rp > 0.18f) {
                        val p2 = ((rp - 0.18f) / 0.82f).coerceIn(0f, 1f)
                        drawCircle(
                            color = palette.accentLine.copy(alpha = (1f - p2) * 0.26f),
                            radius = baseR + 11.dp.toPx() * p2,
                            center = c,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }
            if (useDropletButton) {
                PlayPauseButton(
                    isPlaying = isPlaying,
                    onClick = {
                        rippleTick++
                        onPlayPause()
                    },
                    size = 60.dp,
                    iconSize = 26.dp,
                    paletteProvider = playButtonPaletteProvider
                )
            } else {
                val inkBtnSize = 58.dp * prefs.playBtnSize.scale
                Box(
                    modifier = Modifier
                        .size(inkBtnSize)
                        .shadow(
                            elevation = 10.dp,
                            shape = CircleShape,
                            ambientColor = if (palette.isNight) Color.Black else Color(0xFF3E3022).copy(alpha = 0.35f),
                            spotColor = if (palette.isNight) Color.Black else Color(0xFF3E3022).copy(alpha = 0.35f)
                        )
                        .clip(CircleShape)
                        .background(playBg)
                        .border(1.dp, palette.accentLine.copy(alpha = 0.35f), CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            hapticTick(context)
                            rippleTick++
                            onPlayPause()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) SonanceIcons.Pause else SonanceIcons.Play,
                        contentDescription = if (isPlaying) "暂停" else "播放",
                        tint = playFg,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        IconButton(
            onClick = { hapticTick(context); onNext() },
            modifier = Modifier
                .size(48.dp)
                .graphicsLayer { translationX = nextTranslationX() }
        ) {
            Icon(
                imageVector = SonanceIcons.Next,
                contentDescription = "下一曲",
                tint = palette.inkCurrent,
                modifier = Modifier.size(26.dp)
            )
        }

        IconButton(onClick = { hapticTick(context); onOpenQueue() }, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = SonanceIcons.Queue,
                contentDescription = "播放列表",
                tint = palette.inkSub,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * 封面与歌曲信息之间的「2.5 行连续滚轴润墨歌词」：
 * - 纯原文三行连贯视野：上方已唱句露出约下半截并由下向上渐变透明淡出，中央当前句完整逐字润墨，下方下一句清晰预告；
 * - 换句走连续舞台上滚（460ms 缓动缓冲），无整体硬切与叠字重影；
 * - 字号独立读取设置「播放页 → 封面下歌词字号」（12–24sp），点击歌词直达全屏「宣纸诗笺」。
 */
@Composable
private fun InkSmoothCompactLyrics(
    song: Song,
    positionMsProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    prefs: Prefs,
    coverLyricFontSp: Int,
    hiResLabel: String?,
    palette: InkPoemPalette,
    onClickOpenFull: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val onlineEnabled = prefs.onlineLyricsEnabled
    val apiBase = prefs.lyricsApiBase
    val convertT2S = prefs.lyricsConvertToSimplified
    val neteaseFill = prefs.neteaseFillEnabled
    val lyricsRev by LyricsRepository.revision.collectAsState()
    val offsetMs = prefs.lyricsOffsetMs(song.title, song.artist)

    var lyrics by remember(song.id) { mutableStateOf<Lyrics?>(null) }
    var loaded by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(song.id, song.uri, onlineEnabled, apiBase, convertT2S, neteaseFill, lyricsRev) {
        lyrics = LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = onlineEnabled,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            durationMs = song.durationMs,
            neteaseEnabled = neteaseFill,
            remoteSource = song.source,
            remoteId = song.remoteId
        ).lyrics
        loaded = true
    }

    val synced = lyrics as? Lyrics.Synced
    val hasSynced = synced != null && synced.lines.isNotEmpty()

    // 永远占满传入的固定高度舞台，绝不返回 0dp 造成封面闪动/位置突跳
    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClickOpenFull
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = when {
                !loaded -> 0
                hasSynced -> 1
                else -> 2
            },
            transitionSpec = {
                fadeIn(tween(240, easing = FastOutSlowInEasing))
                    .togetherWith(fadeOut(tween(160, easing = FastOutSlowInEasing)))
            },
            label = "inkLyricsLoadState"
        ) { loadState ->
            when (loadState) {
                0 -> {
                    // 异步加载歌词首几十毫秒保持静默占位，零位移
                    Box(Modifier.fillMaxSize())
                }
                2 -> {
                    // 无同步歌词时优雅回落显示画芯落款，不空洞也不挤压布局
                    InkNoLyricsColophon(
                        song = song,
                        durationMs = durationMs,
                        hiResLabel = hiResLabel,
                        palette = palette,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                else -> {
                    val lines = synced?.lines ?: return@AnimatedContent
                    val hasKaraoke = remember(lines) { lines.any { !it.segments.isNullOrEmpty() } }
                    // 使用回调式单协程平滑进度，不在组合期直读 positionMsProvider()，
                    // 彻底根除封面下内嵌歌词每秒 5 次舞台重组与协程杀重建。
                    val lyricPosProvider = remember(positionMsProvider, offsetMs) {
                        { positionMsProvider() - offsetMs }
                    }
                    val smoothPos = rememberSmoothPositionProvider(
                        positionMsProvider = lyricPosProvider,
                        isPlaying = isPlaying,
                        alignmentKey = offsetMs,
                        stepMs = if (hasKaraoke) 33L else 55L
                    )
                    val nextTimes = remember(lines) { lyricNextTimes(lines.map { it.timeMs }) }
                    val activeIdx by remember(lines, smoothPos) {
                        derivedStateOf { lines.indexAt(smoothPos.longValue).coerceAtLeast(0) }
                    }

                    // 连续滚动舞台坐标：正常推进柔滑上滚 460ms，大幅 seek/切歌瞬时到位
                    val stageAnim = remember(song.id, lines) { Animatable(activeIdx.toFloat()) }
                    LaunchedEffect(activeIdx) {
                        val target = activeIdx.toFloat()
                        if (abs(target - stageAnim.value) > 3f) {
                            stageAnim.snapTo(target)
                        } else if (abs(target - stageAnim.value) > 0.001f) {
                            stageAnim.animateTo(target, tween(460, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                        }
                    }

                    val activeSp = coverLyricFontSp.toFloat()
                    val idleSp = (activeSp * 0.78f).coerceAtLeast(11f)
                    val minSlotDp = (activeSp * 2.02f).dp

                    // 零离屏 FBO、零实色遮罩：改由逐行按垂直坐标平滑衰减 alpha，避免宣纸底纹上出现色块与分割线。
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clipToBounds()
                    ) {
                        val wPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                        val hPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                        val textWidthPx = (wPx - with(density) { 8.dp.toPx() }).coerceAtLeast(1f)
                        val textWidthDp = with(density) { textWidthPx.toDp() }

                        val heights = remember(lines, textWidthPx, activeSp, density) {
                            val style = TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontSize = activeSp.sp,
                                lineHeight = (activeSp * 1.38f).sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            )
                            lines.map { ln ->
                                if (ln.text.isBlank()) {
                                    with(density) { 18.dp.toPx() }
                                } else {
                                    measurer.measure(
                                        AnnotatedString(ln.text),
                                        style,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        constraints = Constraints(maxWidth = textWidthPx.toInt().coerceAtLeast(1))
                                    ).size.height.toFloat() + with(density) { 4.dp.toPx() }
                                }
                            }
                        }
                        val centers = remember(heights, minSlotDp, density) {
                            val minSlotPx = with(density) { minSlotDp.toPx() }
                            val gapPx = with(density) { 8.dp.toPx() }
                            lyricStageCenters(heights, minSlotPx, gapPx)
                        }

                        val stageVal = stageAnim.value
                        val anchorCenter = lyricStageAnchor(centers, stageVal)
                        val anchorY = hPx * 0.45f
                        val from = maxOf(0, floor(stageVal).toInt() - 2)
                        val to = minOf(lines.lastIndex, ceil(stageVal).toInt() + 2)
                        val idleScale = (idleSp / activeSp).coerceIn(0.68f, 0.88f)

                        for (index in from..to) {
                            key(index) {
                                val line = lines[index]
                                val diff = index - stageVal
                                val absDiff = abs(diff)
                                val t = (1f - absDiff).coerceIn(0f, 1f)
                                val emphasis = t * t * (3f - 2f * t)
                                val rowScale = idleScale + (1f - idleScale) * emphasis
                                val yPos = anchorY + (centers[index] - anchorCenter)
                                val yFrac = yPos / hPx
                                val topFadeRaw = ((yFrac - 0.04f) / 0.22f).coerceIn(0f, 1f)
                                val bottomFadeRaw = ((0.96f - yFrac) / 0.22f).coerceIn(0f, 1f)
                                val topFade = topFadeRaw * topFadeRaw * (3f - 2f * topFadeRaw)
                                val bottomFade = bottomFadeRaw * bottomFadeRaw * (3f - 2f * bottomFadeRaw)
                                val rowAlpha = (1.9f - absDiff * 0.55f).coerceIn(0f, 1f) * topFade * bottomFade
                                val isCurrent = index == activeIdx
                                val isPast = index < activeIdx

                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .width(textWidthDp)
                                        .graphicsLayer {
                                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                                            translationY = yPos - hPx / 2f
                                            scaleX = rowScale
                                            scaleY = rowScale
                                            alpha = rowAlpha
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (line.text.isNotBlank()) {
                                        if (isCurrent) {
                                            InkBrushLineText(
                                                line = line,
                                                nextMs = nextTimes.getOrNull(index),
                                                durationMs = (durationMs - offsetMs).coerceAtLeast(0L),
                                                smoothPos = smoothPos,
                                                palette = palette,
                                                fontSize = activeSp.sp,
                                                lineHeight = (activeSp * 1.38f).sp,
                                                textAlign = TextAlign.Center,
                                                enableWetShadow = false
                                            )
                                        } else {
                                            val idleColor = if (isPast) {
                                                lerp(palette.inkPast, palette.inkCurrent, emphasis * 0.6f)
                                            } else {
                                                lerp(palette.inkUnsung, palette.inkCurrent, emphasis * 0.6f)
                                            }
                                            Text(
                                                text = line.text,
                                                fontFamily = FontFamily.Serif,
                                                fontSize = activeSp.sp,
                                                lineHeight = (activeSp * 1.38f).sp,
                                                fontWeight = FontWeight.Normal,
                                                letterSpacing = 0.6.sp,
                                                color = idleColor,
                                                textAlign = TextAlign.Center,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberInkTabletLyricAlign(prefs: Prefs): MutableState<InkTabletLyricAlign> {
    val align = remember(prefs) { mutableStateOf(prefs.inkTabletLyricAlign) }
    DisposableEffect(prefs) {
        align.value = prefs.inkTabletLyricAlign
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || Prefs.isInkTabletLyricAlignKey(key)) {
                align.value = prefs.inkTabletLyricAlign
            }
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    return align
}

/**
 * 平板横屏右栏「宣纸诗笺」无框滚动歌词：
 * - 统一采用衬线体（Serif）+ 逐字落墨（InkBrushLineText），彻底取代生硬无衬线矩形框；
 * - 独立支持「左齐长卷（左侧墨笔细竖标）」与「居中雅正（句底短横墨饰）」两种排版实时切换，与手机全屏三种模式完全隔离；
 * - 零离屏 FBO、零实色遮罩，采用逐行空间透明羽化，彻底消除宣纸/远山上的色块边界与半截裁字；
 * - 支持 1:1 拖拽惯性滑动、点句跳转与 5 秒按需回正。
 */
@Composable
private fun InkTabletScrollLyrics(
    song: Song,
    positionMsProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    prefs: Prefs,
    hiResLabel: String?,
    palette: InkPoemPalette,
    align: InkTabletLyricAlign,
    onChangeAlign: (InkTabletLyricAlign) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenFullLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val onlineEnabled = prefs.onlineLyricsEnabled
    val apiBase = prefs.lyricsApiBase
    val convertT2S = prefs.lyricsConvertToSimplified
    val neteaseFill = prefs.neteaseFillEnabled
    val scrollHaptic = prefs.lyricsScrollHapticEnabled
    val lyricsRev by LyricsRepository.revision.collectAsState()
    val offsetMs = prefs.lyricsOffsetMs(song.title, song.artist)

    var lyrics by remember(song.id) { mutableStateOf<Lyrics?>(null) }
    var loaded by remember(song.id) { mutableStateOf(false) }
    LaunchedEffect(song.id, song.uri, onlineEnabled, apiBase, convertT2S, neteaseFill, lyricsRev) {
        lyrics = LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = onlineEnabled,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            durationMs = song.durationMs,
            neteaseEnabled = neteaseFill,
            remoteSource = song.source,
            remoteId = song.remoteId
        ).lyrics
        loaded = true
    }

    val pillBg = if (palette.isNight) {
        palette.paperTop.copy(alpha = 0.52f)
    } else {
        palette.paperTop.copy(alpha = 0.64f)
    }

    Column(modifier = modifier) {
        // 右栏顶眉：克制笺首标签 + 平板专属「左齐 / 居中」排版切换胶囊 + 「全屏」直达钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 28.dp, end = 8.dp, top = 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(palette.accentLine.copy(alpha = 0.65f))
                )
                Text(
                    text = align.label,
                    fontFamily = FontFamily.Serif,
                    fontSize = 11.5.sp,
                    letterSpacing = 1.6.sp,
                    color = palette.inkSubDim.copy(alpha = 0.82f)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 平板专属双排版切换胶囊（左齐 | 居中）
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(pillBg)
                        .border(0.7.dp, palette.inkBorder, RoundedCornerShape(14.dp))
                        .padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InkTabletLyricAlign.entries.forEach { option ->
                        val selected = option == align
                        val segBg by animateColorAsState(
                            targetValue = if (selected) palette.accentLine.copy(alpha = if (palette.isNight) 0.24f else 0.14f) else Color.Transparent,
                            animationSpec = tween(180),
                            label = "tabletAlignSegBg"
                        )
                        val segText by animateColorAsState(
                            targetValue = if (selected) palette.accentLine else palette.inkSubDim,
                            animationSpec = tween(180),
                            label = "tabletAlignSegText"
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .background(segBg)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (!selected) {
                                        hapticTick(context)
                                        onChangeAlign(option)
                                    }
                                }
                                .padding(horizontal = 11.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = option.shortLabel,
                                fontFamily = FontFamily.Serif,
                                fontSize = 11.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                letterSpacing = 0.8.sp,
                                color = segText
                            )
                        }
                    }
                }

                // 进入全屏宣纸诗笺歌词
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(pillBg)
                        .border(0.7.dp, palette.inkBorder, RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            hapticTick(context)
                            onOpenFullLyrics()
                        }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "全屏",
                        fontFamily = FontFamily.Serif,
                        fontSize = 11.5.sp,
                        letterSpacing = 0.8.sp,
                        color = palette.inkSub
                    )
                }
            }
        }

        val synced = lyrics as? Lyrics.Synced
        val plain = lyrics as? Lyrics.Plain
        val hasSynced = synced != null && synced.lines.isNotEmpty()
        val hasPlain = plain != null && plain.lines.isNotEmpty()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = when {
                    !loaded -> 0
                    hasSynced -> 1
                    hasPlain -> 2
                    else -> 3
                },
                transitionSpec = {
                    fadeIn(tween(240, easing = FastOutSlowInEasing))
                        .togetherWith(fadeOut(tween(160, easing = FastOutSlowInEasing)))
                },
                label = "inkTabletLyricsLoadState"
            ) { loadState ->
                when (loadState) {
                    0 -> Box(Modifier.fillMaxSize())
                    3 -> {
                        InkNoLyricsColophon(
                            song = song,
                            durationMs = durationMs,
                            hiResLabel = hiResLabel,
                            palette = palette,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    2 -> {
                        val plainLines = plain?.lines ?: emptyList()
                        val isCentered = align == InkTabletLyricAlign.CENTER
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clipToBounds()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .padding(
                                        start = if (isCentered) 24.dp else 32.dp,
                                        end = 24.dp,
                                        top = 36.dp,
                                        bottom = 48.dp
                                    ),
                                horizontalAlignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start,
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                plainLines.forEach { text ->
                                    if (text.isBlank()) {
                                        Spacer(Modifier.height(8.dp))
                                    } else {
                                        Text(
                                            text = text,
                                            fontFamily = FontFamily.Serif,
                                            fontSize = 18.sp,
                                            lineHeight = 28.sp,
                                            letterSpacing = 0.8.sp,
                                            color = palette.inkSub,
                                            textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                                        )
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        val lines = synced?.lines ?: return@AnimatedContent
                        val hasKaraoke = remember(lines) { lines.any { !it.segments.isNullOrEmpty() } }
                        val lyricPosProvider = remember(positionMsProvider, offsetMs) {
                            { positionMsProvider() - offsetMs }
                        }
                        val smoothPos = rememberSmoothPositionProvider(
                            positionMsProvider = lyricPosProvider,
                            isPlaying = isPlaying,
                            alignmentKey = offsetMs,
                            stepMs = if (hasKaraoke) 33L else 50L
                        )
                        val nextTimes = remember(lines) { lyricNextTimes(lines.map { it.timeMs }) }
                        val current by remember(lines, smoothPos) {
                            derivedStateOf { lines.indexAt(smoothPos.longValue) }
                        }

                        val stage = remember(song.id, lines) {
                            mutableFloatStateOf(current.coerceAtLeast(0).toFloat())
                        }
                        val maxStage = remember(lines) { lines.lastIndex.toFloat().coerceAtLeast(0f) }
                        val lastTouch = remember(song.id, lines) { longArrayOf(0L) }
                        var dragging by remember(song.id, lines) { mutableStateOf(false) }
                        val scope = rememberCoroutineScope()
                        val latestScrollHaptic by rememberUpdatedState(scrollHaptic)
                        val settleJob = remember(song.id, lines) { arrayOfNulls<Job>(1) }
                        val returnJob = remember(song.id, lines) { arrayOfNulls<Job>(1) }

                        suspend fun animateStage(target: Float, spec: AnimationSpec<Float>) {
                            val anim = Animatable(stage.floatValue)
                            anim.animateTo(target.coerceIn(0f, maxStage), spec) { stage.floatValue = value }
                        }

                        fun scheduleReturn() {
                            returnJob[0]?.cancel()
                            returnJob[0] = scope.launch {
                                delay(5_000L)
                                if (dragging) return@launch
                                val target = current.coerceAtLeast(0).toFloat()
                                if (abs(target - stage.floatValue) < 0.001f) return@launch
                                settleJob[0]?.cancel()
                                animateStage(target, tween(420, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                            }
                        }

                        var pendingSeek by remember(song.id, lines) { mutableStateOf<Pair<Int, Long>?>(null) }
                        val effectiveCurrent = pendingSeek?.let { (idx, at) ->
                            if (idx != current && android.os.SystemClock.uptimeMillis() - at < 1_500L) idx else current
                        } ?: current
                        LaunchedEffect(current) {
                            if (pendingSeek?.first == current) pendingSeek = null
                        }

                        fun settleTo(target: Float, fromClick: Boolean = false) {
                            lastTouch[0] = if (fromClick) 0L else android.os.SystemClock.uptimeMillis()
                            returnJob[0]?.cancel()
                            settleJob[0]?.cancel()
                            settleJob[0] = scope.launch {
                                animateStage(target, tween(280, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
                            }
                        }

                        LaunchedEffect(effectiveCurrent, dragging) {
                            if (dragging) return@LaunchedEffect
                            if (android.os.SystemClock.uptimeMillis() - lastTouch[0] < 5_000L) return@LaunchedEffect
                            val target = effectiveCurrent.coerceAtLeast(0).toFloat()
                            if (abs(target - stage.floatValue) < 0.001f) return@LaunchedEffect
                            if (abs(target - stage.floatValue) > 3f) {
                                stage.floatValue = target
                            } else {
                                animateStage(target, spring(dampingRatio = 0.88f, stiffness = 128f))
                            }
                        }

                        AnimatedContent(
                            targetState = align,
                            transitionSpec = {
                                fadeIn(tween(220, easing = FastOutSlowInEasing))
                                    .togetherWith(fadeOut(tween(150, easing = FastOutSlowInEasing)))
                            },
                            label = "inkTabletAlignSwitch"
                        ) { curAlign ->
                            val isCentered = curAlign == InkTabletLyricAlign.CENTER
                            // 零离屏 FBO、零实色遮罩：由逐行按垂直坐标自然衰减 alpha，
                            // 让宣纸底纹与底部远山在右栏歌词背后完全通透连续，杜绝色块与分割线。
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                            ) {
                                val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                                val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                                val horizontalStart = with(density) { (if (isCentered) 24.dp else 32.dp).toPx() }
                                val horizontalEnd = with(density) { 24.dp.toPx() }
                                val textWidth = (w - horizontalStart - horizontalEnd).coerceAtLeast(1f)
                                val textWidthDp = with(density) { textWidth.toDp() }

                                val fontScale = (prefs.lyricsFontSizeSp / 18f).coerceIn(0.84f, 1.28f)
                                val baseActiveSp = 24.5f * fontScale
                                val longActiveSp = 21f * fontScale
                                val idleSp = 16.5f * fontScale
                                val transActiveSp = 13f * fontScale
                                val transIdleSp = 11.5f * fontScale

                                val heights = remember(lines, textWidth, fontScale, density) {
                                    lines.map { line ->
                                        val isLong = line.text.length >= 18
                                        val mainSp = if (isLong) longActiveSp else baseActiveSp
                                        val mainStyle = TextStyle(
                                            fontFamily = FontFamily.Serif,
                                            fontSize = mainSp.sp,
                                            lineHeight = (mainSp * 1.46f).sp,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 1.sp
                                        )
                                        val mainH = if (line.text.isBlank()) {
                                            with(density) { 24.dp.toPx() }.toInt()
                                        } else {
                                            measurer.measure(
                                                AnnotatedString(line.text),
                                                mainStyle,
                                                constraints = Constraints(maxWidth = textWidth.toInt().coerceAtLeast(1))
                                            ).size.height
                                        }
                                        val transH = line.translation?.let { tr ->
                                            measurer.measure(
                                                AnnotatedString(tr),
                                                TextStyle(
                                                    fontFamily = FontFamily.Serif,
                                                    fontSize = transActiveSp.sp,
                                                    lineHeight = (transActiveSp * 1.48f).sp
                                                ),
                                                constraints = Constraints(maxWidth = textWidth.toInt().coerceAtLeast(1))
                                            ).size.height + with(density) { 6.dp.toPx() }.toInt()
                                        } ?: 0
                                        mainH + transH + with(density) { 22.dp.toPx() }
                                    }
                                }

                                val centers = remember(heights, density) {
                                    val minSlot = with(density) { 54.dp.toPx() }
                                    val gap = with(density) { 12.dp.toPx() }
                                    lyricStageCenters(heights, minSlot, gap)
                                }

                                val a = stage.floatValue
                                val anchorCenter = lyricStageAnchor(centers, a)
                                val from = maxOf(0, floor(a).toInt() - 5)
                                val to = minOf(lines.lastIndex, ceil(a).toInt() + 6)
                                val anchorFrac = 0.43f

                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(centers) {
                                            if (centers.size < 2) return@pointerInput
                                            val tracker = VelocityTracker()
                                            detectVerticalDragGestures(
                                                onDragStart = {
                                                    settleJob[0]?.cancel()
                                                    returnJob[0]?.cancel()
                                                    tracker.resetTracking()
                                                    dragging = true
                                                    lastTouch[0] = android.os.SystemClock.uptimeMillis()
                                                },
                                                onDragCancel = {
                                                    dragging = false
                                                    scheduleReturn()
                                                },
                                                onDragEnd = {
                                                    dragging = false
                                                    lastTouch[0] = android.os.SystemClock.uptimeMillis()
                                                    val velocity = tracker.calculateVelocity().y
                                                    if (abs(velocity) > 140f) {
                                                        val travel = -velocity * 0.19f
                                                        val base = lyricStageAnchor(centers, stage.floatValue)
                                                        settleTo(lyricIndexAtCenter(centers, base + travel))
                                                    }
                                                    scheduleReturn()
                                                }
                                            ) { change, dragAmount ->
                                                change.consume()
                                                val base = lyricStageAnchor(centers, stage.floatValue)
                                                val next = (base - dragAmount).coerceIn(centers.first(), centers.last())
                                                val snapped = lyricIndexAtCenter(centers, next)
                                                val lineBefore = round(stage.floatValue).toInt()
                                                stage.floatValue = snapped
                                                if (latestScrollHaptic && round(snapped).toInt() != lineBefore) hapticTick(context)
                                                tracker.addPosition(change.uptimeMillis, change.position)
                                                lastTouch[0] = android.os.SystemClock.uptimeMillis()
                                            }
                                        }
                                ) {
                                    for (index in from..to) {
                                        key(index) {
                                            val line = lines[index]
                                            val diff = index - a
                                            val absDiff = abs(diff)
                                            val t = (1f - absDiff).coerceIn(0f, 1f)
                                            val emphasis = t * t * (3f - 2f * t)
                                            val edge = (5.4f - absDiff * 0.85f).coerceIn(0f, 1f)
                                            val isCurrent = index == effectiveCurrent
                                            val isPast = index < effectiveCurrent
                                            val isLong = line.text.length >= 18

                                            val activeSp = if (isLong) longActiveSp else baseActiveSp
                                            val idleScale = (idleSp / activeSp).coerceIn(0.62f, 0.84f)
                                            val rowScale = idleScale + (1f - idleScale) * emphasis
                                            val yPos = h * anchorFrac + (centers[index] - anchorCenter)
                                            val yFrac = yPos / h
                                            val topFadeRaw = ((yFrac - 0.03f) / 0.17f).coerceIn(0f, 1f)
                                            val bottomFadeRaw = ((0.95f - yFrac) / 0.22f).coerceIn(0f, 1f)
                                            val topFade = topFadeRaw * topFadeRaw * (3f - 2f * topFadeRaw)
                                            val bottomFade = bottomFadeRaw * bottomFadeRaw * (3f - 2f * bottomFadeRaw)
                                            val rowAlpha = edge * topFade * bottomFade

                                            val rowColor = when {
                                                isCurrent -> palette.inkCurrent
                                                isPast -> palette.inkPast
                                                else -> lerp(palette.inkUnsung, palette.inkCurrent, emphasis * 0.42f)
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.CenterStart)
                                                    .width(textWidthDp)
                                                    .graphicsLayer {
                                                        transformOrigin = TransformOrigin(if (isCentered) 0.5f else 0f, 0.5f)
                                                        translationX = horizontalStart
                                                        translationY = yPos - h / 2f
                                                        scaleX = rowScale
                                                        scaleY = rowScale
                                                        alpha = rowAlpha
                                                    }
                                                    .zIndex(emphasis + 1f)
                                                    .then(
                                                        if (rowAlpha > 0.05f) Modifier.clickable(
                                                            interactionSource = remember { MutableInteractionSource() },
                                                            indication = null
                                                        ) {
                                                            pendingSeek = index to android.os.SystemClock.uptimeMillis()
                                                            onSeek(line.timeMs)
                                                            settleTo(index.toFloat(), fromClick = true)
                                                        } else Modifier
                                                    )
                                                    .padding(vertical = 4.dp)
                                            ) {
                                                // 左齐长卷模式：当前句左侧 2.5dp 墨笔竖标
                                                if (!isCentered && emphasis > 0.04f) {
                                                    Box(
                                                        Modifier
                                                            .align(Alignment.CenterStart)
                                                            .graphicsLayer {
                                                                translationX = with(density) { -15.dp.toPx() }
                                                                scaleY = 0.25f + 0.75f * emphasis
                                                                alpha = emphasis * 0.88f
                                                            }
                                                            .width(2.5.dp)
                                                            .height(26.dp)
                                                            .clip(RoundedCornerShape(2.dp))
                                                            .background(palette.accentLine)
                                                    )
                                                }

                                                Column(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalAlignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start
                                                ) {
                                                    if (line.text.isBlank()) {
                                                        Row(
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            modifier = Modifier.padding(vertical = 4.dp)
                                                        ) {
                                                            repeat(3) { dotIdx ->
                                                                Box(
                                                                    Modifier
                                                                        .size((5f + emphasis * 1.5f).dp)
                                                                        .clip(CircleShape)
                                                                        .background(
                                                                            palette.accentLine.copy(
                                                                                alpha = (0.28f + emphasis * 0.45f) * (1f - dotIdx * 0.12f)
                                                                            )
                                                                        )
                                                                )
                                                            }
                                                        }
                                                    } else if (isCurrent) {
                                                        InkBrushLineText(
                                                            line = line,
                                                            nextMs = nextTimes.getOrNull(index),
                                                            durationMs = (durationMs - offsetMs).coerceAtLeast(0L),
                                                            smoothPos = smoothPos,
                                                            palette = palette,
                                                            fontSize = activeSp.sp,
                                                            lineHeight = (activeSp * 1.46f).sp,
                                                            textAlign = if (isCentered) TextAlign.Center else TextAlign.Start,
                                                            enableWetShadow = false
                                                        )
                                                    } else {
                                                        Text(
                                                            text = line.text,
                                                            fontFamily = FontFamily.Serif,
                                                            fontSize = activeSp.sp,
                                                            lineHeight = (activeSp * 1.46f).sp,
                                                            fontWeight = FontWeight.Normal,
                                                            letterSpacing = 0.8.sp,
                                                            color = rowColor,
                                                            textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                                                        )
                                                    }

                                                    line.translation?.let { tr ->
                                                        Spacer(Modifier.height(5.dp))
                                                        Text(
                                                            text = tr,
                                                            fontFamily = FontFamily.Serif,
                                                            fontSize = (transIdleSp + (transActiveSp - transIdleSp) * emphasis).sp,
                                                            lineHeight = (transActiveSp * 1.46f).sp,
                                                            color = lerp(palette.inkSubDim, palette.inkSub, emphasis),
                                                            textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                                                        )
                                                    }

                                                    // 居中雅正模式：当前句底部短横水墨饰线
                                                    if (isCentered && emphasis > 0.08f) {
                                                        Spacer(Modifier.height(7.dp))
                                                        Box(
                                                            Modifier
                                                                .width(28.dp)
                                                                .height(1.2.dp)
                                                                .graphicsLayer {
                                                                    scaleX = 0.35f + 0.65f * emphasis
                                                                    alpha = emphasis * 0.76f
                                                                }
                                                                .background(palette.accentLine)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
