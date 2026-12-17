package com.sonance.player.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sonance.player.R
import com.sonance.player.data.SponsorEntry
import com.sonance.player.data.SponsorRepository
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.SonanceViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val SYSTEM_SITE_URL = "https://ssyinyue.netlify.app/"
private const val SYSTEM_SITE_HOST = "ssyinyue.netlify.app"
private const val REGULAR_COLLAPSE_LIMIT = 30

private data class AmbientStarDot(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val isGold: Boolean,
    val phaseOffset: Float
)

private val AMBIENT_STAR_DOTS: List<AmbientStarDot> = buildList {
    var seed = 42L
    for (i in 0 until 34) {
        seed = (seed * 16807L) % 2147483647L
        val x = ((seed % 940L) / 1000f) + 0.03f
        seed = (seed * 16807L) % 2147483647L
        val y = ((seed % 760L) / 1000f) + 0.04f
        val r = 0.75f + (i % 3) * 0.45f
        add(
            AmbientStarDot(
                xFrac = x,
                yFrac = y,
                radiusDp = r,
                isGold = i % 5 == 0,
                phaseOffset = (i * 0.37f) % 1f
            )
        )
    }
}

/**
 * 「设置 → 系统」页签首屏融合主体：
 * 1. 顶部可折叠「山水有清音」卡片（整合版本号、导出基线、官网、手动同步名单、署名彩蛋）；
 * 2. C 位「赞赏致谢 · 山水星河」星幕墙（多节点 jsDelivr 静默更新 + 本地兜底 + 6 层轻 GPU 动效）；
 * 3. 底部直白「加入致谢名单 · 支持作者」卡片（点一下直接弹出微信赞赏码底窗，零二级跳转）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SystemSponsorsFusedContent(
    vm: SonanceViewModel,
    initialOpenDonate: Boolean = false,
    onDonateSheetHandled: () -> Unit = {}
) {
    val context = LocalContext.current
    val skin = LocalSkin.current
    val scope = rememberCoroutineScope()

    var sponsors by remember { mutableStateOf(SponsorRepository.loadCachedOrBuiltin(context)) }
    var syncing by remember { mutableStateOf(false) }
    var selectedSponsor by remember { mutableStateOf<Pair<Int, SponsorEntry>?>(null) }
    var showDonateSheet by remember { mutableStateOf(false) }

    LaunchedEffect(initialOpenDonate) {
        if (initialOpenDonate) {
            showDonateSheet = true
            onDonateSheetHandled()
        }
    }

    // 进入系统页签后后台静默尝试拉取 jsDelivr / GitHub 最新 sponsors.json（带 6 小时冷却）
    LaunchedEffect(Unit) {
        val remote = SponsorRepository.refreshIfNeeded(context, force = false)
        if (remote != null) {
            sponsors = remote
        }
    }

    // 1. 顶部可展开的「山水有清音」品牌与关于卡片
    SystemBrandAboutAccordion(
        vm = vm,
        syncing = syncing,
        onManualSyncSponsors = {
            if (syncing) return@SystemBrandAboutAccordion
            syncing = true
            scope.launch {
                val updated = SponsorRepository.refreshIfNeeded(context, force = true)
                syncing = false
                if (updated != null) {
                    sponsors = updated
                    Toast.makeText(context, "已同步最新赞赏名单（${updated.size} 位）", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "暂未获取到更新，当前展示本地名单", Toast.LENGTH_SHORT).show()
                }
            }
        }
    )

    Spacer(Modifier.height(12.dp))

    // 2. 主体画布：赞赏致谢 · 山水星河
    StarlightSponsorsSanctuary(
        sponsors = sponsors,
        onSelectSponsor = { index, entry -> selectedSponsor = index to entry }
    )

    Spacer(Modifier.height(12.dp))

    // 3. 直白赞赏行动条（点击直接弹出微信赞赏码底窗）
    JoinSponsorsCtaBar(onClick = { showDonateSheet = true })

    // 专属感谢卡弹窗
    selectedSponsor?.let { (index, entry) ->
        SponsorThankYouDialog(
            number = index + 1,
            entry = entry,
            onDismiss = { selectedSponsor = null }
        )
    }

    // 微信赞赏码底部弹窗
    if (showDonateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetBg = if (skin.isLight) Color(0xFFFFFFFF) else Color(0xFF11161D)
        val handleColor = if (skin.isLight) Color(0xFF16221F).copy(alpha = 0.22f)
        else Color.White.copy(alpha = 0.24f)

        ModalBottomSheet(
            onDismissRequest = { showDonateSheet = false },
            sheetState = sheetState,
            containerColor = sheetBg,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(handleColor)
                    )
                }
            }
        ) {
            DonateBottomSheetContent(onClose = { showDonateSheet = false })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SystemBrandAboutAccordion(
    vm: SonanceViewModel,
    syncing: Boolean,
    onManualSyncSponsors: () -> Unit
) {
    val context = LocalContext.current
    val skin = LocalSkin.current
    val isLight = skin.isLight
    var expanded by remember { mutableStateOf(false) }

    val versionLabel = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "—" }
    }

    val cardBg = when {
        skin.immersive && isLight -> Color.White.copy(alpha = 0.76f)
        skin.immersive -> Color(0xFF10151D).copy(alpha = 0.64f)
        isLight -> Color.White.copy(alpha = 0.92f)
        else -> Color(0xFF13181F).copy(alpha = 0.92f)
    }
    val jade = if (isLight) Color(0xFF0D7E64) else Color(0xFF66F0C6)
    val jadeSoft = jade.copy(alpha = if (isLight) 0.10f else 0.13f)
    val cardBorder by animateColorAsState(
        targetValue = when {
            expanded -> jade.copy(alpha = 0.30f)
            isLight -> Color.Black.copy(alpha = 0.07f)
            else -> Color.White.copy(alpha = 0.09f)
        },
        animationSpec = tween(200),
        label = "brand_border"
    )
    val dividerColor = if (isLight) Color.Black.copy(alpha = 0.065f) else Color.White.copy(alpha = 0.08f)
    val pillBg = if (isLight) Color(0xFF16221F).copy(alpha = 0.055f) else Color.White.copy(alpha = 0.065f)
    val pillBorder = if (isLight) Color(0xFF16221F).copy(alpha = 0.09f) else Color.White.copy(alpha = 0.10f)
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "brand_chev"
    )

    val exportBaseline = {
        val file = vm.exportSettingsBaseline()
        Toast.makeText(
            context,
            if (file != null) "已导出设置基线：${file.absolutePath}" else "导出失败",
            Toast.LENGTH_LONG
        ).show()
    }

    val openWebsite: () -> Unit = {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SYSTEM_SITE_URL)))
        }.onFailure {
            Toast.makeText(context, "没有找到可以打开网页的应用", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(cardBg)
            .border(0.85.dp, cardBorder, RoundedCornerShape(22.dp))
    ) {
        // 顶部折叠态主行：图标 + 山水有清音 + 版本胶囊（长按导出基线）+ 右侧「关于 ▾」
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { expanded = !expanded },
                    onLongClick = exportBaseline
                )
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isLight) Color(0xFFF6F4EF) else Color(0xFF10161D))
                    .border(
                        0.75.dp,
                        if (isLight) Color.Black.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.11f),
                        RoundedCornerShape(12.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(
                        if (isLight) R.drawable.logo_lux_l_crest else R.drawable.logo_lux_crest
                    ),
                    contentDescription = "山水有清音图标",
                    modifier = Modifier.size(30.dp)
                )
            }

            Spacer(Modifier.width(11.dp))

            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "山水有清音",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = skin.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "v$versionLabel",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = jade,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(jadeSoft)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "本地无损播放器 · 数据与关于",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.width(8.dp))

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillBg)
                    .border(0.75.dp, pillBorder, CircleShape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = if (expanded) "收起" else "关于",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = skin.textDim
                )
                Icon(
                    imageVector = SonanceIcons.ChevronDown,
                    contentDescription = null,
                    tint = skin.textDim,
                    modifier = Modifier
                        .size(12.dp)
                        .rotate(chevronAngle)
                )
            }
        }

        // 展开后的「数据与关于」抽屉
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(220, easing = FastOutSlowInEasing)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180, easing = FastOutSlowInEasing)) + fadeOut(tween(120))
        ) {
            Column(Modifier.fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(0.6.dp)
                        .background(dividerColor)
                )

                AboutDrawerRow(
                    icon = SonanceIcons.Download,
                    iconTint = jade,
                    iconBg = jadeSoft,
                    title = "导出设置基线",
                    subtitle = "将当前外观、音效与播控参数保存为配置文件",
                    trailing = "导出",
                    onClick = exportBaseline
                )

                AboutDrawerRow(
                    icon = SonanceIcons.Maximize,
                    iconTint = jade,
                    iconBg = jadeSoft,
                    title = "官方网站与更新",
                    subtitle = SYSTEM_SITE_HOST,
                    trailing = "前往",
                    onClick = openWebsite
                )

                AboutDrawerRow(
                    icon = SonanceIcons.Refresh,
                    iconTint = jade,
                    iconBg = jadeSoft,
                    title = "同步最新赞赏名单",
                    subtitle = "从 GitHub / jsDelivr 在线拉取最新致谢名单",
                    trailing = if (syncing) "同步中…" else "刷新",
                    onClick = onManualSyncSponsors
                )

                val crashFile = remember(context) {
                    java.io.File(context.filesDir, com.sonance.player.SonanceApplication.LAST_CRASH_FILE)
                }
                if (crashFile.exists() && crashFile.length() > 0L) {
                    AboutDrawerRow(
                        icon = SonanceIcons.Info,
                        iconTint = Color(0xFFE05555),
                        iconBg = Color(0xFFE05555).copy(alpha = 0.12f),
                        title = "复制最近崩溃日志",
                        subtitle = "用于反馈闪退问题，一键复制报错堆栈",
                        trailing = "复制",
                        onClick = {
                            runCatching {
                                val text = crashFile.readText(Charsets.UTF_8)
                                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                                cm?.setPrimaryClip(android.content.ClipData.newPlainText("sonance_crash", text))
                                Toast.makeText(context, "已复制最近崩溃日志到剪贴板", Toast.LENGTH_SHORT).show()
                            }.onFailure {
                                Toast.makeText(context, "读取崩溃日志失败", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }

                // 底部提示 + 保留连点 10 次署名解锁隐藏工具彩蛋
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .height(0.5.dp)
                        .background(dividerColor.copy(alpha = 0.7f))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "长按顶部卡片也可快捷导出基线",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = skin.textMuted.copy(alpha = 0.78f)
                    )
                    Text(
                        text = "by：工作难找屎难吃",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            letterSpacing = 0.6.sp
                        ),
                        color = skin.textMuted,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { vm.tapAuthor() }
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutDrawerRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    trailing: String,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(14.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "$trailing ›",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = skin.textMuted
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StarlightSponsorsSanctuary(
    sponsors: List<SponsorEntry>,
    onSelectSponsor: (index: Int, entry: SponsorEntry) -> Unit
) {
    val skin = LocalSkin.current
    val isLight = skin.isLight

    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var listExpanded by remember { mutableStateOf(false) }

    val indexed = remember(sponsors) { sponsors.mapIndexed { idx, s -> idx to s } }
    val vips = remember(indexed) { indexed.filter { it.second.vip } }
    val regulars = remember(indexed) { indexed.filter { !it.second.vip } }

    val trimmedQuery = searchQuery.trim()
    val isSearching = trimmedQuery.isNotEmpty()
    val effectiveExpanded = listExpanded || isSearching
    val shownRegulars = remember(regulars, effectiveExpanded) {
        if (effectiveExpanded) regulars else regulars.take(REGULAR_COLLAPSE_LIMIT)
    }
    val hiddenCount = (regulars.size - shownRegulars.size).coerceAtLeast(0)

    // 单一无限时钟驱动全部星幕动效（GPU 轻渲染，避免给 40 个节点各起一个动画）
    val infinite = rememberInfiniteTransition(label = "starlight_sky_clock")
    val orbitPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_phase"
    )
    val meteorPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7_600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "meteor_phase"
    )
    val shimmerPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vip_shimmer"
    )

    // 温柔流光点名：每 1.9 秒轻柔亮起 2 位赞赏者（搜索时暂停让位）
    var waveCursor by remember { mutableIntStateOf(0) }
    LaunchedEffect(shownRegulars.size, isSearching) {
        if (isSearching || shownRegulars.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(1_900L)
            waveCursor = (waveCursor + 1) % shownRegulars.size
        }
    }

    // 深浅双主题星河色板
    val ink = if (isLight) Color(0xFF16221F) else Color(0xFFEFF6F5)
    val dim = ink.copy(alpha = if (isLight) 0.65f else 0.66f)
    val muted = ink.copy(alpha = if (isLight) 0.44f else 0.42f)
    val gold = if (isLight) Color(0xFFA66B16) else Color(0xFFF4CF82)
    val goldSoft = if (isLight) Color(0xFFBA7D20).copy(alpha = 0.12f) else Color(0xFFF4CF82).copy(alpha = 0.14f)
    val goldLine = if (isLight) Color(0xFFBA7D20).copy(alpha = 0.30f) else Color(0xFFF4CF82).copy(alpha = 0.32f)
    val jade = if (isLight) Color(0xFF0D7E64) else Color(0xFF66F0C6)
    val jadeSoft = jade.copy(alpha = if (isLight) 0.10f else 0.13f)
    val pillBg = if (isLight) Color(0xFF16221F).copy(alpha = 0.055f) else Color.White.copy(alpha = 0.07f)
    val pillBorder = if (isLight) Color(0xFF16221F).copy(alpha = 0.10f) else Color.White.copy(alpha = 0.11f)
    val skyBorder = jade.copy(alpha = 0.18f)

    val skyBrush = remember(isLight) {
        if (isLight) {
            Brush.verticalGradient(
                0.0f to Color(0xFFFCFAF4),
                0.46f to Color(0xFFF5F1E6),
                0.80f to Color(0xFFE7EFE9),
                1.0f to Color(0xFFDAE8E0)
            )
        } else {
            Brush.verticalGradient(
                0.0f to Color(0xFF060D18),
                0.44f to Color(0xFF091824),
                0.78f to Color(0xFF0B2226),
                1.0f to Color(0xFF09171A)
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(skyBrush)
            .border(0.85.dp, skyBorder, RoundedCornerShape(26.dp))
    ) {
        // 背景层：柔和极光雾 + 闪烁星尘 + 轻盈斜掠流星
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height

            // 顶部一抹青翠微雾 + 左侧一抹暖金星晕
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isLight) Color(0xFFD8A556).copy(alpha = 0.14f) else Color(0xFF38BDA5).copy(alpha = 0.17f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.76f, h * 0.16f),
                    radius = w * 0.68f
                ),
                center = Offset(w * 0.76f, h * 0.16f),
                radius = w * 0.68f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (isLight) Color(0xFF2DA88C).copy(alpha = 0.10f) else Color(0xFFF0CA7D).copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.20f, h * 0.42f),
                    radius = w * 0.56f
                ),
                center = Offset(w * 0.20f, h * 0.42f),
                radius = w * 0.56f
            )

            // 34 颗背景微尘星点（错相位呼吸闪烁）
            AMBIENT_STAR_DOTS.forEach { dot ->
                val wave = 0.5f + 0.5f * sin(((orbitPhase * 2f + dot.phaseOffset) * 2f * PI).toFloat())
                val alpha = (0.16f + 0.68f * wave) * (if (isLight) 0.55f else 0.85f)
                val col = if (dot.isGold) gold.copy(alpha = alpha) else jade.copy(alpha = alpha * 0.78f)
                drawCircle(
                    color = col,
                    radius = dot.radiusDp.dp.toPx(),
                    center = Offset(w * dot.xFrac, h * dot.yFrac)
                )
            }

            // 流星 1（暖金，在周期 0.70..0.96 划过星幕）
            if (meteorPhase in 0.70f..0.96f) {
                val t = (meteorPhase - 0.70f) / 0.26f
                val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * (if (isLight) 0.55f else 0.85f)
                val head = Offset(w * (-0.10f + 1.25f * t), h * (0.10f + 0.28f * t))
                val tail = Offset(head.x - w * 0.22f, head.y - h * 0.052f)
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, gold.copy(alpha = alpha), Color.White.copy(alpha = alpha)),
                        start = tail,
                        end = head
                    ),
                    start = tail,
                    end = head,
                    strokeWidth = 1.6.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // 流星 2（青翠，错开半个周期在 0.22..0.44 划过中段）
            if (meteorPhase in 0.22f..0.44f) {
                val t = (meteorPhase - 0.22f) / 0.22f
                val alpha = sin(t * PI.toFloat()).coerceIn(0f, 1f) * (if (isLight) 0.45f else 0.72f)
                val head = Offset(w * (-0.08f + 1.18f * t), h * (0.34f + 0.24f * t))
                val tail = Offset(head.x - w * 0.18f, head.y - h * 0.040f)
                drawLine(
                    brush = Brush.linearGradient(
                        colors = listOf(Color.Transparent, jade.copy(alpha = alpha), Color.White.copy(alpha = alpha)),
                        start = tail,
                        end = head
                    ),
                    start = tail,
                    end = head,
                    strokeWidth = 1.3.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // 顶部标题栏 + 极简圆形放大镜图标按钮
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 15.dp, end = 14.dp, top = 16.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = "赞赏致谢",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.ExtraBold
                            ),
                            color = ink
                        )
                        Text(
                            text = "${sponsors.size} 位支持者",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = gold,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(goldSoft)
                                .padding(horizontal = 7.5.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "感谢每一位打赏支持的朋友，点击名字查看感谢卡",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = dim
                    )
                }

                Spacer(Modifier.width(8.dp))

                // 圆形放大镜按钮（打开搜索后切为 ×）
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(if (searchOpen) goldSoft else pillBg)
                        .border(0.85.dp, if (searchOpen) goldLine else pillBorder, CircleShape)
                        .clickable {
                            if (searchOpen) {
                                searchQuery = ""
                                searchOpen = false
                            } else {
                                searchOpen = true
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (searchOpen) SonanceIcons.Close else SonanceIcons.Search,
                        contentDescription = if (searchOpen) "关闭搜索" else "搜索昵称",
                        tint = if (searchOpen) gold else dim,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }

            // 展开后的内联搜索栏
            AnimatedVisibility(
                visible = searchOpen,
                enter = expandVertically(tween(180)) + fadeIn(tween(150)),
                exit = shrinkVertically(tween(160)) + fadeOut(tween(120))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 15.dp, vertical = 5.dp)
                        .height(34.dp)
                        .clip(CircleShape)
                        .background(pillBg)
                        .border(0.85.dp, goldLine, CircleShape)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = SonanceIcons.Search,
                        contentDescription = null,
                        tint = muted,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "搜索你的昵称…",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = muted
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = ink,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(gold),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = SonanceIcons.Close,
                            contentDescription = "清空",
                            tint = muted,
                            modifier = Modifier
                                .size(13.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }
            }

            // 一级：特别致谢（暖金主星 + 流动星轨连线 + 定时扫光）
            if (vips.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    // 星座流动虚线连线
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val dashOffset = orbitPhase * 64.dp.toPx()
                        val effect = PathEffect.dashPathEffect(
                            floatArrayOf(4.dp.toPx(), 4.dp.toPx()),
                            phase = dashOffset
                        )
                        val stroke = Stroke(width = 0.9.dp.toPx(), pathEffect = effect)
                        val w = size.width
                        val h = size.height
                        val p1 = Path().apply {
                            val yMain = if (vips.size <= 3) h * 0.66f else h * 0.44f
                            val yDip = if (vips.size <= 3) h * 0.54f else h * 0.34f
                            moveTo(w * 0.18f, yMain)
                            lineTo(w * 0.42f, yDip)
                            lineTo(w * 0.62f, yMain)
                            lineTo(w * 0.82f, yDip)
                        }
                        drawPath(p1, color = goldLine.copy(alpha = 0.72f), style = stroke)
                        if (vips.size > 3) {
                            val p2 = Path().apply {
                                moveTo(w * 0.30f, h * 0.80f)
                                lineTo(w * 0.50f, h * 0.70f)
                                lineTo(w * 0.70f, h * 0.80f)
                            }
                            drawPath(p2, color = goldLine.copy(alpha = 0.56f), style = stroke)
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "特别致谢",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.6.sp
                            ),
                            color = gold.copy(alpha = 0.90f)
                        )
                        Spacer(Modifier.height(7.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            vips.forEachIndexed { k, (origIdx, entry) ->
                                val matched = isSearching && entry.name.contains(trimmedQuery, ignoreCase = true)
                                val dimmed = isSearching && !matched
                                val floatY = if (isSearching) 0f else {
                                    sin(((orbitPhase * 2f + k * 0.19f) * 2f * PI).toFloat()) * 2.2f
                                }
                                val sparkScale = 0.88f + 0.24f *
                                    (0.5f + 0.5f * cos(((orbitPhase * 3f + k * 0.23f) * 2f * PI).toFloat()))
                                // 每颗暖金星错峰扫光
                                val localSweep = ((shimmerPhase - k * 0.13f) % 1f + 1f) % 1f
                                val sweepProgress = if (localSweep in 0f..0.22f) localSweep / 0.22f else -1f

                                Box(
                                    modifier = Modifier
                                        .graphicsLayer {
                                            translationY = floatY.dp.toPx()
                                            alpha = if (dimmed) 0.16f else 1f
                                            val sc = if (matched) 1.09f else 1f
                                            scaleX = sc
                                            scaleY = sc
                                        }
                                        .clip(CircleShape)
                                        .background(if (matched) gold.copy(alpha = 0.28f) else goldSoft)
                                        .border(
                                            width = if (matched) 1.3.dp else 0.85.dp,
                                            color = if (matched) gold else goldLine,
                                            shape = CircleShape
                                        )
                                        .clickable { onSelectSponsor(origIdx, entry) }
                                ) {
                                    // 定时柔和流金扫光
                                    if (sweepProgress >= 0f && !dimmed) {
                                        Canvas(Modifier.matchParentSize()) {
                                            val sx = size.width * (-0.3f + 1.6f * sweepProgress)
                                            drawRect(
                                                brush = Brush.linearGradient(
                                                    colors = listOf(
                                                        Color.Transparent,
                                                        Color.White.copy(alpha = if (isLight) 0.55f else 0.24f),
                                                        Color.Transparent
                                                    ),
                                                    start = Offset(sx - 18.dp.toPx(), 0f),
                                                    end = Offset(sx + 18.dp.toPx(), size.height)
                                                )
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.padding(
                                            start = 8.dp,
                                            end = 10.dp,
                                            top = 4.5.dp,
                                            bottom = 4.5.dp
                                        ),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "✦",
                                            fontSize = 9.5.sp,
                                            color = gold,
                                            modifier = Modifier.graphicsLayer {
                                                scaleX = sparkScale
                                                scaleY = sparkScale
                                            }
                                        )
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            color = if (matched) ink else gold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 二级：全部赞赏者（高密度有机星群 + 错落微浮 + 温柔流光巡礼）
            if (shownRegulars.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "全部赞赏者",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    ),
                    color = jade.copy(alpha = 0.82f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))

                val litIdx1 = if (!isSearching && shownRegulars.isNotEmpty()) waveCursor % shownRegulars.size else -1
                val litIdx2 = if (!isSearching && shownRegulars.size > 4) {
                    (waveCursor + shownRegulars.size / 2) % shownRegulars.size
                } else -1

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    shownRegulars.forEachIndexed { k, (origIdx, entry) ->
                        val matched = isSearching && entry.name.contains(trimmedQuery, ignoreCase = true)
                        val dimmed = isSearching && !matched
                        val waveLit = !isSearching && (k == litIdx1 || k == litIdx2)

                        val baseY = ((k % 3) - 1) * 2.0f
                        val floatY = if (isSearching) 0f else {
                            baseY + sin(((orbitPhase * 2f + k * 0.13f) * 2f * PI).toFloat()) * 2.1f
                        }
                        val dotTwinkle = 0.34f + 0.66f *
                            (0.5f + 0.5f * sin(((orbitPhase * 3f + k * 0.21f) * 2f * PI).toFloat()))

                        val bgColor by animateColorAsState(
                            targetValue = when {
                                matched -> gold.copy(alpha = 0.28f)
                                waveLit -> jadeSoft
                                else -> Color.Transparent
                            },
                            animationSpec = tween(360),
                            label = "star_bg"
                        )
                        val borderColor by animateColorAsState(
                            targetValue = when {
                                matched -> gold
                                waveLit -> jade.copy(alpha = 0.34f)
                                else -> Color.Transparent
                            },
                            animationSpec = tween(360),
                            label = "star_bd"
                        )

                        Row(
                            modifier = Modifier
                                .graphicsLayer {
                                    translationY = floatY.dp.toPx()
                                    alpha = if (dimmed) 0.14f else if (waveLit || matched) 1f else 0.90f
                                    val sc = when {
                                        matched -> 1.09f
                                        waveLit -> 1.03f
                                        else -> 1f
                                    }
                                    scaleX = sc
                                    scaleY = sc
                                }
                                .clip(CircleShape)
                                .background(bgColor)
                                .border(
                                    width = if (matched) 1.2.dp else 0.75.dp,
                                    color = borderColor,
                                    shape = CircleShape
                                )
                                .clickable { onSelectSponsor(origIdx, entry) }
                                .padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (waveLit || matched) 5.dp else 4.dp)
                                    .graphicsLayer { alpha = if (waveLit || matched) 1f else dotTwinkle }
                                    .clip(CircleShape)
                                    .background(if (matched) gold else jade)
                            )
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = ink
                            )
                            if (entry.msg.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(3.2.dp)
                                        .clip(CircleShape)
                                        .background(gold.copy(alpha = 0.88f))
                                )
                            }
                        }
                    }
                }
            }

            // 超长名单原地展开/收起
            if (regulars.size > REGULAR_COLLAPSE_LIMIT && !isSearching) {
                Spacer(Modifier.height(6.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (listExpanded) "收起名单 ∧" else "展开其余 $hiddenCount 位支持者 ∨",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = dim,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillBg)
                            .border(0.75.dp, pillBorder, CircleShape)
                            .clickable { listExpanded = !listExpanded }
                            .padding(horizontal = 13.dp, vertical = 5.dp)
                    )
                }
            }

            // 底部重峦山水 + 呼吸湖面微澜
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(78.dp)
            ) {
                val w = size.width
                val h = size.height

                // 远山层
                val farPath = Path().apply {
                    moveTo(0f, h * 0.50f)
                    quadraticTo(w * 0.15f, h * 0.22f, w * 0.30f, h * 0.42f)
                    quadraticTo(w * 0.48f, h * 0.58f, w * 0.64f, h * 0.32f)
                    quadraticTo(w * 0.82f, h * 0.14f, w, h * 0.48f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = farPath,
                    brush = Brush.verticalGradient(
                        colors = if (isLight) listOf(
                            Color(0xFF87B8A8).copy(alpha = 0.34f),
                            Color(0xFFCFE2DA).copy(alpha = 0.72f)
                        ) else listOf(
                            Color(0xFF1B585C).copy(alpha = 0.44f),
                            Color(0xFF0A1F24).copy(alpha = 0.88f)
                        ),
                        startY = h * 0.18f,
                        endY = h
                    )
                )

                // 近山层
                val nearPath = Path().apply {
                    moveTo(0f, h * 0.68f)
                    quadraticTo(w * 0.22f, h * 0.38f, w * 0.44f, h * 0.58f)
                    quadraticTo(w * 0.66f, h * 0.76f, w * 0.83f, h * 0.46f)
                    quadraticTo(w * 0.92f, h * 0.38f, w, h * 0.64f)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
                drawPath(
                    path = nearPath,
                    brush = Brush.verticalGradient(
                        colors = if (isLight) listOf(
                            Color(0xFF3C8370).copy(alpha = 0.54f),
                            Color(0xFF1B594A).copy(alpha = 0.84f)
                        ) else listOf(
                            Color(0xFF0F3439).copy(alpha = 0.78f),
                            Color(0xFF061216).copy(alpha = 0.98f)
                        ),
                        startY = h * 0.36f,
                        endY = h
                    )
                )

                // 湖面双澜倒影（随星河时钟轻缓呼吸）
                val r1 = 0.5f + 0.5f * sin((orbitPhase * 3f * 2f * PI).toFloat())
                val r2 = 0.5f + 0.5f * cos((orbitPhase * 3f * 2f * PI).toFloat())
                val span1 = w * (0.30f + 0.06f * r1)
                val span2 = w * (0.16f + 0.05f * r2)

                drawLine(
                    color = gold.copy(alpha = 0.26f + 0.34f * r1),
                    start = Offset((w - span1) / 2f, h * 0.82f),
                    end = Offset((w + span1) / 2f, h * 0.82f),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = jade.copy(alpha = 0.22f + 0.30f * r2),
                    start = Offset((w - span2) / 2f, h * 0.90f),
                    end = Offset((w + span2) / 2f, h * 0.90f),
                    strokeWidth = 1.1.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun JoinSponsorsCtaBar(onClick: () -> Unit) {
    val skin = LocalSkin.current
    val isLight = skin.isLight
    val cardBg = when {
        skin.immersive && isLight -> Color.White.copy(alpha = 0.84f)
        skin.immersive -> Color(0xFF11161E).copy(alpha = 0.82f)
        isLight -> Color.White
        else -> Color(0xFF12171E)
    }
    val cardBorder = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.095f)
    val btnBg = if (isLight) Color(0xFF0F8B6F) else Color(0xFF5EF0C5)
    val btnFg = if (isLight) Color.White else Color(0xFF061813)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(cardBg)
            .border(0.85.dp, cardBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "加入致谢名单",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = skin.text
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "赞赏支持后备注昵称，下版收录",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                color = skin.textDim
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(btnBg)
                .padding(horizontal = 17.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "支持作者",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold
                ),
                color = btnFg
            )
        }
    }
}

@Composable
private fun DonateBottomSheetContent(onClose: () -> Unit) {
    val skin = LocalSkin.current
    val isLight = skin.isLight
    val pillBg = if (isLight) Color(0xFF16221F).copy(alpha = 0.06f) else Color.White.copy(alpha = 0.08f)
    val pillBorder = if (isLight) Color(0xFF16221F).copy(alpha = 0.10f) else Color.White.copy(alpha = 0.10f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 22.dp, end = 22.dp, top = 4.dp, bottom = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "支持作者",
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold
            ),
            color = skin.text
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "微信扫一扫请作者喝杯饮料\n赞赏时备注昵称，下个版本收录进致谢名单",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 18.sp),
            color = skin.textDim,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Image(
            painter = painterResource(R.drawable.donate_qrcode),
            contentDescription = "微信赞赏码",
            modifier = Modifier
                .fillMaxWidth(0.78f)
                .clip(RoundedCornerShape(16.dp))
        )
        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(pillBg)
                .border(0.75.dp, pillBorder, RoundedCornerShape(14.dp))
                .clickable(onClick = onClose)
                .padding(vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "关闭",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = skin.text
            )
        }
    }
}

@Composable
private fun SponsorThankYouDialog(
    number: Int,
    entry: SponsorEntry,
    onDismiss: () -> Unit
) {
    val bars = remember(entry.name) { SponsorRepository.soundwaveForName(entry.name, 21) }
    val waveTransition = rememberInfiniteTransition(label = "card_wave")
    val wavePhase by waveTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2_400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "card_wave_phase"
    )

    val noText = number.toString().padStart(3, '0')
    val gold = Color(0xFFF4CF82)
    val jade = Color(0xFF5EF0C5)
    val tierText = buildString {
        append(if (entry.vip) "★ 特别致谢" else "赞赏支持")
        if (entry.times > 1) append(" · 已赞赏 ${entry.times} 次")
        if (entry.date.isNotEmpty()) append(" · ${entry.date}")
    }
    val quoteText = if (entry.msg.isNotEmpty()) {
        "“${entry.msg}”"
    } else {
        "感谢「${entry.name}」对山水有清音的赞赏支持，你的鼓励是这个播放器持续更新和打磨的动力。"
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(26.dp))
                .background(
                    Brush.linearGradient(
                        0.0f to Color(0xFF0F1F24),
                        0.55f to Color(0xFF091118),
                        1.0f to Color(0xFF070A10)
                    )
                )
                .border(1.dp, gold.copy(alpha = 0.36f), RoundedCornerShape(26.dp))
        ) {
            // 顶部暖金与右下青翠柔光
            Canvas(Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(gold.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.5f, 0f),
                        radius = size.width * 0.65f
                    ),
                    center = Offset(size.width * 0.5f, 0f),
                    radius = size.width * 0.65f
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(jade.copy(alpha = 0.12f), Color.Transparent),
                        center = Offset(size.width * 0.82f, size.height * 0.90f),
                        radius = size.width * 0.55f
                    ),
                    center = Offset(size.width * 0.82f, size.height * 0.90f),
                    radius = size.width * 0.55f
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "感谢支持 · NO.$noText",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp
                    ),
                    color = gold
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = Color(0xFFF3F7F6),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tierText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = if (entry.vip) gold else jade,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (entry.vip) gold.copy(alpha = 0.14f) else jade.copy(alpha = 0.12f))
                        .border(
                            0.75.dp,
                            if (entry.vip) gold.copy(alpha = 0.36f) else jade.copy(alpha = 0.28f),
                            CircleShape
                        )
                        .padding(horizontal = 11.dp, vertical = 3.5.dp)
                )

                // 21 柱专属实时呼吸声纹
                Spacer(Modifier.height(18.dp))
                Canvas(
                    modifier = Modifier
                        .width(126.dp)
                        .height(24.dp)
                ) {
                    val barW = 2.6.dp.toPx()
                    val gap = (size.width - bars.size * barW) / (bars.size - 1).coerceAtLeast(1)
                    val brush = Brush.verticalGradient(listOf(gold, jade))
                    bars.forEachIndexed { i, baseFrac ->
                        val pulse = 0.65f + 0.35f * sin(((wavePhase + i * 0.09f) * 2f * PI).toFloat())
                        val barH = (size.height * baseFrac * pulse).coerceAtLeast(4.dp.toPx())
                        val left = i * (barW + gap)
                        val top = (size.height - barH) / 2f
                        drawRoundRect(
                            brush = brush,
                            topLeft = Offset(left, top),
                            size = Size(barW, barH),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(0.75.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(15.dp))
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                ) {
                    Text(
                        text = quoteText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.5.sp,
                            lineHeight = 20.sp
                        ),
                        color = Color(0xFFF0F8F6).copy(alpha = 0.92f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(18.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(jade)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 32.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "关闭",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold
                        ),
                        color = Color(0xFF061813)
                    )
                }
            }
        }
    }
}
