package com.sonance.player.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * 音效工作室 60fps 叠加光效（[BlendMode.Plus]）动效时钟：
 * - 仅在音效页可见时以帧同步递增，退出页面即自动 0fps 休眠（零后台耗电）；
 * - 全部采用 C-infinity 无限阶平滑复合正弦包络（绝无锯齿波跳变）。
 */
@Composable
internal fun rememberEqStudioClock(enabled: Boolean = true): State<Float> {
    val timeSec = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        var startNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (startNs == 0L) startNs = frameNs
                timeSec.floatValue = ((frameNs - startNs) / 1_000_000_000.0).toFloat()
            }
        }
    }
    return timeSec
}

private fun smoothBreath(t: Float): Float =
    (0.48f + 0.32f * sin(t * 1.15f) + 0.20f * sin(t * 1.82f + 1.2f)).coerceIn(0f, 1f)

@Immutable
internal data class SilkPalette(
    val c1: Color,
    val c2: Color,
    val c3: Color,
    val glow: Color
)

internal object EqSilkPalettes {
    val BlueAurora = SilkPalette(
        c1 = Color(0xFF38E4FF),
        c2 = Color(0xFF8A7AFF),
        c3 = Color(0xFFFF64C8),
        glow = Color(0x3841A5FF)
    )
    val JadeGold = SilkPalette(
        c1 = Color(0xFF42F5C5),
        c2 = Color(0xFF38D2FF),
        c3 = Color(0xFFFFD67A),
        glow = Color(0x333CE1B4)
    )
    val AmberGold = SilkPalette(
        c1 = Color(0xFFFFE082),
        c2 = Color(0xFFFF9038),
        c3 = Color(0xFFC870FF),
        glow = Color(0x38FFA53C)
    )
    val CrimsonRose = SilkPalette(
        c1 = Color(0xFFFF6B8B),
        c2 = Color(0xFFFFB86C),
        c3 = Color(0xFFC46BFF),
        glow = Color(0x38FF5078)
    )
}

internal enum class MiniMeshMode {
    RIBBON,
    ROSE_HALL,
    ORBIT,
    PULSE,
    CRESCENT,
    PURE,
    CRYSTAL,
    BOUNCE_EQ,
    DOUBLE_HELIX,
    WATER_DROP,
    PRISM_BEAM,
    HEADPHONE_ARC,
    SPEAKER_CONE,
    STEREO_FIELD,
    ROAD_HORIZON,
    CINEMA_CURVE
}

/** 顶部音频处理系统状态条内的 4 柱柔顺律动微频谱。 */
@Composable
internal fun LiveEqualizerMiniBars(
    clock: State<Float>,
    color: Color,
    modifier: Modifier = Modifier.size(width = 16.dp, height = 12.dp)
) {
    Canvas(modifier = modifier) {
        val t = clock.value
        val barW = size.width / 7f
        val gap = barW
        for (i in 0 until 4) {
            val phase = t * (2.6f + i * 0.45f) + i * 1.3f
            val frac = (0.30f + 0.68f * (0.5f + 0.5f * sin(phase))).coerceIn(0.22f, 1f)
            val bh = size.height * frac
            val x = i * (barW + gap)
            drawRoundRect(
                color = color.copy(alpha = 0.72f + 0.28f * frac),
                topLeft = Offset(x, size.height - bh),
                size = Size(barW, bh),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f)
            )
        }
    }
}

/**
 * 16 股 3D 立体丝绸折光声浪（[BlendMode.Plus] 自发光叠加 + 体积光晕 + 漂浮光尘）。
 */
@Composable
internal fun VolumetricSilkCanvas(
    clock: State<Float>,
    energy: Float,
    palette: SilkPalette,
    modifier: Modifier = Modifier
) {
    val path = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val t = clock.value
        val breath = smoothBreath(t)
        val ampScale = (0.76f + 0.26f * breath) * energy.coerceIn(0.5f, 1.5f)

        // 体积光晕底衬
        val glowCx = w * (0.5f + 0.12f * sin(t * 0.65f))
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(palette.glow, Color.Transparent),
                center = Offset(glowCx, h * 0.52f),
                radius = w * 0.46f
            ),
            blendMode = BlendMode.Plus
        )

        val lineBrush = Brush.horizontalGradient(
            0.0f to Color.Transparent,
            0.18f to palette.c1,
            0.52f to palette.c2,
            0.84f to palette.c3,
            1.0f to Color.Transparent
        )

        val threads = 20
        val steps = 48
        val baseAmp = h * 0.28f * ampScale
        for (i in 0 until threads) {
            val u = i.toFloat() / (threads - 1)
            val spread = (u - 0.5f) * 2f
            val phaseShift = u * 1.65f
            val envSin = sin(u * PI.toFloat()).coerceAtLeast(0f)
            path.reset()
            for (s in 0..steps) {
                val nx = s.toFloat() / steps
                val env = sin(nx * PI.toFloat()).coerceAtLeast(0f).pow(1.25f)
                val w1 = sin(nx * 6.8f - t * 2.0f + phaseShift) * baseAmp
                val w2 = cos(nx * 11.0f + t * 1.4f - phaseShift * 1.35f) * (baseAmp * 0.42f)
                val twist = sin(nx * 4.2f - t * 1.25f) * spread * h * 0.17f * energy
                val x = nx * w
                val y = h * 0.52f + (w1 + w2 + twist) * env
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                brush = lineBrush,
                alpha = (0.18f + 0.30f * envSin) * (0.86f + 0.16f * breath),
                style = Stroke(width = (1.15f + 0.95f * envSin).dp.toPx(), cap = StrokeCap.Round),
                blendMode = BlendMode.Plus
            )
        }

        // 漂浮光尘微粒
        for (s in 0 until 10) {
            val nx = ((t * (0.085f + (s % 4) * 0.028f) + s * 0.17f) % 1f)
            val env = sin(nx * PI.toFloat())
            val x = nx * w
            val y = h * 0.52f + sin(nx * 6.8f - t * 2.0f + s) * h * 0.21f * env * energy
            val r = (1.1f + (s % 3) * 0.55f).dp.toPx()
            drawCircle(
                color = Color.White.copy(alpha = env * (0.45f + 0.4f * breath)),
                radius = r,
                center = Offset(x, y),
                blendMode = BlendMode.Plus
            )
        }
    }
}

/**
 * 写实辉光 300B 电子管胆机（玻璃高光 + 云母片 + 双 V 炽热钨丝 + 体积暖金热晕 + 上升余烬）。
 */
@Composable
internal fun Tube300BCanvas(
    clock: State<Float>,
    energy: Float,
    modifier: Modifier = Modifier
) {
    val path = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val t = clock.value
        val breath = smoothBreath(t)
        val cx = w * 0.5f
        val cy = h * 0.53f
        val glow = (0.86f + 0.18f * breath) * (0.76f + 0.26f * energy).coerceIn(0.75f, 1.3f)

        // 1. 背景 8 股金色谐波丝带
        val steps = 36
        for (i in 0 until 8) {
            val u = i / 7f
            path.reset()
            for (s in 0..steps) {
                val nx = s.toFloat() / steps
                val env = sin(nx * PI.toFloat()).coerceAtLeast(0f).pow(1.6f)
                val y = cy + sin(nx * 7.8f - t * 1.8f + u * 2.4f) * (16.dp.toPx() * energy) * env +
                    cos(nx * 4.5f + t * 1.05f + u) * 6.dp.toPx() * env
                val x = nx * w
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = Color(0xFFFFB248).copy(alpha = 0.12f + 0.16f * sin(u * PI.toFloat()).coerceAtLeast(0f)),
                style = Stroke(width = 1.25.dp.toPx()),
                blendMode = BlendMode.Plus
            )
        }

        // 2. 体积琥珀热晕
        val bloomR = (h * 0.52f) * glow
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color(0xEAFFF0AF),
                0.30f to Color(0x88FF9C2A),
                0.65f to Color(0x30DC4A0E),
                1.0f to Color.Transparent,
                center = Offset(cx, cy),
                radius = bloomR
            ),
            radius = bloomR,
            center = Offset(cx, cy),
            blendMode = BlendMode.Plus
        )

        // 3. 扩散声压波纹环
        for (k in 0 until 3) {
            val p = (t * 0.42f + k / 3f) % 1f
            val rx = (20.dp.toPx() + p * w * 0.28f)
            val ry = (22.dp.toPx() + p * h * 0.26f)
            drawOval(
                color = Color(0xFFFFCE76).copy(alpha = (1f - p) * (1f - p) * 0.42f * energy),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = Stroke(width = 1.2.dp.toPx()),
                blendMode = BlendMode.Plus
            )
        }

        // 4. 玻璃管壳与曲面高光
        val bw = 38.dp.toPx()
        val bh = 62.dp.toPx()
        drawRoundRect(
            color = Color(0xB0FFE8B6),
            topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
            size = Size(bw, bh),
            cornerRadius = CornerRadius(bw / 2f, bw / 2f),
            style = Stroke(width = 1.5.dp.toPx()),
            blendMode = BlendMode.Plus
        )
        path.reset()
        path.moveTo(cx - bw * 0.36f, cy - bh * 0.25f)
        path.quadraticTo(cx - bw * 0.42f, cy, cx - bw * 0.35f, cy + bh * 0.23f)
        drawPath(
            path = path,
            color = Color(0x78FFFAE8),
            style = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )

        // 云母片支架
        val micaW = 12.dp.toPx()
        drawLine(Color(0x70FFD291), Offset(cx - micaW, cy - 11.dp.toPx()), Offset(cx + micaW, cy - 11.dp.toPx()), 1.1.dp.toPx(), blendMode = BlendMode.Plus)
        drawLine(Color(0x70FFD291), Offset(cx - micaW, cy + 15.dp.toPx()), Offset(cx + micaW, cy + 15.dp.toPx()), 1.1.dp.toPx(), blendMode = BlendMode.Plus)

        // 双 V 炽热钨丝灯丝
        path.reset()
        path.moveTo(cx - 7.5.dp.toPx(), cy + 18.dp.toPx())
        path.lineTo(cx - 3.8.dp.toPx(), cy - 10.dp.toPx())
        path.lineTo(cx, cy + 10.dp.toPx())
        path.lineTo(cx + 3.8.dp.toPx(), cy - 10.dp.toPx())
        path.lineTo(cx + 7.5.dp.toPx(), cy + 18.dp.toPx())
        drawPath(
            path = path,
            color = Color(0xFFFFA834).copy(alpha = 0.55f * glow),
            style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )
        drawPath(
            path = path,
            color = Color(0xFFFFF7D6),
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round),
            blendMode = BlendMode.Plus
        )

        // 5. 18 颗上升余烬微粒
        for (i in 0 until 18) {
            val p = (t * (0.26f + (i % 5) * 0.06f) + i * 0.11f) % 1f
            val spread = sin(t * 1.5f + i * 1.9f) * (13f + (i % 6) * 6f).dp.toPx()
            val x = cx + spread
            val y = cy + 28.dp.toPx() - p * 76.dp.toPx()
            val a = sin(p * PI.toFloat()) * (0.55f + 0.30f * breath)
            drawCircle(
                color = Color(0xFFFFE08C).copy(alpha = a.coerceIn(0f, 1f)),
                radius = (0.9f + (i % 3) * 0.55f).dp.toPx(),
                center = Offset(x, y),
                blendMode = BlendMode.Plus
            )
        }
    }
}

/**
 * 36 柱环形蝰蛇低音能量漩涡（柔顺流体频谱柱 + 等离子核心光晕 + 扩散震波环）。
 */
@Composable
internal fun ViperVortexCanvas(
    clock: State<Float>,
    energy: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val t = clock.value
        val breath = smoothBreath(t)
        val cx = w * 0.5f
        val cy = h * 0.52f
        val baseR = (19f + 5f * breath * energy).dp.toPx()

        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color(0xD882F5FF),
                0.42f to Color(0x6B8A52FF),
                1.0f to Color.Transparent,
                center = Offset(cx, cy),
                radius = baseR * 2.2f
            ),
            radius = baseR * 2.2f,
            center = Offset(cx, cy),
            blendMode = BlendMode.Plus
        )

        val bars = 36
        for (i in 0 until bars) {
            val a = (i.toFloat() / bars) * (2f * PI.toFloat()) + t * 0.42f
            val wave = 0.5f + 0.5f * sin(i * 0.7f - t * 3.8f) * cos(i * 0.35f + t * 2.1f)
            val len = (6f + (15f * wave + 11f * breath) * energy).dp.toPx()
            val cosA = cos(a)
            val sinA = sin(a)
            val frac = i.toFloat() / bars
            val barColor = Color.hsv(
                hue = (188f + frac * 115f) % 360f,
                saturation = 0.85f,
                value = 1f,
                alpha = 0.55f + 0.40f * wave
            )
            drawLine(
                color = barColor,
                start = Offset(cx + cosA * baseR, cy + sinA * baseR),
                end = Offset(cx + cosA * (baseR + len), cy + sinA * (baseR + len)),
                strokeWidth = 2.0.dp.toPx(),
                cap = StrokeCap.Round,
                blendMode = BlendMode.Plus
            )
        }

        for (k in 0 until 2) {
            val p = (t * 0.65f + k * 0.5f) % 1f
            drawCircle(
                color = Color(0xFF5CF0FF).copy(alpha = (1f - p) * (1f - p) * 0.45f),
                radius = (22f + p * 48f).dp.toPx(),
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx()),
                blendMode = BlendMode.Plus
            )
        }
    }
}

/**
 * KT88 推挽利萨如（Lissajous）黄金绯红厅堂谐波玫瑰。
 */
@Composable
internal fun KT88RoseCanvas(
    clock: State<Float>,
    energy: Float,
    modifier: Modifier = Modifier
) {
    val path = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val t = clock.value
        val breath = smoothBreath(t)
        val cx = w * 0.5f
        val cy = h * 0.52f

        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color(0xC0FFD291),
                0.45f to Color(0x58FF446C),
                1.0f to Color.Transparent,
                center = Offset(cx, cy),
                radius = 44.dp.toPx()
            ),
            radius = 44.dp.toPx(),
            center = Offset(cx, cy),
            blendMode = BlendMode.Plus
        )

        val steps = 72
        for (layer in 0 until 7) {
            val u = layer / 6f
            val rad = (24f + u * 16f + breath * 5f * energy).dp.toPx()
            path.reset()
            for (s in 0..steps) {
                val th = (s.toFloat() / steps) * (2f * PI.toFloat())
                val r = rad * (0.68f + 0.32f * cos(3f * th + t * (1.1f + u * 0.35f) + u * 1.4f))
                val x = cx + cos(th + t * 0.22f) * r * 1.32f
                val y = cy + sin(th + t * 0.22f) * r * 0.84f
                if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(
                path = path,
                color = if (layer % 2 == 0) {
                    Color(0xFFFF768A).copy(alpha = 0.18f + u * 0.24f)
                } else {
                    Color(0xFFFFD080).copy(alpha = 0.15f + u * 0.22f)
                },
                style = Stroke(width = 1.15.dp.toPx()),
                blendMode = BlendMode.Plus
            )
        }
    }
}

/** 3 列 / 2 列精选艺术卡片的轻量级叠加微流体 Canvas。 */
@Composable
internal fun MiniMeshCanvas(
    clock: State<Float>,
    c1: Color,
    c2: Color,
    mode: MiniMeshMode,
    modifier: Modifier = Modifier
) {
    val path = remember { Path() }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        if (w <= 4f || h <= 4f) return@Canvas
        val t = clock.value
        val cx = w * 0.5f
        val cy = h * 0.52f

        when (mode) {
            MiniMeshMode.ORBIT -> {
                for (i in 0 until 4) {
                    val deg = ((t * 20f + i * 45f) % 360f)
                    rotate(degrees = deg, pivot = Offset(cx, cy)) {
                        val rx = w * 0.34f
                        val ry = h * 0.16f
                        drawOval(
                            color = (if (i % 2 == 0) c1 else c2).copy(alpha = 0.30f),
                            topLeft = Offset(cx - rx, cy - ry),
                            size = Size(rx * 2f, ry * 2f),
                            style = Stroke(width = 1.15.dp.toPx()),
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }
            MiniMeshMode.ROSE_HALL -> {
                // 音乐厅声学拱廊波纹
                val breath = 0.90f + 0.12f * sin(t * 1.6f)
                for (i in 0 until 4) {
                    val f = (0.45f + i * 0.18f) * breath
                    val rw = w * 0.36f * f
                    val rh = h * 0.40f * f
                    path.reset()
                    path.moveTo(cx - rw, cy + rh * 0.55f)
                    path.quadraticTo(cx, cy - rh * 1.15f, cx + rw, cy + rh * 0.55f)
                    drawPath(
                        path = path,
                        color = (if (i % 2 == 0) c1 else c2).copy(alpha = 0.55f - i * 0.08f),
                        style = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round),
                        blendMode = BlendMode.Plus
                    )
                }
                drawCircle(
                    brush = Brush.radialGradient(listOf(c2.copy(alpha = 0.65f), Color.Transparent), center = Offset(cx, cy + h * 0.1f), radius = 12.dp.toPx()),
                    radius = 12.dp.toPx(), center = Offset(cx, cy + h * 0.1f), blendMode = BlendMode.Plus
                )
            }
            MiniMeshMode.PULSE -> {
                val maxR = minOf(w, h) * 0.44f
                for (k in 0 until 4) {
                    val p = (t * 0.50f + k / 4f) % 1f
                    drawCircle(
                        color = (if (k % 2 == 0) c1 else c2).copy(alpha = (1f - p) * 0.62f),
                        radius = 4.dp.toPx() + p * maxR,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.4.dp.toPx()),
                        blendMode = BlendMode.Plus
                    )
                }
            }
            MiniMeshMode.CRESCENT -> {
                // 静谧新月与柔光星尘
                val bob = sin(t * 1.2f) * 2.5.dp.toPx()
                val r = minOf(w, h) * 0.28f
                drawCircle(
                    brush = Brush.radialGradient(listOf(c1.copy(alpha = 0.42f), Color.Transparent), center = Offset(cx, cy + bob), radius = r * 1.6f),
                    radius = r * 1.6f, center = Offset(cx, cy + bob), blendMode = BlendMode.Plus
                )
                drawCircle(color = c1.copy(alpha = 0.72f), radius = r, center = Offset(cx, cy + bob), style = Stroke(width = 1.8.dp.toPx()), blendMode = BlendMode.Plus)
                for (i in 0 until 5) {
                    val a = t * 0.5f + i * 1.26f
                    val sx = cx + cos(a) * (w * 0.30f)
                    val sy = cy + sin(a) * (h * 0.26f)
                    drawCircle(color = c2.copy(alpha = 0.45f + 0.4f * sin(t * 2f + i)), radius = 1.6.dp.toPx(), center = Offset(sx, sy), blendMode = BlendMode.Plus)
                }
            }
            MiniMeshMode.PURE -> {
                drawLine(
                    brush = Brush.horizontalGradient(listOf(Color.Transparent, c1, Color.Transparent)),
                    start = Offset(w * 0.1f, cy),
                    end = Offset(w * 0.9f, cy),
                    strokeWidth = 1.6.dp.toPx(),
                    blendMode = BlendMode.Plus
                )
                val px = w * (0.5f + 0.28f * sin(t * 1.35f))
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color.White, Color.Transparent), center = Offset(px, cy), radius = 13.dp.toPx()),
                    radius = 13.dp.toPx(), center = Offset(px, cy), blendMode = BlendMode.Plus
                )
            }
            MiniMeshMode.CRYSTAL -> {
                // 旋转多面体水晶棱镜
                val r = minOf(w, h) * 0.34f
                for (layer in 0 until 2) {
                    val deg = (if (layer == 0) t * 18f else -t * 14f) % 360f
                    rotate(deg, pivot = Offset(cx, cy)) {
                        val rr = if (layer == 0) r else r * 0.62f
                        path.reset()
                        path.moveTo(cx, cy - rr)
                        path.lineTo(cx + rr * 0.82f, cy)
                        path.lineTo(cx, cy + rr)
                        path.lineTo(cx - rr * 0.82f, cy)
                        path.close()
                        drawPath(
                            path = path,
                            color = (if (layer == 0) c1 else c2).copy(alpha = 0.65f),
                            style = Stroke(width = 1.35.dp.toPx()),
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }
            MiniMeshMode.BOUNCE_EQ -> {
                // 9 柱弹性跳动低频频谱
                val bars = 9
                val span = w * 0.72f
                val startX = cx - span / 2f
                val stepX = span / (bars - 1)
                for (i in 0 until bars) {
                    val env = sin((i.toFloat() / (bars - 1)) * PI.toFloat()).coerceAtLeast(0.25f)
                    val bh = (0.25f + 0.65f * (0.5f + 0.5f * sin(t * 2.8f + i * 0.7f))) * h * 0.62f * env
                    val x = startX + i * stepX
                    drawLine(
                        brush = Brush.verticalGradient(listOf(c1, c2)),
                        start = Offset(x, cy - bh / 2f),
                        end = Offset(x, cy + bh / 2f),
                        strokeWidth = 2.6.dp.toPx(),
                        cap = StrokeCap.Round,
                        blendMode = BlendMode.Plus
                    )
                }
            }
            MiniMeshMode.DOUBLE_HELIX -> {
                // 双螺旋相位交织声波
                val steps = 28
                for (strand in 0 until 2) {
                    path.reset()
                    for (s in 0..steps) {
                        val nx = s.toFloat() / steps
                        val env = sin(nx * PI.toFloat()).coerceAtLeast(0f)
                        val x = w * 0.1f + nx * w * 0.8f
                        val y = cy + sin(nx * 7.5f - t * 2.1f + strand * PI.toFloat()) * h * 0.28f * env
                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = (if (strand == 0) c1 else c2).copy(alpha = 0.72f),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
                        blendMode = BlendMode.Plus
                    )
                }
            }
            MiniMeshMode.WATER_DROP -> {
                // 柔顺水波椭圆涟漪
                for (k in 0 until 3) {
                    val p = (t * 0.42f + k / 3f) % 1f
                    val rx = w * (0.10f + p * 0.34f)
                    val ry = h * (0.06f + p * 0.22f)
                    drawOval(
                        color = (if (k % 2 == 0) c1 else c2).copy(alpha = (1f - p) * 0.65f),
                        topLeft = Offset(cx - rx, cy - ry),
                        size = Size(rx * 2f, ry * 2f),
                        style = Stroke(width = 1.3.dp.toPx()),
                        blendMode = BlendMode.Plus
                    )
                }
            }
            MiniMeshMode.PRISM_BEAM -> {
                // 高解析扇形分光射线
                val rays = 7
                for (i in 0 until rays) {
                    val u = (i - 3) / 3f
                    val angle = u * 0.55f + sin(t * 1.4f) * 0.08f
                    val len = minOf(w, h) * 0.42f
                    drawLine(
                        brush = Brush.linearGradient(listOf(c1.copy(alpha = 0.8f), c2.copy(alpha = 0.1f))),
                        start = Offset(cx - w * 0.24f, cy),
                        end = Offset(cx - w * 0.24f + cos(angle) * len * 1.35f, cy + sin(angle) * len),
                        strokeWidth = 1.35.dp.toPx(),
                        cap = StrokeCap.Round,
                        blendMode = BlendMode.Plus
                    )
                }
            }
            MiniMeshMode.HEADPHONE_ARC -> {
                // 头戴式声场双弧波
                val breath = 0.88f + 0.14f * sin(t * 1.7f)
                for (side in listOf(-1f, 1f)) {
                    for (k in 0 until 3) {
                        val r = (10f + k * 6.5f) * breath
                        val px = cx + side * w * 0.16f
                        path.reset()
                        path.moveTo(px, cy - r.dp.toPx() * 0.8f)
                        path.quadraticTo(px + side * r.dp.toPx() * 0.7f, cy, px, cy + r.dp.toPx() * 0.8f)
                        drawPath(
                            path = path,
                            color = (if (k % 2 == 0) c1 else c2).copy(alpha = 0.65f - k * 0.15f),
                            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                            blendMode = BlendMode.Plus
                        )
                    }
                }
            }
            MiniMeshMode.SPEAKER_CONE -> {
                // 扬声器震膜核心 + 对称声压弧
                val p = 0.85f + 0.18f * sin(t * 2.4f)
                drawCircle(color = c1.copy(alpha = 0.55f), radius = 7.dp.toPx() * p, center = Offset(cx, cy), style = Stroke(1.6.dp.toPx()), blendMode = BlendMode.Plus)
                drawCircle(color = c2.copy(alpha = 0.35f), radius = 14.dp.toPx() * p, center = Offset(cx, cy), style = Stroke(1.2.dp.toPx()), blendMode = BlendMode.Plus)
                drawCircle(color = c1.copy(alpha = 0.8f), radius = 3.dp.toPx(), center = Offset(cx, cy), blendMode = BlendMode.Plus)
            }
            MiniMeshMode.STEREO_FIELD -> {
                // 平板双声道宽距立体声场
                for (side in listOf(-1f, 1f)) {
                    val sx = cx + side * w * 0.22f
                    val p = (t * 0.55f + (if (side > 0) 0.5f else 0f)) % 1f
                    drawCircle(color = c1.copy(alpha = (1f - p) * 0.65f), radius = 3.dp.toPx() + p * 16.dp.toPx(), center = Offset(sx, cy), style = Stroke(1.3.dp.toPx()), blendMode = BlendMode.Plus)
                    drawCircle(color = c2.copy(alpha = 0.85f), radius = 2.5.dp.toPx(), center = Offset(sx, cy), blendMode = BlendMode.Plus)
                }
            }
            MiniMeshMode.ROAD_HORIZON -> {
                // 车载透视速度流光地平线
                val yMid = cy + h * 0.05f
                drawLine(color = c1.copy(alpha = 0.55f), start = Offset(w * 0.12f, yMid), end = Offset(w * 0.88f, yMid), strokeWidth = 1.2.dp.toPx(), blendMode = BlendMode.Plus)
                for (i in -2..2) {
                    drawLine(
                        color = c2.copy(alpha = 0.45f),
                        start = Offset(cx + i * w * 0.06f, yMid),
                        end = Offset(cx + i * w * 0.18f, h * 0.88f),
                        strokeWidth = 1.2.dp.toPx(),
                        blendMode = BlendMode.Plus
                    )
                }
                val p = (t * 0.8f) % 1f
                val hy = yMid + p * (h * 0.88f - yMid)
                drawLine(color = c1.copy(alpha = (1f - p) * 0.7f), start = Offset(w * (0.28f - p * 0.16f), hy), end = Offset(w * (0.72f + p * 0.16f), hy), strokeWidth = 1.3.dp.toPx(), blendMode = BlendMode.Plus)
            }
            MiniMeshMode.CINEMA_CURVE -> {
                // 影院宽幕弧光与环绕光束
                path.reset()
                path.moveTo(w * 0.14f, cy - h * 0.16f)
                path.quadraticTo(cx, cy - h * 0.30f, w * 0.86f, cy - h * 0.16f)
                drawPath(path = path, color = c1.copy(alpha = 0.82f), style = Stroke(2.0.dp.toPx(), cap = StrokeCap.Round), blendMode = BlendMode.Plus)
                for (k in 0 until 3) {
                    val p = (t * 0.45f + k / 3f) % 1f
                    path.reset()
                    val yOff = p * h * 0.36f
                    path.moveTo(w * (0.20f + p * 0.08f), cy - h * 0.08f + yOff)
                    path.quadraticTo(cx, cy - h * 0.18f + yOff, w * (0.80f - p * 0.08f), cy - h * 0.08f + yOff)
                    drawPath(path = path, color = c2.copy(alpha = (1f - p) * 0.55f), style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round), blendMode = BlendMode.Plus)
                }
            }
            MiniMeshMode.RIBBON -> {
                val steps = 24
                for (i in 0 until 8) {
                    val u = i / 7f
                    path.reset()
                    for (s in 0..steps) {
                        val nx = s.toFloat() / steps
                        val env = sin(nx * PI.toFloat()).coerceAtLeast(0f)
                        val x = nx * w
                        val y = cy + sin(nx * 5.2f - t * 1.7f + u * 2.0f) * h * 0.25f * env
                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(
                        path = path,
                        color = (if (i % 2 == 0) c1 else c2).copy(alpha = 0.28f),
                        style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round),
                        blendMode = BlendMode.Plus
                    )
                }
            }
        }
    }
}
