package com.sonance.player.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.data.AudioTechSpec
import com.sonance.player.data.HiResQuality
import com.sonance.player.data.OnlineSources
import com.sonance.player.data.Song
import com.sonance.player.data.formatSize
import com.sonance.player.ui.theme.HiResBadgeSize
import com.sonance.player.ui.theme.LocalSkin

/**
 * 封面右下角音质分级档位（同时覆盖在线流与本地/已下载音频文件）。
 */
enum class AudioQualityTier {
    HI_RES,
    SQ,
    HQ,
    STANDARD,
    TRIAL
}

/** 音质徽章展示信息：[tier] 决定专属视觉样式，[subLabel] 为徽章副标，[detailLabel] 为题跋落款完整文案。 */
@Immutable
data class AudioQualityBadgeInfo(
    val tier: AudioQualityTier,
    val primaryLabel: String,
    val subLabel: String,
    val detailLabel: String
)

/** 在线音质标签分类纯函数（供 UI 与单测共用）。 */
internal fun classifyOnlineQualityBadge(label: String?): AudioQualityBadgeInfo? {
    val clean = label?.trim().orEmpty()
    if (clean.isEmpty()) return null
    val raw = clean.lowercase(Locale.ROOT)
    return when {
        raw.contains("试听") -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.TRIAL,
            primaryLabel = "试听",
            subLabel = "PREVIEW",
            detailLabel = "试听"
        )
        raw.contains("hi-res") || raw.contains("hires") || raw.contains("母带") ||
            raw.contains("臻品") || raw.contains("master") || raw.contains("dsd") ||
            raw.contains("24bit") || raw.contains("96khz") || raw.contains("192khz") -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.HI_RES,
            primaryLabel = "Hi·Res",
            subLabel = "AUDIO",
            detailLabel = clean
        )
        raw.contains("无损") || raw.contains("flac") || raw.contains("sq") ||
            raw.contains("lossless") || raw.contains("alac") || raw.contains("wav") -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.SQ,
            primaryLabel = "SQ",
            subLabel = if (raw.contains("flac")) "FLAC" else "无损",
            detailLabel = if (clean == "SQ") "SQ 无损" else clean
        )
        raw.contains("320") || raw.contains("hq") || raw.contains("极高") ||
            raw.contains("高品") || raw.contains("256") -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.HQ,
            primaryLabel = "HQ",
            subLabel = when {
                raw.contains("320") -> "320K"
                raw.contains("256") -> "256K"
                else -> "极高"
            },
            detailLabel = clean
        )
        else -> {
            val shortTag = when {
                raw.contains("192") -> "192K"
                raw.contains("128") -> "128K"
                else -> clean.take(6).uppercase(Locale.ROOT)
            }
            AudioQualityBadgeInfo(
                tier = AudioQualityTier.STANDARD,
                primaryLabel = shortTag,
                subLabel = "标准",
                detailLabel = clean
            )
        }
    }
}

/** 本地 / 已下载音频技术规格分类纯函数（供 UI 与单测共用）。 */
internal fun classifyLocalQualityBadge(song: Song, spec: AudioTechSpec?): AudioQualityBadgeInfo {
    val ext = HiResQuality.extractExtension(song.displayName)
    val fmt = (spec?.formatLabel?.takeIf { it.isNotBlank() && it != "未知" }
        ?: HiResQuality.inferFormatLabel(song.displayName, spec?.mimeType)).ifBlank { "AUDIO" }
    val isDsd = ext == "dsf" || ext == "dff" || fmt.equals("DSD", ignoreCase = true)
    val isLossless = spec?.isLossless ?: HiResQuality.isLosslessExtension(song.displayName)
    val sr = spec?.sampleRateHz ?: 0
    val bd = spec?.bitDepth ?: 0
    val kbps = when {
        spec != null && spec.bitrateBps > 0 -> (spec.bitrateBps + 500) / 1000
        song.durationMs >= 5_000L && song.sizeBytes > 0L -> ((song.sizeBytes * 8L) / song.durationMs).toInt()
        else -> 0
    }
    return when {
        isDsd || (isLossless && (sr >= 88_200 || bd >= 24)) || sr >= 88_200 -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.HI_RES,
            primaryLabel = "Hi·Res",
            subLabel = "AUDIO",
            detailLabel = spec?.summarySpecText() ?: "Hi-Res $fmt"
        )
        isLossless -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.SQ,
            primaryLabel = "SQ",
            subLabel = fmt.take(4),
            detailLabel = spec?.summarySpecText() ?: "SQ $fmt"
        )
        kbps >= 250 -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.HQ,
            primaryLabel = "HQ",
            subLabel = if (kbps >= 300) "320K" else "${kbps}K",
            detailLabel = if (kbps > 0) "${kbps}k $fmt" else "HQ $fmt"
        )
        else -> AudioQualityBadgeInfo(
            tier = AudioQualityTier.STANDARD,
            primaryLabel = if (kbps in 64..249) "${kbps}K" else fmt.take(4),
            subLabel = fmt.take(4),
            detailLabel = if (kbps > 0) "${kbps}k $fmt" else fmt
        )
    }
}

/**
 * 统一解析当前曲目的音质分级徽章（在线播放与本地/已下载文件均生效）。
 * - 在线流优先读真实流音质标签；若已下载到本地文件（`isLocal` 或 `content://` / `file://` URI）
 *   则异步探测真实音频轨头并缓存，下载成功后绝不消失。
 */
@Composable
fun rememberAudioQualityBadge(song: Song, streamQuality: String?): AudioQualityBadgeInfo? {
    val context = LocalContext.current
    val isLocalUri = song.isLocal || song.uri.scheme == "content" || song.uri.scheme == "file"

    if (!song.isLocal) {
        val onlineLabel = streamQuality ?: remember(song.source, song.remoteId) {
            song.remoteId?.let { rid -> OnlineSources.byId(song.source)?.streamQualityLabel(rid) }
        }
        val onlineBadge = remember(onlineLabel) { classifyOnlineQualityBadge(onlineLabel) }
        if (onlineBadge != null) return onlineBadge
        if (!isLocalUri) return null
    }

    var spec by remember(song.id, song.sizeBytes, song.uri) {
        mutableStateOf<AudioTechSpec?>(HiResQuality.peekAudioTechSpec(song))
    }
    LaunchedEffect(song.id, song.sizeBytes, song.uri) {
        if (spec == null) {
            spec = HiResQuality.probeAudioTechSpec(context, song)
        }
    }
    return remember(song.id, song.displayName, song.sizeBytes, song.durationMs, spec) {
        classifyLocalQualityBadge(song, spec)
    }
}

/**
 * 统一解析播放页音质徽章（经典 / 封面墙 / 宣纸诗画三套布局共用）：
 * - [forceGoldBadge] == true（「强制开启小金标」打开）：沿用原逻辑，高音质（320k / 无损 / Hi-Res）均统一展示经典「Hi·Res AUDIO」小金标；
 * - [forceGoldBadge] == false（「强制开启小金标」关闭）：严格按宣纸诗画分级逻辑展示（Hi·Res / SQ 无损 / HQ 320K / 标准 / 试听）。
 */
@Composable
fun rememberEffectiveQualityBadge(
    song: Song,
    streamQuality: String?,
    forceGoldBadge: Boolean
): AudioQualityBadgeInfo? {
    val tiered = rememberAudioQualityBadge(song = song, streamQuality = streamQuality)
    if (!forceGoldBadge) return tiered
    val goldVisible = rememberHiResBadgeVisible(song = song, streamQuality = streamQuality)
    if (!goldVisible) return null
    return AudioQualityBadgeInfo(
        tier = AudioQualityTier.HI_RES,
        primaryLabel = "Hi·Res",
        subLabel = "AUDIO",
        detailLabel = tiered?.detailLabel ?: "Hi-Res AUDIO"
    )
}

/**
 * 分级音质徽章组件：
 * - [AudioQualityTier.HI_RES] → 经典黑金 JAS「Hi·Res AUDIO」小金标；
 * - [AudioQualityTier.SQ] → 墨翠鎏金「SQ · FLAC / 无损」无损印章；
 * - [AudioQualityTier.HQ] → 青黛银边「HQ · 320K」高品质印章；
 * - [AudioQualityTier.STANDARD] / [AudioQualityTier.TRIAL] → 素墨微印（128K / 192K / MP3 / 试听）。
 * 统一受设置中的「小金标尺寸」（[badgeSize]）等比缩放控制。
 */
@Composable
fun TieredAudioQualityBadge(
    info: AudioQualityBadgeInfo,
    badgeSize: HiResBadgeSize = HiResBadgeSize.MEDIUM,
    modifier: Modifier = Modifier
) {
    if (info.tier == AudioQualityTier.HI_RES) {
        HiResGoldBadge(badgeSize = badgeSize, modifier = modifier)
        return
    }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.8f)
    val scale = badgeSize.badgeDp / 24f
    val sealShape = RoundedCornerShape((3.5f * scale).dp)

    val (bgTop, bgBot, borderCol, primaryCol, subCol) = when (info.tier) {
        AudioQualityTier.SQ -> listOf(
            Color(0xFF1A2A24),
            Color(0xFF0E1714),
            Color(0xFFE8C06A).copy(alpha = 0.80f),
            Color(0xFFF6D68A),
            Color(0xFFC3DFD3)
        )
        AudioQualityTier.HQ -> listOf(
            Color(0xFF182430),
            Color(0xFF0E161E),
            Color(0xFF8AB8B2).copy(alpha = 0.78f),
            Color(0xFFE2F2EF),
            Color(0xFF9AC5BF)
        )
        AudioQualityTier.TRIAL -> listOf(
            Color(0xFF2B1C1A),
            Color(0xFF1A1110),
            Color(0xFFD98778).copy(alpha = 0.72f),
            Color(0xFFF6C8BE),
            Color(0xFFD69F94)
        )
        else -> listOf(
            Color(0xFF22201D),
            Color(0xFF141311),
            Color(0xFFCFC3B0).copy(alpha = 0.52f),
            Color(0xFFE6DDD0),
            Color(0xFFB5AA9A)
        )
    }

    val outerShape = RoundedCornerShape((4.5f * scale).dp)
    Box(
        modifier = modifier
            .shadow(
                elevation = (3f * scale).dp,
                shape = outerShape,
                ambientColor = Color.Black.copy(alpha = 0.30f),
                spotColor = Color.Black.copy(alpha = 0.42f)
            )
            .clip(outerShape)
            .background(Color(0xFF100B0F).copy(alpha = 0.54f))
            .padding((2f * scale).dp)
    ) {
        Column(
            modifier = Modifier
                .size((24f * scale).dp)
                .clip(sealShape)
                .background(Brush.verticalGradient(listOf(bgTop, bgBot)))
                .border((0.8f * scale).dp, borderCol, sealShape)
                .padding(horizontal = (1.5f * scale).dp, vertical = (1.5f * scale).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = info.primaryLabel,
                color = primaryCol,
                fontSize = (if (info.primaryLabel.length <= 2) 8.4f else 6.2f).let { (it * scale / fontScale).sp },
                lineHeight = (8.8f * scale / fontScale).sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = (-0.2f * scale).sp,
                maxLines = 1,
                softWrap = false
            )
            Box(
                modifier = Modifier
                    .padding(vertical = (1.1f * scale).dp)
                    .fillMaxWidth(0.72f)
                    .size(height = (0.6f * scale).dp, width = (16f * scale).dp)
                    .background(borderCol.copy(alpha = 0.55f))
            )
            Text(
                text = info.subLabel,
                color = subCol,
                fontSize = (4.6f * scale / fontScale).sp,
                lineHeight = (5.0f * scale / fontScale).sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.SansSerif,
                letterSpacing = (0.2f * scale).sp,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * 解析当前歌是否应该在封面上点亮「Hi-Res AUDIO」小金标。
 * - 在线歌直接读取真实流音质标签（Hi-Res / 无损 / 320k）；
 * - 本地歌优先同步判断扩展名与探测缓存，否则异步读音频头并缓存结果。
 */
@Composable
fun rememberHiResBadgeVisible(song: Song, streamQuality: String?): Boolean {
    val context = LocalContext.current
    if (!song.isLocal) {
        val label = streamQuality ?: remember(song.source, song.remoteId) {
            song.remoteId?.let { rid -> OnlineSources.byId(song.source)?.streamQualityLabel(rid) }
        }
        return HiResQuality.shouldHighlightOnlineQuality(label)
    }

    var localShow by remember(song.id, song.sizeBytes) {
        mutableStateOf(HiResQuality.peekLocalBadge(song) == true)
    }
    LaunchedEffect(song.id, song.sizeBytes) {
        localShow = HiResQuality.peekLocalBadge(song) ?: HiResQuality.probeLocalBadge(context, song)
    }
    return localShow
}

/** 播放页 USB 独占徽标状态，通过 CompositionLocal 供经典 / 封面墙 / 宣纸诗画三套布局统一放置在小金标左侧。 */
@Immutable
data class UsbExclusiveBadgeState(
    val active: Boolean = false,
    /** 已检测到 USB DAC 接入但尚未开启独占时为 true，以暗银待命态展示以便一键进入独占设置页。 */
    val standby: Boolean = false,
    val onClick: () -> Unit = {}
)

val LocalUsbExclusiveBadge = compositionLocalOf { UsbExclusiveBadgeState() }

/**
 * 精致黑曜钛金「USB · DAC」硬件独占印章：
 * 与 [HiResGoldBadge] 同高（`hiResBadgeTotalDp(badgeSize)`）、同暗色外衬框与香槟金拉丝细边，
 * 放置在小金标左侧组成对称的发烧友双联徽章。
 */
@Composable
fun UsbExclusiveDacBadge(
    badgeSize: HiResBadgeSize = HiResBadgeSize.MEDIUM,
    standby: Boolean = LocalUsbExclusiveBadge.current.standby,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.8f)
    val scale = badgeSize.badgeDp / 24f
    val outerShape = RoundedCornerShape((4.5f * scale).dp)
    val innerShape = RoundedCornerShape((3f * scale).dp)
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    val borderColors = if (standby) {
        listOf(Color(0xFFC4CCD1), Color(0xFF7D8890), Color(0xFF4F575D))
    } else {
        listOf(Color(0xFFFFF1B0), Color(0xFFF0B828), Color(0xFF9C6D14))
    }
    val iconColors = if (standby) {
        listOf(Color(0xFFE0E5E8), Color(0xFF9EA8AE), Color(0xFF6B747B))
    } else {
        listOf(Color(0xFFFFF5BC), Color(0xFFF6C030), Color(0xFFD29312))
    }
    val titleColor = if (standby) Color(0xFFD8DEE2) else Color(0xFFFFEC9E)
    val subColor = if (standby) Color(0xFF96A0A8) else Color(0xFFDDA72E)

    Box(
        modifier = modifier
            .shadow(
                elevation = (3f * scale).dp,
                shape = outerShape,
                ambientColor = Color.Black.copy(alpha = 0.30f),
                spotColor = Color.Black.copy(alpha = 0.42f)
            )
            .clip(outerShape)
            .background(Color(0xFF100B0F).copy(alpha = 0.56f))
            .then(clickMod)
            .padding((2f * scale).dp)
    ) {
        Row(
            modifier = Modifier
                .height((24f * scale).dp)
                .clip(innerShape)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color(0xFF2B2428), Color(0xFF181316), Color(0xFF120E10))
                    )
                )
                .border(
                    width = (0.8f * scale).dp,
                    brush = Brush.linearGradient(colors = borderColors),
                    shape = innerShape
                )
                .padding(horizontal = (4.8f * scale).dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy((3.5f * scale).dp)
        ) {
            // 精致香槟金 / 暗银 USB-IF 三叉戟徽记（底部圆点 + 锐角箭头 + 左圆节点 + 右方节点）
            Canvas(modifier = Modifier.size((11.5f * scale).dp)) {
                val w = size.width
                val h = size.height
                val goldBrush = Brush.verticalGradient(colors = iconColors)
                val sw = (1.1f * scale).dp.toPx()

                // 主轴
                drawLine(
                    brush = goldBrush,
                    start = Offset(w * 0.5f, h * 0.86f),
                    end = Offset(w * 0.5f, h * 0.16f),
                    strokeWidth = sw,
                    cap = StrokeCap.Round
                )
                // 顶部实心三角箭头
                val arrow = Path().apply {
                    moveTo(w * 0.5f, h * 0.04f)
                    lineTo(w * 0.34f, h * 0.24f)
                    lineTo(w * 0.66f, h * 0.24f)
                    close()
                }
                drawPath(arrow, brush = goldBrush)

                // 左弧分支 + 圆节点
                val leftBranch = Path().apply {
                    moveTo(w * 0.5f, h * 0.68f)
                    quadraticTo(w * 0.20f, h * 0.60f, w * 0.20f, h * 0.42f)
                }
                drawPath(
                    path = leftBranch,
                    brush = goldBrush,
                    style = Stroke(width = sw * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(
                    brush = goldBrush,
                    radius = w * 0.11f,
                    center = Offset(w * 0.20f, h * 0.39f)
                )

                // 右弧分支 + 精雕小方节点
                val rightBranch = Path().apply {
                    moveTo(w * 0.5f, h * 0.56f)
                    quadraticTo(w * 0.80f, h * 0.50f, w * 0.80f, h * 0.34f)
                }
                drawPath(
                    path = rightBranch,
                    brush = goldBrush,
                    style = Stroke(width = sw * 0.85f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                val sq = w * 0.19f
                drawRoundRect(
                    brush = goldBrush,
                    topLeft = Offset(w * 0.80f - sq / 2f, h * 0.31f - sq / 2f),
                    size = Size(sq, sq),
                    cornerRadius = CornerRadius(sq * 0.22f, sq * 0.22f)
                )

                // 底部原点
                drawCircle(
                    brush = goldBrush,
                    radius = w * 0.13f,
                    center = Offset(w * 0.5f, h * 0.86f)
                )
            }

            Column(
                modifier = Modifier.fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = "USB",
                    color = titleColor,
                    fontSize = (6.4f * scale / fontScale).sp,
                    lineHeight = (6.8f * scale / fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = (0.3f * scale).sp,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "DAC",
                    color = subColor,
                    fontSize = (4.5f * scale / fontScale).sp,
                    lineHeight = (5.0f * scale / fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = (0.5f * scale).sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/** 返回小金标含外底衬框在内的总占高，供播放页精确对齐封面外右下角位置。 */
fun hiResBadgeTotalDp(badgeSize: HiResBadgeSize): Dp {
    val scale = badgeSize.badgeDp / 24f
    return (28f * scale).dp
}

/**
 * 经典 JAS 黑金小金标（上黄黑字「Hi·Res」+ 金色微笑分割弧线 + 下黑金字「AUDIO」）。
 * 外层带极轻暗色微底衬框，支持小 / 中 / 大三档矢量等比缩放。
 */
@Composable
fun HiResGoldBadge(
    badgeSize: HiResBadgeSize = HiResBadgeSize.SMALL,
    modifier: Modifier = Modifier
) {
    // 固定尺寸徽章文字不随系统大字体膨胀撑破，按 fontScale 反比归一化字号
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(0.8f)
    val scale = badgeSize.badgeDp / 24f
    val sealShape = RoundedCornerShape((3f * scale).dp)

    val outerShape = RoundedCornerShape((4.5f * scale).dp)
    Box(
        modifier = modifier
            .shadow(
                elevation = (3f * scale).dp,
                shape = outerShape,
                ambientColor = Color.Black.copy(alpha = 0.30f),
                spotColor = Color.Black.copy(alpha = 0.42f)
            )
            .clip(outerShape)
            .background(Color(0xFF100B0F).copy(alpha = 0.54f))
            .padding((2f * scale).dp)
    ) {
        Box(
            modifier = Modifier
                .size((24f * scale).dp)
                .clip(sealShape)
                .border((0.8f * scale).dp, Color(0xFFF4B71A).copy(alpha = 0.72f), sealShape)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFFFF4AD), Color(0xFFFFD52E), Color(0xFFD98E00)),
                        start = Offset.Zero,
                        end = Offset(w, h)
                    )
                )
                val curveY = h * 0.53f
                val dipY = h * 0.74f
                val darkBottom = Path().apply {
                    moveTo(0f, curveY)
                    quadraticTo(w * 0.5f, dipY, w, curveY)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(darkBottom, color = Color(0xFF1D1417))

                val seamHighlight = Path().apply {
                    moveTo(0f, curveY)
                    quadraticTo(w * 0.5f, dipY, w, curveY)
                }
                drawPath(
                    path = seamHighlight,
                    color = Color(0xFFFFDE63),
                    style = Stroke(width = (0.9f * scale).dp.toPx())
                )
            }
            Column(Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(0.56f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Hi·Res",
                        color = Color(0xFF1D1417),
                        fontSize = (6.8f * scale / fontScale).sp,
                        lineHeight = (7.2f * scale / fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = (-0.35f * scale).sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(0.44f)
                        .fillMaxWidth()
                        .padding(top = (1f * scale).dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "AUDIO",
                        color = Color(0xFFF6B818),
                        fontSize = (4.4f * scale / fontScale).sp,
                        lineHeight = (4.8f * scale / fontScale).sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.SansSerif,
                        letterSpacing = (0.3f * scale).sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * 歌曲音频技术规格卡片（供长按菜单的「识别到歌曲」与「编辑歌曲信息」共享）。
 * 展示格式、占用大小、比特率以及采样率 / 位深（如 `16bit / 44.1kHz FLAC`）。
 */
@Composable
fun SongAudioSpecCard(
    song: Song,
    modifier: Modifier = Modifier
) {
    if (!song.isLocal) return
    val context = LocalContext.current
    val skin = LocalSkin.current
    var spec by remember(song.id, song.sizeBytes) {
        mutableStateOf<AudioTechSpec?>(HiResQuality.peekAudioTechSpec(song))
    }
    LaunchedEffect(song.id, song.sizeBytes) {
        if (spec == null) {
            spec = HiResQuality.probeAudioTechSpec(context, song)
        }
    }

    val currentSpec = spec
    val formatLabel = currentSpec?.formatLabel ?: HiResQuality.inferFormatLabel(song.displayName, null)
    val summaryText = currentSpec?.summarySpecText() ?: "$formatLabel · 读取中…"
    val sizeText = formatSize(song.sizeBytes)
    val bitrateText = currentSpec?.bitrateText() ?: "读取中…"
    val sampleBitText = when {
        currentSpec == null -> "读取中…"
        currentSpec.bitDepth > 0 && currentSpec.sampleRateHz > 0 ->
            "${currentSpec.bitDepth}bit / ${HiResQuality.formatSampleRateKHz(currentSpec.sampleRateHz)}"
        currentSpec.sampleRateHz > 0 ->
            HiResQuality.formatSampleRateKHz(currentSpec.sampleRateHz)
        currentSpec.bitDepth > 0 -> "${currentSpec.bitDepth}bit"
        else -> "未知"
    }
    val showGoldBadge = currentSpec?.let { HiResQuality.shouldHighlightLocalAudio(song, it) }
        ?: HiResQuality.isLosslessExtension(song.displayName)

    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.surface2.copy(alpha = 0.72f))
            .border(0.8.dp, skin.border, shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = summaryText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = skin.text
            )
            if (showGoldBadge) {
                HiResGoldBadge()
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpecMetaCell("格式", formatLabel, Modifier.weight(1f))
            SpecMetaCell("占用大小", sizeText, Modifier.weight(1f))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpecMetaCell("比特率", bitrateText, Modifier.weight(1f))
            SpecMetaCell("采样 / 位深", sampleBitText, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SpecMetaCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = skin.textDim
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = skin.text
        )
    }
}
