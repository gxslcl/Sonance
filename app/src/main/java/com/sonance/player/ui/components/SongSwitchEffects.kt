package com.sonance.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.sonance.player.data.Prefs
import com.sonance.player.ui.theme.LocalSkin
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

enum class ListSwitchRippleStyle(val id: String, val label: String, val hint: String) {
    CLEAN_RING(
        id = "clean_ring",
        label = "纯净光圈",
        hint = "只保留单独一圈干净明亮的白色光圈向外扩散并渐淡，不叠加多条"
    ),
    SOFT_HALO(
        id = "soft_halo",
        label = "柔和光晕",
        hint = "更宽的柔羽化白光带向整页荡开，连切时支持柔和叠加"
    );

    companion object {
        fun fromId(id: String?): ListSwitchRippleStyle =
            entries.firstOrNull { it.id == id } ?: CLEAN_RING
    }
}

@Immutable
data class SongSwitchEffectConfig(
    val enabled: Boolean = true,
    val flipDurationMs: Int = Prefs.DEFAULT_LIST_SWITCH_FLIP_MS,
    val rippleDurationMs: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_MS,
    val rippleWidthDp: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_WIDTH_DP,
    val rippleAlphaPct: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_ALPHA_PCT,
    val rippleStyle: ListSwitchRippleStyle = ListSwitchRippleStyle.fromId(Prefs.DEFAULT_LIST_SWITCH_RIPPLE_STYLE),
    val rippleFadePct: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_FADE_PCT
)

/** 当前列表切歌动效配置（开关与调参） */
val LocalSongSwitchEffectConfig = staticCompositionLocalOf { SongSwitchEffectConfig() }

/** 全页切歌白光晕涟漪触发器，由 [SongSwitchRippleHost] 提供。 */
val LocalSongSwitchRipple = staticCompositionLocalOf<((Offset) -> Unit)?> { null }

private class SwitchRippleWave(
    val centerInRoot: Offset,
    val durationNanos: Long,
    val bandDp: Float,
    val alphaScale: Float,
    val style: ListSwitchRippleStyle,
    val fadePct: Int,
    var startNanos: Long = 0L
)

@Stable
private class SongSwitchRippleController {
    val waves = ArrayList<SwitchRippleWave>(3)
    var activeSeq by mutableIntStateOf(0)
    var loopRunning: Boolean = false
    var hostOriginX: Float = 0f
    var hostOriginY: Float = 0f

    fun trigger(centerInRoot: Offset, config: SongSwitchEffectConfig) {
        if (!config.enabled) return
        // 纯净光圈模式：始终只留单独一圈，替换旧光圈，不出现多条大小不一的圈
        if (config.rippleStyle == ListSwitchRippleStyle.CLEAN_RING) {
            waves.clear()
        } else if (waves.size >= 2) {
            waves.removeAt(0)
        }
        waves.add(
            SwitchRippleWave(
                centerInRoot = centerInRoot,
                durationNanos = config.rippleDurationMs.coerceIn(450, 1800) * 1_000_000L,
                bandDp = config.rippleWidthDp.coerceIn(24, 160).toFloat(),
                alphaScale = config.rippleAlphaPct.coerceIn(15, 100) / 100f,
                style = config.rippleStyle,
                fadePct = config.rippleFadePct.coerceIn(20, 100)
            )
        )
        if (!loopRunning) {
            loopRunning = true
            activeSeq++
        }
    }
}

private const val RIPPLE_START_RADIUS_DP = 22f

/**
 * 零重组、零挂载延迟的全页白光圈/光晕宿主：
 * - 使用单 Pass `Brush.radialGradient` + `Stroke(width = ...)`：
 *   GPU 仅光栅化圆环本身（极低填充率），同时径向渐变连续羽化、彻底杜绝多层同心圆台阶感。
 */
@Composable
fun SongSwitchRippleHost(
    config: SongSwitchEffectConfig,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val skin = LocalSkin.current
    val controller = remember { SongSwitchRippleController() }
    val latestConfig = rememberUpdatedState(config)
    val triggerRipple = remember(controller) {
        { centerInRoot: Offset ->
            controller.trigger(centerInRoot, latestConfig.value)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                controller.hostOriginX = pos.x
                controller.hostOriginY = pos.y
            }
    ) {
        CompositionLocalProvider(
            LocalSongSwitchEffectConfig provides config,
            LocalSongSwitchRipple provides triggerRipple
        ) {
            content()
        }

        SwitchRippleOverlay(
            controller = controller,
            isLight = skin.isLight
        )
    }
}

@Composable
private fun SwitchRippleOverlay(
    controller: SongSwitchRippleController,
    isLight: Boolean
) {
    val frameClock = remember { mutableLongStateOf(0L) }
    val seq = controller.activeSeq

    LaunchedEffect(seq) {
        if (seq <= 0 || controller.waves.isEmpty()) {
            controller.loopRunning = false
            return@LaunchedEffect
        }
        try {
            while (controller.waves.isNotEmpty()) {
                withFrameNanos { nanos ->
                    val list = controller.waves
                    var i = list.size - 1
                    while (i >= 0) {
                        val w = list[i]
                        if (w.startNanos == 0L) {
                            w.startNanos = nanos
                        } else if (nanos - w.startNanos >= w.durationNanos) {
                            list.removeAt(i)
                        }
                        i--
                    }
                    frameClock.longValue = nanos
                }
            }
            frameClock.longValue = frameClock.longValue + 1L
        } finally {
            controller.loopRunning = false
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer()
    ) {
        val now = frameClock.longValue
        val list = controller.waves
        if (list.isEmpty() || now == 0L) return@Canvas

        val w = size.width
        val h = size.height
        val startRadiusPx = RIPPLE_START_RADIUS_DP.dp.toPx()
        val ox = controller.hostOriginX
        val oy = controller.hostOriginY

        for (idx in 0 until list.size) {
            val wave = list[idx]
            val start = wave.startNanos
            if (start == 0L) continue
            val p = ((now - start).toFloat() / wave.durationNanos.toFloat()).coerceIn(0f, 1f)
            if (p >= 1f) continue

            val cx = wave.centerInRoot.x - ox
            val cy = wave.centerInRoot.y - oy
            val center = Offset(cx, cy)
            val bandPx = wave.bandDp.dp.toPx()
            val strokeW = when (wave.style) {
                ListSwitchRippleStyle.CLEAN_RING -> (bandPx * 0.55f).coerceIn(14.dp.toPx(), 110.dp.toPx())
                ListSwitchRippleStyle.SOFT_HALO -> (bandPx * 1.15f).coerceAtLeast(24.dp.toPx())
            }
            val maxR = max(
                max(hypot(cx, cy), hypot(w - cx, cy)),
                max(hypot(cx, h - cy), hypot(w - cx, h - cy))
            ) + strokeW * 0.6f

            // 柔起 → 匀漾 → 轻散
            val sCurve = (0.5 - 0.5 * cos(PI * p)).toFloat()
            val sinEase = sin(PI * 0.5 * p).toFloat()
            val ease = 0.35f * sCurve + 0.65f * sinEase
            val radius = startRadiusPx + (maxR - startRadiusPx) * ease

            // 可调扩散衰减强度：20% 缓淡（全程较亮到边渐隐）→ 100% 速淡（扩开后迅速柔和化去）
            val fadeExp = 0.55f + (wave.fadePct / 100f) * 2.65f
            val lifeT = (p / 0.95f).coerceIn(0f, 1f)
            val cosFade = cos(PI * 0.5 * lifeT).toFloat().coerceAtLeast(0f)
            val fade = cosFade.pow(fadeExp)
            val basePeak = when (wave.style) {
                ListSwitchRippleStyle.CLEAN_RING -> if (isLight) wave.alphaScale * 0.95f else wave.alphaScale * 0.78f
                ListSwitchRippleStyle.SOFT_HALO -> if (isLight) wave.alphaScale * 0.82f else wave.alphaScale * 0.58f
            }
            val peak = (basePeak * fade).coerceIn(0f, 1f)
            if (peak <= 0.003f) continue

            val innerR = (radius - strokeW * 0.5f).coerceAtLeast(0f)
            val outerR = (radius + strokeW * 0.5f).coerceAtLeast(1f)
            val tInner = (innerR / outerR).coerceIn(0f, 0.96f)
            val span = 1f - tInner

            val brush = when (wave.style) {
                ListSwitchRippleStyle.CLEAN_RING -> Brush.radialGradient(
                    tInner to Color.Transparent,
                    (tInner + span * 0.26f) to Color.White.copy(alpha = peak * 0.32f),
                    (tInner + span * 0.50f) to Color.White.copy(alpha = peak),
                    (tInner + span * 0.74f) to Color.White.copy(alpha = peak * 0.32f),
                    1.0f to Color.Transparent,
                    center = center,
                    radius = outerR
                )
                ListSwitchRippleStyle.SOFT_HALO -> if (isLight) {
                    Brush.radialGradient(
                        tInner to Color.Transparent,
                        (tInner + span * 0.25f) to Color.White.copy(alpha = peak * 0.28f),
                        (tInner + span * 0.52f) to Color.White.copy(alpha = peak * 0.88f),
                        (tInner + span * 0.78f) to Color.White.copy(alpha = peak * 0.26f),
                        (tInner + span * 0.92f) to Color(0xFF26211A).copy(alpha = 0.030f * fade),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = outerR
                    )
                } else {
                    Brush.radialGradient(
                        tInner to Color.Transparent,
                        (tInner + span * 0.25f) to Color.White.copy(alpha = peak * 0.28f),
                        (tInner + span * 0.52f) to Color.White.copy(alpha = peak * 0.88f),
                        (tInner + span * 0.78f) to Color.White.copy(alpha = peak * 0.26f),
                        1.0f to Color.Transparent,
                        center = center,
                        radius = outerR
                    )
                }
            }

            // 单 Pass Stroke + radialGradient：无多层台阶、仅光栅化光环区域、顺滑通透
            drawCircle(
                brush = brush,
                radius = radius,
                center = center,
                style = Stroke(width = strokeW)
            )
        }
    }
}
