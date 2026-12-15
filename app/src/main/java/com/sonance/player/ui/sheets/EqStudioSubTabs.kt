package com.sonance.player.ui.sheets

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.SonanceViewModel
import com.sonance.player.playback.EqPreset
import com.sonance.player.playback.SoundFxParams
import com.sonance.player.ui.components.hapticTick
import com.sonance.player.ui.theme.EqStudioStyle
import kotlin.math.abs
import kotlin.math.roundToInt

private fun flagshipAccentOf(style: EqStudioStyle): Color = when (style) {
    EqStudioStyle.MASTER_GALLERY -> Color(0xFF7B9AFF)
    EqStudioStyle.AURORA_SOUNDSTAGE -> Color(0xFF4BE4FF)
    EqStudioStyle.ORIENTAL_OBSIDIAN -> Color(0xFFF3C668)
}

private fun flagshipAccentSecondaryOf(style: EqStudioStyle): Color = when (style) {
    EqStudioStyle.MASTER_GALLERY -> Color(0xFF56E2FF)
    EqStudioStyle.AURORA_SOUNDSTAGE -> Color(0xFFA27BFF)
    EqStudioStyle.ORIENTAL_OBSIDIAN -> Color(0xFF5AE8C2)
}

private val SubCardBg = Color(0x0EFFFFFF)
private val SubCardBorder = Color(0x17FFFFFF)

/* ============================================================
 * 页签 2：旗舰现代 10 段均衡器
 * ============================================================ */

@Composable
internal fun FlagshipEqualizerTab(
    vm: SonanceViewModel,
    style: EqStudioStyle
) {
    val context = LocalContext.current
    val accent = flagshipAccentOf(style)
    val accent2 = flagshipAccentSecondaryOf(style)
    val bands = vm.eqBands
    val freqs = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 实时平滑频响曲线画布卡
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(accent.copy(alpha = 0.14f), Color(0xFF12141B), Color(0xFF0E1016))
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(22.dp))
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "10 段浮点参量均衡器",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = if (vm.eqEnabled) {
                            "已启用 · ${vm.eqPreset.label}${if (vm.eqCustom) "（已微调）" else ""}"
                        } else {
                            "拖动任意频段推子自动启用"
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF939CAE)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.09f))
                            .clickable {
                                hapticTick(context)
                                vm.resetEqBands()
                            }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text("归零", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent)
                    }
                    Switch(
                        checked = vm.eqEnabled,
                        onCheckedChange = {
                            hapticTick(context)
                            if (it) vm.chooseEqPreset(if (vm.eqPreset == EqPreset.OFF) EqPreset.POP else vm.eqPreset)
                            else vm.chooseEqPreset(EqPreset.OFF)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = accent,
                            uncheckedThumbColor = Color(0xFF9AA3B4),
                            uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 实时平滑贝塞尔频响曲线
            val path = remember { Path() }
            val fillPath = remember { Path() }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
            ) {
                val w = size.width
                val h = size.height
                val midY = h * 0.5f
                val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(0f, midY),
                    end = Offset(w, midY),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash
                )
                drawLine(Color.White.copy(alpha = 0.05f), Offset(0f, h * 0.18f), Offset(w, h * 0.18f), 1.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.05f), Offset(0f, h * 0.82f), Offset(w, h * 0.82f), 1.dp.toPx())

                val count = bands.size.coerceAtLeast(2)
                val pts = List(count) { i ->
                    val x = (i.toFloat() / (count - 1)) * w
                    val db = if (vm.eqEnabled) bands[i].coerceIn(-12f, 12f) else 0f
                    val y = midY - (db / 12f) * (h * 0.38f)
                    Offset(x, y)
                }
                path.reset()
                fillPath.reset()
                path.moveTo(pts.first().x, pts.first().y)
                fillPath.moveTo(pts.first().x, h)
                fillPath.lineTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.size - 1) {
                    val p0 = pts[i]
                    val p1 = pts[i + 1]
                    val cx = (p0.x + p1.x) * 0.5f
                    path.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    fillPath.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                }
                fillPath.lineTo(pts.last().x, h)
                fillPath.close()

                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(listOf(accent.copy(alpha = 0.28f), Color.Transparent)),
                    blendMode = BlendMode.Plus
                )
                drawPath(
                    path = path,
                    brush = Brush.horizontalGradient(listOf(accent2, accent, accent2)),
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                    blendMode = BlendMode.Plus
                )
                pts.forEach { pt ->
                    drawCircle(color = Color.White, radius = 2.5.dp.toPx(), center = pt)
                }
            }
        }

        // 2. 10 段现代发光竖向推子混音台（支持直接拖动与双击单段归零）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(SubCardBg)
                .border(1.dp, SubCardBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            for (i in 0 until 10) {
                val db = bands.getOrElse(i) { 0f }
                FlagshipVerticalEqFader(
                    freqLabel = freqs.getOrElse(i) { "" },
                    db = db,
                    accent = accent,
                    accent2 = accent2,
                    onChange = { vm.setEqBand(i, it) },
                    onReset = {
                        hapticTick(context)
                        vm.setEqBand(i, 0f)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 3. 曲风均衡预设快选胶囊
        Text(
            text = "曲风均衡预设",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFC8D0DE),
            modifier = Modifier.padding(top = 2.dp, start = 2.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EqPreset.entries.forEach { preset ->
                val sel = vm.eqPreset == preset && !vm.eqCustom && (preset != EqPreset.OFF || !vm.eqEnabled)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (sel) Color.White else Color.White.copy(alpha = 0.08f))
                        .border(
                            0.8.dp,
                            if (sel) Color.White else Color.White.copy(alpha = 0.09f),
                            CircleShape
                        )
                        .clickable {
                            hapticTick(context)
                            vm.chooseEqPreset(preset)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = preset.label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (sel) Color(0xFF101218) else Color(0xFFAEB7C6)
                    )
                }
            }
        }
    }
}

@Composable
private fun FlagshipVerticalEqFader(
    freqLabel: String,
    db: Float,
    accent: Color,
    accent2: Color,
    onChange: (Float) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dbText = when {
        abs(db) < 0.05f -> "0"
        db > 0f -> "+${String.format(java.util.Locale.US, "%.0f", db)}"
        else -> String.format(java.util.Locale.US, "%.0f", db)
    }
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = dbText,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (abs(db) > 0.1f) accent else Color(0xFF8A94A6),
            maxLines = 1
        )
        Box(
            modifier = Modifier
                .width(26.dp)
                .height(156.dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = { onReset() },
                        onTap = { pos ->
                            val frac = (1f - (pos.y / size.height.toFloat())).coerceIn(0f, 1f)
                            val newDb = ((frac * 24f - 12f) * 2f).roundToInt() / 2f
                            onChange(newDb.coerceIn(-12f, 12f))
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { change, _ ->
                        change.consume()
                        val frac = (1f - (change.position.y / size.height.toFloat())).coerceIn(0f, 1f)
                        val newDb = ((frac * 24f - 12f) * 2f).roundToInt() / 2f
                        onChange(newDb.coerceIn(-12f, 12f))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width * 0.5f
                val trackW = 5.dp.toPx()
                val padY = 8.dp.toPx()
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)
                val midY = padY + usableH * 0.5f
                val norm = ((db.coerceIn(-12f, 12f) + 12f) / 24f)
                val thumbY = padY + (1f - norm) * usableH

                // 背景轨道
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.11f),
                    topLeft = Offset(cx - trackW / 2f, padY),
                    size = Size(trackW, usableH),
                    cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                )
                // 中心 0dB 刻度线
                drawLine(
                    color = Color.White.copy(alpha = 0.25f),
                    start = Offset(cx - 6.dp.toPx(), midY),
                    end = Offset(cx + 6.dp.toPx(), midY),
                    strokeWidth = 1.dp.toPx()
                )
                // 发光增益填充段
                val topY = minOf(midY, thumbY)
                val fillH = abs(midY - thumbY)
                if (fillH > 1f) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(accent2, accent)),
                        topLeft = Offset(cx - trackW / 2f, topY),
                        size = Size(trackW, fillH),
                        cornerRadius = CornerRadius(trackW / 2f, trackW / 2f)
                    )
                }
                // 推子圆钮（带柔光圈）
                drawCircle(
                    color = accent.copy(alpha = 0.32f),
                    radius = 9.dp.toPx(),
                    center = Offset(cx, thumbY)
                )
                drawCircle(
                    color = Color.White,
                    radius = 5.5.dp.toPx(),
                    center = Offset(cx, thumbY)
                )
            }
        }
        Text(
            text = freqLabel,
            fontSize = 9.sp,
            color = Color(0xFF7D8698),
            maxLines = 1
        )
    }
}

/* ============================================================
 * 页签 3：旗舰现代专家精调（胆机 / 蝰蛇 / 清晰度 / 3D声场 / 保护）
 * ============================================================ */

@Composable
internal fun FlagshipEffectsTab(
    vm: SonanceViewModel,
    style: EqStudioStyle
) {
    val context = LocalContext.current
    val accent = flagshipAccentOf(style)
    val fx = vm.soundFxParams

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "64-bit 浮点专家精调",
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.09f))
                    .clickable {
                        hapticTick(context)
                        vm.updateSoundFx(vm.soundPreset.scaled(vm.presetIntensity).second)
                    }
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text("恢复当前预设默认", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accent)
            }
        }

        // 1. 电子管胆机模块（300B / KT88）
        FlagshipFxCard(
            title = "电子管胆机 · 2×超采样",
            subtitle = "模拟真空管偶次/三阶谐波与柔和动态压缩，外置 DAC 听感极佳",
            accent = accent
        ) {
            FlagshipModePills(
                options = listOf(0 to "300B 醇暖单端", 1 to "KT88 推挽厅堂"),
                selected = fx.tubeMode,
                accent = accent,
                onSelect = { vm.updateSoundFx(fx.copy(tubeMode = it)) }
            )
            Spacer(Modifier.height(6.dp))
            FlagshipSliderRow(
                label = "胆机驱动强度",
                valueLabel = "${(fx.tubeDrive * 100f).roundToInt()}%",
                value = fx.tubeDrive,
                range = 0f..1f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(tubeDrive = it)) }
            )
        }

        // 2. 蝰蛇超重低音模块（LR4 四阶分频 + 带限零毛刺谐波）
        FlagshipFxCard(
            title = "蝰蛇超重低音 · LR4 零毛刺",
            subtitle = "四阶相位分频 + 带限偶次低音轮廓，澎湃下潜且人声顺滑不刺耳",
            accent = accent
        ) {
            FlagshipModePills(
                options = listOf(
                    0 to "自然醇厚",
                    1 to "蝰蛇动感",
                    2 to "深潜低音炮"
                ),
                selected = fx.viperBassMode,
                accent = accent,
                onSelect = { vm.updateSoundFx(fx.copy(viperBassMode = it)) }
            )
            Text(
                text = when (fx.viperBassMode) {
                    1 -> "4阶带限偶次轮廓 + 紧致鼓点弹性，澎湃饱满且久听不刺耳"
                    2 -> "4阶纯净锁相次谐波（f/2），释放影院级胸腔潜震且零杂音"
                    else -> "温润纯偶次低频润泽 + 柔和弹性下潜，流行与人声耐听首选"
                },
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.58f),
                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
            )
            FlagshipSliderRow(
                label = "低音增强",
                valueLabel = "${(fx.viperBass * 100f).roundToInt()}%",
                value = fx.viperBass,
                range = 0f..1f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(viperBass = it)) }
            )
            FlagshipSliderRow(
                label = "低频中心频点",
                valueLabel = "${fx.viperBassFreqHz.roundToInt()} Hz",
                value = fx.viperBassFreqHz,
                range = 35f..95f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(viperBassFreqHz = it)) }
            )
        }

        // 3. 清晰度激励 & 高低音搁架
        FlagshipFxCard(
            title = "清晰度激励 & 音色平衡",
            subtitle = "3.6kHz 极高频空气泛音映射 + 7.2kHz 宽带动态去齿音",
            accent = accent
        ) {
            FlagshipSliderRow(
                label = "自然清晰度激励",
                valueLabel = "${(fx.clarity * 100f).roundToInt()}%",
                value = fx.clarity,
                range = 0f..1f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(clarity = it)) }
            )
            FlagshipSliderRow(
                label = "低音搁架",
                valueLabel = formatSignedDb(fx.bassBoostDb),
                value = fx.bassBoostDb,
                range = -6f..12f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(bassBoostDb = (it * 2f).roundToInt() / 2f)) }
            )
            FlagshipSliderRow(
                label = "高音搁架",
                valueLabel = formatSignedDb(fx.trebleBoostDb),
                value = fx.trebleBoostDb,
                range = -6f..12f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(trebleBoostDb = (it * 2f).roundToInt() / 2f)) }
            )
            FlagshipSliderRow(
                label = "脉冲虚拟低音",
                valueLabel = "${(fx.virtualBass * 100f).roundToInt()}%",
                value = fx.virtualBass,
                range = 0f..1f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(virtualBass = it)) }
            )
        }

        // 4. 3D 环绕声场与空间混响
        FlagshipFxCard(
            title = "3D 声场 & 空间厅堂",
            subtitle = "M/S 横向声场扩展、耳机自然串扰（Crossfeed）与 FDN 混响",
            accent = accent
        ) {
            FlagshipSliderRow(
                label = "声场宽度",
                valueLabel = String.format(java.util.Locale.US, "%.2f×", fx.stereoWidth),
                value = fx.stereoWidth,
                range = 0.5f..1.8f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(stereoWidth = (it * 20f).roundToInt() / 20f)) }
            )
            FlagshipSliderRow(
                label = "耳机自然串扰",
                valueLabel = "${(fx.crossfeed * 100f).roundToInt()}%",
                value = fx.crossfeed,
                range = 0f..1f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(crossfeed = it)) }
            )
            FlagshipSliderRow(
                label = "空间混响湿声",
                valueLabel = "${(fx.reverbWet * 100f).roundToInt()}%",
                value = fx.reverbWet,
                range = 0f..1f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(reverbWet = it)) }
            )
            if (fx.reverbWet > 0.01f) {
                FlagshipSliderRow(
                    label = "混响厅堂衰减",
                    valueLabel = "${(fx.reverbDecay * 100f).roundToInt()}%",
                    value = fx.reverbDecay,
                    range = 0.1f..0.95f,
                    accent = accent,
                    onValueChange = { vm.updateSoundFx(fx.copy(reverbDecay = it)) }
                )
            }
        }

        // 5. 前级增益与安全限幅
        FlagshipFxCard(
            title = "前级增益 & 防破音保护",
            subtitle = "防止大幅提升 EQ/低音后削波破音，保护小扬声器与耳膜",
            accent = accent
        ) {
            FlagshipSliderRow(
                label = "前级增益 (Preamp)",
                valueLabel = formatSignedDb(fx.preampDb),
                value = fx.preampDb,
                range = -12f..6f,
                accent = accent,
                onValueChange = { vm.updateSoundFx(fx.copy(preampDb = (it * 2f).roundToInt() / 2f)) }
            )
            FlagshipSliderRow(
                label = "扬声器高通保护",
                valueLabel = if (fx.speakerHpfHz < 10f) "关闭" else "${fx.speakerHpfHz.roundToInt()} Hz",
                value = fx.speakerHpfHz,
                range = 0f..200f,
                accent = accent,
                onValueChange = {
                    val q = if (it < 15f) 0f else (it / 10f).roundToInt() * 10f
                    vm.updateSoundFx(fx.copy(speakerHpfHz = q))
                }
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("防破音动态软限幅 (Limiter)", fontSize = 13.sp, color = Color(0xFFDDE3EE))
                Switch(
                    checked = fx.limiter,
                    onCheckedChange = { vm.updateSoundFx(fx.copy(limiter = it)) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = Color(0xFF9AA3B4),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }
    }
}

/* ============================================================
 * 页签 4：升级版卡拉OK 伴奏工坊（LR4 自适应消除 + 消除强度 + 升降调）
 * ============================================================ */

@Composable
internal fun FlagshipKaraokeTab(
    vm: SonanceViewModel,
    style: EqStudioStyle,
    clock: State<Float>
) {
    val context = LocalContext.current
    val accent = flagshipAccentOf(style)
    val palette = when (style) {
        EqStudioStyle.ORIENTAL_OBSIDIAN -> EqSilkPalettes.AmberGold
        EqStudioStyle.AURORA_SOUNDSTAGE -> EqSilkPalettes.JadeGold
        EqStudioStyle.MASTER_GALLERY -> EqSilkPalettes.BlueAurora
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. 顶部动态流光卡拉OK主控卡
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (vm.karaokeEnabled) accent.copy(alpha = 0.24f) else Color(0xFF1A1D26),
                            Color(0xFF101219)
                        )
                    )
                )
                .border(
                    1.dp,
                    if (vm.karaokeEnabled) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.10f),
                    RoundedCornerShape(24.dp)
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            VolumetricSilkCanvas(
                clock = clock,
                energy = if (vm.karaokeEnabled) (0.65f + vm.karaokeStrength * 0.7f) else 0.45f,
                palette = palette,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "卡拉OK 伴奏模式",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "LR4 四阶相位对齐三分频 + 自适应中置消除，保留底鼓贝斯与高频乐器",
                        fontSize = 11.sp,
                        color = Color(0xFF9EA8BA),
                        maxLines = 2
                    )
                }
                Spacer(Modifier.width(10.dp))
                Switch(
                    checked = vm.karaokeEnabled,
                    onCheckedChange = {
                        hapticTick(context)
                        vm.setKaraoke(it)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = accent,
                        uncheckedThumbColor = Color(0xFF9AA3B4),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }

        // 2. 人声消除强度调节卡
        FlagshipFxCard(
            title = "人声消除强度",
            subtitle = "0% 为原唱，50% 保留轻微导唱，85%~100% 深度提取立体声伴奏",
            accent = accent
        ) {
            FlagshipSliderRow(
                label = "当前消除力度",
                valueLabel = "${(vm.karaokeStrength * 100f).roundToInt()}%",
                value = vm.karaokeStrength,
                range = 0f..1f,
                accent = accent,
                onValueChange = {
                    vm.changeKaraokeStrength(it)
                    if (!vm.karaokeEnabled && it > 0.05f) vm.setKaraoke(true)
                }
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    0.50f to "50% 导唱",
                    0.85f to "85% 标准伴奏",
                    1.00f to "100% 深度纯伴奏"
                ).forEach { (lvl, label) ->
                    val active = abs(vm.karaokeStrength - lvl) < 0.04f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.07f))
                            .border(
                                0.8.dp,
                                if (active) accent else Color.Transparent,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                hapticTick(context)
                                vm.changeKaraokeStrength(lvl)
                                if (!vm.karaokeEnabled) vm.setKaraoke(true)
                            }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) Color.White else Color(0xFF9AA3B4),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 3. 音乐升降调调节卡（-6 ~ +6 半音，原唱与伴奏均可实时变调不变速）
        FlagshipFxCard(
            title = "音乐升降调（变调不变速）",
            subtitle = "实时调整歌曲音高（-6 ~ +6 半音），高音唱不上去可降调，原唱/伴奏均生效",
            accent = accent
        ) {
            val pitch = vm.karaokePitch
            val pitchLabel = when {
                pitch == 0 -> "原调（0 半音）"
                pitch > 0 -> "升 $pitch 半音（+$pitch）"
                else -> "降 ${-pitch} 半音（$pitch）"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable {
                            hapticTick(context)
                            vm.changeKaraokePitch(pitch - 1)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("−", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = pitchLabel,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (pitch != 0) accent else Color.White
                    )
                    Text(
                        text = "音高倍率 ${String.format(java.util.Locale.US, "%.2f×", Math.pow(2.0, pitch / 12.0))}",
                        fontSize = 10.5.sp,
                        color = Color(0xFF8C96A8)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable {
                            hapticTick(context)
                            vm.changeKaraokePitch(pitch + 1)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("+", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }

            Spacer(Modifier.height(8.dp))

            // 常用半音快选条
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                listOf(-4, -2, -1, 0, 1, 2, 4).forEach { semi ->
                    val active = pitch == semi
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (active) Color.White else Color.White.copy(alpha = 0.07f))
                            .clickable {
                                hapticTick(context)
                                vm.changeKaraokePitch(semi)
                            }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (semi == 0) "原" else if (semi > 0) "+$semi" else "$semi",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color(0xFF101218) else Color(0xFF9EA7B8)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .clickable {
                        hapticTick(context)
                        vm.resetKaraoke()
                    }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "重置伴奏与原调",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFB5BECE)
                )
            }
        }
    }
}

/* ============================================================
 * 共用旗舰精调卡片与滑块组件
 * ============================================================ */

@Composable
private fun FlagshipFxCard(
    title: String,
    subtitle: String,
    accent: Color,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(SubCardBg)
            .border(1.dp, SubCardBorder, RoundedCornerShape(20.dp))
            .padding(horizontal = 15.dp, vertical = 13.dp)
    ) {
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = subtitle,
            fontSize = 11.sp,
            color = Color(0xFF8C95A6)
        )
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun FlagshipModePills(
    options: List<Pair<Int, String>>,
    selected: Int,
    accent: Color,
    onSelect: (Int) -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.28f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEach { (id, label) ->
            val active = selected == id
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (active) accent.copy(alpha = 0.24f) else Color.Transparent)
                    .border(
                        0.8.dp,
                        if (active) accent.copy(alpha = 0.8f) else Color.Transparent,
                        RoundedCornerShape(9.dp)
                    )
                    .clickable {
                        hapticTick(context)
                        onSelect(id)
                    }
                    .padding(vertical = 6.5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White else Color(0xFF919BAD),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FlagshipSliderRow(
    label: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, fontSize = 12.5.sp, color = Color(0xFFD6DCE8))
            Text(text = valueLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accent)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = accent,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier.height(34.dp)
        )
    }
}

private fun formatSignedDb(db: Float): String = when {
    abs(db) < 0.05f -> "0.0 dB"
    db > 0f -> "+${String.format(java.util.Locale.US, "%.1f", db)} dB"
    else -> "${String.format(java.util.Locale.US, "%.1f", db)} dB"
}
