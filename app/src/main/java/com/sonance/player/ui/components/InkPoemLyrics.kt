package com.sonance.player.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.sonance.player.data.InkLyricVariant
import com.sonance.player.data.InkPaperTheme
import com.sonance.player.data.LyricLine
import com.sonance.player.data.Song
import com.sonance.player.data.indexAt
import com.sonance.player.ui.theme.Skin
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 「宣纸诗笺」配色令牌：无论封面浓艳、纯白或缺失，统一映射为温润国画矿物色盘。 */
@Immutable
internal data class InkPoemPalette(
    val isNight: Boolean,
    val paperTop: Color,
    val paperMid: Color,
    val paperBottom: Color,
    val inkCurrent: Color,
    val inkUnsung: Color,
    val inkPast: Color,
    val inkSub: Color,
    val inkSubDim: Color,
    val inkBloom: Color,
    val inkBorder: Color,
    val accentLine: Color,
    val sealRed: Color,
    val washFar: Color,
    val washMid: Color,
    val washNear: Color,
    val mountainRim: Color,
    val mistColor: Color,
    val topChromeTint: Color,
    val bottomChromeTint: Color
)

/** 按纸底偏好与皮肤明暗，结合封面色带生成和谐的国画矿物配色。 */
internal fun resolveInkPoemPalette(
    paperTheme: InkPaperTheme,
    skin: Skin,
    artBands: List<Color>?,
    variant: InkLyricVariant
): InkPoemPalette {
    val isNight = when (paperTheme) {
        InkPaperTheme.FOLLOW_SKIN -> !skin.isLight
        InkPaperTheme.DAY_XUAN -> false
        InkPaperTheme.NIGHT_INDIGO -> true
    }

    // 从封面分段色中挑选最具代表性的色相；无封面或中性灰白封面回退经典青绿/泥金色。
    val sampleColor = artBands
        ?.maxByOrNull { c ->
            val hsv = FloatArray(3)
            AndroidColor.colorToHSV(c.toArgb(), hsv)
            hsv[1] * (0.4f + 0.6f * (1f - abs(hsv[2] - 0.5f) * 2f))
        }
    val hsv = FloatArray(3)
    val hasChroma = sampleColor != null && run {
        AndroidColor.colorToHSV(sampleColor.toArgb(), hsv)
        hsv[1] >= 0.14f
    }
    val hue = if (hasChroma) hsv[0] else 174f

    fun hsvColor(h: Float, s: Float, v: Float, alpha: Float = 1f): Color {
        val argb = AndroidColor.HSVToColor(
            (alpha.coerceIn(0f, 1f) * 255f).toInt(),
            floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
        )
        return Color(argb)
    }

    return if (!isNight) {
        val accent = if (hasChroma) hsvColor(hue, 0.34f, 0.44f) else Color(0xFF486E6A)
        val washFar = if (hasChroma) hsvColor(hue, 0.24f, 0.56f) else Color(0xFF688C87)
        val washMid = if (hasChroma) hsvColor(hue, 0.30f, 0.40f) else Color(0xFF3F6360)
        val washNear = if (hasChroma) hsvColor(hue, 0.34f, 0.25f) else Color(0xFF223B3C)
        val bottomTint = if (variant == InkLyricVariant.LANDSCAPE) {
            Color(0xFFF6EEE0) // 青绿叠翠底部落在深墨山脚上，播控反白更清晰
        } else {
            Color(0xFF221C16)
        }
        InkPoemPalette(
            isNight = false,
            paperTop = Color(0xFFFCF8F0),
            paperMid = Color(0xFFF2EADC),
            paperBottom = Color(0xFFE5DAC6),
            inkCurrent = Color(0xFF181410),
            inkUnsung = Color(0xFF201B16).copy(alpha = 0.48f),
            inkPast = Color(0xFF201B16).copy(alpha = 0.30f),
            inkSub = Color(0xFF201B16).copy(alpha = 0.62f),
            inkSubDim = Color(0xFF201B16).copy(alpha = 0.32f),
            inkBloom = Color(0xFF1E1812).copy(alpha = 0.26f),
            inkBorder = Color(0xFF4A3A2A).copy(alpha = 0.14f),
            accentLine = accent,
            sealRed = Color(0xFFB53A30),
            washFar = washFar,
            washMid = washMid,
            washNear = washNear,
            mountainRim = Color(0xFFC2D4CC),
            mistColor = Color(0xFFF6F0E4).copy(alpha = 0.78f),
            topChromeTint = Color(0xFF2A231C).copy(alpha = 0.74f),
            bottomChromeTint = bottomTint
        )
    } else {
        val accent = if (hasChroma) {
            lerp(hsvColor(hue, 0.38f, 0.84f), Color(0xFFDFB26B), 0.42f)
        } else {
            Color(0xFFDFB26B)
        }
        val washFar = if (hasChroma) hsvColor(hue, 0.36f, 0.36f) else Color(0xFF2A4A5E)
        val washMid = if (hasChroma) hsvColor(hue, 0.40f, 0.26f) else Color(0xFF1A3345)
        val washNear = if (hasChroma) hsvColor(hue, 0.44f, 0.16f) else Color(0xFF0E202E)
        InkPoemPalette(
            isNight = true,
            paperTop = Color(0xFF182734),
            paperMid = Color(0xFF0E1822),
            paperBottom = Color(0xFF080F16),
            inkCurrent = Color(0xFFF8E9C6),
            inkUnsung = Color(0xFFEEDAB2).copy(alpha = 0.48f),
            inkPast = Color(0xFFEEDAB2).copy(alpha = 0.27f),
            inkSub = Color(0xFFEEDAB2).copy(alpha = 0.68f),
            inkSubDim = Color(0xFFEEDAB2).copy(alpha = 0.30f),
            inkBloom = Color(0xFFEEC676).copy(alpha = 0.48f),
            inkBorder = Color(0xFFE6C284).copy(alpha = 0.16f),
            accentLine = accent,
            sealRed = Color(0xFFC4473D),
            washFar = washFar,
            washMid = washMid,
            washNear = washNear,
            mountainRim = accent.copy(alpha = 0.58f),
            mistColor = Color(0xFF122230).copy(alpha = 0.72f),
            topChromeTint = Color(0xFFEFE2C6).copy(alpha = 0.78f),
            bottomChromeTint = Color(0xFFF2E5C9)
        )
    }
}

private data class GoldFleck(
    val x: Float,
    val y: Float,
    val sizeDp: Float,
    val phase: Float,
    val speed: Float,
    val rotationDeg: Float
)

/**
 * 「宣纸诗笺」全屏活纸背景层：生宣素笺 / 磁青洒金 + 纸纹肌理 + 底部水墨远山 / 乌丝栏 / 青绿叠翠微视差。
 */
@Composable
internal fun InkPoemBackdrop(
    palette: InkPoemPalette,
    variant: InkLyricVariant,
    isPlaying: Boolean,
    parallaxNudge: Float = 0f,
    modifier: Modifier = Modifier
) {
    val motion = rememberInkMotion(isPlaying)
    val flecks = remember {
        val rng = Random(20260404)
        List(54) {
            GoldFleck(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                sizeDp = 1.0f + rng.nextFloat() * 1.9f,
                phase = rng.nextFloat() * (PI.toFloat() * 2f),
                speed = 0.65f + rng.nextFloat() * 1.35f,
                rotationDeg = rng.nextFloat() * 180f
            )
        }
    }

    Box(modifier.fillMaxSize()) {
        // 1) 宣纸 / 磁青底色 + 纤维肌理 + 夜间洒金箔
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to palette.paperTop,
                        0.58f to palette.paperMid,
                        1.0f to palette.paperBottom
                    ),
                    center = Offset(size.width * 0.78f, size.height * 0.12f),
                    radius = maxOf(size.width, size.height) * 1.05f
                )
            )
            // 细微宣纸横纵纤维肌理
            val fiberColor = if (palette.isNight) {
                Color(0xFFD8C49E).copy(alpha = 0.022f)
            } else {
                Color(0xFF826E52).copy(alpha = 0.032f)
            }
            val stepY = 5.dp.toPx()
            var y = 0f
            while (y < size.height) {
                drawLine(fiberColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 0.6.dp.toPx())
                y += stepY
            }
            val stepX = 8.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(fiberColor.copy(alpha = fiberColor.alpha * 0.7f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 0.6.dp.toPx())
                x += stepX
            }

            // 夜间磁青纸细碎洒金箔微闪
            if (palette.isNight) {
                val t = motion.floatValue
                for (f in flecks) {
                    val alpha = 0.14f + 0.30f * (0.5f + 0.5f * sin(t * f.speed + f.phase))
                    val px = f.x * size.width
                    val py = f.y * size.height
                    val s = f.sizeDp.dp.toPx()
                    rotate(f.rotationDeg, pivot = Offset(px, py)) {
                        drawRect(
                            color = Color(0xFFEEC67A).copy(alpha = alpha),
                            topLeft = Offset(px - s * 0.5f, py - s * 0.4f),
                            size = Size(s, s * 0.8f)
                        )
                    }
                }
            }
        }

        // 2) 变体专属底部水墨远山 / 轻景深墨山小亭
        if (variant == InkLyricVariant.LANDSCAPE) {
            InkLandscapeParallaxFooter(
                palette = palette,
                motion = motion,
                parallaxNudge = parallaxNudge,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(215.dp)
            )
        } else {
            InkWaveMountainsFooter(
                palette = palette,
                motion = motion,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(210.dp)
            )
        }

        // 3) 4-B「居中画轴」专属乌丝栏极细装帧内框：顶边避让顶栏搜索/外观图标（54dp），不再重叠
        if (variant == InkLyricVariant.AXIS) {
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = 14.dp, end = 14.dp, top = 54.dp, bottom = 12.dp)
                    .border(1.dp, palette.inkBorder, RoundedCornerShape(22.dp))
            )
        }
    }
}

/** 4-A / 4-B 底部三层活水水墨远山呼吸。 */
@Composable
private fun InkWaveMountainsFooter(
    palette: InkPoemPalette,
    motion: FloatState,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val t = motion.floatValue
        val specs = listOf(
            Triple(palette.washFar, if (palette.isNight) 0.42f else 0.22f, floatArrayOf(h * 0.44f, 18.dp.toPx(), 0.0085f, 0.20f)),
            Triple(palette.washMid, if (palette.isNight) 0.54f else 0.30f, floatArrayOf(h * 0.60f, 14.dp.toPx(), 0.0115f, -0.16f)),
            Triple(palette.washNear, if (palette.isNight) 0.70f else 0.40f, floatArrayOf(h * 0.76f, 11.dp.toPx(), 0.0145f, 0.12f))
        )
        specs.forEachIndexed { idx, (color, alpha, p) ->
            val base = p[0]
            val amp = p[1]
            val freq = p[2]
            val speed = p[3]
            val breathe = 1f + 0.16f * sin(t * 1.15f + idx)
            val path = Path().apply {
                moveTo(0f, h)
                var x = 0f
                val step = (w / 48f).coerceAtLeast(8f)
                while (x <= w + step) {
                    val clampedX = x.coerceAtMost(w)
                    val y = base -
                        sin(clampedX * freq + t * speed + idx * 1.7f) * amp * breathe -
                        cos(clampedX * freq * 0.55f - t * speed * 0.5f) * (amp * 0.48f)
                    lineTo(clampedX, y)
                    x += step
                }
                lineTo(w, h)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = alpha), Color.Transparent),
                    startY = (base - amp * 1.5f).coerceAtLeast(0f),
                    endY = h
                )
            )
        }
    }
}

/** 4-C「青绿叠翠」底部双层轻视差墨山 + 云岚 + 小飞檐亭 + 探松（低矮克制，绝不挡字）。 */
@Composable
private fun InkLandscapeParallaxFooter(
    palette: InkPoemPalette,
    motion: FloatState,
    parallaxNudge: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.clipToBounds().clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val t = motion.floatValue
        val autoSway = sin(t * 0.48f) * 8.dp.toPx()
        val nudge = (parallaxNudge * 14.dp.toPx()).coerceIn(-18.dp.toPx(), 18.dp.toPx())
        val farShiftX = -autoSway * 0.45f - nudge * 0.35f
        val nearShiftX = autoSway + nudge

        // 远山层
        translate(left = farShiftX) {
            val farPath = Path().apply {
                moveTo(-w * 0.08f, h)
                lineTo(-w * 0.08f, h * 0.54f)
                quadraticTo(w * 0.18f, h * 0.18f, w * 0.42f, h * 0.42f)
                quadraticTo(w * 0.68f, h * 0.62f, w * 0.86f, h * 0.32f)
                quadraticTo(w * 0.98f, h * 0.22f, w * 1.08f, h * 0.48f)
                lineTo(w * 1.08f, h)
                close()
            }
            drawPath(
                path = farPath,
                brush = Brush.verticalGradient(
                    colors = listOf(palette.washFar.copy(alpha = if (palette.isNight) 0.56f else 0.46f), Color.Transparent),
                    startY = h * 0.18f,
                    endY = h
                )
            )
        }

        // 中景流动云岚
        val mistShift = sin(t * 0.34f) * w * 0.08f
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(palette.mistColor, Color.Transparent),
                center = Offset(w * 0.5f + mistShift, h * 0.56f),
                radius = w * 0.62f
            ),
            topLeft = Offset(-w * 0.15f + mistShift, h * 0.34f),
            size = Size(w * 1.3f, h * 0.42f)
        )

        // 近景墨山 + 右侧小亭 + 左侧探松
        translate(left = nearShiftX) {
            val nearPath = Path().apply {
                moveTo(-w * 0.08f, h)
                lineTo(-w * 0.08f, h * 0.78f)
                quadraticTo(w * 0.20f, h * 0.56f, w * 0.44f, h * 0.68f)
                quadraticTo(w * 0.68f, h * 0.48f, w * 0.90f, h * 0.63f)
                lineTo(w * 1.08f, h * 0.72f)
                lineTo(w * 1.08f, h)
                close()
            }
            val deepInk = if (palette.isNight) Color(0xFF060C12) else Color(0xFF162426)
            drawPath(
                path = nearPath,
                brush = Brush.verticalGradient(
                    colors = listOf(palette.washNear.copy(alpha = 0.92f), deepInk.copy(alpha = 0.98f)),
                    startY = h * 0.48f,
                    endY = h
                )
            )
            // 山脊微亮边线
            val ridge = Path().apply {
                moveTo(w * 0.44f, h * 0.68f)
                quadraticTo(w * 0.68f, h * 0.48f, w * 0.90f, h * 0.63f)
            }
            drawPath(ridge, color = palette.mountainRim.copy(alpha = 0.45f), style = Stroke(width = 1.2.dp.toPx()))

            // 右侧小飞檐亭
            val px = w * 0.73f
            val py = h * 0.53f
            val u = h / 225f
            val lowerRoof = Path().apply {
                moveTo(px - 22f * u, py - 4f * u)
                quadraticTo(px, py - 18f * u, px + 22f * u, py - 4f * u)
                lineTo(px + 15f * u, py + 1f * u)
                lineTo(px - 15f * u, py + 1f * u)
                close()
            }
            val upperRoof = Path().apply {
                moveTo(px - 14f * u, py - 15f * u)
                quadraticTo(px, py - 26f * u, px + 14f * u, py - 15f * u)
                close()
            }
            drawPath(lowerRoof, color = palette.washNear)
            drawPath(lowerRoof, color = palette.mountainRim.copy(alpha = 0.42f), style = Stroke(width = 0.8.dp.toPx()))
            drawPath(upperRoof, color = palette.washNear)
            drawPath(upperRoof, color = palette.mountainRim.copy(alpha = 0.48f), style = Stroke(width = 0.8.dp.toPx()))
            drawRect(palette.washNear, Offset(px - 9f * u, py), Size(3f * u, 16f * u))
            drawRect(palette.washNear, Offset(px + 6f * u, py), Size(3f * u, 16f * u))

            // 左侧一枝探松
            val branch = Path().apply {
                moveTo(w * 0.04f, h * 0.72f)
                quadraticTo(w * 0.12f, h * 0.58f, w * 0.18f, h * 0.56f)
            }
            drawPath(branch, color = palette.washNear, style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round))
            drawOval(palette.washNear, Offset(w * 0.12f, h * 0.525f), Size(38.dp.toPx(), 11.dp.toPx()))
            drawOval(palette.washNear, Offset(w * 0.08f, h * 0.565f), Size(28.dp.toPx(), 9.dp.toPx()))
        }
    }
}

/**
 * 诗笺圆角封面卡：柔和圆角 + 轻盈投影 + 极细描边，自动做轻微国画温润调色；
 * 无封面时绘制古雅孤月青山印。
 */
@Composable
private fun FeatheredInkCover(
    art: ImageBitmap?,
    palette: InkPoemPalette,
    coverSize: Dp,
    modifier: Modifier = Modifier
) {
    val cornerRadius = (coverSize * 0.22f).coerceIn(8.dp, 16.dp)
    val shape = RoundedCornerShape(cornerRadius)
    val shadowColor = if (palette.isNight) {
        Color.Black.copy(alpha = 0.55f)
    } else {
        Color(0xFF3E3022).copy(alpha = 0.28f)
    }
    val colorFilter = remember(palette.isNight) {
        val m = ColorMatrix()
        m.setToSaturation(if (palette.isNight) 0.78f else 0.76f)
        val scale = if (palette.isNight) 0.92f else 0.99f
        val warm = ColorMatrix(
            floatArrayOf(
                scale * 1.02f, 0f, 0f, 0f, if (palette.isNight) 0f else 4f,
                0f, scale * 1.0f, 0f, 0f, if (palette.isNight) 0f else 2f,
                0f, 0f, scale * 0.95f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        m.timesAssign(warm)
        ColorFilter.colorMatrix(m)
    }

    Box(
        modifier
            .size(coverSize)
            .shadow(
                elevation = if (palette.isNight) 10.dp else 8.dp,
                shape = shape,
                ambientColor = shadowColor,
                spotColor = shadowColor
            )
            .clip(shape)
            .border(0.6.dp, palette.inkBorder, shape)
    ) {
        if (art != null) {
            Image(
                bitmap = art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                colorFilter = colorFilter,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // 无封面占位：古雅孤月青山印
            Canvas(Modifier.fillMaxSize()) {
                val cw = size.width
                val ch = size.height
                drawRect(if (palette.isNight) Color(0xFF1A2C3B) else Color(0xFFDCD3C2))
                drawCircle(
                    color = palette.accentLine.copy(alpha = 0.42f),
                    radius = size.minDimension * 0.26f,
                    center = Offset(cw * 0.56f, ch * 0.44f)
                )
                val hill = Path().apply {
                    moveTo(0f, ch)
                    lineTo(0f, ch * 0.72f)
                    quadraticTo(cw * 0.38f, ch * 0.48f, cw * 0.7f, ch * 0.66f)
                    quadraticTo(cw * 0.88f, ch * 0.74f, cw, ch * 0.60f)
                    lineTo(cw, ch)
                    close()
                }
                drawPath(hill, color = palette.washMid.copy(alpha = 0.78f))
            }
        }
    }
}

/** 朱砂「清音」落款小印：点击轻震并触发收藏/复制当前诗句回调。 */
@Composable
private fun VermilionSeal(
    stamped: Boolean,
    palette: InkPoemPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(if (stamped) -7f else 0f, tween(220), label = "sealRot")
    val scale by animateFloatAsState(if (stamped) 1.08f else 1f, tween(220), label = "sealScale")
    Box(
        modifier = modifier
            .size(22.dp)
            .graphicsLayer {
                rotationZ = rotation
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(4.dp))
            .background(if (stamped) palette.sealRed else Color.Transparent)
            .border(1.2.dp, palette.sealRed, RoundedCornerShape(4.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "清音",
            fontFamily = FontFamily.Serif,
            fontSize = 8.5.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (stamped) Color(0xFFFBF6EC) else palette.sealRed,
            maxLines = 1
        )
    }
}

/** 三种变体各自专属的非呆板书画页眉。 */
@Composable
private fun InkPoemHeader(
    song: Song,
    art: ImageBitmap?,
    variant: InkLyricVariant,
    palette: InkPoemPalette,
    stamped: Boolean,
    isLandscape: Boolean,
    onSealClick: () -> Unit
) {
    if (isLandscape) {
        // 横屏模式保持紧凑单行诗笺题眉，给歌词区留足高度
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FeatheredInkCover(art, palette, 38.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    fontFamily = FontFamily.Serif,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.inkCurrent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    fontFamily = FontFamily.Serif,
                    fontSize = 10.sp,
                    color = palette.inkSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            VermilionSeal(stamped, palette, onSealClick)
        }
        return
    }

    when (variant) {
        InkLyricVariant.SCROLL -> {
            // 4-A 长卷疏朗：左上竖排曲名题跋 + 右上水墨羽化圆窗封面与朱砂印
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    VerticalColophonText(
                        text = song.title,
                        maxChars = 6,
                        color = palette.inkCurrent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    VerticalColophonText(
                        text = song.artist,
                        maxChars = 7,
                        color = palette.inkSub,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Box(Modifier.size(78.dp)) {
                    FeatheredInkCover(art, palette, 70.dp, Modifier.align(Alignment.TopStart))
                    VermilionSeal(
                        stamped = stamped,
                        palette = palette,
                        onClick = onSealClick,
                        modifier = Modifier.align(Alignment.BottomEnd)
                    )
                }
            }
        }

        InkLyricVariant.AXIS -> {
            // 4-B 居中画轴：封面留足顶部呼吸间距，优雅落在乌丝栏内框之中
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 28.dp, end = 28.dp, top = 18.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FeatheredInkCover(art, palette, 64.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = song.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.5.sp,
                        color = palette.inkCurrent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    VermilionSeal(stamped, palette, onSealClick)
                }
                Text(
                    text = song.artist,
                    fontFamily = FontFamily.Serif,
                    fontSize = 10.5.sp,
                    letterSpacing = 1.sp,
                    color = palette.inkSub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        InkLyricVariant.LANDSCAPE -> {
            // 4-C 青绿叠翠：紧凑雅致左上月窗题眉，把最大净空留给云岚之上的歌词与底部墨山
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FeatheredInkCover(art, palette, 46.dp)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        fontFamily = FontFamily.Serif,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = palette.inkCurrent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = song.artist,
                        fontFamily = FontFamily.Serif,
                        fontSize = 10.sp,
                        letterSpacing = 0.8.sp,
                        color = palette.inkSub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                VermilionSeal(stamped, palette, onSealClick)
            }
        }
    }
}

/** 极克制的竖排中文题跋列（英文/长标题智能截取并保持雅致纵排）。 */
@Composable
private fun VerticalColophonText(
    text: String,
    maxChars: Int,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier
) {
    val clean = text.trim()
    val hasCjk = clean.any { ch ->
        val code = ch.code
        code in 0x4E00..0x9FFF || code in 0x3400..0x4DBF || code in 0x3040..0x30FF
    }
    if (!hasCjk) {
        Text(
            text = clean,
            fontFamily = FontFamily.Serif,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier.width(150.dp)
        )
        return
    }
    val glyphs = clean.take(maxChars) + if (clean.length > maxChars) "…" else ""
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        glyphs.forEach { ch ->
            Text(
                text = ch.toString(),
                fontFamily = FontFamily.Serif,
                fontSize = fontSize,
                lineHeight = (fontSize.value + 1.5f).sp,
                fontWeight = fontWeight,
                color = color
            )
        }
    }
}

/**
 * 「宣纸诗笺」同步歌词主体：一屏自然疏朗展示 4~5 句，大字号反差 + 逐字湿墨晕光收锋，
 * 支持 1:1 跟手滚动、惯性回弹、跨行轻震、点句跳转与三种版式状态。
 */
@Composable
internal fun InkPoemSyncedLyrics(
    lines: List<LyricLine>,
    song: Song,
    art: ImageBitmap?,
    variant: InkLyricVariant,
    palette: InkPoemPalette,
    positionMs: Long,
    durationMs: Long,
    timelineOffsetMs: Long,
    isPlaying: Boolean,
    fontSizeSp: Int,
    onSeek: (Long) -> Unit,
    onStampLine: (String) -> Unit,
    onParallaxNudgeChange: (Float) -> Unit = {},
    scrollHaptic: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (lines.isEmpty()) return

    var stamped by remember(song.id) { mutableStateOf(false) }

    key(lines, variant) {
        val smoothPos = rememberSmoothPosition(positionMs, isPlaying, alignmentKey = timelineOffsetMs)
        val nextTimes = remember(lines) { lyricNextTimes(lines.map { it.timeMs }) }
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
                delay(5_000L)
                if (dragging) return@launch
                val target = current.coerceAtLeast(0).toFloat()
                if (abs(target - stage.floatValue) < 0.001f) return@launch
                settleJob[0]?.cancel()
                animateStage(target, tween(420, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)))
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
                animateStage(target, spring(dampingRatio = 0.88f, stiffness = 125f))
            }
        }

        // 将翻动偏移温和传递给 4-C 底部双层墨山，产生微妙的“翻卷视差”
        LaunchedEffect(stage.floatValue, effectiveCurrent, variant) {
            if (variant == InkLyricVariant.LANDSCAPE) {
                val offset = ((stage.floatValue - effectiveCurrent.coerceAtLeast(0)) * 0.25f).coerceIn(-1f, 1f)
                onParallaxNudgeChange(offset)
            } else {
                onParallaxNudgeChange(0f)
            }
        }

        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()

        BoxWithConstraints(modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            val bottomMountainReserve = if (variant == InkLyricVariant.LANDSCAPE && !isLandscape) 104.dp else 0.dp

            Column(Modifier.fillMaxSize()) {
                InkPoemHeader(
                    song = song,
                    art = art,
                    variant = variant,
                    palette = palette,
                    stamped = stamped,
                    isLandscape = isLandscape,
                    onSealClick = {
                        stamped = !stamped
                        hapticTick(context)
                        val curLine = lines.getOrNull(effectiveCurrent.coerceAtLeast(0))?.text?.takeIf { it.isNotBlank() }
                        if (curLine != null) onStampLine(curLine)
                    }
                )

                // 歌词滚动视口：一屏清晰疏朗呈现 4~5 句
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = bottomMountainReserve)
                        .clipToBounds()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.12f to Color.Black,
                                    0.84f to Color.Black,
                                    1f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    val w = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val h = constraints.maxHeight.toFloat().coerceAtLeast(1f)
                    val isCentered = variant == InkLyricVariant.AXIS
                    val horizontalStart = with(density) {
                        when (variant) {
                            InkLyricVariant.SCROLL -> 30.dp.toPx()
                            InkLyricVariant.AXIS -> 26.dp.toPx()
                            InkLyricVariant.LANDSCAPE -> 24.dp.toPx()
                        }
                    }
                    val horizontalEnd = with(density) { 24.dp.toPx() }
                    val textWidth = (w - horizontalStart - horizontalEnd).coerceAtLeast(1f)
                    val textWidthDp = with(density) { textWidth.toDp() }

                    // 严格按用户全局字号比例缩放，同时保持书画级主副反差
                    val fontScale = (fontSizeSp / 18f).coerceIn(0.78f, 1.45f)
                    val baseActiveSp = (if (isLandscape) 22f else 24.5f) * fontScale
                    val longActiveSp = (if (isLandscape) 18.5f else 20.5f) * fontScale
                    val idleSp = (if (isLandscape) 14.5f else 15.5f) * fontScale
                    val transActiveSp = (if (isLandscape) 11f else 12f) * fontScale
                    val transIdleSp = (if (isLandscape) 10.5f else 11f) * fontScale

                    val heights = remember(lines, textWidth, fontScale, density, isLandscape, variant) {
                        lines.map { line ->
                            val isLong = line.text.length >= 16
                            val mainSp = if (isLong) longActiveSp else baseActiveSp
                            val mainStyle = TextStyle(
                                fontFamily = FontFamily.Serif,
                                fontSize = mainSp.sp,
                                lineHeight = (mainSp * 1.48f).sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp
                            )
                            val mainH = if (line.text.isBlank()) {
                                with(density) { 26.dp.toPx() }.toInt()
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
                                        lineHeight = (transActiveSp * 1.5f).sp
                                    ),
                                    constraints = Constraints(maxWidth = textWidth.toInt().coerceAtLeast(1))
                                ).size.height + with(density) { 6.dp.toPx() }.toInt()
                            } ?: 0
                            mainH + transH + with(density) { (if (isLandscape) 18.dp else 26.dp).toPx() }
                        }
                    }

                    val centers = remember(heights, density, isLandscape) {
                        val minSlot = with(density) { (if (isLandscape) 48.dp else 62.dp).toPx() }
                        val gap = with(density) { (if (isLandscape) 10.dp else 16.dp).toPx() }
                        lyricStageCenters(heights, minSlot, gap)
                    }

                    val a = stage.floatValue
                    val anchorCenter = lyricStageAnchor(centers, a)
                    val from = maxOf(0, floor(a).toInt() - 4)
                    val to = minOf(lines.lastIndex, ceil(a).toInt() + 5)

                    Box(
                        Modifier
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
                        val anchorFrac = if (isLandscape) 0.42f else 0.39f
                        for (index in from..to) {
                            key(index) {
                                val line = lines[index]
                                val diff = index - a
                                val absDiff = abs(diff)
                                val t = (1f - absDiff).coerceIn(0f, 1f)
                                val emphasis = t * t * (3f - 2f * t)
                                val edge = (4.5f - absDiff).coerceIn(0f, 1f)
                                val isCurrent = index == effectiveCurrent
                                val isPast = index < effectiveCurrent
                                val isLong = line.text.length >= 16

                                val activeSp = if (isLong) longActiveSp else baseActiveSp
                                // 丝滑缩放代替突兀字号重排，同时保持高锐度
                                val idleScale = (idleSp / activeSp).coerceIn(0.58f, 0.85f)
                                val rowScale = idleScale + (1f - idleScale) * emphasis
                                val yPos = h * anchorFrac + (centers[index] - anchorCenter)

                                val rowColor = when {
                                    isCurrent -> palette.inkCurrent
                                    isPast -> palette.inkPast
                                    else -> lerp(palette.inkUnsung, palette.inkCurrent, emphasis * 0.45f)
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
                                            alpha = edge
                                        }
                                        .zIndex(emphasis + 1f)
                                        .then(
                                            if (edge > 0.05f) Modifier.clickable(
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
                                    // 4-A「长卷疏朗」左侧墨笔细竖标
                                    if (variant == InkLyricVariant.SCROLL && emphasis > 0.04f) {
                                        Box(
                                            Modifier
                                                .align(Alignment.CenterStart)
                                                .graphicsLayer {
                                                    translationX = with(density) { -13.dp.toPx() }
                                                    scaleY = 0.25f + 0.75f * emphasis
                                                    alpha = emphasis * 0.85f
                                                }
                                                .width(2.dp)
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(palette.accentLine)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start
                                    ) {
                                        if (line.text.isBlank()) {
                                            InkInterludeDots(
                                                color = palette.accentLine,
                                                emphasis = emphasis,
                                                isPlaying = isPlaying
                                            )
                                        } else if (isCurrent) {
                                            InkBrushLineText(
                                                line = line,
                                                nextMs = nextTimes[index],
                                                durationMs = durationMs,
                                                smoothPos = smoothPos,
                                                palette = palette,
                                                fontSize = activeSp.sp,
                                                lineHeight = (activeSp * 1.48f).sp,
                                                textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                                            )
                                        } else {
                                            Text(
                                                text = line.text,
                                                fontFamily = FontFamily.Serif,
                                                fontSize = activeSp.sp,
                                                lineHeight = (activeSp * 1.48f).sp,
                                                fontWeight = FontWeight.Normal,
                                                letterSpacing = 0.8.sp,
                                                color = rowColor,
                                                textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                                            )
                                        }

                                        line.translation?.let { tr ->
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = tr,
                                                fontFamily = FontFamily.Serif,
                                                fontSize = (transIdleSp + (transActiveSp - transIdleSp) * emphasis).sp,
                                                lineHeight = (transActiveSp * 1.48f).sp,
                                                color = lerp(palette.inkSubDim, palette.inkSub, emphasis),
                                                textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                                            )
                                        }

                                        // 4-B「居中画轴」当前句底部短横水墨饰线
                                        if (variant == InkLyricVariant.AXIS && emphasis > 0.08f) {
                                            Spacer(Modifier.height(7.dp))
                                            Box(
                                                Modifier
                                                    .width(24.dp)
                                                    .height(1.dp)
                                                    .graphicsLayer {
                                                        scaleX = 0.4f + 0.6f * emphasis
                                                        alpha = emphasis * 0.72f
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

/**
 * 当前句逐字「湿墨晕光 → 干墨收锋」渲染：
 * - 增强型 LRC / YRC 按真实逐字时间轴落墨；
 * - 普通 LRC 按本句进度平滑逐字渗墨，快慢歌自适应。
 */
@Composable
private fun InkBrushLineText(
    line: LyricLine,
    nextMs: Long?,
    durationMs: Long,
    smoothPos: LongState,
    palette: InkPoemPalette,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    textAlign: TextAlign
) {
    val pos = smoothPos.longValue
    val annotated = remember(line, pos, nextMs, durationMs, palette) {
        buildInkBrushText(line, pos, nextMs, durationMs, palette)
    }
    Text(
        text = annotated,
        fontFamily = FontFamily.Serif,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        color = palette.inkUnsung,
        textAlign = textAlign
    )
}

private fun buildInkBrushText(
    line: LyricLine,
    positionMs: Long,
    nextMs: Long?,
    durationMs: Long,
    palette: InkPoemPalette
): AnnotatedString {
    val segments = line.segments
    val builder = AnnotatedString.Builder()

    if (!segments.isNullOrEmpty()) {
        for (k in segments.indices) {
            val seg = segments[k]
            val segStart = seg.timeMs
            val segEnd = (segments.getOrNull(k + 1)?.timeMs ?: (segStart + 450L)).coerceAtLeast(segStart + 1L)
            val txt = seg.text
            if (txt.isEmpty()) continue
            val count = txt.length
            val span = segEnd - segStart
            for (ci in 0 until count) {
                val charStart = segStart + span * ci / count
                val charEnd = segStart + span * (ci + 1) / count
                val charSpan = charEnd - charStart
                val p = if (charSpan <= 0L) {
                    if (positionMs >= charStart) 1f else 0f
                } else {
                    ((positionMs - charStart).toFloat() / charSpan).coerceIn(0f, 1f)
                }
                val eased = p * p * (3f - 2f * p)
                val wetGlow = if (p in 0.05f..0.95f) sin(p * PI.toFloat()) else 0f
                val start = builder.length
                builder.append(txt[ci])
                builder.addStyle(
                    SpanStyle(
                        color = lerp(palette.inkUnsung, palette.inkCurrent, eased),
                        shadow = if (wetGlow > 0.05f) {
                            Shadow(palette.inkBloom.copy(alpha = palette.inkBloom.alpha * wetGlow), Offset.Zero, 12f * wetGlow)
                        } else null
                    ),
                    start,
                    builder.length
                )
            }
        }
        return builder.toAnnotatedString()
    }

    // 普通 LRC：按本句播放进度平滑逐字落笔渗墨
    val text = line.text
    if (text.isEmpty()) return AnnotatedString("")
    val lineProgress = lyricLineProgress(line.timeMs, nextMs, durationMs, positionMs)
    val cursor = lineProgress * (text.length + 1.4f)
    for (i in text.indices) {
        val d = cursor - i
        val p = d.coerceIn(0f, 1f)
        val eased = p * p * (3f - 2f * p)
        // 刚落笔 0..2.2 字范围内带轻微湿墨晕光，随后收锋成干墨
        val wetGlow = when {
            d <= 0f || d >= 2.2f -> 0f
            d < 0.8f -> (d / 0.8f)
            else -> ((2.2f - d) / 1.4f)
        }.coerceIn(0f, 1f)
        val start = builder.length
        builder.append(text[i])
        builder.addStyle(
            SpanStyle(
                color = lerp(palette.inkUnsung, palette.inkCurrent, eased),
                shadow = if (wetGlow > 0.05f) {
                    Shadow(palette.inkBloom.copy(alpha = palette.inkBloom.alpha * wetGlow), Offset.Zero, 11f * wetGlow)
                } else null
            ),
            start,
            builder.length
        )
    }
    return builder.toAnnotatedString()
}

/** 间奏三点呼吸墨点。 */
@Composable
private fun InkInterludeDots(
    color: Color,
    emphasis: Float,
    isPlaying: Boolean
) {
    val motion = rememberInkMotion(isPlaying)
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(24.dp)
    ) {
        val t = motion.floatValue
        repeat(3) { idx ->
            val pulse = 0.5f + 0.5f * sin(t * 2.8f - idx * 0.85f)
            val s = 0.72f + 0.48f * pulse
            Box(
                Modifier
                    .size(5.5.dp)
                    .graphicsLayer {
                        scaleX = s
                        scaleY = s
                        alpha = (0.25f + 0.7f * pulse) * (0.35f + 0.65f * emphasis)
                    }
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

/** 纯文本（无时间戳）歌词的宣纸诗笺呈现。 */
@Composable
internal fun InkPoemPlainLyrics(
    lines: List<String>,
    song: Song,
    art: ImageBitmap?,
    variant: InkLyricVariant,
    palette: InkPoemPalette,
    fontSizeSp: Int,
    onStampLine: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var stamped by remember(song.id) { mutableStateOf(false) }
    val isCentered = variant == InkLyricVariant.AXIS
    val fontScale = (fontSizeSp / 18f).coerceIn(0.78f, 1.45f)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            InkPoemHeader(
                song = song,
                art = art,
                variant = variant,
                palette = palette,
                stamped = stamped,
                isLandscape = isLandscape,
                onSealClick = {
                    stamped = !stamped
                    lines.firstOrNull { it.isNotBlank() }?.let(onStampLine)
                }
            )
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(bottom = if (variant == InkLyricVariant.LANDSCAPE && !isLandscape) 104.dp else 0.dp),
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = if (isCentered) Alignment.CenterHorizontally else Alignment.Start
            ) {
                items(lines) { raw ->
                    if (raw.isBlank()) {
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Text(
                            text = raw,
                            fontFamily = FontFamily.Serif,
                            fontSize = (16.5f * fontScale).sp,
                            lineHeight = (26f * fontScale).sp,
                            letterSpacing = 0.8.sp,
                            color = palette.inkCurrent.copy(alpha = 0.86f),
                            textAlign = if (isCentered) TextAlign.Center else TextAlign.Start
                        )
                    }
                }
            }
        }
    }
}

/** 无歌词时的宣纸诗笺留白态。 */
@Composable
internal fun InkPoemEmptyLyrics(
    song: Song,
    art: ImageBitmap?,
    variant: InkLyricVariant,
    palette: InkPoemPalette,
    onlineEnabled: Boolean,
    onManualSearch: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val isLandscape = maxWidth > maxHeight
        Column(Modifier.fillMaxSize()) {
            InkPoemHeader(
                song = song,
                art = art,
                variant = variant,
                palette = palette,
                stamped = false,
                isLandscape = isLandscape,
                onSealClick = {}
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .padding(bottom = if (variant == InkLyricVariant.LANDSCAPE && !isLandscape) 104.dp else 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "纯音留白 · 暂无歌词",
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp,
                    letterSpacing = 2.sp,
                    color = palette.inkCurrent.copy(alpha = 0.82f)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (onlineEnabled) "未匹配到线上歌词，可手动搜索或导入" else "未在本地找到歌词，可手动搜索或开启在线歌词",
                    fontFamily = FontFamily.Serif,
                    fontSize = 12.sp,
                    color = palette.inkSub,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "寻词 / 导入",
                    fontFamily = FontFamily.Serif,
                    fontSize = 12.sp,
                    letterSpacing = 1.5.sp,
                    color = palette.accentLine,
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .border(1.dp, palette.accentLine.copy(alpha = 0.55f), RoundedCornerShape(99.dp))
                        .clickable(onClick = onManualSearch)
                        .padding(horizontal = 18.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/** 独立动画时钟：播放时柔和推进，暂停时原地静止不回弹。 */
@Composable
private fun rememberInkMotion(isPlaying: Boolean): FloatState {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isPlaying) {
        if (!isPlaying) return@LaunchedEffect
        var prev = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            time.floatValue = (time.floatValue + ((now - prev) / 1_000_000_000f).coerceIn(0f, 0.08f)) % 600f
            prev = now
        }
    }
    return time
}
