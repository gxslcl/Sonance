package com.sonance.player.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Prefs
import com.sonance.player.data.Song
import com.sonance.player.data.formatDuration
import com.sonance.player.playback.AudioVisualizer
import com.sonance.player.playback.PlayMode
import com.sonance.player.playback.PlayerUiState
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.GlassStyle
import com.sonance.player.ui.theme.LocalPrefs
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.MiniBackdropMaterial
import com.sonance.player.ui.theme.MiniHorizontalGesture
import com.sonance.player.ui.theme.glassCardBg
import com.sonance.player.ui.theme.MiniPlayerStyle
import com.sonance.player.ui.theme.MiniProgressStyle
import com.sonance.player.ui.theme.MiniSwipeStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/* ============================================================
 * 传输控制（上一首 / 播放 / 下一首 / 随机 / 循环）
 * ============================================================ */

@Composable
fun TransportControls(
    isPlaying: Boolean,
    /**
     * 三态播放模式。**不再是两个独立开关**（随机 / 循环）——
     * 它们能组合出"随机 + 单曲循环"这种自相矛盾的状态，见 [PlayMode] 的说明。
     */
    playMode: PlayMode,
    onCyclePlayMode: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * 传了就在最后多一个「播放队列」按钮。
     *
     * 播放页要它（用户要求把队列入口放在控制行上）；底栏和正在播放面板里
     * 本来就有队列入口，传 null 免得同一屏出现两个一样的按钮。
     */
    onOpenQueue: (() -> Unit)? = null,
    ctrlSize: Dp = 36.dp,
    ctrlIcon: Dp = 18.dp,
    playSize: Dp = 52.dp,
    playIcon: Dp = 22.dp,
    gap: Dp = 6.dp,
    playButtonPalette: PlayButtonPalette? = null,
    playButtonPaletteProvider: (() -> PlayButtonPalette)? = null,
    prevTranslationX: (() -> Float)? = null,
    nextTranslationX: (() -> Float)? = null
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally)
    ) {
        // 模式按钮：参考样机是「纯图标 + 主题色」，没有圆形背景块；
        // 切换时图标缩到 0.65 并淡出，再淡入 —— 对应样机的 switching 类
        PlayModeCtrlButton(
            playMode = playMode,
            onClick = onCyclePlayMode,
            size = ctrlSize,
            iconSize = ctrlIcon
        )
        CtrlButton(
            icon = SonanceIcons.Prev,
            contentDescription = "上一首",
            onClick = onPrev,
            size = ctrlSize,
            iconSize = ctrlIcon,
            modifier = if (prevTranslationX != null) {
                Modifier.graphicsLayer { translationX = prevTranslationX() }
            } else Modifier
        )
        PlayPauseButton(
            isPlaying = isPlaying,
            onClick = onPlayPause,
            size = playSize,
            iconSize = playIcon,
            palette = playButtonPalette,
            paletteProvider = playButtonPaletteProvider
        )
        CtrlButton(
            icon = SonanceIcons.Next,
            contentDescription = "下一首",
            onClick = onNext,
            size = ctrlSize,
            iconSize = ctrlIcon,
            modifier = if (nextTranslationX != null) {
                Modifier.graphicsLayer { translationX = nextTranslationX() }
            } else Modifier
        )
        if (onOpenQueue != null) {
            CtrlButton(
                icon = SonanceIcons.Queue,
                contentDescription = "播放队列",
                onClick = onOpenQueue,
                size = ctrlSize,
                iconSize = ctrlIcon
            )
        }
    }
}

/**
 * 播放模式按钮：纯图标、主题色、无外框。
 *
 * 切换模式时图标先缩小到 0.65 并淡出，再淡入新图标 —— 参考样机的
 * `switching` 过渡（140ms）。没有背景块是为了和样机一致：整排控制键
 * 只有中心的水滴按钮带「面」，两侧都是线条 / 图形。
 */
@Composable
private fun PlayModeCtrlButton(
    playMode: PlayMode,
    onClick: () -> Unit,
    size: Dp,
    iconSize: Dp
) {
    val skin = LocalSkin.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = playMode,
            transitionSpec = {
                (fadeIn(tween(140)) + scaleIn(tween(140), initialScale = 0.65f)) togetherWith
                    (fadeOut(tween(140)) + scaleOut(tween(140), targetScale = 0.65f))
            },
            label = "playModeIcon"
        ) { mode ->
            androidx.compose.material3.Icon(
                imageVector = when (mode) {
                    PlayMode.SHUFFLE -> SonanceIcons.Shuffle
                    PlayMode.REPEAT_ALL -> SonanceIcons.Repeat
                    PlayMode.REPEAT_ONE -> SonanceIcons.RepeatOne
                    PlayMode.SEQUENTIAL -> SonanceIcons.Sequential
                },
                contentDescription = mode.label,
                tint = skin.accent,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

private fun progressFraction(state: PlayerUiState): Float {
    if (state.durationMs <= 0L) return 0f
    return (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f)
}

private fun progressFraction(positionMs: Long, durationMs: Long): Float {
    if (durationMs <= 0L) return 0f
    return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

/**
 * 仅在卡片外缘绘制柔和外投影：内区用 [ClipOp.Difference] 挖空，
 * 避免半透明玻璃卡片在正常显示或滑出淡化时透出底层硬件阴影的矩形暗区。
 */
private fun Modifier.outerCardShadow(
    topCornerRadius: Dp,
    bottomCornerRadius: Dp = topCornerRadius
): Modifier = drawBehind {
    val rt = topCornerRadius.toPx()
    val rb = bottomCornerRadius.toPx()
    val cardPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                topLeftCornerRadius = CornerRadius(rt, rt),
                topRightCornerRadius = CornerRadius(rt, rt),
                bottomRightCornerRadius = CornerRadius(rb, rb),
                bottomLeftCornerRadius = CornerRadius(rb, rb)
            )
        )
    }
    clipPath(cardPath, ClipOp.Difference) {
        for (i in 1..4) {
            val spread = (i * 2.5f).dp.toPx()
            val yOffset = (i * 0.9f).dp.toPx()
            val alpha = 0.085f * (5 - i) / 4f
            val rSpread = ((rt + rb) * 0.5f) + spread
            drawRoundRect(
                color = Color.Black.copy(alpha = alpha),
                topLeft = Offset(-spread, -spread + yOffset),
                size = Size(size.width + spread * 2f, size.height + spread * 2f),
                cornerRadius = CornerRadius(rSpread, rSpread)
            )
        }
    }
}

/* ============================================================
 * 迷你播放条（手机 / 中等宽度）
 * ============================================================ */

/**
 * 列表页底部那个「正在播放」。
 *
 * 两种形态（[MiniPlayerStyle]），设置里可切：
 *  - [MiniPlayerStyle.CLASSIC]：贴底通栏，顶部一条进度线 —— 原来那副样子；
 *  - [MiniPlayerStyle.FLOAT]：离屏边有间距的**大圆角悬浮卡片**，带投影，
 *    可以叠毛玻璃 / 液态玻璃（[glass]），底色实不实由 [cardOpacity] 决定。
 *
 * 悬浮时它**叠在内容上**（由调用方决定要不要给内容留出底边距），
 * 经典时是内容下面的一条，两种都不改内容自身的高度。
 */
@Composable
fun MiniPlayer(
    state: PlayerUiState,
    song: Song?,
    onOpen: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    modifier: Modifier = Modifier,
    style: MiniPlayerStyle = MiniPlayerStyle.CLASSIC,
    glass: GlassStyle = GlassStyle.OFF,
    glassBlur: Int = 0,
    glassVisibility: Int = 0,
    cardOpacity: Int = 100,
    /** 悬浮卡片上进度用环还是用线（见 [MiniProgressStyle]） */
    progressStyle: MiniProgressStyle = MiniProgressStyle.RING,
    /** 悬浮卡片歌手行下方是否显示「当前进度 / 总时长」数字时间 */
    showTime: Boolean = true,
    /** 悬浮卡片左右滑动切歌动效（整卡滑动 / 槽内滑动） */
    swipeStyle: MiniSwipeStyle = MiniSwipeStyle.WHOLE_CARD,
    /** 左滑（下一首）阈值，百分比卡宽 */
    swipeLeftPct: Int = 20,
    /** 右滑（上一首）阈值。默认比左滑低：右手持机时"往回够"划不满同样的距离 */
    swipeRightPct: Int = 12,
    /** 卡片高度倍数（1.0 = 现在） */
    heightScale: Float = 1f,
    /** 卡片里封面倍数（1.0 = 现在） */
    coverScale: Float = 1f,
    /** 悬浮卡片距屏幕底部留白 (dp) */
    bottomDp: Int = 10,
    /** 悬浮卡片圆角 (dp) */
    cornerDp: Int = 22,
    /** 悬浮卡片顶部圆角 (dp) */
    topCornerDp: Int = cornerDp,
    /** 悬浮卡片底部圆角 (dp) */
    bottomCornerDp: Int = cornerDp,
    /** 悬浮卡片封面圆角 (dp) */
    coverCornerDp: Int = 10,
    /** 悬浮卡片左右边距 (dp) */
    sideMarginDp: Int = 16,
    /** 绘制期进度回调：传入后在绘制层直读进度，避免 500ms 触发整卡重组 */
    positionMsProvider: (() -> Long)? = null,
    /** 悬浮卡片拖动进度松手时回调 */
    onSeek: (Long) -> Unit = {},
    /** 悬浮卡片实时透底玻璃材质（柔光玻璃 / 轻透磨砂 / 原有样式） */
    backdropMaterial: MiniBackdropMaterial = MiniBackdropMaterial.OFF,
    /** 悬浮卡片底部液态丝绸声浪律动开关 */
    visualizerEnabled: Boolean = false,
    /** 悬浮卡片横向手势模式（横滑切歌+长按拖进度 / 横滑直接拖进度） */
    horizontalGesture: MiniHorizontalGesture = MiniHorizontalGesture.SWIPE_TRACK,
    /** 上滑迷你条跟手展开全屏播放页 */
    swipeUpToOpen: Boolean = true,
    onExpandDragStart: () -> Unit = {},
    onExpandDragDelta: (Float) -> Unit = {},
    onExpandDragEnd: (Float) -> Unit = {}
) {
    val skin = LocalSkin.current
    val posProvider = positionMsProvider ?: { state.positionMs }
    val baseFracProvider = remember(state.durationMs, posProvider) {
        { progressFraction(posProvider(), state.durationMs) }
    }
    // 悬浮卡片拖动进度预览态：拖动中本地 120Hz 更新进度与原地时间显示，松手一次性 seekTo
    val isScrubbingState = remember { mutableStateOf(false) }
    val scrubFracState = remember { mutableFloatStateOf(0f) }
    val effectiveDurationMs = if (state.durationMs > 0L) state.durationMs else (song?.durationMs ?: 0L)
    val effectivePosProvider = remember(effectiveDurationMs, posProvider) {
        {
            if (isScrubbingState.value && effectiveDurationMs > 0L) {
                (scrubFracState.floatValue.coerceIn(0f, 1f) * effectiveDurationMs).toLong()
            } else {
                posProvider()
            }
        }
    }
    val fracProvider = remember(baseFracProvider) {
        {
            if (isScrubbingState.value) scrubFracState.floatValue.coerceIn(0f, 1f)
            else baseFracProvider()
        }
    }
    val swipeUpNow = rememberUpdatedState(swipeUpToOpen)
    val onExpandStartNow = rememberUpdatedState(onExpandDragStart)
    val onExpandDeltaNow = rememberUpdatedState(onExpandDragDelta)
    val onExpandEndNow = rememberUpdatedState(onExpandDragEnd)

    // 封面来源：state 里是 String，这里解析一次复用，避免每次重组都 new 一个 Uri
    val coverUri = remember(state.sourceUri) {
        state.sourceUri?.let { android.net.Uri.parse(it) }
    }
    val switchConfig = LocalSongSwitchEffectConfig.current
    val coverSnap = remember(state.mediaId, state.albumId, state.title, state.artist, coverUri) {
        MiniCoverSnap(
            albumId = state.albumId,
            seed = state.title + state.artist,
            sourceUri = coverUri,
            songId = state.mediaId,
            coverKey = OnlineCover.keyOf(state.title, state.artist)
        )
    }
    // 悬浮卡片独立切歌动效状态：旧封面翻到 90° 侧身瞬间切换新封面，并触发玻璃内导光潮 / 液镜波
    var displayedCover by remember { mutableStateOf(coverSnap) }
    var lastTrackKey by remember { mutableStateOf("${state.mediaId}|${state.albumId}|${state.title}") }
    val miniFlipAnim = remember { Animatable(1f) }
    var miniWaveNonce by remember { mutableIntStateOf(0) }
    val miniWaveStartNanos = remember { mutableLongStateOf(0L) }
    val miniWaveClockNanos = remember { mutableLongStateOf(0L) }
    val miniWaveDurNanos = remember { mutableLongStateOf(870_000_000L) }
    val miniWaveStyleRef = remember { mutableStateOf(switchConfig.rippleStyle) }

    LaunchedEffect(state.mediaId, state.albumId, state.title, coverUri) {
        val key = "${state.mediaId}|${state.albumId}|${state.title}"
        if (key == lastTrackKey) {
            displayedCover = coverSnap
            return@LaunchedEffect
        }
        lastTrackKey = key
        if (style != MiniPlayerStyle.FLOAT || !switchConfig.miniEnabled || !state.hasItem) {
            displayedCover = coverSnap
            miniFlipAnim.snapTo(1f)
            return@LaunchedEffect
        }
        val isDip = switchConfig.coverFx == ListSwitchCoverFx.DIP
        val durMs = if (isDip) {
            (switchConfig.flipDurationMs * 2.5f).toInt().coerceIn(460, 740)
        } else {
            switchConfig.flipDurationMs.coerceIn(140, 800)
        }
        val swapDelayMs = if (isDip) 35L else (durMs * 0.48f).toLong()
        if (isDip) {
            displayedCover = coverSnap
        }
        val swapJob = launch {
            delay(swapDelayMs)
            displayedCover = coverSnap
            miniWaveStyleRef.value = switchConfig.rippleStyle
            miniWaveDurNanos.longValue = switchConfig.rippleDurationMs.coerceIn(450, 3400) * 1_000_000L
            miniWaveStartNanos.longValue = 0L
            miniWaveNonce++
        }
        try {
            miniFlipAnim.snapTo(0f)
            miniFlipAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = durMs, easing = LinearEasing)
            )
        } finally {
            swapJob.cancel()
            displayedCover = coverSnap
        }
    }

    LaunchedEffect(miniWaveNonce) {
        if (miniWaveNonce <= 0) return@LaunchedEffect
        val dur = miniWaveDurNanos.longValue.coerceAtLeast(100_000_000L)
        try {
            while (true) {
                var done = false
                withFrameNanos { nanos ->
                    val start = miniWaveStartNanos.longValue
                    if (start == 0L) {
                        miniWaveStartNanos.longValue = nanos
                    } else if (nanos - start >= dur) {
                        miniWaveStartNanos.longValue = 0L
                        done = true
                    }
                    miniWaveClockNanos.longValue = nanos
                }
                if (done) break
            }
        } finally {
            miniWaveStartNanos.longValue = 0L
            miniWaveClockNanos.longValue = miniWaveClockNanos.longValue + 1L
        }
    }

    // 内容要放在 Row 里（中间那列文字要吃掉剩余宽度），所以带上 RowScope
    val body: @Composable RowScope.() -> Unit = {
        MiniPlayerBody(
            state = state,
            song = song,
            coverSnap = if (style == MiniPlayerStyle.FLOAT) displayedCover else coverSnap,
            flipProgressProvider = if (style == MiniPlayerStyle.FLOAT && switchConfig.miniEnabled) {
                { miniFlipAnim.value }
            } else null,
            coverFx = switchConfig.coverFx,
            posProvider = effectivePosProvider,
            fracProvider = fracProvider,
            coverScale = coverScale,
            coverCornerDp = coverCornerDp,
            // 环形进度只给悬浮卡片（经典贴底那条通栏本来就只有线），
            // 具体显示环还是线由用户在设置里定，见 MiniProgressStyle
            progressRing = style == MiniPlayerStyle.FLOAT && progressStyle.showsRing,
            showTime = style == MiniPlayerStyle.FLOAT && showTime,
            isScrubbing = style == MiniPlayerStyle.FLOAT && isScrubbingState.value,
            onPrev = onPrev,
            onPlayPause = onPlayPause,
            onNext = onNext
        )
    }

    when (style) {
        MiniPlayerStyle.CLASSIC -> {
            val density = LocalDensity.current
            val navBottomPx = WindowInsets.navigationBars.getBottom(density)
            val gestureBottomPx = WindowInsets.mandatorySystemGestures.getBottom(density)
            val safeBottomDp = with(density) { maxOf(navBottomPx, gestureBottomPx).toDp() }
            val extraGestureBreathingDp = if (safeBottomDp > 0.dp) 2.dp else 0.dp
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .background(skin.surface2)
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var dy = 0f
                            var dx = 0f
                            var locked = false
                            val tracker = VelocityTracker()
                            tracker.addPointerInputChange(down)
                            while (true) {
                                val event = awaitPointerEvent()
                                val c = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!c.pressed) {
                                    if (locked) {
                                        val vy = tracker.calculateVelocity().y
                                        onExpandEndNow.value(vy)
                                    }
                                    break
                                }
                                tracker.addPointerInputChange(c)
                                val delta = c.positionChange()
                                if (!locked) {
                                    dx += delta.x
                                    dy += delta.y
                                    if (!swipeUpNow.value) continue
                                    if (abs(dx) > slop && abs(dx) >= abs(dy)) break
                                    if (dy < -slop && abs(dy) > abs(dx)) {
                                        locked = true
                                        onExpandStartNow.value()
                                        onExpandDeltaNow.value(dy)
                                        c.consume()
                                    }
                                } else {
                                    onExpandDeltaNow.value(delta.y)
                                    c.consume()
                                }
                            }
                        }
                    }
            ) {
                // 顶部进度线
                MiniProgressLine(fracProvider = fracProvider, thickness = 2.dp, rounded = false)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpen)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) { body() }
                // 经典贴底背景延展到底部边缘，同时内容避开 navigationBars ∪ mandatorySystemGestures 防止与小白条/手势条重叠
                if (safeBottomDp > 0.dp) {
                    Spacer(Modifier.height(safeBottomDp + extraGestureBreathingDp))
                }
            }
        }

        MiniPlayerStyle.FLOAT -> {
            val shape = RoundedCornerShape(
                topStart = topCornerDp.dp,
                topEnd = topCornerDp.dp,
                bottomStart = bottomCornerDp.dp,
                bottomEnd = bottomCornerDp.dp
            )

            // ---- 轮播式左右滑动切歌 ----
            //
            // 手感三条铁律（上一版踩过的坑）：
            //  ① **1:1 跟手**，不加阻尼。阻尼会让手指走一半卡片只走 0.6 倍，
            //     这就是"慢半拍"的来源。
            //  ② **任何动画都可打断**。上一版用 `busy` 锁住手势，连划要等上一段动画
            //     跑完（390ms）才响应，所以连续滑动特别粘。
            //     现在新的一次按下会直接 cancel 掉正在跑的动画，从当前位置接着走。
            //  ③ **不用弹簧**。Spring 一定会过冲（那是它的天性），用户明确说不要回弹；
            //     全部换成 `tween` + ease-out 曲线，到位就停。
            //
            // 换歌用一个连续运动完成：滑出 → 换歌 → 从另一侧滑入。
            // dragXState 不在组合期解包，只在 graphicsLayer 绘制阶段读取，左右切歌全程零重组、满帧跟手。
            val dragXState = remember { mutableFloatStateOf(0f) }
            val isDragging by remember {
                androidx.compose.runtime.derivedStateOf { kotlin.math.abs(dragXState.floatValue) > 0.5f }
            }
            var cardW by remember { mutableFloatStateOf(1f) }
            val scope = rememberCoroutineScope()
            // 正在跑的位移动画。新手势按下时取消它 —— 这就是"可打断"
            val animJob = remember { arrayOfNulls<Job>(1) }
            // pointerInput(Unit) 的 lambda **只在第一次组合时创建**，里面读到的
            // 外部变量会被永久冻结 —— 阈值必须走 rememberUpdatedState 取最新一份，
            // 否则设置里怎么调都不生效（这就是"阈值设置无效"的根因）。
            val nextNow = rememberUpdatedState(onNext)
            val prevNow = rememberUpdatedState(onPrev)
            val onSeekNow = rememberUpdatedState(onSeek)
            val durationNow = rememberUpdatedState(effectiveDurationMs)
            val baseFracNow = rememberUpdatedState(baseFracProvider)
            val gestureModeNow = rememberUpdatedState(horizontalGesture)
            val leftPctNow = rememberUpdatedState(swipeLeftPct)
            val rightPctNow = rememberUpdatedState(swipeRightPct)
            val haptic = LocalHapticFeedback.current
            val isSlot = swipeStyle == MiniSwipeStyle.INNER_SLOT
            val useLiveGlass = backdropMaterial.isLiveBackdrop && !skin.inkTheme
            val isDarkVeil = backdropMaterial == MiniBackdropMaterial.DARK_VEIL_GLASS && useLiveGlass
            val canMiniCrystalAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && supportsHardwareRenderBlur()
            val miniCrystalShader = remember(canMiniCrystalAgsl) {
                if (canMiniCrystalAgsl) runCatching { RuntimeShader(CRYSTAL_REFRACT_AGSL) }.getOrNull() else null
            }
            val avgCornerDp = ((topCornerDp + bottomCornerDp) / 2f).dp
            val darkVeilSkin = remember(skin, isDarkVeil) {
                if (isDarkVeil && skin.isLight) {
                    skin.copy(
                        isLight = false,
                        text = Color(0xFFF3F7F4),
                        textMuted = Color(0xB8E6EFE9),
                        textDim = Color(0x8ADBE6DF)
                    )
                } else skin
            }
            val outerOriginRef = remember { FloatArray(2) }
            val homeVisible = LocalHomeVisible.current

            // 外层容器永远稳住布局占位、触摸坐标与（槽内模式下的）微暗底座，避免拖拽时触摸区域跟着偏移；
            // 注意：
            // 1) 槽内底座是半透明表面，不能叠 Modifier.shadow —— Android 硬件阴影会在半透明底下面透出一块矩形暗斑；
            // 2) clickable 不能挂在未裁圆角的外层上，否则左半边无子按钮区起滑时会触发默认矩形按压涟漪闪框。
            Box(
                modifier = modifier
                    .padding(horizontal = sideMarginDp.dp)
                    .padding(bottom = bottomDp.dp)
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        val p = coords.positionInRoot()
                        outerOriginRef[0] = p.x
                        outerOriginRef[1] = p.y
                    }
                    .onSizeChanged { cardW = it.width.toFloat().coerceAtLeast(1f) }
                    .let { m ->
                        if (isSlot && !useLiveGlass) {
                            m.clip(shape)
                                .background(skin.surface2.copy(alpha = (cardOpacity / 100f) * 0.36f))
                                .border(1.dp, skin.text.copy(alpha = 0.09f), shape)
                        } else if (isSlot) {
                            m.clip(shape)
                        } else {
                            m
                        }
                    }
                    .pointerInput(Unit) {
                        val slop = viewConfiguration.touchSlop
                        // 位移动画：总是先停掉上一条，保证永远只有一条在跑
                        fun slideTo(target: Float, spec: AnimationSpec<Float>) {
                            animJob[0]?.cancel()
                            val from = dragXState.floatValue
                            animJob[0] = scope.launch {
                                animate(from, target, animationSpec = spec) { v, _ -> dragXState.floatValue = v }
                                animJob[0] = null
                            }
                        }

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downAtMs = SystemClock.uptimeMillis()
                            var dx = 0f
                            var dy = 0f
                            var axis = 0 // 0=未判定, 1=左右切歌, 2=上滑展开, 3=拖动进度
                            var scrubMoved = false
                            var scrubAccumDx = 0f
                            val tracker = VelocityTracker()
                            tracker.addPointerInputChange(down)

                            fun enterScrubMode(initialDeltaX: Float, longPressHaptic: Boolean) {
                                axis = 3
                                animJob[0]?.cancel()
                                animJob[0] = null
                                if (abs(dragXState.floatValue) > 0.5f) {
                                    dragXState.floatValue = 0f
                                }
                                val usableW = (cardW * 0.88f).coerceAtLeast(1f)
                                val base = baseFracNow.value().coerceIn(0f, 1f)
                                scrubFracState.floatValue = (base + initialDeltaX / usableW).coerceIn(0f, 1f)
                                scrubAccumDx = abs(initialDeltaX)
                                scrubMoved = abs(initialDeltaX) > 2f
                                isScrubbingState.value = true
                                haptic.performHapticFeedback(
                                    if (longPressHaptic) HapticFeedbackType.LongPress
                                    else HapticFeedbackType.TextHandleMove
                                )
                            }

                            try {
                                while (true) {
                                    val event = if (axis == 3) {
                                        // 进度拖动模式下在 Initial 阶段抢先消费事件，彻底杜绝松手误触播放键或打开全屏
                                        awaitPointerEvent(PointerEventPass.Initial)
                                    } else if (
                                        axis == 0 &&
                                        gestureModeNow.value == MiniHorizontalGesture.SWIPE_TRACK &&
                                        durationNow.value > 0L
                                    ) {
                                        val remain = (240L - (SystemClock.uptimeMillis() - downAtMs)).coerceAtLeast(1L)
                                        val timed = withTimeoutOrNull(remain) { awaitPointerEvent() }
                                        if (timed == null) {
                                            // 按住 240ms 未明显移动：轻震进入精调进度模式
                                            enterScrubMode(initialDeltaX = 0f, longPressHaptic = true)
                                            continue
                                        }
                                        timed
                                    } else {
                                        awaitPointerEvent()
                                    }
                                    val c = event.changes.firstOrNull { it.id == down.id } ?: break
                                    if (!c.pressed) {
                                        when (axis) {
                                            1 -> {
                                                val w = cardW
                                                val curX = dragXState.floatValue
                                                val pct = if (curX < 0) leftPctNow.value else rightPctNow.value
                                                val threshold = w * pct / 100f
                                                val dir = when {
                                                    curX <= -threshold -> -1
                                                    curX >= threshold -> 1
                                                    else -> 0
                                                }
                                                if (dir == 0) {
                                                    slideTo(0f, tween(140, easing = FastOutSlowInEasing))
                                                } else {
                                                    animJob[0]?.cancel()
                                                    val outFrom = curX
                                                    val out = scope.launch {
                                                        animate(
                                                            outFrom, dir * w * 1.2f,
                                                            animationSpec = tween(100, easing = FastOutLinearInEasing)
                                                        ) { v, _ -> dragXState.floatValue = v }
                                                    }
                                                    animJob[0] = out
                                                    scope.launch {
                                                        out.join()
                                                        if (out.isCancelled) return@launch
                                                        if (dir < 0) nextNow.value() else prevNow.value()
                                                        dragXState.floatValue = -dir * w * 1.2f
                                                        val inJob = scope.launch {
                                                            animate(
                                                                -dir * w * 1.2f, 0f,
                                                                animationSpec = tween(170, easing = FastOutSlowInEasing)
                                                            ) { v, _ -> dragXState.floatValue = v }
                                                        }
                                                        animJob[0] = inJob
                                                    }
                                                }
                                            }
                                            2 -> {
                                                val vy = tracker.calculateVelocity().y
                                                onExpandEndNow.value(vy)
                                            }
                                            3 -> {
                                                c.consume()
                                                val dur = durationNow.value
                                                if (scrubMoved && dur > 0L) {
                                                    val targetMs = (scrubFracState.floatValue.coerceIn(0f, 1f) * dur).toLong()
                                                    onSeekNow.value(targetMs)
                                                }
                                                isScrubbingState.value = false
                                            }
                                        }
                                        break
                                    }
                                    tracker.addPointerInputChange(c)
                                    val delta = c.positionChange()
                                    when (axis) {
                                        0 -> {
                                            dx += delta.x
                                            dy += delta.y
                                            when {
                                                abs(dx) > slop && abs(dx) >= abs(dy) -> {
                                                    if (gestureModeNow.value == MiniHorizontalGesture.SCRUB_PROGRESS && durationNow.value > 0L) {
                                                        enterScrubMode(initialDeltaX = dx, longPressHaptic = false)
                                                        c.consume()
                                                    } else {
                                                        axis = 1
                                                        animJob[0]?.cancel()
                                                        animJob[0] = null
                                                        dragXState.floatValue = (dragXState.floatValue + dx).coerceIn(-cardW * 1.2f, cardW * 1.2f)
                                                        c.consume()
                                                    }
                                                }
                                                swipeUpNow.value && dy < -slop && abs(dy) > abs(dx) -> {
                                                    axis = 2
                                                    onExpandStartNow.value()
                                                    onExpandDeltaNow.value(dy)
                                                    c.consume()
                                                }
                                                dy > slop && abs(dy) > abs(dx) -> break
                                            }
                                        }
                                        1 -> {
                                            c.consume()
                                            dragXState.floatValue = (dragXState.floatValue + delta.x).coerceIn(-cardW * 1.2f, cardW * 1.2f)
                                        }
                                        2 -> {
                                            c.consume()
                                            onExpandDeltaNow.value(delta.y)
                                        }
                                        3 -> {
                                            c.consume()
                                            if (delta.x != 0f) {
                                                val usableW = (cardW * 0.88f).coerceAtLeast(1f)
                                                scrubAccumDx += abs(delta.x)
                                                if (scrubAccumDx >= 3f) scrubMoved = true
                                                scrubFracState.floatValue = (scrubFracState.floatValue + delta.x / usableW).coerceIn(0f, 1f)
                                            }
                                        }
                                    }
                                }
                            } finally {
                                if (isScrubbingState.value) {
                                    isScrubbingState.value = false
                                }
                            }
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            val curDragX = dragXState.floatValue
                            translationX = curDragX
                            val ratio = (kotlin.math.abs(curDragX) / cardW).coerceIn(0f, 1.2f)
                            // 位移越大越淡：槽内模式下更快渐隐融入底座，整卡模式下适度淡出保持卡片完整实体感
                            alpha = if (isSlot) {
                                (1f - ratio * 1.05f).coerceIn(0f, 1f)
                            } else {
                                1f - (ratio * 0.72f).coerceIn(0f, 0.72f)
                            }
                            // 悬浮卡片琉璃液镜波（v9 方案 B）：仅在切歌活跃帧施加 AGSL 像素级单脊折射，静止时为 null 零开销
                            var activeEffect: androidx.compose.ui.graphics.RenderEffect? = null
                            val startN = miniWaveStartNanos.longValue
                            val nowN = miniWaveClockNanos.longValue
                            if (
                                switchConfig.miniEnabled &&
                                miniWaveStyleRef.value == ListSwitchRippleStyle.CRYSTAL_REFRACT &&
                                canMiniCrystalAgsl &&
                                miniCrystalShader != null &&
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                startN > 0L &&
                                nowN >= startN &&
                                size.width > 2f &&
                                size.height > 2f
                            ) {
                                val p = ((nowN - startN).toFloat() / miniWaveDurNanos.longValue.toFloat()).coerceIn(0f, 1f)
                                if (p < 1f) {
                                    val cx = (12f + 21f * coverScale) * density
                                    val cy = size.height * 0.5f
                                    val (r, a) = evalCrystalWaveRadiusAlpha(cx, cy, size.width, size.height, density, p)
                                    if (a > 0.002f) {
                                        activeEffect = runCatching {
                                            miniCrystalShader.setFloatUniform("size", size.width, size.height)
                                            miniCrystalShader.setFloatUniform("density", density)
                                            miniCrystalShader.setFloatUniform("strength", (switchConfig.refractPct / 100f).coerceIn(0.4f, 1.7f))
                                            miniCrystalShader.setFloatUniform("isLight", if (darkVeilSkin.isLight) 1f else 0f)
                                            miniCrystalShader.setFloatUniform("wave0", cx, cy, r, a)
                                            RenderEffect.createRuntimeShaderEffect(miniCrystalShader, "content").asComposeRenderEffect()
                                        }.getOrNull()
                                    }
                                }
                            }
                            renderEffect = activeEffect
                            // 滑动产生半透明离屏层或激活 RenderEffect 折射时，必须强制按圆角裁剪，防止任何像素溢出到列表或侧栏
                            val shouldClip = kotlin.math.abs(curDragX) > 0.5f || activeEffect != null || useLiveGlass
                            if (shouldClip) {
                                this.shape = shape
                                this.clip = true
                            } else {
                                this.clip = false
                            }
                        }
                        // 实时液态玻璃模式下不叠灰圈暗底投影，避免破坏玻璃通透感；非实时玻璃保持原有外扩柔和投影
                        .let { m -> if (!isSlot && !isDragging && !useLiveGlass) m.outerCardShadow(topCornerDp.dp, bottomCornerDp.dp) else m }
                        .clip(shape)
                        .let { m ->
                            if (useLiveGlass) {
                                m
                            } else {
                                m.background(
                                    if (skin.inkTheme) skin.glassCardBg(highlighted = true)
                                    else skin.surface2.copy(alpha = cardOpacity / 100f)
                                )
                                    .border(
                                        1.dp,
                                        if (skin.inkTheme) skin.border2 else skin.text.copy(alpha = if (isSlot) 0.14f else 0.10f),
                                        shape
                                    )
                            }
                        }
                        // 点击挂在已裁圆角的内层卡片且关闭按压涟漪，避免起滑手势闪出矩形按压框
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onOpen
                        )
                ) {
                    // 真·实时透底玻璃（柔光玻璃 / 暗幕玻璃）优先接管背景；否则沿用原有宣纸远山或封面模糊玻璃
                    if (useLiveGlass) {
                        MiniLiveGlassBackdrop(
                            material = backdropMaterial,
                            blurDp = glassBlur,
                            tintOpacityPct = cardOpacity,
                            cornerRadiusDp = avgCornerDp,
                            outerOriginRef = outerOriginRef,
                            dragXProvider = { dragXState.floatValue },
                            modifier = Modifier.matchParentSize()
                        )
                    } else if (!skin.inkTheme) {
                        GlassBackdrop(
                            art = miniGlassArt(state, coverUri),
                            style = glass,
                            blurDp = glassBlur,
                            visibility = glassVisibility,
                            modifier = Modifier.matchParentSize(),
                            scrimColor = skin.surface2,
                            edgeHighlight = true,
                            scrimSpread = 0.10f
                        )
                    } else {
                        MiniFloatingMountainWaves(
                            isPlaying = state.isPlaying,
                            skin = skin,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                    // 悬浮卡片切歌内导柔光潮（复刻视频 1 宽幅光潮点亮边框 / 视频 2 丝绒慢散，严格位于封面与文字背后）
                    if (switchConfig.miniEnabled) {
                        Canvas(modifier = Modifier.matchParentSize().graphicsLayer()) {
                            val startN = miniWaveStartNanos.longValue
                            val nowN = miniWaveClockNanos.longValue
                            if (startN <= 0L || nowN < startN) return@Canvas
                            val st = miniWaveStyleRef.value
                            if (st == ListSwitchRippleStyle.CRYSTAL_REFRACT && canMiniCrystalAgsl && miniCrystalShader != null) {
                                return@Canvas
                            }
                            val p = ((nowN - startN).toFloat() / miniWaveDurNanos.longValue.toFloat()).coerceIn(0f, 1f)
                            if (p >= 1f) return@Canvas
                            val cx = (12.dp + 21.dp * coverScale).toPx()
                            val cy = size.height * 0.5f
                            val effectiveStyle = if (st == ListSwitchRippleStyle.CRYSTAL_REFRACT) {
                                ListSwitchRippleStyle.VELVET_MIST
                            } else st
                            drawVelvetGlassWave(
                                cx = cx,
                                cy = cy,
                                progress = p,
                                style = effectiveStyle,
                                bandDp = switchConfig.rippleWidthDp.toFloat(),
                                alphaScale = switchConfig.rippleAlphaPct / 100f,
                                fadePct = switchConfig.rippleFadePct,
                                isLight = darkVeilSkin.isLight,
                                rimCornerRadiusPx = avgCornerDp.toPx()
                            )
                        }
                    }
                    CompositionLocalProvider(LocalSkin provides darkVeilSkin) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = 12.dp,
                                        // 高度倍数只加"上下留白"，不动内部元素 ——
                                        // 这样调高度不会把字挤小、也不会把按钮撑变形
                                        vertical = 10.dp * heightScale
                                    ),
                                verticalAlignment = Alignment.CenterVertically
                            ) { body() }
                            // 未开丝绸声浪时沿用原有底部细进度线；开启后由丝绸声浪层融合承载进度
                            if (!visualizerEnabled && progressStyle.showsBar) {
                                MiniProgressLine(fracProvider = fracProvider, thickness = 2.5.dp, rounded = true)
                            }
                        }
                        // 脱离文档流的液态丝绸声浪层：绘制在封面与内容之上（纯 Canvas 不拦截点击），避免被封面遮挡且 0dp 撑高卡片
                        if (visualizerEnabled) {
                            MiniProgressVisualizer(
                                fracProvider = fracProvider,
                                isPlaying = state.isPlaying,
                                isScrubbing = isScrubbingState.value,
                                active = homeVisible,
                                modifier = Modifier.matchParentSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 悬浮卡片「脱离文档流」液态丝绸声浪与进度融合层（绘制于封面之上，纯 Canvas 零触摸拦截、0dp 撑高卡片）：
 * - 接入真实音频低/中频实时平滑包络，驱动双层半透明丝绸波浪柔和流动；
 * - 已播区间高光饱满、未播区间轻透隐约；拖动进度时波峰分界亮起定位光珠。
 */
@Composable
private fun MiniProgressVisualizer(
    fracProvider: () -> Float,
    isPlaying: Boolean,
    isScrubbing: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val bandCount = 24
    val viz = remember { AudioVisualizer(bandCount) }
    // [0]=bass, [1]=mid, [2]=phaseSec
    val env = remember { FloatArray(3) }
    val tickState = remember { mutableLongStateOf(0L) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val backWavePath = remember { Path() }
    val frontWavePath = remember { Path() }

    DisposableEffect(viz, active, lifecycleOwner) {
        var started = false
        fun sync(st: Lifecycle.State) {
            val want = active && st.isAtLeast(Lifecycle.State.STARTED)
            if (want && !started) {
                viz.start(0)
                started = true
            } else if (!want && started) {
                viz.stop()
                started = false
            }
        }
        sync(lifecycleOwner.lifecycle.currentState)
        val obs = LifecycleEventObserver { _, _ -> sync(lifecycleOwner.lifecycle.currentState) }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            if (started) viz.stop()
        }
    }

    LaunchedEffect(viz, isPlaying, active) {
        if (!active) {
            env[0] = 0f
            env[1] = 0f
            tickState.longValue++
            return@LaunchedEffect
        }
        var lastMs = SystemClock.uptimeMillis()
        while (true) {
            val nowMs = SystemClock.uptimeMillis()
            val dtSec = ((nowMs - lastMs).coerceIn(8L, 80L)) / 1000f
            lastMs = nowMs
            val alive = withContext(Dispatchers.Default) {
                val ok = if (isPlaying) viz.poll(0.95f, true) else false
                if (!ok) viz.decayToZero()
                val src = viz.levels
                var bSum = 0f
                var mSum = 0f
                if (ok) {
                    for (i in 0..4) bSum += src[i].coerceIn(0f, 1f)
                    for (i in 5..14) mSum += src[i].coerceIn(0f, 1f)
                    bSum = (bSum / 5f * 1.18f).coerceIn(0f, 1f)
                    mSum = (mSum / 10f * 1.24f).coerceIn(0f, 1f)
                }
                env[0] += (bSum - env[0]) * (if (bSum > env[0]) 0.28f else 0.11f)
                env[1] += (mSum - env[1]) * (if (mSum > env[1]) 0.24f else 0.11f)
                if (env[0] < 0.003f) env[0] = 0f
                if (env[1] < 0.003f) env[1] = 0f
                if (isPlaying) {
                    env[2] = (env[2] + dtSec) % 3600f
                }
                isPlaying || env[0] > 0.003f || env[1] > 0.003f
            }
            tickState.longValue++
            if (!alive) break
            delay(24L)
        }
    }

    val isLight = skin.isLight
    val c1 = skin.accent
    val c2 = remember(skin.accent, isLight) {
        androidx.compose.ui.graphics.lerp(skin.accent, Color.White, if (isLight) 0.22f else 0.48f)
    }
    val unp = skin.text

    Canvas(modifier = modifier.graphicsLayer()) {
        @Suppress("UNUSED_VARIABLE")
        val tick = tickState.longValue
        val frac = fracProvider().coerceIn(0f, 1f)
        val w = size.width
        val h = size.height
        if (w <= 2f || h <= 2f) return@Canvas

        val bass = env[0]
        val mid = env[1]
        val tSec = env[2]
        val px = w * frac
        val energy = bass * 0.6f + mid * 0.4f
        val amp = if (isPlaying) 0.34f + 0.66f * energy else 0.12f
        val piF = PI.toFloat()

        // 构建复用的双层平滑丝绸波浪 Path（每帧 reset，零堆分配）
        val stepBack = 6.dp.toPx().coerceAtLeast(4f)
        val stepFront = 5.dp.toPx().coerceAtLeast(4f)

        fun buildBackWave() {
            backWavePath.reset()
            backWavePath.moveTo(0f, h)
            var x = 0f
            while (x <= w + stepBack) {
                val cx = x.coerceAtMost(w)
                val u = cx / w
                val envShape = 0.25f + 0.75f * sin(u * piF)
                val y = h - (8.dp.toPx() + (15.dp.toPx() * amp * envShape) * (0.55f + 0.45f * sin(u * 8.5f - tSec * 2.1f + 1.4f)))
                backWavePath.lineTo(cx, y)
                if (cx >= w) break
                x += stepBack
            }
            backWavePath.lineTo(w, h)
            backWavePath.close()
        }

        frontWavePath.reset()
        var firstFront = true
        var x = 0f
        while (x <= w + stepFront) {
            val cx = x.coerceAtMost(w)
            val u = cx / w
            val envShape = 0.30f + 0.70f * sin(u * piF)
            val v = sin(u * 10.5f - tSec * 3.4f) * 0.6f + cos(u * 17f - tSec * 2.3f) * 0.4f
            val y = h - (6.dp.toPx() + (19.dp.toPx() * amp * envShape) * (0.5f + 0.5f * v))
            if (firstFront) {
                frontWavePath.moveTo(cx, y)
                firstFront = false
            } else {
                frontWavePath.lineTo(cx, y)
            }
            if (cx >= w) break
            x += stepFront
        }

        fun drawSilkRegion(played: Boolean) {
            val left = if (played) 0f else px
            val right = if (played) px else w
            if (right - left <= 0.5f) return
            buildBackWave()
            clipRect(left = left, top = 0f, right = right, bottom = h) {
                drawPath(
                    path = backWavePath,
                    brush = Brush.verticalGradient(
                        0.0f to if (played) c1.copy(alpha = if (isLight) 0.20f else 0.28f) else unp.copy(alpha = if (isLight) 0.08f else 0.10f),
                        1.0f to if (played) c1.copy(alpha = 0.04f) else unp.copy(alpha = 0.02f),
                        startY = h * 0.46f,
                        endY = h
                    )
                )
                // 复用 backWavePath 作为前浪闭合填充，零额外 Path 分配
                backWavePath.reset()
                backWavePath.addPath(frontWavePath)
                backWavePath.lineTo(w, h)
                backWavePath.lineTo(0f, h)
                backWavePath.close()
                drawPath(
                    path = backWavePath,
                    brush = Brush.verticalGradient(
                        0.0f to if (played) c2.copy(alpha = if (isLight) 0.34f else 0.46f) else unp.copy(alpha = if (isLight) 0.12f else 0.14f),
                        1.0f to if (played) c1.copy(alpha = if (isLight) 0.10f else 0.16f) else unp.copy(alpha = 0.03f),
                        startY = h * 0.42f,
                        endY = h
                    )
                )
                drawPath(
                    path = frontWavePath,
                    color = if (played) c2.copy(alpha = if (isLight) 0.72f else 0.86f) else unp.copy(alpha = if (isLight) 0.22f else 0.26f),
                    style = Stroke(width = (if (played) 1.5.dp else 1.0.dp).toPx(), cap = StrokeCap.Round)
                )
            }
        }
        drawSilkRegion(played = false)
        drawSilkRegion(played = true)

        // 拖动进度时在波峰分界点亮起清晰微光珠，提升松手定位精准度
        if (isScrubbing) {
            val u = frac
            val envShape = 0.30f + 0.70f * sin(u * piF)
            val v = sin(u * 10.5f - tSec * 3.4f) * 0.6f + cos(u * 17f - tSec * 2.3f) * 0.4f
            val py = h - (6.dp.toPx() + (19.dp.toPx() * amp * envShape) * (0.5f + 0.5f * v))
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to c2.copy(alpha = 0.90f),
                    1.0f to Color.Transparent,
                    center = Offset(px, py),
                    radius = 12.dp.toPx()
                ),
                radius = 12.dp.toPx(),
                center = Offset(px, py)
            )
            drawCircle(
                color = if (isLight) c1 else Color.White,
                radius = 2.8.dp.toPx(),
                center = Offset(px, py)
            )
        }
    }
}

@Composable
private fun MiniProgressLine(fracProvider: () -> Float, thickness: Dp, rounded: Boolean) {
    val skin = LocalSkin.current
    val trackColor = if (rounded) (if (skin.inkTheme) skin.border else Color.Transparent) else skin.surface3
    val accent = skin.accent
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(if (skin.inkTheme && rounded) 5.dp else thickness)
            .graphicsLayer()
    ) {
        val barH = if (skin.inkTheme && rounded) 2.dp.toPx() else size.height
        val topY = (size.height - barH) / 2f
        if (trackColor.alpha > 0f) {
            drawRect(color = trackColor, topLeft = Offset(0f, topY), size = Size(size.width, barH))
        }
        val frac = fracProvider().coerceIn(0f, 1f)
        if (frac > 0f) {
            val w = size.width * frac
            val r = if (rounded) barH / 2f else 0f
            drawRoundRect(
                color = accent,
                topLeft = Offset(0f, topY),
                size = Size(w, barH),
                cornerRadius = CornerRadius(r, r)
            )
            // 宣纸主题游丝进度末端带一颗温润墨珠 / 金珠
            if (skin.inkTheme && rounded) {
                drawCircle(
                    color = accent,
                    radius = 2.4.dp.toPx(),
                    center = Offset(w.coerceIn(2.4.dp.toPx(), size.width - 2.4.dp.toPx()), size.height / 2f)
                )
            }
        }
    }
}

/**
 * 悬浮卡片玻璃层用的封面。
 *
 * 和列表里那张缩略图分开加载：玻璃要的是一张够大、糊开后还认得出的图，
 * 复用 200px 的缩略图放大再糊会全是色块。只在卡片真的叠玻璃时才加载。
 */
@Composable
private fun miniGlassArt(
    state: PlayerUiState,
    coverUri: android.net.Uri?
): androidx.compose.ui.graphics.ImageBitmap? {
    val context = LocalContext.current
    var art by remember(state.mediaId, state.albumId, coverUri) {
        mutableStateOf(ArtworkLoader.peek(state.albumId, 320, coverUri, OnlineCover.keyOf(state.title, state.artist)))
    }
    LaunchedEffect(state.albumId, coverUri, state.title, state.artist) {
        art = ArtworkLoader.load(
            context = context,
            albumId = state.albumId,
            sizePx = 320,
            sourceUri = coverUri,
            coverKey = OnlineCover.keyOf(state.title, state.artist)
        ) ?: ArtworkLoader.online(state.mediaId)
    }
    return art
}

private data class MiniCoverSnap(
    val albumId: Long,
    val seed: String,
    val sourceUri: android.net.Uri?,
    val songId: Long,
    val coverKey: String?
)

@Composable
private fun RowScope.MiniPlayerBody(
    state: PlayerUiState,
    song: Song?,
    coverSnap: MiniCoverSnap,
    flipProgressProvider: (() -> Float)? = null,
    coverFx: ListSwitchCoverFx = ListSwitchCoverFx.FLIP,
    /** 播放进度毫秒读取器：供孤立时间文字读取，避免 500ms 整卡重组 */
    posProvider: () -> Long,
    /** 播放进度 0~1 读取器：环形进度绘制层直读 */
    fracProvider: () -> Float,
    /** 封面大小倍数（设置里可调） */
    coverScale: Float = 1f,
    /** 封面圆角 (dp) */
    coverCornerDp: Int = 10,
    /** 播放键外圈套环形进度（悬浮玻璃卡片专用） */
    progressRing: Boolean = false,
    /** 在歌手行下方独立显示当前进度 / 总时长（悬浮卡片专用） */
    showTime: Boolean = false,
    /** 是否正处于悬浮卡片横向拖动进度态：原地把歌手行无缝切为高亮时间预览 */
    isScrubbing: Boolean = false,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit
) {
    val skin = LocalSkin.current
    val palette = rememberPlayerControlPalette(state, song)
    val totalMs = if (state.durationMs > 0L) state.durationMs else (song?.durationMs ?: 0L)
    CoverArt(
        albumId = coverSnap.albumId,
        seed = coverSnap.seed,
        modifier = Modifier
            .size(42.dp * coverScale)
            .then(
                if (flipProgressProvider != null) {
                    Modifier.graphicsLayer {
                        val rawP = flipProgressProvider()
                        if (rawP >= 0.999f) {
                            rotationY = 0f
                            scaleX = 1f
                            scaleY = 1f
                            clip = false
                        } else if (coverFx == ListSwitchCoverFx.DIP) {
                            val s = if (rawP < 0.24f) {
                                1f - 0.068f * sin((rawP / 0.24f) * PI * 0.5).toFloat()
                            } else {
                                val q = (rawP - 0.24f) / 0.76f
                                val spring = (exp(-4.6 * q) * cos(PI * 1.45 * q)).toFloat()
                                1f - 0.068f * spring
                            }
                            rotationY = 0f
                            scaleX = s
                            scaleY = s
                            clip = false
                        } else {
                            val ease = if (rawP < 0.5f) {
                                2f * rawP * rawP
                            } else {
                                1f - (-2f * rawP + 2f).pow(2.4f) / 2f
                            }
                            val theta = 180f * ease
                            rotationY = if (theta <= 90f) theta else theta - 180f
                            val lift = 1f + 0.055f * sin(PI * ease).toFloat()
                            scaleX = lift
                            scaleY = lift
                            cameraDistance = 12f * density
                            shape = RoundedCornerShape(coverCornerDp.dp)
                            clip = true
                        }
                    }
                } else Modifier
            ),
        cornerRadius = coverCornerDp.dp,
        // 解码尺寸跟着放大，不然 2 倍下是拉糊的 200px
        sizePx = (200 * coverScale).toInt(),
        sourceUri = coverSnap.sourceUri,
        songId = coverSnap.songId,
        coverKey = coverSnap.coverKey
    )
    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
        Text(
            text = state.title.ifBlank { song?.title ?: "未在播放" },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        AnimatedContent(
            targetState = isScrubbing && state.hasItem,
            transitionSpec = { fadeIn(tween(110)) togetherWith fadeOut(tween(110)) },
            label = "miniArtistOrScrubTime"
        ) { scrubbing ->
            if (scrubbing) {
                MiniTimeText(
                    posProvider = posProvider,
                    totalMs = totalMs,
                    accentColor = skin.accent,
                    bold = true
                )
            } else {
                Text(
                    text = state.artist.ifBlank { song?.artist ?: "—" },
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (showTime && state.hasItem) {
            Spacer(Modifier.height(2.dp))
            Box(Modifier.graphicsLayer { alpha = if (isScrubbing) 0f else 1f }) {
                MiniTimeText(posProvider = posProvider, totalMs = totalMs, accentColor = skin.accent.copy(alpha = 0.90f))
            }
        }
    }
    CtrlButton(
        icon = SonanceIcons.Prev,
        contentDescription = "上一首",
        onClick = onPrev,
        size = 36.dp,
        iconSize = 17.dp
    )
    if (progressRing) {
        PlayPauseRing(
            fracProvider = fracProvider,
            isPlaying = state.isPlaybackActive,
            onClick = onPlayPause,
            palette = palette
        )
    } else {
        PlayPauseButton(
            isPlaying = state.isPlaybackActive,
            onClick = onPlayPause,
            size = 40.dp,
            iconSize = 18.dp,
            palette = palette,
            useMiniShape = true
        )
    }
    CtrlButton(
        icon = SonanceIcons.Next,
        contentDescription = "下一首",
        onClick = onNext,
        size = 36.dp,
        iconSize = 17.dp
    )
}

@Composable
private fun MiniTimeText(
    posProvider: () -> Long,
    totalMs: Long,
    accentColor: Color,
    bold: Boolean = false
) {
    // 仅在整秒数变化时重组（1Hz 而非 5Hz）；拖动进度时随着秒数变化实时刷新
    val elapsedSec by remember(posProvider) {
        androidx.compose.runtime.derivedStateOf { posProvider().coerceAtLeast(0L) / 1000L }
    }
    val timeText = if (totalMs > 0L) {
        "${formatDuration(elapsedSec * 1000L)} / ${formatDuration(totalMs)}"
    } else {
        formatDuration(elapsedSec * 1000L)
    }
    Text(
        text = timeText,
        style = MaterialTheme.typography.labelMedium.copy(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            fontFeatureSettings = "tnum",
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
        ),
        color = accentColor,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip
    )
}

/**
 * 套着环形进度的播放键（悬浮玻璃卡片用）。
 *
 * 进度贴在卡片底边的那种线，在 20dp 大圆角 + 液态玻璃透出深色列表时
 * 几乎不可见 —— 环绕着播放键转，玻璃卡片上才"看得见"进度。
 *
 * 环的直径与原来 40dp 的按钮完全一致，键体缩到 32dp 让出环的厚度：
 * 行高不变，卡片不会因此变高。
 */
@Composable
private fun PlayPauseRing(
    fracProvider: () -> Float,
    isPlaying: Boolean,
    onClick: () -> Unit,
    palette: PlayButtonPalette
) {
    val skin = LocalSkin.current
    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            val stroke = 2.dp.toPx()
            val d = size.minDimension - stroke
            val tl = Offset(stroke / 2f, stroke / 2f)
            // 轨道：主题文字色的低透明版 —— 深浅主题下都可见，又不会抢过内容
            drawArc(
                color = skin.text.copy(alpha = 0.18f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = tl,
                size = Size(d, d),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            val frac = fracProvider()
            if (frac > 0f) {
                drawArc(
                    color = skin.accent,
                    startAngle = -90f,
                    sweepAngle = 360f * frac.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = tl,
                    size = Size(d, d),
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }
        PlayPauseButton(
            isPlaying = isPlaying,
            onClick = onClick,
            size = 32.dp,
            iconSize = 14.dp,
            palette = palette,
            useMiniShape = true
        )
    }
}

/* ============================================================
 * 底部播放条（平板 / 横屏宽屏）
 * ============================================================ */

@Composable
fun PlayerBar(
    state: PlayerUiState,
    song: Song?,
    onOpen: () -> Unit,
    /** 三态播放模式切换（随机 / 列表循环 / 单曲循环）。原来是 onShuffle + onRepeat 两个 */
    onCyclePlayMode: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onVolume: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 78.dp,
    positionMsProvider: (() -> Long)? = null
) {
    val palette = rememberPlayerControlPalette(state, song)
    // 封面来源：state 里是 String，这里解析一次复用，避免每次重组都 new 一个 Uri
    val coverUri = remember(state.sourceUri) {
        state.sourceUri?.let { android.net.Uri.parse(it) }
    }

    val skin = LocalSkin.current
    val posProvider = positionMsProvider ?: { state.positionMs }
    val duration = if (state.durationMs > 0) state.durationMs else (song?.durationMs ?: 0L)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(skin.surface2)
            .windowInsetsPadding(
                WindowInsets.navigationBars
                    .union(WindowInsets.mandatorySystemGestures)
                    .only(WindowInsetsSides.Bottom)
            )
    ) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier
                .width(210.dp)
                .clickable(onClick = onOpen),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CoverArt(
                albumId = state.albumId,
                seed = state.title + state.artist,
                modifier = Modifier.size(46.dp),
                cornerRadius = 7.dp,
                sizePx = 220,
                sourceUri = coverUri,
                songId = state.mediaId,
                coverKey = OnlineCover.keyOf(state.title, state.artist)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.title.ifBlank { "未在播放" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = state.artist.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TransportControls(
                isPlaying = state.isPlaybackActive,
                playMode = PlayMode.of(state.shuffle, state.repeat),
                onCyclePlayMode = onCyclePlayMode,
                onPrev = onPrev,
                onPlayPause = onPlayPause,
                onNext = onNext,
                // 这一行右侧本来就有队列图标，这里不重复放
                ctrlSize = 30.dp,
                ctrlIcon = 15.dp,
                playSize = 36.dp,
                playIcon = 16.dp,
                gap = 4.dp,
                playButtonPalette = palette
            )
            PlayerBarProgressRow(posProvider = posProvider, duration = duration, onSeek = onSeek)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VolumeSlider(
                volume = state.userVolume,
                onVolumeChange = onVolume,
                modifier = Modifier.width(118.dp)
            )
            IconAction(
                icon = SonanceIcons.Queue,
                contentDescription = "播放队列",
                onClick = onOpenQueue,
                iconSize = 18.dp,
                tint = skin.textMuted
            )
        }
    }
    }
}

@Composable
private fun PlayerBarProgressRow(posProvider: () -> Long, duration: Long, onSeek: (Long) -> Unit) {
    val posMs = posProvider()
    val frac = progressFraction(posMs, duration)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        TimeLabel(formatDuration(posMs))
        SonanceSlider(
            value = frac,
            onValueChange = { f -> onSeek((f * duration).toLong()) },
            modifier = Modifier.weight(1f),
            trackHeight = 4.dp,
            thumbSize = 11.dp
        )
        TimeLabel(formatDuration(duration))
    }
}

@Composable
private fun TimeLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = LocalSkin.current.textMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(38.dp)
    )
}

/* ============================================================
 * 正在播放侧栏（平板 / 桌面宽屏）
 * ============================================================ */

/**
 * 右侧面板的三层：封面 / 歌词 / 律动柱。
 * 顺序与手机播放页 `PlayerLayer` 一致，横向滑动时环形轮转。
 */
private const val PANEL_LAYER_COVER = 0
private const val PANEL_LAYER_LYRICS = 1
private const val PANEL_LAYER_VISUALIZER = 2
private const val PANEL_LAYER_COUNT = 3

@Composable
fun NowPlayingPanel(
    state: PlayerUiState,
    song: Song?,
    /** 三态播放模式切换（随机 / 列表循环 / 单曲循环）。原来是 onShuffle + onRepeat 两个 */
    onCyclePlayMode: () -> Unit,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onVolume: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    onOpenQueue: () -> Unit,
    onFavorite: () -> Unit,
    isFavorite: Boolean,
    modifier: Modifier = Modifier,
    /**
     * 半透明面板：沉浸皮肤下让整页的封面玻璃背景透出来 ——
     * 左侧列表已经是这个观感，右侧播放区原来是实心色，两边接不上。
     */
    translucent: Boolean = false,
    /** 面板内**上滑** = 下一首（和手机播放页同一方向语义） */
    onSwipeUp: (() -> Unit)? = null,
    /** 面板内**下滑** = 上一首 */
    onSwipeDown: (() -> Unit)? = null,
    positionMsProvider: (() -> Long)? = null
) {
    val palette = rememberPlayerControlPalette(state, song)
    // 封面来源：state 里是 String，这里解析一次复用，避免每次重组都 new 一个 Uri
    val coverUri = remember(state.sourceUri) {
        state.sourceUri?.let { android.net.Uri.parse(it) }
    }

    val skin = LocalSkin.current
    val posProvider = positionMsProvider ?: { state.positionMs }
    val duration = if (state.durationMs > 0) state.durationMs else (song?.durationMs ?: 0L)
    val pulsePhase = rememberThrottledPhase(
        active = state.isPlaying,
        periodMs = 1800,
        reverse = true,
        stepMs = 40L
    )

    // ---- 面板内手势：上下切歌 / 左右切层 ----
    //
    // 手机上的三层是 HorizontalPager（跟手）。这里是只读预览面板，需求明确不要跟手位移，
    // 所以改成「主轴判定 + 松手过阈值触发 + AnimatedContent 过渡」：
    //   纵向：沿用原来的 56dp 阈值，上滑下一首、下滑上一首；
    //   横向：同样 56dp，左滑下一层、右滑上一层，三层环形循环。
    // 判定前**不消费**事件（子级 Slider 仍能正常拖动）；判定后只消费自己的主轴方向，
    // 纵向不会切层、横向不会切歌。手势只挂在本面板上，左侧列表完全不受影响。
    val swipeThreshold = rememberUpdatedState(with(LocalDensity.current) { 56.dp.toPx() })
    val swipeUpNow = rememberUpdatedState(onSwipeUp)
    val swipeDownNow = rememberUpdatedState(onSwipeDown)

    // 右侧面板自己的当前层：**不和手机 FullPlayer 的 layerPager 共享**。
    // 右侧是常驻预览，手机全屏播放页可能根本没打开；一旦共享，任一侧切层都会
    // 把另一侧的状态劫持走，而两边的宽度/排版又完全不同，恢复时还得追着改。
    var layer by remember { mutableIntStateOf(PANEL_LAYER_COVER) }
    val currentLayer = rememberUpdatedState(layer)
    // 过渡方向：+1 新内容从右侧进（手指左滑），-1 从左侧进
    var slideDir by remember { mutableIntStateOf(1) }

    val context = LocalContext.current
    val prefs = remember(context) { Prefs(context) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (translucent) skin.surface.copy(alpha = 0.46f) else skin.surface)
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var axis = 0 // 0 = 未判定，1 = 横向，2 = 纵向
                    var dx = 0f
                    var dy = 0f
                    var aborted = false

                    // 主轴判定：过 touch slop 才锁定方向；歌词页纵向滑动直接让给歌词列表滚动
                    while (axis == 0) {
                        val e = awaitPointerEvent()
                        val c = e.changes.firstOrNull { it.id == down.id }
                        if (c == null || !c.pressed || c.isConsumed) {
                            aborted = true
                            break
                        }
                        val d = c.positionChange()
                        dx += d.x
                        dy += d.y
                        if (abs(dx) > slop || abs(dy) > slop) {
                            if (abs(dx) > abs(dy)) {
                                axis = 1
                                dx = 0f
                            } else if (currentLayer.value == PANEL_LAYER_LYRICS) {
                                aborted = true
                                break
                            } else {
                                axis = 2
                                dy = 0f
                            }
                        }
                    }

                    if (!aborted && axis != 0) {
                        // 主轴已锁定：后续位移全部归自己，并消费掉，避免和任何子级/祖先抢
                        while (true) {
                            val e = awaitPointerEvent()
                            val c = e.changes.firstOrNull { it.id == down.id }
                            if (c == null || !c.pressed) break
                            val d = c.positionChange()
                            if (axis == 1) dx += d.x else dy += d.y
                            c.consume()
                        }
                        val t = swipeThreshold.value
                        if (axis == 1) {
                            // 左滑 → 下一层；右滑 → 上一层（和手机 pager 的方向语义一致）
                            if (dx <= -t) {
                                slideDir = 1
                                layer = (layer + 1) % PANEL_LAYER_COUNT
                            } else if (dx >= t) {
                                slideDir = -1
                                layer = (layer + PANEL_LAYER_COUNT - 1) % PANEL_LAYER_COUNT
                            }
                        } else {
                            if (dy <= -t) swipeUpNow.value?.invoke()
                            else if (dy >= t) swipeDownNow.value?.invoke()
                        }
                    }
                }
            }
            .padding(horizontal = 22.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (state.isPlaying) skin.accent else skin.textMuted)
                    .graphicsLayer {
                        alpha = if (state.isPlaying) (1f - 0.75f * pulsePhase.value) else 1f
                    }
            )
            Text(
                text = if (state.isPlaying) "正在播放" else "已暂停",
                style = MaterialTheme.typography.labelMedium,
                color = skin.accent
            )
            Spacer(Modifier.weight(1f))
            // 三层指示：只用小圆点，**不可点击**（面板内不提供任何设置/切换入口）
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(PANEL_LAYER_COUNT) { i ->
                    Box(
                        Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(
                                if (i == layer) skin.accent
                                else skin.textMuted.copy(alpha = 0.35f)
                            )
                    )
                }
            }
        }

        // 三层（封面 / 歌词 / 律动柱）复用封面原来那块区域。
        // 过渡是淡入淡出 + 轻微位移，不做跟手位移预览（和右侧切歌同一手感）。
        AnimatedContent(
            targetState = layer,
            transitionSpec = {
                val dir = slideDir
                (
                    fadeIn(tween(220, delayMillis = 40)) +
                        slideInHorizontally(tween(260)) { w -> dir * w / 10 }
                    ).togetherWith(
                        fadeOut(tween(150)) +
                            slideOutHorizontally(tween(200)) { w -> -dir * w / 10 }
                    )
            },
            label = "panelLayer",
            modifier = Modifier
                .weight(1f, fill = true)
                .fillMaxWidth()
                .padding(vertical = 16.dp)
                .clipToBounds()
        ) { l ->
            when (l) {
                PANEL_LAYER_LYRICS -> if (song != null) {
                    // 只读歌词层：同一套解析/渲染（含逐字高亮），没有任何设置入口
                    PanelLyrics(
                        song = song,
                        positionMs = posProvider(),
                        prefs = prefs,
                        isPlaying = state.isPlaying,
                        onSeek = onSeek,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "暂无可展示的内容",
                            style = MaterialTheme.typography.bodySmall,
                            color = skin.textMuted
                        )
                    }
                }

                PANEL_LAYER_VISUALIZER -> PanelVisualizer(
                    isPlaying = state.isPlaying,
                    prefs = prefs,
                    modifier = Modifier.fillMaxSize()
                )

                else -> androidx.compose.foundation.layout.BoxWithConstraints(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    val side = if (maxWidth < maxHeight) maxWidth else maxHeight
                    CoverArt(
                        albumId = state.albumId,
                        seed = state.title + state.artist,
                        modifier = Modifier
                            .size(side)
                            .clip(RoundedCornerShape(14.dp)),
                        cornerRadius = 14.dp,
                        sizePx = 800,
                        sourceUri = coverUri,
                        songId = state.mediaId,
                        coverKey = OnlineCover.keyOf(state.title, state.artist)
                    )
                }
            }
        }

        Text(
            text = state.title.ifBlank { "未在播放" },
            style = MaterialTheme.typography.headlineSmall,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = state.artist.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            color = skin.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(16.dp))

        PanelProgressBlock(posProvider = posProvider, duration = duration, onSeek = onSeek)

        Spacer(Modifier.height(16.dp))

        TransportControls(
            isPlaying = state.isPlaybackActive,
            playMode = PlayMode.of(state.shuffle, state.repeat),
            onCyclePlayMode = onCyclePlayMode,
            onPrev = onPrev,
            onPlayPause = onPlayPause,
            onNext = onNext,
            playButtonPalette = palette
            // 下面那行已经有队列图标了，这里不重复放
        )

        Spacer(Modifier.height(18.dp))

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconAction(
                icon = if (isFavorite) SonanceIcons.HeartFilled else SonanceIcons.Heart,
                contentDescription = "收藏",
                onClick = onFavorite,
                iconSize = 18.dp,
                tint = if (isFavorite) skin.accent else skin.textMuted
            )
            VolumeSlider(
                volume = state.userVolume,
                onVolumeChange = onVolume,
                modifier = Modifier.weight(1f)
            )
            IconAction(
                icon = SonanceIcons.Queue,
                contentDescription = "播放队列",
                onClick = onOpenQueue,
                iconSize = 18.dp,
                tint = skin.textMuted
            )
        }
    }
}

@Composable
private fun PanelProgressBlock(posProvider: () -> Long, duration: Long, onSeek: (Long) -> Unit) {
    val skin = LocalSkin.current
    val posMs = posProvider()
    val frac = progressFraction(posMs, duration)
    SonanceSlider(
        value = frac,
        onValueChange = { f -> onSeek((f * duration).toLong()) },
        modifier = Modifier.fillMaxWidth(),
        trackHeight = 4.dp,
        thumbSize = 12.dp
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(formatDuration(posMs), style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
        Text(formatDuration(duration), style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
    }
}

private fun Modifier.squareAspect(): Modifier = this.then(Modifier.aspectRatio(1f))

/**
 * 悬浮卡片播放器底部的三层活水波浪远山（与「宣纸诗画」播放页底部远山同源）：
 * - 播放时以 15fps 轻缓起伏流动，暂停时惯性风停入画（0fps 零功耗）；
 * - 复用 Path + 独立 graphicsLayer 隔离绘制脏区，零 GC 且不触发卡片文字/封面重组。
 */
@Composable
private fun MiniFloatingMountainWaves(
    isPlaying: Boolean,
    skin: com.sonance.player.ui.theme.Skin,
    modifier: Modifier = Modifier
) {
    val motion = rememberInkMotion(isPlaying = isPlaying, fps = 15)
    val paths = remember { List(3) { androidx.compose.ui.graphics.Path() } }
    val isNight = !skin.isLight
    val cols = remember(skin, isNight) {
        if (skin.inkTheme) {
            if (isNight) {
                arrayOf(
                    androidx.compose.ui.graphics.lerp(Color(0xFF2B4A58), skin.accent, 0.22f),
                    androidx.compose.ui.graphics.lerp(Color(0xFF203A46), skin.accent, 0.18f),
                    androidx.compose.ui.graphics.lerp(Color(0xFF162C37), skin.accent, 0.15f)
                )
            } else {
                arrayOf(
                    androidx.compose.ui.graphics.lerp(Color(0xFF8A9E96), skin.accent, 0.25f),
                    androidx.compose.ui.graphics.lerp(Color(0xFF788C83), skin.accent, 0.22f),
                    androidx.compose.ui.graphics.lerp(Color(0xFF62776E), skin.accent, 0.20f)
                )
            }
        } else {
            val base = androidx.compose.ui.graphics.lerp(skin.textMuted, skin.accent, 0.35f)
            arrayOf(base, skin.accent, base)
        }
    }
    val alphas = remember(skin.inkTheme, isNight) {
        when {
            skin.inkTheme && isNight -> floatArrayOf(0.28f, 0.38f, 0.48f)
            skin.inkTheme -> floatArrayOf(0.16f, 0.24f, 0.32f)
            isNight -> floatArrayOf(0.14f, 0.20f, 0.26f)
            else -> floatArrayOf(0.11f, 0.16f, 0.22f)
        }
    }

    androidx.compose.foundation.Canvas(
        modifier = modifier.graphicsLayer()
    ) {
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas
        val t = motion.floatValue
        val bases = floatArrayOf(h * 0.54f, h * 0.69f, h * 0.83f)
        val amps = floatArrayOf(7.2.dp.toPx(), 5.8.dp.toPx(), 4.6.dp.toPx())
        val freqs = floatArrayOf(0.0102f, 0.0138f, 0.0176f)
        val speeds = floatArrayOf(0.32f, -0.25f, 0.20f)
        val step = (w / 32f).coerceAtLeast(8f)
        for (idx in 0..2) {
            val base = bases[idx]
            val amp = amps[idx]
            val freq = freqs[idx]
            val speed = speeds[idx]
            val path = paths[idx]
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            while (x <= w + step) {
                val cx = x.coerceAtMost(w)
                val py = base -
                    kotlin.math.sin(cx * freq + t * speed + idx * 1.7f) * amp -
                    kotlin.math.cos(cx * freq * 0.52f - t * speed * 0.48f) * (amp * 0.42f)
                path.lineTo(cx, py)
                x += step
            }
            path.lineTo(w, h)
            path.close()
            drawPath(
                path = path,
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    colors = listOf(cols[idx].copy(alpha = alphas[idx]), cols[idx].copy(alpha = alphas[idx] * 0.24f)),
                    startY = (base - amp * 1.5f).coerceAtLeast(0f),
                    endY = h
                )
            )
        }
    }
}
