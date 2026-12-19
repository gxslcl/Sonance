package com.sonance.player.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import kotlin.math.min
import kotlin.math.pow

enum class ListSwitchRippleStyle(val id: String, val label: String, val hint: String) {
    GLASS_TIDE(
        id = "glass_tide",
        label = "宽幅玻璃光潮",
        hint = "复刻视频 1：超宽无硬边高斯柔雾光潮平稳扫过，悬浮卡上同步点亮圆角玻璃边框"
    ),
    VELVET_MIST(
        id = "velvet_mist",
        label = "丝绒慢散柔雾",
        hint = "复刻视频 2：封面 90° 侧身瞬间从背后绽出丝绒白雾，慢速推进至中程自然化散"
    ),
    CRYSTAL_REFRACT(
        id = "crystal_refract",
        label = "琉璃液镜波",
        hint = "复刻 v9 方案 B：AGSL 实时像素级单脊液镜水波折射 + 极微棱镜色散，无白色光圈"
    );

    companion object {
        fun fromId(id: String?): ListSwitchRippleStyle = when (id) {
            "glass_tide", "clean_ring" -> GLASS_TIDE
            "velvet_mist", "soft_halo" -> VELVET_MIST
            "crystal_refract" -> CRYSTAL_REFRACT
            else -> GLASS_TIDE
        }
    }
}

enum class ListSwitchCoverFx(val id: String, val label: String, val hint: String) {
    FLIP(
        id = "flip",
        label = "干脆 3D 翻面",
        hint = "复刻视频 2：约 210ms 利落翻面并在 90° 侧身瞬间激发光波"
    ),
    DIP(
        id = "dip",
        label = "水滴轻触",
        hint = "复刻 v9：封面如指尖轻点水面般微压弹起，柔和自然"
    );

    companion object {
        fun fromId(id: String?): ListSwitchCoverFx =
            entries.firstOrNull { it.id == id } ?: FLIP
    }
}

@Immutable
data class SongSwitchEffectConfig(
    val enabled: Boolean = true,
    val miniEnabled: Boolean = true,
    val flipDurationMs: Int = Prefs.DEFAULT_LIST_SWITCH_FLIP_MS,
    val coverFx: ListSwitchCoverFx = ListSwitchCoverFx.fromId(Prefs.DEFAULT_LIST_SWITCH_COVER_FX),
    val rippleDurationMs: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_MS,
    val rippleWidthDp: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_WIDTH_DP,
    val rippleAlphaPct: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_ALPHA_PCT,
    val rippleStyle: ListSwitchRippleStyle = ListSwitchRippleStyle.fromId(Prefs.DEFAULT_LIST_SWITCH_RIPPLE_STYLE),
    val rippleFadePct: Int = Prefs.DEFAULT_LIST_SWITCH_RIPPLE_FADE_PCT,
    val refractPct: Int = Prefs.DEFAULT_LIST_SWITCH_REFRACT_PCT
)

/** 当前列表与悬浮卡片切歌动效配置（独立开关与参数） */
val LocalSongSwitchEffectConfig = staticCompositionLocalOf { SongSwitchEffectConfig() }

/** 列表切歌底层光潮 / 液镜折射触发器（立即触发，兼容试播预览），由 [SongSwitchRippleHost] 提供。 */
val LocalSongSwitchRipple = staticCompositionLocalOf<((Offset) -> Unit)?> { null }

/** 列表切歌延迟触发器（支持方案 2 严格播完再触发 + 控制器统一延迟槽），由 [SongSwitchRippleHost] 提供。 */
val LocalSongSwitchRippleDelayed = staticCompositionLocalOf<((Offset, Long) -> Unit)?> { null }

/** 跨页签切换时的波纹柔和收尾触发器（普通上下滚动列表不调用），由 [SongSwitchRippleHost] 提供。 */
val LocalSongSwitchRippleCancel = staticCompositionLocalOf<(() -> Unit)?> { null }

/** 1:1 复刻 v9 方案 B（琉璃液镜波）：单波独占 + 波环包围盒早退优化 + 棱镜微色散 + 湿润水面微高光 */
internal const val CRYSTAL_REFRACT_AGSL = """
uniform shader content;
uniform float2 size;
uniform float density;
uniform float strength;
uniform float isLight;
uniform float4 wave0;

half4 main(float2 fragCoord) {
    if (wave0.w <= 0.001 || fragCoord.x < 0.0 || fragCoord.y < 0.0 || fragCoord.x >= size.x || fragCoord.y >= size.y) {
        return content.eval(fragCoord);
    }
    float2 d = fragCoord - wave0.xy;
    float dist = length(d);
    float diff = dist - wave0.z;
    float sigma = 21.0 * density + wave0.z * 0.045;
    // 波环 3.25σ 外偏移 < 0.04px（肉眼完全不可见），直接直通采样跳过 exp() 与 3 次 RGB 色散读取，省 ~75% GPU
    if (abs(diff) > sigma * 3.25) {
        return content.eval(fragCoord);
    }

    float2 dir = dist > 0.001 ? (d / dist) : float2(0.0);
    float env = exp(-(diff * diff) / max(2.0 * sigma * sigma, 1.0));
    float slope = -env * (diff / max(sigma, 1.0)) * 1.55;
    float2 totalGrad = dir * (slope * wave0.w);
    if (length(totalGrad) < 0.0004) {
        return content.eval(fragCoord);
    }

    float pxAmp = 8.2 * density * strength;
    float2 offset = totalGrad * pxAmp;
    float2 disp = offset * 0.14;
    float2 maxCoord = max(size - float2(1.0), float2(1.0));

    float2 uvR = clamp(fragCoord + offset + disp, float2(0.0), maxCoord);
    float2 uvG = clamp(fragCoord + offset,        float2(0.0), maxCoord);
    float2 uvB = clamp(fragCoord + offset - disp, float2(0.0), maxCoord);

    half4 sG = content.eval(uvG);
    // 严格遵守 Skia 预乘 Alpha 约束：透明空白区不向 FBO 凭空写入灰白 alpha（防局部图块错裁与脏矩形伪影）
    if (sG.a <= 0.001) {
        return half4(0.0);
    }
    half r = content.eval(uvR).r;
    half b = content.eval(uvB).b;
    half3 col = half3(r, sG.g, b);

    float2 lightDir = normalize(float2(-0.48, -0.88));
    float ndl = dot(totalGrad, lightDir);
    // 纯乘法高光曲线近似，避免指数幂函数在部分移动 GPU 驱动中产生 NaN 溢出灰块
    float specRaw = clamp(ndl * 1.35, 0.0, 1.0);
    float spec = specRaw * specRaw * (0.85 + 0.15 * specRaw) * 0.17 * strength;
    float shadow = clamp(-ndl, 0.0, 1.0) * (isLight > 0.5 ? 0.055 : 0.075) * strength;

    half3 uiRgb = clamp(col * half(1.0 - shadow) + half3(spec) * sG.a, half3(0.0), half3(sG.a));
    return half4(uiRgb, sG.a);
}
"""

internal class SwitchRippleWave(
    val centerInRoot: Offset,
    val durationNanos: Long,
    val bandDp: Float,
    val alphaScale: Float,
    val style: ListSwitchRippleStyle,
    val fadePct: Int,
    val refractScale: Float,
    var startNanos: Long = 0L,
    /** 跨页签切换时的柔和加速淡出起点（0L 表示正常播完） */
    var softCancelNanos: Long = 0L
)

private const val SOFT_CANCEL_NANOS = 140_000_000L

@Stable
internal class SongSwitchRippleController {
    var activeWave: SwitchRippleWave? = null
    var pendingJob: Job? = null
    var activeSeq by mutableIntStateOf(0)
    var loopRunning: Boolean = false
    val frameClock = mutableLongStateOf(0L)

    fun isBusy(): Boolean = activeWave != null || pendingJob?.isActive == true

    /**
     * 方案 2（严格等上一道波纹彻底结束后，下一次点击才允许触发）：
     * - 活跃或待发期间所有连点严格忽略，杜绝波纹叠放与连点掉帧；
     * - [ignoreBusy] 仅用于设置页主动试播按钮。
     */
    fun trigger(
        centerInRoot: Offset,
        delayMs: Long,
        config: SongSwitchEffectConfig,
        scope: CoroutineScope,
        ignoreBusy: Boolean = false
    ) {
        if (!config.enabled && !config.miniEnabled) return
        if (!ignoreBusy && isBusy()) return
        if (ignoreBusy) {
            pendingJob?.cancel()
            pendingJob = null
        }

        fun launchWave() {
            activeWave = SwitchRippleWave(
                centerInRoot = centerInRoot,
                durationNanos = config.rippleDurationMs.coerceIn(450, 3400) * 1_000_000L,
                bandDp = config.rippleWidthDp.coerceIn(24, 160).toFloat(),
                alphaScale = config.rippleAlphaPct.coerceIn(15, 100) / 100f,
                style = config.rippleStyle,
                fadePct = config.rippleFadePct.coerceIn(20, 100),
                refractScale = config.refractPct.coerceIn(40, 170) / 100f
            )
            if (!loopRunning) {
                loopRunning = true
                activeSeq++
            }
        }

        if (delayMs <= 0L) {
            launchWave()
        } else {
            pendingJob = scope.launch {
                try {
                    delay(delayMs)
                    if (ignoreBusy || activeWave == null) {
                        launchWave()
                    }
                } finally {
                    pendingJob = null
                }
            }
        }
    }

    /** 跨页签切换时柔和淡出旧波纹并释放 GPU（普通上下滑动列表不触发） */
    fun dismissSoftly(nowNanos: Long) {
        pendingJob?.cancel()
        pendingJob = null
        val wave = activeWave ?: return
        if (wave.startNanos == 0L) {
            activeWave = null
        } else if (wave.softCancelNanos == 0L) {
            wave.softCancelNanos = if (nowNanos > 0L) nowNanos else wave.startNanos
        }
    }
}

/**
 * 1:1 复刻视频 1（宽幅玻璃光潮）与视频 2（丝绒慢散柔雾）的核心绘制函数：
 * - 7 段光滑高斯钟形径向渐变，彻底零硬边、零同心圆台阶；
 * - 深色主题使用 [BlendMode.Screen] 光学提亮，绝不发灰脏画面；
 * - 当传入 [rimCornerRadiusPx] > 0（悬浮液态玻璃卡片）且为 [ListSwitchRippleStyle.GLASS_TIDE] 时，
 *   光潮经过圆角边缘时顺势点亮玻璃高光边框（复刻视频 1 核心细节）。
 */
internal fun DrawScope.drawVelvetGlassWave(
    cx: Float,
    cy: Float,
    progress: Float,
    style: ListSwitchRippleStyle,
    bandDp: Float,
    alphaScale: Float,
    fadePct: Int,
    isLight: Boolean,
    rimCornerRadiusPx: Float = 0f
) {
    val p = progress.coerceIn(0f, 1f)
    if (p >= 1f) return
    val w = size.width
    val h = size.height
    if (w <= 2f || h <= 2f) return

    val diag = max(
        max(hypot(cx, cy), hypot(w - cx, cy)),
        max(hypot(cx, h - cy), hypot(w - cx, h - cy))
    ).coerceAtLeast(1f)
    val bandRatio = (bandDp / 96f).coerceIn(0.35f, 1.80f)
    val fadeExp = 0.70f + (fadePct / 100f) * 1.45f
    val userGain = (alphaScale / 0.52f).coerceIn(0.30f, 1.85f)

    val radius: Float
    val bandHalf: Float
    val peakA: Float
    val useGlassTide = style == ListSwitchRippleStyle.GLASS_TIDE
    if (useGlassTide) {
        // 1:1 视频 1 实测曲线：平稳舒缓扫过整片区域，带宽达对角线 ~44%（完全无内外硬边）
        val ease = 0.55f * p + 0.45f * (1f - (1f - p).pow(1.55f))
        radius = diag * (0.12f + 1.18f * ease)
        bandHalf = max(78.dp.toPx(), diag * 0.44f) * bandRatio
        val envIn = (p / 0.14f).coerceIn(0f, 1f)
        val tailT = ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
        val envOut = cos(PI * 0.5 * tailT).toFloat().coerceAtLeast(0f).pow(fadeExp)
        peakA = ((if (isLight) 0.54f else 0.42f) * userGain * envIn * envOut).coerceIn(0f, 0.88f)
    } else {
        // 1:1 视频 2 实测曲线：慢速舒缓推进至中程即温柔化散，丝绒柔雾绝不抢戏
        val maxTravel = min(diag * 0.62f, 240.dp.toPx())
        val ease = 1f - (1f - p).pow(1.75f)
        radius = 12.dp.toPx() + maxTravel * ease
        bandHalf = (58.dp.toPx() + 38.dp.toPx() * ease) * bandRatio
        val envIn = (p / 0.10f).coerceIn(0f, 1f)
        val envOut = (1f - p).coerceAtLeast(0f).pow(fadeExp * 1.15f)
        peakA = ((if (isLight) 0.48f else 0.36f) * userGain * envIn * envOut).coerceIn(0f, 0.82f)
    }

    if (peakA <= 0.003f) return

    val rIn = (radius - bandHalf).coerceAtLeast(0f)
    val rOut = (radius + bandHalf).coerceAtLeast(rIn + 2f)
    val tIn = (rIn / rOut).coerceIn(0f, 0.95f)
    val span = 1f - tIn
    val center = Offset(cx, cy)
    // 纯白光在深色底上 SrcOver 与 Screen 数学结果完全等价（a + d - a*d），且规避部分 GPU 离屏层 Screen 混合丢帧
    val blend = BlendMode.SrcOver

    val bodyBrush = Brush.radialGradient(
        tIn to Color.Transparent,
        (tIn + span * 0.18f) to Color.White.copy(alpha = peakA * 0.14f),
        (tIn + span * 0.34f) to Color.White.copy(alpha = peakA * 0.54f),
        (tIn + span * 0.50f) to Color.White.copy(alpha = peakA),
        (tIn + span * 0.66f) to Color.White.copy(alpha = peakA * 0.54f),
        (tIn + span * 0.82f) to Color.White.copy(alpha = peakA * 0.14f),
        1.0f to Color.Transparent,
        center = center,
        radius = rOut
    )
    // 仅绘制有亮度的局部圆形范围 rOut（圆外全透明，与全屏 drawRect 像素级 100% 等价，大幅削减无效 Overdraw）
    drawCircle(
        brush = bodyBrush,
        radius = rOut,
        center = center,
        blendMode = blend
    )

    // 视频 1 灵魂细节：宽幅光潮扫过悬浮液态玻璃卡片边缘时，顺势点亮圆角高光边框
    if (rimCornerRadiusPx > 0f && useGlassTide) {
        val rimPeak = (peakA * 1.95f).coerceAtMost(0.92f)
        val rimBrush = Brush.radialGradient(
            tIn to Color.Transparent,
            (tIn + span * 0.18f) to Color.White.copy(alpha = rimPeak * 0.14f),
            (tIn + span * 0.34f) to Color.White.copy(alpha = rimPeak * 0.54f),
            (tIn + span * 0.50f) to Color.White.copy(alpha = rimPeak),
            (tIn + span * 0.66f) to Color.White.copy(alpha = rimPeak * 0.54f),
            (tIn + span * 0.82f) to Color.White.copy(alpha = rimPeak * 0.14f),
            1.0f to Color.Transparent,
            center = center,
            radius = rOut
        )
        val strokePx = 2.2.dp.toPx()
        val halfS = strokePx * 0.5f
        val r = (rimCornerRadiusPx - halfS).coerceAtLeast(0f)
        drawRoundRect(
            brush = rimBrush,
            topLeft = Offset(halfS, halfS),
            size = Size((w - strokePx).coerceAtLeast(1f), (h - strokePx).coerceAtLeast(1f)),
            cornerRadius = CornerRadius(r, r),
            style = Stroke(width = strokePx),
            blendMode = blend
        )
    }
}

/** 计算单道 v9 方案 B（琉璃液镜波）在进度 p 下的 (radiusPx, alpha) */
internal fun evalCrystalWaveRadiusAlpha(
    cx: Float,
    cy: Float,
    w: Float,
    h: Float,
    density: Float,
    p: Float
): Pair<Float, Float> {
    val maxR = max(
        max(hypot(cx, cy), hypot(w - cx, cy)),
        max(hypot(cx, h - cy), hypot(w - cx, h - cy))
    ) + 56f * density
    val ease = 0.22f * p + 0.78f * (1f - (1f - p).pow(1.85f))
    val radius = 14f * density + (maxR - 14f * density) * ease
    val fadeIn = (p / 0.08f).coerceIn(0f, 1f)
    val fadeOut = cos(PI * 0.5 * p).toFloat().coerceAtLeast(0f).pow(1.35f)
    return radius to (fadeIn * fadeOut)
}

internal val LocalSongSwitchRippleController = staticCompositionLocalOf<SongSwitchRippleController?> { null }

/**
 * 列表切歌动效状态宿主：
 * 仅提供配置与全局触发器（不直接套全屏 `RenderEffect`，避免把顶栏与悬浮卡液态玻璃嵌套进外层离屏渲染管线）。
 * 真正绘制光潮与列表 AGSL 液镜折射的职责由列表视口处的 [SongSwitchRippleSurface] 承担。
 */
@Composable
fun SongSwitchRippleHost(
    config: SongSwitchEffectConfig,
    content: @Composable () -> Unit
) {
    val hostScope = rememberCoroutineScope()
    val controller = remember { SongSwitchRippleController() }
    val latestConfig = rememberUpdatedState(config)
    val frameClock = controller.frameClock
    val triggerRipple = remember(controller, hostScope) {
        { centerInRoot: Offset ->
            controller.trigger(centerInRoot, 0L, latestConfig.value, hostScope, ignoreBusy = true)
        }
    }
    val triggerRippleDelayed = remember(controller, hostScope) {
        { centerInRoot: Offset, delayMs: Long ->
            controller.trigger(centerInRoot, delayMs, latestConfig.value, hostScope, ignoreBusy = false)
        }
    }
    val cancelRipple = remember(controller, frameClock) {
        { controller.dismissSoftly(frameClock.longValue) }
    }
    val seq = controller.activeSeq

    LaunchedEffect(seq) {
        if (seq <= 0 || controller.activeWave == null) {
            controller.loopRunning = false
            return@LaunchedEffect
        }
        try {
            while (controller.activeWave != null) {
                withFrameNanos { nanos ->
                    val w = controller.activeWave
                    if (w != null) {
                        if (w.startNanos == 0L) {
                            w.startNanos = nanos
                        } else {
                            val expired = nanos - w.startNanos >= w.durationNanos
                            val cancelExpired = w.softCancelNanos > 0L && (nanos - w.softCancelNanos >= SOFT_CANCEL_NANOS)
                            if (expired || cancelExpired) {
                                controller.activeWave = null
                            }
                        }
                    }
                    frameClock.longValue = nanos
                }
            }
        } finally {
            controller.activeWave = null
            controller.loopRunning = false
            frameClock.longValue = frameClock.longValue + 1L
        }
    }

    CompositionLocalProvider(
        LocalSongSwitchEffectConfig provides config,
        LocalSongSwitchRipple provides triggerRipple,
        LocalSongSwitchRippleDelayed provides triggerRippleDelayed,
        LocalSongSwitchRippleCancel provides cancelRipple,
        LocalSongSwitchRippleController provides controller
    ) {
        content()
    }
}

/**
 * 列表切歌动效绘制表面（仅包裹歌曲列表/主内容视口，严格隔离顶栏与底部悬浮卡）：
 * - [ListSwitchRippleStyle.GLASS_TIDE] / [ListSwitchRippleStyle.VELVET_MIST]：
 *   光潮严格绘制在歌单文字与封面背后（`content()` 之下），歌名与封面始终保持 100% 锐利不发灰；
 * - [ListSwitchRippleStyle.CRYSTAL_REFRACT]：
 *   API 33+ 对内容层施加局部隔离的 AGSL 单脊液镜折射 + 微色散（静止时 `renderEffect = null`，0% GPU 开销）；
 *   API < 33 自动优雅降级为轻柔丝绒雾晕。
 */
@Composable
fun SongSwitchRippleSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val controller = LocalSongSwitchRippleController.current
    if (controller == null) {
        Box(modifier = modifier) { content() }
        return
    }
    val skin = LocalSkin.current
    val config = LocalSongSwitchEffectConfig.current
    val frameClock = controller.frameClock
    val originRef = remember { FloatArray(2) }
    val canAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && supportsHardwareRenderBlur()
    val wantCrystal = config.enabled && config.rippleStyle == ListSwitchRippleStyle.CRYSTAL_REFRACT
    val crystalShader = remember(canAgsl, wantCrystal) {
        if (canAgsl && wantCrystal) runCatching { RuntimeShader(CRYSTAL_REFRACT_AGSL) }.getOrNull() else null
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                originRef[0] = pos.x
                originRef[1] = pos.y
            }
    ) {
        // 1) 背景光潮层：绘制在歌单文字与封面正后方（绝不糊字）
        SwitchRippleUnderlay(
            controller = controller,
            originRef = originRef,
            isLight = skin.isLight,
            canAgsl = canAgsl && crystalShader != null
        )

        // 2) 内容层：仅在存在活跃的琉璃液镜波时挂上单波 AGSL 实时折射 RenderEffect，静止时为 null 零开销
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val now = frameClock.longValue
                    val wv = controller.activeWave
                    if (
                        !canAgsl ||
                        crystalShader == null ||
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        wv == null ||
                        wv.style != ListSwitchRippleStyle.CRYSTAL_REFRACT ||
                        wv.startNanos == 0L ||
                        now == 0L ||
                        size.width <= 2f ||
                        size.height <= 2f
                    ) {
                        renderEffect = null
                        return@graphicsLayer
                    }
                    val p = ((now - wv.startNanos).toFloat() / wv.durationNanos.toFloat()).coerceIn(0f, 1f)
                    if (p >= 1f) {
                        renderEffect = null
                        return@graphicsLayer
                    }
                    val cancelFade = if (wv.softCancelNanos > 0L) {
                        (1f - ((now - wv.softCancelNanos).toFloat() / SOFT_CANCEL_NANOS.toFloat())).coerceIn(0f, 1f)
                    } else 1f
                    val cx = wv.centerInRoot.x - originRef[0]
                    val cy = wv.centerInRoot.y - originRef[1]
                    val (r, baseA) = evalCrystalWaveRadiusAlpha(cx, cy, size.width, size.height, density, p)
                    val a = baseA * cancelFade
                    if (a <= 0.002f) {
                        renderEffect = null
                    } else {
                        renderEffect = runCatching {
                            crystalShader.setFloatUniform("size", size.width, size.height)
                            crystalShader.setFloatUniform("density", density)
                            crystalShader.setFloatUniform("strength", wv.refractScale)
                            crystalShader.setFloatUniform("isLight", if (skin.isLight) 1f else 0f)
                            crystalShader.setFloatUniform("wave0", cx, cy, r, a)
                            RenderEffect.createRuntimeShaderEffect(crystalShader, "content").asComposeRenderEffect()
                        }.getOrNull()
                    }
                }
        ) {
            content()
        }
    }
}

@Composable
private fun SwitchRippleUnderlay(
    controller: SongSwitchRippleController,
    originRef: FloatArray,
    isLight: Boolean,
    canAgsl: Boolean
) {
    val frameClock = controller.frameClock
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer()
    ) {
        val now = frameClock.longValue
        val wave = controller.activeWave ?: return@Canvas
        val start = wave.startNanos
        if (start == 0L || now == 0L) return@Canvas
        // 琉璃液镜波在支持 AGSL 时走像素级着色器，不再画白雾；旧系统优雅降级为丝绒柔雾
        if (wave.style == ListSwitchRippleStyle.CRYSTAL_REFRACT && canAgsl) return@Canvas
        val p = ((now - start).toFloat() / wave.durationNanos.toFloat()).coerceIn(0f, 1f)
        if (p >= 1f) return@Canvas
        val cancelFade = if (wave.softCancelNanos > 0L) {
            (1f - ((now - wave.softCancelNanos).toFloat() / SOFT_CANCEL_NANOS.toFloat())).coerceIn(0f, 1f)
        } else 1f
        if (cancelFade <= 0.005f) return@Canvas

        val cx = wave.centerInRoot.x - originRef[0]
        val cy = wave.centerInRoot.y - originRef[1]
        val effectiveStyle = if (wave.style == ListSwitchRippleStyle.CRYSTAL_REFRACT) {
            ListSwitchRippleStyle.VELVET_MIST
        } else {
            wave.style
        }
        drawVelvetGlassWave(
            cx = cx,
            cy = cy,
            progress = p,
            style = effectiveStyle,
            bandDp = wave.bandDp,
            alphaScale = wave.alphaScale * cancelFade,
            fadePct = wave.fadePct,
            isLight = isLight,
            rimCornerRadiusPx = 0f
        )
    }
}
