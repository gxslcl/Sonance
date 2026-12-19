package com.sonance.player.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.InkLyricVariant
import com.sonance.player.data.InkPaperTheme
import com.sonance.player.data.OnlineCover
import kotlinx.coroutines.withContext
import com.sonance.player.data.Prefs
import com.sonance.player.data.Song
import com.sonance.player.data.formatDuration
import com.sonance.player.playback.AudioVisualizer
import com.sonance.player.playback.PcmBus
import com.sonance.player.playback.VizCalibrationPhase
import com.sonance.player.playback.VizSyncState
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.GlassStyle
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.solidSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.SolidColor
import com.sonance.player.playback.VizPhysics
import kotlin.math.roundToInt

/** 可视化样式 */
enum class VizStyle(val label: String) {
    BARS("直立柱"),
    MIRROR("镜像柱"),
    WAVE("波形"),
    INK_MOUNTAIN("水墨山峦"),
    INK_GUQIN("古琴墨丝"),
    INK_BAMBOO("青绿墨韵");

    val isInkStyle: Boolean get() = this == INK_MOUNTAIN || this == INK_GUQIN || this == INK_BAMBOO
}

/**
 * 律动柱配色。
 *
 * [SKIN] 是"跟随皮肤"，其余是固定色板 —— 每档给一个主色 + 一个暗色，
 * 暗色用于柱底和反射，这样一根柱子从下到上有明暗过渡，不是一块死色。
 */
enum class VizColor(val label: String, val main: Long, val dim: Long) {
    SKIN("跟随皮肤", 0L, 0L),
    AMBER("琥珀金", 0xFFE8A838, 0xFF7A5218),
    AQUA("青蓝", 0xFF4ECDC4, 0xFF1F5B57),
    ROSE("品红", 0xFFE0556A, 0xFF6E2233),
    JADE("翠绿", 0xFF5CC98A, 0xFF1F5B3A),
    VIOLET("紫罗兰", 0xFF9B72D9, 0xFF3E2A63),
    ICE("冰白", 0xFFE8EEF5, 0xFF5A6675),
    EMBER("霓虹橙", 0xFFFF7A45, 0xFF7A2E14),
    SKY("晴空蓝", 0xFF7EB8E8, 0xFF264A6B);

    val isSkin: Boolean get() = this == SKIN
}

/** 没有真实数据时的程序化动画周期（3 秒） */
private const val FALLBACK_PERIOD_NS = 3_000_000_000L

private const val TWO_PI = (2 * PI).toFloat()

/* ============================================================
 * 全屏律动柱（真实音频可视化）
 * ============================================================ */

@Composable
fun VisualizerOverlay(
    song: Song,
    isPlaying: Boolean,
    controlsPlaying: Boolean = isPlaying,
    positionMs: Long = 0L,
    durationMs: Long,
    prefs: Prefs,
    modifier: Modifier = Modifier,
    onPrev: () -> Unit = {},
    onPlayPause: () -> Unit = {},
    onNext: () -> Unit = {},
    /** 律动柱页底部是否显示上一曲 / 播放暂停 / 下一曲三按钮 */
    showControls: Boolean = prefs.vizShowControls,
    onShowControlsChange: (Boolean) -> Unit = { prefs.vizShowControls = it },
    /** 律动柱页自己的「隐藏状态栏」开关（**只作用于本页**） */
    hideStatusBar: Boolean = false,
    onHideStatusBarChange: (Boolean) -> Unit = {},
    positionMsProvider: (() -> Long)? = null,
    sharedBackdrop: Boolean = false,
    layerOffsetProvider: () -> Float = { 0f },
    /** 由设置页「实时精调」触发时自动展开律动柱设置弹层的递增序号 */
    externalSettingsOpenSeq: Long = 0L
) {
    val skin = LocalSkin.current

    var chromeDimmed by remember { mutableStateOf(false) }
    LaunchedEffect(hideStatusBar) {
        if (hideStatusBar) {
            delay(5000)
            chromeDimmed = true
        } else {
            chromeDimmed = false
        }
    }

    var style by remember { mutableStateOf(VizStyle.entries.getOrNull(prefs.vizStyle) ?: VizStyle.BARS) }
    var barCount by remember { mutableStateOf(prefs.vizBarCount) }
    var sensitivity by remember { mutableStateOf(prefs.vizSensitivity) }
    var mirror by remember { mutableStateOf(prefs.vizMirror) }
    var settingsOpen by remember { mutableStateOf(false) }
    LaunchedEffect(externalSettingsOpenSeq) {
        if (externalSettingsOpenSeq > 0L) settingsOpen = true
    }
    var showFps by remember { mutableStateOf(prefs.vizShowFps) }
    var showLyrics by remember { mutableStateOf(prefs.vizShowLyrics) }
    var colorIndex by remember { mutableStateOf(prefs.vizColorIndex) }
    var barWidth by remember { mutableStateOf(prefs.vizBarWidth) }
    var barSquareCap by remember { mutableStateOf(prefs.vizBarSquareCap) }

    // ===== 背景（和歌词页同一套玻璃参数，但各存一份）=====
    //
    // 这一页原来只有一条「底色 → 表面色 → 底色」的渐变，柱子飘在上面像贴纸。
    // 铺一层糊开的封面之后，画面才有"在什么东西上面动"的感觉。
    var glassStyle by remember { mutableStateOf(GlassStyle.of(prefs.vizGlassStyle)) }
    var glassBlur by remember { mutableIntStateOf(prefs.vizGlassBlurDp) }
    var glassVisibility by remember { mutableIntStateOf(prefs.vizGlassVisibility) }

    fun applyGlass(s: GlassStyle) {
        glassStyle = s
        glassBlur = s.defaultBlurDp
        glassVisibility = s.defaultVisibility
        prefs.vizGlassStyle = s.ordinal
        prefs.vizGlassBlurDp = s.defaultBlurDp
        prefs.vizGlassVisibility = s.defaultVisibility
    }

    // 背景用的封面：**整页铺开**要用大一点的图（缩略图放大再糊会全是色块）
    val context = LocalContext.current
    val vizCoverKey = remember(song.title, song.artist) { OnlineCover.keyOf(song.title, song.artist) }
    var art by remember(song.id) {
        mutableStateOf<ImageBitmap?>(
            ArtworkLoader.peekSelected(song.albumId, 512, song.uri, song.id)
                ?: ArtworkLoader.peekSelected(song.albumId, 900, song.uri, song.id)
                ?: ArtworkLoader.online(song.id)
                ?: ArtworkLoader.peekAny(song.albumId, 320, song.uri, vizCoverKey)
                ?: ArtworkLoader.peekAny(song.albumId, 512, song.uri, vizCoverKey)
        )
    }
    var artBands by remember(song.id) { mutableStateOf<List<Color>?>(null) }
    LaunchedEffect(song.albumId, song.id, song.title, song.artist) {
        val loaded = ArtworkLoader.load(
            context = context,
            albumId = song.albumId,
            sizePx = 320,
            sourceUri = song.uri,
            coverKey = vizCoverKey
        ) ?: ArtworkLoader.online(song.id)
        if (loaded != null) art = loaded
        val forBands = loaded ?: art
        artBands = if (forBands == null) null else withContext(Dispatchers.Default) {
            artBandColors(forBands)
        }
    }

    val inkPalette = remember(style, prefs.lyricsInkPaper, skin, artBands) {
        if (style.isInkStyle) {
            resolveInkPoemPalette(prefs.lyricsInkPaper, skin, artBands, InkLyricVariant.SCROLL)
        } else null
    }
    val effectiveSkin = remember(skin, inkPalette) {
        val p = inkPalette ?: return@remember skin
        skin.copy(
            isLight = !p.isNight,
            bg = p.paperMid,
            surface = p.paperTop,
            surface2 = p.paperBottom,
            border = p.inkBorder,
            text = p.inkCurrent,
            textDim = p.inkSub,
            textMuted = p.inkUnsung,
            accent = p.accentLine,
            accentDim = p.washMid
        )
    }

    // ===== 物理手感参数（全部可在设置面板里调，见 VizPhysics）=====
    var attack by remember { mutableStateOf(prefs.vizAttack) }
    var decayDamping by remember { mutableStateOf(prefs.vizDecayDamping) }
    var gravity by remember { mutableStateOf(prefs.vizGravity) }
    var peakHoldTicks by remember { mutableStateOf(prefs.vizPeakHoldTicks) }
    var showPeak by remember { mutableStateOf(prefs.vizShowPeak) }
    var emaAlpha by remember { mutableStateOf(prefs.vizEmaAlpha) }
    var syncOffsetMs by remember { mutableLongStateOf(prefs.vizLatencyMs) }

    // 选定配色；「跟随皮肤」时用皮肤强调色
    val vizColor = VizColor.entries.getOrNull(colorIndex) ?: VizColor.SKIN
    val barColor = if (vizColor.isSkin) skin.accent else Color(vizColor.main)
    val barColorDim = if (vizColor.isSkin) skin.accentDim else Color(vizColor.dim)

    // 每个柱数档位一个 Visualizer 实例，换档重建；绑定生命周期确保息屏/退后台彻底释放消费者（保住省电优化）
    val viz = remember(barCount) { AudioVisualizer(barCount) }
    var live by remember { mutableStateOf(false) }
    var syncState by remember {
        mutableStateOf(VizSyncState(fixedOffsetMs = syncOffsetMs.toInt()))
    }
    LaunchedEffect(settingsOpen, viz, syncState.phase) {
        if (!settingsOpen || syncState.phase != VizCalibrationPhase.CALIBRATING) return@LaunchedEffect
        while (true) {
            val st = viz.syncState
            syncState = st
            if (st.phase == VizCalibrationPhase.LOCKED) {
                syncOffsetMs = st.fixedOffsetMs.toLong()
                prefs.vizLatencyMs = syncOffsetMs
                break
            } else if (st.phase != VizCalibrationPhase.CALIBRATING) {
                break
            }
            delay(80L)
        }
    }
    val showFallbackNotice = rememberShowFallbackNotice(live = live, isPlaying = isPlaying)
    val overlayLifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(viz, overlayLifecycleOwner) {
        var started = false
        fun sync(state: Lifecycle.State) {
            val want = state.isAtLeast(Lifecycle.State.STARTED)
            if (want && !started) {
                live = viz.start(0)
                started = true
            } else if (!want && started) {
                viz.stop()
                started = false
            }
        }
        sync(overlayLifecycleOwner.lifecycle.currentState)
        val obs = LifecycleEventObserver { _, _ -> sync(overlayLifecycleOwner.lifecycle.currentState) }
        overlayLifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            overlayLifecycleOwner.lifecycle.removeObserver(obs)
            if (started) viz.stop()
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(LocalSkin provides effectiveSkin) {
    Box(
        modifier
            .fillMaxSize()
            .then(
                if (sharedBackdrop && inkPalette == null) Modifier
                else Modifier.background(Brush.verticalGradient(listOf(effectiveSkin.bg, effectiveSkin.surface, effectiveSkin.bg)))
            )
    ) {
        // ===== 背景层：水墨声韵走活纸宣纸画卷 + 偶发飞鸟/流星彩蛋；其余走玻璃背景（共用背景模式下跳过，避免切页拼缝）=====
        if (inkPalette != null) {
            InkShellBackdrop(
                isNight = inkPalette.isNight,
                isPlaying = isPlaying,
                modifier = Modifier.matchParentSize()
            )
            InkAmbientEasterEgg(
                isNight = inkPalette.isNight,
                isPlaying = isPlaying,
                accentColor = inkPalette.accentLine,
                modifier = Modifier.matchParentSize()
            )
        } else if (!sharedBackdrop) {
            GlassBackdrop(
                art = art,
                style = glassStyle,
                blurDp = glassBlur,
                visibility = glassVisibility,
                modifier = Modifier
                    .matchParentSize()
                    .clipToBounds()
            )
        }

        // ===== 可视化主体 =====
        VisualizerCanvas(
            viz = viz,
            live = live,
            onLiveChange = { live = it },
            isPlaying = isPlaying,
            style = style,
            mirror = mirror,
            sensitivity = sensitivity,
            showFps = showFps,
            barWidthRatio = barWidth,
            barSquareCap = barSquareCap,
            attack = attack,
            decayDamping = decayDamping,
            gravity = gravity,
            peakHoldTicks = peakHoldTicks,
            showPeak = showPeak,
            emaAlpha = emaAlpha,
            syncOffsetMs = syncOffsetMs,
            color = inkPalette?.accentLine ?: barColor,
            colorDim = inkPalette?.washMid ?: barColorDim,
            inkPalette = inkPalette,
            modifier = Modifier
                .fillMaxSize()
                .layerFling(
                    offsetProvider = layerOffsetProvider,
                    extraShiftDp = 46.dp,
                    scaleDrop = 0.10f,
                    fadeSpeed = 1.35f
                )
        )

        // ===== 底部压暗（水墨模式用极轻纸色托底，保留远山层次；共用背景模式下跳过实底避免竖向拼缝）=====
        if (inkPalette != null || !sharedBackdrop) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(if (inkPalette != null) 210.dp else 300.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            if (inkPalette != null) {
                                listOf(Color.Transparent, inkPalette.paperBottom.copy(alpha = 0.62f), inkPalette.paperBottom.copy(alpha = 0.92f))
                            } else {
                                listOf(Color.Transparent, effectiveSkin.bg.copy(alpha = 0.55f), effectiveSkin.bg)
                            }
                        )
                    )
            )
        }
        // ===== 顶部压暗 =====
        if (inkPalette == null && !sharedBackdrop) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(effectiveSkin.bg.copy(alpha = 0.88f), Color.Transparent)
                        )
                    )
            )
        }

        // ===== 顶部居中区：水墨声韵三态切换胶囊 + 频谱降级提示垂直排布，彻底杜绝重叠 =====
        if (inkPalette != null || showFallbackNotice) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 52.dp, start = 16.dp, end = 16.dp)
                    .layerFling(
                        offsetProvider = layerOffsetProvider,
                        extraShiftDp = 36.dp,
                        liftDp = 8.dp,
                        fadeSpeed = 1.45f
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (inkPalette != null) {
                    Row(
                        modifier = Modifier
                            .graphicsLayer { alpha = if (chromeDimmed) 0.18f else 1f }
                            .clip(RoundedCornerShape(99.dp))
                            .background(inkPalette.paperTop.copy(alpha = 0.78f))
                            .border(0.8.dp, inkPalette.inkBorder, RoundedCornerShape(99.dp))
                            .padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(VizStyle.INK_MOUNTAIN, VizStyle.INK_GUQIN, VizStyle.INK_BAMBOO).forEach { mode ->
                            val on = mode == style
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(if (on) inkPalette.accentLine.copy(alpha = 0.16f) else Color.Transparent)
                                    .border(
                                        width = if (on) 0.8.dp else 0.dp,
                                        color = if (on) inkPalette.accentLine.copy(alpha = 0.65f) else Color.Transparent,
                                        shape = RoundedCornerShape(99.dp)
                                    )
                                    .clickable {
                                        style = mode
                                        prefs.vizStyle = mode.ordinal
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = mode.label,
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (on) inkPalette.accentLine else inkPalette.inkSub
                                )
                            }
                        }
                    }
                }
                // 仅在持续播放中超过 1.5s 仍取不到实时频谱时如实告知（暂停/刚切歌/seek 不闪烁误报）
                if (showFallbackNotice) {
                    Text(
                        text = "未取到实时频谱（设备/权限受限）· 已回退动画",
                        style = MaterialTheme.typography.labelSmall,
                        color = inkPalette?.inkSub?.copy(alpha = 0.76f) ?: skin.textMuted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        // ===== 右上角：与全屏歌词一致的外观图标 =====
        //
        // **关闭按钮去掉了**（用户要求）：收起播放页可以左右滑动切层、
        // 也可以按系统返回键（[FullPlayer] 里有 BackHandler 把非封面层退回封面层），
        // 顶栏没必要再占一格。
        val topBarIconSize by rememberTopBarIconSize(prefs)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .layerFling(
                    offsetProvider = layerOffsetProvider,
                    extraShiftDp = 26.dp,
                    liftDp = 12.dp,
                    fadeSpeed = 1.45f
                )
                .graphicsLayer { alpha = if (chromeDimmed) 0.15f else 1f }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconAction(
                icon = if (inkPalette != null || skin.inkTheme) com.sonance.player.ui.icon.InkIcons.InkVizTune else SonanceIcons.Layers,
                contentDescription = "律动柱设置",
                onClick = { settingsOpen = true },
                iconSize = topBarIconSize.actionIconDp.dp,
                tint = if (settingsOpen) (inkPalette?.accentLine ?: effectiveSkin.accent) else (inkPalette?.topChromeTint ?: effectiveSkin.textDim)
            )
        }

        // ===== 歌名 / 歌手 / 专辑 + 进度 + 可选播控三按钮 =====
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = 28.dp,
                    end = 28.dp,
                    top = 20.dp,
                    bottom = if (showControls) 14.dp else 26.dp
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // 歌名上方那块留白：填一行当前歌词。
            // 没有同步歌词时 [LyricStrip] 会自己什么都不画，不占高度、不留占位文字。
            if (showLyrics) {
                LyricStrip(
                    song = song,
                    positionMs = positionMs,
                    prefs = prefs,
                    // 比歌词页小 5sp：这条只占屏幕底部那条压暗的带子，
                    // 太大反而会把律动柱主体压掉一块。
                    fontSizeSp = (prefs.lyricsFontSizeSp - 5).coerceIn(11, 24),
                    positionMsProvider = positionMsProvider,
                    modifier = Modifier
                        .fillMaxWidth()
                        .layerFling(
                            offsetProvider = layerOffsetProvider,
                            extraShiftDp = 76.dp,
                            fadeSpeed = 1.50f
                        )
                )
            }
            Text(
                text = song.title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = effectiveSkin.text,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.layerFling(
                    offsetProvider = layerOffsetProvider,
                    extraShiftDp = 96.dp,
                    fadeSpeed = 1.50f
                )
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.layerFling(
                    offsetProvider = layerOffsetProvider,
                    extraShiftDp = 114.dp,
                    fadeSpeed = 1.50f
                )
            ) {
                Box(Modifier.size(4.dp).background(effectiveSkin.accent, CircleShape))
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.titleSmall,
                    color = effectiveSkin.textDim,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (song.album.isNotBlank()) {
                Text(
                    text = song.album,
                    style = MaterialTheme.typography.bodySmall,
                    color = effectiveSkin.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.layerFling(
                        offsetProvider = layerOffsetProvider,
                        extraShiftDp = 128.dp,
                        fadeSpeed = 1.55f
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .layerFling(
                        offsetProvider = layerOffsetProvider,
                        extraShiftDp = 152.dp,
                        scaleDrop = 0.06f,
                        fadeSpeed = 1.55f
                    )
            ) {
                VisualizerProgressRow(
                    positionMsProvider = positionMsProvider ?: { positionMs },
                    durationMs = durationMs
                )
            }
            if (showControls) {
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .layerFling(
                            offsetProvider = layerOffsetProvider,
                            extraShiftDp = 188.dp,
                            fadeSpeed = 1.65f
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    LyricsPlayBar(
                        isPlaying = controlsPlaying,
                        onPrev = onPrev,
                        onPlayPause = onPlayPause,
                        onNext = onNext,
                        skin = effectiveSkin
                    )
                }
            }
        }

        // ===== 设置面板（保持原主题皮肤，确保弹窗卡片不透明清晰）=====
        if (settingsOpen) {
            androidx.compose.runtime.CompositionLocalProvider(LocalSkin provides skin) {
            VizSettingsPanel(
                style = style,
                barCount = barCount,
                sensitivity = sensitivity,
                mirror = mirror,
                showFps = showFps,
                showLyrics = showLyrics,
                showControls = showControls,
                colorIndex = colorIndex,
                barWidth = barWidth,
                barSquareCap = barSquareCap,
                accentPreview = barColor,
                hideStatusBar = hideStatusBar,
                onHideStatusBar = onHideStatusBarChange,
                onStyle = {
                    style = it
                    prefs.vizStyle = it.ordinal
                },
                onBarCount = {
                    barCount = it
                    prefs.vizBarCount = it
                },
                onSensitivity = {
                    sensitivity = it
                    prefs.vizSensitivity = it
                },
                onMirror = {
                    mirror = it
                    prefs.vizMirror = it
                },
                onShowFps = {
                    showFps = it
                    prefs.vizShowFps = it
                },
                onShowLyrics = {
                    showLyrics = it
                    prefs.vizShowLyrics = it
                },
                onShowControls = onShowControlsChange,
                onColor = {
                    colorIndex = it
                    prefs.vizColorIndex = it
                },
                onBarWidth = {
                    barWidth = it
                    prefs.vizBarWidth = it
                },
                onBarSquareCap = {
                    barSquareCap = it
                    prefs.vizBarSquareCap = it
                },
                attack = attack,
                decayDamping = decayDamping,
                gravity = gravity,
                peakHoldTicks = peakHoldTicks,
                showPeak = showPeak,
                emaAlpha = emaAlpha,
                onAttack = {
                    attack = it
                    prefs.vizAttack = it
                },
                onDecayDamping = {
                    decayDamping = it
                    prefs.vizDecayDamping = it
                },
                onGravity = {
                    gravity = it
                    prefs.vizGravity = it
                },
                onPeakHoldTicks = {
                    peakHoldTicks = it
                    prefs.vizPeakHoldTicks = it
                },
                onShowPeak = {
                    showPeak = it
                    prefs.vizShowPeak = it
                },
                onEmaAlpha = {
                    emaAlpha = it
                    prefs.vizEmaAlpha = it
                },
                syncOffsetMs = syncOffsetMs,
                syncState = syncState,
                isPlaying = isPlaying,
                onTriggerCalibration = {
                    if (syncState.phase == VizCalibrationPhase.CALIBRATING) {
                        viz.cancelCalibration(syncOffsetMs)
                        syncState = viz.syncState
                    } else if (!isPlaying) {
                        android.widget.Toast.makeText(context, "请先播放歌曲再点击校准", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        viz.startOneShotCalibration(syncOffsetMs)
                        syncState = viz.syncState
                    }
                },
                onStepOffset = { dir ->
                    val next = (syncOffsetMs + dir * Prefs.VIZ_LATENCY_STEP_MS)
                        .coerceIn(Prefs.MIN_VIZ_OFFSET_MS, Prefs.MAX_VIZ_OFFSET_MS)
                    syncOffsetMs = next
                    prefs.vizLatencyMs = next
                    viz.cancelCalibration(next)
                    syncState = viz.syncState
                },
                glassStyle = glassStyle,
                glassBlur = glassBlur,
                glassVisibility = glassVisibility,
                onGlassStyle = ::applyGlass,
                onGlassBlur = {
                    glassBlur = it
                    prefs.vizGlassBlurDp = it
                },
                onGlassVisibility = {
                    glassVisibility = it
                    prefs.vizGlassVisibility = it
                },
                onResetDefaults = {
                    // 黄金调校默认配置：水墨山峦 + 48 柱 + 82% 丝滑物理阻尼 + 琥珀金 + 液态玻璃
                    style = VizStyle.INK_MOUNTAIN
                    prefs.vizStyle = VizStyle.INK_MOUNTAIN.ordinal
                    barCount = 48
                    prefs.vizBarCount = 48
                    sensitivity = 0.82f
                    prefs.vizSensitivity = 0.82f
                    barWidth = 0.65f
                    prefs.vizBarWidth = 0.65f
                    barSquareCap = false
                    prefs.vizBarSquareCap = false
                    colorIndex = VizColor.AMBER.ordinal
                    prefs.vizColorIndex = VizColor.AMBER.ordinal
                    attack = 0.28f
                    prefs.vizAttack = 0.28f
                    decayDamping = 5.8f
                    prefs.vizDecayDamping = 5.8f
                    gravity = 3.2f
                    prefs.vizGravity = 3.2f
                    peakHoldTicks = 36
                    prefs.vizPeakHoldTicks = 36
                    showPeak = true
                    prefs.vizShowPeak = true
                    emaAlpha = 0.56f
                    prefs.vizEmaAlpha = 0.56f
                    syncOffsetMs = 0L
                    prefs.vizLatencyMs = 0L
                    viz.cancelCalibration(0L)
                    syncState = viz.syncState
                    applyGlass(GlassStyle.LIQUID)
                    glassBlur = 48
                    prefs.vizGlassBlurDp = 48
                    glassVisibility = 90
                    prefs.vizGlassVisibility = 90
                    android.widget.Toast.makeText(context, "已恢复律动柱推荐默认配置", android.widget.Toast.LENGTH_SHORT).show()
                },
                onDismiss = { settingsOpen = false }
            )
            }
        }
    }
    }
}

/* ============================================================
 * 平板右侧面板：只读律动柱层
 * ============================================================ */

/**
 * 右侧面板的柱数固定 32。
 *
 * 需求：面板只覆盖“数量”，颜色/渐变/物理参数/样式/粗细仍跟随全局。
 * 这里用显式常量，**不读** [Prefs.vizBarCount]，所以以后全局默认值或上限
 * 怎么改都不会影响面板；手机播放页依旧走全局数量。
 */
private const val PANEL_VIS_BAR_COUNT = 32

/** 窄面板兜底：32 根柱之间至少留 2dp 间隙，避免糊成一片 */
private val PANEL_MIN_BAR_GAP = 2.dp

/**
 * 右侧面板的律动柱层。
 *
 * 和全屏律动柱复用同一条真实数据链路（[AudioVisualizer] → `PcmBus` → [VizPhysics]），
 * 几何按 `size.height / width` 的百分比算，所以面板变矮时柱子会整体等比缩放，
 * 不需要额外适配。样式/配色/粗细/物理手感均读取全局设置，但**没有任何设置入口**：
 * 没有齿轮、没有设置面板，面板里也放不下这些控件。
 *
 * 取不到实时频谱时仍会走同一套物理回退动画，并在顶部如实标注（和全屏页一致）。
 */
@Composable
fun PanelVisualizer(
    isPlaying: Boolean,
    prefs: Prefs,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current

    // 面板是只读预览：参数只在进入时读一次，手机设置页改了下一次切层/换歌自然生效
    val style = remember { VizStyle.entries.getOrNull(prefs.vizStyle) ?: VizStyle.BARS }
    // ★ 面板固定 32 根：显式覆盖，**不读** prefs.vizBarCount。
    // 手机播放页仍是全局数量；以后把全局默认/上限改成别的值，这里也不受影响。
    val barCount = PANEL_VIS_BAR_COUNT
    val sensitivity = remember { prefs.vizSensitivity }
    val mirror = remember { prefs.vizMirror }
    val colorIndex = remember { prefs.vizColorIndex }
    val barWidth = remember { prefs.vizBarWidth }
    val barSquareCap = remember { prefs.vizBarSquareCap }
    val attack = remember { prefs.vizAttack }
    val decayDamping = remember { prefs.vizDecayDamping }
    val gravity = remember { prefs.vizGravity }
    val peakHoldTicks = remember { prefs.vizPeakHoldTicks }
    val showPeak = remember { prefs.vizShowPeak }
    val emaAlpha = remember { prefs.vizEmaAlpha }
    val syncOffsetMs = remember { prefs.vizLatencyMs }

    val vizColor = VizColor.entries.getOrNull(colorIndex) ?: VizColor.SKIN
    val barColor = if (vizColor.isSkin) skin.accent else Color(vizColor.main)
    val barColorDim = if (vizColor.isSkin) skin.accentDim else Color(vizColor.dim)

    val viz = remember(barCount) { AudioVisualizer(barCount) }
    var live by remember { mutableStateOf(false) }
    val showFallbackNotice = rememberShowFallbackNotice(live = live, isPlaying = isPlaying)
    val panelLifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(viz, panelLifecycleOwner) {
        var started = false
        fun sync(state: Lifecycle.State) {
            val want = state.isAtLeast(Lifecycle.State.STARTED)
            if (want && !started) {
                live = viz.start(0)
                started = true
            } else if (!want && started) {
                viz.stop()
                started = false
            }
        }
        sync(panelLifecycleOwner.lifecycle.currentState)
        val obs = LifecycleEventObserver { _, _ -> sync(panelLifecycleOwner.lifecycle.currentState) }
        panelLifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            panelLifecycleOwner.lifecycle.removeObserver(obs)
            if (started) viz.stop()
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(skin.bg, skin.surface, skin.bg)))
    ) {
        // 柱宽比继续跟随全局设置，只在 32 根柱会把间隙压没时才收窄：
        // 以“至少留 2dp 间隙”为上限反推比例，面板够宽时全局值原样生效。
        // 只影响本面板的绘制参数，不改全局设置；数量始终是 32。
        val density = LocalDensity.current
        val slotPx = with(density) { (maxWidth / barCount).toPx() }
        val minGapPx = with(density) { PANEL_MIN_BAR_GAP.toPx() }
        val fittedRatio = if (slotPx > 0f) 1f - minGapPx / slotPx else 1f
        val effectiveBarWidth = barWidth.coerceAtMost(fittedRatio.coerceIn(0.25f, 1f))

        VisualizerCanvas(
            viz = viz,
            live = live,
            onLiveChange = { live = it },
            isPlaying = isPlaying,
            style = style,
            mirror = mirror,
            sensitivity = sensitivity,
            showFps = false,
            barWidthRatio = effectiveBarWidth,
            barSquareCap = barSquareCap,
            attack = attack,
            decayDamping = decayDamping,
            gravity = gravity,
            peakHoldTicks = peakHoldTicks,
            showPeak = showPeak,
            emaAlpha = emaAlpha,
            syncOffsetMs = syncOffsetMs,
            color = barColor,
            colorDim = barColorDim,
            modifier = Modifier.fillMaxSize()
        )

        // 仅在持续播放超过 1.5s 仍拿不到真实频谱时才提示，避免暂停/切歌瞬间误报
        if (showFallbackNotice) {
            Text(
                "未取到实时频谱 · 已回退动画",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun rememberShowFallbackNotice(live: Boolean, isPlaying: Boolean): Boolean {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(live, isPlaying) {
        if (!isPlaying || live) {
            show = false
        } else {
            delay(1_500L)
            show = true
        }
    }
    return show
}

/* ============================================================
 * 画布
 * ============================================================ */

@Composable
private fun VisualizerCanvas(
    viz: AudioVisualizer,
    live: Boolean,
    onLiveChange: (Boolean) -> Unit,
    isPlaying: Boolean,
    style: VizStyle,
    mirror: Boolean,
    sensitivity: Float,
    showFps: Boolean,
    barWidthRatio: Float,
    barSquareCap: Boolean = false,
    /** 上升系数（每 1/60 秒逼近目标的比例） */
    attack: Float,
    /** 空气阻尼系数（1/秒） */
    decayDamping: Float,
    /** 重力加速度（单位/秒²） */
    gravity: Float,
    /** 峰值悬停时长（60fps 基准的帧数） */
    peakHoldTicks: Int,
    /** 是否画峰值条 */
    showPeak: Boolean,
    /** EMA 平滑系数 */
    emaAlpha: Float,
    /** 已固定的相对偏移（ms，-500..+1000） */
    syncOffsetMs: Long = 0L,
    color: Color,
    colorDim: Color,
    inkPalette: InkPoemPalette? = null,
    modifier: Modifier = Modifier
) {
    /**
     * 每帧自增的帧时钟。
     *
     * 关键：它必须在绘制阶段被**无条件**读取，否则写它不会让画布失效。
     * 之前 `frameNanos.longValue` 只在 `if (live)` 的 else 分支里读，
     * 导致 live=true 时整块画布完全不重绘 —— 这就是"只有 1~5 帧"的直接原因。
     */
    val frameTick = remember { mutableLongStateOf(0L) }

    // 帧率统计
    val framesInWindow = remember { intArrayOf(0) }
    var fps by remember { mutableIntStateOf(0) }

    /** 物理状态机。柱数变了要重建（和 viz 同一个 key） */
    val physics = remember(viz) {
        VizPhysics(
            bars = viz.bars,
            attackFactor = attack,
            decayDamping = decayDamping,
            gravity = gravity,
            peakHoldTicks = peakHoldTicks,
            peakEnabled = showPeak
        )
    }

    // 设置面板改了参数 → 实时同步进物理。
    // 用 SideEffect 而不是重建对象：重建会丢掉当前的运动状态，柱子会瞬间归零。
    SideEffect {
        physics.attackFactor = attack
        physics.decayDamping = decayDamping
        physics.gravity = gravity
        physics.peakHoldTicks = peakHoldTicks
        physics.peakEnabled = showPeak
        viz.emaAlpha = emaAlpha
        viz.syncOffsetMs = syncOffsetMs
    }

    /** 物理的输入：目标高度。live 时是 FFT 结果，否则是程序化回退动画 */
    val targets = remember(viz) { FloatArray(viz.bars) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var acquired = false
        fun sync(state: Lifecycle.State) {
            val want = state.isAtLeast(Lifecycle.State.STARTED)
            if (want && !acquired) {
                PcmBus.acquireConsumer()
                acquired = true
            } else if (!want && acquired) {
                PcmBus.releaseConsumer()
                acquired = false
            }
        }
        sync(lifecycleOwner.lifecycle.currentState)
        val observer = LifecycleEventObserver { _, _ -> sync(lifecycleOwner.lifecycle.currentState) }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (acquired) PcmBus.releaseConsumer()
        }
    }

    /**
     * ★ 帧回调：**采样与渲染解耦**，物理迭代由它驱动。
     *
     * `withFrameNanos` 底层就是 `Choreographer.postFrameCallback`
     * （Compose 的 `AndroidUiFrameClock` 封装了它），而且协程取消时自动摘除回调 ——
     * 比裸用 Choreographer 少一份"忘记 removeFrameCallback"的风险。
     *
     * ## 为什么物理必须放在这里，而不是 onDrawBehind 里
     *
     * 1. **掉帧不能丢物理**。放在绘制阶段的话，某一帧被跳过（滚动、卡顿）就少迭代一次，
     *    按帧衰减的模型下柱子会一顿一顿的。放这里之后，掉帧只是让下一帧的 dt 变大，
     *    物理照样按真实时间推进。
     * 2. **按 dt 积分才能帧率无关**。这里传的是**真实经过的秒数**，
     *    所以 60Hz 和 120Hz 迭代同样时长会得到同样的结果（见 VizPhysics 的注释）。
     *
     * 采样侧（FFT）在 `Dispatchers.Default` 上跑、由音频缓冲驱动（20~40Hz），
     * 和这条 60/120Hz 的渲染循环完全独立 —— 两者只通过 `viz.levels` 这个数组交换数据。
     */
    LaunchedEffect(physics, live, isPlaying, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            var settledTicks = 0
            // 解除人为 15.5ms 锁帧：跟随屏幕原生 VSync（60/90/120Hz 全速丝滑渲染），
            // 暂停且柱子落回静止态后依然自动退出循环（0fps 休眠），兼顾极致流畅与低功耗。
            while (true) {
                withFrameNanos { nanos ->
                    val dt = if (lastNanos == 0L) {
                        1f / 60f
                    } else {
                        ((nanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    }
                    lastNanos = nanos

                    val n = viz.bars
                    if (live) {
                        val lv = viz.levels
                        var i = 0
                        while (i < n) {
                            targets[i] = if (i < lv.size) lv[i] else 0f
                            i++
                        }
                    } else {
                        // 回退动画也过物理 —— 取不到频谱时的观感和真实数据一致，
                        // 而不是另外一套生硬的动画
                        val phase = (nanos % FALLBACK_PERIOD_NS) / FALLBACK_PERIOD_NS.toFloat() * TWO_PI
                        var i = 0
                        while (i < n) {
                            targets[i] = if (isPlaying) proceduralAmp(i, n, phase) else 0.06f
                            i++
                        }
                    }

                    physics.step(targets, dt)
                    if (live && isPlaying) {
                        viz.submitDisplayedLevels(physics.pos)
                    }

                    // ★ 唯一的重绘触发点。frameTick 在 onDrawBehind 里被读，
                    // 所以写它只让这一层重绘、不触发重组。
                    frameTick.longValue = nanos
                    framesInWindow[0]++

                    if (!isPlaying) {
                        val restTarget = if (live) 0f else 0.06f
                        var maxDiff = 0f
                        val hArr = physics.pos
                        val pArr = physics.peak
                        var idx = 0
                        while (idx < n) {
                            val dh = kotlin.math.abs(hArr[idx] - restTarget)
                            val dp = kotlin.math.abs(pArr[idx] - restTarget)
                            if (dh > maxDiff) maxDiff = dh
                            if (dp > maxDiff) maxDiff = dp
                            idx++
                        }
                        if (maxDiff < 0.004f) settledTicks++ else settledTicks = 0
                    } else {
                        settledTicks = 0
                    }
                }
                // 暂停且所有柱子与峰值帽完全落回静止态后退出 120Hz 帧循环（0fps 休眠）
                if (!isPlaying && settledTicks >= 16) break
            }
        }
    }

    if (showFps) {
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(1000)
                    fps = framesInWindow[0]
                    framesInWindow[0] = 0
                }
            }
        }
    }

    // FFT 工作线程：整条流水线（环形缓冲读取 + 加窗 + FFT + 频段映射）
    // 全部挪到 Dispatchers.Default，主线程只负责绘制。
    // 仅在界面前台可见（STARTED）期间运行，退居后台或息屏立即挂起；
    // poll() 内部还有"新数据门控"，没有新 PCM 时直接返回，不会空转 FFT。
    LaunchedEffect(viz, sensitivity, isPlaying, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // 置 null 确保首次轮询必然同步当前 live 状态，彻底消除进入页面后“已出声但一直卡在回退动画”的竞态
            var lastLive: Boolean? = null
            withContext(Dispatchers.Default) {
                while (isActive) {
                    val ready = PcmBus.ready
                    val polledOk = if (ready) {
                        viz.poll(sensitivity, isPlaying)
                    } else {
                        false
                    }
                    if (!polledOk) {
                        viz.decayToZero()
                    }
                    val nowLive = if (isPlaying) (ready && polledOk) else ready
                    if (nowLive != lastLive) {
                        lastLive = nowLive
                        withContext(Dispatchers.Main) { onLiveChange(nowLive) }
                    }
                    // 播放时 8ms（125Hz）低延迟轮询以匹配 120Hz 屏幕（poll 内置新数据门控，无新数据 <1μs 即返回）；暂停时 120ms
                    delay(if (isPlaying) 8L else 120L)
                }
            }
        }
    }

    val drawModifier = modifier
        // 独立 RenderNode：这样每帧失效只重录这一层，不会把覆盖层里的
        // 背景渐变 / 歌名文字 / 进度条 / 图标全部重录一遍
        .graphicsLayer()
        .drawWithCache {
            val w = size.width
            val h = size.height
            val n = viz.bars

            // 几何参数：区分直立柱底部基准线与镜像柱中心对称黄金线
            val slot = w / n
            val barW = (slot * barWidthRatio).coerceIn(1f, 20.dp.toPx())
            val gap = slot - barW
            val capR = (barW * 0.46f).coerceIn(1.dp.toPx(), barW * 0.5f)
            val glowPad = (barW * 0.18f).coerceIn(0.6.dp.toPx(), 2.dp.toPx())

            val base = h * 0.78f
            val maxH = h * 0.68f
            val mirrorCy = h * 0.48f
            val mirrorUpMax = h * 0.35f
            val mirrorDownMax = h * 0.30f
            val mirrorHalfGap = 1.2.dp.toPx()
            val reflectPad = 2.dp.toPx()

            // ---- 精工光感画笔：缓存，绘制期零分配 ----
            val highlightTop = lerp(color, Color.White, 0.34f)
            val upBrush = Brush.verticalGradient(
                0.00f to highlightTop.copy(alpha = 0.98f),
                0.35f to color.copy(alpha = 0.94f),
                1.00f to colorDim.copy(alpha = 0.78f),
                startY = base - maxH,
                endY = base
            )
            val barGlowBrush = Brush.verticalGradient(
                0.00f to highlightTop.copy(alpha = 0.16f),
                0.60f to color.copy(alpha = 0.08f),
                1.00f to Color.Transparent,
                startY = base - maxH,
                endY = base
            )
            val reflectBrush = Brush.verticalGradient(
                0.00f to color.copy(alpha = 0.24f),
                0.55f to colorDim.copy(alpha = 0.09f),
                1.00f to Color.Transparent,
                startY = base + reflectPad,
                endY = base + reflectPad + maxH * 0.46f
            )

            // 镜像柱上下双对称画笔：以 mirrorCy 为轴，上翼清亮透彻，下翼柔和镜面渐隐
            val mirrorUpBrush = Brush.verticalGradient(
                0.00f to highlightTop.copy(alpha = 0.98f),
                0.42f to color.copy(alpha = 0.94f),
                1.00f to lerp(color, colorDim, 0.35f).copy(alpha = 0.84f),
                startY = mirrorCy - mirrorHalfGap - mirrorUpMax,
                endY = mirrorCy - mirrorHalfGap
            )
            val mirrorUpGlowBrush = Brush.verticalGradient(
                0.00f to highlightTop.copy(alpha = 0.14f),
                1.00f to color.copy(alpha = 0.04f),
                startY = mirrorCy - mirrorHalfGap - mirrorUpMax,
                endY = mirrorCy - mirrorHalfGap
            )
            val mirrorDownBrush = Brush.verticalGradient(
                0.00f to color.copy(alpha = 0.72f),
                0.45f to colorDim.copy(alpha = 0.38f),
                1.00f to colorDim.copy(alpha = 0.10f),
                startY = mirrorCy + mirrorHalfGap,
                endY = mirrorCy + mirrorHalfGap + mirrorDownMax
            )

            // 两端渐隐水平精密发丝基准线
            val axisFadeStops = arrayOf(
                0.00f to Color.Transparent,
                0.16f to color.copy(alpha = 0.24f),
                0.50f to highlightTop.copy(alpha = 0.34f),
                0.84f to color.copy(alpha = 0.24f),
                1.00f to Color.Transparent
            )
            val baseAxisBrush = Brush.horizontalGradient(*axisFadeStops)
            val baseAxisStroke = 0.85.dp.toPx()

            // ---- 零分配合批 Path：全部用原生 Android Path.addRoundRect 构筑圆顶微胶囊 ----
            val barPath = Path()
            val barAndroidPath = barPath.asAndroidPath()
            val barGlowPath = Path()
            val barGlowAndroidPath = barGlowPath.asAndroidPath()
            val mirrorDownPath = Path()
            val mirrorDownAndroidPath = mirrorDownPath.asAndroidPath()
            val reflectPath = Path()
            val reflectAndroidPath = reflectPath.asAndroidPath()

            // 精致悬浮峰值微胶囊
            val peakPath = Path()
            val peakAndroidPath = peakPath.asAndroidPath()
            val mirrorLowPeakPath = Path()
            val mirrorLowPeakAndroidPath = mirrorLowPeakPath.asAndroidPath()
            val peakBrush = SolidColor(highlightTop.copy(alpha = 0.92f))
            val mirrorLowPeakBrush = SolidColor(color.copy(alpha = 0.42f))
            val peakH = 2.1.dp.toPx()
            val peakRx = peakH * 0.5f

            // ---- 波形用的 Path / Stroke：复用 ----
            val waveCy = h * 0.5f
            val waveMax = h * 0.25f
            val waveStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            val waveLine = Path()
            val waveFill = Path()

            // ---- 水墨声韵复用 Path / Stroke（零逐帧分配）----
            val inkPathA = Path()
            val inkPathB = Path()
            val inkRidgeStroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
            val guqinMainStroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round)
            val guqinThinStroke = Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round)
            val fallbackInkNight = color.red * 0.299f + color.green * 0.587f + color.blue * 0.114f > 0.55f
            val inkAccent = inkPalette?.accentLine ?: color
            val inkWashFar = inkPalette?.washFar ?: colorDim.copy(alpha = 0.65f)
            val inkWashMid = inkPalette?.washMid ?: colorDim
            val inkWashNear = inkPalette?.washNear ?: color
            val inkSeal = inkPalette?.sealRed ?: Color(0xFFB53A30)
            val inkIsNight = inkPalette?.isNight ?: fallbackInkNight

            onDrawBehind {
                // ★ 无条件读帧时钟：这是画布每帧失效的唯一保证，不要挪进任何分支
                val tick = frameTick.longValue

                // 物理已经在帧回调里推进完了（见上面那条 LaunchedEffect），
                // 这里**只读结果**，不做任何计算。
                //
                // 老实现在这里做插值：`display[j] = cur + (target-cur) * 0.62f / 0.13f`。
                // 那两个系数是**按帧**的，所以 120Hz 屏上的衰减速度是 60Hz 的两倍 ——
                // 这正是"机械抽搐"的来源之一。整段删掉，改成读 physics.pos。
                val display = physics.pos
                val peakPos = if (showPeak) physics.peak else null

                val phase = if (live) {
                    (tick % FALLBACK_PERIOD_NS) / FALLBACK_PERIOD_NS.toFloat() * TWO_PI
                } else {
                    (tick % FALLBACK_PERIOD_NS) / FALLBACK_PERIOD_NS.toFloat() * TWO_PI
                }

                when (style) {
                    VizStyle.WAVE -> drawWave(
                        display, phase, live, isPlaying, w, waveCy, waveMax,
                        waveLine, waveFill, waveStroke, color, colorDim
                    )

                    VizStyle.INK_MOUNTAIN -> drawInkMountainSpectrum(
                        levels = display,
                        phase = phase,
                        w = w,
                        h = h,
                        fillPath = inkPathA,
                        ridgePath = inkPathB,
                        ridgeStroke = inkRidgeStroke,
                        washFar = inkWashFar,
                        washMid = inkWashMid,
                        washNear = inkWashNear,
                        accent = inkAccent,
                        isNight = inkIsNight
                    )

                    VizStyle.INK_GUQIN -> drawInkGuqinStrings(
                        levels = display,
                        phase = phase,
                        w = w,
                        h = h,
                        linePath = inkPathA,
                        mainStroke = guqinMainStroke,
                        thinStroke = guqinThinStroke,
                        accent = inkAccent,
                        seal = inkSeal,
                        isNight = inkIsNight
                    )

                    VizStyle.INK_BAMBOO -> drawInkBambooBars(
                        levels = display,
                        peaks = peakPos,
                        w = w,
                        h = h,
                        accent = inkAccent,
                        mid = inkWashMid,
                        seal = inkSeal,
                        isNight = inkIsNight
                    )

                    else -> {
                        val isMirror = style == VizStyle.MIRROR
                        barPath.reset()
                        barGlowPath.reset()
                        mirrorDownPath.reset()
                        reflectPath.reset()

                        var i = 0
                        while (i < n) {
                            val amp = display[i]
                            val x = i * slot + gap / 2f
                            val xr = x + barW

                            if (isMirror) {
                                val upBh = (mirrorUpMax * amp).coerceAtLeast(1.8f)
                                val downBh = (mirrorDownMax * amp).coerceAtLeast(1.6f)
                                val topAnchor = mirrorCy - mirrorHalfGap
                                val botAnchor = mirrorCy + mirrorHalfGap
                                val rx = minOf(capR, upBh * 0.48f)
                                val drx = minOf(capR, downBh * 0.48f)

                                barAndroidPath.addRoundRect(
                                    x, topAnchor - upBh, xr, topAnchor,
                                    rx, rx,
                                    android.graphics.Path.Direction.CW
                                )
                                if (amp > 0.14f) {
                                    barGlowAndroidPath.addRoundRect(
                                        x - glowPad, topAnchor - upBh - glowPad * 0.6f,
                                        xr + glowPad, topAnchor,
                                        rx + glowPad, rx + glowPad,
                                        android.graphics.Path.Direction.CW
                                    )
                                }
                                mirrorDownAndroidPath.addRoundRect(
                                    x, botAnchor, xr, botAnchor + downBh,
                                    drx, drx,
                                    android.graphics.Path.Direction.CW
                                )
                            } else {
                                val bh = (maxH * amp).coerceAtLeast(1.8f)
                                val rx = if (barSquareCap) 0f else minOf(capR, bh * 0.48f)
                                barAndroidPath.addRoundRect(
                                    x, base - bh, xr, base,
                                    rx, rx,
                                    android.graphics.Path.Direction.CW
                                )
                                if (amp > 0.14f) {
                                    val grx = if (barSquareCap) 0f else rx + glowPad
                                    barGlowAndroidPath.addRoundRect(
                                        x - glowPad, base - bh - glowPad * 0.6f,
                                        xr + glowPad, base,
                                        grx, grx,
                                        android.graphics.Path.Direction.CW
                                    )
                                }
                                if (mirror && bh > 4f) {
                                    val rh = (bh * 0.46f).coerceAtMost(maxH * 0.42f)
                                    val rrx = if (barSquareCap) 0f else minOf(capR * 0.78f, rh * 0.46f)
                                    reflectAndroidPath.addRoundRect(
                                        x, base + reflectPad, xr, base + reflectPad + rh,
                                        rrx, rrx,
                                        android.graphics.Path.Direction.CW
                                    )
                                }
                            }
                            i++
                        }

                        if (isMirror) {
                            drawPath(barGlowPath, mirrorUpGlowBrush)
                            drawPath(barPath, mirrorUpBrush)
                            drawPath(mirrorDownPath, mirrorDownBrush)
                            drawLine(
                                brush = baseAxisBrush,
                                start = Offset(0f, mirrorCy),
                                end = Offset(w, mirrorCy),
                                strokeWidth = baseAxisStroke
                            )
                        } else {
                            if (mirror) drawPath(reflectPath, reflectBrush)
                            drawPath(barGlowPath, barGlowBrush)
                            drawPath(barPath, upBrush)
                            drawLine(
                                brush = baseAxisBrush,
                                start = Offset(0f, base),
                                end = Offset(w, base),
                                strokeWidth = baseAxisStroke
                            )
                        }

                        // ★ 精细悬浮峰值微胶囊（全圆角微粒，镜像模式下同步呈现上下微光对称）
                        if (peakPos != null) {
                            peakPath.reset()
                            if (isMirror) mirrorLowPeakPath.reset()
                            var k = 0
                            while (k < n) {
                                val pVal = peakPos[k]
                                val x = k * slot + gap / 2f
                                if (isMirror) {
                                    val phUp = mirrorUpMax * pVal
                                    if (phUp > peakH * 2.2f) {
                                        val topY = mirrorCy - mirrorHalfGap - phUp - peakH - 1.5f
                                        peakAndroidPath.addRoundRect(
                                            x, topY, x + barW, topY + peakH,
                                            peakRx, peakRx,
                                            android.graphics.Path.Direction.CW
                                        )
                                        val phDown = mirrorDownMax * pVal
                                        val botY = mirrorCy + mirrorHalfGap + phDown + 1.5f
                                        mirrorLowPeakAndroidPath.addRoundRect(
                                            x, botY, x + barW, botY + peakH,
                                            peakRx, peakRx,
                                            android.graphics.Path.Direction.CW
                                        )
                                    }
                                } else {
                                    val ph = maxH * pVal
                                    if (ph > peakH * 2.2f) {
                                        val topY = base - ph - peakH - 1.5f
                                        peakAndroidPath.addRoundRect(
                                            x, topY, x + barW, topY + peakH,
                                            peakRx, peakRx,
                                            android.graphics.Path.Direction.CW
                                        )
                                    }
                                }
                                k++
                            }
                            drawPath(peakPath, peakBrush)
                            if (isMirror) drawPath(mirrorLowPeakPath, mirrorLowPeakBrush)
                        }
                    }
                }
            }
        }

    Box(drawModifier) {
        if (showFps) {
            Text(
                text = "$fps fps · ${viz.bars} 柱",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.75f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 14.dp, bottom = 10.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}

/**
 * 取不到真实频谱时的程序化回退动画。
 *
 * 抽成独立函数是因为它现在被**物理循环**调用（用来生成"目标值"），
 * 而不是在绘制里直接算高度 —— 这样回退动画也走同一套物理，
 * 观感和真实数据一致，而不是另外一套生硬的动画。
 *
 * 纯函数、零分配，可以安全地在每帧对每根柱子调用。
 */
private fun proceduralAmp(i: Int, n: Int, phase: Float): Float {
    val nx = (i + 0.5f) / n
    val t = phase * (1f + nx * 1.7f) + nx * 9.5f
    val a = 0.5f + 0.5f * sin(t)
    val b = 0.5f + 0.5f * sin(t * 0.43f + 1.3f)
    // 两头低、中间高的包络，看起来像一段乐句
    val env = 0.28f + 0.72f * sin(PI.toFloat() * nx)
    return (a * 0.62f + b * 0.38f) * env
}

private fun DrawScope.drawWave(
    levels: FloatArray,
    phase: Float,
    live: Boolean,
    isPlaying: Boolean,
    w: Float,
    cy: Float,
    maxH: Float,
    line: Path,
    fill: Path,
    stroke: Stroke,
    color: Color,
    colorDim: Color
) {
    val n = levels.size
    val denom = (n - 1).coerceAtLeast(1)
    val step = w / denom

    // Path 复用：不再每帧 new 两个 Path
    line.reset()
    var i = 0
    while (i < n) {
        val nx = i.toFloat() / denom
        val amp = when {
            live -> levels[i]
            isPlaying -> 0.5f + 0.5f * sin(phase * 2f + nx * 12f)
            else -> 0.05f
        }
        val y = cy - (amp - 0.5f) * maxH * 2f
        if (i == 0) line.moveTo(0f, y) else line.lineTo(i * step, y)
        i++
    }

    // 填充：波形下方到基线之间的一层淡色
    fill.reset()
    fill.addPath(line)
    fill.lineTo(w, cy + maxH)
    fill.lineTo(0f, cy + maxH)
    fill.close()

    drawPath(fill, colorDim.copy(alpha = 0.20f))
    drawPath(line, color, style = stroke)
}

/**
 * 水墨声韵 · 形态 A「水墨山峦谱」：
 * 用真实 PCM 频谱的高/中/低频段实时推动三层半透明水墨山峰，配合细流光山脊，像活起来的《千里江山图》。
 */
private fun DrawScope.drawInkMountainSpectrum(
    levels: FloatArray,
    phase: Float,
    w: Float,
    h: Float,
    fillPath: Path,
    ridgePath: Path,
    ridgeStroke: Stroke,
    washFar: Color,
    washMid: Color,
    washNear: Color,
    accent: Color,
    isNight: Boolean
) {
    val n = levels.size.coerceAtLeast(1)
    val pts = 18
    val stepX = w / pts

    val bases = floatArrayOf(h * 0.56f, h * 0.65f, h * 0.74f)
    val maxHeights = floatArrayOf(h * 0.22f, h * 0.26f, h * 0.22f)
    val binOffsets = intArrayOf(n / 2, n / 4, 0)
    val alphas = if (isNight) floatArrayOf(0.42f, 0.60f, 0.84f) else floatArrayOf(0.26f, 0.42f, 0.66f)
    val colors = arrayOf(washFar, washMid, washNear)

    for (layer in 0..2) {
        val base = bases[layer]
        val maxH = maxHeights[layer]
        val offset = binOffsets[layer]
        val col = colors[layer]

        ridgePath.reset()
        var prevX = 0f
        var prevY = base
        for (i in 0..pts) {
            val x = i * stepX
            val bin = (i * n / (pts + 1) + offset) % n
            val amp = levels[bin].coerceIn(0f, 1f)
            val env = sin((i.toFloat() / pts) * PI.toFloat())
            val wave = sin(i * 0.65f + phase * (1.2f - layer * 0.25f)) * 7f
            val y = base - amp * maxH * (0.26f + 0.74f * env) + wave
            if (i == 0) {
                ridgePath.moveTo(x, y)
            } else {
                val mx = (prevX + x) * 0.5f
                val my = (prevY + y) * 0.5f
                ridgePath.quadraticTo(prevX, prevY, mx, my)
            }
            prevX = x
            prevY = y
        }
        ridgePath.lineTo(w, prevY)

        fillPath.reset()
        fillPath.addPath(ridgePath)
        fillPath.lineTo(w, h)
        fillPath.lineTo(0f, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(col.copy(alpha = alphas[layer]), Color.Transparent),
                startY = (base - maxH).coerceAtLeast(0f),
                endY = h
            )
        )
        drawPath(
            path = ridgePath,
            color = accent.copy(alpha = if (layer == 2) 0.52f else 0.22f),
            style = ridgeStroke
        )
    }
}

/**
 * 水墨声韵 · 形态 B「古琴墨丝波」：
 * 中段横贯 7 根纤细墨色/泥金琴弦，各频段实时拨动震颤成驻波，配古琴弦徽圆点。
 */
private fun DrawScope.drawInkGuqinStrings(
    levels: FloatArray,
    phase: Float,
    w: Float,
    h: Float,
    linePath: Path,
    mainStroke: Stroke,
    thinStroke: Stroke,
    accent: Color,
    seal: Color,
    isNight: Boolean
) {
    val n = levels.size.coerceAtLeast(1)
    val stringCount = 7
    val baseInk = if (isNight) Color(0xFFF0E0BC) else Color(0xFF26201A)
    val topY = h * 0.27f
    val spanY = h * 0.38f
    val segs = 40
    val dx = w / segs

    for (s in 0 until stringCount) {
        val cy = topY + spanY * (s.toFloat() / (stringCount - 1))
        val bin = ((s + 0.5f) * n / stringCount).toInt().coerceIn(0, n - 1)
        val energy = levels[bin].coerceIn(0f, 1f)
        val maxAmp = (12.dp.toPx() + 34.dp.toPx() * energy)
        val harmonics = 2f + (s % 3)

        linePath.reset()
        for (i in 0..segs) {
            val u = i.toFloat() / segs
            val x = i * dx
            val env = sin(u * PI.toFloat())
            val dy = sin(u * PI.toFloat() * harmonics + phase * (3.2f + s * 0.45f)) * maxAmp * env * env
            if (i == 0) linePath.moveTo(x, cy + dy) else linePath.lineTo(x, cy + dy)
        }

        val isCenter = s == 3
        val strokeColor = if (isCenter) accent else baseInk.copy(alpha = if (isNight) 0.48f else 0.36f)
        drawPath(
            path = linePath,
            color = strokeColor.copy(alpha = (0.42f + energy * 0.58f).coerceIn(0f, 1f)),
            style = if (isCenter) mainStroke else thinStroke
        )
        // 古琴弦徽（小圆徽位）
        drawCircle(
            color = (if (isCenter) seal else accent).copy(alpha = 0.68f),
            radius = 2.4.dp.toPx(),
            center = Offset(w * (0.18f + s * 0.105f), cy)
        )
    }
}

/**
 * 水墨声韵 · 形态 C「青绿墨韵柱」：
 * 经典柱状律动节奏 + 国画竖笔渐淡墨韵 + 柱顶朱砂/泥金缓落峰值小墨珠。
 */
private fun DrawScope.drawInkBambooBars(
    levels: FloatArray,
    peaks: FloatArray?,
    w: Float,
    h: Float,
    accent: Color,
    mid: Color,
    seal: Color,
    isNight: Boolean
) {
    val n = levels.size.coerceAtLeast(1)
    val padX = 20.dp.toPx()
    val usableW = (w - padX * 2f).coerceAtLeast(1f)
    val slot = usableW / n
    val barW = (slot * 0.46f).coerceIn(3.dp.toPx(), 10.dp.toPx())
    val baseY = h * 0.72f
    val maxH = h * 0.40f
    val corner = barW * 0.5f
    val dotR = (barW * 0.42f).coerceIn(1.8.dp.toPx(), 3.2.dp.toPx())
    val barAlpha = if (isNight) 0.88f else 0.80f

    val brush = Brush.verticalGradient(
        colors = listOf(accent.copy(alpha = barAlpha), mid.copy(alpha = barAlpha * 0.72f), Color.Transparent),
        startY = baseY - maxH,
        endY = baseY
    )

    for (i in 0 until n) {
        val amp = levels[i].coerceIn(0f, 1f)
        val bh = (maxH * amp).coerceAtLeast(3.dp.toPx())
        val x = padX + i * slot + (slot - barW) * 0.5f
        drawRoundRect(
            brush = brush,
            topLeft = Offset(x, baseY - bh),
            size = Size(barW, bh),
            cornerRadius = CornerRadius(corner, corner)
        )
        if (peaks != null) {
            val ph = maxH * peaks[i].coerceIn(0f, 1f)
            if (ph > 6.dp.toPx()) {
                drawCircle(
                    color = (if (amp > 0.70f) seal else accent).copy(alpha = 0.90f),
                    radius = dotR,
                    center = Offset(x + barW * 0.5f, baseY - ph - 6.dp.toPx())
                )
            }
        }
    }
}

/* ============================================================
 * 设置面板（右上角齿轮点开）
 * ============================================================ */

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VizSettingsPanel(
    style: VizStyle,
    barCount: Int,
    sensitivity: Float,
    mirror: Boolean,
    showFps: Boolean,
    /** 歌名上方是否显示一行当前歌词（律动柱页面里那块留白） */
    showLyrics: Boolean,
    /** 底部是否显示上一曲 / 播放暂停 / 下一曲三个控制按钮 */
    showControls: Boolean,
    colorIndex: Int,
    barWidth: Float,
    barSquareCap: Boolean,
    accentPreview: Color,
    onStyle: (VizStyle) -> Unit,
    onBarCount: (Int) -> Unit,
    onSensitivity: (Float) -> Unit,
    onMirror: (Boolean) -> Unit,
    onShowFps: (Boolean) -> Unit,
    onShowLyrics: (Boolean) -> Unit,
    onShowControls: (Boolean) -> Unit,
    onColor: (Int) -> Unit,
    onBarWidth: (Float) -> Unit,
    onBarSquareCap: (Boolean) -> Unit,
    attack: Float,
    decayDamping: Float,
    gravity: Float,
    peakHoldTicks: Int,
    showPeak: Boolean,
    emaAlpha: Float,
    onAttack: (Float) -> Unit,
    onDecayDamping: (Float) -> Unit,
    onGravity: (Float) -> Unit,
    onPeakHoldTicks: (Int) -> Unit,
    onShowPeak: (Boolean) -> Unit,
    onEmaAlpha: (Float) -> Unit,
    syncOffsetMs: Long,
    syncState: VizSyncState,
    isPlaying: Boolean,
    onTriggerCalibration: () -> Unit,
    onStepOffset: (Int) -> Unit,
    // ---- 背景玻璃（与歌词页同一套控件，各存一份设置）----
    glassStyle: GlassStyle,
    glassBlur: Int,
    glassVisibility: Int,
    onGlassStyle: (GlassStyle) -> Unit,
    onGlassBlur: (Int) -> Unit,
    onGlassVisibility: (Int) -> Unit,
    // ---- 本页的沉浸偏好（和全屏歌词页各存一份）----
    hideStatusBar: Boolean,
    onHideStatusBar: (Boolean) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    var expandPhysics by remember { mutableStateOf(false) }
    val previewClock = com.sonance.player.ui.sheets.rememberEqStudioClock(enabled = true)

    UnifiedPlayerBottomSheet(
        title = "律动柱设置",
        onDismiss = onDismiss,
        horizontalPadding = 20.dp,
        headerAction = {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(skin.accentGlow)
                    .border(0.8.dp, skin.accent.copy(alpha = 0.65f), CircleShape)
                    .clickable(onClick = onResetDefaults)
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "恢复默认",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent
                )
            }
        }
    ) {
        Column(
            Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 实时 60fps 律动柱微预览视窗（完全跟随当前主题皮肤，浅色宣纸与深色主题皆清晰协调）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                skin.accentGlow.copy(alpha = if (skin.isLight) 0.45f else 0.55f),
                                skin.surface2
                            )
                        )
                    )
                    .border(0.8.dp, skin.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                val previewColor = VizColor.entries.getOrNull(colorIndex)?.let {
                    if (it.isSkin) skin.accent else Color(it.main)
                } ?: skin.accent
                val previewBlend = if (skin.isLight) androidx.compose.ui.graphics.BlendMode.SrcOver else androidx.compose.ui.graphics.BlendMode.Plus
                val previewPath = remember { Path() }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                ) {
                    val t = previewClock.value
                    val w = size.width
                    val h = size.height
                    if (style == VizStyle.BARS || style == VizStyle.MIRROR) {
                        val n = barCount.coerceIn(16, 48)
                        val gap = w / n
                        val bw = (gap * barWidth.coerceIn(0.35f, 0.9f)).coerceAtLeast(2.dp.toPx())
                        val isMir = style == VizStyle.MIRROR
                        val axisY = if (isMir) h * 0.50f else h * 0.86f
                        for (i in 0 until n) {
                            val u = i.toFloat() / (n - 1)
                            val env = kotlin.math.sin(u * kotlin.math.PI.toFloat()).coerceAtLeast(0f)
                            val amp = (0.25f + 0.75f * (0.5f + 0.5f * kotlin.math.sin(t * 2.8f + i * 0.45f) * kotlin.math.cos(t * 1.4f - i * 0.22f))) * env * sensitivity
                            val x = i * gap + (gap - bw) * 0.5f
                            if (isMir) {
                                val upH = (amp * h * 0.42f).coerceAtLeast(2.5.dp.toPx())
                                val dnH = (amp * h * 0.34f).coerceAtLeast(2.dp.toPx())
                                val seam = 1.dp.toPx()
                                val cr = CornerRadius(bw / 2f, bw / 2f)
                                drawRoundRect(
                                    color = previewColor.copy(alpha = 0.60f + 0.38f * amp.coerceIn(0f, 1f)),
                                    topLeft = Offset(x, axisY - seam - upH),
                                    size = Size(bw, upH),
                                    cornerRadius = cr,
                                    blendMode = previewBlend
                                )
                                drawRoundRect(
                                    color = previewColor.copy(alpha = 0.28f + 0.25f * amp.coerceIn(0f, 1f)),
                                    topLeft = Offset(x, axisY + seam),
                                    size = Size(bw, dnH),
                                    cornerRadius = cr,
                                    blendMode = previewBlend
                                )
                            } else {
                                val bh = (amp * h * 0.78f).coerceAtLeast(3.dp.toPx())
                                drawRoundRect(
                                    color = previewColor.copy(alpha = 0.55f + 0.42f * amp.coerceIn(0f, 1f)),
                                    topLeft = Offset(x, axisY - bh),
                                    size = Size(bw, bh),
                                    cornerRadius = if (barSquareCap) CornerRadius.Zero else CornerRadius(bw / 2f, bw / 2f),
                                    blendMode = previewBlend
                                )
                            }
                        }
                        drawLine(
                            color = previewColor.copy(alpha = 0.25f),
                            start = Offset(0f, axisY),
                            end = Offset(w, axisY),
                            strokeWidth = 0.8.dp.toPx()
                        )
                    } else {
                        val layers = if (style == VizStyle.INK_GUQIN) 8 else 5
                        val steps = 36
                        for (l in 0 until layers) {
                            val u = l.toFloat() / (layers - 1).coerceAtLeast(1)
                            previewPath.reset()
                            for (s in 0..steps) {
                                val nx = s.toFloat() / steps
                                val env = kotlin.math.sin(nx * kotlin.math.PI.toFloat()).coerceAtLeast(0f)
                                val x = nx * w
                                val baseLine = if (style == VizStyle.INK_MOUNTAIN) h * 0.72f else h * 0.54f
                                val y = baseLine -
                                    kotlin.math.sin(nx * (5.2f + l * 0.75f) - t * (1.5f + l * 0.25f) + l) * h * 0.28f * sensitivity * env -
                                    kotlin.math.cos(nx * 9.0f + t * 1.1f + l) * h * 0.08f * sensitivity * env
                                if (s == 0) previewPath.moveTo(x, y) else previewPath.lineTo(x, y)
                            }
                            drawPath(
                                path = previewPath,
                                color = previewColor.copy(alpha = 0.32f + 0.48f * (1f - u)),
                                style = Stroke(width = (1.4f + if (l == 0) 0.9f else 0f).dp.toPx(), cap = StrokeCap.Round),
                                blendMode = previewBlend
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("当前形态：${style.label}", style = MaterialTheme.typography.labelSmall, color = skin.textDim)
                    Text("$barCount 柱 · 幅度 ${(sensitivity * 100f).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = skin.accent)
                }
            }

            // 分组 1：风格与基础形态
            Text(
                text = "风格与形态",
                style = MaterialTheme.typography.labelMedium,
                color = skin.textMuted
            )

            // ---- 沉浸显示：隐藏状态栏（仅作用于律动柱页） ----
            Text(
                text = "沉浸显示",
                style = MaterialTheme.typography.labelMedium,
                color = skin.textMuted
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(skin.surface2)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "隐藏状态栏",
                        style = MaterialTheme.typography.labelLarge,
                        color = skin.text
                    )
                    Text(
                        "仅对律动柱页生效；下拉可临时呼出",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted
                    )
                }
                androidx.compose.material3.Switch(
                    checked = hideStatusBar,
                    onCheckedChange = onHideStatusBar,
                    colors = androidx.compose.material3.SwitchDefaults.colors(
                        checkedThumbColor = skin.onAccent,
                        checkedTrackColor = skin.accent,
                        uncheckedThumbColor = skin.textMuted,
                        uncheckedTrackColor = skin.surface3
                    )
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("样式", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VizStyle.entries.forEach { s ->
                        SmallChip(s.label, s == style) { onStyle(s) }
                    }
                }
            }

            if (style == VizStyle.BARS) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("直立柱顶角", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallChip("圆头", !barSquareCap) { onBarSquareCap(false) }
                        SmallChip("方头", barSquareCap) { onBarSquareCap(true) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("柱子数量", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(24, 32, 48, 64, 96).forEach { c ->
                        SmallChip("$c", barCount == c) { onBarCount(c) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("律动幅度", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                    Text(
                        "${(sensitivity * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.accent
                    )
                }
                // 0.5 ~ 1.0：作用在整套映射之后，是真正的等比高度系数（旧「灵敏度」会被 AGC 约掉）
                SonanceSlider(
                    value = ((sensitivity - 0.5f) / 0.5f).coerceIn(0f, 1f),
                    onValueChange = { onSensitivity(0.5f + it * 0.5f) },
                    modifier = Modifier.fillMaxWidth(),
                    trackHeight = 3.dp,
                    thumbSize = 11.dp,
                    alwaysShowThumb = true
                )
            }

            // ---- 频谱频率同步（点击单次检测前进/后退后立即固定，不再持续检测 + 手动 50ms 微调）----
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(skin.surface2)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isCalibrating = syncState.phase == VizCalibrationPhase.CALIBRATING
                val fmtOffsetLabel = { ms: Long ->
                    when {
                        ms < 0L -> "提前 ${-ms}ms"
                        ms > 0L -> "延后 ${ms}ms"
                        else -> "0ms"
                    }
                }
                val fmtOffsetShort = { ms: Long ->
                    when {
                        ms > 0L -> "+${ms}ms"
                        ms < 0L -> "${ms}ms"
                        else -> "0ms"
                    }
                }
                val statusSubtitle = when (syncState.phase) {
                    VizCalibrationPhase.CALIBRATING ->
                        "正在采样比对歌曲与律动柱频率（${syncState.progressPercent}%），完成后自动固定…"
                    VizCalibrationPhase.LOCKED ->
                        syncState.resultMessage.ifBlank {
                            "已完成单次校准并固定（当前 ${fmtOffsetLabel(syncOffsetMs)}）"
                        }
                    VizCalibrationPhase.FAILED ->
                        syncState.resultMessage.ifBlank { "未检测到明显节奏，请播放歌曲后重试" }
                    VizCalibrationPhase.IDLE ->
                        "点击检测一次歌曲与律动频率，自动前进/后退对齐后即固定，平时不持续检测"
                }
                val badgeText = when (syncState.phase) {
                    VizCalibrationPhase.CALIBRATING -> "检测中 ${syncState.progressPercent}%"
                    VizCalibrationPhase.LOCKED -> "已固定 · ${fmtOffsetShort(syncOffsetMs)}"
                    VizCalibrationPhase.FAILED -> "请重试"
                    VizCalibrationPhase.IDLE -> "已固定 · ${fmtOffsetShort(syncOffsetMs)}"
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("频谱频率同步", style = MaterialTheme.typography.labelLarge, color = skin.text)
                        Text(
                            text = statusSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.textMuted
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (syncState.phase == VizCalibrationPhase.LOCKED) Color(0xFF4ADE80) else skin.accent,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold
                    )
                }
                if (isCalibrating) {
                    val progFrac = (syncState.progressPercent / 100f).coerceIn(0.04f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(skin.surface3)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progFrac)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(skin.accent)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SmallChip(
                        label = when {
                            isCalibrating -> "检测中…"
                            syncState.phase == VizCalibrationPhase.LOCKED -> "重新校准"
                            else -> "点击校准"
                        },
                        selected = isCalibrating || syncState.phase == VizCalibrationPhase.LOCKED,
                        onClick = onTriggerCalibration
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(skin.surface3)
                            .clickable { onStepOffset(-1) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "−",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = skin.text
                        )
                    }
                    Text(
                        text = fmtOffsetShort(syncOffsetMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = skin.text,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(skin.surface3)
                            .clickable { onStepOffset(1) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "+",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                            color = skin.text
                        )
                    }
                }
            }

            // ---- 背景 ----
            //
            // 和歌词页同一套玻璃参数（样式 / 模糊 / 透出），**各存一份**：
            // 这一页要的是"背景有东西但别抢戏"，通常压得比歌词页更暗。
            Text(
                "背景",
                style = MaterialTheme.typography.labelMedium,
                color = skin.accent
            )
            GlassControls(
                style = glassStyle,
                blurDp = glassBlur,
                visibility = glassVisibility,
                onStyleChange = onGlassStyle,
                onBlurChange = onGlassBlur,
                onVisibilityChange = onGlassVisibility,
                modifier = Modifier.fillMaxWidth()
            )

            // ---- 物理手感（高级参数默认收起，保持界面清爽） ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(skin.surface2)
                    .clickable { expandPhysics = !expandPhysics }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "物理阻尼与手感（高级）",
                    style = MaterialTheme.typography.labelMedium,
                    color = skin.accent
                )
                Text(
                    if (expandPhysics) "收起 ▴" else "展开 ▾",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted
                )
            }
            if (expandPhysics) {
                PhysSlider(
                    label = "响应（上升快慢）",
                    valueText = "%.2f".format(attack),
                    value = (attack - 0.15f) / 0.8f
                ) { onAttack(0.15f + it * 0.8f) }
                PhysSlider(
                    label = "阻尼（下落变黏）",
                    valueText = "%.1f".format(decayDamping),
                    value = (decayDamping - 0.5f) / 7.5f
                ) { onDecayDamping(0.5f + it * 7.5f) }
                PhysSlider(
                    label = "重力（下落加速）",
                    valueText = "%.1f".format(gravity),
                    value = (gravity - 1f) / 14f
                ) { onGravity(1f + it * 14f) }
                PhysSlider(
                    label = "峰值悬停",
                    valueText = if (peakHoldTicks == 0) {
                        "关"
                    } else {
                        "$peakHoldTicks 帧 · %.2fs".format(peakHoldTicks / 60f)
                    },
                    value = peakHoldTicks / 90f
                ) { onPeakHoldTicks((it * 90f).roundToInt().coerceIn(0, 90)) }
                PhysSlider(
                    label = "平滑（滤抖动）",
                    valueText = "%.2f".format(emaAlpha),
                    value = (emaAlpha - 0.1f) / 0.9f
                ) { onEmaAlpha(0.1f + it * 0.9f) }
            }

            // 峰值条开关
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "显示峰值条",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.textMuted
                    )
                    Text(
                        "柱子顶部短暂悬停的小横条",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textDim
                    )
                }
                Box(
                    Modifier
                        .size(width = 42.dp, height = 24.dp)
                        .clip(CircleShape)
                        .background(if (showPeak) skin.accent else skin.surface3)
                        .clickable { onShowPeak(!showPeak) },
                    contentAlignment = if (showPeak) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (showPeak) skin.onAccent else skin.textDim)
                    )
                }
            }

            // ---- 柱子颜色 ----
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("柱子颜色", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                    Text(
                        VizColor.entries.getOrNull(colorIndex)?.label ?: VizColor.SKIN.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = accentPreview
                    )
                }
                // 色板用 FlowRow 自动换行；每个色块是圆形，选中的加一圈描边
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VizColor.entries.forEachIndexed { i, c ->
                        val selected = i == colorIndex
                        val swatch = if (c.isSkin) skin.accent else Color(c.main)
                        Box(
                            Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(swatch)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) skin.text else skin.border,
                                    shape = CircleShape
                                )
                                .clickable { onColor(i) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                // 选中标记：小圆点，深浅色都能看清
                                Box(
                                    Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (c.isSkin) skin.onAccent else Color.Black.copy(alpha = 0.45f)
                                        )
                                )
                            }
                        }
                    }
                }
            }

            // ---- 柱子宽度 ----
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("柱子宽度", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                    Text(
                        when {
                            barWidth < 0.4f -> "细"
                            barWidth < 0.62f -> "偏细"
                            barWidth < 0.8f -> "标准"
                            barWidth < 0.95f -> "偏粗"
                            else -> "拉满"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = accentPreview
                    )
                }
                SonanceSlider(
                    value = ((barWidth - 0.25f) / 0.75f).coerceIn(0f, 1f),
                    onValueChange = { onBarWidth(0.25f + it * 0.75f) },
                    modifier = Modifier.fillMaxWidth(),
                    trackHeight = 3.dp,
                    thumbSize = 11.dp,
                    alwaysShowThumb = true
                )
            }

            // 仅直立柱样式下显示底部反射开关
            if (style == VizStyle.BARS) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "底部反射",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.textMuted
                    )
                    Box(
                        Modifier
                            .size(width = 42.dp, height = 24.dp)
                            .clip(CircleShape)
                            .background(if (mirror) skin.accent else skin.surface3)
                            .clickable { onMirror(!mirror) },
                        contentAlignment = if (mirror) Alignment.CenterEnd else Alignment.CenterStart
                    ) {
                        Box(
                            Modifier
                                .padding(horizontal = 3.dp)
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (mirror) skin.onAccent else skin.textDim)
                        )
                    }
                }
            }

            // 显示帧率：排查性能用，左下角一个角标
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "显示帧率",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.textMuted
                    )
                    Text(
                        "左下角显示实际 fps",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textDim
                    )
                }
                Box(
                    Modifier
                        .size(width = 42.dp, height = 24.dp)
                        .clip(CircleShape)
                        .background(if (showFps) skin.accent else skin.surface3)
                        .clickable { onShowFps(!showFps) },
                    contentAlignment = if (showFps) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (showFps) skin.onAccent else skin.textDim)
                    )
                }
            }

            // 歌名上方的一行当前歌词（这一页本来就空着那条带子）
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "显示歌词",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.textMuted
                    )
                    Text(
                        "歌名上方显示一行当前歌词",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textDim
                    )
                }
                Box(
                    Modifier
                        .size(width = 42.dp, height = 24.dp)
                        .clip(CircleShape)
                        .background(if (showLyrics) skin.accent else skin.surface3)
                        .clickable { onShowLyrics(!showLyrics) },
                    contentAlignment = if (showLyrics) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (showLyrics) skin.onAccent else skin.textDim)
                    )
                }
            }

            // 底部播放控制三按钮（与全屏歌词页三按钮同款）
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "显示播放控制",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.textMuted
                    )
                    Text(
                        "底部显示上一曲、播放/暂停、下一曲按钮",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textDim
                    )
                }
                Box(
                    Modifier
                        .size(width = 42.dp, height = 24.dp)
                        .clip(CircleShape)
                        .background(if (showControls) skin.accent else skin.surface3)
                        .clickable { onShowControls(!showControls) },
                    contentAlignment = if (showControls) Alignment.CenterEnd else Alignment.CenterStart
                ) {
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (showControls) skin.onAccent else skin.textDim)
                    )
                }
            }
        }
    }
}

/** 物理手感的一行滑杆：左边名字、右边数值、下面滑杆 */
@Composable
private fun PhysSlider(
    label: String,
    valueText: String,
    /** 归一化到 0..1 的位置 */
    value: Float,
    onChange: (Float) -> Unit
) {
    val skin = LocalSkin.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = skin.accent)
        }
        SonanceSlider(
            value = value.coerceIn(0f, 1f),
            onValueChange = onChange,
            modifier = Modifier.fillMaxWidth(),
            trackHeight = 3.dp,
            thumbSize = 11.dp,
            alwaysShowThumb = true
        )
    }
}

@Composable
private fun VisualizerProgressRow(
    positionMsProvider: () -> Long,
    durationMs: Long
) {
    val skin = LocalSkin.current
    val safeDuration = durationMs.coerceAtLeast(1L)
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        VisualizerElapsedTimeText(
            positionMsProvider = positionMsProvider,
            color = skin.textMuted
        )
        Spacer(Modifier.width(10.dp))
        // 进度条下沉至绘制期 + 独立图层，播放中零重组
        Canvas(
            Modifier
                .weight(1f)
                .height(2.dp)
                .graphicsLayer()
        ) {
            val r = size.height / 2f
            drawRoundRect(
                color = skin.surface3,
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
            )
            val frac = (positionMsProvider().toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            if (frac > 0f) {
                drawRoundRect(
                    color = skin.accent,
                    size = Size(size.width * frac, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(
            formatDuration(durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = skin.textMuted
        )
    }
}

@Composable
private fun VisualizerElapsedTimeText(
    positionMsProvider: () -> Long,
    color: Color
) {
    val elapsedSec by remember(positionMsProvider) {
        androidx.compose.runtime.derivedStateOf { positionMsProvider().coerceAtLeast(0L) / 1000L }
    }
    Text(
        formatDuration(elapsedSec * 1000L),
        style = MaterialTheme.typography.labelSmall,
        color = color
    )
}

@Composable
private fun SmallChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) skin.accent else skin.surface3)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) skin.onAccent else skin.textDim
        )
    }
}
