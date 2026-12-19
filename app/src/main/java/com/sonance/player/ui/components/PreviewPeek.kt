package com.sonance.player.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sonance.player.ui.theme.LocalSkin

/**
 * 设置页实时透视目标：复用主界面真实组件作为底层舞台，避免在设置页维护第二套假 UI。
 */
enum class SettingsPreviewTarget {
    NONE,
    LIST,
    PLAYER_COVER,
    PLAYER_LYRICS,
    PLAYER_SPECTRUM
}

/**
 * 弹窗 / 底部抽屉的「实时透视」状态：
 * - [holdPeeking]：按住右上角眼睛按钮，整块面板完全淡出，露出 100% 真实底层页面；
 * - [draggingSliderId]：拖动任意视觉滑杆时自动淡出底板与无关控件，松手立即恢复。
 */
@Stable
class SheetPeekState {
    var holdPeeking by mutableStateOf(false)
    var draggingSliderId by mutableStateOf<String?>(null)

    val isPeeking: Boolean
        get() = holdPeeking || draggingSliderId != null

    val isSliderPeeking: Boolean
        get() = draggingSliderId != null && !holdPeeking

    fun beginDrag(id: String) {
        draggingSliderId = id
    }

    fun endDrag(id: String) {
        if (draggingSliderId == id) {
            draggingSliderId = null
        }
    }
}

val LocalSheetPeekState = compositionLocalOf<SheetPeekState?> { null }

/**
 * 设置页发起实时预览的统一回调（由 SonanceRoot 提供）。
 * - 传 [SettingsPreviewTarget.LIST]：在真实歌曲列表上浮起轻量半透抽屉；
 * - 传 [SettingsPreviewTarget.PLAYER_COVER] / [PLAYER_LYRICS] / [PLAYER_SPECTRUM]：
 *   直接拉起真实 FullPlayer 并切到对应层，同时自动打开对应的透视设置弹层。
 */
val LocalSettingsLivePreview = compositionLocalOf<((SettingsPreviewTarget) -> Unit)?> { null }

@Composable
fun rememberSheetPeekState(): SheetPeekState = remember { SheetPeekState() }

/**
 * 用于弹窗背景与非活跃区域的统一 GPU 淡出动画（零重组、零触控中断）。
 */
@Composable
fun rememberPeekAlpha(
    targetAlpha: Float,
    peeking: Boolean
): Float {
    val anim by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = if (peeking) 110 else 150),
        label = "sheetPeekAlpha"
    )
    return anim
}

/**
 * 非当前拖动项的淡出修饰符：仅修改 RenderNode alpha，不影响触控与布局。
 */
@Composable
fun Modifier.peekChromeAlpha(
    peekState: SheetPeekState?,
    sliderPeekAlpha: Float = 0f,
    holdPeekAlpha: Float = 0f
): Modifier {
    if (peekState == null) return this
    val target = when {
        peekState.holdPeeking -> holdPeekAlpha
        peekState.isSliderPeeking -> sliderPeekAlpha
        else -> 1f
    }
    val alpha = rememberPeekAlpha(target, peekState.isPeeking)
    return this.graphicsLayer { this.alpha = alpha }
}

/**
 * 拖动滑杆时单独保持高亮可读的容器（其余兄弟区域与底板淡出为 0）。
 */
@Composable
fun PeekableSliderBlock(
    id: String,
    peekState: SheetPeekState?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val skin = LocalSkin.current
    val isActive = peekState?.draggingSliderId == id && peekState.holdPeeking.not()
    val targetAlpha = when {
        peekState == null -> 1f
        peekState.holdPeeking -> 0f
        peekState.draggingSliderId == null -> 1f
        isActive -> 1f
        else -> 0f
    }
    val alpha = rememberPeekAlpha(targetAlpha, peekState?.isPeeking == true)
    val pillBgAlpha by animateFloatAsState(
        targetValue = if (isActive) 0.80f else 0f,
        animationSpec = tween(durationMillis = if (isActive) 110 else 150),
        label = "peekSliderPill"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(14.dp))
            .background(skin.surface.copy(alpha = pillBgAlpha))
            .padding(horizontal = if (pillBgAlpha > 0.01f) 10.dp else 0.dp, vertical = if (pillBgAlpha > 0.01f) 6.dp else 0.dp),
        content = content
    )
}

/**
 * 自动感知拖动状态并触发 [SheetPeekState] 的 Material3 Slider 封装。
 */
@Composable
fun PreviewPeekSlider(
    sliderId: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    modifier: Modifier = Modifier,
    colors: SliderColors = SliderDefaults.colors(),
    onValueChangeFinished: (() -> Unit)? = null
) {
    val peekState = LocalSheetPeekState.current
    val interactionSource = remember { MutableInteractionSource() }
    val dragged by interactionSource.collectIsDraggedAsState()

    LaunchedEffect(dragged, peekState, sliderId) {
        if (peekState == null) return@LaunchedEffect
        if (dragged) peekState.beginDrag(sliderId) else peekState.endDrag(sliderId)
    }
    DisposableEffect(peekState, sliderId) {
        onDispose { peekState?.endDrag(sliderId) }
    }

    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        interactionSource = interactionSource,
        colors = colors,
        onValueChangeFinished = {
            peekState?.endDrag(sliderId)
            onValueChangeFinished?.invoke()
        },
        modifier = modifier
    )
}

/**
 * 极简线条眼睛图标（零额外依赖，适配亮/暗皮肤）。
 */
@Composable
fun PeekEyeIcon(
    color: Color,
    modifier: Modifier = Modifier,
    crossed: Boolean = false
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = (minOf(w, h) * 0.11f).coerceAtLeast(1.5f)
        val path = Path().apply {
            moveTo(w * 0.08f, h * 0.50f)
            cubicTo(w * 0.28f, h * 0.18f, w * 0.72f, h * 0.18f, w * 0.92f, h * 0.50f)
            cubicTo(w * 0.72f, h * 0.82f, w * 0.28f, h * 0.82f, w * 0.08f, h * 0.50f)
            close()
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawCircle(
            color = color,
            radius = minOf(w, h) * 0.14f,
            center = Offset(w * 0.50f, h * 0.50f)
        )
        if (crossed) {
            drawLine(
                color = color,
                start = Offset(w * 0.18f, h * 0.82f),
                end = Offset(w * 0.82f, h * 0.18f),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * 「按住看全屏」眼睛按钮：
 * - 按住期间立即隐藏整个弹层/抽屉；
 * - 松手立即平滑恢复，不用反复关开弹窗。
 */
@Composable
fun PeekEyeButton(
    peekState: SheetPeekState,
    modifier: Modifier = Modifier,
    label: String? = null
) {
    val skin = LocalSkin.current
    val selfAlpha = rememberPeekAlpha(
        targetAlpha = when {
            peekState.holdPeeking -> 0.42f
            peekState.isSliderPeeking -> 0f
            else -> 1f
        },
        peeking = peekState.isPeeking
    )
    Row(
        modifier = modifier
            .graphicsLayer { alpha = selfAlpha }
            .clip(CircleShape)
            .background(if (peekState.holdPeeking) skin.accentGlow else skin.surface2.copy(alpha = 0.92f))
            .border(
                width = 0.8.dp,
                color = if (peekState.holdPeeking) skin.accent.copy(alpha = 0.65f) else skin.border,
                shape = CircleShape
            )
            .pointerInput(peekState) {
                detectTapGestures(
                    onPress = {
                        peekState.holdPeeking = true
                        try {
                            tryAwaitRelease()
                        } finally {
                            peekState.holdPeeking = false
                        }
                    }
                )
            }
            .padding(horizontal = if (label != null) 10.dp else 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        PeekEyeIcon(
            color = if (peekState.holdPeeking) skin.accent else skin.textDim,
            modifier = Modifier.size(16.dp)
        )
        if (label != null) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = if (peekState.holdPeeking) skin.accent else skin.textDim,
                maxLines = 1
            )
        }
    }
}

/**
 * 底部抽屉统一背景圆角壳（无重度模糊，兼容低端机/车机）。
 */
@Composable
fun PeekSheetBackground(
    peekState: SheetPeekState,
    color: Color,
    modifier: Modifier = Modifier,
    sliderPeekAlpha: Float = 0f
) {
    val target = when {
        peekState.holdPeeking -> 0f
        peekState.isSliderPeeking -> sliderPeekAlpha
        else -> 1f
    }
    val alpha = rememberPeekAlpha(target, peekState.isPeeking)
    Box(
        modifier = modifier
            .graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(color)
    )
}

/**
 * 统一底部弹层拖拽把手（随透视状态自动淡出）。
 */
@Composable
fun PeekSheetDragHandle(peekState: SheetPeekState) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .fillMaxWidth()
            .peekChromeAlpha(peekState)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .width(38.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(skin.textMuted.copy(alpha = 0.42f))
        )
    }
}

/**
 * 设置页列表透视模式的轻量底部抽屉容器。
 */
@Composable
fun PreviewDrawerHeader(
    title: String,
    subtitle: String,
    peekState: SheetPeekState,
    onBack: () -> Unit,
    onExitPreview: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .peekChromeAlpha(peekState, sliderPeekAlpha = 0.18f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1
            )
        }
        PeekEyeButton(
            peekState = peekState,
            label = "按住看"
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "展开",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = skin.accent,
            modifier = Modifier
                .peekChromeAlpha(peekState, sliderPeekAlpha = 0.18f)
                .clip(CircleShape)
                .background(skin.accentGlow)
                .border(0.8.dp, skin.accent.copy(alpha = 0.45f), CircleShape)
                .pointerInput(onExitPreview) {
                    detectTapGestures(onTap = { onExitPreview() })
                }
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
