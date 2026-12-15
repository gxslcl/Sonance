package com.sonance.player.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.MiniBackdropMaterial

/**
 * 悬浮播放卡片在底部占据的安全高度（dp）。
 * 列表外层容器不再用 padding 截断视口，而是由各滚动列表通过此 Local 叠加进 `contentPadding.bottom`，
 * 使歌曲条目能够真实滑入悬浮卡片正后方，同时滚到底部时最后一首歌依然完整露出。
 */
val LocalBottomOverlayReserve = compositionLocalOf<Dp> { 0.dp }

/** 主界面列表当前是否可见（被全屏播放页/黑胶盖住时为 false，迷你律动柱据此自动停采省电） */
val LocalHomeVisible = compositionLocalOf { true }

/**
 * 悬浮卡片实时透底玻璃的底层画布快照状态（使用 Compose 1.7 原生 GraphicsLayer，零三方库）。
 */
@Stable
class BackdropCaptureState(val layer: GraphicsLayer) {
    var originX: Float = 0f
    var originY: Float = 0f
    var recorded: Boolean = false
    /** 每次底层列表/背景重绘时递增，仅由悬浮卡玻璃 Canvas 在绘制阶段读取，驱动 120fps 实时刷新且零重组 */
    val version = mutableLongStateOf(0L)
}

/** 根部全屏沉浸背景快照（GlassBackdrop / 自定义壁纸），供列表录制层先垫底合成，保证录制画布 100% 不透明 */
val LocalShellBgCapture = staticCompositionLocalOf<BackdropCaptureState?> { null }

/** 完整背景 + 列表快照，供悬浮卡片玻璃层采样模糊与折射 */
val LocalBackdropCapture = staticCompositionLocalOf<BackdropCaptureState?> { null }

@Composable
fun rememberBackdropCaptureState(): BackdropCaptureState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropCaptureState(layer) }
}

/**
 * 挂载到悬浮卡片下方的背景或列表内容容器（必须是卡片的兄弟节点，绝不可包含卡片本身以避免递归自采样）。
 * 当传入 [underlayer]（根部沉浸大背景快照）与 [fallbackBg] 时，先垫底合成完整不透明背景再录列表，
 * 彻底杜绝未模糊的原始列表文字从透明像素处穿透卡片。
 */
fun Modifier.captureBackdropForGlass(
    state: BackdropCaptureState?,
    enabled: Boolean,
    underlayer: BackdropCaptureState? = null,
    fallbackBg: Color = Color.Transparent
): Modifier {
    if (state == null || !enabled) return this
    return this
        .onGloballyPositioned { coords ->
            val pos = coords.positionInRoot()
            state.originX = pos.x
            state.originY = pos.y
        }
        .drawWithContent {
            state.layer.record {
                if (fallbackBg.alpha > 0f) {
                    drawRect(fallbackBg)
                }
                if (underlayer != null && underlayer.recorded) {
                    translate(
                        left = underlayer.originX - state.originX,
                        top = underlayer.originY - state.originY
                    ) {
                        drawLayer(underlayer.layer)
                    }
                }
                this@drawWithContent.drawContent()
            }
            state.recorded = true
            state.version.longValue = state.version.longValue + 1L
            drawLayer(state.layer)
        }
}

private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float cornerRadius;
uniform float bevelPx;
uniform float refractPx;
uniform float dispersion;
uniform float rimGlow;

float sdRoundBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    float2 halfSize = size * 0.5;
    float2 p = fragCoord - halfSize;
    float r = min(cornerRadius, min(halfSize.x, halfSize.y));
    float dist = -sdRoundBox(p, halfSize, r);

    // 边缘弧面透镜折射带：离胶囊边界越近折射弯折越明显，中心保持通透自然
    float edge = clamp(1.0 - dist / max(bevelPx, 1.0), 0.0, 1.0);
    float curve = edge * edge * (2.6 - 1.6 * edge);

    float eps = 1.5;
    float gx = sdRoundBox(p + float2(eps, 0.0), halfSize, r) - sdRoundBox(p - float2(eps, 0.0), halfSize, r);
    float gy = sdRoundBox(p + float2(0.0, eps), halfSize, r) - sdRoundBox(p - float2(0.0, eps), halfSize, r);
    float2 n = float2(gx, gy);
    float nLen = length(n);
    n = nLen > 0.0001 ? (n / nLen) : float2(0.0, 0.0);

    // 凸透镜边缘弯折 + 轻微 R/G/B 棱镜色散
    float2 disp = n * (curve * refractPx);
    float2 maxCoord = max(size - float2(1.0), float2(1.0));
    float2 uvR = clamp(fragCoord - disp * (1.0 + dispersion), float2(0.0), maxCoord);
    float2 uvG = clamp(fragCoord - disp, float2(0.0), maxCoord);
    float2 uvB = clamp(fragCoord - disp * (1.0 - dispersion), float2(0.0), maxCoord);

    half4 cR = content.eval(uvR);
    half4 cG = content.eval(uvG);
    half4 cB = content.eval(uvB);

    // 边缘菲涅尔光线折射提亮（模拟光线经弧面玻璃内全反射的晶莹感）
    float fresnel = pow(edge, 2.2) * rimGlow;
    half3 rgb = clamp(half3(cR.r, cG.g, cB.b) + half3(fresnel), half3(0.0), half3(1.0));
    return half4(rgb, 1.0);
}
"""

/**
 * 悬浮播放卡片的真·实时透底玻璃背景：
 * - [MiniBackdropMaterial.LIQUID_GLASS]（柔光玻璃）：API 33+ 串联可调轻模糊 + AGSL 胶囊弧面透镜折射 + 棱镜微色散 + 菲涅尔光线提亮 + 对角线镜面高光丝线；
 * - [MiniBackdropMaterial.FROSTED]（轻透磨砂）：API 31+ 均匀实时高斯模糊（直接响应模糊滑杆 0..40dp）+ 扎实磨砂底膜 + 柔和细边；
 * - API 24–30 自动平滑降级为半透明磨砂质感。
 */
@Composable
fun MiniLiveGlassBackdrop(
    material: MiniBackdropMaterial,
    blurDp: Int,
    tintOpacityPct: Int,
    cornerRadiusDp: Dp,
    outerOriginRef: FloatArray,
    dragXProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val capture = LocalBackdropCapture.current
    val density = LocalDensity.current
    val sizeState = remember { mutableStateOf(IntSize.Zero) }

    val isLiquid = material == MiniBackdropMaterial.LIQUID_GLASS
    val canBlur = supportsHardwareRenderBlur()
    val canAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canBlur

    // 模糊度滑杆（0..40dp）直接线性映射到真实模糊半径：0dp=无模糊，拖拽即刻可见平滑变化
    val effectiveBlurDp = if (isLiquid) {
        (blurDp * 0.70f).coerceIn(0f, 32f)
    } else {
        (blurDp * 1.15f).coerceIn(0f, 48f)
    }
    val blurPx = with(density) { effectiveBlurDp.dp.toPx() }
    val cornerPx = with(density) { cornerRadiusDp.toPx() }
    val bevelPx = with(density) { 22.dp.toPx() }
    val refractPx = with(density) { 24.dp.toPx() }

    val liquidShader = remember(canAgsl, isLiquid) {
        if (canAgsl && isLiquid) {
            runCatching { RuntimeShader(LIQUID_GLASS_AGSL) }.getOrNull()
        } else null
    }

    val composeRenderEffect = remember(
        material,
        blurPx,
        cornerPx,
        sizeState.value,
        canBlur,
        liquidShader,
        skin.isLight
    ) {
        val w = sizeState.value.width.toFloat()
        val h = sizeState.value.height.toFloat()
        if (!canBlur || w <= 2f || h <= 2f) {
            null
        } else {
            val blurEffect = if (blurPx >= 0.5f) {
                RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
            } else null

            val finalEffect = if (isLiquid && liquidShader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                runCatching {
                    liquidShader.setFloatUniform("size", w, h)
                    liquidShader.setFloatUniform("cornerRadius", cornerPx)
                    liquidShader.setFloatUniform("bevelPx", bevelPx)
                    liquidShader.setFloatUniform("refractPx", refractPx)
                    liquidShader.setFloatUniform("dispersion", 0.24f)
                    liquidShader.setFloatUniform("rimGlow", if (skin.isLight) 0.16f else 0.12f)
                    val refractEffect = RenderEffect.createRuntimeShaderEffect(liquidShader, "content")
                    if (blurEffect != null) {
                        RenderEffect.createChainEffect(refractEffect, blurEffect)
                    } else {
                        refractEffect
                    }
                }.getOrDefault(blurEffect)
            } else {
                blurEffect
            }
            finalEffect?.asComposeRenderEffect()
        }
    }

    // 均衡通透 + 文字清晰可读的染色底膜（解决初始过透导致列表文字与歌名打架）
    val normOpacity = (tintOpacityPct / 100f).coerceIn(0f, 1f)
    val tintAlpha = if (canBlur) {
        if (isLiquid) {
            if (skin.isLight) 0.24f + normOpacity * 0.34f else 0.24f + normOpacity * 0.36f
        } else {
            if (skin.isLight) 0.34f + normOpacity * 0.34f else 0.32f + normOpacity * 0.36f
        }
    } else {
        if (skin.isLight) 0.66f + normOpacity * 0.22f else 0.64f + normOpacity * 0.24f
    }
    val tintBase = if (skin.isLight) Color.White else skin.surface2

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                if (sizeState.value != it) sizeState.value = it
            }
    ) {
        // 1) 实时背景截取 + 硬件 Blur / AGSL 折射层（完全不透明覆盖下方原始像素，彻底杜绝未模糊文字穿帮）
        if (capture != null && canBlur) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        renderEffect = composeRenderEffect
                    }
            ) {
                // 订阅底层录制版本号：列表滚动或切歌时自动刷新折射/模糊画面，零重组
                @Suppress("UNUSED_VARIABLE")
                val rev = capture.version.longValue
                if (!capture.recorded) return@Canvas
                // 先垫一层不透明底色，确保极端边缘处也不会露出下方未模糊像素
                drawRect(skin.bg)
                val left = capture.originX - outerOriginRef[0] - dragXProvider()
                val top = capture.originY - outerOriginRef[1]
                translate(left = left, top = top) {
                    drawLayer(capture.layer)
                }
            }
        }

        // 2) 玻璃薄透染色膜 + 液态对角镜面高光 / 轻透磨砂柔边
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = cornerPx.coerceAtMost(size.minDimension * 0.5f)
            val cr = CornerRadius(r, r)

            drawRoundRect(
                brush = Brush.verticalGradient(
                    0.0f to tintBase.copy(alpha = (tintAlpha * 1.06f).coerceAtMost(0.92f)),
                    0.5f to tintBase.copy(alpha = tintAlpha),
                    1.0f to tintBase.copy(alpha = (tintAlpha * 0.94f).coerceAtMost(0.92f))
                ),
                cornerRadius = cr
            )

            if (isLiquid) {
                // 顶部极柔镜面反光带 + 底部微弱内反光，强化曲面透明玻璃质感
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0.00f to Color.White.copy(alpha = if (skin.isLight) 0.34f else 0.18f),
                        0.28f to Color.Transparent,
                        0.78f to Color.Transparent,
                        1.00f to Color.White.copy(alpha = if (skin.isLight) 0.16f else 0.08f),
                        startY = 0f,
                        endY = size.height
                    ),
                    cornerRadius = cr
                )
                // 对角线镜面高光丝线（左上 & 右下最亮）
                val rimBright = if (skin.isLight) Color.White.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.62f)
                val rimMid = if (skin.isLight) Color.White.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.10f)
                val rimTail = if (skin.isLight) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.42f)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        0.00f to rimBright,
                        0.30f to rimMid,
                        0.70f to rimMid,
                        1.00f to rimTail,
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    ),
                    cornerRadius = cr,
                    style = Stroke(width = 1.35.dp.toPx())
                )
            } else {
                // 轻透磨砂：均匀细腻的柔和边缘高光
                val rimColor = if (skin.isLight) Color.White.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.24f)
                drawRoundRect(
                    color = rimColor,
                    cornerRadius = cr,
                    style = Stroke(width = 1.dp.toPx())
                )
            }
        }
    }
}
