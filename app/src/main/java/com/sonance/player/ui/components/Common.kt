package com.sonance.player.ui.components

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.LinearGradient
import android.graphics.Shader
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.LaunchCoverSnapshot
import com.sonance.player.data.PlayButtonShape
import com.sonance.player.data.Prefs
import com.sonance.player.ui.theme.LocalMotionConfig
import com.sonance.player.ui.theme.LocalPrefs
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.Skin
import com.sonance.player.ui.theme.pressSpring
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** 矮屏（手机横屏等）紧凑布局开关 */
val LocalDenseLayout = androidx.compose.runtime.staticCompositionLocalOf { false }

/* ============================================================
 * 封面
 * ============================================================ */

/**
 * 将滚动容器（列表 / 网格 / 分页器）的滑动状态安全绑定到 [ArtworkLoader] 的引用计数闸门：
 * 滑动开始 +1，停稳或组件销毁自动 -1，杜绝多容器互相踩踏清空并发保护。
 */
@Composable
fun TrackArtworkScrollPause(key: Any, isScrolling: () -> Boolean) {
    val reading by rememberUpdatedState(isScrolling)
    LaunchedEffect(key) {
        var held = false
        try {
            snapshotFlow { reading() }
                .distinctUntilChanged()
                .collect { active ->
                    if (active && !held) {
                        ArtworkLoader.beginScrollPause()
                        held = true
                    } else if (!active && held) {
                        ArtworkLoader.endScrollPause()
                        held = false
                    }
                }
        } finally {
            if (held) ArtworkLoader.endScrollPause()
        }
    }
}

@Composable
fun CoverArt(
    albumId: Long,
    seed: String,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    sizePx: Int = 400,
    showPlaceholderMark: Boolean = true,
    sourceUri: android.net.Uri? = null,
    /** 传入后即可享受「本地没封面时用在线补的封面」 */
    songId: Long = -1L,
    /**
     * 这首歌的在线封面缓存 key（`OnlineCover.keyOf(title, artist)`）。
     *
     * 传了它，本地（MediaStore / 内嵌）没有封面时会继续去读**已经下载落盘**的封面 ——
     * 重启后不播放也能直接显示，而不是先给占位图。传 null 就退回原来的行为。
     */
    coverKey: String? = null
) {
    val context = LocalContext.current
    val prefs = LocalPrefs.current ?: remember(context) { Prefs(context.applicationContext) }
    val coverRevision = ArtworkLoader.coverRevision(coverKey)
    val selectedRevision = ArtworkLoader.selectedRevision(songId)
    val resetVersion = ArtworkLoader.cacheResetVersion
    // 首帧就直接读内存缓存 —— 已加载过的封面必须立刻出现，不能先给占位图。
    // （load() 是 suspend 的，即使缓存命中也要走协程调度，等好几帧才赋值，
    //   表现就是"滚回来还要等半秒"。）
    // sizePx 也进 key：尺寸档变了要重新 peek，否则播放页会拿到列表留下的缩略图。
    // peekAny（不是 peek）：本尺寸档没现成的就先用缩略图档那份顶上，
    // 免得播放页在解码 900px 的那几百毫秒里先闪一张占位图。
    val exactCached = remember(albumId, sizePx, sourceUri, coverKey, coverRevision, resetVersion) {
        ArtworkLoader.peek(albumId, sizePx, sourceUri, coverKey)
    }
    var bitmap by remember(albumId, sizePx, sourceUri, songId, coverKey, resetVersion) {
        // 内存缓存没有时回落到「上次播放封面」落盘快照：放进 bitmap（而非 selected），
        // 避免无自定义封面时 LaunchedEffect 里的 selected = null 把首帧快照清空闪回占位图
        mutableStateOf(
            exactCached
                ?: ArtworkLoader.peekAny(albumId, sizePx, sourceUri, coverKey)
                ?: LaunchCoverSnapshot.peekCover(context, songId)
        )
    }
    var selected by remember(albumId, sizePx, sourceUri, songId, selectedRevision, resetVersion) {
        mutableStateOf(ArtworkLoader.peekSelected(albumId, sizePx, sourceUri, songId))
    }

    // 内存精准命中且无需探测手选封面 / 写冷启动快照时，完全跳过 LaunchedEffect（0 协程启动、0 调度开销）。
    val legacyPinned = remember(songId, selectedRevision) {
        songId > 0L && !prefs.pinnedCoverUrl(songId).isNullOrBlank()
    }
    val needSelectedCheck = selected == null &&
        ArtworkLoader.mayHaveSelected(songId, legacyPinned) &&
        (legacyPinned || com.sonance.player.data.CoverCache.hasAnySelectedCovers(context))
    val needsAsyncLoad = needSelectedCheck ||
        (selected != null && sizePx >= 512) ||
        (selected == null && exactCached != null && (bitmap !== exactCached || sizePx >= 512)) ||
        (selected == null && exactCached == null && (albumId > 0 || sourceUri != null || coverKey != null))

    if (needsAsyncLoad) {
        LaunchedEffect(albumId, sizePx, sourceUri, songId, coverKey, coverRevision, selectedRevision, resetVersion) {
            if (needSelectedCheck) {
                val chosen = ArtworkLoader.loadSelected(context, albumId, sizePx, sourceUri, songId, coverKey, legacyPinned)
                if (chosen != null) {
                    selected = chosen
                    if (sizePx >= 512) {
                        LaunchCoverSnapshot.saveCoverDebounced(context, songId, chosen)
                    }
                    return@LaunchedEffect
                }
            }
            if (selected != null) {
                if (sizePx >= 512) {
                    LaunchCoverSnapshot.saveCoverDebounced(context, songId, selected!!)
                }
                return@LaunchedEffect
            }
            // 精准尺寸内存缓存已命中：直接同步给 bitmap 并复用，0 信号量 / 0 磁盘 stat！
            if (exactCached != null) {
                if (bitmap !== exactCached) bitmap = exactCached
                if (sizePx >= 512) {
                    LaunchCoverSnapshot.saveCoverDebounced(context, songId, exactCached)
                }
                return@LaunchedEffect
            }
            // 缓存命中：同步取，不走协程
            ArtworkLoader.peek(albumId, sizePx, sourceUri, coverKey)?.let {
                bitmap = it
                if (sizePx >= 512) {
                    LaunchCoverSnapshot.saveCoverDebounced(context, songId, it)
                }
                return@LaunchedEffect
            }
            if (albumId <= 0 && sourceUri == null && coverKey == null) return@LaunchedEffect
            val loaded = ArtworkLoader.load(context, albumId, sizePx, sourceUri, coverKey)
            if (loaded != null) {
                bitmap = loaded
                if (sizePx >= 512) {
                    LaunchCoverSnapshot.saveCoverDebounced(context, songId, loaded)
                }
            }
        }
    }

    // 读 SnapshotStateMap：在线封面补进来时这里会自动重组
    val online = ArtworkLoader.online(songId)

    Box(modifier.clip(RoundedCornerShape(cornerRadius))) {
        // ⚠️ 顺序是 `online ?: bitmap`，**不能反过来**。
        //
        // 本地/内嵌封面优先的话，用户「手动搜索封面」选中的那张永远不会生效 ——
        // 因为能用到这个功能的歌，基本都已经有本地封面了，`bitmap` 一直非空，
        // 于是提示"封面已更新"但画面纹丝不动。
        //
        // 反过来是安全的：`onlineCovers` 只在两种情况下有非空值 ——
        // ① `ensureCover` 自动补的，而它只在本地确实没有封面时才会去补；
        // ② `applyCover` 用户手选的，那就该盖过本地封面。
        // 值为 null（"确认没有"的哨兵）时 `online` 返回 null，自然回落到本地封面。
        val bmp = selected ?: online ?: bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            PlaceholderCover(seed, showPlaceholderMark, Modifier.matchParentSize())
        }
    }
}

/**
 * 没有内嵌封面时生成的占位图。
 *
 * 不是"一张灰色方块"：底色由 [Skin.gradientFor] 按种子做色相偏移，
 * 前景再按种子从 6 种几何母题里挑一种画出来。同一套皮肤下也能得到
 * 几百种可区分的组合，列表里不会看起来"全都一样"。
 */
@Composable
fun PlaceholderCover(seed: String, showMark: Boolean = true, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    val colors = remember(seed, skin.id) { skin.gradientFor(seed) }
    val motif = remember(seed) { Skin.seedHash(seed) % 6 }
    val accent = remember(skin.id) { skin.accent }

    Box(modifier.background(Brush.linearGradient(colors))) {
        Canvas(Modifier.fillMaxSize()) {
            when (motif) {
                0 -> drawConcentric(accent)
                1 -> drawBarStack(accent)
                2 -> drawDiagonalBands(accent)
                3 -> drawRipple(accent)
                4 -> drawDotGrid(accent)
                else -> drawSunburst(accent)
            }
            if (showMark) {
                val r = size.minDimension * 0.055f
                drawCircle(
                    color = accent.copy(alpha = 0.55f),
                    radius = r,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawConcentric(accent: Color) {
    val c = Offset(size.width * 0.5f, size.height * 0.52f)
    val max = size.minDimension * 0.62f
    var i = 1
    while (i <= 4) {
        drawCircle(
            color = accent.copy(alpha = 0.06f + 0.05f * i),
            radius = max * i / 4f,
            center = c,
            style = Stroke(width = size.minDimension * 0.018f)
        )
        i++
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBarStack(accent: Color) {
    val n = 7
    val gap = size.width * 0.045f
    val w = (size.width - gap * (n + 1)) / n
    val base = size.height * 0.80f
    var i = 0
    while (i < n) {
        val t = (i + 1).toFloat() / n
        val h = size.height * (0.18f + 0.44f * kotlin.math.sin(t * 2.1f))
        val x = gap + i * (w + gap)
        drawRoundRect(
            color = accent.copy(alpha = 0.16f + 0.10f * t),
            topLeft = Offset(x, base - h),
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.35f, w * 0.35f)
        )
        i++
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDiagonalBands(accent: Color) {
    val step = size.width * 0.26f
    val sw = size.width * 0.085f
    var x = -size.height
    var k = 0
    while (x < size.width) {
        drawLine(
            color = accent.copy(alpha = if (k % 2 == 0) 0.14f else 0.07f),
            start = Offset(x, size.height),
            end = Offset(x + size.height, 0f),
            strokeWidth = sw
        )
        x += step
        k++
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRipple(accent: Color) {
    val cy = size.height * 0.62f
    val path = Path()
    val steps = 48
    var i = 0
    while (i <= steps) {
        val t = i.toFloat() / steps
        val y = cy + kotlin.math.sin(t * kotlin.math.PI.toFloat() * 3f) * size.height * 0.10f
        if (i == 0) path.moveTo(0f, y) else path.lineTo(t * size.width, y)
        i++
    }
    drawPath(
        path,
        color = accent.copy(alpha = 0.22f),
        style = Stroke(width = size.minDimension * 0.030f, cap = StrokeCap.Round)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDotGrid(accent: Color) {
    val n = 5
    val cell = size.width / n
    var r = 0
    while (r < n) {
        var c = 0
        while (c < n) {
            val d = ((r * 3 + c * 7) % 5) / 5f
            drawCircle(
                color = accent.copy(alpha = 0.08f + 0.14f * d),
                radius = cell * (0.06f + 0.10f * d),
                center = Offset(cell * (c + 0.5f), cell * (r + 0.5f))
            )
            c++
        }
        r++
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSunburst(accent: Color) {
    val c = Offset(size.width * 0.5f, size.height * 0.86f)
    val r = size.width * 0.78f
    var i = 0
    val n = 9
    while (i < n) {
        val a0 = 180f + i * (180f / n)
        val a1 = 180f + (i + 1) * (180f / n) - 3f
        val path = Path().apply {
            moveTo(c.x, c.y)
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r),
                startAngleDegrees = a0,
                sweepAngleDegrees = a1 - a0,
                forceMoveTo = false
            )
            close()
        }
        drawPath(path, accent.copy(alpha = if (i % 2 == 0) 0.15f else 0.07f))
        i++
    }
}

/* ============================================================
 * 按钮
 * ============================================================ */

@Composable
fun IconAction(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 18.dp,
    tint: Color = LocalSkin.current.textDim,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .size(iconSize + 16.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else tint.copy(alpha = 0.35f),
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 圆形控制按钮，可高亮表示激活。
 *
 * [highlight] 为 false 时不画圆形底色 —— 参考样机里的模式 / 跳过按钮都是
 * 「纯图标、无外框」，只有激活色（tint）变化，没有背景块。
 */
@Composable
fun CtrlButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 18.dp,
    active: Boolean = false,
    tint: Color = LocalSkin.current.textDim,
    highlight: Boolean = true
) {
    val skin = LocalSkin.current
    val motion = LocalMotionConfig.current
    Box(
        modifier = modifier
            .pressSpring(enabled = motion.touchSpringFeedback, pressedScale = 0.90f)
            .size(size)
            .clip(CircleShape)
            .background(if (highlight && active) skin.accentGlow else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) skin.accent else tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * 液态水滴播放/暂停键（参考样机样式）。
 *
 * 结构（从外到内）：
 * - 光晕：径向渐变软边光斑（不用 blur，兼容低版本），播放时呼吸律动，
 *   暂停时保留一圈微弱底光；设置里可整体关掉；
 * - 水滴本体：cyan→indigo→rose 的 135° 线性渐变圆，播放时渐变缓慢旋转 +
 *   整体轻微呼吸，按下果冻缩放（0.88）；
 * - 玻璃高光：左上角一道固定白色高光；
 * - 图标：三种样式可切（经典 / 液态三杆弹簧变形 / 极细细线），
 *   大小可在设置里缩放（60%~170%）；
 * - 触感：点击触发系统震动反馈（可在设置关闭）；
 *   点击瞬间还有一圈向外扩散的水波纹。
 *
 * 外占位尺寸沿用 [size]，布局不受影响。
 */
private val DefaultPlayGradient = listOf(Color(0xFF38BDF8), Color(0xFF6366F1), Color(0xFFEC4899))

@Composable
fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    iconSize: Dp = 22.dp,
    /** Shared gradient palette supplied by the main/mini/floating players. */
    palette: PlayButtonPalette? = null,
    /** 绘制阶段读取颜色的回调版本：供全屏播放页等滑动敏感场景使用，700ms 渐变零重组 */
    paletteProvider: (() -> PlayButtonPalette)? = null,
    /** 是否读取「悬浮卡片 / 底部迷你播放器」专属按钮形态（false 则读取播放主界面形态） */
    useMiniShape: Boolean = false
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val prefs = LocalPrefs.current ?: remember(context) { Prefs(context.applicationContext) }
    var prefsTick by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (Prefs.isPlayButtonPrefKey(key)) prefsTick++
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    val glowEnabled = remember(prefsTick, prefs) { prefs.playBtnGlow }
    val btnShape = remember(prefsTick, prefs, useMiniShape) {
        if (useMiniShape) prefs.miniPlayBtnShape else prefs.playBtnShape
    }
    val btnSizeScale = remember(prefsTick, prefs, useMiniShape) {
        if (useMiniShape) 1f else prefs.playBtnSize.scale
    }
    val effectiveSize = size * btnSizeScale
    val effectiveIconSize = iconSize * btnSizeScale
    val iconStyle = remember(prefsTick, prefs) { prefs.playBtnIconStyle }
    val iconScale = remember(prefsTick, prefs) { prefs.playBtnIconScale / 100f }
    val view = LocalView.current

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScaleState = animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 600f),
        label = "pressScale"
    )

    // 点击水波纹：0 → 1 的一次性扩散（只在绘制阶段读 ripple.value，避免 120fps 重组）
    val ripple = remember { Animatable(1f) }

    val hasCustomPalette = palette != null || paletteProvider != null
    val dropletActive = isPlaying && btnShape == PlayButtonShape.DROPLET
    val morphBlendState = animateFloatAsState(
        targetValue = if (dropletActive) 1f else 0f,
        animationSpec = tween(durationMillis = 420),
        label = "morphBlend"
    )
    // Shared colored buttons pause without abruptly dropping glow/scale.
    val playingBlendState = if (hasCustomPalette) {
        animateFloatAsState(if (isPlaying) 1f else 0f, tween(350), label = "mainButtonGlow")
    } else null

    val animRunning = isPlaying || (playingBlendState?.value ?: 0f) > 0.01f
    val morphRunning = dropletActive || morphBlendState.value > 0.01f

    // 单时钟合拍：将 breath / orbit / morph 合并进同一条协程按统一节拍步进，
    // 彻底消除多协程错相撞帧导致的 LTPO 假 60Hz 跳变；暂停后即刻 0fps 休眠。
    val decorativeStepMs = if (useMiniShape) 50L else 33L
    val clock = rememberPlayButtonClock(
        animRunning = animRunning,
        morphRunning = morphRunning,
        isPlaying = isPlaying,
        hasCustomPalette = hasCustomPalette,
        stepMs = decorativeStepMs
    )
    val breathState = clock.breath
    val orbitDegState = clock.orbitDeg
    val morphState = clock.morph
    val lastMorphRef = remember { floatArrayOf(0f) }

    val paletteState = rememberUpdatedState(palette)
    val blobPath = remember { Path() }
    val highlightPath = remember { Path() }
    val ripplePath = remember { Path() }
    val glowCache = remember { GlowDrawCache() }

    Box(
        modifier = modifier
            .size(effectiveSize),
        contentAlignment = Alignment.Center
    ) {
        // ---- 光晕（glow）：预烘焙双层高斯柔光纹理 + 径向羽化归零边缘 + GPU 层旋转/缩放 ----
        if (glowEnabled) {
            Canvas(
                Modifier
                    .requiredSize(effectiveSize * GLOW_CANVAS_RATIO)
                    .graphicsLayer {
                        val blend = playingBlendState?.value ?: if (isPlaying) 1f else 0f
                        val b = breathState.floatValue * blend
                        val s = 1f + b * 0.05f
                        scaleX = s
                        scaleY = s
                        alpha = 0.42f + 0.58f * blend
                        rotationZ = orbitDegState.floatValue - 45f
                    }
            ) {
                val p = paletteProvider?.invoke() ?: paletteState.value
                val cLight = p?.light ?: Color(0xFFA78BFA)
                val cMain = p?.main ?: Color(0xFF6366F1)
                val cDeep = p?.deep ?: Color(0xFFEC4899)
                val bmp = glowCache.ensureBitmap(cLight.toArgb(), cMain.toArgb(), cDeep.toArgb())
                drawImage(
                    image = bmp,
                    dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt())
                )
            }
        }

        // ---- 可点击的按钮本体（水滴/正圆 + 贴合高光 + 波纹 + 图标）----
        Box(
            Modifier
                .size(effectiveSize)
                .graphicsLayer {
                    val s = pressScaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clickable(interactionSource = interaction, indication = null) {
                    if (prefs.playBtnHaptics) {
                        view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    }
                    onClick()
                }
        ) {
            // 按钮本体（支持有机水滴形变 ↔ 经典正圆平滑过渡）
            Canvas(
                Modifier
                    .matchParentSize()
                    .padding(2.dp)
                    .graphicsLayer {
                        val blend = playingBlendState?.value ?: if (isPlaying) 1f else 0f
                        val b = breathState.value * blend
                        val s = 1f + b * 0.035f
                        scaleX = s
                        scaleY = s
                    }
            ) {
                val p = paletteProvider?.invoke() ?: paletteState.value
                val gradientColors = if (p != null) {
                    listOf(p.light, p.main, p.deep)
                } else {
                    DefaultPlayGradient
                }
                val orbit = orbitDegState.floatValue
                val morphProg = morphState.floatValue.also { lastMorphRef[0] = it }
                val morphAmp = morphBlendState.value
                val w = this.size.width
                val h = this.size.height
                val angleRad = Math.toRadians(orbit.toDouble() - 45.0)
                val dir = Offset(cos(angleRad).toFloat(), sin(angleRad).toFloat())
                val brush = Brush.linearGradient(
                    colors = gradientColors,
                    start = center - dir * this.size.minDimension / 2f,
                    end = center + dir * this.size.minDimension / 2f
                )
                if (morphAmp <= 0.002f) {
                    drawCircle(brush = brush)
                } else {
                    val radii = computeBlobCornerRadii(morphProg, morphAmp)
                    drawPath(organicBlobPath(blobPath, 0f, 0f, w, h, radii), brush)
                }
            }

            // 玻璃高光（严格贴合当前水滴或正圆轮廓）
            Canvas(Modifier.matchParentSize().padding(2.dp)) {
                val morphProg = morphState.value
                val morphAmp = morphBlendState.value
                val hlBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.04f),
                        Color.Transparent
                    ),
                    start = Offset(this.size.width * 0.15f, this.size.height * 0.1f),
                    end = Offset(this.size.width * 0.65f, this.size.height * 0.6f)
                )
                if (morphAmp <= 0.002f) {
                    drawCircle(brush = hlBrush)
                } else {
                    val radii = computeBlobCornerRadii(morphProg, morphAmp)
                    drawPath(organicBlobPath(highlightPath, 0f, 0f, this.size.width, this.size.height, radii), hlBrush)
                }
            }

            // 点击水波纹（在 Canvas 绘制期读取 Animatable.value，静止时几乎零开销、触发时不重组）
            Canvas(Modifier.matchParentSize().padding(2.dp)) {
                val t = ripple.value
                if (t < 1f) {
                    val morphProg = morphState.value
                    val morphAmp = morphBlendState.value
                    val strokeColor = Color.White.copy(alpha = (1f - t) * 0.55f)
                    val stroke = Stroke(width = 1.5.dp.toPx())
                    if (morphAmp <= 0.002f) {
                        val r = this.size.minDimension / 2f
                        drawCircle(
                            color = strokeColor,
                            radius = r * (0.55f + 0.48f * t),
                            style = stroke
                        )
                    } else {
                        val scale = 0.55f + 0.48f * t
                        val rw = this.size.width * scale
                        val rh = this.size.height * scale
                        val rx = (this.size.width - rw) / 2f
                        val ry = (this.size.height - rh) / 2f
                        val radii = computeBlobCornerRadii(morphProg, morphAmp)
                        drawPath(organicBlobPath(ripplePath, rx, ry, rw, rh, radii), strokeColor, style = stroke)
                    }
                }
            }

            // 中心图标
            val iconTint = rememberUpdatedState(skin.onAccent)
            val tintProvider = remember(paletteProvider) {
                { (paletteProvider?.invoke() ?: paletteState.value)?.icon ?: iconTint.value }
            }
            Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
                FluidPlayIcon(
                    isPlaying = isPlaying,
                    style = iconStyle,
                    scale = iconScale,
                    stage = effectiveIconSize,
                    tintProvider = tintProvider
                )
            }
        }
    }

    // 波纹驱动：点击释放时启动一次 0 → 1 的扩散
    androidx.compose.runtime.LaunchedEffect(interaction) {
        interaction.interactions.collect { i ->
            if (i is PressInteraction.Release) {
                ripple.snapTo(0f)
                ripple.animateTo(1f, tween(650, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
            }
        }
    }
}

/**
 * 播放/暂停键的中心图标，三种样式：
 * - 0 经典：实心播放/暂停矢量图标（原版）；
 * - 1 液态：三根圆角短杆在「三角(播放) ↔ 双杠(暂停)」之间弹簧变形（参考样机）；
 * - 2 极简：细线三角 / 细双杠。
 *
 * [scale] 是设置里的图标大小档（1.0 为原设计），[stage] 是基准图标框。
 */
@Composable
private fun FluidPlayIcon(
    isPlaying: Boolean,
    style: Int,
    scale: Float,
    stage: Dp,
    tintProvider: () -> Color
) {
    when (style) {
        0 -> {
            val painter = rememberVectorPainter(
                if (isPlaying) com.sonance.player.ui.icon.SonanceIcons.Pause
                else com.sonance.player.ui.icon.SonanceIcons.Play
            )
            val desc = if (isPlaying) "暂停" else "播放"
            Canvas(
                Modifier
                    .size(stage * scale)
                    .semantics { contentDescription = desc }
            ) {
                with(painter) {
                    draw(size, colorFilter = ColorFilter.tint(tintProvider()))
                }
            }
        }
        2 -> Canvas(Modifier.size(stage * scale)) {
            val tint = tintProvider()
            val w = this.size.width
            val h = this.size.height
            if (isPlaying) {
                val barW = w * 0.13f
                val gap = w * 0.14f
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w / 2f - gap - barW, h * 0.18f),
                    size = Size(barW, h * 0.64f),
                    cornerRadius = CornerRadius(barW / 2f)
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w / 2f + gap, h * 0.18f),
                    size = Size(barW, h * 0.64f),
                    cornerRadius = CornerRadius(barW / 2f)
                )
            } else {
                val p = Path().apply {
                    moveTo(w * 0.26f, h * 0.16f)
                    lineTo(w * 0.82f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.84f)
                    close()
                }
                drawPath(p, color = tint)
            }
        }
        else -> {
            // 液态三杆：杆宽/高/位移都按 stage 取比例，弹簧动画跟随播放态（仅在绘制阶段读 State）
            val springSpec = androidx.compose.animation.core.spring<Float>(
                dampingRatio = 0.55f, stiffness = 380f
            )
            val s = stage * scale
            val barW = s * 0.20f
            val maxBarH = s * 0.76f

            // 各杆的播放态目标：|← 杆 →|（双杠）；暂停态：三角（两根斜杆 + 左脊）
            val topTxState = animateFloatAsState(if (isPlaying) -0.24f else 0.12f, springSpec, label = "topTx")
            val topTyState = animateFloatAsState(if (isPlaying) 0f else -0.16f, springSpec, label = "topTy")
            val topRotState = animateFloatAsState(if (isPlaying) 0f else -55f, springSpec, label = "topRot")
            val botTxState = animateFloatAsState(if (isPlaying) 0.24f else 0.12f, springSpec, label = "botTx")
            val botTyState = animateFloatAsState(if (isPlaying) 0f else 0.16f, springSpec, label = "botTy")
            val botRotState = animateFloatAsState(if (isPlaying) 0f else 55f, springSpec, label = "botRot")
            val spineTxState = animateFloatAsState(if (isPlaying) -0.24f else -0.19f, springSpec, label = "spineTx")
            val spineAlphaState = animateFloatAsState(
                if (isPlaying) 0f else 1f,
                androidx.compose.animation.core.tween(280), label = "spineAlpha"
            )
            val barScaleYState = animateFloatAsState(
                if (isPlaying) 1f else 0.72f / 0.76f,
                springSpec,
                label = "barH"
            )

            FluidBar(barW, maxBarH, s, tintProvider, topTxState, topTyState, topRotState, barScaleYState, null)
            FluidBar(barW, maxBarH, s, tintProvider, botTxState, botTyState, botRotState, barScaleYState, null)
            FluidBar(barW, maxBarH, s, tintProvider, spineTxState, null, null, barScaleYState, spineAlphaState)
        }
    }
}

/**
 * 有机 blob 形变路径（对应参考样机 organicDropletMorph 的 border-radius 动画）。
 *
 * [progress] ∈ [0,1]，在四组关键帧之间插值；每组 8 个百分比 = 四角水平半径
 * （TL TR BR BL）+ 四角垂直半径（TL TR BR BL），按 CSS border-radius 的
 * 归一化规则处理相邻半径之和超边长的情况。progress=0 时也会是圆润的
 * 不规则形状（不是圆），暂停态不走这条路径、直接画正圆。
 */
private val BLOB_MORPH_KEYS = arrayOf(
    floatArrayOf(24f, 76f, 60f, 40f, 26f, 58f, 42f, 74f),
    floatArrayOf(68f, 32f, 34f, 66f, 56f, 24f, 76f, 44f),
    floatArrayOf(36f, 64f, 26f, 74f, 64f, 40f, 60f, 36f),
    floatArrayOf(54f, 46f, 76f, 24f, 32f, 68f, 32f, 68f)
)

/**
 * 节流且感知生命周期的 0..1 相位源（替代无限 Running 的 `rememberInfiniteTransition`）：
 * - [active] == false 或界面退居后台（`< STARTED`）时立刻退出 `withFrameNanos` 帧循环（0fps 休眠），
 *   同时保持当前相位不回跳；
 * - 仅当累计经过 [stepMs]（默认 33ms ≈ 30fps）才发布状态，兼顾丝滑视觉与高刷屏低功耗；
 * - 返回只读 [State<Float>] 供 `graphicsLayer` / `Canvas` 在绘制阶段读取，避免逐帧触发重组。
 */
@Composable
internal fun rememberThrottledPhase(
    active: Boolean,
    periodMs: Int,
    reverse: Boolean = false,
    stepMs: Long = 33L,
    initial: Float = 0f
): State<Float> {
    val safePeriod = periodMs.coerceAtLeast(1)
    val state = remember { mutableFloatStateOf(initial.coerceIn(0f, 1f)) }
    val progressRef = remember { floatArrayOf(initial.coerceIn(0f, 1f), 1f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(active, safePeriod, reverse, stepMs, lifecycleOwner) {
        if (!active) return@LaunchedEffect
        val clampedStepMs = stepMs.coerceAtLeast(16L)
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastMs = android.os.SystemClock.uptimeMillis()
            while (true) {
                delay(clampedStepMs)
                val nowMs = android.os.SystemClock.uptimeMillis()
                val dtMs = (nowMs - lastMs).coerceIn(0L, 120L)
                lastMs = nowMs
                val delta = dtMs.toFloat() / safePeriod.toFloat()
                var p = progressRef[0] + progressRef[1] * delta
                if (reverse) {
                    while (p > 1f || p < 0f) {
                        if (p > 1f) {
                            p = 2f - p
                            progressRef[1] = -1f
                        }
                        if (p < 0f) {
                            p = -p
                            progressRef[1] = 1f
                        }
                    }
                } else {
                    p %= 1f
                    if (p < 0f) p += 1f
                }
                progressRef[0] = p
                state.floatValue = p
            }
        }
    }
    return state
}

@androidx.compose.runtime.Stable
private class PlayButtonClockState(initialOrbitDeg: Float) {
    val breath = mutableFloatStateOf(0f)
    val orbitDeg = mutableFloatStateOf(initialOrbitDeg)
    val morph = mutableFloatStateOf(0f)
    var breathDir = 1f
    var morphDir = 1f
}

/**
 * 播放按钮统一单协程合拍时钟：
 * 将呼吸、渐变轨道旋转、水滴形变合并为单一节拍推进，彻底消除多协程错相落在相邻 VSync 导致的 60Hz 假拉升。
 */
@Composable
private fun rememberPlayButtonClock(
    animRunning: Boolean,
    morphRunning: Boolean,
    isPlaying: Boolean,
    hasCustomPalette: Boolean,
    stepMs: Long
): PlayButtonClockState {
    val clock = remember { PlayButtonClockState(if (hasCustomPalette && isPlaying) 0f else 135f) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val clampedStepMs = stepMs.coerceAtLeast(16L)
    val shouldRun = animRunning || morphRunning || (hasCustomPalette && isPlaying)
    LaunchedEffect(shouldRun, animRunning, morphRunning, isPlaying, hasCustomPalette, clampedStepMs, lifecycleOwner) {
        if (!shouldRun) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastMs = android.os.SystemClock.uptimeMillis()
            while (true) {
                delay(clampedStepMs)
                val nowMs = android.os.SystemClock.uptimeMillis()
                val dtMs = (nowMs - lastMs).coerceIn(0L, 120L).toFloat()
                lastMs = nowMs
                if (animRunning) {
                    var b = clock.breath.floatValue + clock.breathDir * (dtMs / 2200f)
                    while (b > 1f || b < 0f) {
                        if (b > 1f) { b = 2f - b; clock.breathDir = -1f }
                        if (b < 0f) { b = -b; clock.breathDir = 1f }
                    }
                    clock.breath.floatValue = b
                }
                val advanceOrbit = if (hasCustomPalette) isPlaying else animRunning
                if (advanceOrbit) {
                    clock.orbitDeg.floatValue = (clock.orbitDeg.floatValue + dtMs * 360f / 11000f) % 360f
                }
                if (morphRunning) {
                    var m = clock.morph.floatValue + clock.morphDir * (dtMs / 5500f)
                    while (m > 1f || m < 0f) {
                        if (m > 1f) { m = 2f - m; clock.morphDir = -1f }
                        if (m < 0f) { m = -m; clock.morphDir = 1f }
                    }
                    clock.morph.floatValue = m
                }
            }
        }
    }
    return clock
}

private const val GLOW_BMP_PX = 160
private const val GLOW_CANVAS_RATIO = 2.8f

private class GlowDrawCache {
    private val outerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.style = android.graphics.Paint.Style.FILL
    }
    private val innerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.style = android.graphics.Paint.Style.FILL
    }
    private val vignettePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        this.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    var lastLight = 0
    var lastMain = 0
    var lastDeep = 0
    var glowBitmap: ImageBitmap? = null

    fun ensureBitmap(argbLight: Int, argbMain: Int, argbDeep: Int): ImageBitmap {
        glowBitmap?.let { cached ->
            if (lastLight == argbLight && lastMain == argbMain && lastDeep == argbDeep) {
                return cached
            }
        }
        val sizePx = GLOW_BMP_PX
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val btnSpan = sizePx / GLOW_CANVAS_RATIO
        val half = btnSpan * 0.65f
        val shader = LinearGradient(
            cx - half, cy, cx + half, cy,
            intArrayOf(argbLight, argbMain, argbDeep),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP
        )
        outerPaint.shader = shader
        innerPaint.shader = shader
        outerPaint.maskFilter = BlurMaskFilter(btnSpan * 0.24f, BlurMaskFilter.Blur.NORMAL)
        innerPaint.maskFilter = BlurMaskFilter(btnSpan * 0.105f, BlurMaskFilter.Blur.NORMAL)
        outerPaint.alpha = 158
        c.drawCircle(cx, cy, btnSpan * 1.20f / 2f, outerPaint)
        innerPaint.alpha = 216
        c.drawCircle(cx, cy, btnSpan * 1.05f / 2f, innerPaint)
        // 外边缘径向平滑归零，确保光晕纹理四边像素严格透明，绝不出现方形边界线
        vignettePaint.shader = android.graphics.RadialGradient(
            cx,
            cy,
            sizePx * 0.49f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0x00FFFFFF),
            floatArrayOf(0f, 0.68f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), vignettePaint)

        val img = bmp.asImageBitmap()
        lastLight = argbLight
        lastMain = argbMain
        lastDeep = argbDeep
        glowBitmap = img
        return img
    }
}

/**
 * 计算有机水滴在 [progress] ∈ [0,1] 与形变幅度 [amplitude] ∈ [0,1] 下的 8 个归一化圆角半径：
 * `[tlH, trH, brH, blH, tlV, trV, brV, blV]`。
 * `amplitude = 0` 时严格返回全 0.5（正圆），`amplitude = 1` 时为完整水滴曲线。
 */
internal fun computeBlobCornerRadii(progress: Float, amplitude: Float = 1f): FloatArray {
    val amp = amplitude.coerceIn(0f, 1f)
    if (amp <= 0f) return floatArrayOf(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f)
    val keys = BLOB_MORPH_KEYS
    val seg = (progress.coerceIn(0f, 1f)) * 3f
    val i = minOf(2, seg.toInt())
    val t = seg - i
    val a = keys[i]
    val b = keys[i + 1]
    var tlH = (50f + ((a[0] + (b[0] - a[0]) * t) - 50f) * amp) / 100f
    var trH = (50f + ((a[1] + (b[1] - a[1]) * t) - 50f) * amp) / 100f
    var brH = (50f + ((a[2] + (b[2] - a[2]) * t) - 50f) * amp) / 100f
    var blH = (50f + ((a[3] + (b[3] - a[3]) * t) - 50f) * amp) / 100f
    var tlV = (50f + ((a[4] + (b[4] - a[4]) * t) - 50f) * amp) / 100f
    var trV = (50f + ((a[5] + (b[5] - a[5]) * t) - 50f) * amp) / 100f
    var brV = (50f + ((a[6] + (b[6] - a[6]) * t) - 50f) * amp) / 100f
    var blV = (50f + ((a[7] + (b[7] - a[7]) * t) - 50f) * amp) / 100f

    // CSS 归一化：每条边上相邻两个半径之和超过边长时等比缩小
    val fTop = minOf(1f, 1f / (tlH + trH).coerceAtLeast(1e-4f))
    val fBottom = minOf(1f, 1f / (brH + blH).coerceAtLeast(1e-4f))
    val fLeft = minOf(1f, 1f / (tlV + blV).coerceAtLeast(1e-4f))
    val fRight = minOf(1f, 1f / (trV + brV).coerceAtLeast(1e-4f))
    tlH *= fTop; trH *= fTop; brH *= fBottom; blH *= fBottom
    tlV *= fLeft; blV *= fLeft; trV *= fRight; brV *= fRight
    return floatArrayOf(tlH, trH, brH, blH, tlV, trV, brV, blV)
}

private fun organicBlobPath(
    path: Path,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    r: FloatArray
): Path {
    val rect = androidx.compose.ui.geometry.Rect(x, y, x + w, y + h)
    path.rewind()
    path.addRoundRect(
        androidx.compose.ui.geometry.RoundRect(
            rect,
            topLeft = CornerRadius(w * r[0], h * r[4]),
            topRight = CornerRadius(w * r[1], h * r[5]),
            bottomRight = CornerRadius(w * r[2], h * r[6]),
            bottomLeft = CornerRadius(w * r[3], h * r[7])
        )
    )
    return path
}

/**
 * 液态图标的单根圆角短杆（位移动画与色彩读取全部延后到绘制阶段，零重组）
 */
@Composable
private fun FluidBar(
    width: Dp,
    height: Dp,
    stage: Dp,
    tintProvider: () -> Color,
    txFrac: State<Float>,
    tyFrac: State<Float>?,
    rotation: State<Float>?,
    scaleYState: State<Float>,
    alphaState: State<Float>?
) {
    Box(
        Modifier
            .size(width, height)
            .graphicsLayer {
                translationX = (stage * txFrac.value).toPx()
                translationY = if (tyFrac != null) (stage * tyFrac.value).toPx() else 0f
                rotationZ = rotation?.value ?: 0f
                scaleY = scaleYState.value
                alpha = alphaState?.value ?: 1f
            }
            .drawBehind {
                val r = this.size.width / 2f
                drawRoundRect(
                    color = tintProvider(),
                    cornerRadius = CornerRadius(r, r)
                )
            }
    )
}

/* ============================================================
 * 滑块（进度 / 音量）
 * ============================================================ */

/**
 * 自绘滑块。
 *
 * **手势判定**（这一点很重要，改之前是"按下就跳"）：
 * - 按下**不立即跳进度**。底座贴着屏幕底部时，系统的"上滑回桌面"会先给我们一个
 *   DOWN，原来那一瞬间就 seek 了 —— 这就是平板上滑误改进度的根因。
 * - 只有**横向意图明确**（横移超过 touch slop 且大于纵向位移）才进入拖动并跳转。
 * - 纵向意图明确 → 直接放弃这次手势，不消耗事件，交还给系统 / 外层滚动容器。
 * - 整个手势都没有超过 slop → 认定为**精确点击**，按落点跳一次。
 */
/** 播放页进度条末端流光尾迹开关（由 SonanceRoot 下发，经典 / 封面墙 / 宣纸诗画共用） */
val LocalProgressBarGlowEnabled = androidx.compose.runtime.compositionLocalOf { true }

/** 播放页进度条流光风格（音爆马赫锥 / 极光星芒 / 液态能量） */
val LocalProgressGlowStyle = androidx.compose.runtime.compositionLocalOf {
    com.sonance.player.ui.theme.ProgressGlowStyle.PLASMA
}

/** 当前播放状态（供极光星芒呼吸与液态能量流光脉冲按需驱动，暂停时自动 0fps 省电） */
val LocalProgressGlowPlaying = androidx.compose.runtime.compositionLocalOf { false }

@Composable
internal fun rememberProgressGlowPhase(
    enabled: Boolean,
    style: com.sonance.player.ui.theme.ProgressGlowStyle,
    isPlaying: Boolean
): State<Float> {
    val phase = remember { mutableFloatStateOf(0f) }
    val needAnim = enabled && isPlaying && style != com.sonance.player.ui.theme.ProgressGlowStyle.MACH_CONE
    LaunchedEffect(needAnim) {
        if (!needAnim) return@LaunchedEffect
        var prev = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - prev) / 1_000_000_000f).coerceIn(0f, 0.05f)
            prev = now
            phase.floatValue = (phase.floatValue + dt) % 600f
        }
    }
    return phase
}

/**
 * 进度条三套流光特效（完全无 clipRect 硬切、零竖直分隔线）：
 * - [ProgressGlowStyle.MACH_CONE]：音爆马赫锥（严格复刻参考图，尖端在 tipX-3dp 自然收拢为 0，靠高斯柔焦自然过渡）
 * - [ProgressGlowStyle.STARLIGHT]：极光呼吸星芒（紧贴进度条的丝绸微光带 + 末端克制呼吸星芒光核）
 * - [ProgressGlowStyle.PLASMA]：液态能量流体（柔和光晕 + 末端轻飘星尘微光）
 */
/** 提纯光晕色度：低饱和灰/暗色进度条自动注入微弱主题色并提亮饱和度，呈现通透光感而不发灰发雾 */
private fun resolveLuminousGlowColor(baseColor: Color, accentHint: Color?): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(baseColor.toArgb(), hsv)
    val baseLifted = if (hsv[1] < 0.22f && accentHint != null) {
        val accHsv = FloatArray(3)
        android.graphics.Color.colorToHSV(accentHint.toArgb(), accHsv)
        if (accHsv[1] >= 0.25f) lerp(baseColor, accentHint, 0.34f) else baseColor
    } else baseColor
    android.graphics.Color.colorToHSV(baseLifted.toArgb(), hsv)
    hsv[1] = (hsv[1] * 1.35f).coerceIn(0.28f, 0.78f)
    hsv[2] = hsv[2].coerceAtLeast(0.88f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

internal fun DrawScope.drawProgressCometGlow(
    tipX: Float,
    centerY: Float,
    trackHeight: Float,
    baseColor: Color,
    isLightBackdrop: Boolean = false,
    style: com.sonance.player.ui.theme.ProgressGlowStyle = com.sonance.player.ui.theme.ProgressGlowStyle.MACH_CONE,
    phaseSec: Float = 0f,
    isPlaying: Boolean = false,
    accentHint: Color? = null
) {
    if (tipX <= 6f || size.width <= 0f || size.height <= 0f) return
    val glowHue = resolveLuminousGlowColor(baseColor, accentHint)
    val hotWhite = if (isLightBackdrop) lerp(glowHue, Color.White, 0.76f) else Color.White
    val midBright = lerp(glowHue, Color.White, 0.36f)
    val alphaScale = if (isLightBackdrop) 0.80f else 1.0f

    if (style == com.sonance.player.ui.theme.ProgressGlowStyle.STARLIGHT) {
        // === 方案 2：极光呼吸星芒（丝绸微光带 + 精致凹弧四芒星辉，无笨重大白球） ===
        val breath = if (isPlaying) 0.84f + 0.16f * kotlin.math.sin(phaseSec * 2.6f) else 0.92f
        val bandLen = tipX.coerceAtMost(92.dp.toPx())
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            val bandPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.style = android.graphics.Paint.Style.FILL
                maskFilter = BlurMaskFilter(5.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                shader = LinearGradient(
                    tipX - bandLen, centerY, tipX, centerY,
                    intArrayOf(
                        glowHue.copy(alpha = 0f).toArgb(),
                        glowHue.copy(alpha = 0.40f * alphaScale * breath).toArgb(),
                        hotWhite.copy(alpha = 0.72f * alphaScale * breath).toArgb()
                    ),
                    floatArrayOf(0f, 0.62f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            val bandH = 4.6.dp.toPx()
            nc.drawRoundRect(
                tipX - bandLen,
                centerY - bandH * 0.5f,
                tipX,
                centerY + bandH * 0.5f,
                bandH * 0.5f,
                bandH * 0.5f,
                bandPaint
            )

            // 精致四芒菱形星辉（水平长芒 ±16dp、垂直短芒 ±8.5dp，内凹弧边）
            val sx = (tipX - 1.dp.toPx()).coerceAtLeast(0f)
            val rx = 16.dp.toPx() * breath
            val ry = 8.5.dp.toPx() * breath
            val waist = 1.6.dp.toPx() * breath
            val starPath = android.graphics.Path().apply {
                moveTo(sx, centerY - ry)
                quadTo(sx + waist * 0.45f, centerY - waist * 0.45f, sx + rx * 0.65f, centerY)
                quadTo(sx + waist * 0.45f, centerY + waist * 0.45f, sx, centerY + ry)
                quadTo(sx - waist * 0.55f, centerY + waist * 0.45f, sx - rx, centerY)
                quadTo(sx - waist * 0.55f, centerY - waist * 0.45f, sx, centerY - ry)
                close()
            }
            val starHaloPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.style = android.graphics.Paint.Style.FILL
                maskFilter = BlurMaskFilter(3.2.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
                color = glowHue.copy(alpha = 0.75f * alphaScale * breath).toArgb()
            }
            nc.drawPath(starPath, starHaloPaint)
            val starCorePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                this.style = android.graphics.Paint.Style.FILL
                color = hotWhite.copy(alpha = 0.94f * alphaScale).toArgb()
            }
            nc.drawPath(starPath, starCorePaint)
        }
        val coreR = 3.8.dp.toPx() * breath
        val coreCenter = Offset((tipX - 1.dp.toPx()).coerceAtLeast(0f), centerY)
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to hotWhite.copy(alpha = 0.96f * alphaScale),
                0.55f to midBright.copy(alpha = 0.45f * alphaScale),
                1.0f to glowHue.copy(alpha = 0f),
                center = coreCenter,
                radius = coreR * 2f
            ),
            radius = coreR * 2f,
            center = coreCenter
        )
        return
    }

    // === 方案 1（音爆马赫锥精修）与 方案 3（液态能量）共用的紧致流线马赫锥 ===
    val wingLen = (tipX * 0.68f).coerceIn(42.dp.toPx(), 124.dp.toPx()).coerceAtMost(tipX)
    val tipInset = (tipX - 3.dp.toPx()).coerceAtLeast(0f)
    val tailX = (tipInset - wingLen).coerceAtLeast(0f)
    val bellyX = (tipInset - wingLen * 0.36f).coerceAtLeast(0f)

    drawIntoCanvas { canvas ->
        val nc = canvas.nativeCanvas

        // 1. 外层紧致彩色流线光翼（收紧上下发散，提纯色彩饱和度，避免发灰发胖）
        val outerY = 7.4.dp.toPx()
        val outerPath = android.graphics.Path().apply {
            moveTo(tipInset, centerY)
            cubicTo(tipInset - wingLen * 0.14f, centerY - outerY * 0.92f, bellyX, centerY - outerY, tailX, centerY)
            cubicTo(bellyX, centerY + outerY, tipInset - wingLen * 0.14f, centerY + outerY * 0.92f, tipInset, centerY)
            close()
        }
        val outerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.style = android.graphics.Paint.Style.FILL
            maskFilter = BlurMaskFilter(6.5.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            shader = LinearGradient(
                tailX, centerY, tipInset.coerceAtLeast(tailX + 1f), centerY,
                intArrayOf(
                    glowHue.copy(alpha = 0f).toArgb(),
                    glowHue.copy(alpha = 0.50f * alphaScale).toArgb(),
                    midBright.copy(alpha = 0.74f * alphaScale).toArgb(),
                    hotWhite.copy(alpha = 0.48f * alphaScale).toArgb()
                ),
                floatArrayOf(0f, 0.42f, 0.80f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        nc.drawPath(outerPath, outerPaint)

        // 2. 内层高亮度暖白光刃核心
        val innerLen = (wingLen * 0.58f).coerceAtLeast(18.dp.toPx()).coerceAtMost(tipInset.coerceAtLeast(1f))
        val innerTailX = (tipInset - innerLen).coerceAtLeast(0f)
        val innerY = 3.4.dp.toPx()
        val innerPath = android.graphics.Path().apply {
            moveTo(tipInset, centerY)
            cubicTo(tipInset - innerLen * 0.18f, centerY - innerY, tipInset - innerLen * 0.5f, centerY - innerY * 0.85f, innerTailX, centerY)
            cubicTo(tipInset - innerLen * 0.5f, centerY + innerY * 0.85f, tipInset - innerLen * 0.18f, centerY + innerY, tipInset, centerY)
            close()
        }
        val innerPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            this.style = android.graphics.Paint.Style.FILL
            maskFilter = BlurMaskFilter(3.dp.toPx(), BlurMaskFilter.Blur.NORMAL)
            shader = LinearGradient(
                innerTailX, centerY, tipInset.coerceAtLeast(innerTailX + 1f), centerY,
                intArrayOf(
                    midBright.copy(alpha = 0f).toArgb(),
                    midBright.copy(alpha = 0.66f * alphaScale).toArgb(),
                    hotWhite.copy(alpha = 0.94f * alphaScale).toArgb()
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        nc.drawPath(innerPath, innerPaint)
    }

    // === 方案 3（液态能量）专属：8 颗大小错落、带柔光晕的星尘亮光点 ===
    if (style == com.sonance.player.ui.theme.ProgressGlowStyle.PLASMA && tipX > 20.dp.toPx()) {
        val driftT = if (isPlaying) phaseSec else 0.35f
        for (i in 0 until 8) {
            val seed = i * 1.37f + 0.18f
            val speed = 0.52f + (i % 4) * 0.19f
            val life = (driftT * speed + seed) % 1f
            val px = tipX - 4.dp.toPx() - life * (52.dp.toPx() + (i % 3) * 18.dp.toPx())
            if (px < 4f) continue
            val dir = if (i % 2 == 0) 1f else -1f
            val spread = (2.8f + (i % 3) * 2.6f).dp.toPx()
            val py = centerY + dir * spread * (0.35f + life * 0.95f) +
                kotlin.math.sin(driftT * 3.4f + seed * 2f) * 1.6.dp.toPx()
            val env = kotlin.math.sin(life * kotlin.math.PI).toFloat().coerceAtLeast(0f)
            val twinkle = 0.65f + 0.35f * kotlin.math.sin(driftT * 6.5f + seed * 3.1f)
            val a = (env * twinkle * 0.88f * alphaScale).coerceIn(0f, 1f)
            val coreR = (if (i % 3 == 0) 1.8.dp.toPx() else 1.15.dp.toPx()) * (1f - life * 0.35f)
            // 每颗光点外圈带柔和光晕
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to hotWhite.copy(alpha = a * 0.85f),
                    0.45f to glowHue.copy(alpha = a * 0.42f),
                    1.0f to glowHue.copy(alpha = 0f),
                    center = Offset(px, py),
                    radius = coreR * 3.2f
                ),
                radius = coreR * 3.2f,
                center = Offset(px, py)
            )
            drawCircle(color = hotWhite.copy(alpha = a), radius = coreR, center = Offset(px, py))
        }
    }
}

@Composable
fun SonanceSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    trackHeight: Dp = 4.dp,
    thumbSize: Dp = 12.dp,
    activeColor: Color = LocalSkin.current.accent,
    inactiveColor: Color = LocalSkin.current.surface3,
    alwaysShowThumb: Boolean = false,
    enabled: Boolean = true,
    /**
     * 填充色的终点色：传了就用 [activeColor] → 该色的横向渐变
     * （参考样机的进度条 accent-secondary → accent-primary）。
     * 不传则沿用原来的单色填充。
     */
    gradientEnd: Color? = null,
    /** 拇指外圈加一层柔光（参考样机 0 0 0 3px accent-soft），进度条用 */
    thumbHalo: Boolean = false,
    /** 播放页进度条末端彗尾流光特效（颜色取自 activeColor 本身） */
    cometGlow: Boolean = false,
    /** 双向滑杆的中性点；不传时沿用从左端填充的普通进度条。 */
    neutralPoint: Float? = null,
    /**
     * 手势结束（松手 / 精确点击落地）后回调一次。
     *
     * 给"拖动中实时预览、松手才落盘"的场景用 —— 比如均衡器滑杆：
     * 拖动时立刻改音频链路上的增益（听得到），但不必每帧都写 SharedPreferences。
     */
    onValueChangeFinished: (() -> Unit)? = null
) {
    var trackWidth by remember { mutableStateOf(1f) }
    var pressed by remember { mutableStateOf(false) }
    val safe = value.coerceIn(0f, 1f)

    // pointerInput(enabled) 的 key 不含回调，持续读取最新 lambda。
    val latestValueChange by rememberUpdatedState(onValueChange)
    val latestFinished by rememberUpdatedState(onValueChangeFinished)
    val peekState = LocalSheetPeekState.current
    val peekSliderId = remember { "sonance_slider_${java.util.UUID.randomUUID()}" }
    LaunchedEffect(pressed, peekState, peekSliderId) {
        if (peekState == null) return@LaunchedEffect
        if (pressed) peekState.beginDrag(peekSliderId) else peekState.endDrag(peekSliderId)
    }
    DisposableEffect(peekState, peekSliderId) {
        onDispose { peekState?.endDrag(peekSliderId) }
    }
    val isLightSkin = LocalSkin.current.isLight
    val skinAccentHint = LocalSkin.current.accent
    val glowStyle = LocalProgressGlowStyle.current
    val glowPlaying = LocalProgressGlowPlaying.current
    val glowPhase = rememberProgressGlowPhase(
        enabled = cometGlow && neutralPoint == null,
        style = glowStyle,
        isPlaying = glowPlaying
    )

    Box(
        modifier = modifier
            .height(thumbSize.coerceAtLeast(26.dp))
            .onSizeChanged { trackWidth = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown()
                    var dx = 0f
                    var dy = 0f
                    var scrubbing = false
                    var abandoned = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        dx += change.position.x - change.previousPosition.x
                        dy += change.position.y - change.previousPosition.y

                        if (!scrubbing && !abandoned) {
                            val hx = kotlin.math.abs(dx)
                            val hy = kotlin.math.abs(dy)
                            if (hx > slop && hx >= hy) {
                                scrubbing = true
                                pressed = true
                                latestValueChange((change.position.x / size.width).coerceIn(0f, 1f))
                                change.consume()
                            } else if (hy > slop) {
                                abandoned = true
                            }
                        } else if (scrubbing) {
                            latestValueChange((change.position.x / size.width).coerceIn(0f, 1f))
                            change.consume()
                        }
                    }

                    if (scrubbing) {
                        pressed = false
                        latestFinished?.invoke()
                    } else if (!abandoned) {
                        latestValueChange((down.position.x / size.width).coerceIn(0f, 1f))
                        latestFinished?.invoke()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val h = trackHeight.toPx()
            val radius = CornerRadius(h / 2f)
            drawRoundRect(
                color = inactiveColor,
                topLeft = Offset(0f, cy - h / 2f),
                size = Size(size.width, h),
                cornerRadius = radius
            )
            val thumbX = size.width * safe
            val origin = size.width * (neutralPoint?.coerceIn(0f, 1f) ?: 0f)
            val fillStart = minOf(origin, thumbX)
            val fillWidth = kotlin.math.abs(thumbX - origin)
            if (fillWidth > 0.5f) {
                if (cometGlow && neutralPoint == null) {
                    drawProgressCometGlow(
                        tipX = thumbX,
                        centerY = cy,
                        trackHeight = h,
                        baseColor = gradientEnd ?: activeColor,
                        isLightBackdrop = isLightSkin,
                        style = glowStyle,
                        phaseSec = glowPhase.value,
                        isPlaying = glowPlaying,
                        accentHint = skinAccentHint
                    )
                }
                val end = gradientEnd
                if (end != null) {
                    // 横向渐变：起点暗、终点亮，和样机一致
                    drawRoundRect(
                        brush = Brush.linearGradient(
                            colors = listOf(activeColor, end),
                            start = Offset(0f, cy),
                            end = Offset(size.width, cy)
                        ),
                        topLeft = Offset(fillStart, cy - h / 2f),
                        size = Size(fillWidth, h),
                        cornerRadius = radius
                    )
                } else if (cometGlow && neutralPoint == null) {
                    val tipHot = Color.White
                    val tipMid = lerp(activeColor, Color.White, 0.48f)
                    val rampStart = ((fillWidth - 64.dp.toPx()) / fillWidth).coerceIn(0f, 0.88f)
                    val rampMid = (rampStart + (1f - rampStart) * 0.62f).coerceIn(rampStart, 0.96f)
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            0.0f to activeColor,
                            rampStart to activeColor,
                            rampMid to tipMid,
                            1.0f to tipHot,
                            startX = fillStart,
                            endX = (fillStart + fillWidth).coerceAtLeast(fillStart + 1f)
                        ),
                        topLeft = Offset(fillStart, cy - h / 2f),
                        size = Size(fillWidth, h),
                        cornerRadius = radius
                    )
                } else {
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(fillStart, cy - h / 2f),
                        size = Size(fillWidth, h),
                        cornerRadius = radius
                    )
                }
            }
            if (neutralPoint != null) {
                drawLine(
                    color = activeColor.copy(alpha = 0.55f),
                    start = Offset(origin, cy - 4.dp.toPx()),
                    end = Offset(origin, cy + 4.dp.toPx()),
                    strokeWidth = 1.dp.toPx()
                )
            }
            // 开启流光特效后，常态下隐藏圆点，让最前端纯白高亮光尖直接充当播放头；拖动时再浮现小圆点便于精准定位
            if ((alwaysShowThumb && !cometGlow) || pressed) {
                // 样机：按住时拇指放大到 1.3 倍
                val r = thumbSize.toPx() / 2f * (if (pressed) 1.3f else 1f)
                val thumbColor = gradientEnd ?: activeColor
                val cx = thumbX.coerceIn(r, size.width - r)
                if (thumbHalo) {
                    drawCircle(
                        color = thumbColor.copy(alpha = 0.25f),
                        radius = r + 3.dp.toPx(),
                        center = Offset(cx, cy)
                    )
                }
                drawCircle(
                    color = thumbColor,
                    radius = r,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}

/** 音量滑块（带图标） */
@Composable
fun VolumeSlider(
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 16.dp,
    trackHeight: Dp = 3.dp,
    thumbSize: Dp = 11.dp
) {
    val skin = LocalSkin.current
    val icon = when {
        volume <= 0.001f -> com.sonance.player.ui.icon.SonanceIcons.VolumeMute
        volume < 0.5f -> com.sonance.player.ui.icon.SonanceIcons.VolumeLow
        else -> com.sonance.player.ui.icon.SonanceIcons.Volume
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = "音量",
            tint = skin.textMuted,
            modifier = Modifier
                .size(iconSize)
                .clickable {
                    onVolumeChange(if (volume > 0.001f) 0f else 0.7f)
                }
        )
        SonanceSlider(
            value = volume,
            onValueChange = onVolumeChange,
            modifier = Modifier.weight(1f),
            trackHeight = trackHeight,
            thumbSize = thumbSize,
            activeColor = skin.textDim,
            inactiveColor = skin.surface3,
            alwaysShowThumb = true
        )
    }
}

/* ============================================================
 * 文本 / 容器
 * ============================================================ */

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(skin.surface2),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                imageVector = icon,
                contentDescription = null,
                tint = skin.textMuted,
                modifier = Modifier.size(34.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, color = skin.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = skin.textMuted, textAlign = TextAlign.Center)
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            PillButton(label = actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun LoadingState(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        androidx.compose.material3.CircularProgressIndicator(
            color = skin.accent,
            trackColor = skin.surface3,
            strokeWidth = 3.dp,
            modifier = Modifier.size(38.dp)
        )
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = skin.text, textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(5.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * 当前是否处于遥控器 / 键盘方向键导航模式（非触控）。
 * 手机触控时为 false（零视觉变化、零性能开销）；
 * 电视遥控器按下方向键后进入 Keyboard 模式，自动开启醒目焦点框与防吞键优化。
 */
@Composable
fun isDpadNavigationMode(): Boolean =
    LocalInputModeManager.current.inputMode == InputMode.Keyboard

/**
 * 宽屏 / TV 歌单网格自适应列数：
 * 手机竖屏（< 520dp）保持原 2 列不变；平板 / 电视宽屏自动展开为 3~4 列，
 * 让同屏可见 2~3 行卡片，避免遥控器上下键在单张巨型卡片间丢焦点。
 */
fun tvAdaptiveGridColumns(maxWidth: Dp): Int = when {
    maxWidth < 520.dp -> 2
    maxWidth < 760.dp -> 3
    else -> 4
}

/**
 * TV 遥控器 / 物理键盘焦点高亮修饰符。
 * 必须挂在 clickable / combinedClickable 之前（外层），不会新增多余焦点节点。
 * 触控模式下完全透传，零绘制开销。
 */
fun Modifier.tvFocusHighlight(
    shape: Shape = RoundedCornerShape(10.dp),
    borderWidth: Dp = 2.5.dp,
    focusedScale: Float = 1.025f,
    includeChildren: Boolean = false
): Modifier = composed {
    val skin = LocalSkin.current
    val inputMode = LocalInputModeManager.current
    var focused by remember { mutableStateOf(false) }
    val showHighlight = focused && inputMode.inputMode == InputMode.Keyboard
    this
        .onFocusChanged { state ->
            focused = if (includeChildren) state.hasFocus else state.isFocused
        }
        .then(
            if (showHighlight) {
                Modifier
                    .graphicsLayer {
                        if (focusedScale != 1f) {
                            scaleX = focusedScale
                            scaleY = focusedScale
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val outline = shape.createOutline(size, layoutDirection, this)
                        val strokePx = borderWidth.toPx()
                        drawOutline(
                            outline = outline,
                            color = skin.accent.copy(alpha = 0.14f)
                        )
                        drawOutline(
                            outline = outline,
                            color = Color.White.copy(alpha = 0.90f),
                            style = Stroke(width = strokePx)
                        )
                        drawOutline(
                            outline = outline,
                            color = skin.accent,
                            style = Stroke(width = (strokePx * 0.65f).coerceAtLeast(1.5f))
                        )
                    }
            } else {
                Modifier
            }
        )
}

@Composable
fun PillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val skin = LocalSkin.current
    val motion = LocalMotionConfig.current
    val shape = RoundedCornerShape(if (compact) 8.dp else 10.dp)
    Box(
        modifier = modifier
            .tvFocusHighlight(shape = shape, borderWidth = 2.dp, focusedScale = 1.04f)
            .pressSpring(enabled = enabled && motion.touchSpringFeedback, pressedScale = 0.96f)
            .clip(shape)
            .background(if (filled) skin.accent else skin.surface2)
            .alpha(if (enabled) 1f else 0.42f)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(
                horizontal = if (compact) 12.dp else 20.dp,
                vertical = if (compact) 6.dp else 11.dp
            )
    ) {
        Text(
            text = label,
            style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
            color = if (filled) skin.onAccent else skin.text,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/**
 * 与主页「随便听听」同款的轻玻璃操作胶囊，供专辑、文件夹等次级页操作按钮统一风格。
 */
@Composable
fun GlassActionChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Boolean = false,
    enabled: Boolean = true
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(16.dp)
    val bg = when {
        accent -> skin.accent.copy(alpha = if (skin.isLight) 0.12f else 0.17f)
        skin.immersive && skin.isLight -> Color.White.copy(alpha = 0.66f)
        skin.immersive -> Color.White.copy(alpha = 0.09f)
        else -> skin.surface2
    }
    val stroke = when {
        accent -> skin.accent.copy(alpha = 0.38f)
        skin.immersive && skin.isLight -> Color.Black.copy(alpha = 0.10f)
        skin.immersive -> Color.White.copy(alpha = 0.12f)
        else -> skin.border.copy(alpha = 0.35f)
    }
    val fg = if (accent) skin.accent else skin.textDim
    Row(
        modifier = modifier
            .tvFocusHighlight(shape = shape, borderWidth = 2.dp, focusedScale = 1.04f)
            .alpha(if (enabled) 1f else 0.42f)
            .clip(shape)
            .background(bg)
            .border(0.8.dp, stroke, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable
fun TagChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val chipShape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .tvFocusHighlight(shape = chipShape, borderWidth = 2.dp, focusedScale = 1.04f)
            .clip(chipShape)
            .background(if (selected) skin.accentGlow else skin.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) skin.accent else skin.textDim
        )
    }
}

@Composable
fun CountLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = LocalSkin.current.textMuted,
        modifier = modifier
    )
}

/** 应用内轻提示 */
@Composable
fun ToastHost(message: String?, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(skin.surface3)
                .padding(horizontal = 20.dp, vertical = 11.dp)
        ) {
            Text(
                text = message.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = skin.text
            )
        }
    }
}

/** 正在播放的三段律动条 */
@Composable
fun EqualizerBars(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    barWidth: Dp = 2.5.dp,
    height: Dp = 12.dp
) {
    val boxModifier = modifier.size(barWidth * 5, height)

    // 暂停时不起动画：无限动画会让界面永远进不了空闲帧，白白耗电
    if (!active) {
        Canvas(boxModifier) { drawEqBars(barWidth, color, 0.3f, 0.3f, 0.3f) }
        return
    }

    val phaseState = rememberThrottledPhase(
        active = true,
        periodMs = 1100,
        reverse = false,
        stepMs = 50L
    )

    Canvas(boxModifier.graphicsLayer()) {
        val p = phaseState.value * (2f * Math.PI.toFloat())
        drawEqBars(
            barWidth = barWidth,
            color = color,
            f0 = (kotlin.math.sin(p.toDouble()) * 0.5 + 0.5).toFloat(),
            f1 = (kotlin.math.sin((p + 1.1f).toDouble()) * 0.5 + 0.5).toFloat(),
            f2 = (kotlin.math.sin((p + 2.2f).toDouble()) * 0.5 + 0.5).toFloat()
        )
    }
}

/** 画三段律动条；f0..f2 是 0..1 的强度 */
private fun DrawScope.drawEqBars(barWidth: Dp, color: Color, f0: Float, f1: Float, f2: Float) {
    val slot = size.width / 3f
    val w = barWidth.toPx()
    val factors = floatArrayOf(f0, f1, f2)
    for (i in 0 until 3) {
        val h = size.height * (0.28f + 0.72f * factors[i])
        val cx = slot * i + slot / 2f
        drawRoundRect(
            color = color,
            topLeft = Offset(cx - w / 2f, size.height - h),
            size = Size(w, h),
            cornerRadius = CornerRadius(w / 2f)
        )
    }
}
