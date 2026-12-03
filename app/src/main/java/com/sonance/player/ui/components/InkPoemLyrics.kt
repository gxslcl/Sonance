package com.sonance.player.ui.components

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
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
    val motion = rememberInkMotion(isPlaying = isPlaying, fps = 15)
    val flecks = remember {
        val rng = Random(20260404)
        List(44) {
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

    BoxWithConstraints(modifier.fillMaxSize()) {
        val paperBmp = rememberInkPaperBitmap(
            widthPx = constraints.maxWidth.coerceAtLeast(1),
            heightPx = constraints.maxHeight.coerceAtLeast(1),
            paperTop = palette.paperTop,
            paperMid = palette.paperMid,
            paperBottom = palette.paperBottom,
            isNight = palette.isNight
        )
        // 1A) 静态宣纸 / 磁青底色与横纵纤维（与列表/播放/律动柱共享后台烘焙位图，滑页首帧 0ms 零卡顿）
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val w = size.width.toInt().coerceAtLeast(1)
            val h = size.height.toInt().coerceAtLeast(1)
            if (paperBmp != null) {
                drawImage(
                    image = paperBmp,
                    dstSize = androidx.compose.ui.unit.IntSize(w, h),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
                )
            } else {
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
            }
        }

        // 1B) 夜间磁青纸细碎洒金微闪（独立于静态纸底，仅夜间组合，22fps 节流）
        if (palette.isNight) {
            Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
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

        // 4) 偶发氛围彩蛋（日间飞鸟掠山 / 夜间暗金流星）
        InkAmbientEasterEgg(
            isNight = palette.isNight,
            isPlaying = isPlaying,
            accentColor = palette.accentLine,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/** 4-A / 4-B 底部三层活水水墨远山呼吸。 */
@Composable
private fun InkWaveMountainsFooter(
    palette: InkPoemPalette,
    motion: FloatState,
    modifier: Modifier = Modifier
) {
    // 预分配复用 Path + 独立 graphicsLayer，彻底消除每帧 GC 与同层重录扩散
    val wavePaths = remember { List(3) { Path() } }
    Canvas(modifier.graphicsLayer().clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val t = motion.floatValue
        val colors = arrayOf(palette.washFar, palette.washMid, palette.washNear)
        val alphas = if (palette.isNight) floatArrayOf(0.42f, 0.54f, 0.70f) else floatArrayOf(0.22f, 0.30f, 0.40f)
        val bases = floatArrayOf(h * 0.44f, h * 0.60f, h * 0.76f)
        val amps = floatArrayOf(18.dp.toPx(), 14.dp.toPx(), 11.dp.toPx())
        val freqs = floatArrayOf(0.0085f, 0.0115f, 0.0145f)
        val speeds = floatArrayOf(0.20f, -0.16f, 0.12f)
        val step = (w / 38f).coerceAtLeast(10f)
        for (idx in 0..2) {
            val base = bases[idx]
            val amp = amps[idx]
            val freq = freqs[idx]
            val speed = speeds[idx]
            val breathe = 1f + 0.16f * sin(t * 1.15f + idx)
            val path = wavePaths[idx]
            path.reset()
            path.moveTo(0f, h)
            var x = 0f
            while (x <= w + step) {
                val clampedX = x.coerceAtMost(w)
                val y = base -
                    sin(clampedX * freq + t * speed + idx * 1.7f) * amp * breathe -
                    cos(clampedX * freq * 0.55f - t * speed * 0.5f) * (amp * 0.48f)
                path.lineTo(clampedX, y)
                x += step
            }
            path.lineTo(w, h)
            path.close()
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(colors[idx].copy(alpha = alphas[idx]), Color.Transparent),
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
    val farPath = remember { Path() }
    val nearPath = remember { Path() }
    val ridgePath = remember { Path() }
    val lowerRoofPath = remember { Path() }
    val upperRoofPath = remember { Path() }
    val branchPath = remember { Path() }
    Canvas(modifier.graphicsLayer().clipToBounds().clearAndSetSemantics { }) {
        val w = size.width
        val h = size.height
        val t = motion.floatValue
        val autoSway = sin(t * 0.48f) * 8.dp.toPx()
        val nudge = (parallaxNudge * 14.dp.toPx()).coerceIn(-18.dp.toPx(), 18.dp.toPx())
        val farShiftX = -autoSway * 0.45f - nudge * 0.35f
        val nearShiftX = autoSway + nudge

        // 远山层
        translate(left = farShiftX) {
            farPath.reset()
            farPath.moveTo(-w * 0.08f, h)
            farPath.lineTo(-w * 0.08f, h * 0.54f)
            farPath.quadraticTo(w * 0.18f, h * 0.18f, w * 0.42f, h * 0.42f)
            farPath.quadraticTo(w * 0.68f, h * 0.62f, w * 0.86f, h * 0.32f)
            farPath.quadraticTo(w * 0.98f, h * 0.22f, w * 1.08f, h * 0.48f)
            farPath.lineTo(w * 1.08f, h)
            farPath.close()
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
            nearPath.reset()
            nearPath.moveTo(-w * 0.08f, h)
            nearPath.lineTo(-w * 0.08f, h * 0.78f)
            nearPath.quadraticTo(w * 0.20f, h * 0.56f, w * 0.44f, h * 0.68f)
            nearPath.quadraticTo(w * 0.68f, h * 0.48f, w * 0.90f, h * 0.63f)
            nearPath.lineTo(w * 1.08f, h * 0.72f)
            nearPath.lineTo(w * 1.08f, h)
            nearPath.close()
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
            ridgePath.reset()
            ridgePath.moveTo(w * 0.44f, h * 0.68f)
            ridgePath.quadraticTo(w * 0.68f, h * 0.48f, w * 0.90f, h * 0.63f)
            drawPath(ridgePath, color = palette.mountainRim.copy(alpha = 0.45f), style = Stroke(width = 1.2.dp.toPx()))

            // 右侧小飞檐亭
            val px = w * 0.73f
            val py = h * 0.53f
            val u = h / 225f
            lowerRoofPath.reset()
            lowerRoofPath.moveTo(px - 22f * u, py - 4f * u)
            lowerRoofPath.quadraticTo(px, py - 18f * u, px + 22f * u, py - 4f * u)
            lowerRoofPath.lineTo(px + 15f * u, py + 1f * u)
            lowerRoofPath.lineTo(px - 15f * u, py + 1f * u)
            lowerRoofPath.close()
            upperRoofPath.reset()
            upperRoofPath.moveTo(px - 14f * u, py - 15f * u)
            upperRoofPath.quadraticTo(px, py - 26f * u, px + 14f * u, py - 15f * u)
            upperRoofPath.close()
            drawPath(lowerRoofPath, color = palette.washNear)
            drawPath(lowerRoofPath, color = palette.mountainRim.copy(alpha = 0.42f), style = Stroke(width = 0.8.dp.toPx()))
            drawPath(upperRoofPath, color = palette.washNear)
            drawPath(upperRoofPath, color = palette.mountainRim.copy(alpha = 0.48f), style = Stroke(width = 0.8.dp.toPx()))
            drawRect(palette.washNear, Offset(px - 9f * u, py), Size(3f * u, 16f * u))
            drawRect(palette.washNear, Offset(px + 6f * u, py), Size(3f * u, 16f * u))

            // 左侧一枝探松
            branchPath.reset()
            branchPath.moveTo(w * 0.04f, h * 0.72f)
            branchPath.quadraticTo(w * 0.12f, h * 0.58f, w * 0.18f, h * 0.56f)
            drawPath(branchPath, color = palette.washNear, style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round))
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

/** 朱砂「清音」落款小印：短按复制当前诗句，长按生成高清竖版「一纸诗笺」水墨明信片存入相册。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VermilionSeal(
    stamped: Boolean,
    palette: InkPoemPalette,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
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
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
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
    onSealClick: () -> Unit,
    onSealLongClick: () -> Unit = {}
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
            VermilionSeal(stamped, palette, onSealClick, onSealLongClick)
        }
        return
    }

    when (variant) {
        InkLyricVariant.SCROLL -> {
            // 4-A 长卷疏朗：左上竖排曲名题跋 + 右上圆角封面与朱砂印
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
                        onLongClick = onSealLongClick,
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
                    VermilionSeal(stamped, palette, onSealClick, onSealLongClick)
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
            // 4-C 青绿叠翠：紧凑雅致左上题眉，把最大净空留给云岚之上的歌词与底部墨山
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
                VermilionSeal(stamped, palette, onSealClick, onSealLongClick)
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
    positionMs: Long = 0L,
    durationMs: Long,
    timelineOffsetMs: Long,
    isPlaying: Boolean,
    fontSizeSp: Int,
    onSeek: (Long) -> Unit,
    onStampLine: (String) -> Unit,
    onExportPostcard: (lyricText: String, translation: String?) -> Unit = { _, _ -> },
    onParallaxNudgeChange: (Float) -> Unit = {},
    scrollHaptic: Boolean = true,
    modifier: Modifier = Modifier,
    positionMsProvider: (() -> Long)? = null
) {
    if (lines.isEmpty()) return

    var stamped by remember(song.id) { mutableStateOf(false) }

    key(lines, variant) {
        val hasKaraoke = remember(lines) { lines.any { !it.segments.isNullOrEmpty() } }
        val smoothPos = if (positionMsProvider != null) {
            rememberSmoothPositionProvider(
                positionMsProvider = positionMsProvider,
                isPlaying = isPlaying,
                alignmentKey = timelineOffsetMs,
                stepMs = if (hasKaraoke) 33L else 45L
            )
        } else {
            rememberSmoothPosition(
                positionMs = positionMs,
                isPlaying = isPlaying,
                alignmentKey = timelineOffsetMs,
                stepMs = if (hasKaraoke) 33L else 45L
            )
        }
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
                    },
                    onSealLongClick = {
                        stamped = true
                        hapticTick(context)
                        val cur = lines.getOrNull(effectiveCurrent.coerceAtLeast(0))
                        val lyricText = cur?.text?.takeIf { it.isNotBlank() }
                            ?: lines.firstOrNull { it.text.isNotBlank() }?.text
                            ?: song.title
                        onExportPostcard(lyricText, cur?.translation)
                    }
                )

                // 歌词滚动视口：一屏清晰疏朗呈现 4~5 句；
                // 不叠不透明纸底遮罩（避免把底层远山横切出一条水平分割线），也不开离屏 FBO，
                // 改为按每行纵向坐标 yPos 平滑衰减自身 alpha，歌词自然淡入淡出且远山通透无断层。
                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = bottomMountainReserve)
                        .clipToBounds()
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
                                val yFrac = yPos / h
                                val topFadeRaw = ((yFrac - 0.03f) / 0.14f).coerceIn(0f, 1f)
                                val bottomFadeRaw = ((0.96f - yFrac) / 0.22f).coerceIn(0f, 1f)
                                val topFade = topFadeRaw * topFadeRaw * (3f - 2f * topFadeRaw)
                                val bottomFade = bottomFadeRaw * bottomFadeRaw * (3f - 2f * bottomFadeRaw)
                                val rowAlpha = edge * topFade * bottomFade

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
internal fun InkBrushLineText(
    line: LyricLine,
    nextMs: Long?,
    durationMs: Long,
    smoothPos: LongState,
    palette: InkPoemPalette,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    textAlign: TextAlign,
    enableWetShadow: Boolean = true
) {
    val pos = smoothPos.longValue
    val annotated = remember(line, pos, nextMs, durationMs, palette, enableWetShadow) {
        buildInkBrushText(line, pos, nextMs, durationMs, palette, enableWetShadow)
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
    palette: InkPoemPalette,
    enableWetShadow: Boolean = true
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
                        shadow = if (enableWetShadow && wetGlow > 0.05f) {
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
                shadow = if (enableWetShadow && wetGlow > 0.05f) {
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
    onExportPostcard: (lyricText: String, translation: String?) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    var stamped by remember(song.id) { mutableStateOf(false) }
    val context = LocalContext.current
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
                    hapticTick(context)
                    lines.firstOrNull { it.isNotBlank() }?.let(onStampLine)
                },
                onSealLongClick = {
                    stamped = true
                    hapticTick(context)
                    val first = lines.firstOrNull { it.isNotBlank() } ?: song.title
                    onExportPostcard(first, null)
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
                val ctx = LocalContext.current
                val needAllFilesForSidecar = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
                    song.isLocal &&
                    !com.sonance.player.data.SidecarAssetResolver.hasAllFilesAccess()
                Text(
                    text = when {
                        needAllFilesForSidecar -> "未读到内嵌歌词；若同文件夹有 .lrc 文件，开启文件权限即可自动匹配"
                        onlineEnabled -> "未匹配到线上歌词，可手动搜索或导入"
                        else -> "未在本地找到歌词，可手动搜索或开启在线歌词"
                    },
                    fontFamily = FontFamily.Serif,
                    fontSize = 12.sp,
                    color = palette.inkSub,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                    if (needAllFilesForSidecar) {
                        Text(
                            text = "授权读同目录歌词",
                            fontFamily = FontFamily.Serif,
                            fontSize = 12.sp,
                            letterSpacing = 1.2.sp,
                            color = palette.inkSub,
                            modifier = Modifier
                                .clip(RoundedCornerShape(99.dp))
                                .border(1.dp, palette.inkBorder, RoundedCornerShape(99.dp))
                                .clickable {
                                    runCatching {
                                        ctx.startActivity(
                                            com.sonance.player.data.SidecarAssetResolver.createAllFilesAccessIntent(ctx)
                                        )
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 列表主界面专用的低功耗宣纸 / 磁青洒金背景：
 * - 静态宣纸底色与纤维独立分层（0fps 零重绘），彻底消除发热耗电；
 * - 顶部天头浅岚与底部淡远山随当前曲目封面色做一次性 480ms 温和矿物色过渡，过渡完毕即归 0fps 静止；
 * - 夜间洒金仅以 12fps 超低频柔闪且随前后台生命周期自动休眠，释放系统 LTPO 省电。
 */
@Composable
fun InkShellBackdrop(
    isNight: Boolean,
    isPlaying: Boolean,
    accentSeed: Color? = null,
    modifier: Modifier = Modifier
) {
    val defaultMist = if (isNight) Color(0xFF3E6476) else Color(0xFF7D938B)
    val defaultFar = if (isNight) Color(0xFF2B4A58) else Color(0xFF8A9E96)
    val defaultNear = if (isNight) Color(0xFF1D3542) else Color(0xFF6B8179)

    val targetMist = remember(isNight, accentSeed) {
        if (accentSeed == null) defaultMist
        else lerp(defaultMist, accentSeed, if (isNight) 0.28f else 0.24f)
    }
    val targetFar = remember(isNight, accentSeed) {
        if (accentSeed == null) defaultFar
        else lerp(defaultFar, accentSeed, if (isNight) 0.26f else 0.22f)
    }
    val targetNear = remember(isNight, accentSeed) {
        if (accentSeed == null) defaultNear
        else lerp(defaultNear, accentSeed, if (isNight) 0.24f else 0.20f)
    }

    val colorSpec = remember { tween<Color>(480, easing = androidx.compose.animation.core.FastOutSlowInEasing) }
    // 不在组合期解包动画色，全部下沉至 Canvas 绘制期读取，切歌 480ms 内零重组
    val animMistState = androidx.compose.animation.animateColorAsState(targetMist, colorSpec, label = "shellInkMist")
    val animFarState = androidx.compose.animation.animateColorAsState(targetFar, colorSpec, label = "shellInkFar")
    val animNearState = androidx.compose.animation.animateColorAsState(targetNear, colorSpec, label = "shellInkNear")
    val mtnPaths = remember { List(2) { Path() } }
    val paperTop = if (!isNight) Color(0xFFFCF8F0) else Color(0xFF182734)
    val paperMid = if (!isNight) Color(0xFFF3EBDD) else Color(0xFF0E1822)
    val paperBottom = if (!isNight) Color(0xFFE7DCC8) else Color(0xFF080F16)

    BoxWithConstraints(modifier.fillMaxSize()) {
        val paperBmp = rememberInkPaperBitmap(
            widthPx = constraints.maxWidth.coerceAtLeast(1),
            heightPx = constraints.maxHeight.coerceAtLeast(1),
            paperTop = paperTop,
            paperMid = paperMid,
            paperBottom = paperBottom,
            isNight = isNight
        )
        // 1) 静态宣纸底色与横纵纤维（全应用共享后台烘焙位图：首帧 0ms 零主线程卡顿 + 0fps 零重绘）
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val w = size.width.toInt().coerceAtLeast(1)
            val h = size.height.toInt().coerceAtLeast(1)
            if (paperBmp != null) {
                drawImage(
                    image = paperBmp,
                    dstSize = androidx.compose.ui.unit.IntSize(w, h),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.Low
                )
            } else {
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to paperTop,
                            0.58f to paperMid,
                            1.0f to paperBottom
                        ),
                        center = Offset(size.width * 0.78f, size.height * 0.12f),
                        radius = maxOf(size.width, size.height) * 1.05f
                    )
                )
            }
        }

        // 2) 天头浅岚 + 底部淡远山（仅切歌 480ms 矿物色渐染时绘制期更新，零重组）
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            val animMist = animMistState.value
            val animFar = animFarState.value
            val animNear = animNearState.value
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to animMist.copy(alpha = if (isNight) 0.24f else 0.11f),
                        0.12f to animMist.copy(alpha = if (isNight) 0.10f else 0.045f),
                        0.26f to Color.Transparent
                    ),
                    startY = 0f,
                    endY = size.height * 0.26f
                )
            )
            val mtnH = (size.height * 0.15f).coerceIn(88.dp.toPx(), 132.dp.toPx())
            val mtnTop = size.height - mtnH
            val w = size.width
            val cols = arrayOf(animFar, animNear)
            val alphas = if (isNight) floatArrayOf(0.22f, 0.30f) else floatArrayOf(0.10f, 0.15f)
            val bases = floatArrayOf(mtnTop + mtnH * 0.36f, mtnTop + mtnH * 0.66f)
            val amps = floatArrayOf(11.dp.toPx(), 8.dp.toPx())
            val freqs = floatArrayOf(0.0085f, 0.012f)
            val step = (w / 32f).coerceAtLeast(12f)
            for (idx in 0..1) {
                val path = mtnPaths[idx]
                path.reset()
                path.moveTo(0f, size.height)
                var mx = 0f
                while (mx <= w + step) {
                    val cx = mx.coerceAtMost(w)
                    val py = bases[idx] -
                        sin(cx * freqs[idx] + idx * 1.9f) * amps[idx] -
                        cos(cx * freqs[idx] * 0.5f) * (amps[idx] * 0.42f)
                    path.lineTo(cx, py)
                    mx += step
                }
                path.lineTo(w, size.height)
                path.close()
                drawPath(
                    path = path,
                    brush = Brush.verticalGradient(
                        colors = listOf(cols[idx].copy(alpha = alphas[idx]), Color.Transparent),
                        startY = (bases[idx] - amps[idx] * 1.4f).coerceAtLeast(0f),
                        endY = size.height
                    )
                )
            }
        }

        // 3) 夜间细碎洒金微闪（仅夜间组合，超低频 12fps，日间零开销）
        if (isNight) {
            val fleckMotion = rememberInkMotion(isPlaying = isPlaying, fps = 12)
            val flecks = remember {
                val rng = Random(20260505)
                List(34) {
                    GoldFleck(
                        x = rng.nextFloat(),
                        y = rng.nextFloat(),
                        sizeDp = 0.9f + rng.nextFloat() * 1.7f,
                        phase = rng.nextFloat() * (PI.toFloat() * 2f),
                        speed = 0.6f + rng.nextFloat() * 1.2f,
                        rotationDeg = rng.nextFloat() * 180f
                    )
                }
            }
            Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
                val t = fleckMotion.floatValue
                for (f in flecks) {
                    val alpha = 0.10f + 0.24f * (0.5f + 0.5f * sin(t * f.speed + f.phase))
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
    }
}

/**
 * 偶发氛围彩蛋（按需唤醒零空转）：
 * - 等待期深度 delay 休眠、不进入绘制（0 CPU/GPU）；
 * - 仅在掠过窗口内短暂唤醒绘制：日间水墨飞燕（7.5s）/ 夜间暗金流星（1.9s）。
 */
@Composable
internal fun InkAmbientEasterEgg(
    isNight: Boolean,
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val progress = remember { mutableFloatStateOf(-1f) }
    val flapPhase = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, isNight, isResumed) {
        progress.floatValue = -1f
        if (!isPlaying || !isResumed) return@LaunchedEffect
        val durationSec = if (!isNight) 7.5f else 1.9f
        // 首轮稍早出现（14s），之后每 32s 深度休眠一次
        var waitMs = 14_000L
        while (true) {
            delay(waitMs)
            waitMs = 32_000L
            var elapsed = 0f
            var prev = withFrameNanos { it }
            var lastEmitNs = prev
            progress.floatValue = 0f
            while (elapsed < durationSec) {
                val now = withFrameNanos { it }
                if (now - lastEmitNs < 33_000_000L) continue // ~30fps 足够顺滑
                val dt = ((now - prev) / 1_000_000_000f).coerceIn(0f, 0.1f)
                prev = now
                lastEmitNs = now
                elapsed += dt
                progress.floatValue = (elapsed / durationSec).coerceIn(0f, 1f)
                flapPhase.floatValue = elapsed
            }
            progress.floatValue = -1f
        }
    }

    // 休眠期完全不挂载 Canvas，真正 0 重绘
    if (progress.floatValue < 0f) return

    val birdPath = remember { Path() }
    Canvas(modifier.fillMaxSize().clearAndSetSemantics { }) {
        val p = progress.floatValue
        if (p < 0f || p > 1f) return@Canvas
        val fade = sin(p * PI.toFloat()).coerceIn(0f, 1f)
        if (!isNight) {
            val ink = Color(0xFF2B241E).copy(alpha = 0.34f * fade)
            val baseX = -30.dp.toPx() + (size.width + 90.dp.toPx()) * p
            val baseY = size.height * 0.22f - size.height * 0.06f * p + sin(p * PI.toFloat() * 2f) * 8.dp.toPx()
            val stroke = Stroke(width = 1.3.dp.toPx(), cap = StrokeCap.Round)
            val dxArr = floatArrayOf(0f, -22.dp.toPx(), -42.dp.toPx())
            val dyArr = floatArrayOf(0f, 10.dp.toPx(), -6.dp.toPx())
            val scArr = floatArrayOf(1.0f, 0.78f, 0.66f)
            val phase = flapPhase.floatValue
            for (idx in 0..2) {
                val sc = scArr[idx]
                val cx = baseX + dxArr[idx]
                val cy = baseY + dyArr[idx]
                val span = 8.5.dp.toPx() * sc
                val flap = sin(phase * 5.8f + idx * 1.1f) * 3.2.dp.toPx() * sc
                birdPath.reset()
                birdPath.moveTo(cx - span, cy - flap)
                birdPath.quadraticTo(cx - span * 0.45f, cy - 3.5.dp.toPx() * sc, cx, cy)
                birdPath.quadraticTo(cx + span * 0.45f, cy - 3.5.dp.toPx() * sc, cx + span, cy - flap)
                drawPath(birdPath, color = ink, style = stroke)
            }
        } else {
            val headX = size.width * (0.15f + 0.68f * p)
            val headY = size.height * (0.13f + 0.14f * p)
            val tailLen = 58.dp.toPx()
            val tailX = headX - tailLen * 0.92f
            val tailY = headY - tailLen * 0.36f
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, accentColor.copy(alpha = 0.72f * fade)),
                    start = Offset(tailX, tailY),
                    end = Offset(headX, headY)
                ),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color(0xFFFFF4D6).copy(alpha = 0.85f * fade),
                radius = 1.8.dp.toPx(),
                center = Offset(headX, headY)
            )
        }
    }
}

/**
 * 惯性节流动画时钟（风停入画 + 低功耗生命周期感知）：
 * - 按目标帧率 [fps]（默认 22fps，约 45ms/帧）步进，释放系统 LTPO 动态刷新率、显著降低发热；
 * - 绑定前后台生命周期：锁屏或退后台立刻 0fps 休眠；
 * - 暂停时在约 0.8 秒内带着惯性缓缓归于静止。
 */
@Composable
internal fun rememberInkMotion(isPlaying: Boolean, fps: Int = 22): FloatState {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val time = remember { mutableFloatStateOf(0f) }
    val velocity = remember { mutableFloatStateOf(if (isPlaying) 1f else 0f) }
    val stepMs = (1000L / fps.coerceIn(8, 60)).coerceAtLeast(16L)

    LaunchedEffect(isPlaying, isResumed, stepMs) {
        if (!isResumed) return@LaunchedEffect
        var prevMs = android.os.SystemClock.uptimeMillis()
        while (true) {
            delay(stepMs)
            val nowMs = android.os.SystemClock.uptimeMillis()
            val dt = ((nowMs - prevMs) / 1000f).coerceIn(0f, 0.12f)
            prevMs = nowMs
            val targetV = if (isPlaying) 1f else 0f
            val rate = if (isPlaying) 2.2f else 1.35f
            val v = velocity.floatValue + (targetV - velocity.floatValue) * (dt * rate).coerceAtMost(1f)
            velocity.floatValue = if (!isPlaying && v < 0.01f) 0f else v
            if (velocity.floatValue > 0f) {
                time.floatValue = (time.floatValue + dt * velocity.floatValue) % 600f
            } else if (!isPlaying) {
                break
            }
        }
    }
    return time
}

private data class InkPaperCacheKey(
    val bw: Int,
    val bh: Int,
    val densityKey: Int,
    val topArgb: Int,
    val midArgb: Int,
    val bottomArgb: Int,
    val isNight: Boolean
)

private val inkPaperBitmapCache = android.util.LruCache<InkPaperCacheKey, ImageBitmap>(2)

internal fun clearInkPaperBitmapCache() = synchronized(inkPaperBitmapCache) {
    inkPaperBitmapCache.evictAll()
}

private fun buildInkPaperKey(
    widthPx: Int,
    heightPx: Int,
    density: Float,
    paperTop: Color,
    paperMid: Color,
    paperBottom: Color,
    isNight: Boolean
): InkPaperCacheKey {
    val safeW = widthPx.coerceAtLeast(1)
    val safeH = heightPx.coerceAtLeast(1)
    val maxDim = maxOf(safeW, safeH)
    val scale = (960f / maxDim).coerceIn(0.42f, 0.60f)
    val bw = (safeW * scale).toInt().coerceIn(64, 720)
    val bh = (safeH * scale).toInt().coerceIn(64, 1280)
    return InkPaperCacheKey(
        bw = bw,
        bh = bh,
        densityKey = (density * 10f).toInt(),
        topArgb = paperTop.toArgb(),
        midArgb = paperMid.toArgb(),
        bottomArgb = paperBottom.toArgb(),
        isNight = isNight
    )
}

/**
 * 统一且非阻塞的宣纸 / 磁青底纹缓存：
 * - 列表页、播放主界面、全屏歌词、律动柱 4 个页面共享同一份缓存键，切页滑屏时 0ms 直接命中；
 * - 未命中时绝不在主线程同步分配位图或画 300 条细线，而是先以 0.1ms 渐变首帧兜底，
 *   并在 Dispatchers.Default 后台线程烘焙完毕后自动切入缓存位图。
 */
@Composable
internal fun rememberInkPaperBitmap(
    widthPx: Int,
    heightPx: Int,
    paperTop: Color,
    paperMid: Color,
    paperBottom: Color,
    isNight: Boolean
): ImageBitmap? {
    val density = LocalDensity.current.density
    val key = remember(widthPx, heightPx, density, paperTop, paperMid, paperBottom, isNight) {
        buildInkPaperKey(widthPx, heightPx, density, paperTop, paperMid, paperBottom, isNight)
    }
    var bmp by remember(key) {
        mutableStateOf(synchronized(inkPaperBitmapCache) { inkPaperBitmapCache.get(key) })
    }
    LaunchedEffect(key) {
        if (bmp != null) return@LaunchedEffect
        val baked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            bakeInkPaperBitmap(key, widthPx, heightPx, density, paperTop, paperMid, paperBottom, isNight)
        }
        bmp = baked
    }
    return bmp
}

private fun bakeInkPaperBitmap(
    key: InkPaperCacheKey,
    widthPx: Int,
    heightPx: Int,
    density: Float,
    paperTop: Color,
    paperMid: Color,
    paperBottom: Color,
    isNight: Boolean
): ImageBitmap {
    synchronized(inkPaperBitmapCache) {
        inkPaperBitmapCache.get(key)?.let { return it }
    }
    val safeW = widthPx.coerceAtLeast(1)
    val safeH = heightPx.coerceAtLeast(1)
    val scale = (960f / maxOf(safeW, safeH)).coerceIn(0.42f, 0.60f)
    val bw = key.bw
    val bh = key.bh

    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val wf = bw.toFloat()
    val hf = bh.toFloat()

    // 1) 宣纸 / 磁青径向渐染底色
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            wf * 0.78f,
            hf * 0.12f,
            maxOf(wf, hf) * 1.05f,
            intArrayOf(paperTop.toArgb(), paperMid.toArgb(), paperBottom.toArgb()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    c.drawRect(0f, 0f, wf, hf, bgPaint)

    // 2) 细密宣纸横纵纤维
    val fiberColor = if (isNight) {
        Color(0xFFD8C49E).copy(alpha = 0.021f)
    } else {
        Color(0xFF826E52).copy(alpha = 0.031f)
    }
    val strokePx = maxOf(0.8f, 0.6f * density * scale)
    val hPaint = Paint().apply {
        color = fiberColor.toArgb()
        strokeWidth = strokePx
    }
    val stepY = maxOf(2.5f, 6f * density * scale)
    var y = 0f
    while (y < hf) {
        c.drawLine(0f, y, wf, y, hPaint)
        y += stepY
    }
    val vPaint = Paint().apply {
        color = fiberColor.copy(alpha = fiberColor.alpha * 0.68f).toArgb()
        strokeWidth = strokePx
    }
    val stepX = maxOf(4f, 10f * density * scale)
    var x = 0f
    while (x < wf) {
        c.drawLine(x, 0f, x, hf, vPaint)
        x += stepX
    }

    val imageBitmap = bmp.asImageBitmap()
    synchronized(inkPaperBitmapCache) {
        inkPaperBitmapCache.put(key, imageBitmap)
    }
    return imageBitmap
}

/**
 * 「一纸诗笺」水墨歌词明信片彩蛋：
 * 离屏渲染 1080×1920 高清生宣 / 磁青洒金竖版明信片（含装裱封面、乌丝栏内框、当前诗句与译文、
 * 曲名歌手、时辰微意、朱砂「清音」落款与底部活水远山），写入系统相册 Pictures/Sonance。
 */
internal fun saveInkLyricPostcard(
    context: Context,
    song: Song,
    art: ImageBitmap?,
    lyricText: String,
    translation: String?,
    palette: InkPoemPalette
): Boolean {
    val w = 1080
    val h = 1920
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)

    // 1. 宣纸 / 磁青底色
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            w * 0.78f, h * 0.14f, h * 1.05f,
            intArrayOf(palette.paperTop.toArgb(), palette.paperMid.toArgb(), palette.paperBottom.toArgb()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

    // 纸纤维 + 夜间洒金箔
    val grainPaint = Paint().apply {
        color = if (palette.isNight) 0x0AD8C49E else 0x0E826E52
        strokeWidth = 1.2f
    }
    var gy = 0f
    while (gy < h) {
        c.drawLine(0f, gy, w.toFloat(), gy, grainPaint)
        gy += 14f
    }
    if (palette.isNight) {
        val rng = Random(song.id xor lyricText.hashCode().toLong())
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x5CEEC67A }
        repeat(64) {
            val gx = rng.nextFloat() * w
            val gy2 = rng.nextFloat() * h
            val gs = 2.5f + rng.nextFloat() * 5.5f
            c.save()
            c.rotate(rng.nextFloat() * 180f, gx, gy2)
            c.drawRect(gx - gs / 2f, gy2 - gs * 0.4f, gx + gs / 2f, gy2 + gs * 0.4f, goldPaint)
            c.restore()
        }
    }

    // 2. 底部三层水墨远山
    val mtnColors = listOf(palette.washFar, palette.washMid, palette.washNear)
    val mtnAlphas = if (palette.isNight) floatArrayOf(0.38f, 0.50f, 0.65f) else floatArrayOf(0.20f, 0.28f, 0.38f)
    val mtnBases = floatArrayOf(h * 0.80f, h * 0.855f, h * 0.905f)
    mtnColors.forEachIndexed { idx, col ->
        val p = AndroidPath().apply {
            moveTo(0f, h.toFloat())
            var x = 0f
            while (x <= w + 24f) {
                val cx = x.coerceAtMost(w.toFloat())
                val y = mtnBases[idx] - sin(cx * (0.0042f + idx * 0.0014f) + idx * 1.8f) * (44f - idx * 9f)
                lineTo(cx, y)
                x += 24f
            }
            lineTo(w.toFloat(), h.toFloat())
            close()
        }
        val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, mtnBases[idx] - 70f, 0f, h.toFloat(),
                col.copy(alpha = mtnAlphas[idx]).toArgb(),
                AndroidColor.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
        c.drawPath(p, mp)
    }

    // 3. 乌丝栏极细装帧框
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        color = palette.inkBorder.toArgb()
    }
    c.drawRoundRect(RectF(64f, 84f, w - 64f, h - 84f), 42f, 42f, borderPaint)

    // 4. 装裱圆角封面画芯
    val coverSize = 520f
    val coverLeft = (w - coverSize) / 2f
    val coverTop = 220f
    val matRect = RectF(coverLeft - 18f, coverTop - 18f, coverLeft + coverSize + 18f, coverTop + coverSize + 18f)
    val matPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (palette.isNight) 0xD814212E.toInt() else 0xEAFCF8F0.toInt()
        setShadowLayer(36f, 0f, 18f, if (palette.isNight) 0x80000000.toInt() else 0x383E3022)
    }
    c.drawRoundRect(matRect, 44f, 44f, matPaint)
    c.drawRoundRect(matRect, 44f, 44f, borderPaint)

    val artRect = RectF(coverLeft, coverTop, coverLeft + coverSize, coverTop + coverSize)
    val clipPath = AndroidPath().apply { addRoundRect(artRect, 32f, 32f, AndroidPath.Direction.CW) }
    c.save()
    c.clipPath(clipPath)
    val androidArt = art?.asAndroidBitmap()
    if (androidArt != null && !androidArt.isRecycled) {
        val scale = maxOf(coverSize / androidArt.width.coerceAtLeast(1), coverSize / androidArt.height.coerceAtLeast(1))
        val dw = androidArt.width * scale
        val dh = androidArt.height * scale
        val dst = RectF(
            coverLeft + (coverSize - dw) / 2f,
            coverTop + (coverSize - dh) / 2f,
            coverLeft + (coverSize + dw) / 2f,
            coverTop + (coverSize + dh) / 2f
        )
        c.drawBitmap(androidArt, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    } else {
        val phBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (palette.isNight) 0xFF1A2C3B.toInt() else 0xFFDCD3C2.toInt()
        }
        c.drawRect(artRect, phBg)
        val moon = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.accentLine.copy(alpha = 0.42f).toArgb() }
        c.drawCircle(coverLeft + coverSize * 0.58f, coverTop + coverSize * 0.42f, coverSize * 0.2f, moon)
    }
    c.restore()

    // 5. 核心诗句与译文（自动换行居中）
    val maxTextW = w - 220
    val mainPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.inkCurrent.toArgb()
        textSize = if (lyricText.length >= 16) 54f else 64f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        letterSpacing = 0.08f
    }
    val mainLayout = StaticLayout.Builder.obtain(lyricText, 0, lyricText.length, mainPaint, maxTextW)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setLineSpacing(18f, 1f)
        .build()
    val lyricTop = 890f
    c.save()
    c.translate((w - maxTextW) / 2f, lyricTop)
    mainLayout.draw(c)
    c.restore()

    var cursorY = lyricTop + mainLayout.height + 34f
    if (!translation.isNullOrBlank()) {
        val transPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.inkSub.toArgb()
            textSize = 32f
            typeface = Typeface.SERIF
        }
        val transLayout = StaticLayout.Builder.obtain(translation, 0, translation.length, transPaint, maxTextW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(10f, 1f)
            .build()
        c.save()
        c.translate((w - maxTextW) / 2f, cursorY)
        transLayout.draw(c)
        c.restore()
        cursorY += transLayout.height + 44f
    }

    // 短横饰线
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.accentLine.toArgb()
        strokeWidth = 3f
    }
    c.drawLine(w / 2f - 42f, cursorY, w / 2f + 42f, cursorY, linePaint)

    // 6. 底部题跋：曲名 · 歌手 + 时辰落款 + 朱砂「清音」印
    val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.inkSub.toArgb()
        textSize = 34f
        typeface = Typeface.SERIF
        textAlign = Paint.Align.CENTER
    }
    val trackMeta = "《${song.title}》 · ${song.artist}"
    c.drawText(trackMeta.take(36), w / 2f, h - 280f, metaPaint)

    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = palette.inkSubDim.toArgb()
        textSize = 26f
        typeface = Typeface.SERIF
        textAlign = Paint.Align.CENTER
    }
    val timeLabel = com.sonance.player.data.poeticTimeOfDayLabel()
    c.drawText("$timeLabel · 山水有清音", w / 2f, h - 220f, footPaint)

    // 朱砂方印
    val sealRect = RectF(w - 190f, h - 280f, w - 122f, h - 212f)
    val sealFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.sealRed.toArgb() }
    c.save()
    c.rotate(-6f, sealRect.centerX(), sealRect.centerY())
    c.drawRoundRect(sealRect, 10f, 10f, sealFill)
    val sealText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFBF6EC.toInt()
        textSize = 24f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    c.drawText("清音", sealRect.centerX(), sealRect.centerY() + 9f, sealText)
    c.restore()

    // 写入系统相册 Pictures/Sonance
    return try {
        val safeName = song.title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(24)
        val fileName = "诗笺_${safeName}_${System.currentTimeMillis() % 10000}.png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Sonance")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 96, out)
        } ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        true
    } catch (_: Throwable) {
        false
    } finally {
        bmp.recycle()
    }
}
