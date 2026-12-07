package com.sonance.player.ui.components

import android.graphics.RenderEffect
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.sonance.player.data.LyricAdaptMode
import com.sonance.player.data.LyricLine
import com.sonance.player.data.LyricStyle
import com.sonance.player.data.Song
import com.sonance.player.data.indexAt
import com.sonance.player.ui.theme.Skin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 现代全屏歌词主题舞台：
 * - [LyricStyle.VINYL]：优化版黑胶环形声轨（真实旋转封面中标 + 柔和弧轨防单字换行）
 * - [LyricStyle.POSTER_WAVE]：方案二 · 动态海报声纹（左上封面海报 + 右侧雕塑声纹带 + 2x 级海报字重反差）
 * - [LyricStyle.CRYSTAL_VINYL]：方案二 · 透明彩胶唱机（右上半透明磨砂彩胶 + 线性唱臂 + 左下非对称大字排版）
 * - [LyricStyle.MIRROR_LAKE]：方案二 · 镜湖水波空间（teamLab 镜湖地平线 + 实时水波光影涟漪 + 3D 悬浮歌词）
 */
@Composable
internal fun FullscreenThemedLyrics(
    style: LyricStyle,
    lines: List<LyricLine>,
    song: Song,
    art: ImageBitmap?,
    positionMs: Long,
    durationMs: Long,
    timelineOffsetMs: Long,
    isPlaying: Boolean,
    fontSizeSp: Int,
    onSeek: (Long) -> Unit,
    bgProfile: BgProfile?,
    adaptMode: LyricAdaptMode,
    skin: Skin,
    scrollHaptic: Boolean = true,
    hasBackdrop: Boolean = true,
    hasCustomColor: Boolean = false
) {
    if (lines.isEmpty()) return
    key(lines, style) {
        val smoothPos = rememberSmoothPosition(positionMs, isPlaying, alignmentKey = timelineOffsetMs)
        val current by remember(smoothPos) { derivedStateOf { lines.indexAt(smoothPos.longValue) } }

        val stage = remember { mutableFloatStateOf(current.coerceAtLeast(0).toFloat()) }
        val maxStage = remember(lines) { lines.lastIndex.toFloat() }
        val lastTouch = remember { longArrayOf(0L) }
        var dragging by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val latestScrollHaptic by rememberUpdatedState(scrollHaptic)
        val settleJob = remember { arrayOfNulls<Job>(1) }
        val returnJob = remember { arrayOfNulls<Job>(1) }

        suspend fun animateStage(target: Float, spec: AnimationSpec<Float>) {
            val anim = Animatable(stage.floatValue)
            anim.animateTo(target.coerceIn(0f, maxStage), spec) { stage.floatValue = value }
        }

        fun scheduleReturn() {
            returnJob[0]?.cancel()
            returnJob[0] = scope.launch {
                delay(SCROLL_HOLD_MS)
                if (dragging) return@launch
                val target = current.coerceAtLeast(0).toFloat()
                if (abs(target - stage.floatValue) < 0.001f) return@launch
                settleJob[0]?.cancel()
                animateStage(target, tween(320, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
            }
        }

        var pendingSeek by remember { mutableStateOf<Pair<Int, Long>?>(null) }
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
                animateStage(target, tween(220, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)))
            }
        }

        LaunchedEffect(effectiveCurrent, dragging) {
            if (dragging) return@LaunchedEffect
            if (android.os.SystemClock.uptimeMillis() - lastTouch[0] < SCROLL_HOLD_MS) return@LaunchedEffect
            val target = effectiveCurrent.coerceAtLeast(0).toFloat()
            if (abs(target - stage.floatValue) < 0.001f) return@LaunchedEffect
            if (abs(target - stage.floatValue) > 3f) {
                stage.floatValue = target
            } else {
                animateStage(target, spring(dampingRatio = 0.86f, stiffness = 145f))
            }
        }

        val motion = rememberStageMotion(isPlaying)
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val needsOffscreenFade = hasBackdrop
        val isDarkCanvas = if (bgProfile != null) bgProfile.lighten else !skin.isLight
        val primaryInk = when {
            hasCustomColor -> skin.text
            isDarkCanvas -> Color.White
            else -> skin.text
        }
        val mutedInk = when {
            hasCustomColor -> skin.textMuted
            isDarkCanvas -> Color.White.copy(alpha = 0.42f)
            else -> skin.textMuted
        }

        BoxWithConstraints(
            Modifier.fillMaxSize().clipToBounds()
                .then(
                    if (needsOffscreenFade) {
                        Modifier
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent, 0.08f to Color.Black,
                                        0.91f to Color.Black, 1f to Color.Transparent
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    } else {
                        Modifier.drawWithContent {
                            drawContent()
                            val bandH = size.height * 0.09f
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(skin.bg, Color.Transparent),
                                    startY = 0f,
                                    endY = bandH
                                ),
                                size = Size(size.width, bandH)
                            )
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, skin.bg),
                                    startY = size.height - bandH,
                                    endY = size.height
                                ),
                                topLeft = Offset(0f, size.height - bandH),
                                size = Size(size.width, bandH)
                            )
                        }
                    }
                )
        ) {
            val w = with(density) { maxWidth.toPx() }
            val h = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val isLandscape = w > h * 1.15f
            val unit = if (isLandscape) (h / 440f) else (w / 336f)

            val left = when (style) {
                LyricStyle.VINYL -> if (isLandscape) w * 0.30f else w * 0.38f
                LyricStyle.POSTER_WAVE -> with(density) { 24.dp.toPx() }
                LyricStyle.CRYSTAL_VINYL -> with(density) { 26.dp.toPx() }
                LyricStyle.MIRROR_LAKE -> w * 0.06f
                else -> w * 0.06f
            }
            val rightPad = when (style) {
                LyricStyle.VINYL -> with(density) { 18.dp.toPx() }
                LyricStyle.POSTER_WAVE -> with(density) { 54.dp.toPx() }
                LyricStyle.CRYSTAL_VINYL -> with(density) { 26.dp.toPx() }
                LyricStyle.MIRROR_LAKE -> w * 0.06f
                else -> 14f * unit
            }
            val textWidth = (w - left - rightPad).coerceAtLeast(1f)
            val textWidthDp = with(density) { textWidth.toDp() }

            val font = fontSizeSp * when (style) {
                LyricStyle.POSTER_WAVE -> if (isLandscape) 1.48f else 1.46f
                LyricStyle.CRYSTAL_VINYL -> if (isLandscape) 1.32f else 1.30f
                LyricStyle.MIRROR_LAKE -> if (isLandscape) 1.28f else 1.26f
                LyricStyle.VINYL -> if (isLandscape) 1.10f else 1.02f
                else -> 1.1f
            }
            val mainStyle = TextStyle(
                fontSize = font.sp,
                lineHeight = (font * if (style == LyricStyle.POSTER_WAVE) 1.24f else 1.34f).sp,
                fontWeight = FontWeight.ExtraBold
            )
            val translationStyle = TextStyle(
                fontSize = (fontSizeSp * 0.72f).sp,
                lineHeight = (fontSizeSp * 1.02f).sp
            )
            val timeStyle = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            )

            // v1.html 黑胶轨道样式：时间戳上置在歌词上方，不再占用左侧横向宽度
            val lyricTextWidth = textWidth.coerceAtLeast(1f)

            val heights = remember(lines, textWidth, lyricTextWidth, fontSizeSp, density, style, isLandscape) {
                lines.map { line ->
                    val main = measurer.measure(
                        AnnotatedString(line.text), mainStyle,
                        constraints = Constraints(maxWidth = lyricTextWidth.toInt().coerceAtLeast(1))
                    ).size.height
                    val translation = line.translation?.let {
                        measurer.measure(
                            AnnotatedString(it), translationStyle,
                            constraints = Constraints(maxWidth = lyricTextWidth.toInt().coerceAtLeast(1))
                        ).size.height
                    } ?: 0
                    with(density) {
                        main + translation + when (style) {
                            LyricStyle.VINYL -> if (isLandscape) 18.dp.toPx() else 26.dp.toPx()
                            LyricStyle.POSTER_WAVE -> if (isLandscape) 14.dp.toPx() else 22.dp.toPx()
                            LyricStyle.CRYSTAL_VINYL -> if (isLandscape) 14.dp.toPx() else 22.dp.toPx()
                            LyricStyle.MIRROR_LAKE -> if (isLandscape) 18.dp.toPx() else 26.dp.toPx()
                            else -> if (isLandscape) 12.dp.toPx() else 18.dp.toPx()
                        }
                    }
                }
            }
            val centers = remember(heights, unit, style, isLandscape) {
                val minSlot = if (isLandscape) {
                    when (style) {
                        LyricStyle.POSTER_WAVE -> 50f * unit
                        LyricStyle.CRYSTAL_VINYL -> 48f * unit
                        LyricStyle.MIRROR_LAKE -> 52f * unit
                        else -> 42f * unit
                    }
                } else {
                    when (style) {
                        LyricStyle.POSTER_WAVE -> 66f * unit
                        LyricStyle.CRYSTAL_VINYL -> 62f * unit
                        LyricStyle.MIRROR_LAKE -> 68f * unit
                        else -> 54f * unit
                    }
                }
                val gap = if (isLandscape) 10f * unit else 15f * unit
                lyricStageCenters(heights, minSlot, gap)
            }

            val a = stage.floatValue
            val anchorCenter = lyricStageAnchor(centers, a)
            val from = maxOf(0, floor(a).toInt() - 4)
            val to = minOf(lines.lastIndex, ceil(a).toInt() + 4)
            val trackProgress = if (durationMs > 0L) {
                (smoothPos.longValue.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            val vinylCenterYFraction = if (isLandscape) 0.46f else 0.375f

            // 背景主题视觉层（均由 motion 驱动，暂停时自动 0fps）
            when (style) {
                LyricStyle.VINYL -> VinylStageDecoration(skin, art, motion, unit, isDarkCanvas, vinylCenterYFraction)
                LyricStyle.POSTER_WAVE -> PosterSoundwaveDecoration(primaryInk, motion, isLandscape)
                LyricStyle.CRYSTAL_VINYL -> CrystalVinylStageDecoration(
                    art = art,
                    accent = primaryInk,
                    motion = motion,
                    progress = trackProgress,
                    isDarkCanvas = isDarkCanvas,
                    isLandscape = isLandscape
                )
                LyricStyle.MIRROR_LAKE -> MirrorLakeStageDecoration(primaryInk, motion)
                else -> Unit
            }

            // 方案二 A 顶部海报封面卡片（仅竖屏空间充足时展示，横屏用顶栏胶囊代替）
            if (style == LyricStyle.POSTER_WAVE && !isLandscape) {
                PosterWaveHeaderCard(
                    song = song,
                    art = art,
                    primaryInk = primaryInk,
                    isDarkCanvas = isDarkCanvas,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 24.dp, top = 8.dp, end = 64.dp)
                        .zIndex(1f)
                )
            }

            val anchorFractionY = when (style) {
                LyricStyle.POSTER_WAVE -> if (isLandscape) 0.44f else 0.43f
                LyricStyle.CRYSTAL_VINYL -> if (isLandscape) 0.48f else 0.62f
                LyricStyle.MIRROR_LAKE -> if (isLandscape) 0.40f else 0.39f
                LyricStyle.VINYL -> vinylCenterYFraction
                else -> 0.46f
            }

            Box(
                Modifier.fillMaxSize().pointerInput(centers, style) {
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
                            if (abs(velocity) > FLING_MIN_VELOCITY) {
                                val travel = -velocity * FLING_SECONDS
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
                        val pose = lyricStagePose(style, diff, centers[index] - anchorCenter, unit, index)
                        val isCurrent = index == effectiveCurrent
                        val emphasis = if (effectiveCurrent >= 0) pose.emphasis else 0f

                        // 现代高定配色：彻底避免暖红封面上的刺眼青绿撞色，默认使用高对比纯净白/墨色
                        val modernBase = lerp(mutedInk, primaryInk, emphasis)
                        val y = h * anchorFractionY + pose.y
                        val color = if (bgProfile != null && shouldAdapt(isCurrent, adaptMode)) {
                            lyricColor(modernBase, y / h, isCurrent, bgProfile)
                        } else modernBase

                        // 镜湖模式下，沉入地平线以下的未来句自然淡出，保证水面干净
                        val horizonFade = if (style == LyricStyle.MIRROR_LAKE && diff > 1.1f) {
                            (1f - (diff - 1.1f) * 0.9f).coerceIn(0f, 1f)
                        } else 1f
                        val finalAlpha = (pose.opacity * horizonFade).coerceIn(0f, 1f)

                        val blur = round(pose.blur / (unit * 0.5f)) * unit * 0.5f
                        val effect = remember(blur) {
                            if (supportsHardwareRenderBlur() && blur > 0f) {
                                RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.DECAL)
                                    .asComposeRenderEffect()
                            } else null
                        }
                        val centered = style == LyricStyle.MIRROR_LAKE

                        Column(
                            horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .width(textWidthDp)
                                .graphicsLayer {
                                    transformOrigin = TransformOrigin(if (centered) 0.5f else 0f, 0.5f)
                                    translationX = left + pose.x
                                    translationY = y - h / 2f
                                    scaleX = pose.scale
                                    scaleY = pose.scale
                                    rotationZ = pose.rotationZ
                                    rotationX = pose.rotationX
                                    cameraDistance = 760f * unit
                                    alpha = finalAlpha
                                    renderEffect = effect
                                }
                                .zIndex(emphasis + 2f)
                                .then(
                                    if (finalAlpha > 0.05f) {
                                        Modifier.clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            pendingSeek = index to android.os.SystemClock.uptimeMillis()
                                            onSeek(line.timeMs)
                                            settleTo(index.toFloat(), fromClick = true)
                                        }
                                    } else Modifier
                                )
                                .padding(vertical = 3.dp)
                        ) {
                            when (style) {
                                LyricStyle.POSTER_WAVE -> {
                                    if (emphasis > 0.25f) {
                                        Text(
                                            text = stageTime(line.timeMs),
                                            style = timeStyle.copy(letterSpacing = 1.sp),
                                            color = color.copy(alpha = 0.56f * emphasis),
                                            modifier = Modifier
                                                .padding(bottom = 4.dp)
                                                .clearAndSetSemantics { }
                                        )
                                    }
                                    StageWords(line, isCurrent, smoothPos, color, font, emphasis, false)
                                }

                                LyricStyle.CRYSTAL_VINYL -> {
                                    if (emphasis > 0.25f) {
                                        Text(
                                            text = "${stageTime(line.timeMs)} · SIDE A",
                                            style = timeStyle.copy(letterSpacing = 1.sp),
                                            color = color.copy(alpha = 0.56f * emphasis),
                                            modifier = Modifier
                                                .padding(bottom = 4.dp)
                                                .clearAndSetSemantics { }
                                        )
                                    }
                                    StageWords(line, isCurrent, smoothPos, color, font, emphasis, false)
                                }

                                LyricStyle.MIRROR_LAKE -> {
                                    StageWords(line, isCurrent, smoothPos, color, font, emphasis, true)
                                }

                                LyricStyle.VINYL -> {
                                    Text(
                                        text = stageTime(line.timeMs),
                                        style = timeStyle.copy(fontSize = 9.5.sp, letterSpacing = 0.5.sp),
                                        color = color.copy(alpha = 0.42f + 0.36f * emphasis),
                                        modifier = Modifier
                                            .padding(bottom = 2.dp)
                                            .clearAndSetSemantics { }
                                    )
                                    StageWords(line, isCurrent, smoothPos, color, font, emphasis, false)
                                }

                                else -> StageWords(line, isCurrent, smoothPos, color, font, emphasis, centered)
                            }

                            line.translation?.let { tr ->
                                Text(
                                    text = tr,
                                    style = translationStyle,
                                    color = color.copy(alpha = 0.52f + 0.28f * emphasis),
                                    textAlign = if (centered) TextAlign.Center else TextAlign.Start
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 顶部歌曲悬浮胶囊（用于黑胶环形声轨 + 方案二三套新样式，风格与 HTML 原型完全一致）。
 */
@Composable
internal fun LyricTopSongCapsule(
    song: Song,
    art: ImageBitmap?,
    isDarkCanvas: Boolean,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    val pillBg = if (isDarkCanvas) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.64f)
    val pillBorder = if (isDarkCanvas) Color.White.copy(alpha = 0.14f) else skin.border
    val titleCol = if (isDarkCanvas) Color.White.copy(alpha = 0.95f) else skin.text
    val subCol = if (isDarkCanvas) Color.White.copy(alpha = 0.60f) else skin.textMuted

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(pillBg)
            .border(0.8.dp, pillBorder, RoundedCornerShape(999.dp))
            .padding(start = 5.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    Brush.sweepGradient(
                        listOf(
                            skin.accent.copy(alpha = 0.85f),
                            skin.surface3,
                            skin.accent.copy(alpha = 0.55f),
                            skin.accent.copy(alpha = 0.85f)
                        )
                    )
                )
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = song.title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 14.5.sp,
                color = titleCol,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (song.artist.isNotBlank()) {
                Text(
                    text = song.artist,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    color = subCol,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PosterWaveHeaderCard(
    song: Song,
    art: ImageBitmap?,
    primaryInk: Color,
    isDarkCanvas: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(primaryInk.copy(alpha = 0.14f))
                .border(0.75.dp, primaryInk.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = song.title,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = primaryInk.copy(alpha = 0.95f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = buildString {
                    append(song.artist)
                    if (song.album.isNotBlank()) append(" · ${song.album}")
                },
                fontSize = 11.5.sp,
                color = primaryInk.copy(alpha = 0.56f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val ext = song.displayName.substringAfterLast('.', "").lowercase()
            val qualityBadge = when (ext) {
                "flac" -> "FLAC · LOSSLESS"
                "dsf", "dff" -> "DSD · MASTER"
                "wav" -> "WAV · STUDIO"
                "ape", "alac", "m4a" -> "HI-RES · AUDIO"
                else -> "SONANCE · HI-FI"
            }
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (isDarkCanvas) Color.White.copy(alpha = 0.12f) else primaryInk.copy(alpha = 0.10f))
                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
            ) {
                Text(
                    text = qualityBadge,
                    fontSize = 8.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = primaryInk.copy(alpha = 0.84f)
                )
            }
        }
    }
}

@Composable
private fun StageWords(
    line: LyricLine,
    isCurrent: Boolean,
    smoothPos: LongState,
    color: Color,
    font: Float,
    emphasis: Float,
    centered: Boolean,
    modifier: Modifier = Modifier
) {
    Column(modifier) {
        val weight = if (emphasis > 0.5f) FontWeight.ExtraBold else FontWeight.Medium
        if (isCurrent && line.segments != null) {
            KaraokeLineText(
                line, smoothPos, color.copy(alpha = 0.34f), color,
                font.sp, (font * 1.32f).sp, weight,
                if (centered) TextAlign.Center else TextAlign.Start
            )
        } else {
            Text(
                line.text,
                color = color,
                style = TextStyle(
                    fontSize = font.sp,
                    lineHeight = (font * 1.32f).sp,
                    fontWeight = weight,
                    shadow = Shadow(color.copy(alpha = emphasis * 0.38f), Offset.Zero, 16f * emphasis)
                ),
                textAlign = if (centered) TextAlign.Center else TextAlign.Start
            )
        }
    }
}

private fun stageTime(ms: Long): String {
    val sec = ms.coerceAtLeast(0L) / 1000
    return "${(sec / 60).toString().padStart(2, '0')}:${(sec % 60).toString().padStart(2, '0')}"
}

/** Decorative movement pauses without resetting its phase; values are read only by Canvas. */
@Composable
private fun rememberStageMotion(isPlaying: Boolean): FloatState {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            time.floatValue = (time.floatValue + ((now - previous) / 1_000_000_000f).coerceIn(0f, 0.08f)) % 420f
            previous = now
        }
    }
    return time
}

/** 优化版黑胶环形声轨（按 v1.html 液态光感方案重构，圆心与播放页黑胶旋转封面等高） */
@Composable
private fun VinylStageDecoration(
    skin: Skin,
    art: ImageBitmap?,
    motion: FloatState,
    unit: Float,
    isDarkCanvas: Boolean,
    centerYFraction: Float
) {
    val discAccent = if (isDarkCanvas) Color.White else skin.accent
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        val center = Offset(-32f * unit, size.height * centerYFraction)
        val radius = 134f * unit
        val pulse = 0.5f + 0.5f * sin(motion.floatValue * 2.2f)

        // 1. 柔和呼吸声场外光晕（复刻 v1.html Canvas 2）
        val haloR = radius + (52f + pulse * 12f) * unit
        drawCircle(
            Brush.radialGradient(
                0.0f to Color.Transparent,
                0.62f to discAccent.copy(alpha = 0.16f),
                0.82f to discAccent.copy(alpha = 0.05f),
                1.0f to Color.Transparent,
                center = center,
                radius = haloR
            ),
            haloR,
            center
        )

        // 2. 黑胶外轨道极细光环（v1.html vinyl-orbit-ring）
        drawCircle(discAccent.copy(alpha = 0.13f), radius + 9f * unit, center, style = Stroke(1f * unit))

        // 3. 黑胶主体 + 细密沟槽
        drawCircle(Color(0xFF101116), radius, center)
        for (r in 56..130 step 4) {
            drawCircle(Color.White.copy(alpha = 0.055f), r * unit, center, style = Stroke(0.85f * unit))
        }

        // 4. 旋转高光旋光 + 真实旋转封面中标
        rotate(motion.floatValue * (360f / 18f), center) {
            drawCircle(
                Brush.sweepGradient(
                    0.0f to Color.Transparent,
                    0.18f to Color.White.copy(alpha = 0.15f),
                    0.32f to Color.Transparent,
                    0.66f to Color.White.copy(alpha = 0.10f),
                    0.82f to Color.Transparent,
                    1.0f to Color.Transparent,
                    center = center
                ),
                radius,
                center
            )
            val labelR = 49f * unit
            if (art != null) {
                val dstSize = (labelR * 2f).roundToInt().coerceAtLeast(1)
                val ovalPath = Path().apply {
                    addOval(Rect(center - Offset(labelR, labelR), Size(labelR * 2f, labelR * 2f)))
                }
                clipPath(ovalPath) {
                    drawImage(
                        image = art,
                        dstOffset = IntOffset(
                            (center.x - labelR).roundToInt(),
                            (center.y - labelR).roundToInt()
                        ),
                        dstSize = IntSize(dstSize, dstSize)
                    )
                }
            } else {
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFF5CFA0), Color(0xFFB83A3E)), center, labelR),
                    labelR,
                    center
                )
            }
            drawCircle(Color.White.copy(alpha = 0.18f), labelR, center, style = Stroke(2.2f * unit))
            drawCircle(Color(0xFF0D0D11), 8.5f * unit, center)
            drawCircle(Color.White.copy(alpha = 0.24f), 8.5f * unit, center, style = Stroke(1.2f * unit))
        }
        drawCircle(Color.White.copy(alpha = 0.17f), radius, center, style = Stroke(1.1f * unit))

        // 5. 3 点钟光学唱针光束与柔光圆点（v1.html vinyl-stylus-beam + dot）
        val dotCenter = Offset(center.x + radius + 1f * unit, center.y)
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(discAccent.copy(alpha = 0.92f), Color.Transparent),
                startX = dotCenter.x,
                endX = dotCenter.x + 22f * unit
            ),
            start = dotCenter,
            end = dotCenter + Offset(22f * unit, 0f),
            strokeWidth = 2f * unit,
            cap = StrokeCap.Round
        )
        drawCircle(discAccent.copy(alpha = 0.22f), 9f * unit, dotCenter)
        drawCircle(discAccent, 3.8f * unit, dotCenter)
    }
}

/** 方案二 A：右侧建筑感雕塑竖向声纹带 */
@Composable
private fun PosterSoundwaveDecoration(
    accent: Color,
    motion: FloatState,
    isLandscape: Boolean
) {
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        val t = motion.floatValue
        val bars = if (isLandscape) 24 else 38
        val topY = size.height * 0.18f
        val spanH = size.height * 0.64f
        val step = spanH / bars
        val rightEdge = size.width - 14.dp.toPx()
        val barH = 3.dp.toPx()
        val corner = CornerRadius(barH * 0.5f, barH * 0.5f)
        val minLen = 5.dp.toPx()
        val maxExtra = 26.dp.toPx()

        for (i in 0 until bars) {
            val frac = i.toFloat() / (bars - 1).coerceAtLeast(1)
            val env = sin(frac * PI).toFloat().coerceAtLeast(0f)
            val wave = 0.5f + 0.5f * sin(t * 3.1f - i * 0.34f) * cos(t * 1.65f + i * 0.19f)
            val len = minLen + wave * maxExtra * env
            val alpha = (0.16f + wave * 0.48f * env).coerceIn(0.08f, 0.72f)
            drawRoundRect(
                color = accent.copy(alpha = alpha),
                topLeft = Offset(rightEdge - len, topY + i * step),
                size = Size(len, barH),
                cornerRadius = corner
            )
        }
    }
}

/** 方案二 B：右上半透明磨砂水晶彩胶 + 环形进度 + 极简线性唱臂 */
@Composable
private fun CrystalVinylStageDecoration(
    art: ImageBitmap?,
    accent: Color,
    motion: FloatState,
    progress: Float,
    isDarkCanvas: Boolean,
    isLandscape: Boolean
) {
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val discDiam = if (isLandscape) 190.dp else 256.dp
        val discPx = with(density) { discDiam.toPx() }
        val center = Offset(w - discPx * 0.24f, with(density) { (if (isLandscape) 96.dp else 132.dp).toPx() })
        val radius = discPx * 0.5f

        // 1. 透明磨砂彩胶光晕 + 细沟槽 + 环形进度 + 线性唱臂
        Canvas(Modifier.fillMaxSize()) {
            // 柔和磨砂底盘
            drawCircle(
                Brush.radialGradient(
                    colors = if (isDarkCanvas) {
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.White.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.03f),
                            Color.White.copy(alpha = 0.18f)
                        )
                    } else {
                        listOf(
                            Color.White.copy(alpha = 0.68f),
                            Color.White.copy(alpha = 0.36f),
                            accent.copy(alpha = 0.08f),
                            accent.copy(alpha = 0.18f)
                        )
                    },
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
            // 细密唱片沟槽
            var r = radius * 0.44f
            while (r < radius * 0.96f) {
                drawCircle(accent.copy(alpha = 0.09f), r, center, style = Stroke(1.dp.toPx()))
                r += 6.dp.toPx()
            }
            // 旋转高光
            rotate(motion.floatValue * (360f / 22f), center) {
                drawCircle(
                    Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.15f to Color.White.copy(alpha = 0.18f),
                        0.32f to Color.Transparent,
                        0.68f to Color.White.copy(alpha = 0.12f),
                        0.85f to Color.Transparent,
                        1.0f to Color.Transparent,
                        center = center
                    ),
                    radius = radius,
                    center = center
                )
            }
            // 外环描边 + 播放进度光弧
            drawCircle(accent.copy(alpha = 0.22f), radius, center, style = Stroke(1.2.dp.toPx()))
            val ringR = radius + 8.dp.toPx()
            drawCircle(accent.copy(alpha = 0.12f), ringR, center, style = Stroke(1.5.dp.toPx()))
            drawArc(
                color = accent.copy(alpha = 0.85f),
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0.02f, 1f),
                useCenter = false,
                topLeft = Offset(center.x - ringR, center.y - ringR),
                size = Size(ringR * 2f, ringR * 2f),
                style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
            )

            // 极简线性追踪唱臂（Teenage Engineering 风格）
            val armX = size.width - 15.dp.toPx()
            val armTop = center.y - radius * 0.56f
            val armH = radius * 1.05f
            drawLine(
                brush = Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.52f), accent.copy(alpha = 0.10f)),
                    startY = armTop,
                    endY = armTop + armH
                ),
                start = Offset(armX, armTop),
                end = Offset(armX, armTop + armH),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round
            )
            val headY = armTop + armH * (0.20f + 0.58f * progress)
            drawRoundRect(
                color = accent.copy(alpha = 0.94f),
                topLeft = Offset(armX - 5.dp.toPx(), headY - 10.dp.toPx()),
                size = Size(10.dp.toPx(), 20.dp.toPx()),
                cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx())
            )
        }

        // 2. 彩胶中央旋转封面中标
        val coreSize = discDiam * 0.37f
        val corePx = with(density) { coreSize.toPx() }
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        (center.x - corePx * 0.5f).roundToInt(),
                        (center.y - corePx * 0.5f).roundToInt()
                    )
                }
                .size(coreSize)
                .graphicsLayer { rotationZ = motion.floatValue * (360f / 22f) }
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.22f))
                .border(2.5.dp, Color.White.copy(alpha = 0.34f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (art != null) {
                Image(
                    bitmap = art,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Box(
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0E0F14))
                    .border(1.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
            )
        }
    }
}

/** 方案二 C：teamLab 镜湖水波空间地平线与实时水波光影涟漪 */
@Composable
private fun MirrorLakeStageDecoration(
    accent: Color,
    motion: FloatState
) {
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        val t = motion.floatValue
        val hz = size.height * 0.58f
        val cx = size.width * 0.5f

        // 镜湖地平线细光带
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, accent.copy(alpha = 0.38f), Color.Transparent)
            ),
            start = Offset(0f, hz),
            end = Offset(size.width, hz),
            strokeWidth = 1.dp.toPx()
        )

        // 湖面中心柔光倒影晕染
        val glowR = size.width * 0.56f
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    accent.copy(alpha = 0.20f),
                    accent.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                center = Offset(cx, hz + 22.dp.toPx()),
                radius = glowR
            ),
            topLeft = Offset(0f, hz),
            size = Size(size.width, size.height - hz)
        )

        // 22 层透视水波光影涟漪
        val ripples = 22
        val maxDrop = (size.height - hz - 24.dp.toPx()).coerceAtLeast(80f)
        for (r in 0 until ripples) {
            val depth = r.toFloat() / ripples
            val y = hz + 10.dp.toPx() + depth * depth * maxDrop
            val span = size.width * (0.15f + depth * 0.36f) + sin(t * 2.0f + r * 0.72f) * 14.dp.toPx()
            val sway = sin(t * 1.35f + r * 0.9f) * (6.dp.toPx() + depth * 12.dp.toPx())
            val alpha = ((1f - depth) * 0.26f * (0.65f + 0.35f * sin(t * 2.5f - r))).coerceIn(0f, 0.32f)
            drawLine(
                color = accent.copy(alpha = alpha),
                start = Offset(cx - span + sway, y),
                end = Offset(cx + span + sway, y),
                strokeWidth = (1.1f + (1f - depth) * 1.2f).dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/* ============================================================
 * 手动滚动参数
 * ============================================================ */

/** 触摸后多久恢复自动跟随（毫秒）。5 秒内不打扰正在翻看的用户。 */
private const val SCROLL_HOLD_MS = 5_000L

/** 松手惯性：把速度换算成"再多走多少秒的距离" */
private const val FLING_SECONDS = 0.10f

/** 低于这个速度不做惯性，避免轻点一下也滑出去 */
private const val FLING_MIN_VELOCITY = 120f
