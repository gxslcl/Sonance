package com.sonance.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.data.Album
import com.sonance.player.data.Artist
import com.sonance.player.data.MusicFolder
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Song
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalMotionConfig
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.pressSpring
import com.sonance.player.ui.theme.glassCardBg
import com.sonance.player.ui.theme.glassCardBorder
import com.sonance.player.ui.theme.softPillBg
import com.sonance.player.ui.theme.solidSurface

/* ============================================================
 * 歌曲行
 * ============================================================ */

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    index: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayNext: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showAlbum: Boolean = true,
    showIndex: Boolean = true,
    /** 行尾时长。设置里「显示时长」关掉时由列表层传 false */
    showDuration: Boolean = true,
    /** 第三行播放次数；为 null 时不显示（默认关闭，设置中可开启） */
    playCount: Int? = null,
    /** 查看歌曲信息。**传 null 就不显示这一项**（所有歌曲都支持，由调用方提供详情页） */
    onShowInfo: (() -> Unit)? = null,
    /**
     * 从列表移除这一首。**传 null 就不显示这一项** —— 在线搜索结果之类的
     * 列表里没有"曲库"这个概念，摆一个"从列表移除"只会让人以为能删远程数据。
     */
    onRemoveFromLibrary: (() -> Unit)? = null,
    /**
     * 删除这一首的**音频文件**。**传 null 就不显示这一项**（在线歌、队列等场景）。
     * 二次确认对话框由调用方负责 —— 这里只负责把"用户想删"这件事报上去。
     */
    onDeleteFile: (() -> Unit)? = null,
    /**
     * 进入多选删除。**传 null 就不显示这一项**（只有本地歌曲才传）。
     */
    onEnterMultiSelect: (() -> Unit)? = null,
    /** 当前列表是否处于多选态（多选态下点击整行 = 勾选/取消，不播放） */
    selectionMode: Boolean = false,
    /** 这一行是否被勾选 */
    selected: Boolean = false,
    /**
     * 手动编辑歌名 / 歌手 / 专辑（写进文件标签）。**传 null 就不显示这一项**
     * （在线歌、队列等没有本地文件可写的场景）。
     */
    onEditInfo: (() -> Unit)? = null,
    /**
     * 听歌识曲（网易云指纹识别，自动补全信息）。**传 null 就不显示这一项**。
     */
    onRecognize: (() -> Unit)? = null,
    /**
     * 加入自建歌单。**传 null 就不显示这一项**。弹层由调用方（列表层）负责。
     */
    onAddToPlaylist: (() -> Unit)? = null,
    /** 第一次长按打开动作面板时回调，用于把「长按可更多操作」提示永久收起 */
    onLongPressHintUsed: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    /**
     * 封面放大倍数（设置里的「封面大小」，1 / 1.2 / 1.5 / 2）。
     *
     * 只影响封面那一格：行高由封面撑开，**文字区完全不动** ——
     * 外层 Row 是 `CenterVertically`，标题/副标题会跟着封面一起在垂直方向居中，
     * 左起位置、字号、行距都不变，所以放大之后不会"重新排过一遍"。
     */
    coverScale: Float = 1f
) {
    val skin = LocalSkin.current
    var actionsOpen by remember { mutableStateOf(false) }

    // 行尾不再放 ⋮：低频操作全部收进长按弹出的动作面板。
    // 长按只在普通态可用；多选态下长按不做事，避免和勾选逻辑打架。
    val longPressActions = remember(onLongPressHintUsed) {
        {
            actionsOpen = true
            onLongPressHintUsed?.invoke()
            Unit
        }
    }

    val thumb = (if (compact) 38.dp else 44.dp) * coverScale
    val targetRowBg = when {
        selected -> skin.accent.copy(alpha = 0.14f)
        isCurrent -> skin.accentGlow
        else -> Color.Transparent
    }
    // 行底色与左侧竖笔标全部下沉至 drawBehind 绘制期，列表切歌零重组、零宽度重排卡顿
    val showInkBar = skin.inkTheme && isCurrent
    val titleColor = if (isCurrent) skin.accent else skin.text
    val baseBodySmall = MaterialTheme.typography.bodySmall
    val tnumBodySmall = remember(baseBodySmall) { baseBodySmall.copy(fontFeatureSettings = "tnum") }
    val baseTitleSmall = MaterialTheme.typography.titleSmall
    val titleStyle = remember(baseTitleSmall, skin.inkTheme) {
        if (skin.inkTheme) baseTitleSmall.copy(
            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
            letterSpacing = 0.4.sp
        ) else baseTitleSmall
    }
    val coverKey = remember(song.title, song.artist) { OnlineCover.keyOf(song.title, song.artist) }
    val coverSeed = remember(song.title, song.artist) { song.title + song.artist }

    val switchConfig = LocalSongSwitchEffectConfig.current
    val switchRippleDelayed = LocalSongSwitchRippleDelayed.current
    // 仅在布局阶段记录 LayoutCoordinates 引用（滑动期间 0 次回调），点击瞬间再懒算封面中心坐标；
    // 静止行 0 个 Animatable、0 个 CoroutineScope、0 个 LaunchedEffect，点击哪行才为哪行按需挂载。
    val coverCoordsRef = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var flipActive by remember { mutableStateOf(false) }
    var flipToken by remember { mutableIntStateOf(0) }
    var flipDurMs by remember { mutableIntStateOf(210) }
    val flipProgressState = if (flipActive && switchConfig.enabled) {
        val anim = remember { Animatable(0f) }
        LaunchedEffect(flipToken) {
            try {
                anim.snapTo(0f)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = flipDurMs, easing = LinearEasing)
                )
            } finally {
                flipActive = false
            }
        }
        anim.asState()
    } else null

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .then(
                if (targetRowBg.alpha > 0.001f || showInkBar) {
                    Modifier.drawBehind {
                        if (targetRowBg.alpha > 0.001f) {
                            drawRect(targetRowBg)
                        }
                        if (showInkBar) {
                            val barW = 2.5.dp.toPx()
                            val fullH = (if (compact) 20.dp else 24.dp).toPx()
                            val topY = (size.height - fullH) * 0.5f
                            drawRoundRect(
                                color = skin.accent,
                                topLeft = androidx.compose.ui.geometry.Offset(3.dp.toPx(), topY),
                                size = androidx.compose.ui.geometry.Size(barW, fullH),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )
                        }
                    }
                } else Modifier
            )
            .combinedClickable(
                onClick = {
                    if (!selectionMode && switchConfig.enabled) {
                        val isDip = switchConfig.coverFx == ListSwitchCoverFx.DIP
                        val durMs = if (isDip) {
                            (switchConfig.flipDurationMs * 2.6f).toInt().coerceIn(480, 760)
                        } else {
                            switchConfig.flipDurationMs.coerceIn(140, 800)
                        }
                        val waveDelayMs = if (isDip) 35L else (durMs * 0.45f).toLong()
                        // 方案 2：点击非当前播放曲目时，交由全局波纹控制器按「严格等上一道播完」规则统一调度延迟发射
                        if (!isCurrent) {
                            val coords = coverCoordsRef[0]?.takeIf { it.isAttached }
                            if (coords != null) {
                                val pos = coords.positionInRoot()
                                val center = Offset(
                                    pos.x + coords.size.width * 0.5f,
                                    pos.y + coords.size.height * 0.5f
                                )
                                switchRippleDelayed?.invoke(center, waveDelayMs)
                            }
                        }
                        flipDurMs = durMs
                        flipActive = true
                        flipToken++
                    }
                    onClick()
                },
                onLongClick = if (!selectionMode) longPressActions else null
            )
            .padding(
                start = if (skin.inkTheme) (if (compact) 11.dp else 13.dp) else (if (compact) 8.dp else 10.dp),
                end = if (compact) 8.dp else 10.dp,
                top = if (compact) 8.dp else 9.dp,
                bottom = if (compact) 8.dp else 9.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (showIndex) {
            val numStr = (index + 1).toString()
            val indexWidth = when {
                numStr.length >= 5 -> 42.dp
                numStr.length >= 4 -> 36.dp
                numStr.length >= 3 -> 28.dp
                else -> 24.dp
            }
            Box(Modifier.defaultMinSize(minWidth = indexWidth), contentAlignment = Alignment.Center) {
                if (isCurrent) {
                    EqualizerBars(
                        active = isPlaying,
                        color = skin.accent,
                        barWidth = 2.5.dp,
                        height = 13.dp
                    )
                } else {
                    Text(
                        text = numStr,
                        style = tnumBodySmall,
                        color = skin.textMuted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
        }

        val thumbCorner = (if (compact) 6.dp else 7.dp) * coverScale
        val inkSealRed = if (skin.isLight) Color(0xFFB83B2C) else Color(0xFFDE5C4C)
        val thumbBorderColor = if (skin.inkTheme && isCurrent) skin.accent.copy(alpha = 0.62f) else skin.border
        CoverArt(
            albumId = song.albumId,
            seed = coverSeed,
            modifier = Modifier
                .size(thumb)
                .then(
                    if (switchConfig.enabled) {
                        Modifier.onPlaced { coords ->
                            coverCoordsRef[0] = coords
                        }
                    } else Modifier
                )
                .then(
                    // 仅正在执行翻面/轻触动效的那 1 行启用离屏 graphicsLayer 与高光绘制；
                    // 其余 40+ 行静止封面零离屏层、零 Animatable、零协程作用域。
                    if (flipProgressState != null) {
                        Modifier
                            .graphicsLayer {
                                val rawP = flipProgressState.value
                                if (rawP >= 0.999f) {
                                    rotationY = 0f
                                    scaleX = 1f
                                    scaleY = 1f
                                    clip = false
                                } else if (switchConfig.coverFx == ListSwitchCoverFx.DIP) {
                                    // 水滴轻触：前 24% 温柔微压 → 随后轻弹回稳（复刻 v9）
                                    val s = if (rawP < 0.24f) {
                                        1f - 0.068f * sin((rawP / 0.24f) * PI * 0.5).toFloat()
                                    } else {
                                        val q = (rawP - 0.24f) / 0.76f
                                        val spring = (exp(-4.6 * q) * cos(PI * 1.45 * q)).toFloat()
                                        1f - 0.068f * spring
                                    }
                                    rotationY = 0f
                                    scaleX = s
                                    scaleY = s
                                    clip = false
                                } else {
                                    // 1:1 视频 2 干脆 3D 翻面：前半程利落转至 90°，后半程轻阻尼落定
                                    val ease = if (rawP < 0.5f) {
                                        2f * rawP * rawP
                                    } else {
                                        1f - (-2f * rawP + 2f).pow(2.4f) / 2f
                                    }
                                    val theta = 180f * ease
                                    rotationY = if (theta <= 90f) theta else theta - 180f
                                    val midArc = sin(PI * ease).toFloat()
                                    val lift = 1f + 0.055f * midArc
                                    scaleX = lift
                                    scaleY = lift
                                    cameraDistance = 12f * density
                                    shape = RoundedCornerShape(thumbCorner)
                                    clip = true
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val rawP = flipProgressState.value
                                if (rawP < 0.999f) {
                                    val glintAlpha = if (switchConfig.coverFx == ListSwitchCoverFx.DIP) {
                                        0.18f * sin(PI * (rawP * 1.4f).coerceAtMost(1f)).toFloat()
                                    } else {
                                        val ease = if (rawP < 0.5f) 2f * rawP * rawP else 1f - (-2f * rawP + 2f).pow(2.4f) / 2f
                                        0.20f * sin(PI * ease).toFloat()
                                    }
                                    if (glintAlpha > 0.002f) {
                                        drawRect(Color.White.copy(alpha = glintAlpha))
                                    }
                                }
                            }
                    } else Modifier
                )
                .then(
                    if (skin.inkTheme) {
                        Modifier.drawWithContent {
                            drawContent()
                            val strokeW = (if (isCurrent) 1.dp else 0.5.dp).toPx()
                            val radiusPx = thumbCorner.toPx()
                            drawRoundRect(
                                color = thumbBorderColor,
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(radiusPx, radiusPx),
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeW)
                            )
                        }
                    } else Modifier
                ),
            // 圆角跟着封面等比走：2 倍大还挂 6dp 小圆角会显得很方
            cornerRadius = thumbCorner,
            // 解码尺寸也要跟着放大，否则 2 倍下拿到的是一张被拉糊的 200px 小图
            sizePx = (200 * coverScale).toInt(),
            sourceUri = song.uri,
            songId = song.id,
            coverKey = coverKey
        )

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (skin.inkTheme && isCurrent) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(inkSealRed)
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    text = song.title,
                    style = titleStyle,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Spacer(Modifier.height(2.dp))
            if (showAlbum && song.album.isNotBlank()) {
                val subtitleText = remember(song.artist, song.album, skin.textMuted, skin.textDim) {
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(song.artist)
                        append(" · ")
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = skin.textDim))
                        append(song.album)
                        pop()
                    }
                }
                Text(
                    text = subtitleText,
                    style = baseBodySmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = song.artist,
                    style = baseBodySmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (playCount != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (playCount > 0) "播放 $playCount 次" else "未播放",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (isCurrent) skin.accent.copy(alpha = 0.82f) else skin.textMuted.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!compact && showDuration) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = song.durationText,
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted,
                maxLines = 1,
                modifier = Modifier.width(46.dp),
                textAlign = TextAlign.End
            )
        }

        Spacer(Modifier.width(8.dp))

        if (selectionMode) {
            // 多选态：尾部换成选择圈，行高不变；点击整行由上层切换勾选
            Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
                SelectionCircle(selected = selected)
            }
        } else {
            // 收藏心形常驻：未收藏空心 / 已收藏实心。
            // 宣纸主题下用鲜明朱砂红标记已收藏，未收藏呈淡墨灰，扫一眼即可秒辨。
            val favRed = if (skin.isLight) Color(0xFFB83B2C) else Color(0xFFDE5C4C)
            val heartTint = when {
                skin.inkTheme && isFavorite -> favRed
                skin.inkTheme -> skin.textMuted.copy(alpha = 0.45f)
                isFavorite -> skin.accent
                else -> skin.textMuted
            }
            IconAction(
                icon = if (isFavorite) SonanceIcons.HeartFilled else SonanceIcons.Heart,
                contentDescription = "收藏",
                onClick = onToggleFavorite,
                iconSize = 17.dp,
                tint = heartTint
            )
        }

        trailing?.invoke()
    }

    // 长按动作面板：低频/文件类操作都在这里，破坏性项排在最后
    if (actionsOpen) {
        RowActionSheet(
            title = song.title,
            subtitle = listOf(song.artist, song.album)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
                .ifBlank { null },
            actions = buildList {
                add(RowSheetAction("下一首播放") { onPlayNext() })
                onAddToPlaylist?.let { add(RowSheetAction("加入歌单…", onClick = it)) }
                onShowInfo?.let { add(RowSheetAction("查看歌曲信息", onClick = it)) }
                onEditInfo?.let { add(RowSheetAction("编辑信息…", onClick = it)) }
                onRecognize?.let { add(RowSheetAction("识别歌曲", onClick = it)) }
                onRemoveFromLibrary?.let {
                    add(RowSheetAction("从列表移除（不删文件）", onClick = it))
                }
                onDeleteFile?.let {
                    add(RowSheetAction("删除文件…", destructive = true, onClick = it))
                }
                onEnterMultiSelect?.let {
                    add(RowSheetAction("多选删除", destructive = true, onClick = it))
                }
            },
            onDismiss = { actionsOpen = false }
        )
    }
}

/** 长按动作面板的一项。destructive = true 的项会染成警示色并归入最后一组。 */
data class RowSheetAction(
    val label: String,
    val destructive: Boolean = false,
    val onClick: () -> Unit
)

/**
 * 长按行弹出的动作面板（沿用现有的底部 sheet 视觉与 ScanScopeSheet 一致）。
 *
 * 行尾不再常驻 ⋮ 之后，这是低频操作的唯一入口；破坏性项排在最后并单独分组。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RowActionSheet(
    title: String,
    subtitle: String?,
    actions: List<RowSheetAction>,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = skin.surface.solidSurface(),
        dragHandle = {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(skin.textMuted.copy(alpha = 0.45f))
                )
            }
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            actions.forEachIndexed { index, action ->
                if (action.destructive && index > 0 && !actions[index - 1].destructive) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        color = skin.border
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            action.onClick()
                        }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = action.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (action.destructive) skin.danger else skin.text
                    )
                }
            }
        }
    }
}

/** 多选态的选择圈（复用现有 Check 图标和 accent 色，不引入新视觉） */
@Composable
fun SelectionCircle(selected: Boolean, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (selected) skin.accent else Color.Transparent)
            .border(
                1.dp,
                if (selected) skin.accent else skin.textMuted.copy(alpha = 0.5f),
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            androidx.compose.material3.Icon(
                imageVector = SonanceIcons.Check,
                contentDescription = null,
                tint = skin.onAccent,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

/* ============================================================
 * 专辑卡片
 * ============================================================ */

@Composable
fun AlbumCard(
    album: Album,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    isCurrent: Boolean = false,
    coverCorner: Dp = 14.dp
) {
    val skin = LocalSkin.current
    val motion = LocalMotionConfig.current
    Column(
        modifier = modifier
            .pressSpring(enabled = motion.touchSpringFeedback, pressedScale = 0.97f)
            .clip(RoundedCornerShape(coverCorner + 4.dp))
            .background(skin.glassCardBg(highlighted = isCurrent))
            .border(
                width = if (isCurrent) 1.dp else 0.7.dp,
                color = skin.glassCardBorder(highlighted = isCurrent),
                shape = RoundedCornerShape(coverCorner + 4.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(coverCorner))
                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(coverCorner))
        ) {
            CoverArt(
                albumId = album.albumId,
                seed = album.name + album.artist,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                cornerRadius = 0.dp,
                sizePx = 600,
                sourceUri = album.songs.firstOrNull()?.uri,
                songId = album.songs.firstOrNull()?.id ?: -1L,
                coverKey = album.songs.firstOrNull()
                    ?.let { OnlineCover.keyOf(it.title, it.artist) }
            )
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(if (isCurrent) skin.accent.copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.48f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                    .clickable(onClick = onPlay),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(
                    imageVector = SonanceIcons.Play,
                    contentDescription = "播放专辑",
                    tint = if (isCurrent) skin.onAccent else Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
            if (isCurrent) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(skin.accent)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text("播放中", style = MaterialTheme.typography.labelSmall, color = skin.onAccent)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = album.name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (isCurrent) skin.accent else skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${album.artist} · ${album.songs.size} 首",
            style = MaterialTheme.typography.bodySmall,
            color = skin.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

/* ============================================================
 * 通用实体行（艺术家 / 文件夹）
 * ============================================================ */

@Composable
fun ArtistRow(
    artist: Artist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    EntityRow(
        title = artist.name,
        subtitle = "${artist.songs.size} 首 · ${artist.albumCount} 张专辑",
        seed = artist.name,
        albumId = artist.songs.firstOrNull()?.albumId ?: -1L,
        sourceUri = artist.songs.firstOrNull()?.uri,
        songId = artist.songs.firstOrNull()?.id ?: -1L,
        coverKey = artist.songs.firstOrNull()
            ?.let { OnlineCover.keyOf(it.title, it.artist) },
        circular = true,
        onClick = onClick,
        modifier = modifier
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun FolderRow(
    folder: MusicFolder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** 已排除的文件夹：置灰显示，点击走「恢复」询问 */
    excluded: Boolean = false,
    /** 多选模式：右侧显示勾选圈 */
    selectMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    EntityRow(
        title = folder.name,
        subtitle = if (excluded) "已排除 · ${folder.path}" else "${folder.songs.size} 首 · ${folder.path}",
        seed = folder.path,
        albumId = folder.songs.firstOrNull()?.albumId ?: -1L,
        sourceUri = folder.songs.firstOrNull()?.uri,
        circular = false,
        onClick = onClick,
        modifier = modifier.then(
            if (excluded) Modifier.graphicsLayer { alpha = 0.45f } else Modifier
        ),
        leadingIcon = SonanceIcons.Folder,
        leadingTint = if (excluded) skin.textDim else skin.accent,
        onLongClick = onLongClick,
        trailing = if (selectMode && !excluded) {
            {
                Box(
                    Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(if (selected) skin.accent else Color.Transparent)
                        .border(1.5.dp, if (selected) skin.accent else skin.textMuted, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        androidx.compose.material3.Icon(
                            imageVector = SonanceIcons.Check,
                            contentDescription = null,
                            tint = skin.bg,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        } else null
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun EntityRow(
    title: String,
    subtitle: String,
    seed: String,
    albumId: Long,
    circular: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sourceUri: android.net.Uri? = null,
    songId: Long = -1L,
    coverKey: String? = null,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    leadingTint: Color = Color.Unspecified,
    onLongClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(skin.glassCardBg())
            .border(0.7.dp, skin.glassCardBorder(), shape)
            .then(
                if (onLongClick != null) {
                    Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
                } else {
                    Modifier.clickable(onClick = onClick)
                }
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(if (circular) CircleShape else RoundedCornerShape(12.dp))
                .background(if (leadingIcon != null) skin.accentGlow else skin.softPillBg()),
            contentAlignment = Alignment.Center
        ) {
            if (leadingIcon != null) {
                androidx.compose.material3.Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingTint,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                CoverArt(
                    albumId = albumId,
                    seed = seed,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                    cornerRadius = if (circular) 23.dp else 12.dp,
                    sizePx = 220,
                    showPlaceholderMark = false,
                    sourceUri = sourceUri,
                    songId = songId,
                    coverKey = coverKey
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        if (trailing != null) {
            trailing()
        } else {
            androidx.compose.material3.Icon(
                imageVector = SonanceIcons.ArrowLeft,
                contentDescription = null,
                tint = skin.textMuted,
                modifier = Modifier
                    .size(16.dp)
                    .rotate(180f)
            )
        }
    }
}

/* ============================================================
 * 紧凑歌曲行（播放队列用）
 * ============================================================ */

@Composable
fun QueueSongRow(
    song: Song,
    index: Int,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isCurrent) skin.accentGlow else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val numStr = (index + 1).toString()
        val indexWidth = when {
            numStr.length >= 5 -> 40.dp
            numStr.length >= 4 -> 34.dp
            numStr.length >= 3 -> 26.dp
            else -> 20.dp
        }
        Box(Modifier.defaultMinSize(minWidth = indexWidth), contentAlignment = Alignment.Center) {
            if (isCurrent) {
                EqualizerBars(active = isPlaying, color = skin.accent, barWidth = 2.5.dp, height = 12.dp)
            } else {
                Text(
                    text = numStr,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = skin.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (isCurrent) skin.accent else skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            song.durationText,
            style = MaterialTheme.typography.bodySmall,
            color = skin.textMuted
        )
        IconAction(
            icon = SonanceIcons.Trash,
            contentDescription = "从队列移除",
            onClick = onRemove,
            iconSize = 16.dp,
            tint = skin.textMuted
        )
    }
}
