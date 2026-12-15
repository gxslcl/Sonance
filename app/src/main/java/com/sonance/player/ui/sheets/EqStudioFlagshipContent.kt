package com.sonance.player.ui.sheets

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.SonanceViewModel
import com.sonance.player.playback.PresetIntensity
import com.sonance.player.playback.SoundPreset
import com.sonance.player.playback.SoundPresetCategory
import com.sonance.player.playback.SoundPresets
import com.sonance.player.ui.components.hapticTick
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.EqStudioStyle

private enum class FlagshipTab(val labelA: String, val labelB: String, val labelC: String) {
    HALL("大厅", "声景", "音画"),
    EQ("EQ", "10段EQ", "EQ"),
    FX("精调", "精调", "精调"),
    KARAOKE("伴奏", "卡拉OK", "伴奏")
}

private enum class MasterArtType { TUBE_300B, VIPER_VORTEX, KT88_ROSE, JADE_SILK }

private data class MasterCardSpec(
    val preset: SoundPreset,
    val badge: String,
    val subtitle: String,
    val artType: MasterArtType,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val borderColor: Color
)

private data class ArtCardSpec(
    val preset: SoundPreset,
    val shortTitle: String,
    val shortSub: String,
    val bgTop: Color,
    val bgBottom: Color,
    val c1: Color,
    val c2: Color,
    val meshMode: MiniMeshMode
)

/**
 * 音效工作室 3 套旗舰动效视觉总入口（可在设置 → 均衡器与系统音效中切换）：
 * - [EqStudioStyle.MASTER_GALLERY]：旗舰声光大师廊（参考图旗舰演进）
 * - [EqStudioStyle.AURORA_SOUNDSTAGE]：赛博流体极光舱（动态极光 Hero + 双列大画幅 + 悬浮 Dock）
 * - [EqStudioStyle.ORIENTAL_OBSIDIAN]：东方曜金音画阁（曜金/青绿/朱砂高定）
 */
@Composable
internal fun EqStudioFlagshipScaffold(
    vm: SonanceViewModel,
    style: EqStudioStyle,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val tabs = remember { FlagshipTab.entries }
    var selectedTab by rememberSaveable { mutableStateOf(FlagshipTab.HALL) }
    val pagerState = rememberPagerState(initialPage = selectedTab.ordinal) { tabs.size }
    val pagerScope = rememberCoroutineScope()
    LaunchedEffect(pagerState.currentPage) {
        val target = tabs.getOrNull(pagerState.currentPage)
        if (target != null && target != selectedTab) {
            selectedTab = target
        }
    }
    val selectTab: (FlagshipTab) -> Unit = { tab ->
        selectedTab = tab
        if (pagerState.currentPage != tab.ordinal) {
            pagerScope.launch { pagerState.animateScrollToPage(tab.ordinal) }
        }
    }
    var showAllPresets by rememberSaveable { mutableStateOf(true) }
    var auroraCategory by rememberSaveable { mutableStateOf<SoundPresetCategory?>(null) }

    val hasAnyProcessing = (vm.soundFxEnabled && vm.soundPreset.id != SoundPresets.OFF.id) || vm.eqEnabled
    val isActivePreset: (SoundPreset) -> Boolean = { preset ->
        preset.id == vm.soundPreset.id && (preset.id == SoundPresets.OFF.id || vm.soundFxEnabled)
    }
    val clock = rememberEqStudioClock(enabled = selectedTab == FlagshipTab.HALL || selectedTab == FlagshipTab.KARAOKE)
    val energy = when (vm.presetIntensity) {
        PresetIntensity.LOW -> 0.65f
        PresetIntensity.MEDIUM -> 1.0f
        PresetIntensity.HIGH -> 1.38f
    }

    val rootBg = when (style) {
        EqStudioStyle.MASTER_GALLERY -> Color(0xFF090A0E)
        EqStudioStyle.AURORA_SOUNDSTAGE -> Color(0xFF060810)
        EqStudioStyle.ORIENTAL_OBSIDIAN -> Color(0xFF0C0E0C)
    }
    val accentSwitch = when (style) {
        EqStudioStyle.MASTER_GALLERY -> Color(0xFF5A7CFF)
        EqStudioStyle.AURORA_SOUNDSTAGE -> Color(0xFF38D9FF)
        EqStudioStyle.ORIENTAL_OBSIDIAN -> Color(0xFFD4A244)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(rootBg)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = {}
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 820.dp)
                    .fillMaxSize()
            ) {
                // 顶部栏
                FlagshipTopNavBar(
                    style = style,
                    selectedTab = selectedTab,
                    onSelectTab = selectTab,
                    masterEnabled = hasAnyProcessing,
                    accentSwitch = accentSwitch,
                    onToggleMaster = { on ->
                        hapticTick(context)
                        if (on) {
                            val target = if (vm.soundPreset.id == SoundPresets.OFF.id) SoundPresets.TUBE_300B else vm.soundPreset
                            vm.chooseSoundPreset(target)
                        } else {
                            vm.chooseSoundPreset(SoundPresets.OFF)
                        }
                    },
                    onDismiss = onDismiss
                )

                val bottomPad = if (style == EqStudioStyle.AURORA_SOUNDSTAGE) 86.dp else 28.dp
                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) { page ->
                    val pageScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(pageScroll)
                            .padding(bottom = bottomPad)
                    ) {
                        when (tabs[page]) {
                            FlagshipTab.HALL -> when (style) {
                                EqStudioStyle.MASTER_GALLERY -> MasterGalleryHall(
                                    vm = vm,
                                    clock = clock,
                                    energy = energy,
                                    isActivePreset = isActivePreset,
                                    showAllPresets = showAllPresets,
                                    onToggleShowAll = { showAllPresets = !showAllPresets },
                                    onOpenEq = { selectTab(FlagshipTab.EQ) },
                                    oriental = false
                                )
                                EqStudioStyle.ORIENTAL_OBSIDIAN -> MasterGalleryHall(
                                    vm = vm,
                                    clock = clock,
                                    energy = energy,
                                    isActivePreset = isActivePreset,
                                    showAllPresets = showAllPresets,
                                    onToggleShowAll = { showAllPresets = !showAllPresets },
                                    onOpenEq = { selectTab(FlagshipTab.FX) },
                                    oriental = true
                                )
                                EqStudioStyle.AURORA_SOUNDSTAGE -> AuroraSoundstageHall(
                                    vm = vm,
                                    clock = clock,
                                    energy = energy,
                                    selectedCategory = auroraCategory,
                                    onSelectCategory = { auroraCategory = it },
                                    isActivePreset = isActivePreset
                                )
                            }

                            FlagshipTab.EQ -> FlagshipEqualizerTab(
                                vm = vm,
                                style = style
                            )

                            FlagshipTab.FX -> FlagshipEffectsTab(
                                vm = vm,
                                style = style
                            )

                            FlagshipTab.KARAOKE -> FlagshipKaraokeTab(
                                vm = vm,
                                style = style,
                                clock = clock
                            )
                        }

                        Text(
                            text = SoundPreset.ORIGIN_SELF,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.36f),
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 18.dp, bottom = 6.dp)
                        )
                    }
                }
            }

            // 方案 B 专属底部悬浮玻璃 Dock
            if (style == EqStudioStyle.AURORA_SOUNDSTAGE) {
                AuroraFloatingBottomDock(
                    selectedTab = selectedTab,
                    onSelectTab = selectTab,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun FlagshipTopNavBar(
    style: EqStudioStyle,
    selectedTab: FlagshipTab,
    onSelectTab: (FlagshipTab) -> Unit,
    masterEnabled: Boolean,
    accentSwitch: Color,
    onToggleMaster: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.09f))
                .clickable {
                    hapticTick(context)
                    onDismiss()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
        }

        if (style == EqStudioStyle.AURORA_SOUNDSTAGE) {
            Text(
                text = "音效工作室",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        } else {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                FlagshipTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    val label = if (style == EqStudioStyle.ORIENTAL_OBSIDIAN) tab.labelC else tab.labelA
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) Color.White else Color.Transparent)
                            .clickable {
                                hapticTick(context)
                                onSelectTab(tab)
                            }
                            .padding(horizontal = 11.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) Color(0xFF101216) else Color(0xFF949CAE),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Switch(
            checked = masterEnabled,
            onCheckedChange = onToggleMaster,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accentSwitch,
                uncheckedThumbColor = Color(0xFF9AA3B4),
                uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

/* ============================================================
 * 方案 A（旗舰声光大师廊） & 方案 C（东方曜金音画阁）
 * ============================================================ */

@Composable
private fun MasterGalleryHall(
    vm: SonanceViewModel,
    clock: State<Float>,
    energy: Float,
    isActivePreset: (SoundPreset) -> Boolean,
    showAllPresets: Boolean,
    onToggleShowAll: () -> Unit,
    onOpenEq: () -> Unit,
    oriental: Boolean
) {
    val context = LocalContext.current
    val activeName = if (vm.soundFxEnabled && vm.soundPreset.id != SoundPresets.OFF.id) {
        vm.soundPreset.name
    } else {
        "原声直通"
    }
    val dacShort = if (vm.usbExclusiveEnabled) {
        vm.usbOutputLabel?.substringBefore(" · ")?.let { "DAC · $it" } ?: "USB 独占"
    } else {
        vm.currentOutputRoute.label
    }

    // 1. 顶部音频处理系统状态条
    val sysBrush = if (oriental) {
        Brush.horizontalGradient(listOf(Color(0x1FEBC270), Color(0x19387A66)))
    } else {
        Brush.horizontalGradient(listOf(Color(0x16FFFFFF), Color(0x0AFFFFFF)))
    }
    val sysBorder = if (oriental) Color(0x3DEBC270) else Color(0x16FFFFFF)
    val barColor = if (oriental) Color(0xFFF6C954) else Color(0xFF49E69B)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(sysBrush)
            .border(1.dp, sysBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                LiveEqualizerMiniBars(clock = clock, color = barColor)
                Text(
                    text = if (oriental) "清音音频引擎" else "清音音频处理系统",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFFF6F8FC)
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = if (vm.soundFxBypassed) "正在对比原声（松手恢复 $activeName）" else "当前：$activeName · $dacShort",
                fontSize = 11.5.sp,
                color = if (vm.soundFxBypassed) Color(0xFFFFE28F) else Color(0xFF949EAE),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        HoldComparePill(
            bypassing = vm.soundFxBypassed,
            accentColor = if (oriental) Color(0xFFF3C668) else Color(0xFF7B9AFF),
            onBypassChange = { vm.setSoundFxBypass(it) }
        )
    }

    Spacer(Modifier.height(12.dp))

    // 2. 大师音效 / 大师典藏 露边轮播
    val isTubeActive = vm.soundPreset.category == SoundPresetCategory.TUBE
    val intensityLabel = when (vm.presetIntensity) {
        PresetIntensity.LOW -> if (isTubeActive) "Hi-Fi 润色" else "轻度润色"
        PresetIntensity.MEDIUM -> if (isTubeActive) "浓郁复古" else "均衡标准"
        PresetIntensity.HIGH -> if (isTubeActive) "强力醇厚" else "极致澎湃"
    }
    SectionHeaderRow(
        title = if (oriental) "❖ 大师典藏" else "大师音效",
        trailing = "强度：$intensityLabel",
        onTrailingClick = null
    )

    val masterCards = remember(oriental) {
        if (oriental) {
            listOf(
                MasterCardSpec(
                    preset = SoundPresets.TUBE_300B,
                    badge = "典藏 · 300B",
                    subtitle = "暖金偶次谐波润泽，人声如丝绸般绵密温润",
                    artType = MasterArtType.TUBE_300B,
                    bgTop = Color(0xFF543810), bgMid = Color(0xFF1D1307), bgBottom = Color(0xFF0A0804),
                    borderColor = Color(0x55F2CA76)
                ),
                MasterCardSpec(
                    preset = SoundPresets.PANORAMA,
                    badge = "青绿山水",
                    subtitle = "空灵厅堂声场，自然通透的高解析空气感",
                    artType = MasterArtType.JADE_SILK,
                    bgTop = Color(0xFF10493E), bgMid = Color(0xFF081F1B), bgBottom = Color(0xFF050F0D),
                    borderColor = Color(0x4D6EE7C6)
                ),
                MasterCardSpec(
                    preset = SoundPresets.TUBE_KT88,
                    badge = "朱砂推挽",
                    subtitle = "浓郁推挽密度与铁芯低频，澎湃不失细腻",
                    artType = MasterArtType.KT88_ROSE,
                    bgTop = Color(0xFF60161C), bgMid = Color(0xFF22080A), bgBottom = Color(0xFF0C0405),
                    borderColor = Color(0x4DFF8C82)
                )
            )
        } else {
            listOf(
                MasterCardSpec(
                    preset = SoundPresets.TUBE_300B,
                    badge = "DAC 专属 · 2×OS",
                    subtitle = "2×超采样偶次谐波，还原温暖人声与模拟空气感",
                    artType = MasterArtType.TUBE_300B,
                    bgTop = Color(0xFF62320C), bgMid = Color(0xFF220F05), bgBottom = Color(0xFF0C0502),
                    borderColor = Color(0x2AFFFFFF)
                ),
                MasterCardSpec(
                    preset = SoundPresets.VIPER_BASS,
                    badge = "LR4 零毛刺",
                    subtitle = "4阶带限偶次下潜与听觉防刺调校，澎湃深沉久听不累",
                    artType = MasterArtType.VIPER_VORTEX,
                    bgTop = Color(0xFF3C1990), bgMid = Color(0xFF160C3B), bgBottom = Color(0xFF080614),
                    borderColor = Color(0x2AFFFFFF)
                ),
                MasterCardSpec(
                    preset = SoundPresets.TUBE_KT88,
                    badge = "推挽厅堂",
                    subtitle = "推挽三阶密度与输出牛铁芯低频，大编制气势磅礴",
                    artType = MasterArtType.KT88_ROSE,
                    bgTop = Color(0xFF6B1426), bgMid = Color(0xFF25070E), bgBottom = Color(0xFF0D0306),
                    borderColor = Color(0x2AFFFFFF)
                )
            )
        }
    }

    val pagerState = rememberPagerState(pageCount = { masterCards.size })
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = 24.dp),
        pageSpacing = 12.dp,
        modifier = Modifier.fillMaxWidth()
    ) { page ->
        val card = masterCards[page]
        val active = isActivePreset(card.preset)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(254.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.verticalGradient(listOf(card.bgTop, card.bgMid, card.bgBottom))
                )
                .border(
                    width = if (active) 1.3.dp else 1.dp,
                    color = if (active) Color.White.copy(alpha = 0.45f) else card.borderColor,
                    shape = RoundedCornerShape(22.dp)
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            // 右上角精雕标签
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .border(0.8.dp, Color(0x78FFDC8C), CircleShape)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = card.badge,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFE28F)
                )
            }

            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(122.dp)
                ) {
                    when (card.artType) {
                        MasterArtType.TUBE_300B -> Tube300BCanvas(clock, energy, Modifier.fillMaxSize())
                        MasterArtType.VIPER_VORTEX -> ViperVortexCanvas(clock, energy, Modifier.fillMaxSize())
                        MasterArtType.KT88_ROSE -> KT88RoseCanvas(clock, energy, Modifier.fillMaxSize())
                        MasterArtType.JADE_SILK -> VolumetricSilkCanvas(clock, energy, EqSilkPalettes.JadeGold, Modifier.fillMaxSize())
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = card.preset.name,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = card.subtitle,
                        fontSize = 11.2.sp,
                        color = Color.White.copy(alpha = 0.74f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(10.dp))
                    FlagshipCtaPill(
                        text = if (active) "使用中" else "立即使用",
                        active = active,
                        small = false,
                        onClick = {
                            hapticTick(context)
                            vm.chooseSoundPreset(card.preset)
                        }
                    )
                }
            }
        }
    }

    // 轮播指示圆点
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(masterCards.size) { idx ->
            val sel = pagerState.currentPage == idx
            Box(
                modifier = Modifier
                    .padding(horizontal = 3.dp)
                    .height(5.dp)
                    .width(if (sel) 16.dp else 5.dp)
                    .clip(CircleShape)
                    .background(if (sel) Color.White else Color.White.copy(alpha = 0.24f))
            )
        }
    }

    // 3. 三档强度胶囊（低 / 中 / 强 — 实时联动动效能量！）
    IntensitySegmentedStrip(
        intensity = vm.presetIntensity,
        oriental = oriental,
        isTube = isTubeActive,
        onSelect = {
            hapticTick(context)
            vm.changePresetIntensity(it)
        },
        modifier = Modifier.padding(horizontal = 16.dp)
    )

    Spacer(Modifier.height(14.dp))

    // 4. 精选声学音效全宽丝绸声浪横幅
    SectionHeaderRow(
        title = if (oriental) "精选声景" else "精选声学音效",
        trailing = if (oriental) "专家精调 ›" else "自定义 EQ ›",
        onTrailingClick = onOpenEq
    )

    val bannerPreset = if (oriental) SoundPresets.VIPER_BASS else SoundPresets.EXTREME_HIFI
    val bannerActive = isActivePreset(bannerPreset)
    val bannerBrush = if (oriental) {
        Brush.horizontalGradient(listOf(Color(0xFF0F453B), Color(0xFF082221), Color(0xFF101522)))
    } else {
        Brush.horizontalGradient(listOf(Color(0xFF0E328A), Color(0xFF08194C), Color(0xFF130E3C)))
    }
    val bannerBorder = if (oriental) Color(0x486EE8C4) else Color(0x486EB9FF)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bannerBrush)
            .border(1.dp, if (bannerActive) Color.White.copy(alpha = 0.5f) else bannerBorder, RoundedCornerShape(20.dp))
            .clickable {
                hapticTick(context)
                vm.chooseSoundPreset(bannerPreset)
            }
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        VolumetricSilkCanvas(
            clock = clock,
            energy = energy,
            palette = if (oriental) EqSilkPalettes.JadeGold else EqSilkPalettes.BlueAurora,
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (oriental) "蝰蛇超重低音 · LR4" else "极致 Hi-Fi 监听",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (oriental) "四阶带限分频 · 澎湃下潜且丝滑不刺耳" else "全频段通透还原，细腻高频空气感与精准结像",
                    fontSize = 11.sp,
                    color = Color(0xCCD7E8FF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            FlagshipCtaPill(
                text = if (bannerActive) "使用中" else "使用",
                active = bannerActive,
                small = true,
                onClick = {
                    hapticTick(context)
                    vm.chooseSoundPreset(bannerPreset)
                }
            )
        }
    }

    Spacer(Modifier.height(12.dp))

    // 5. 3 列微流体艺术精选卡（6 张核心常用音效，每张独立视觉图腾）
    val artCards = remember(oriental) {
        listOf(
            ArtCardSpec(SoundPresets.VOCAL, if (oriental) "清韵人声" else "悦耳人声", "让人声更清澈动听", Color(0xFF3E3214), Color(0xFF181308), Color(0xFFFFE18C), Color(0xFFFF9F43), MiniMeshMode.RIBBON),
            ArtCardSpec(SoundPresets.LIVE, if (oriental) "殿堂 Live" else "Live 音乐厅", "临场空间自然堂音", Color(0xFF47121B), Color(0xFF19070B), Color(0xFFFF758F), Color(0xFFFFB380), MiniMeshMode.ROSE_HALL),
            ArtCardSpec(if (oriental) SoundPresets.EXTREME_HIFI else SoundPresets.PANORAMA, if (oriental) "极致 Hi-Fi" else "全景环绕", if (oriental) "高解析细腻空气感" else "声浪环绕立体开阔", Color(0xFF132D44), Color(0xFF09131E), Color(0xFF5CEEFF), Color(0xFF8B9EFF), if (oriental) MiniMeshMode.CRYSTAL else MiniMeshMode.ORBIT),
            ArtCardSpec(SoundPresets.SUB_CANNON, "深潜低音炮", "极低频氛围下潜", Color(0xFF2E164C), Color(0xFF11091D), Color(0xFFC48AFF), Color(0xFFFF70C8), MiniMeshMode.PULSE),
            ArtCardSpec(SoundPresets.NIGHT, if (oriental) "夜阑轻听" else "深夜轻听", "小音量柔和不刺耳", Color(0xFF113730), Color(0xFF081513), Color(0xFF5EF2C8), Color(0xFF70C8FF), MiniMeshMode.CRESCENT),
            ArtCardSpec(SoundPresets.OFF, "原声直通", "零染色比特原味", Color(0xFF272C36), Color(0xFF111318), Color(0xFFE6EEFF), Color(0xFF9EB8FF), MiniMeshMode.PURE)
        )
    }

    // 6. 其余全部设备与场景预设也全部绘制为专属差异化动效卡片（零纯文字灰框、零重复图腾）
    val featuredIds = remember(masterCards, artCards, bannerPreset) {
        buildSet {
            masterCards.forEach { add(it.preset.id) }
            artCards.forEach { add(it.preset.id) }
            add(bannerPreset.id)
        }
    }
    val remainingArtCards = remember(featuredIds) {
        SoundPresets.ALL.filter { it.id !in featuredIds }.map { presetVisualSpecOf(it) }
    }

    PresetArtCardGrid(
        cards = artCards,
        clock = clock,
        isActivePreset = isActivePreset,
        onSelect = {
            hapticTick(context)
            vm.chooseSoundPreset(it)
        }
    )

    if (remainingArtCards.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        SectionHeaderRow(
            title = "更多设备与场景预设（${remainingArtCards.size}）",
            trailing = if (showAllPresets) "收起" else "展开 ›",
            onTrailingClick = onToggleShowAll
        )
        if (showAllPresets) {
            PresetArtCardGrid(
                cards = remainingArtCards,
                clock = clock,
                isActivePreset = isActivePreset,
                onSelect = {
                    hapticTick(context)
                    vm.chooseSoundPreset(it)
                }
            )
        }
    }
}

@Composable
private fun PresetArtCardGrid(
    cards: List<ArtCardSpec>,
    clock: State<Float>,
    isActivePreset: (SoundPreset) -> Boolean,
    onSelect: (SoundPreset) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        cards.chunked(3).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                row.forEach { card ->
                    val active = isActivePreset(card.preset)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(156.dp)
                            .clip(RoundedCornerShape(17.dp))
                            .background(Brush.verticalGradient(listOf(card.bgTop, card.bgBottom)))
                            .border(
                                width = if (active) 1.2.dp else 0.9.dp,
                                color = if (active) Color.White.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.09f),
                                shape = RoundedCornerShape(17.dp)
                            )
                            .clickable { onSelect(card.preset) }
                            .padding(horizontal = 7.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        MiniMeshCanvas(
                            clock = clock,
                            c1 = card.c1,
                            c2 = card.c2,
                            mode = card.meshMode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = card.shortTitle,
                                fontSize = 12.2.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = card.shortSub,
                                fontSize = 9.5.sp,
                                color = Color.White.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(8.dp))
                            FlagshipCtaPill(
                                text = if (active) "使用中" else "使用",
                                active = active,
                                small = true,
                                onClick = { onSelect(card.preset) }
                            )
                        }
                    }
                }
                repeat(3 - row.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** 为全部 20 套内置音效分别分配独一无二的暗调渐变与 60fps 矢量动效图腾。 */
private fun presetVisualSpecOf(preset: SoundPreset): ArtCardSpec = when (preset.id) {
    SoundPresets.TUBE_300B.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF56290A), Color(0xFF140903), Color(0xFFFFE18C), Color(0xFFFF9F43), MiniMeshMode.RIBBON)
    SoundPresets.TUBE_KT88.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF5E1326), Color(0xFF16060B), Color(0xFFFF758F), Color(0xFFFFB380), MiniMeshMode.ROSE_HALL)
    SoundPresets.VIPER_BASS.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF103468), Color(0xFF080F22), Color(0xFF5CEEFF), Color(0xFF8B9EFF), MiniMeshMode.PULSE)
    SoundPresets.SUB_CANNON.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF2E164C), Color(0xFF11091D), Color(0xFFC48AFF), Color(0xFFFF70C8), MiniMeshMode.PULSE)
    SoundPresets.CLEAR.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF143A4A), Color(0xFF091820), Color(0xFF7BE8FF), Color(0xFFE0F7FF), MiniMeshMode.CRYSTAL)
    SoundPresets.BASS.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF472112), Color(0xFF1B0C06), Color(0xFFFF9B52), Color(0xFFFFD166), MiniMeshMode.BOUNCE_EQ)
    SoundPresets.PUNCH_CLEAR_BASS.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF18365A), Color(0xFF0A1628), Color(0xFF5CE1E6), Color(0xFFA78BFA), MiniMeshMode.DOUBLE_HELIX)
    SoundPresets.IN_EAR.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF123D3A), Color(0xFF071918), Color(0xFF5EEAD4), Color(0xFF93C5FD), MiniMeshMode.WATER_DROP)
    SoundPresets.IEM_MASTER.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF3E2D12), Color(0xFF191206), Color(0xFFFFE28A), Color(0xFF7DD3FC), MiniMeshMode.PRISM_BEAM)
    SoundPresets.OVER_EAR.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF2D214D), Color(0xFF120C21), Color(0xFFC4B5FD), Color(0xFFF9A8D4), MiniMeshMode.HEADPHONE_ARC)
    SoundPresets.PHONE_SPEAKER.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF422719), Color(0xFF1A0F09), Color(0xFFFDBA74), Color(0xFFFB7185), MiniMeshMode.SPEAKER_CONE)
    SoundPresets.TABLET_SPEAKER.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF15344A), Color(0xFF091622), Color(0xFF67E8F9), Color(0xFF818CF8), MiniMeshMode.STEREO_FIELD)
    SoundPresets.CAR_AUDIO.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF421734), Color(0xFF1A0814), Color(0xFFF472B6), Color(0xFF38BDF8), MiniMeshMode.ROAD_HORIZON)
    SoundPresets.CINEMA.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF3D171B), Color(0xFF19080A), Color(0xFFFCA5A5), Color(0xFFFDE047), MiniMeshMode.CINEMA_CURVE)
    SoundPresets.PANORAMA.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF132D44), Color(0xFF09131E), Color(0xFF5CEEFF), Color(0xFF8B9EFF), MiniMeshMode.ORBIT)
    SoundPresets.LIVE.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF47121B), Color(0xFF19070B), Color(0xFFFF758F), Color(0xFFFFB380), MiniMeshMode.ROSE_HALL)
    SoundPresets.EXTREME_HIFI.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF0F4239), Color(0xFF071614), Color(0xFF5EF2C8), Color(0xFF70C8FF), MiniMeshMode.CRYSTAL)
    SoundPresets.NIGHT.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF113730), Color(0xFF081513), Color(0xFF5EF2C8), Color(0xFF70C8FF), MiniMeshMode.CRESCENT)
    SoundPresets.OFF.id -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF272C36), Color(0xFF111318), Color(0xFFE6EEFF), Color(0xFF9EB8FF), MiniMeshMode.PURE)
    else -> ArtCardSpec(preset, preset.name, preset.character, Color(0xFF3E3214), Color(0xFF181308), Color(0xFFFFE18C), Color(0xFFFF9F43), MiniMeshMode.RIBBON)
}

/* ============================================================
 * 方案 B：赛博流体极光舱（动态全息极光 Hero + 双列大画幅 + 悬浮 Dock）
 * ============================================================ */

@Composable
private fun AuroraSoundstageHall(
    vm: SonanceViewModel,
    clock: State<Float>,
    energy: Float,
    selectedCategory: SoundPresetCategory?,
    onSelectCategory: (SoundPresetCategory?) -> Unit,
    isActivePreset: (SoundPreset) -> Boolean
) {
    val context = LocalContext.current
    val activePreset = vm.soundPreset
    val isTube = activePreset.category == SoundPresetCategory.TUBE

    val heroPalette = when {
        activePreset.id == SoundPresets.TUBE_KT88.id || activePreset.id == SoundPresets.LIVE.id -> EqSilkPalettes.CrimsonRose
        activePreset.category == SoundPresetCategory.TUBE -> EqSilkPalettes.AmberGold
        activePreset.id == SoundPresets.EXTREME_HIFI.id || activePreset.id == SoundPresets.NIGHT.id -> EqSilkPalettes.JadeGold
        else -> EqSilkPalettes.BlueAurora
    }
    val targetHeroTint by animateColorAsState(
        targetValue = when (heroPalette) {
            EqSilkPalettes.AmberGold -> Color(0x55FF942E)
            EqSilkPalettes.CrimsonRose -> Color(0x58FF466E)
            EqSilkPalettes.JadeGold -> Color(0x5238E8BA)
            else -> Color(0x5200D8FF)
        },
        animationSpec = tween(420),
        label = "auroraHeroTint"
    )

    // 1. 动态全幅极光 Hero
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.verticalGradient(
                    listOf(targetHeroTint, Color(0xFF121528), Color(0xFF0A0D1A))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LiveEqualizerMiniBars(clock = clock, color = Color(0xFF5AE8FF), modifier = Modifier.size(13.dp, 10.dp))
                Text(
                    text = if (vm.soundFxBypassed) {
                        "正在对比原声（松手恢复）"
                    } else if (vm.usbExclusiveEnabled) {
                        vm.usbOutputLabel ?: "USB 硬件独占直驱"
                    } else {
                        "${vm.currentOutputRoute.label} · 64-bit DSP"
                    },
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFE29E),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            HoldComparePill(
                bypassing = vm.soundFxBypassed,
                accentColor = Color(0xFF4BE4FF),
                onBypassChange = { vm.setSoundFxBypass(it) }
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (vm.soundFxEnabled) activePreset.name else "原声直通",
            fontSize = 21.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White
        )
        Text(
            text = activePreset.character,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.74f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        VolumetricSilkCanvas(
            clock = clock,
            energy = energy,
            palette = heroPalette,
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
        )
        IntensitySegmentedStrip(
            intensity = vm.presetIntensity,
            oriental = false,
            isTube = isTube,
            onSelect = {
                hapticTick(context)
                vm.changePresetIntensity(it)
            },
            bgColor = Color.Black.copy(alpha = 0.34f)
        )
    }

    Spacer(Modifier.height(12.dp))

    // 2. 分类筛选胶囊
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        val cats: List<SoundPresetCategory?> = listOf(null) + SoundPresetCategory.entries
        cats.forEach { cat ->
            val sel = selectedCategory == cat
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (sel) Color.White else Color.White.copy(alpha = 0.07f))
                    .clickable {
                        hapticTick(context)
                        onSelectCategory(cat)
                    }
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Text(
                    text = cat?.label ?: "全部声景",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (sel) Color(0xFF0E1017) else Color(0xFF939CAE)
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    // 3. 双列大画幅实时流体艺术卡片
    val filtered = remember(selectedCategory) {
        if (selectedCategory == null) {
            // 将旗舰胆机、蝰蛇、Hi-Fi、空间预设排在最前
            val priority = listOf(
                SoundPresets.TUBE_300B,
                SoundPresets.VIPER_BASS,
                SoundPresets.TUBE_KT88,
                SoundPresets.PANORAMA,
                SoundPresets.EXTREME_HIFI,
                SoundPresets.VOCAL,
                SoundPresets.SUB_CANNON,
                SoundPresets.LIVE,
                SoundPresets.OFF
            )
            val rest = SoundPresets.ALL.filter { p -> priority.none { it.id == p.id } }
            priority + rest
        } else {
            SoundPresets.ALL.filter { it.category == selectedCategory }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        filtered.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(11.dp)
            ) {
                pair.forEach { preset ->
                    val active = isActivePreset(preset)
                    val visual = auroraVisualOf(preset)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(152.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(Brush.verticalGradient(listOf(visual.bgTop, visual.bgBottom)))
                            .border(
                                width = if (active) 1.3.dp else 1.dp,
                                color = if (active) Color.White.copy(alpha = 0.58f) else Color.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .clickable {
                                hapticTick(context)
                                vm.chooseSoundPreset(preset)
                            }
                    ) {
                        MiniMeshCanvas(
                            clock = clock,
                            c1 = visual.c1,
                            c2 = visual.c2,
                            mode = visual.meshMode,
                            modifier = Modifier.fillMaxSize()
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = preset.name,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = preset.character,
                                    fontSize = 10.5.sp,
                                    color = Color.White.copy(alpha = 0.74f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = preset.category.label,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.76f)
                                )
                                FlagshipCtaPill(
                                    text = if (active) "使用中" else "使用",
                                    active = active,
                                    small = true,
                                    onClick = {
                                        hapticTick(context)
                                        vm.chooseSoundPreset(preset)
                                    }
                                )
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

private fun auroraVisualOf(preset: SoundPreset): ArtCardSpec = presetVisualSpecOf(preset)

@Composable
private fun AuroraFloatingBottomDock(
    selectedTab: FlagshipTab,
    onSelectTab: (FlagshipTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Row(
        modifier = modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(Color(0xE010141E))
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        FlagshipTab.entries.forEach { tab ->
            val active = tab == selectedTab
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (active) Color.White else Color.Transparent)
                    .clickable {
                        hapticTick(context)
                        onSelectTab(tab)
                    }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tab.labelB,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color(0xFF101218) else Color(0xFF959EB0),
                    maxLines = 1
                )
            }
        }
    }
}

/* ============================================================
 * 共用精雕原子组件
 * ============================================================ */

@Composable
private fun SectionHeaderRow(
    title: String,
    trailing: String,
    onTrailingClick: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFF3F5F9)
        )
        Text(
            text = trailing,
            fontSize = 11.5.sp,
            color = Color(0xFF8A94A6),
            modifier = if (onTrailingClick != null) Modifier.clickable(onClick = onTrailingClick) else Modifier
        )
    }
}

@Composable
private fun IntensitySegmentedStrip(
    intensity: PresetIntensity,
    oriental: Boolean,
    isTube: Boolean,
    onSelect: (PresetIntensity) -> Unit,
    modifier: Modifier = Modifier,
    bgColor: Color = Color.White.copy(alpha = 0.06f)
) {
    val items = listOf(
        PresetIntensity.LOW to (if (isTube) "低 · Hi-Fi 润色" else if (oriental) "低 · 轻润" else "低 · 轻度"),
        PresetIntensity.MEDIUM to (if (isTube) "中 · 浓郁复古" else if (oriental) "中 · 复古" else "中 · 标准"),
        PresetIntensity.HIGH to (if (isTube) "强 · 强力醇厚" else if (oriental) "强 · 醇厚" else "强 · 澎湃")
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (level, label) ->
            val active = intensity == level
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                    .clickable { onSelect(level) }
                    .padding(vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White else Color(0xFF8C95A6),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun HoldComparePill(
    bypassing: Boolean,
    accentColor: Color,
    onBypassChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (bypassing) accentColor else Color.White.copy(alpha = 0.11f))
            .border(
                1.dp,
                if (bypassing) accentColor else Color.White.copy(alpha = 0.24f),
                CircleShape
            )
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        hapticTick(context)
                        onBypassChange(true)
                        try {
                            tryAwaitRelease()
                        } finally {
                            onBypassChange(false)
                        }
                    }
                )
            }
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (bypassing) "原声中" else "按住对比",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (bypassing) Color(0xFF0E1016) else Color.White,
            maxLines = 1
        )
    }
}

@Composable
private fun FlagshipCtaPill(
    text: String,
    active: Boolean,
    small: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (active) Color.White.copy(alpha = 0.16f) else Color.White)
            .then(
                if (active) Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), CircleShape) else Modifier
            )
            .clickable(onClick = onClick)
            .padding(
                horizontal = if (small) 15.dp else 24.dp,
                vertical = if (small) 5.dp else 7.5.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = if (small) 11.sp else 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) Color.White else Color(0xFF101218),
            maxLines = 1
        )
    }
}
