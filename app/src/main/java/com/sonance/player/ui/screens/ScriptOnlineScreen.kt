package com.sonance.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.LibraryTab
import com.sonance.player.data.RemotePlaylist
import com.sonance.player.data.RemoteTrack
import com.sonance.player.data.lx.LxSearchMode
import com.sonance.player.data.remoteSongId
import com.sonance.player.data.script.ScriptRecord
import com.sonance.player.data.script.ScriptSource
import com.sonance.player.data.script.ScriptTier
import com.sonance.player.playback.PlayerUiState
import com.sonance.player.ui.components.EmptyState
import com.sonance.player.ui.components.LoadingState
import com.sonance.player.ui.components.LocalBottomOverlayReserve
import com.sonance.player.ui.components.PillButton
import com.sonance.player.ui.components.PlaceholderCover
import com.sonance.player.ui.components.hapticTick
import com.sonance.player.ui.components.rememberRemoteCover
import com.sonance.player.ui.components.tvAdaptiveGridColumns
import com.sonance.player.ui.components.tvFocusHighlight
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.sheets.LiveEqualizerMiniBars
import com.sonance.player.ui.sheets.rememberEqStudioClock
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.Skin
import com.sonance.player.ui.theme.solidSurface

private data class ScriptActionTarget(
    val track: RemoteTrack,
    val tracks: List<RemoteTrack>,
    val index: Int
)

private fun scAccent2(skin: Skin): Color =
    lerp(skin.accent, if (skin.isLight) Color(0xFFE38646) else Color(0xFFFFC178), 0.42f)

private fun scGlassBg(skin: Skin, strong: Boolean = false): Color = when {
    skin.immersive && skin.isLight -> Color.White.copy(alpha = if (strong) 0.88f else 0.76f)
    skin.immersive -> Color(0xFF10141C).copy(alpha = if (strong) 0.74f else 0.56f)
    skin.isLight -> Color.White.copy(alpha = if (strong) 0.96f else 0.86f)
    else -> skin.surface.copy(alpha = if (strong) 0.90f else 0.74f)
}

private fun scGlassBorder(skin: Skin, highlighted: Boolean = false): Color = when {
    highlighted -> skin.accent.copy(alpha = if (skin.isLight) 0.36f else 0.42f)
    skin.isLight -> Color(0xFF14201C).copy(alpha = 0.075f)
    else -> Color.White.copy(alpha = 0.095f)
}

private fun scHairline(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.068f) else Color.White.copy(alpha = 0.072f)

private fun scSoftFill(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.052f) else Color.White.copy(alpha = 0.068f)

/**
 * 脚本音乐独立在线乐库（在洛雪模式下直接以「云听」一级 Tab 挂载）。
 *
 * 高定视觉重构：
 * - 砍掉厚重方框 Hero，采用无框大字「发现 / 搜索」顶栏（居中渐变指示条）+ 音效工作室同款微频谱音质胶囊；
 * - 纤薄丝绸音源状态带 + 轻盈磨砂搜索胶囊；
 * - 无框杂志渐变歌单画廊 + 统一琉璃发丝分组曲目流；
 * - 沉浸封面柔光歌单详情页。
 */
@Composable
fun ScriptOnlineScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val record = vm.scriptRecord
    val sourceId = remember(record?.id) { ScriptSource.sourceIdFor(record?.id.orEmpty()) }
    val studioClock = rememberEqStudioClock(enabled = true)
    var actionTarget by remember { mutableStateOf<ScriptActionTarget?>(null) }
    var searchTabActive by remember { mutableStateOf(false) }

    val onLongPressTrack: (List<RemoteTrack>, Int) -> Unit = { tracks, index ->
        val t = tracks.getOrNull(index)
        if (t != null) {
            hapticTick(context)
            actionTarget = ScriptActionTarget(t, tracks, index)
        }
    }

    val inSearchView = searchTabActive || vm.scriptQuery.isNotBlank()

    BackHandler(enabled = vm.scriptDetailPlaylist == null && inSearchView) {
        if (vm.scriptQuery.isNotBlank()) {
            vm.clearScriptSearch()
        } else {
            searchTabActive = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (record == null) {
            EmptyState(
                icon = SonanceIcons.Layers,
                title = "尚未导入音源脚本",
                subtitle = "请前往「设置 → 隐藏区块 → 脚本音源」导入 .jsx 脚本文件",
                actionLabel = "去设置",
                onAction = { vm.selectTab(LibraryTab.SETTINGS) }
            )
        } else if (vm.scriptDetailPlaylist != null) {
            ScriptPlaylistDetailView(
                vm = vm,
                playerState = playerState,
                sourceId = sourceId,
                clock = studioClock,
                onLongPressTrack = onLongPressTrack
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                // 1) 无框大字顶栏（发现 / 搜索，居中渐变指示条）+ 音质微频谱胶囊 + 刷新圆钮
                ScriptFramelessTopBar(
                    vm = vm,
                    inSearchView = inSearchView,
                    clock = studioClock,
                    onSelectDiscover = {
                        searchTabActive = false
                        if (vm.scriptQuery.isNotBlank()) vm.clearScriptSearch()
                    },
                    onSelectSearch = {
                        searchTabActive = true
                    },
                    onRefreshHome = { vm.loadScriptHome(force = true) }
                )

                if (!inSearchView) {
                    // 发现主页：纤薄音源状态带 + 搜索触发胶囊 + 杂志歌单画廊 + 琉璃发丝曲目流
                    ScriptHomeBody(
                        vm = vm,
                        record = record,
                        playerState = playerState,
                        sourceId = sourceId,
                        clock = studioClock,
                        onOpenSearch = { searchTabActive = true },
                        onOpenSettings = { vm.selectTab(LibraryTab.SETTINGS) },
                        onLongPressTrack = onLongPressTrack
                    )
                } else {
                    // 搜索视图：轻盈搜索框 + 无框居中模式切换（单曲 / 歌单 / 歌手）+ 历史芯片 / 结果流
                    ScriptEditorialSearchBar(
                        query = vm.scriptQuery,
                        onQueryChange = { vm.updateScriptQuery(it) },
                        onSearch = {
                            keyboard?.hide()
                            vm.searchScript()
                        },
                        onClear = { vm.clearScriptSearch() }
                    )
                    if (vm.scriptQuery.isNotBlank()) {
                        ScriptModeTabs(
                            selected = vm.scriptSearchMode,
                            onSelect = { vm.changeScriptSearchMode(it) }
                        )
                    } else {
                        ScriptHistoryStrip(
                            history = vm.scriptHistory,
                            onPick = { vm.searchScript(it) },
                            onRemove = { vm.removeScriptHistory(it) },
                            onClearAll = { vm.clearScriptHistory() }
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        if (vm.scriptQuery.isBlank()) {
                            EmptyState(
                                icon = SonanceIcons.Search,
                                title = "输入歌名、歌手或歌单关键词",
                                subtitle = "支持单曲、歌单与歌手聚合检索"
                            )
                        } else {
                            when (vm.scriptSearchMode) {
                                LxSearchMode.SONG -> ScriptSongSearchBody(vm, playerState, sourceId, studioClock, onLongPressTrack)
                                LxSearchMode.SHEET -> ScriptSheetSearchBody(vm)
                                LxSearchMode.ARTIST -> ScriptArtistSearchBody(vm, playerState, sourceId, studioClock, onLongPressTrack)
                            }
                        }
                    }
                }
            }
        }

        val target = actionTarget
        if (target != null) {
            ScriptTrackActionDialog(
                track = target.track,
                downloaded = vm.isScriptTrackDownloaded(target.track),
                onPlayNow = {
                    actionTarget = null
                    vm.playScriptTrackAt(target.tracks, target.index)
                },
                onDownload = {
                    actionTarget = null
                    vm.downloadSingleScriptTrack(target.track)
                },
                onDismiss = { actionTarget = null }
            )
        }
    }
}

/* ============================================================
 * 顶部无框大字中枢 + 纤薄丝绸音源带 + 搜索栏
 * ============================================================ */

@Composable
private fun ScriptFramelessTopBar(
    vm: SonanceViewModel,
    inSearchView: Boolean,
    clock: State<Float>,
    onSelectDiscover: () -> Unit,
    onSelectSearch: () -> Unit,
    onRefreshHome: () -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = scAccent2(skin)
    var tierMenu by remember { mutableStateOf(false) }
    val tier = ScriptTier.byId(vm.scriptQuality)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            listOf(false to "发现", true to "搜索").forEach { (isSearchTab, label) ->
                val active = inSearchView == isSearchTab
                val indW by animateDpAsState(
                    targetValue = if (active) 20.dp else 0.dp,
                    animationSpec = tween(220),
                    label = "scriptTopTabInd"
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (isSearchTab) onSelectSearch() else onSelectDiscover()
                    }
                ) {
                    Text(
                        text = label,
                        fontSize = if (active) 21.sp else 15.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) skin.text else skin.textMuted,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .width(indW)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(skin.accent, accent2)))
                    )
                }
            }
        }

        // 音效工作室同款动态微频谱音质胶囊
        Box {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(scSoftFill(skin))
                    .border(0.75.dp, scGlassBorder(skin), CircleShape)
                    .clickable { tierMenu = true }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                LiveEqualizerMiniBars(
                    clock = clock,
                    color = skin.accent,
                    modifier = Modifier.size(width = 14.dp, height = 11.dp)
                )
                Text(
                    text = tier.title,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.textDim,
                    maxLines = 1
                )
            }
            DropdownMenu(
                expanded = tierMenu,
                onDismissRequest = { tierMenu = false },
                modifier = Modifier.background(skin.surface.solidSurface())
            ) {
                ScriptTier.entries.forEach { item ->
                    val selected = item.id == tier.id
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) skin.accent else skin.text
                                )
                                Text(
                                    text = item.badge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = skin.textMuted
                                )
                            }
                        },
                        onClick = {
                            tierMenu = false
                            vm.changeScriptQuality(item.id)
                        }
                    )
                }
            }
        }

        // 极简刷新圆钮
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(scSoftFill(skin))
                .border(0.75.dp, scGlassBorder(skin), CircleShape)
                .clickable(enabled = !vm.scriptHomeLoading, onClick = onRefreshHome),
            contentAlignment = Alignment.Center
        ) {
            if (vm.scriptHomeLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.6.dp,
                    color = skin.accent
                )
            } else {
                Icon(SonanceIcons.Refresh, "换一批", tint = skin.text, modifier = Modifier.size(15.dp))
            }
        }
    }
}

@Composable
private fun ScriptSourceRibbon(
    record: ScriptRecord,
    onManageClick: () -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = scAccent2(skin)
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scGlassBg(skin))
            .drawBehind {
                drawRect(
                    brush = Brush.horizontalGradient(
                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.11f else 0.15f),
                        0.58f to Color.Transparent,
                        1f to accent2.copy(alpha = if (skin.isLight) 0.09f else 0.12f)
                    )
                )
            }
            .border(0.75.dp, scGlassBorder(skin), shape)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(skin.accent))
                Text(
                    text = if (record.isTicket) "按次授权 · 已就绪" else "专属脚本已就绪",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent
                )
                Text(
                    text = "· ${record.actions.size} 项能力",
                    fontSize = 10.5.sp,
                    color = skin.textMuted
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = record.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = "管理 ›",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = skin.textDim,
            modifier = Modifier
                .clip(CircleShape)
                .background(scSoftFill(skin))
                .border(0.7.dp, scGlassBorder(skin), CircleShape)
                .clickable(onClick = onManageClick)
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun ScriptEditorialSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .clip(shape)
            .background(scGlassBg(skin))
            .border(0.8.dp, scGlassBorder(skin, highlighted = query.isNotBlank()), shape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Icon(SonanceIcons.Search, null, tint = if (query.isNotBlank()) skin.accent else skin.textMuted, modifier = Modifier.size(16.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("搜索单曲、歌单或歌手…", fontSize = 13.sp, color = skin.textMuted)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = skin.text, fontSize = 13.5.sp),
                cursorBrush = SolidColor(skin.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = SonanceIcons.Close,
                contentDescription = "清空",
                tint = skin.textMuted,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onClear)
            )
            Text(
                text = "搜索",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = skin.accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(skin.accent.copy(alpha = 0.14f))
                    .clickable(onClick = onSearch)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScriptHistoryStrip(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit
) {
    if (history.isEmpty()) return
    val skin = LocalSkin.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("最近搜索", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = skin.textMuted)
            Text(
                text = "清空",
                fontSize = 11.5.sp,
                color = skin.textDim,
                modifier = Modifier.clickable(onClick = onClearAll)
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            history.forEach { term ->
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(scSoftFill(skin))
                        .border(0.7.dp, scGlassBorder(skin), CircleShape)
                        .clickable { onPick(term) }
                        .padding(start = 11.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(term, fontSize = 11.5.sp, color = skin.textDim, maxLines = 1)
                    Icon(
                        imageVector = SonanceIcons.Close,
                        contentDescription = "删除",
                        tint = skin.textMuted,
                        modifier = Modifier
                            .size(11.dp)
                            .clickable { onRemove(term) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ScriptModeTabs(selected: LxSearchMode, onSelect: (LxSearchMode) -> Unit) {
    val skin = LocalSkin.current
    val accent2 = scAccent2(skin)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(
            LxSearchMode.SONG to "单曲",
            LxSearchMode.SHEET to "歌单",
            LxSearchMode.ARTIST to "歌手"
        ).forEach { (mode, label) ->
            val active = selected == mode
            val indW by animateDpAsState(
                targetValue = if (active) 18.dp else 0.dp,
                animationSpec = tween(200),
                label = "scriptModeInd"
            )
            Column(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(mode) }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = label,
                    fontSize = if (active) 15.5.sp else 13.5.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    color = if (active) skin.text else skin.textMuted
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(indW)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(skin.accent, accent2)))
                )
            }
        }
    }
}

/* ============================================================
 * 首页发现（无框杂志歌单画廊 + 统一琉璃发丝曲目流）
 * ============================================================ */

@Composable
private fun ScriptSectionEyebrow(
    title: String,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = skin.text
        )
        if (trailing != null && onTrailingClick != null) {
            Text(
                text = trailing,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onTrailingClick)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            )
        } else if (trailing != null) {
            Text(trailing, fontSize = 11.5.sp, color = skin.textMuted)
        }
    }
}

@Composable
private fun ScriptHomeBody(
    vm: SonanceViewModel,
    record: ScriptRecord,
    playerState: PlayerUiState,
    sourceId: String,
    clock: State<Float>,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onLongPressTrack: (List<RemoteTrack>, Int) -> Unit
) {
    val skin = LocalSkin.current
    val bottomReserve = LocalBottomOverlayReserve.current
    val playlists = vm.scriptRecPlaylists
    val tracks = vm.scriptRecTracks

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 2.dp,
            bottom = 26.dp + bottomReserve
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sc_source_ribbon") {
            ScriptSourceRibbon(record = record, onManageClick = onOpenSettings)
        }

        item(key = "sc_search_trigger") {
            val shape = RoundedCornerShape(18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(scGlassBg(skin))
                    .border(0.75.dp, scGlassBorder(skin), shape)
                    .clickable(onClick = onOpenSearch)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Icon(SonanceIcons.Search, null, tint = skin.textMuted, modifier = Modifier.size(15.dp))
                Text(
                    text = "搜索单曲、歌单或歌手…",
                    fontSize = 12.5.sp,
                    color = skin.textMuted,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "全网解析",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.accent
                )
            }
        }

        vm.scriptHomeError?.let { homeError ->
            item(key = "sc_home_err") {
                val shape = RoundedCornerShape(15.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(skin.danger.copy(alpha = 0.11f))
                        .border(0.75.dp, skin.danger.copy(alpha = 0.30f), shape)
                        .clickable { vm.loadScriptHome(force = true) }
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(homeError, fontSize = 12.sp, color = skin.danger, modifier = Modifier.weight(1f))
                    Text("重试", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = skin.accent)
                }
            }
        }

        when {
            vm.scriptHomeLoading && playlists.isEmpty() && tracks.isEmpty() -> {
                item(key = "sc_loading") {
                    Box(Modifier.fillMaxWidth().height(260.dp)) {
                        LoadingState(
                            title = "正在加载云听曲库…",
                            subtitle = "首次调用脚本可能需要几秒"
                        )
                    }
                }
            }
            playlists.isEmpty() && tracks.isEmpty() -> {
                item(key = "sc_empty") {
                    Box(Modifier.fillMaxWidth().height(240.dp)) {
                        EmptyState(
                            icon = SonanceIcons.Layers,
                            title = "暂无推荐内容",
                            subtitle = "试试搜索歌曲、歌单或歌手",
                            actionLabel = "换一批",
                            onAction = { vm.loadScriptHome(force = true) }
                        )
                    }
                }
            }
            else -> {
                if (playlists.isNotEmpty()) {
                    item(key = "sc_gallery_playlists") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScriptSectionEyebrow(
                                title = "精选歌单",
                                trailing = "换一批 ⟳",
                                onTrailingClick = { vm.loadScriptHome(force = true) }
                            )
                            LazyRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(11.dp)
                            ) {
                                itemsIndexed(
                                    items = playlists,
                                    key = { idx, p -> "rec_sheet_${idx}_${p.remoteId}" }
                                ) { _, playlist ->
                                    ScriptGalleryPlaylistCard(
                                        playlist = playlist,
                                        onClick = { vm.openScriptPlaylist(playlist) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (tracks.isNotEmpty()) {
                    item(key = "sc_featured_tracks") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ScriptSectionEyebrow(
                                title = "精选单曲",
                                trailing = "▶ 播放全部",
                                onTrailingClick = { vm.playScriptAll(tracks) }
                            )
                            val groupShape = RoundedCornerShape(22.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(groupShape)
                                    .background(scGlassBg(skin))
                                    .border(0.75.dp, scGlassBorder(skin), groupShape)
                            ) {
                                tracks.forEachIndexed { index, track ->
                                    if (index > 0) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = 66.dp, end = 14.dp)
                                                .height(0.65.dp)
                                                .background(scHairline(skin))
                                        )
                                    }
                                    ScriptGlassTrackRow(
                                        vm = vm,
                                        playerState = playerState,
                                        sourceId = sourceId,
                                        track = track,
                                        clock = clock,
                                        onLongClick = { onLongPressTrack(tracks, index) },
                                        onClick = { vm.playScriptTrackAt(tracks, index) }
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

/** 无框杂志感沉浸歌单画廊卡（封面铺满 + 顶部柔和徽标 + 底部暗幕渐变叠字）。 */
@Composable
private fun ScriptGalleryPlaylistCard(
    playlist: RemotePlaylist,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cover = rememberRemoteCover(playlist.coverUrl, 360)
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .width(146.dp)
            .height(174.dp)
            .tvFocusHighlight(shape = shape, borderWidth = 2.dp, focusedScale = 1.03f)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        if (cover != null) {
            Image(
                bitmap = cover,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PlaceholderCover(
                seed = "script_shelf_${playlist.remoteId}",
                showMark = true,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.08f),
                        0.45f to Color.Black.copy(alpha = 0.16f),
                        1.0f to Color(0xFF080B10).copy(alpha = 0.88f)
                    )
                )
        )
        if (playlist.trackCount > 0) {
            Text(
                text = "${playlist.trackCount} 首",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.92f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(9.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.36f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp)
        ) {
            Text(
                text = playlist.name,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                lineHeight = 16.5.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (playlist.creatorName.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = playlist.creatorName,
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScriptGlassTrackRow(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    sourceId: String,
    track: RemoteTrack,
    clock: State<Float>,
    indexNumber: Int? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    val accent2 = scAccent2(skin)
    val songId = remoteSongId(sourceId, track.remoteId)
    val isCurrent = playerState.mediaId == songId
    val isPlaying = isCurrent && playerState.isPlaying
    val downloaded = vm.isScriptTrackDownloaded(track)
    val thumb = rememberRemoteCover(track.coverUrl, 160)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isCurrent) {
                    Modifier.background(
                        Brush.horizontalGradient(
                            listOf(
                                skin.accent.copy(alpha = if (skin.isLight) 0.12f else 0.15f),
                                Color.Transparent
                            )
                        )
                    )
                } else Modifier
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (indexNumber != null) {
            Text(
                text = "%02d".format(indexNumber),
                fontSize = 12.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) skin.accent else skin.textMuted,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.width(22.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(skin.surface3)
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb,
                        contentDescription = track.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    PlaceholderCover(
                        seed = "script_tr_${track.remoteId}",
                        showMark = false,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    !track.playable -> skin.textMuted
                    isCurrent -> skin.accent
                    else -> skin.text
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badgeText = when {
                    !track.playable -> "不可播"
                    downloaded -> "已存"
                    else -> ScriptTier.byId(vm.scriptQuality).badge.ifBlank { "SQ" }
                }
                val badgeBg = when {
                    !track.playable -> scSoftFill(skin)
                    downloaded -> skin.accent.copy(alpha = 0.14f)
                    else -> accent2.copy(alpha = 0.15f)
                }
                val badgeFg = when {
                    !track.playable -> skin.textMuted
                    downloaded -> skin.accent
                    else -> accent2
                }
                Text(
                    text = badgeText,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(badgeBg)
                        .padding(horizontal = 5.5.dp, vertical = 1.dp)
                )
                val sub = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
                Text(
                    text = sub.ifBlank { "云听曲库" },
                    fontSize = 11.sp,
                    color = skin.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isPlaying) {
            LiveEqualizerMiniBars(
                clock = clock,
                color = skin.accent,
                modifier = Modifier.size(width = 14.dp, height = 12.dp)
            )
        } else if (onLongClick != null) {
            Icon(
                imageVector = SonanceIcons.MoreHorizontal,
                contentDescription = "更多",
                tint = skin.textMuted,
                modifier = Modifier
                    .size(18.dp)
                    .clickable(onClick = onLongClick)
            )
        }
    }
}

/* ============================================================
 * 搜索结果（单曲 / 歌单 / 歌手）
 * ============================================================ */

@Composable
private fun ScriptSongSearchBody(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    sourceId: String,
    clock: State<Float>,
    onLongPressTrack: (List<RemoteTrack>, Int) -> Unit
) {
    val skin = LocalSkin.current
    val bottomReserve = LocalBottomOverlayReserve.current
    val results = vm.scriptSongResults
    when {
        vm.scriptSongSearching && results.isEmpty() -> LoadingState(
            title = "正在搜索单曲…",
            subtitle = "云听正在聚合多平台曲库"
        )
        vm.scriptSongError != null && results.isEmpty() -> EmptyState(
            icon = SonanceIcons.Search,
            title = vm.scriptSongError ?: "搜索失败",
            subtitle = "请检查网络连接后重试",
            actionLabel = "重试",
            onAction = { vm.searchScript() }
        )
        results.isEmpty() -> EmptyState(
            icon = SonanceIcons.Music,
            title = "未找到「${vm.scriptQuery}」",
            subtitle = "换个关键词试试，或切换到歌单 / 歌手搜索"
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 28.dp + bottomReserve
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "script_song_count") {
                val totalText = if (vm.scriptSongTotal > 0) "共 ${vm.scriptSongTotal} 首 · " else ""
                ScriptSectionEyebrow(
                    title = "「${vm.scriptQuery}」单曲结果",
                    trailing = "${totalText}已加载 ${results.size} 首"
                )
            }
            item(key = "script_song_group") {
                val groupShape = RoundedCornerShape(22.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(groupShape)
                        .background(scGlassBg(skin))
                        .border(0.75.dp, scGlassBorder(skin), groupShape)
                ) {
                    results.forEachIndexed { index, track ->
                        if (index > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 66.dp, end = 14.dp)
                                    .height(0.65.dp)
                                    .background(scHairline(skin))
                            )
                        }
                        ScriptGlassTrackRow(
                            vm = vm,
                            playerState = playerState,
                            sourceId = sourceId,
                            track = track,
                            clock = clock,
                            onLongClick = { onLongPressTrack(results, index) },
                            onClick = { vm.playScriptTrackAt(results, index) }
                        )
                    }
                }
            }
            if (vm.scriptSongHasMore) {
                item(key = "script_song_load_more") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PillButton(
                            label = if (vm.scriptSongLoadingMore) "正在加载…" else "加载更多单曲",
                            enabled = !vm.scriptSongLoadingMore,
                            filled = false,
                            onClick = { vm.loadMoreScript() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptSheetSearchBody(vm: SonanceViewModel) {
    val bottomReserve = LocalBottomOverlayReserve.current
    when {
        vm.scriptSheetSearching && vm.scriptSheetResults.isEmpty() -> LoadingState(
            title = "正在搜索歌单…",
            subtitle = "云听正在聚合多平台歌单"
        )
        vm.scriptSheetError != null && vm.scriptSheetResults.isEmpty() -> EmptyState(
            icon = SonanceIcons.Album,
            title = vm.scriptSheetError ?: "歌单搜索失败",
            subtitle = "请检查网络连接后重试",
            actionLabel = "重试",
            onAction = { vm.searchScript() }
        )
        vm.scriptSheetResults.isEmpty() -> EmptyState(
            icon = SonanceIcons.Album,
            title = "未找到相关歌单",
            subtitle = "换个关键词试试，或切换到单曲搜索"
        )
        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val gridCols = tvAdaptiveGridColumns(maxWidth)
            val rows = remember(vm.scriptSheetResults, gridCols) {
                vm.scriptSheetResults.chunked(gridCols)
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 28.dp + bottomReserve
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "sheet_count_hint") {
                    val totalText = if (vm.scriptSheetTotal > 0) "共 ${vm.scriptSheetTotal} 个 · " else ""
                    ScriptSectionEyebrow(
                        title = "相关歌单",
                        trailing = "${totalText}已加载 ${vm.scriptSheetResults.size} 个"
                    )
                }
                itemsIndexed(
                    items = rows,
                    key = { idx, pair -> "ss_row_${idx}_${pair.first().remoteId}" }
                ) { _, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { p ->
                            ScriptGalleryPlaylistCard(
                                playlist = p,
                                onClick = { vm.openScriptPlaylist(p) },
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(0.86f)
                            )
                        }
                        repeat(gridCols - pair.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (vm.scriptSheetHasMore) {
                    item(key = "script_sheet_load_more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            PillButton(
                                label = if (vm.scriptSheetLoadingMore) "正在加载…" else "加载更多歌单",
                                enabled = !vm.scriptSheetLoadingMore,
                                filled = false,
                                onClick = { vm.loadMoreScript() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScriptArtistSearchBody(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    sourceId: String,
    clock: State<Float>,
    onLongPressTrack: (List<RemoteTrack>, Int) -> Unit
) {
    val skin = LocalSkin.current
    val bottomReserve = LocalBottomOverlayReserve.current
    val results = vm.scriptSongResults
    var selectedArtist by remember(vm.scriptQuery) { mutableStateOf<String?>(null) }
    BackHandler(enabled = selectedArtist != null) { selectedArtist = null }

    val artistGroups = remember(results, vm.scriptQuery) {
        val queryLower = vm.scriptQuery.trim().lowercase()
        val grouped = linkedMapOf<String, MutableList<RemoteTrack>>()
        results.forEach { track ->
            val names = track.artist
                .split("/", "、", ",", "&")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf(track.artist.ifBlank { "未知歌手" }) }
            names.forEach { name ->
                grouped.getOrPut(name) { mutableListOf() }.add(track)
            }
        }
        grouped.entries
            .map { (name, tracks) -> name to tracks.toList() }
            .sortedWith(
                compareByDescending<Pair<String, List<RemoteTrack>>> { (name, _) ->
                    queryLower.isNotEmpty() && name.lowercase() == queryLower
                }.thenByDescending { (name, _) ->
                    queryLower.isNotEmpty() && name.lowercase().contains(queryLower)
                }.thenByDescending { (_, tracks) -> tracks.size }
            )
    }

    when {
        vm.scriptSongSearching && results.isEmpty() -> LoadingState(
            title = "正在搜索歌手…",
            subtitle = "云听正在聚合多平台曲库"
        )
        vm.scriptSongError != null && results.isEmpty() -> EmptyState(
            icon = SonanceIcons.Search,
            title = vm.scriptSongError ?: "搜索失败",
            subtitle = "请检查网络连接后重试",
            actionLabel = "重试",
            onAction = { vm.searchScript() }
        )
        artistGroups.isEmpty() -> EmptyState(
            icon = SonanceIcons.Users,
            title = "未找到相关歌手",
            subtitle = "可尝试更换关键词，或切换到单曲搜索"
        )
        selectedArtist != null -> {
            val artistName = selectedArtist!!
            val artistTracks = artistGroups.firstOrNull { it.first == artistName }?.second.orEmpty()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 6.dp,
                    bottom = 28.dp + bottomReserve
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "artist_back_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedArtist = null }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(scSoftFill(skin)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(SonanceIcons.ArrowLeft, "返回歌手列表", tint = skin.text, modifier = Modifier.size(15.dp))
                        }
                        Text(
                            text = "$artistName · ${artistTracks.size} 首",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = skin.text,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "▶ 播放全部",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.accent,
                            modifier = Modifier.clickable { vm.playScriptAll(artistTracks) }
                        )
                    }
                }
                item(key = "artist_tracks_group") {
                    val groupShape = RoundedCornerShape(22.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(groupShape)
                            .background(scGlassBg(skin))
                            .border(0.75.dp, scGlassBorder(skin), groupShape)
                    ) {
                        artistTracks.forEachIndexed { index, track ->
                            if (index > 0) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(start = 66.dp, end = 14.dp)
                                        .height(0.65.dp)
                                        .background(scHairline(skin))
                                )
                            }
                            ScriptGlassTrackRow(
                                vm = vm,
                                playerState = playerState,
                                sourceId = sourceId,
                                track = track,
                                clock = clock,
                                onLongClick = { onLongPressTrack(artistTracks, index) },
                                onClick = { vm.playScriptTrackAt(artistTracks, index) }
                            )
                        }
                    }
                }
            }
        }
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 28.dp + bottomReserve
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "artist_group_container") {
                val groupShape = RoundedCornerShape(22.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(groupShape)
                        .background(scGlassBg(skin))
                        .border(0.75.dp, scGlassBorder(skin), groupShape)
                ) {
                    artistGroups.forEachIndexed { idx, (name, tracks) ->
                        if (idx > 0) {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(start = 74.dp, end = 14.dp)
                                    .height(0.65.dp)
                                    .background(scHairline(skin))
                            )
                        }
                        val cover = rememberRemoteCover(tracks.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl, 240)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedArtist = name }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(skin.surface3)
                            ) {
                                if (cover != null) {
                                    Image(
                                        bitmap = cover,
                                        contentDescription = name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    PlaceholderCover(
                                        seed = "script_artist_$name",
                                        showMark = false,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = skin.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "聚合代表作 ${tracks.size} 首",
                                    fontSize = 11.5.sp,
                                    color = skin.textDim
                                )
                            }
                            Text("›", fontSize = 16.sp, color = skin.textMuted)
                        }
                    }
                }
            }
        }
    }
}

/* ============================================================
 * 沉浸封面柔光歌单详情页
 * ============================================================ */

@Composable
private fun ScriptPlaylistDetailView(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    sourceId: String,
    clock: State<Float>,
    onLongPressTrack: (List<RemoteTrack>, Int) -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = scAccent2(skin)
    val bottomReserve = LocalBottomOverlayReserve.current
    val playlist = vm.scriptDetailPlaylist ?: return
    val cover = rememberRemoteCover(playlist.coverUrl, 420)
    val tracks = vm.scriptDetailTracks

    Column(Modifier.fillMaxSize()) {
        // 顶部轻盈返回栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(scSoftFill(skin))
                    .border(0.75.dp, scGlassBorder(skin), CircleShape)
                    .clickable { vm.closeScriptPlaylist() },
                contentAlignment = Alignment.Center
            ) {
                Icon(SonanceIcons.ArrowLeft, "返回云听", tint = skin.text, modifier = Modifier.size(16.dp))
            }
            Text(
                text = "歌单详情",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.size(34.dp))
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = 28.dp + bottomReserve
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 封面柔光大头卡
            item(key = "sc_detail_hero") {
                val heroShape = RoundedCornerShape(24.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(heroShape)
                        .background(scGlassBg(skin))
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.22f),
                                    1f to Color.Transparent,
                                    center = Offset(size.width * 0.20f, size.height * 0.20f),
                                    radius = size.minDimension * 1.15f
                                ),
                                radius = size.minDimension * 1.15f,
                                center = Offset(size.width * 0.20f, size.height * 0.20f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    0f to accent2.copy(alpha = if (skin.isLight) 0.10f else 0.14f),
                                    1f to Color.Transparent,
                                    center = Offset(size.width * 0.88f, size.height * 0.88f),
                                    radius = size.minDimension * 0.95f
                                ),
                                radius = size.minDimension * 0.95f,
                                center = Offset(size.width * 0.88f, size.height * 0.88f)
                            )
                        }
                        .border(0.8.dp, scGlassBorder(skin), heroShape)
                        .padding(15.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(skin.surface3)
                        ) {
                            if (cover != null) {
                                Image(
                                    bitmap = cover,
                                    contentDescription = playlist.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                PlaceholderCover(
                                    seed = "script_detail_${playlist.remoteId}",
                                    showMark = true,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "精选歌单",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = skin.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(skin.accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = playlist.name,
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = skin.text,
                                lineHeight = 21.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(5.dp))
                            val meta = buildList {
                                if (playlist.creatorName.isNotBlank()) add(playlist.creatorName)
                                if (tracks.isNotEmpty()) add("${tracks.size} 首曲目")
                                else if (playlist.trackCount > 0) add("${playlist.trackCount} 首曲目")
                            }.joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(meta, fontSize = 11.5.sp, color = skin.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }

                    if (tracks.any { it.playable } && !vm.scriptDetailLoading) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .background(Brush.horizontalGradient(listOf(skin.accent, lerp(skin.accent, accent2, 0.24f))))
                                    .clickable { vm.playScriptAll(tracks) }
                                    .padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(SonanceIcons.Play, null, tint = skin.onAccent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("播放全部", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = skin.onAccent)
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(scSoftFill(skin))
                                    .border(0.75.dp, scGlassBorder(skin), CircleShape)
                                    .clickable {
                                        val shuffled = tracks.filter { it.playable }.shuffled()
                                        if (shuffled.isNotEmpty()) vm.playScriptAll(shuffled)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(SonanceIcons.Shuffle, null, tint = skin.textDim, modifier = Modifier.size(13.dp))
                                Text("随机", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = skin.textDim)
                            }
                        }
                    }
                }
            }

            when {
                vm.scriptDetailLoading -> item(key = "detail_loading") {
                    Box(Modifier.fillMaxWidth().height(240.dp)) {
                        LoadingState(title = "正在加载歌单曲目…", subtitle = "云听正在解析曲目列表")
                    }
                }
                vm.scriptDetailError != null -> item(key = "detail_err") {
                    Box(Modifier.fillMaxWidth().height(220.dp)) {
                        EmptyState(
                            icon = SonanceIcons.Album,
                            title = vm.scriptDetailError ?: "歌单曲目加载失败",
                            subtitle = "请检查网络连接后重试",
                            actionLabel = "重试",
                            onAction = { vm.retryScriptPlaylist() }
                        )
                    }
                }
                tracks.isEmpty() -> item(key = "detail_empty") {
                    Box(Modifier.fillMaxWidth().height(200.dp)) {
                        EmptyState(icon = SonanceIcons.Music, title = "歌单是空的", subtitle = "换一个歌单看看吧")
                    }
                }
                else -> {
                    item(key = "detail_tracks_eyebrow") {
                        ScriptSectionEyebrow(title = "曲目列表", trailing = "长按单曲可下载")
                    }
                    item(key = "detail_tracks_group") {
                        val groupShape = RoundedCornerShape(22.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(groupShape)
                                .background(scGlassBg(skin))
                                .border(0.75.dp, scGlassBorder(skin), groupShape)
                        ) {
                            tracks.forEachIndexed { index, track ->
                                if (index > 0) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(start = 48.dp, end = 14.dp)
                                            .height(0.65.dp)
                                            .background(scHairline(skin))
                                    )
                                }
                                ScriptGlassTrackRow(
                                    vm = vm,
                                    playerState = playerState,
                                    sourceId = sourceId,
                                    track = track,
                                    clock = clock,
                                    indexNumber = index + 1,
                                    onLongClick = { onLongPressTrack(tracks, index) },
                                    onClick = { vm.playScriptTrackAt(tracks, index) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ============================================================
 * 长按操作弹窗
 * ============================================================ */

@Composable
private fun ScriptTrackActionDialog(
    track: RemoteTrack,
    downloaded: Boolean,
    onPlayNow: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface.solidSurface(),
        titleContentColor = skin.text,
        textContentColor = skin.textMuted,
        title = { Text(track.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = skin.textDim)
                }
                if (!track.playable) {
                    Text(
                        text = "${track.unavailableReason ?: "暂无可播音源"}，不支持播放或下载",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted
                    )
                }
                ScriptDialogAction(
                    icon = SonanceIcons.Play,
                    label = "立即播放",
                    enabled = track.playable,
                    onClick = onPlayNow
                )
                ScriptDialogAction(
                    icon = SonanceIcons.Download,
                    label = when {
                        downloaded -> "已下载到本地曲库"
                        !track.playable -> "不可下载（${track.unavailableReason ?: "暂无可播音源"}）"
                        else -> "下载这首歌到本地"
                    },
                    enabled = track.playable && !downloaded,
                    onClick = onDownload
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = skin.textDim) }
        }
    )
}

@Composable
private fun ScriptDialogAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(scSoftFill(skin))
            .border(0.75.dp, scGlassBorder(skin), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) skin.accent else skin.textMuted,
            modifier = Modifier.size(17.dp)
        )
        Text(
            text = label,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) skin.text else skin.textMuted
        )
    }
}
