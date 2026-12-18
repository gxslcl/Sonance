package com.sonance.player.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.R
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Song
import com.sonance.player.data.StatsBar
import com.sonance.player.data.StatsRange
import com.sonance.player.data.StatsSummary
import com.sonance.player.ui.components.CoverArt
import com.sonance.player.ui.components.EmptyState
import com.sonance.player.ui.components.LocalBottomOverlayReserve
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.sheets.LiveEqualizerMiniBars
import com.sonance.player.ui.sheets.rememberEqStudioClock
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.Skin
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class StatsChartMode(val label: String) {
    BAR("丝绸柱阵"),
    CURVE("声浪曲线")
}

private val RankGold = Color(0xFFF5CE85)
private val RankSilver = Color(0xFFC8D1DF)
private val RankBronze = Color(0xFFD99B72)

private fun statsAccentSecondary(skin: Skin): Color =
    lerp(skin.accent, if (skin.isLight) Color(0xFFE88B4D) else Color(0xFFFFC178), 0.42f)

private fun statsGlassBg(skin: Skin, strong: Boolean = false): Color = when {
    skin.immersive && skin.isLight -> Color.White.copy(alpha = if (strong) 0.86f else 0.74f)
    skin.immersive -> Color(0xFF10141C).copy(alpha = if (strong) 0.68f else 0.52f)
    skin.isLight -> skin.surface.copy(alpha = if (strong) 0.96f else 0.88f)
    else -> skin.surface.copy(alpha = if (strong) 0.86f else 0.72f)
}

private fun statsGlassBorder(skin: Skin, highlighted: Boolean = false): Color = when {
    highlighted && skin.isLight -> Color.White.copy(alpha = 0.95f)
    highlighted -> Color.White.copy(alpha = 0.16f)
    skin.isLight -> Color.Black.copy(alpha = 0.065f)
    else -> Color.White.copy(alpha = 0.105f)
}

private fun statsHairline(skin: Skin): Color =
    if (skin.isLight) Color.Black.copy(alpha = 0.065f) else Color.White.copy(alpha = 0.075f)

private fun statsSoftFill(skin: Skin): Color =
    if (skin.isLight) Color.Black.copy(alpha = 0.055f) else Color.White.copy(alpha = 0.075f)

/**
 * 听歌统计页（声迹年鉴）：本周 / 本月 / 全部 三档。
 *
 * 视觉体系融合「设置页 · 视觉中枢画廊」（无框大字分页、轻玻璃分层、无框双色图标）
 * 与「音效工作室」（丝绸声光主舞台、动态 4 柱微频谱、交互式声律图表）。
 */
@Composable
fun ListenStatsScreen(vm: SonanceViewModel, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    val ranges = remember { StatsRange.entries }
    val pagerState = rememberPagerState(initialPage = 0) { ranges.size }
    val scope = rememberCoroutineScope()
    val studioClock = rememberEqStudioClock(enabled = true)
    var chartMode by remember { mutableStateOf(StatsChartMode.BAR) }

    Column(modifier = modifier.fillMaxSize()) {
        // ---- 顶部无框大字分页 + 右侧实时记账微频谱 ----
        StatsTopRangeBar(
            ranges = ranges,
            selectedIndex = pagerState.currentPage,
            clock = studioClock,
            onSelect = { idx ->
                scope.launch { pagerState.animateScrollToPage(idx) }
            }
        )

        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            val range = ranges[page]
            ListenStatsRangePage(
                vm = vm,
                range = range,
                clock = studioClock,
                chartMode = chartMode,
                onChartModeChange = { chartMode = it }
            )
        }
    }
}

@Composable
private fun StatsTopRangeBar(
    ranges: List<StatsRange>,
    selectedIndex: Int,
    clock: State<Float>,
    onSelect: (Int) -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = statsAccentSecondary(skin)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.weight(1f)
        ) {
            ranges.forEachIndexed { idx, r ->
                val active = idx == selectedIndex
                val indicatorW by animateDpAsState(
                    targetValue = if (active) 20.dp else 0.dp,
                    animationSpec = tween(220),
                    label = "statsTabInd"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(idx) }
                ) {
                    Text(
                        text = r.label,
                        fontSize = if (active) 21.sp else 15.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) skin.text else skin.textMuted,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .width(indicatorW)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(skin.accent, accent2)))
                    )
                }
            }
        }

        // 右侧与音效工作室同款的动态 4 柱微频谱状态胶囊
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(statsSoftFill(skin))
                .border(0.7.dp, statsGlassBorder(skin), CircleShape)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LiveEqualizerMiniBars(
                clock = clock,
                color = skin.accent,
                modifier = Modifier.size(width = 14.dp, height = 11.dp)
            )
            Text(
                text = "实时记账",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textDim,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ListenStatsRangePage(
    vm: SonanceViewModel,
    range: StatsRange,
    clock: State<Float>,
    chartMode: StatsChartMode,
    onChartModeChange: (StatsChartMode) -> Unit
) {
    val skin = LocalSkin.current
    val summary = remember(vm.statsRevision, range) { vm.listenStatsSummary(range) }
    var artistsExpanded by remember(range) { mutableStateOf(false) }
    var songsExpanded by remember(range) { mutableStateOf(false) }

    val peakIdx = remember(summary) {
        val idx = summary.bars.indices.maxByOrNull { summary.bars[it].seconds } ?: 0
        if (summary.bars.getOrNull(idx)?.seconds ?: 0L > 0L) idx
        else (summary.bars.lastIndex).coerceAtLeast(0)
    }
    var selectedBarIdx by remember(range, summary.bars.size) { mutableIntStateOf(peakIdx) }
    LaunchedEffect(peakIdx, summary.bars.size) {
        if (selectedBarIdx !in summary.bars.indices) selectedBarIdx = peakIdx
    }

    val scrollState = rememberScrollState()
    val bottomReserve = LocalBottomOverlayReserve.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = 2.dp,
                bottom = 20.dp + bottomReserve
            )
    ) {
        if (summary.totalSeconds <= 0L && summary.totalPlays <= 0) {
            EmptyState(
                icon = SonanceIcons.EqualizerBars,
                title = "这一档还没有收听记录",
                subtitle = "播放歌曲后，这里会自动记录你的声迹与偏好",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(320.dp)
            )
            return@Column
        }

        // 1. 声迹总览丝绸声光主舞台 Hero 卡
        StatsHeroStageCard(
            range = range,
            summary = summary,
            clock = clock
        )

        // 2. 收听节律双模式交互图表卡（丝绸柱阵 / 声浪曲线）
        StatsSectionEyebrow(
            title = "收听节律",
            trailing = "点按节点查看详情"
        )
        StatsRhythmCard(
            summary = summary,
            chartMode = chartMode,
            onChartModeChange = onChartModeChange,
            selectedBarIdx = selectedBarIdx.coerceIn(0, (summary.bars.size - 1).coerceAtLeast(0)),
            onSelectBar = { selectedBarIdx = it }
        )

        // 3. 挚爱歌手（头号聚光灯卡 + 纤细丝绸排行）
        if (summary.topArtists.isNotEmpty()) {
            StatsSectionEyebrow(
                title = "挚爱歌手",
                trailing = "Top ${summary.topArtists.size}"
            )
            StatsArtistsCard(
                vm = vm,
                summary = summary,
                expanded = artistsExpanded,
                onToggleExpand = { artistsExpanded = !artistsExpanded }
            )
        }

        // 4. 单曲循环榜（带真实封面 + 金银铜三甲 + 一键播榜单）
        if (summary.topSongs.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 2.dp, top = 18.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "单曲循环榜 · Top ${summary.topSongs.size}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.textMuted,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "播放榜单",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(skin.accent.copy(alpha = if (skin.isLight) 0.12f else 0.18f))
                        .clickable {
                            val queue = summary.topSongs.mapNotNull { vm.songById(it.songId) }
                            if (queue.isNotEmpty()) {
                                vm.playFrom(queue, queue.first())
                            } else {
                                vm.showToast("榜单歌曲当前均不在本地曲库")
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            StatsTopSongsCard(
                vm = vm,
                summary = summary,
                expanded = songsExpanded,
                onToggleExpand = { songsExpanded = !songsExpanded }
            )
        }
    }
}

@Composable
private fun StatsSectionEyebrow(title: String, trailing: String = "") {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 4.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = skin.textMuted,
            modifier = Modifier.weight(1f)
        )
        if (trailing.isNotBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted.copy(alpha = 0.72f)
            )
        }
    }
}

/**
 * 1. 旗舰「声迹总览」丝绸声光主舞台 Hero 卡：
 *    柔和流动的丝绸声浪背光 + 超大杂志级时长数字 + 三列无框发丝指标带。
 */
@Composable
private fun StatsHeroStageCard(
    range: StatsRange,
    summary: StatsSummary,
    clock: State<Float>
) {
    val skin = LocalSkin.current
    val accent2 = statsAccentSecondary(skin)
    val hours = summary.totalSeconds / 3600L
    val mins = (summary.totalSeconds % 3600L) / 60L
    val activeBuckets = summary.bars.count { it.seconds > 0L }.coerceAtLeast(1)
    val avgSec = when (range) {
        StatsRange.WEEK -> summary.totalSeconds / 7L
        StatsRange.MONTH -> summary.totalSeconds / 30L
        StatsRange.ALL -> summary.totalSeconds / activeBuckets.toLong()
    }
    val persona = remember(summary.totalSeconds, summary.totalPlays, summary.streakDays) {
        when {
            summary.totalSeconds >= 100 * 3600L -> "清音殿堂乐迷"
            summary.streakDays >= 7 -> "全勤深度沉浸"
            summary.totalSeconds >= 20 * 3600L -> "无损品质鉴赏家"
            summary.totalPlays >= 60 -> "高频旋律探索者"
            else -> "静谧听歌时刻"
        }
    }
    val peakBar = remember(summary) { summary.bars.maxByOrNull { it.seconds } }
    val subtitle = remember(range, summary, peakBar) {
        val rangeHint = when (range) {
            StatsRange.WEEK -> "近 7 天活跃 ${summary.bars.count { it.seconds > 0 }} 天"
            StatsRange.MONTH -> "近 30 天累计聆听 ${summary.totalPlays} 次"
            StatsRange.ALL -> "跨越 ${summary.bars.size} 个声迹周期"
        }
        if (peakBar != null && peakBar.seconds > 0L) {
            "$rangeHint · ${peakBar.label}达到峰值 ${formatDurationCompact(peakBar.seconds)}"
        } else {
            rangeHint
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(statsGlassBg(skin, strong = true))
            .border(0.8.dp, statsGlassBorder(skin, highlighted = true), RoundedCornerShape(24.dp))
    ) {
        // 丝绸声浪背光（随音效工作室同款 60fps 时钟极柔呼吸）
        Canvas(
            modifier = Modifier
                .matchParentSize()
        ) {
            val w = size.width
            val h = size.height
            if (w <= 4f || h <= 4f) return@Canvas
            val t = clock.value
            val shift = sin(t * 0.7f) * 14f

            val wavePath = Path().apply {
                moveTo(0f, h * 0.62f + shift * 0.4f)
                cubicTo(
                    w * 0.24f, h * 0.26f - shift * 0.6f,
                    w * 0.48f, h * 0.80f + shift * 0.5f,
                    w * 0.74f, h * 0.40f - shift * 0.4f
                )
                cubicTo(
                    w * 0.88f, h * 0.22f,
                    w * 0.95f, h * 0.34f + shift * 0.3f,
                    w, h * 0.28f
                )
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = wavePath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        skin.accent.copy(alpha = if (skin.isLight) 0.12f else 0.20f),
                        accent2.copy(alpha = if (skin.isLight) 0.06f else 0.09f),
                        Color.Transparent
                    ),
                    start = Offset(0f, h * 0.2f),
                    end = Offset(w, h)
                )
            )

            val crestPath = Path().apply {
                moveTo(0f, h * 0.62f + shift * 0.4f)
                cubicTo(
                    w * 0.24f, h * 0.26f - shift * 0.6f,
                    w * 0.48f, h * 0.80f + shift * 0.5f,
                    w * 0.74f, h * 0.40f - shift * 0.4f
                )
                cubicTo(
                    w * 0.88f, h * 0.22f,
                    w * 0.95f, h * 0.34f + shift * 0.3f,
                    w, h * 0.28f
                )
            }
            drawPath(
                path = crestPath,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        skin.accent.copy(alpha = if (skin.isLight) 0.28f else 0.42f),
                        accent2.copy(alpha = if (skin.isLight) 0.20f else 0.30f),
                        Color.Transparent
                    )
                ),
                style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_set_motion),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = when (range) {
                            StatsRange.WEEK -> "近 7 天声迹"
                            StatsRange.MONTH -> "近 30 天声迹"
                            StatsRange.ALL -> "全部历史声迹"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.accent
                    )
                }
                Text(
                    text = persona,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(skin.accent.copy(alpha = if (skin.isLight) 0.12f else 0.18f))
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            // 超大杂志级时长数字
            Row(verticalAlignment = Alignment.Bottom) {
                if (hours > 0L) {
                    Text(
                        text = "$hours",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.text,
                        lineHeight = 40.sp,
                        letterSpacing = (-1).sp
                    )
                    Text(
                        text = "小时",
                        style = MaterialTheme.typography.bodyMedium,
                        color = skin.textDim,
                        modifier = Modifier.padding(start = 3.dp, end = 10.dp, bottom = 5.dp)
                    )
                }
                Text(
                    text = "${if (hours == 0L && mins == 0L && summary.totalSeconds > 0L) 1 else mins}",
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.text,
                    lineHeight = 40.sp,
                    letterSpacing = (-1).sp
                )
                Text(
                    text = "分钟",
                    style = MaterialTheme.typography.bodyMedium,
                    color = skin.textDim,
                    modifier = Modifier.padding(start = 3.dp, bottom = 5.dp)
                )
            }

            Spacer(Modifier.height(5.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(15.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(0.6.dp)
                    .background(statsHairline(skin))
            )
            Spacer(Modifier.height(12.dp))

            // 三列无框精雕微指标带
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeroMetricCell(
                    iconRes = R.drawable.ic_set_minibar,
                    label = "播放次数",
                    value = "${summary.totalPlays}",
                    unit = "次",
                    modifier = Modifier.weight(1f)
                )
                Box(
                    Modifier
                        .width(0.6.dp)
                        .height(30.dp)
                        .background(statsHairline(skin))
                )
                HeroMetricCell(
                    iconRes = R.drawable.ic_set_behavior,
                    label = "连续听歌",
                    value = "${summary.streakDays}",
                    unit = "天",
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp)
                )
                Box(
                    Modifier
                        .width(0.6.dp)
                        .height(30.dp)
                        .background(statsHairline(skin))
                )
                HeroMetricCell(
                    iconRes = R.drawable.ic_set_backdrop,
                    label = if (range == StatsRange.ALL) "月均收听" else "日均收听",
                    value = formatDurationCompact(avgSec),
                    unit = "",
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun HeroMetricCell(
    @androidx.annotation.DrawableRes iconRes: Int,
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1
            )
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (unit.isNotBlank()) {
                Text(
                    text = unit,
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    modifier = Modifier.padding(start = 2.dp, bottom = 1.dp)
                )
            }
        }
    }
}

/**
 * 2. 「收听节律」双模式交互图表卡（丝绸柱阵 / 声浪曲线），带虚线均值刻度与点按气泡详情。
 */
@Composable
private fun StatsRhythmCard(
    summary: StatsSummary,
    chartMode: StatsChartMode,
    onChartModeChange: (StatsChartMode) -> Unit,
    selectedBarIdx: Int,
    onSelectBar: (Int) -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = statsAccentSecondary(skin)
    val bars = summary.bars
    if (bars.isEmpty()) return

    val maxSec = (bars.maxOfOrNull { it.seconds } ?: 0L).coerceAtLeast(1L)
    val totalBarSec = bars.sumOf { it.seconds }.coerceAtLeast(1L)
    val avgSec = totalBarSec / bars.size.toLong()
    val peakIdx = bars.indices.maxByOrNull { bars[it].seconds } ?: 0
    val selected = bars.getOrElse(selectedBarIdx) { bars.last() }
    val sharePct = ((selected.seconds.toFloat() / totalBarSec.toFloat()) * 100f).roundToInt()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(statsGlassBg(skin))
            .border(0.75.dp, statsGlassBorder(skin), RoundedCornerShape(22.dp))
            .padding(15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(R.drawable.ic_set_eq),
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "时长分布",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text
                )
                val peak = bars[peakIdx]
                if (peak.seconds > 0L) {
                    Text(
                        text = "峰值 ${peak.label} · ${formatDurationCompact(peak.seconds)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.accent,
                        maxLines = 1
                    )
                }
            }

            // 丝绸柱阵 / 声浪曲线双视图切换
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(statsSoftFill(skin))
                    .border(0.6.dp, statsGlassBorder(skin), CircleShape)
                    .padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                StatsChartMode.entries.forEach { m ->
                    val on = chartMode == m
                    Text(
                        text = m.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.5.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (on) skin.accent else skin.textMuted,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (on) skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.22f) else Color.Transparent)
                            .clickable { onChartModeChange(m) }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(11.dp))

        // 当前选中节点详情横条
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(statsSoftFill(skin))
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已选 ${selected.label} · 占本周期 $sharePct%",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textDim,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatDurationVerbose(selected.seconds),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = skin.accent,
                maxLines = 1
            )
        }

        Spacer(Modifier.height(14.dp))

        if (chartMode == StatsChartMode.BAR) {
            StatsSilkBarChart(
                bars = bars,
                maxSec = maxSec,
                avgSec = avgSec,
                peakIdx = peakIdx,
                selectedIdx = selectedBarIdx,
                accent2 = accent2,
                onSelect = onSelectBar
            )
        } else {
            StatsSilkCurveChart(
                bars = bars,
                maxSec = maxSec,
                avgSec = avgSec,
                selectedIdx = selectedBarIdx,
                accent2 = accent2,
                onSelect = onSelectBar
            )
        }
    }
}

@Composable
private fun StatsSilkBarChart(
    bars: List<StatsBar>,
    maxSec: Long,
    avgSec: Long,
    peakIdx: Int,
    selectedIdx: Int,
    accent2: Color,
    onSelect: (Int) -> Unit
) {
    val skin = LocalSkin.current
    val topLabelSlotH = 22.dp
    val chartH = 104.dp
    val avgFraction = (avgSec.toFloat() / maxSec.toFloat()).coerceIn(0.08f, 0.92f)
    val dashColor = statsHairline(skin)
    val badgeBg = if (skin.isLight) Color.White.copy(alpha = 0.90f) else Color(0xFF1A1E24).copy(alpha = 0.88f)
    // 均值药丸智能避让高柱：对比首尾两根柱子高度，停靠在较矮一侧，且自带磨砂底托保证 100% 清晰可读
    val firstSec = bars.firstOrNull()?.seconds ?: 0L
    val lastSec = bars.lastOrNull()?.seconds ?: 0L
    val avgBadgeStart = firstSec <= lastSec

    Column(modifier = Modifier.fillMaxWidth()) {
        // 1) 柱区（顶部固定预留数值位 + 精确柱高，绝不挤压下方 X 轴文字）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(topLabelSlotH + chartH)
        ) {
            // 均值虚线参考刻度：数学上与柱高坐标系 1:1 对齐
            if (avgSec > 0L) {
                val dashTop = topLabelSlotH + chartH * (1f - avgFraction)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = dashTop)
                        .height(1.dp)
                ) {
                    drawLine(
                        color = dashColor,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                }
            }

            // 纤细精致的柱阵本体
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEachIndexed { idx, bar ->
                    val isSelected = idx == selectedIdx
                    val targetFrac = if (bar.seconds > 0L) {
                        (bar.seconds.toFloat() / maxSec.toFloat()).coerceIn(0.07f, 1f)
                    } else 0.04f
                    val animFrac by animateFloatAsState(
                        targetValue = targetFrac,
                        animationSpec = tween(320),
                        label = "barH_$idx"
                    )
                    val barHeight = (chartH * animFrac).coerceAtLeast(4.dp)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelect(idx) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .height(topLabelSlotH)
                                .padding(bottom = 4.dp),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            if ((isSelected || idx == peakIdx) && bar.seconds > 0L) {
                                Text(
                                    text = formatDurationCompact(bar.seconds),
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) skin.accent else skin.textMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(if (isSelected) 0.56f else 0.44f)
                                .widthIn(max = if (isSelected) 16.dp else 13.dp)
                                .height(barHeight)
                                .clip(
                                    RoundedCornerShape(
                                        topStart = 9.dp,
                                        topEnd = 9.dp,
                                        bottomStart = 4.dp,
                                        bottomEnd = 4.dp
                                    )
                                )
                                .background(
                                    when {
                                        bar.seconds <= 0L -> Brush.verticalGradient(
                                            listOf(statsSoftFill(skin), statsSoftFill(skin))
                                        )
                                        isSelected -> Brush.verticalGradient(
                                            listOf(skin.accent, accent2.copy(alpha = 0.88f))
                                        )
                                        bar.highlight -> Brush.verticalGradient(
                                            listOf(
                                                skin.accent.copy(alpha = 0.62f),
                                                skin.accent.copy(alpha = 0.16f)
                                            )
                                        )
                                        else -> Brush.verticalGradient(
                                            listOf(
                                                skin.text.copy(alpha = if (skin.isLight) 0.24f else 0.28f),
                                                skin.text.copy(alpha = if (skin.isLight) 0.06f else 0.08f)
                                            )
                                        )
                                    }
                                )
                        )
                    }
                }
            }

            // 均值药丸标签置于柱阵上层、紧贴虚线上方并自动停靠在较矮一侧，绝不糊在亮柱上
            if (avgSec > 0L) {
                val dashTop = topLabelSlotH + chartH * (1f - avgFraction)
                val badgeTop = (dashTop - 18.dp).coerceAtLeast(0.dp)
                Box(
                    modifier = Modifier
                        .align(if (avgBadgeStart) Alignment.TopStart else Alignment.TopEnd)
                        .padding(top = badgeTop)
                        .clip(CircleShape)
                        .background(badgeBg)
                        .border(0.6.dp, dashColor, CircleShape)
                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                ) {
                    Text(
                        text = "均值 ${formatDurationCompact(avgSec)}",
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        color = skin.textDim,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // 2) 独立 X 轴标签行：与柱区彻底解耦，100% 水平对齐且永不裁切
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            bars.forEachIndexed { idx, bar ->
                val isSelected = idx == selectedIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = bar.label,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = if (isSelected || bar.highlight) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isSelected -> skin.text
                            bar.highlight -> skin.accent
                            else -> skin.textMuted
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsSilkCurveChart(
    bars: List<StatsBar>,
    maxSec: Long,
    avgSec: Long,
    selectedIdx: Int,
    accent2: Color,
    onSelect: (Int) -> Unit
) {
    val skin = LocalSkin.current
    val dashColor = statsHairline(skin)
    val bgDot = if (skin.isLight) Color.White else Color(0xFF141822)

    Column(Modifier.fillMaxWidth()) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(114.dp)
        ) {
            val totalW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(bars.size) {
                        detectTapGestures { offset ->
                            if (bars.size <= 1) {
                                onSelect(0)
                            } else {
                                val padX = 16.dp.toPx()
                                val step = (size.width - padX * 2f) / (bars.size - 1)
                                val nearest = bars.indices.minByOrNull { i ->
                                    abs(offset.x - (padX + i * step))
                                } ?: 0
                                onSelect(nearest)
                            }
                        }
                    }
            ) {
                val w = size.width
                val h = size.height
                val padX = 16.dp.toPx()
                val padTop = 14.dp.toPx()
                val padBot = 10.dp.toPx()
                val usableH = (h - padTop - padBot).coerceAtLeast(10f)

                // 均值虚线
                if (avgSec > 0L) {
                    val avgY = padTop + (1f - (avgSec.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)) * usableH
                    drawLine(
                        color = dashColor,
                        start = Offset(0f, avgY),
                        end = Offset(w, avgY),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                    )
                }

                val step = if (bars.size > 1) (w - padX * 2f) / (bars.size - 1) else 0f
                val pts = bars.mapIndexed { i, b ->
                    val x = if (bars.size > 1) padX + i * step else w / 2f
                    val frac = (b.seconds.toFloat() / maxSec.toFloat()).coerceIn(0f, 1f)
                    Offset(x, padTop + (1f - frac) * usableH)
                }

                if (pts.size >= 2) {
                    val linePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 0 until pts.lastIndex) {
                            val p0 = pts[i]
                            val p1 = pts[i + 1]
                            val cx = (p0.x + p1.x) / 2f
                            cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                        }
                    }
                    val areaPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, h)
                        lineTo(pts.first().x, h)
                        close()
                    }
                    drawPath(
                        path = areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                skin.accent.copy(alpha = if (skin.isLight) 0.24f else 0.34f),
                                Color.Transparent
                            ),
                            startY = padTop,
                            endY = h
                        )
                    )
                    drawPath(
                        path = linePath,
                        brush = Brush.horizontalGradient(listOf(skin.accent, accent2)),
                        style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                // 选中点竖向引导虚线
                val selPt = pts.getOrNull(selectedIdx)
                if (selPt != null) {
                    drawLine(
                        color = skin.accent.copy(alpha = 0.42f),
                        start = selPt,
                        end = Offset(selPt.x, h),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                    )
                }

                // 节点圆点
                pts.forEachIndexed { idx, p ->
                    val sel = idx == selectedIdx
                    if (sel) {
                        drawCircle(
                            color = skin.accent.copy(alpha = 0.24f),
                            radius = 10.dp.toPx(),
                            center = p
                        )
                        drawCircle(
                            color = skin.accent,
                            radius = 5.dp.toPx(),
                            center = p
                        )
                        drawCircle(
                            color = Color.White,
                            radius = 2.2.dp.toPx(),
                            center = p
                        )
                    } else {
                        drawCircle(
                            color = bgDot,
                            radius = 3.5.dp.toPx(),
                            center = p
                        )
                        drawCircle(
                            color = skin.accent.copy(alpha = 0.8f),
                            radius = 3.5.dp.toPx(),
                            center = p,
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
            }
            // 使用 totalW 避免未使用警告
            if (totalW < 0f) Unit
        }

        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            bars.forEachIndexed { idx, bar ->
                val sel = idx == selectedIdx
                Text(
                    text = bar.label,
                    fontSize = 10.5.sp,
                    fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (sel) skin.accent else skin.textMuted,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(idx) }
                )
            }
        }
    }
}

/**
 * 3. 「挚爱歌手」荣誉聚光卡（Top 1 带圆形封面与占比圆环）+ 纤细丝绸进度列表。
 */
@Composable
private fun StatsArtistsCard(
    vm: SonanceViewModel,
    summary: StatsSummary,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = statsAccentSecondary(skin)
    val topArtist = summary.topArtists.first()
    val totalArtistPlays = summary.topArtists.sumOf { it.second }.coerceAtLeast(1)
    val sharePct = ((topArtist.second.toFloat() / totalArtistPlays.toFloat()) * 100f)
        .roundToInt()
        .coerceIn(1, 100)

    val topArtistSong = remember(topArtist.first, summary.topSongs, vm.songs.size) {
        findArtistRepresentativeSong(vm, summary, topArtist.first)
    }

    val restArtists = summary.topArtists.drop(1)
    val visibleRest = if (expanded) restArtists else restArtists.take(5)
    val maxPlays = topArtist.second.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(statsGlassBg(skin))
            .border(0.75.dp, statsGlassBorder(skin), RoundedCornerShape(22.dp))
            .padding(14.dp)
    ) {
        // 头号挚爱歌手聚光卡
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(17.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            skin.accent.copy(alpha = if (skin.isLight) 0.11f else 0.18f),
                            Color.Transparent
                        )
                    )
                )
                .border(0.7.dp, statsGlassBorder(skin), RoundedCornerShape(17.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(Modifier.size(48.dp)) {
                CoverArt(
                    albumId = topArtistSong?.albumId ?: -1L,
                    seed = topArtistSong?.let { "${it.title}:${it.artist}" } ?: topArtist.first,
                    cornerRadius = 24.dp,
                    sizePx = 180,
                    sourceUri = topArtistSong?.uri,
                    songId = topArtistSong?.id ?: -1L,
                    coverKey = topArtistSong?.let { OnlineCover.keyOf(it.title, it.artist) },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFFCE3A6), Color(0xFFD89D42))))
                        .border(1.4.dp, skin.bg, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "1",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF241605)
                    )
                }
            }

            Column(Modifier.weight(1f)) {
                Text(
                    text = "本周期头号挚爱",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = topArtist.first,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "累计播放 ${topArtist.second} 次 · 占榜单 $sharePct%",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    maxLines = 1
                )
            }

            // 占比小圆环仪表
            Box(
                modifier = Modifier.size(42.dp),
                contentAlignment = Alignment.Center
            ) {
                val trackColor = statsSoftFill(skin)
                Canvas(Modifier.fillMaxSize()) {
                    val strokeW = 3.2.dp.toPx()
                    val inset = strokeW / 2f
                    val arcSize = Size(size.width - strokeW, size.height - strokeW)
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeW)
                    )
                    drawArc(
                        brush = Brush.sweepGradient(listOf(skin.accent, accent2, skin.accent)),
                        startAngle = -90f,
                        sweepAngle = (sharePct / 100f) * 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = "$sharePct%",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.text
                )
            }
        }

        if (visibleRest.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            visibleRest.forEachIndexed { idx, (artist, plays) ->
                val rank = idx + 2
                if (idx > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 30.dp)
                            .height(0.5.dp)
                            .background(statsHairline(skin))
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "$rank",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = when (rank) {
                            2 -> RankSilver
                            3 -> RankBronze
                            else -> skin.textMuted
                        },
                        modifier = Modifier.width(20.dp)
                    )
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = skin.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(86.dp)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(statsSoftFill(skin))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((plays.toFloat() / maxPlays.toFloat()).coerceIn(0.10f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(skin.accent.copy(alpha = 0.88f), accent2.copy(alpha = 0.65f))
                                    )
                                )
                        )
                    }
                    Text(
                        text = "$plays 次",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textDim,
                        maxLines = 1
                    )
                }
            }
        }

        if (restArtists.size > 5) {
            Spacer(Modifier.height(6.dp))
            StatsExpandPill(
                text = if (expanded) "收起歌手榜" else "展开全部 Top ${summary.topArtists.size}",
                onClick = onToggleExpand
            )
        }
    }
}

/**
 * 4. 「单曲循环榜」：补齐真实专辑封面、金/银/铜三甲排名、Top 1 微光底衬与热度短条。
 */
@Composable
private fun StatsTopSongsCard(
    vm: SonanceViewModel,
    summary: StatsSummary,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val skin = LocalSkin.current
    val visibleSongs = if (expanded) summary.topSongs else summary.topSongs.take(8)
    val maxPlays = summary.topSongs.first().plays.coerceAtLeast(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(statsGlassBg(skin))
            .border(0.75.dp, statsGlassBorder(skin), RoundedCornerShape(22.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
    ) {
        visibleSongs.forEachIndexed { index, stat ->
            val song = remember(stat.songId, vm.songs.size) { vm.songById(stat.songId) }
            val isTop1 = index == 0
            if (index > 1) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 74.dp, end = 6.dp)
                        .height(0.5.dp)
                        .background(statsHairline(skin))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .then(
                        if (isTop1) Modifier.background(
                            Brush.horizontalGradient(
                                listOf(
                                    skin.accent.copy(alpha = if (skin.isLight) 0.11f else 0.16f),
                                    Color.Transparent
                                )
                            )
                        ) else Modifier
                    )
                    .clickable {
                        if (song != null) {
                            val queue = summary.topSongs
                                .mapNotNull { vm.songById(it.songId) }
                                .ifEmpty { listOf(song) }
                            vm.playFrom(queue, song)
                        } else {
                            vm.showToast("这首歌已不在本地曲库")
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${index + 1}",
                    fontSize = if (isTop1) 14.sp else 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = when (index) {
                        0 -> RankGold
                        1 -> RankSilver
                        2 -> RankBronze
                        else -> skin.textMuted
                    },
                    modifier = Modifier.width(22.dp)
                )

                CoverArt(
                    albumId = song?.albumId ?: -1L,
                    seed = "${stat.title}:${stat.artist}",
                    cornerRadius = 10.dp,
                    sizePx = 160,
                    sourceUri = song?.uri,
                    songId = stat.songId,
                    coverKey = OnlineCover.keyOf(stat.title, stat.artist),
                    modifier = Modifier.size(42.dp)
                )

                Column(Modifier.weight(1f)) {
                    Text(
                        text = stat.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isTop1) FontWeight.SemiBold else FontWeight.Medium,
                        color = skin.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = stat.artist.ifBlank { "未知艺术家" },
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${stat.plays} 次",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isTop1) skin.accent else skin.textDim
                    )
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(statsSoftFill(skin))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth((stat.plays.toFloat() / maxPlays.toFloat()).coerceIn(0.16f, 1f))
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(if (isTop1) skin.accent else skin.accent.copy(alpha = 0.68f))
                        )
                    }
                }
            }
            if (isTop1 && visibleSongs.size > 1) {
                Spacer(Modifier.height(3.dp))
            }
        }

        if (summary.topSongs.size > 8) {
            Spacer(Modifier.height(8.dp))
            StatsExpandPill(
                text = if (expanded) "收起单曲榜" else "展开全部 Top ${summary.topSongs.size}",
                onClick = onToggleExpand
            )
        }
    }
}

@Composable
private fun StatsExpandPill(text: String, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(statsSoftFill(skin))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = skin.textDim
        )
    }
}

private fun findArtistRepresentativeSong(
    vm: SonanceViewModel,
    summary: StatsSummary,
    artistName: String
): Song? {
    summary.topSongs.firstOrNull {
        it.artist.equals(artistName, ignoreCase = true) ||
            it.artist.contains(artistName, ignoreCase = true)
    }?.let { stat ->
        vm.songById(stat.songId)?.let { return it }
    }
    return vm.songs.firstOrNull {
        it.artist.equals(artistName, ignoreCase = true) ||
            it.artist.contains(artistName, ignoreCase = true)
    }
}

private fun formatDurationCompact(seconds: Long): String {
    if (seconds <= 0L) return "0m"
    val mins = (seconds / 60L).coerceAtLeast(1L)
    return if (mins >= 60L) "${mins / 60L}h${mins % 60L}m" else "${mins}m"
}

private fun formatDurationVerbose(seconds: Long): String {
    if (seconds <= 0L) return "0 分钟"
    val mins = (seconds / 60L).coerceAtLeast(1L)
    return if (mins >= 60L) "${mins / 60L} 小时 ${mins % 60L} 分钟" else "$mins 分钟"
}

/**
 * 「最近播放」页顶部的本周概览卡（与新版听歌统计页视觉统一）：
 * 左侧超大时长 + 连续/最爱摘要，右侧微型 7 日节律声柱，点击直达完整声迹报告。
 */
@Composable
fun WeekOverviewCard(
    vm: SonanceViewModel,
    onOpenStats: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val accent2 = statsAccentSecondary(skin)
    val summary = remember(vm.statsRevision) { vm.listenStatsSummary(StatsRange.WEEK) }
    if (summary.totalSeconds <= 0L && summary.totalPlays <= 0) return

    val maxSec = (summary.bars.maxOfOrNull { it.seconds } ?: 0L).coerceAtLeast(1L)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(statsGlassBg(skin, strong = true))
            .border(0.75.dp, statsGlassBorder(skin, highlighted = true), RoundedCornerShape(20.dp))
            .clickable(onClick = onOpenStats)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_set_motion),
                    contentDescription = null,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "本周听歌足迹 · 完整报告",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent,
                    maxLines = 1
                )
                Icon(
                    imageVector = SonanceIcons.ChevronDown,
                    contentDescription = null,
                    tint = skin.accent,
                    modifier = Modifier.size(12.dp).rotate(-90f)
                )
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = summary.totalText,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            val meta = buildString {
                append("播放 ${summary.totalPlays} 次")
                if (summary.streakDays > 0) append(" · 连续 ${summary.streakDays} 天")
                summary.topArtists.firstOrNull()?.let { (a, _) -> append(" · 最爱 $a") }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // 右侧微型 7 日节律声柱
        Row(
            modifier = Modifier
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(statsSoftFill(skin))
                .padding(horizontal = 7.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            summary.bars.forEach { bar ->
                val frac = if (bar.seconds > 0L) {
                    (bar.seconds.toFloat() / maxSec.toFloat()).coerceIn(0.18f, 1f)
                } else 0.14f
                Box(
                    modifier = Modifier
                        .width(4.5.dp)
                        .fillMaxHeight(frac)
                        .clip(CircleShape)
                        .background(
                            if (bar.seconds <= 0L) {
                                Brush.verticalGradient(
                                    listOf(skin.text.copy(alpha = 0.14f), skin.text.copy(alpha = 0.14f))
                                )
                            } else {
                                Brush.verticalGradient(
                                    listOf(
                                        skin.accent.copy(alpha = if (bar.highlight) 1f else 0.78f),
                                        accent2.copy(alpha = if (bar.highlight) 0.85f else 0.45f)
                                    )
                                )
                            }
                        )
                )
            }
        }
    }
}
