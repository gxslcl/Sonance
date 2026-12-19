package com.sonance.player.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import com.sonance.player.SonanceViewModel
import com.sonance.player.playback.UsbExclusive
import com.sonance.player.playback.UsbExclusiveMode
import com.sonance.player.playback.uac.UsbDacController
import com.sonance.player.playback.uac.UsbDiagnosticSnapshot
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.sheets.LiveEqualizerMiniBars
import com.sonance.player.ui.sheets.rememberEqStudioClock
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.Skin
import kotlinx.coroutines.delay
import java.util.Locale

private fun usbAccent2(skin: Skin): Color =
    lerp(skin.accent, if (skin.isLight) Color(0xFFE38646) else Color(0xFFFFC178), 0.42f)

private fun usbWarmAmber(skin: Skin): Color =
    if (skin.isLight) Color(0xFFD9772B) else Color(0xFFFFC178)

private fun usbGlassBg(skin: Skin): Color = when {
    skin.immersive && skin.isLight -> Color.White.copy(alpha = 0.84f)
    skin.immersive -> Color(0xFF10141C).copy(alpha = 0.72f)
    skin.isLight -> Color.White.copy(alpha = 0.90f)
    else -> skin.surface.copy(alpha = 0.86f)
}

private fun usbHairline(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.068f) else Color.White.copy(alpha = 0.072f)

private fun usbSoftFill(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.050f) else Color.White.copy(alpha = 0.064f)

private fun usbBorder(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.078f) else Color.White.copy(alpha = 0.095f)

private fun formatRateShort(hz: Int): String = when {
    hz <= 0 -> "--"
    hz % 1000 == 0 -> "${hz / 1000}k"
    else -> String.format(Locale.US, "%.1fk", hz / 1000f)
}

private fun formatRateMetric(hz: Int): String = when {
    hz <= 0 -> "--"
    hz % 1000 == 0 -> "${hz / 1000} kHz"
    else -> String.format(Locale.US, "%.1f kHz", hz / 1000f)
}

private fun formatEncodingBits(enc: Int): String = when (enc) {
    C.ENCODING_PCM_24BIT -> "24b"
    C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> "32b"
    C.ENCODING_PCM_16BIT -> "16b"
    else -> "PCM"
}

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(ClipboardManager::class.java) ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsbExclusiveSettingsScreen(
    vm: SonanceViewModel,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val studioClock = rememberEqStudioClock(enabled = vm.usbExclusiveEnabled)
    var diagSnapshot by remember { mutableStateOf<UsbDiagnosticSnapshot?>(UsbDacController.snapshotDiagnostic()) }
    var diagSheetOpen by remember { mutableStateOf(false) }
    var advExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        vm.refreshUsbStatus()
        diagSnapshot = UsbDacController.snapshotDiagnostic()
    }
    LaunchedEffect(vm.usbExclusiveEnabled, diagSheetOpen) {
        while (true) {
            diagSnapshot = UsbDacController.snapshotDiagnostic()
            if (!vm.usbExclusiveEnabled && !diagSheetOpen) break
            delay(if (diagSheetOpen) 600L else 1200L)
        }
    }

    BackHandler(onBack = onDismiss)

    val pageBg = if (skin.isLight) Color(0xFFF3F6F4) else Color(0xFF0A0E14)
    val accent2 = usbAccent2(skin)
    val amber = usbWarmAmber(skin)
    val mode = vm.usbActiveMode
    val isEnabled = vm.usbExclusiveEnabled
    val isBitExactMode = isEnabled && (mode == UsbExclusiveMode.UAC_DIRECT || mode == UsbExclusiveMode.BIT_PERFECT)
    val isFallbackMode = isEnabled && (mode == UsbExclusiveMode.HIRES_DIRECT || mode == UsbExclusiveMode.USB_LOCKED)
    val eqIntervening = (vm.eqEnabled || vm.soundFxEnabled) && !vm.usbAutoBypassEq

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(pageBg)
    ) {
        // 顶部柔和极光背景氛围
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(320.dp)
                .background(
                    Brush.verticalGradient(
                        0f to (if (isFallbackMode) amber else skin.accent).copy(alpha = if (skin.isLight) 0.12f else 0.16f),
                        0.65f to Color.Transparent,
                        1f to Color.Transparent
                    )
                )
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // 顶栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(usbSoftFill(skin))
                        .border(0.75.dp, usbBorder(skin), CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = SonanceIcons.ArrowLeft,
                        contentDescription = "返回",
                        tint = skin.text,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "USB 独占输出",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.text,
                        maxLines = 1
                    )
                    Text(
                        text = "音频与播控 · 独立直驱设置",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted,
                        maxLines = 1
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(usbSoftFill(skin))
                        .border(0.75.dp, usbBorder(skin), CircleShape)
                        .clickable {
                            diagSnapshot = UsbDacController.snapshotDiagnostic()
                            diagSheetOpen = true
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "诊断",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.textDim
                    )
                    Icon(
                        imageVector = SonanceIcons.ChevronDown,
                        contentDescription = null,
                        tint = skin.textDim,
                        modifier = Modifier
                            .size(13.dp)
                            .rotate(-90f)
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1) Hero DAC 舞台卡
                item(key = "hero") {
                    UsbHeroStageCard(
                        skin = skin,
                        vm = vm,
                        diag = diagSnapshot,
                        clock = studioClock,
                        isBitExactMode = isBitExactMode,
                        isFallbackMode = isFallbackMode,
                        onOpenDiag = {
                            diagSnapshot = UsbDacController.snapshotDiagnostic()
                            diagSheetOpen = true
                        }
                    )
                }

                // 2) Signal Path 实时信号路径
                item(key = "signal_path") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        UsbEyebrow(
                            title = "信号路径",
                            trailing = when {
                                !isEnabled -> "常规系统通道"
                                eqIntervening -> "非位完美 · 经音效处理"
                                isBitExactMode -> "Bit-Perfect 位完美"
                                else -> "Hi-Res 保护模式"
                            },
                            trailingColor = when {
                                !isEnabled -> skin.textMuted
                                eqIntervening || isFallbackMode -> amber
                                else -> skin.accent
                            }
                        )
                        UsbSignalPathCard(
                            skin = skin,
                            vm = vm,
                            diag = diagSnapshot,
                            isBitExactMode = isBitExactMode,
                            isFallbackMode = isFallbackMode,
                            eqIntervening = eqIntervening
                        )
                    }
                }

                // 3) 输出与采样策略
                item(key = "output_policy") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        UsbEyebrow(title = "输出与采样策略")
                        UsbGlassGroup(skin = skin) {
                            UsbChipRow(
                                skin = skin,
                                title = "独占驱动模式",
                                subtitle = "默认按「UAC 直驱 → 系统 Bit-Perfect → Hi-Res → 锁定」自动择优",
                                options = listOf(
                                    UsbOption("auto", "自动阶梯", "推荐"),
                                    UsbOption("uac_only", "仅 UAC 直驱", "彻底绕过"),
                                    UsbOption("system_only", "系统原生", "API 34+")
                                ),
                                selectedId = vm.usbDriverMode,
                                onSelect = { vm.changeUsbDriverMode(it) }
                            )
                            UsbDivider(skin)
                            UsbChipRow(
                                skin = skin,
                                title = "采样率策略",
                                subtitle = if (vm.usbRatePolicy == "source") {
                                    "尽量按源文件原生采样率输出，不升频；不支持时回落 44.1/48kHz"
                                } else {
                                    "自动选择设备支持的最优采样率与位深（可能升频保证兼容性）"
                                },
                                options = listOf(
                                    UsbOption("auto", "自动最优", "最佳兼容"),
                                    UsbOption("source", "跟随源", "不升频推荐")
                                ),
                                selectedId = vm.usbRatePolicy,
                                onSelect = { vm.changeUsbRatePolicy(it) }
                            )
                            UsbDivider(skin)
                            UsbChipRow(
                                skin = skin,
                                title = "位深策略",
                                subtitle = "部分老款小尾巴在 32-bit 下易破音，可锁定 24-bit 兼容",
                                options = listOf(
                                    UsbOption("source", "跟随源"),
                                    UsbOption("24", "24-bit 兼容"),
                                    UsbOption("32", "32-bit 原生")
                                ),
                                selectedId = vm.usbBitDepthPolicy,
                                onSelect = { vm.changeUsbBitDepthPolicy(it) }
                            )
                            UsbDivider(skin)
                            UsbChipRow(
                                skin = skin,
                                title = "DSD 输出模式",
                                tag = "路线图",
                                subtitle = "当前版本统一 PCM 直出；后续将扩展 DoP 与 Native DSD",
                                options = listOf(
                                    UsbOption("pcm", "转 PCM"),
                                    UsbOption("dop", "DoP", enabled = false),
                                    UsbOption("native", "Native", enabled = false)
                                ),
                                selectedId = "pcm",
                                onSelect = {}
                            )
                        }
                    }
                }

                // 4) 音量链路与听觉保护
                item(key = "volume_guard") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        UsbEyebrow(title = "音量链路与听觉保护")
                        UsbGlassGroup(skin = skin) {
                            UsbChipRow(
                                skin = skin,
                                title = "音量控制方式",
                                subtitle = when (vm.usbVolumeMode) {
                                    "fixed" -> "锁定 0 dB 满电平输出（适合 Line Out 接外置耳放，注意防炸耳）"
                                    "software" -> "绕过 DAC 硬件音量，改用精密浮点 dB 软件衰减"
                                    "hardware" -> "优先调用 DAC Feature Unit 硬件音量，固件不支持时自动回落"
                                    else -> "自动优先 DAC 硬件音量，满格 0 dB 保持 Bit-Exact"
                                },
                                options = listOf(
                                    UsbOption("auto", "自动"),
                                    UsbOption("hardware", "硬件优先"),
                                    UsbOption("software", "软件精密"),
                                    UsbOption("fixed", "固定 0dB")
                                ),
                                selectedId = vm.usbVolumeMode,
                                onSelect = { vm.changeUsbVolumeMode(it) }
                            )
                            UsbDivider(skin)
                            UsbSliderRow(
                                skin = skin,
                                title = "安全音量上限",
                                valueLabel = if (vm.usbSafeVolumePct >= 100) "不限制" else "${vm.usbSafeVolumePct}%",
                                value = vm.usbSafeVolumePct.toFloat(),
                                valueRange = 20f..100f,
                                steps = 15,
                                leftHint = "20% · 灵敏耳塞",
                                centerHint = "防止误触炸耳",
                                rightHint = "100% · 不限制",
                                onValueChange = { vm.changeUsbSafeVolumePct((it / 5f).toInt() * 5) }
                            )
                        }
                    }
                }

                // 5) 连接与防爆音保护
                item(key = "connection_safety") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        UsbEyebrow(title = "连接与防爆音保护")
                        UsbGlassGroup(skin = skin) {
                            UsbSwitchRow(
                                skin = skin,
                                title = "插入 DAC 自动授权启用",
                                subtitle = "检测到 USB 声卡或小尾巴接入时自动请求权限并尝试独占",
                                checked = vm.usbAutoAttach,
                                onCheckedChange = { vm.changeUsbAutoAttach(it) }
                            )
                            UsbDivider(skin)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 15.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "拔线自动暂停（防外放爆音）",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = skin.text
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "物理拔出 USB 设备瞬间暂停播放，避免突然切回手机外放",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = skin.textMuted
                                    )
                                }
                                Text(
                                    text = "已保护",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = skin.accent,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(skin.accent.copy(alpha = 0.14f))
                                        .padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            UsbDivider(skin)
                            UsbSwitchRow(
                                skin = skin,
                                title = "独占期间自动旁路 EQ / 音效",
                                subtitle = "开启 USB 独占时临时直通 PCM，退出独占后自动恢复原有音效",
                                checked = vm.usbAutoBypassEq,
                                onCheckedChange = { vm.changeUsbAutoBypassEq(it) }
                            )
                        }
                    }
                }

                // 6) 进阶调优与诊断（默认折叠）
                item(key = "advanced") {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        UsbEyebrow(title = "进阶调优与诊断")
                        UsbGlassGroup(skin = skin) {
                            val chevRot by animateFloatAsState(
                                targetValue = if (advExpanded) 0f else -90f,
                                animationSpec = tween(180),
                                label = "usbAdvChev"
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { advExpanded = !advExpanded }
                                    .padding(horizontal = 15.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "缓冲、保活与兼容性选项",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = skin.text
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    val bufLabel = when (vm.usbBufferProfile) {
                                        "low" -> "低延迟"
                                        "stable" -> "稳定抗抖"
                                        else -> "均衡"
                                    }
                                    Text(
                                        text = "$bufLabel · 保活${if (vm.usbKeepAlive) "开" else "关"} · 切率静音 ${vm.usbRateSwitchMuteMs}ms",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = skin.textMuted
                                    )
                                }
                                Icon(
                                    imageVector = SonanceIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = skin.textMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .rotate(chevRot)
                                )
                            }

                            AnimatedVisibility(
                                visible = advExpanded,
                                enter = expandVertically(tween(220)) + fadeIn(tween(180)),
                                exit = shrinkVertically(tween(180)) + fadeOut(tween(140))
                            ) {
                                Column {
                                    UsbDivider(skin)
                                    UsbChipRow(
                                        skin = skin,
                                        title = "USB 同步缓冲档位",
                                        subtitle = "记录偏好供后续原生引擎调优；息屏或车机场景建议「稳定抗抖」",
                                        options = listOf(
                                            UsbOption("low", "低延迟"),
                                            UsbOption("balanced", "均衡"),
                                            UsbOption("stable", "稳定抗抖")
                                        ),
                                        selectedId = vm.usbBufferProfile,
                                        onSelect = { vm.changeUsbBufferProfile(it) }
                                    )
                                    UsbDivider(skin)
                                    UsbSliderRow(
                                        skin = skin,
                                        title = "切换采样率静音保护",
                                        valueLabel = "${vm.usbRateSwitchMuteMs} ms",
                                        value = vm.usbRateSwitchMuteMs.toFloat(),
                                        valueRange = 0f..300f,
                                        steps = 14,
                                        leftHint = "0 ms · 无延迟",
                                        centerHint = "消除继电器咔哒声",
                                        rightHint = "300 ms · 最柔和",
                                        onValueChange = { vm.changeUsbRateSwitchMuteMs((it / 20f).toInt() * 20) }
                                    )
                                    UsbDivider(skin)
                                    UsbSwitchRow(
                                        skin = skin,
                                        title = "后台 WakeLock 与性能提示",
                                        subtitle = "保持 ISO 传输线程高优先级，降低息屏后台断流概率",
                                        checked = vm.usbKeepAlive,
                                        onCheckedChange = { vm.changeUsbKeepAlive(it) }
                                    )
                                    UsbDivider(skin)
                                    UsbActionRow(
                                        skin = skin,
                                        title = "复制 UAC 描述符与排障日志",
                                        subtitle = "含 VID/PID、AltSetting、端点与最近协商参数",
                                        actionLabel = "复制",
                                        onClick = {
                                            copyText(context, "Sonance USB Diagnostic", vm.buildUsbDiagnosticReport())
                                            vm.showToast("已复制 USB 诊断报告")
                                        }
                                    )
                                    UsbDivider(skin)
                                    UsbActionRow(
                                        skin = skin,
                                        title = "重置 USB 独占会话",
                                        subtitle = "释放内核占用的接口并重新发起权限授权",
                                        actionLabel = "重置",
                                        destructive = true,
                                        onClick = { vm.resetUsbExclusiveSession() }
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(Modifier.navigationBarsPadding())
                }
            }
        }

        // 描述符与遥测底部抽屉
        if (diagSheetOpen) {
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { diagSheetOpen = false },
                sheetState = sheetState,
                containerColor = if (skin.isLight) Color(0xFFF7F9F8) else Color(0xFF121821),
                contentColor = skin.text
            ) {
                UsbDiagnosticSheetContent(
                    skin = skin,
                    vm = vm,
                    diag = diagSnapshot,
                    onCopy = {
                        copyText(context, "Sonance USB Diagnostic", vm.buildUsbDiagnosticReport())
                        vm.showToast("已复制 USB 诊断报告")
                    },
                    onClose = { diagSheetOpen = false }
                )
            }
        }
    }
}

@Composable
private fun UsbHeroStageCard(
    skin: Skin,
    vm: SonanceViewModel,
    diag: UsbDiagnosticSnapshot?,
    clock: State<Float>,
    isBitExactMode: Boolean,
    isFallbackMode: Boolean,
    onOpenDiag: () -> Unit
) {
    val accent2 = usbAccent2(skin)
    val amber = usbWarmAmber(skin)
    val isEnabled = vm.usbExclusiveEnabled
    val tint = when {
        !isEnabled -> skin.textMuted
        isFallbackMode -> amber
        else -> skin.accent
    }
    val borderCol = when {
        !isEnabled -> usbBorder(skin)
        isFallbackMode -> amber.copy(alpha = 0.36f)
        else -> skin.accent.copy(alpha = 0.38f)
    }

    val badgeLabel = when {
        !isEnabled && vm.usbDeviceConnected -> "USB DAC 已接入 · 待命"
        !isEnabled -> "未开启 USB 独占"
        vm.usbActiveMode == UsbExclusiveMode.UAC_DIRECT ->
            if (diag?.isUac2 == true) "UAC 2.0 硬件独占" else "UAC 1.0 硬件独占"
        vm.usbActiveMode == UsbExclusiveMode.BIT_PERFECT -> "系统 Bit-Perfect 独占"
        vm.usbActiveMode == UsbExclusiveMode.HIRES_DIRECT -> "Hi-Res 直通回落"
        vm.usbActiveMode == UsbExclusiveMode.USB_LOCKED -> "USB 路由锁定兜底"
        else -> "等待协商输出格式"
    }

    val deviceTitle = when {
        diag?.productName != null -> diag.productName
        vm.usbDeviceConnected -> "已连接 USB 音频设备"
        else -> "未检测到 USB DAC"
    }

    val metaText = when {
        diag != null -> {
            val sync = when (diag.syncType) {
                1 -> "Async 异步时钟"
                2 -> "Adaptive 自适应"
                3 -> "Sync 同步"
                else -> "PCM 传输"
            }
            val fb = if (diag.epFeedbackAddress != 0) " · EP Feedback" else ""
            "${if (diag.isUac2) "UAC 2.0" else "UAC 1.0"} · $sync$fb · 绕过 AudioFlinger"
        }
        isFallbackMode -> "系统未开放 Bit-Perfect · 已锁定 USB 路由与独占焦点"
        vm.usbDeviceConnected -> "点右上角开关即可请求授权并接管硬件直出"
        else -> "支持 UAC 1.0 / 2.0 免 Root 直驱与 Android 14+ 位完美"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        tint.copy(alpha = if (isEnabled) (if (skin.isLight) 0.12f else 0.15f) else 0.04f),
                        usbGlassBg(skin)
                    )
                )
            )
            .border(0.85.dp, borderCol, RoundedCornerShape(24.dp))
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(tint.copy(alpha = if (isEnabled) 0.14f else 0.10f))
                    .border(0.65.dp, tint.copy(alpha = 0.34f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LiveEqualizerMiniBars(
                    clock = clock,
                    color = tint,
                    modifier = Modifier.size(width = 14.dp, height = 10.dp)
                )
                Text(
                    text = badgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tint,
                    maxLines = 1
                )
            }
            Switch(
                checked = isEnabled,
                onCheckedChange = { vm.changeUsbExclusive(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = if (skin.isLight) Color.White else Color(0xFF0A1612),
                    checkedTrackColor = tint,
                    uncheckedThumbColor = skin.textMuted,
                    uncheckedTrackColor = usbSoftFill(skin)
                )
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = deviceTitle,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = metaText,
            style = MaterialTheme.typography.labelSmall,
            color = skin.textDim,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(0.65.dp)
                .background(usbHairline(skin))
        )
        Spacer(Modifier.height(12.dp))

        val (trackRate, trackEnc, _) = UsbExclusive.currentTrackSpec()
        val volText = when {
            !isEnabled -> "系统输出"
            vm.usbVolumeMode == "fixed" -> "固定 0 dB"
            diag?.activeVolumeMode == "hardware" -> "硬件音量"
            vm.usbVolumeMode == "software" -> "软件精密"
            else -> if (isBitExactMode) "硬件/精密" else "系统音量"
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            UsbMetricCell(
                modifier = Modifier.weight(1f),
                value = if (isEnabled) formatRateMetric(diag?.activeSampleRate ?: trackRate) else "--",
                label = "当前采样率",
                skin = skin
            )
            UsbMetricCell(
                modifier = Modifier.weight(1f),
                value = if (isEnabled) {
                    diag?.activeBitResolution?.takeIf { it > 0 }?.let { "$it bit" }
                        ?: formatEncodingBits(trackEnc).replace("b", " bit")
                } else "--",
                label = "输出位深",
                skin = skin
            )
            UsbMetricCell(
                modifier = Modifier.weight(1f),
                value = volText,
                label = "音量链路",
                skin = skin
            )
        }

        val rates = diag?.supportedSampleRates.orEmpty()
        if (rates.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rates.forEach { hz ->
                    val active = diag?.activeSampleRate == hz
                    Text(
                        text = formatRateShort(hz),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) skin.accent else skin.textMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) skin.accent.copy(alpha = 0.14f) else usbSoftFill(skin))
                            .border(
                                0.65.dp,
                                if (active) skin.accent.copy(alpha = 0.36f) else Color.Transparent,
                                CircleShape
                            )
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(13.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(
                        if (isEnabled) Brush.horizontalGradient(listOf(skin.accent, accent2))
                        else Brush.horizontalGradient(listOf(skin.accent.copy(alpha = 0.85f), accent2.copy(alpha = 0.85f)))
                    )
                    .clickable {
                        if (isEnabled) vm.renegotiateUsbExclusive()
                        else vm.changeUsbExclusive(true)
                    }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isEnabled) "重新协商格式" else "开启并授权 DAC",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0A1612)
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(usbSoftFill(skin))
                    .border(0.75.dp, usbBorder(skin), CircleShape)
                    .clickable(onClick = onOpenDiag)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "查看描述符",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text
                )
            }
        }
    }
}

@Composable
private fun UsbMetricCell(
    value: String,
    label: String,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = skin.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun UsbSignalPathCard(
    skin: Skin,
    vm: SonanceViewModel,
    diag: UsbDiagnosticSnapshot?,
    isBitExactMode: Boolean,
    isFallbackMode: Boolean,
    eqIntervening: Boolean
) {
    val (trackRate, trackEnc, _) = UsbExclusive.currentTrackSpec()
    val srcSub = "${formatRateShort(trackRate)}/${formatEncodingBits(trackEnc)}"
    val dspColor = when {
        !vm.usbExclusiveEnabled -> skin.textMuted
        eqIntervening -> usbWarmAmber(skin)
        else -> skin.accent
    }
    val outColor = when {
        !vm.usbExclusiveEnabled -> skin.textMuted
        isFallbackMode -> usbWarmAmber(skin)
        else -> skin.accent
    }
    val outLabel = when {
        !vm.usbExclusiveEnabled -> "系统"
        vm.usbActiveMode == UsbExclusiveMode.UAC_DIRECT -> if (diag?.isUac2 == true) "UAC2" else "UAC1"
        vm.usbActiveMode == UsbExclusiveMode.BIT_PERFECT -> "直通"
        else -> "Hi-Res"
    }
    val outSub = when {
        !vm.usbExclusiveEnabled -> "AudioFlinger"
        vm.usbActiveMode == UsbExclusiveMode.UAC_DIRECT -> "ISO 直驱"
        vm.usbActiveMode == UsbExclusiveMode.BIT_PERFECT -> "Bit-Perfect"
        vm.usbActiveMode == UsbExclusiveMode.HIRES_DIRECT -> "协商直通"
        else -> "路由锁定"
    }
    val dacSub = if (vm.usbExclusiveEnabled) {
        val r = diag?.activeSampleRate ?: trackRate
        val b = diag?.activeBitResolution?.takeIf { it > 0 }?.let { "${it}b" } ?: formatEncodingBits(trackEnc)
        "${formatRateShort(r)}/$b"
    } else "本机输出"

    UsbGlassGroup(skin = skin) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UsbSignalNode(Modifier.weight(1f), "源文件", srcSub, if (vm.usbExclusiveEnabled) skin.accent else skin.textMuted, skin)
                UsbSignalConnector(skin)
                UsbSignalNode(
                    Modifier.weight(1f),
                    "音效/EQ",
                    if (eqIntervening) "处理中" else "已旁路",
                    dspColor,
                    skin
                )
                UsbSignalConnector(skin)
                UsbSignalNode(Modifier.weight(1f), outLabel, outSub, outColor, skin)
                UsbSignalConnector(skin)
                UsbSignalNode(Modifier.weight(1f), "DAC", dacSub, outColor, skin)
            }
            Spacer(Modifier.height(11.dp))
            val note = when {
                !vm.usbExclusiveEnabled -> "接入 USB DAC 并开启独占后，将展示完整位完美协商路径。"
                eqIntervening -> "当前音效/EQ 正在介入 PCM；如需严格位完美，可开启下方「独占期间自动旁路 EQ / 音效」。"
                isBitExactMode -> "全程无重采样、无混音，满格或固定 0 dB 音量下保持 Bit-Exact 直达 DAC。"
                else -> "系统未开放原生 Bit-Perfect，已锁定 USB 路由与独占焦点；如 DAC 支持可尝试「仅 UAC 直驱」。"
            }
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textDim,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(usbSoftFill(skin))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun UsbSignalNode(
    modifier: Modifier,
    title: String,
    subtitle: String,
    dotColor: Color,
    skin: Skin
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(dotColor.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = skin.text, maxLines = 1)
        Text(
            subtitle,
            fontSize = 9.5.sp,
            color = skin.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UsbSignalConnector(skin: Skin) {
    Box(
        modifier = Modifier
            .padding(bottom = 24.dp)
            .width(12.dp)
            .height(1.5.dp)
            .background(usbHairline(skin))
    )
}

private data class UsbOption(
    val id: String,
    val label: String,
    val sub: String? = null,
    val enabled: Boolean = true
)

@Composable
private fun UsbEyebrow(
    title: String,
    trailing: String? = null,
    trailingColor: Color? = null
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = skin.textMuted,
            letterSpacing = 0.4.sp
        )
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = trailingColor ?: skin.accent
            )
        }
    }
}

@Composable
private fun UsbGlassGroup(
    skin: Skin,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(usbGlassBg(skin))
            .border(0.75.dp, usbBorder(skin), RoundedCornerShape(22.dp)),
        content = content
    )
}

@Composable
private fun UsbDivider(skin: Skin) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp)
            .height(0.65.dp)
            .background(usbHairline(skin))
    )
}

@Composable
private fun UsbChipRow(
    skin: Skin,
    title: String,
    subtitle: String,
    options: List<UsbOption>,
    selectedId: String,
    tag: String? = null,
    onSelect: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text
                )
                if (tag != null) {
                    Text(
                        text = tag,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.textDim,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .background(usbSoftFill(skin))
                            .border(0.6.dp, usbBorder(skin), RoundedCornerShape(5.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            options.forEach { opt ->
                val selected = opt.id == selectedId
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) skin.accent.copy(alpha = 0.14f) else usbSoftFill(skin))
                        .border(
                            0.75.dp,
                            if (selected) skin.accent.copy(alpha = 0.42f) else usbBorder(skin),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable(enabled = opt.enabled) { onSelect(opt.id) }
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = opt.label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            !opt.enabled -> skin.textMuted.copy(alpha = 0.55f)
                            selected -> skin.accent
                            else -> skin.textDim
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (opt.sub != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = opt.sub,
                            fontSize = 9.5.sp,
                            color = if (selected) skin.accent.copy(alpha = 0.8f) else skin.textMuted,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UsbSwitchRow(
    skin: Skin,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 15.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.text
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (skin.isLight) Color.White else Color(0xFF0A1612),
                checkedTrackColor = skin.accent,
                uncheckedThumbColor = skin.textMuted,
                uncheckedTrackColor = usbSoftFill(skin)
            )
        )
    }
}

@Composable
private fun UsbSliderRow(
    skin: Skin,
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int,
    leftHint: String,
    centerHint: String,
    rightHint: String,
    onValueChange: (Float) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 13.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = skin.text)
            Text(
                text = valueLabel,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = skin.accent,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = skin.accent,
                activeTrackColor = skin.accent,
                inactiveTrackColor = usbSoftFill(skin)
            )
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(leftHint, fontSize = 10.sp, color = skin.textMuted)
            Text(centerHint, fontSize = 10.sp, color = skin.textMuted)
            Text(rightHint, fontSize = 10.sp, color = skin.textMuted)
        }
    }
}

@Composable
private fun UsbActionRow(
    skin: Skin,
    title: String,
    subtitle: String,
    actionLabel: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val fg = if (destructive) (if (skin.isLight) Color(0xFFD44848) else Color(0xFFFF7B7B)) else skin.text
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = skin.text)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
        }
        Text(
            text = actionLabel,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            modifier = Modifier
                .clip(CircleShape)
                .background(if (destructive) fg.copy(alpha = 0.13f) else usbSoftFill(skin))
                .border(0.75.dp, if (destructive) fg.copy(alpha = 0.30f) else usbBorder(skin), CircleShape)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun UsbDiagnosticSheetContent(
    skin: Skin,
    vm: SonanceViewModel,
    diag: UsbDiagnosticSnapshot?,
    onCopy: () -> Unit,
    onClose: () -> Unit
) {
    val accent2 = usbAccent2(skin)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .padding(bottom = 24.dp)
            .navigationBarsPadding()
    ) {
        Text(
            text = "UAC 硬件描述符与实时遥测",
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = skin.text
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "直接来自 UacDescriptorParser 与 UsbDacController 的底层协商数据",
            style = MaterialTheme.typography.labelSmall,
            color = skin.textMuted
        )
        Spacer(Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(usbSoftFill(skin))
                .border(0.65.dp, usbBorder(skin), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (diag != null) {
                DiagKv("设备名称", "${diag.productName ?: "Unknown"} (VID 0x${diag.vendorId.toString(16).uppercase()} / PID 0x${diag.productId.toString(16).uppercase()})", skin)
                DiagKv("协议版本", "${if (diag.isUac2) "UAC 2.0" else "UAC 1.0"} (AC IF #${diag.acInterfaceNumber})", skin)
                val syncLabel = when (diag.syncType) {
                    1 -> "Asynchronous"
                    2 -> "Adaptive"
                    3 -> "Synchronous"
                    else -> "Unknown (${diag.syncType})"
                }
                val fbHex = if (diag.epFeedbackAddress != 0) "0x${diag.epFeedbackAddress.toString(16).uppercase()}" else "无"
                DiagKv("同步模式", "$syncLabel (EP OUT 0x${diag.epOutAddress.toString(16).uppercase()} · FB $fbHex)", skin)
                DiagKv("Clock ID", "0x${diag.clockSourceId.toString(16).uppercase()}", skin)
                DiagKv("当前 Alt", "IF #${diag.activeInterfaceNum} · Alt #${diag.activeAltSetting} (${diag.activeChannels}ch · ${diag.activeSlotBytes}B · ${diag.activeBitResolution}-bit)", skin)
                DiagKv(
                    "Feature Unit",
                    if (diag.hwVolSupported) "FU #0x${diag.featureUnitId.toString(16).uppercase()} (HW ${diag.hwVolMinDb} ~ ${diag.hwVolMaxDb} dB)"
                    else "FU #0x${diag.featureUnitId.toString(16).uppercase()} (已回落软件增益)",
                    skin
                )
                DiagKv("支持采样率", diag.supportedSampleRates.joinToString(" / ") { formatRateShort(it) }, skin)
                DiagKv("当前状态", "${if (diag.running) "Running" else "Idle"}${if (diag.deviceLost) " (DeviceLost)" else ""} · Buffered ${diag.bufferedFrames} · Played ${diag.framesPlayed}", skin)
            } else {
                DiagKv("当前模式", "${vm.usbActiveMode}", skin)
                DiagKv("连接状态", if (vm.usbDeviceConnected) "已接入 USB 音频设备（尚未挂载 UAC 用户态直驱）" else "未检测到 USB DAC", skin)
                DiagKv("输出标签", vm.usbOutputLabel ?: "无", skin)
                DiagKv("驱动偏好", vm.usbDriverMode, skin)
                DiagKv("采样/位深", "${vm.usbRatePolicy} / ${vm.usbBitDepthPolicy}", skin)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(skin.accent, accent2)))
                    .clickable(onClick = onClose)
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("完成", fontWeight = FontWeight.Bold, color = Color(0xFF0A1612), fontSize = 13.sp)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(usbSoftFill(skin))
                    .border(0.75.dp, usbBorder(skin), CircleShape)
                    .clickable(onClick = onCopy)
                    .padding(horizontal = 18.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("复制诊断", fontWeight = FontWeight.SemiBold, color = skin.text, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun DiagKv(key: String, value: String, skin: Skin) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "$key:",
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            color = skin.accent,
            modifier = Modifier.width(86.dp)
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            color = skin.textDim,
            modifier = Modifier.weight(1f)
        )
    }
}
