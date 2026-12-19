package com.sonance.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.ScanState
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.Album
import com.sonance.player.data.Artist
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.CoverRequest
import com.sonance.player.data.INDEXABLE_SORT_FIELDS
import com.sonance.player.data.LetterSections
import com.sonance.player.data.LibraryTab
import com.sonance.player.data.MediaRepository
import com.sonance.player.data.RAIL_LETTERS
import com.sonance.player.data.MusicFolder
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Song
import com.sonance.player.data.ViewMode
import com.sonance.player.data.formatDuration
import com.sonance.player.data.formatSize
import com.sonance.player.playback.PlayMode
import com.sonance.player.playback.PlayerUiState
import com.sonance.player.ui.components.AlbumCard
import com.sonance.player.ui.components.ArtistRow
import com.sonance.player.ui.components.ChipsRow
import com.sonance.player.ui.components.CoverArt
import com.sonance.player.ui.components.EmptyState
import com.sonance.player.ui.components.FolderRow
import com.sonance.player.ui.components.GlassActionChip
import com.sonance.player.ui.components.hapticTick
import com.sonance.player.ui.components.ListHeader
import com.sonance.player.ui.components.LoadingState
import com.sonance.player.ui.components.LocalDenseLayout
import com.sonance.player.ui.components.PillButton
import com.sonance.player.ui.theme.LocalMotionConfig
import com.sonance.player.ui.theme.pressSpring
import com.sonance.player.ui.components.SongAudioSpecCard
import com.sonance.player.ui.components.SongRow
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.isCompactLandscapePhone
import com.sonance.player.ui.theme.ListRowStyle
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.softPillBg
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.font.FontWeight
import com.sonance.player.ui.components.IconAction
import com.sonance.player.ui.components.MenuRow

/* ============================================================
 * 歌曲列表骨架
 * ============================================================ */

/**
 * 列表行封面的请求尺寸。**必须和 `SongRow` 里传的一致**（也是 200），
 * 否则预取解出来的是另一档，真正的行还得再解一次，白做。
 */
internal const val LIST_COVER_PX = 200

/** 参与左右滑动的页签数量（全部 / 最近 / 收藏 / 歌单）。ViewModel 也要用它建滚动状态 */
internal const val PAGE_COUNT = 4

/** 预取在可见区外各外扩多少行。一屏约 12~14 行，上下各 10 行够盖住中速滑动 */
private const val COVER_PREFETCH_AHEAD = 10

@Composable
fun SongList(
    songs: List<Song>,
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showIndex: Boolean = true,
    contentPadding: PaddingValues? = null,
    scrollToCurrentSignal: Int = 0,
    /**
     * 列表的滚动状态。**调用方传进来才能从外部操控滚动**（回到顶部、
     * 判断"是不是在顶部"）—— 默认自己持有一份，老调用点不用改。
     */
    listState: LazyListState = rememberLazyListState(),
    /**
     * 点某首歌时**进队列**的列表，默认就是 [songs]（列表即上下文）。
     *
     * 「全部歌曲」页搜索时要传**未筛选的曲库**：搜索只是找入口，不是
     * "我要只听这几首"。用筛选后的列表当队列的话，搜一首歌点播放就只剩搜索结果，
     * 播完就没了。专辑 / 艺术家 / 文件夹 / 收藏这些页不传，保持"列表即上下文"。
     */
    queueSongs: List<Song> = songs,
    /**
     * 从列表移除某一首的回调。**传 null 就不在菜单里显示这一项** ——
     * 专辑 / 艺术家这些聚合页里，"移除"该作用于哪一层说不清，摆出来只会误导。
     */
    onRemoveFromLibrary: ((Song) -> Unit)? = null,
    /**
     * 是否把「当前播放歌曲是否在可见区内」上报给 [SonanceViewModel.currentSongVisible]。
     *
     * 只有**当前显示在 Pager 里的列表页**才传 true：Pager 会预组合相邻页，
     * 多页同时上报会互相覆盖。
     */
    reportCurrentVisibility: Boolean = false,
    /** 是否响应全局「定位到当前播放歌曲」信号；常驻多页签里仅当前停稳页为 true，避免离屏页跟着白滚 */
    acceptScrollToCurrent: Boolean = true,
    /** 可选顶部内容（如歌单详情 Hero 头部），随列表一起顺滑滚动不占固定可视空间 */
    headerContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val dense = LocalDenseLayout.current
    val layoutDirNow = androidx.compose.ui.platform.LocalLayoutDirection.current
    val bottomOverlayReserve = com.sonance.player.ui.components.LocalBottomOverlayReserve.current
    val basePadding = contentPadding ?: PaddingValues(
        start = 16.dp,
        end = 16.dp,
        top = if (dense) 2.dp else 4.dp,
        bottom = if (dense) 2.dp else 4.dp
    )
    val padding = if (bottomOverlayReserve > 0.dp) {
        PaddingValues(
            start = basePadding.calculateStartPadding(layoutDirNow),
            end = basePadding.calculateEndPadding(layoutDirNow),
            top = basePadding.calculateTopPadding(),
            bottom = basePadding.calculateBottomPadding() + bottomOverlayReserve
        )
    } else basePadding
    // 把 item 里真正要用的原始值提到 lambda 外：否则每一项都闭包住整个 playerState，
    // 播放进度每次跳动都会让可见的每一行跟着重组；点击瞬间优先使用乐观选中 ID，消除背景切换「慢半拍」。
    val currentId = if (vm.optimisticCurrentSongId != -1L) vm.optimisticCurrentSongId else playerState.mediaId
    val isPlaying = playerState.isPlaying
    val favorites = vm.favorites
    val onlineFavorites = vm.onlineFavorites

    // 「回到当前播放」按钮的可见性：基于 LazyListState 的真实可视区间，
    // 当前歌所在行滚出屏幕才显示按钮，滚回来就隐藏。snapshotFlow 会在
    // 每次 layoutInfo 变化（滚动/数据变化）时重新求值，不是距离阈值近似。
    val currentIndex = remember(songs, currentId) {
        if (currentId <= 0L) -1 else songs.indexOfFirst { it.id == currentId }
    }
    if (reportCurrentVisibility) {
        LaunchedEffect(listState, currentIndex) {
            snapshotFlow {
                currentIndex >= 0 &&
                    listState.layoutInfo.visibleItemsInfo.any { it.index == currentIndex }
            }
                .distinctUntilChanged()
                .collect { vm.currentSongVisible = it }
        }
        DisposableEffect(Unit) {
            onDispose { vm.currentSongVisible = false }
        }
    }

    // 「删除文件」的二次确认。状态放在**列表这一层**而不是每一行里：
    // 对话框要盖住整个列表；确认后把目标歌交给 vm，真正的删除还要过
    // MediaStore 那一关（系统自己的「允许删除？」弹窗）。
    var deleteTarget by remember { mutableStateOf<Song?>(null) }

    // 多选删除的二次确认
    var confirmMultiDelete by remember { mutableStateOf(false) }

    // 多选态下返回键先退出多选，而不是退出页面。
    // 这个 BackHandler 注册在列表内容里，晚于根布局的返回处理，因此优先响应。
    BackHandler(enabled = vm.selectionMode) { vm.clearSelection() }

    // 「编辑信息」对话框的目标歌。状态同样放列表这一层：对话框盖住整个列表，
    // 确认后把三个字段交给 vm（真正写盘还要过系统的「允许修改此文件？」）。
    var editTarget by remember { mutableStateOf<Song?>(null) }

    // 「查看歌曲信息」面板。同样放列表层：覆盖整屏，所有列表Tab都复用。
    var infoTarget by remember { mutableStateOf<Song?>(null) }

    // 「加入歌单」的目标歌 / 多选批量。弹层放列表层，所有复用 SongList 的页面都自动获得。
    var addToPlaylistTarget by remember { mutableStateOf<Song?>(null) }
    var addSelectionToPlaylist by remember { mutableStateOf(false) }

    // 滚动期间**降低**封面解码并发（引用计数，杜绝多列表互相踩踏清空并发保护）。
    com.sonance.player.ui.components.TrackArtworkScrollPause(listState) { listState.isScrollInProgress }

    // ---- 封面预取 ----
    //
    // ⚠️ 这里曾经是「`LaunchedEffect` 的 key 用预取窗口」的写法：窗口每变一次
    // （也就是**滚动时每一帧**）就重启一次 effect，每次重新发起 20 个解码请求，
    // 而这些请求跑在 ArtworkLoader 自己的 workScope 上、effect 重启也不会取消。
    // 一次快速滑动就是几百上千个任务堆在 Semaphore 后面，每个还要读文件 / 写磁盘，
    // IO 直接打满 —— UI 线程跟着被饿住，表现就是**列表卡住滑不动，过一两秒又好了**。
    //
    // 现在改成一条流：窗口变化 → debounce 180ms → 只取最终窗口发一次。
    // 滑动过程中基本不发请求（手指不停，窗口一直在变），停下才补，真正"预取"的语义。
    val coverScale = vm.listCoverScale.factor
    LaunchedEffect(listState, songs, coverScale) {
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            val first = visible.firstOrNull()?.index
            val last = visible.lastOrNull()?.index
            if (first == null || last == null) null else first to last
        }
            .distinctUntilChanged()
            // 手指还在滚的时候窗口一直在变，debounce 会把中间那些全丢掉
            .debounce(180L)
            .collect { range ->
                if (range == null) return@collect
                val (first, last) = range
                val targets = ((first - COVER_PREFETCH_AHEAD)..(last + COVER_PREFETCH_AHEAD))
                    .filter { it in songs.indices && (it < first || it > last) }
                    // 一次最多补 12 张：再多也只是堆队列，对首屏没帮助
                    .take(12)
                if (targets.isEmpty()) return@collect
                ArtworkLoader.prefetch(
                    context = context,
                    requests = targets.map { i ->
                        val s = songs[i]
                        CoverRequest(s.albumId, s.uri, OnlineCover.keyOf(s.title, s.artist))
                    },
                    sizePx = (LIST_COVER_PX * coverScale).toInt()
                )
            }
    }

    // 「回到列表时滚到正在播放的歌」。
    // 已经在可视区里就不动 —— 用户自己滚到哪就是哪，别硬拽。
    val acceptScrollNow by rememberUpdatedState(acceptScrollToCurrent)
    LaunchedEffect(scrollToCurrentSignal) {
        if (scrollToCurrentSignal <= 0 || !acceptScrollNow) return@LaunchedEffect
        // 播放器是**异步连上**的：冷启动恢复那次请求很可能赶在 mediaId 就位之前，
        // 直接拿 currentId 会得到 -1 然后白跑一趟（而且请求已经消费掉了，不会再来）。
        // 所以这里等一下，最多 3 秒；平时 currentId 已经有值，走的是上面那条快路径。
        val targetId = if (currentId > 0L) currentId else withTimeoutOrNull(3_000L) {
            vm.player.state.first { it.mediaId > 0L }.mediaId
        } ?: return@LaunchedEffect
        val index = songs.indexOfFirst { it.id == targetId }
        if (index < 0) return@LaunchedEffect
        val visible = listState.layoutInfo.visibleItemsInfo
        if (visible.any { it.index == index }) return@LaunchedEffect
        listState.animateScrollToItem(index)
    }

    // 把捕获了 unstable 值（vm / List<Song>）的回调包到 remember 里，让回调实例稳定；
    // items 块里再传出去的 lambda 只捕获稳定值，编译器就能 memoize，
    // SongRow 的 onClick / onToggleFavorite / onPlayNext 跨帧保持同一实例 → 真正能 skip。
    //
    // 注意捕获的是 [queueSongs] 而不是 [songs]：显示用筛选后的列表，
    // 进队列用完整列表，两者在搜索时不一样。
    val playFromSongs = remember(vm, queueSongs) { { song: Song -> vm.playFrom(queueSongs, song) } }
    val toggleFav = remember(vm) { { id: Long -> vm.toggleFavorite(id) } }
    val playNextSong = remember(vm) { { song: Song -> vm.playNext(song) } }
    val showInfoFor = remember { { song: Song -> infoTarget = song } }
    val addToPlaylistFor = remember { { song: Song -> addToPlaylistTarget = song } }
    val deleteFor = remember { { song: Song -> deleteTarget = song } }
    val editFor = remember { { song: Song -> editTarget = song } }
    val recognizeFor = remember(vm) { { id: Long -> vm.startRecognize(id) } }
    val enterSelectionFor = remember(vm) { { id: Long -> vm.enterSelection(id) } }
    val toggleSelectionFor = remember(vm) { { id: Long -> vm.toggleSelection(id) } }
    val noteLongPress = remember(vm) { { vm.noteLongPressUsed() } }

    // 行分隔方式由用户在设置里定（默认保持原来的"无分界线"）
    val rowStyle = vm.listRowStyle
    val skin = LocalSkin.current
    val rowGap = when (rowStyle) {
        ListRowStyle.SPACED -> 7.dp
        else -> 1.dp
    }

    val layoutDir = androidx.compose.ui.platform.LocalLayoutDirection.current
    val listEndPad = padding.calculateEndPadding(layoutDir)
    val toolbarEndPad = if (listEndPad > 16.dp) listEndPad + 2.dp else 6.dp

    Column(modifier = modifier.fillMaxSize()) {
        if (vm.selectionMode) {
            SelectionToolbar(
                count = vm.selectedSongIds.size,
                allSelected = songs.isNotEmpty() && songs.all { it.id in vm.selectedSongIds },
                onExit = { vm.clearSelection() },
                onToggleAll = {
                    if (songs.all { it.id in vm.selectedSongIds }) vm.deselectAllSongIds()
                    else vm.selectAllSongIds(songs.map { it.id })
                },
                onAddToPlaylist = { addSelectionToPlaylist = true },
                onDelete = { confirmMultiDelete = true },
                endPadding = toolbarEndPad
            )
        }

        // 行尾去掉 ⋮ 之后长按是唯一入口：列表顶部给一条一次性灰字提示，
        // 用户第一次长按后永久收起；纯文字，不是可点控件，也不弹 toast。
        if (!vm.longPressHintShown && !vm.selectionMode) {
            Text(
                text = "长按条目可进行更多操作",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted.copy(alpha = 0.65f),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(rowGap)
        ) {
            if (headerContent != null) {
                item(key = "song_list_header", contentType = "song_list_header") {
                    headerContent()
                }
            }
            itemsIndexed(
                items = songs,
                key = { _, s -> s.id },
                contentType = { _, _ -> "song_row" }
            ) { index, song ->
                Column {
                    val showPlayCount = vm.showListPlayCount
                    val playCountMap = if (showPlayCount) vm.songPlayCounts else emptyMap()
                    SongRow(
                        song = song,
                        index = index,
                        showIndex = showIndex && !vm.hideListIndex,
                        showDuration = !vm.hideListDuration,
                        playCount = if (showPlayCount) (playCountMap[song.id] ?: 0) else null,
                        onShowInfo = { showInfoFor(song) },
                        isCurrent = currentId == song.id,
                        isPlaying = isPlaying,
                        isFavorite = favorites.contains(song.id) ||
                            (onlineFavorites.isNotEmpty() &&
                                com.sonance.player.data.OnlineFavorites.isFavoriteSong(song, favorites, onlineFavorites)),
                        onClick = if (vm.selectionMode) {
                            { toggleSelectionFor(song.id) }
                        } else {
                            { playFromSongs(song) }
                        },
                        onToggleFavorite = { toggleFav(song.id) },
                        onPlayNext = { playNextSong(song) },
                        onAddToPlaylist = { addToPlaylistFor(song) },
                        onRemoveFromLibrary = onRemoveFromLibrary?.let { remove ->
                            { remove(song) }
                        },
                        onDeleteFile = if (song.isLocal) {
                            { deleteFor(song) }
                        } else null,
                        onEnterMultiSelect = if (song.isLocal) {
                            { enterSelectionFor(song.id) }
                        } else null,
                        selectionMode = vm.selectionMode,
                        selected = song.id in vm.selectedSongIds,
                        onEditInfo = if (song.isLocal) {
                            { editFor(song) }
                        } else null,
                        onRecognize = if (song.isLocal) {
                            { recognizeFor(song.id) }
                        } else null,
                        compact = compact || dense,
                        coverScale = coverScale,
                        onLongPressHintUsed = noteLongPress
                    )
                    // 细分隔线：**左右各缩 12dp**，不顶到屏幕边 —— 顶满会变成
                    // "表格线"，把列表切成一条条格子，反而更乱。
                    // 最后一行不画，免得列表底部多一条悬空的线。
                    if ((rowStyle == ListRowStyle.DIVIDER || skin.inkTheme) && index < songs.lastIndex) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = if (skin.inkTheme) 62.dp else 12.dp, end = 12.dp)
                                .height(0.6.dp)
                                .background(
                                    if (skin.inkTheme) {
                                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                                            0.0f to skin.border,
                                            0.78f to skin.border,
                                            1.0f to Color.Transparent
                                        )
                                    } else {
                                        androidx.compose.ui.graphics.SolidColor(
                                            skin.border.copy(alpha = if (dense) 0.5f else 0.65f)
                                        )
                                    }
                                )
                        )
                    }
                }
            }
        }
    }

    // 「加入歌单」弹层：单曲（长按菜单）与多选批量共用同一个组件
    addToPlaylistTarget?.let { target ->
        AddToPlaylistSheet(
            vm = vm,
            songs = listOf(target),
            onDismiss = { addToPlaylistTarget = null }
        )
    }
    if (addSelectionToPlaylist) {
        AddToPlaylistSheet(
            vm = vm,
            songs = songs.filter { it.id in vm.selectedSongIds },
            onDismiss = { addSelectionToPlaylist = false }
        )
    }

    // 多选删除的应用内二次确认
    if (confirmMultiDelete) {
        val selectedSongs = songs.filter { it.id in vm.selectedSongIds }
        AlertDialog(
            onDismissRequest = { confirmMultiDelete = false },
            title = { Text("删除歌曲文件") },
            text = {
                Text("将删除 ${selectedSongs.size} 首歌曲文件，此操作不可恢复，是否确认？")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmMultiDelete = false
                    vm.deleteSelectedSongs(songs)
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmMultiDelete = false }) { Text("取消") }
            }
        )
    }

    // 删除文件的**应用内二次确认**。文案把后果说满 —— 文件级删除没有后悔药，
    // 「仅从列表移除」才是可恢复的那一档（就在同一个菜单里）。
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除文件") },
            text = {
                Text(
                    "将「${target.title} - ${target.artist}」的音频文件从设备上永久删除。" +
                        "此操作不可恢复；删除前系统可能还会再确认一次。"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    vm.deleteSongFiles(listOf(target))
                }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }

    // 「编辑信息」对话框：三个字段预填当前值，写盘后文件同时改成「歌名 - 歌手」。
    // 标题是唯一必填 —— 清空标题媒体库会退回显示文件名。
    editTarget?.let { target ->
        var editTitle by remember(target.id) { mutableStateOf(target.title) }
        var editArtist by remember(target.id) { mutableStateOf(target.artist) }
        var editAlbum by remember(target.id) { mutableStateOf(target.album) }
        val editSkin = LocalSkin.current
        AlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("编辑歌曲信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SongAudioSpecCard(song = target)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(editSkin.surface2)
                            .border(1.dp, editSkin.border, RoundedCornerShape(12.dp))
                            .clickable {
                                editTarget = null
                                vm.openCoverPicker(target.id)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CoverArt(
                            albumId = target.albumId,
                            seed = target.title,
                            modifier = Modifier.size(44.dp),
                            cornerRadius = 8.dp,
                            sizePx = 200,
                            sourceUri = target.uri,
                            songId = target.id,
                            coverKey = OnlineCover.keyOf(target.title, target.artist)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                "歌曲封面",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = editSkin.text
                            )
                            Text(
                                "自定义相册图片或在线搜索封面",
                                style = MaterialTheme.typography.labelSmall,
                                color = editSkin.textMuted
                            )
                        }
                        Text(
                            "更换 / 搜索",
                            style = MaterialTheme.typography.labelMedium,
                            color = editSkin.accent,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(editSkin.accentGlow)
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Text(
                        "修改会写入音频文件的标签，并将文件改名为「歌名 - 歌手」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = editSkin.textMuted
                    )
                    OutlinedTextField(
                        value = editTitle,
                        onValueChange = { editTitle = it },
                        label = { Text("歌名") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = editSkin.accent,
                            unfocusedBorderColor = editSkin.border2,
                            focusedTextColor = editSkin.text,
                            unfocusedTextColor = editSkin.text,
                            cursorColor = editSkin.accent
                        )
                    )
                    OutlinedTextField(
                        value = editArtist,
                        onValueChange = { editArtist = it },
                        label = { Text("歌手") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = editSkin.accent,
                            unfocusedBorderColor = editSkin.border2,
                            focusedTextColor = editSkin.text,
                            unfocusedTextColor = editSkin.text,
                            cursorColor = editSkin.accent
                        )
                    )
                    OutlinedTextField(
                        value = editAlbum,
                        onValueChange = { editAlbum = it },
                        label = { Text("专辑") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = editSkin.accent,
                            unfocusedBorderColor = editSkin.border2,
                            focusedTextColor = editSkin.text,
                            unfocusedTextColor = editSkin.text,
                            cursorColor = editSkin.accent
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editTitle.isNotBlank(),
                    onClick = {
                        editTarget = null
                        vm.editSongInfo(
                            target.id,
                            editTitle.trim(),
                            editArtist.trim(),
                            editAlbum.trim()
                        )
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }) { Text("取消") }
            }
        )
    }

    infoTarget?.let { target ->
        com.sonance.player.ui.sheets.SongInfoSheet(
            song = target,
            isFavorite = vm.isSongFavorite(target),
            onToggleFavorite = { toggleFav(target.id) },
            onDismiss = { infoTarget = null }
        )
    }
}

/**
 * 多选态顶部的轻量工具条：退出 / 已选数量 / 全选 / 删除。
 *
 * 放在列表内容区内部，不改页面顶部栏，也就不会和底部迷你播放条抢位置。
 */
@Composable
private fun SelectionToolbar(
    count: Int,
    allSelected: Boolean,
    onExit: () -> Unit,
    onToggleAll: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDelete: () -> Unit,
    endPadding: androidx.compose.ui.unit.Dp = 6.dp
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .padding(start = 6.dp, end = endPadding),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconAction(
            icon = SonanceIcons.Close,
            contentDescription = "退出多选",
            onClick = onExit,
            iconSize = 18.dp,
            tint = skin.text
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "已选 $count 首",
            style = MaterialTheme.typography.titleSmall,
            color = skin.text
        )
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onToggleAll) {
            Text(
                text = if (allSelected) "取消全选" else "全选",
                style = MaterialTheme.typography.labelMedium,
                color = skin.accent
            )
        }
        IconAction(
            icon = SonanceIcons.Plus,
            contentDescription = "加到歌单",
            onClick = onAddToPlaylist,
            iconSize = 18.dp,
            tint = skin.accent,
            enabled = count > 0
        )
        IconAction(
            icon = SonanceIcons.Trash,
            contentDescription = "删除选中歌曲",
            onClick = onDelete,
            iconSize = 18.dp,
            tint = skin.danger,
            enabled = count > 0
        )
    }
}

/**
 * 表头右侧那个按钮：**播放模式开关**，不是"播放全部"。
 *
 * 点一下切到下一档（随机 → 列表循环 → 单曲循环 → 随机），图标跟着换。
 * 关键是它**不霸占播放状态**：
 * - 现在没在播 → 用这一页的歌从第一首开播（随机档就按洗牌袋排好）；
 * - 已经在播 → 只改模式，不打断、不重排到别处。
 *
 * 早先它是"随机播放全部"，点一下就把正在听的那首顶掉、队列整条重排，
 * 于是这个位置既不敢点、又和播放页那个模式按钮说着两套话。
 */
@Composable
private fun QuickActions(
    songs: List<Song>,
    vm: SonanceViewModel,
    modifier: Modifier = Modifier
) {
    // 设置里可整体隐藏这个随机播放图标；隐藏时所有调用点统一不渲染
    if (!vm.showPlayModeIcon) return
    val skin = LocalSkin.current
    IconAction(
        icon = SonanceIcons.Shuffle,
        contentDescription = "随机播放一首",
        onClick = { vm.playRandomSong(songs) },
        iconSize = 20.dp,
        tint = skin.accent,
        modifier = modifier
    )
}

/* ============================================================
 * 全部歌曲
 * ============================================================ */

@Composable
fun SongsScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    onOpenFolder: (String) -> Unit = {},
    onOpenAlbum: (Album) -> Unit = {},
    reportCurrentVisibility: Boolean = false
) {
    var mode by rememberSaveable { mutableStateOf(0) }
    val dense = LocalDenseLayout.current
    val skin = LocalSkin.current
    val compactLandscape = isCompactLandscapePhone(LocalConfiguration.current)
    val pagerState = rememberPagerState(initialPage = mode.coerceIn(0, 1), pageCount = { 2 })
    val pagerScope = rememberCoroutineScope()
    LaunchedEffect(compactLandscape, pagerState.currentPage) {
        if (compactLandscape && mode != 2 && mode != pagerState.currentPage) {
            mode = pagerState.currentPage
        }
    }
    LaunchedEffect(compactLandscape, mode) {
        if (compactLandscape && mode in 0..1 && pagerState.currentPage != mode) {
            pagerState.animateScrollToPage(mode)
        }
    }

    // sortKeys 就绪后排序键会变（码点序 → 拼音序），必须让它触发重排，
    // 否则列表停在旧顺序、字母条却按新键分组，两边对不上。
    val list = remember(vm.songs, vm.sortField, vm.sortAscending, vm.searchQuery, mode, vm.sortKeys) {
        if (mode == 1) vm.recentSongs() else vm.visibleSongs()
    }

    // 点某首歌时**进队列**的列表。
    //
    // 搜索时传完整曲库而不是搜索结果：搜索是"找入口"，不是"我要只听这几首"。
    // 用筛选后的列表当队列的话，搜一首歌点播放，队列里就只剩搜索结果（命中一首
    // 时就只剩那一首），播完就没了 —— 用户要的是"从这首开始，接着放整个曲库"。
    //
    // 「最近播放」模式（mode == 1）不换：那里的上下文本来就是"最近听过的一批"。
    // 规则本体在 MediaRepository.playQueue，有单测覆盖。
    val playQueue = remember(list, vm.searchQuery, mode) {
        MediaRepository.playQueue(
            display = list,
            library = vm.librarySongs(),
            // 最近播放模式不套这条规则：它的列表不受搜索词影响，
            // 而且"最近听过的一批"本身就是有意义的播放上下文
            searching = vm.searchQuery.isNotBlank() && mode != 1
        )
    }
    // 「最近播放」模式里的歌可能是**在线存档**（在线歌不进曲库），
    // 那种条目没有本地 id，"从曲库移除"对它没有意义 —— vm.hideSong 自己会挡掉。
    val removeSong = remember(vm) { { song: Song -> vm.hideSong(song) } }
    val folders = vm.folders

    Column(modifier.fillMaxSize()) {
        ListHeader(
            query = vm.searchQuery,
            onQueryChange = vm::changeQuery,
            sortField = vm.sortField,
            sortAscending = vm.sortAscending,
            onSort = vm::changeSort,
            modifier = Modifier.padding(
                start = 16.dp,
                end = 16.dp,
                top = if (compactLandscape) 2.dp else if (dense) 4.dp else 10.dp,
                bottom = if (compactLandscape) 2.dp else if (dense) 4.dp else 10.dp
            ),

            // 第二行左侧 = **上下文槽位**：
            // 平时是分类切换；搜索时换成"找到 N 首"。
            // 搜索的时候本来也不会去切分类，让位给结果统计不损失任何操作 ——
            // 而结果数量是**新信息**（曲库总数已经在顶栏了），该出现。
            leading = { m ->
                if (vm.searchQuery.isNotBlank()) {
                    Text(
                        text = "找到 ${list.size} 首 · ${formatDuration(list.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.textDim,
                        maxLines = 1,
                        modifier = m
                    )
                } else if (compactLandscape) {
                    val activePage = pagerState.currentPage
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        repeat(2) { idx ->
                            val selected = idx == activePage
                            val w by animateDpAsState(
                                targetValue = if (selected) 20.dp else 6.dp,
                                animationSpec = tween(180),
                                label = "compactSongsIndicatorW"
                            )
                            Box(
                                modifier = Modifier
                                    .height(5.dp)
                                    .width(w)
                                    .clip(CircleShape)
                                    .background(if (selected) skin.accent else skin.text.copy(alpha = 0.28f))
                                    .clickable {
                                        pagerScope.launch { pagerState.animateScrollToPage(idx) }
                                    }
                            )
                        }
                    }
                } else {
                    ChipsRow(
                        // 文件夹模式下把「文件夹」露出来当选中项 ——
                        // 它平时收在 ⁝ 菜单里，但当前就在这个模式时必须能看见、能点回去
                        chips = if (mode == 2) {
                            listOf(
                                "全部歌曲" to false,
                                "最近播放" to false,
                                "文件夹" to true
                            )
                        } else {
                            listOf("全部歌曲" to (mode == 0), "最近播放" to (mode == 1))
                        },
                        onSelect = { mode = it },
                        modifier = m
                    )
                }
            },

            // ⁝ 菜单里只剩被移出主行的视图切换 ——
            // 「扫描」是低频设置类操作，已归到「设置 → 媒体库」，不跟显示偏好混在一起；
            // 文件夹模式下视图切换不适用（文件夹恒为网格），此时菜单为空，整个 ⁝ 不再渲染
            overflow = if (mode != 2 && !compactLandscape) {
                {
                    MenuRow(
                        icon = SonanceIcons.ListView,
                        label = "列表视图",
                        selected = vm.viewMode == ViewMode.LIST
                    ) { vm.changeViewMode(ViewMode.LIST) }
                    MenuRow(
                        icon = SonanceIcons.GridView,
                        label = "网格视图",
                        selected = vm.viewMode == ViewMode.GRID
                    ) { vm.changeViewMode(ViewMode.GRID) }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                    MenuRow(
                        icon = SonanceIcons.Folder,
                        label = "文件夹",
                        selected = false
                    ) { mode = 2 }
                }
            } else null,

            actions = if (mode != 2 && list.isNotEmpty()) {
                { m -> QuickActions(songs = list, vm = vm, modifier = m) }
            } else null
        )

        @Composable
        fun SongsPageContent(pageMode: Int, pageList: List<Song>, pageQueue: List<Song>) {
            when {
                vm.scanState == ScanState.SCANNING && vm.songs.isEmpty() -> LoadingState(
                    title = "正在扫描本地音乐…",
                    subtitle = "首次扫描可能需要几秒钟"
                )

                pageList.isEmpty() -> EmptyState(
                    icon = SonanceIcons.Music,
                    title = if (vm.searchQuery.isNotBlank()) "没有找到匹配的歌曲"
                        else if (pageMode == 1) "最近还没有播放记录" else "本地曲库还是空的",
                    subtitle = if (vm.searchQuery.isNotBlank()) "换个关键词试试"
                        else if (pageMode == 1) "播放几首歌后这里会自动记录"
                        else "把音乐文件放进设备存储，点下面的「重新扫描」即可导入",
                    actionLabel = if (vm.searchQuery.isBlank() && pageMode == 0) "重新扫描" else null,
                    onAction = if (vm.searchQuery.isBlank() && pageMode == 0) ({ vm.scan() }) else null
                )

                pageMode == 0 && vm.viewMode == ViewMode.GRID -> {
                    val gridAlbums = remember(vm.albums, vm.sortField, vm.sortAscending) {
                        MediaRepository.sortAlbums(vm.albums, vm.sortField, vm.sortAscending, vm.songStats())
                    }
                    AlbumGrid(
                        albums = gridAlbums,
                        vm = vm,
                        playerState = playerState,
                        onOpenAlbum = onOpenAlbum
                    )
                }

                else -> {
                    val listState = rememberLazyListState()
                    val scope = rememberCoroutineScope()
                    val useLetters = letterRailEnabled(vm, isAllSongs = pageMode == 0)
                    val sections = rememberLetterSections(pageList, vm)
                    Box(Modifier.fillMaxSize()) {
                        SongList(
                            songs = pageList,
                            vm = vm,
                            playerState = playerState,
                            scrollToCurrentSignal = vm.scrollToCurrentSignal,
                            queueSongs = pageQueue,
                            contentPadding = if (useLetters) PaddingValues(
                                start = 16.dp,
                                end = 30.dp,
                                top = if (dense) 2.dp else 4.dp,
                                bottom = if (dense) 2.dp else 4.dp
                            ) else null,
                            onRemoveFromLibrary = removeSong,
                            listState = listState,
                            reportCurrentVisibility = reportCurrentVisibility
                        )
                        val railBottomReserve = com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                        if (useLetters) {
                            LetterIndexBar(
                                sections = sections,
                                firstIndex = { listState.firstVisibleItemIndex },
                                hapticEnabled = vm.scrollHaptic,
                                onSeek = { index -> scope.launch { listState.scrollToItem(index) } },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 2.dp, bottom = railBottomReserve)
                            )
                        } else {
                            FastScrollBar(
                                itemCount = { pageList.size },
                                visibleCount = { listState.layoutInfo.visibleItemsInfo.size },
                                firstIndex = { listState.firstVisibleItemIndex },
                                hapticEnabled = vm.scrollHaptic,
                                onSeek = { index -> scope.launch { listState.scrollToItem(index) } },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = 2.dp, bottom = railBottomReserve)
                            )
                        }
                    }
                }
            }
        }

        when {
            mode == 2 -> {
                if (folders.isEmpty()) {
                    EmptyState(
                        icon = SonanceIcons.Folder,
                        title = "还没有文件夹",
                        subtitle = "把音乐文件放进设备存储后重新扫描"
                    )
                } else {
                    val gridState = rememberLazyGridState()
                    com.sonance.player.ui.components.TrackArtworkScrollPause(gridState) { gridState.isScrollInProgress }
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(280.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 8.dp + com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(folders, key = { it.path }) { folder ->
                            FolderRow(folder = folder, onClick = { onOpenFolder(folder.path) })
                        }
                    }
                }
            }

            compactLandscape -> {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) { page ->
                    val pageList = remember(vm.songs, vm.sortField, vm.sortAscending, vm.searchQuery, page, vm.sortKeys) {
                        if (page == 1) vm.recentSongs() else vm.visibleSongs()
                    }
                    val pageQueue = remember(pageList, vm.searchQuery, page) {
                        MediaRepository.playQueue(
                            display = pageList,
                            library = vm.librarySongs(),
                            searching = vm.searchQuery.isNotBlank() && page != 1
                        )
                    }
                    SongsPageContent(pageMode = page, pageList = pageList, pageQueue = pageQueue)
                }
            }

            else -> SongsPageContent(pageMode = mode, pageList = list, pageQueue = playQueue)
        }
    }
}

/* ============================================================
 * 专辑
 * ============================================================ */

@Composable
fun AlbumGrid(
    albums: List<Album>,
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    /** 同 [SongList] 的 `listState`：外面传进来才能从外部滚到顶部 */
    gridState: LazyGridState = rememberLazyGridState(),
    onOpenAlbum: (Album) -> Unit
) {
    com.sonance.player.ui.components.TrackArtworkScrollPause(gridState) { gridState.isScrollInProgress }
    val playAllOf = remember(vm) { { songs: List<Song> -> vm.playAll(songs) } }
    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(158.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 6.dp,
            bottom = 18.dp + com.sonance.player.ui.components.LocalBottomOverlayReserve.current
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(albums, key = { "${it.albumId}::${it.name}" }, contentType = { "album_card" }) { album ->
            AlbumCard(
                album = album,
                onClick = { onOpenAlbum(album) },
                onPlay = { playAllOf(album.songs) },
                isCurrent = playerState.albumId == album.albumId && playerState.hasItem
            )
        }
    }
}

/** 与顶栏 AppTopBar 底部无缝衔接的深墨天幕下段 + 两端渐隐柔银分割线。 */
private fun Modifier.listLowerHeaderCurtain(
    dimPct: Int,
    skin: com.sonance.player.ui.theme.Skin
): Modifier {
    if (skin.inkTheme || dimPct <= 0) return this
    val headerDim = (dimPct / 100f).coerceIn(0f, 0.95f)
    val curtainBase = if (skin.isLight) skin.surface2 else Color(0xFF0A0705)
    return this.drawBehind {
        drawRect(
            brush = Brush.verticalGradient(
                0.00f to curtainBase.copy(alpha = headerDim * 0.92f),
                0.56f to curtainBase.copy(alpha = headerDim * 0.78f),
                1.00f to curtainBase.copy(alpha = headerDim * 0.56f)
            )
        )
        val lineBase = if (skin.isLight) Color(0xFF141E1A) else Color.White
        val linePeak = if (skin.isLight) 0.20f else 0.36f
        val inset = 18.dp.toPx()
        val lineH = 1.dp.toPx()
        drawRect(
            brush = Brush.horizontalGradient(
                0.00f to Color.Transparent,
                0.26f to lineBase.copy(alpha = linePeak * 0.78f),
                0.50f to lineBase.copy(alpha = linePeak),
                0.74f to lineBase.copy(alpha = linePeak * 0.78f),
                1.00f to Color.Transparent,
                startX = inset,
                endX = (size.width - inset).coerceAtLeast(inset + 1f)
            ),
            topLeft = Offset(inset, size.height - lineH),
            size = Size((size.width - inset * 2f).coerceAtLeast(0f), lineH)
        )
    }
}

@Composable
fun AlbumsScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    /** 放进曲库 Pager 时由共享表头接管搜索/排序，这里不再画自己的表头 */
    showHeader: Boolean = true,
    /** 外面传进来才能从外部滚到顶部 / 池化避免循环翻页共享状态 */
    gridState: LazyGridState = rememberLazyGridState(),
    onOpenAlbum: (Album) -> Unit
) {
    val dense = LocalDenseLayout.current
    val albums = remember(vm.albums, vm.searchQuery, vm.sortField, vm.sortAscending) {
        val all = vm.albums
        val filtered = if (vm.searchQuery.isBlank()) all
        else all.filter {
            it.name.contains(vm.searchQuery, ignoreCase = true) ||
                it.artist.contains(vm.searchQuery, ignoreCase = true)
        }
        MediaRepository.sortAlbums(filtered, vm.sortField, vm.sortAscending, vm.songStats())
    }

    val skin = LocalSkin.current
    Column(modifier.fillMaxSize()) {
        if (showHeader) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .listLowerHeaderCurtain(vm.listHeaderDimPct, skin)
            ) {
                ListHeader(
                    query = vm.searchQuery,
                    onQueryChange = vm::changeQuery,
                    sortField = vm.sortField,
                    sortAscending = vm.sortAscending,
                    onSort = vm::changeSort,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
                    actions = if (vm.songs.isNotEmpty()) {
                        { m ->
                            GlassActionChip(
                                label = "随机播放全部",
                                icon = SonanceIcons.Shuffle,
                                accent = true,
                                onClick = { vm.playAll(vm.songs, shuffled = true) },
                                modifier = m
                            )
                        }
                    } else null
                )
            }
            Spacer(Modifier.height(if (dense) 4.dp else 10.dp))
        }
        if (vm.scanState == ScanState.SCANNING && vm.songs.isEmpty()) {
            LoadingState(title = "正在扫描本地音乐…", subtitle = "首次扫描可能需要几秒钟")
        } else if (albums.isEmpty()) {
            EmptyState(
                icon = SonanceIcons.Album,
                title = "还没有专辑",
                subtitle = "扫描本地音乐后，专辑会自动归类"
            )
        } else {
            AlbumGrid(albums, vm, playerState, gridState = gridState, onOpenAlbum = onOpenAlbum)
        }
    }
}

/* ============================================================
 * 艺术家
 * ============================================================ */

@Composable
fun ArtistsScreen(
    vm: SonanceViewModel,
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    gridState: LazyGridState = rememberLazyGridState(),
    onOpenArtist: (String) -> Unit
) {
    val dense = LocalDenseLayout.current
    val artists = remember(vm.artists, vm.searchQuery, vm.sortField, vm.sortAscending) {
        val all = vm.artists
        val filtered = if (vm.searchQuery.isBlank()) all
        else all.filter { it.name.contains(vm.searchQuery, ignoreCase = true) }
        MediaRepository.sortArtists(filtered, vm.sortField, vm.sortAscending, vm.songStats())
    }

    val skin = LocalSkin.current
    Column(modifier.fillMaxSize()) {
        if (showHeader) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .listLowerHeaderCurtain(vm.listHeaderDimPct, skin)
            ) {
                ListHeader(
                    query = vm.searchQuery,
                    onQueryChange = vm::changeQuery,
                    sortField = vm.sortField,
                    sortAscending = vm.sortAscending,
                    onSort = vm::changeSort,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
                )
            }
            Spacer(Modifier.height(if (dense) 4.dp else 10.dp))
        }
        if (vm.scanState == ScanState.SCANNING && vm.songs.isEmpty()) {
            LoadingState(title = "正在扫描本地音乐…", subtitle = "首次扫描可能需要几秒钟")
        } else if (artists.isEmpty()) {
            EmptyState(
                icon = SonanceIcons.Users,
                title = "还没有艺术家",
                subtitle = "扫描本地音乐后，艺术家会自动归类"
            )
        } else {
            val scope = rememberCoroutineScope()
            val playArtistSongs = remember(vm) { { songs: List<Song> -> vm.playAll(songs) } }
            val railBottomReserve = com.sonance.player.ui.components.LocalBottomOverlayReserve.current
            com.sonance.player.ui.components.TrackArtworkScrollPause(gridState) { gridState.isScrollInProgress }
            Box(Modifier.fillMaxSize()) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(158.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 18.dp,
                        top = 4.dp,
                        bottom = 18.dp + railBottomReserve
                    ),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(artists, key = { it.name }, contentType = { "artist_poster" }) { artist ->
                        ArtistPosterCard(
                            artist = artist,
                            onClick = { onOpenArtist(artist.name) },
                            onPlayAll = { playArtistSongs(artist.songs) }
                        )
                    }
                }
                FastScrollBar(
                    itemCount = { artists.size },
                    visibleCount = { gridState.layoutInfo.visibleItemsInfo.size },
                    firstIndex = { gridState.firstVisibleItemIndex },
                    hapticEnabled = vm.scrollHaptic,
                    onSeek = { index -> scope.launch { gridState.scrollToItem(index) } },
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 2.dp, bottom = railBottomReserve)
                )
            }
        }
    }
}

/** 方案 C · 暗幕肖像海报大卡：铺满歌手封面 + 底部暗幕渐变承托 + 右下角悬浮一键播放 */
@Composable
private fun ArtistPosterCard(
    artist: Artist,
    onClick: () -> Unit,
    onPlayAll: () -> Unit
) {
    val skin = LocalSkin.current
    val lead = artist.songs.firstOrNull()
    val coverKey = remember(lead?.title, lead?.artist) {
        lead?.let { OnlineCover.keyOf(it.title, it.artist) }
    }
    val shape = RoundedCornerShape(20.dp)
    val cardBorder = if (skin.isLight) Color(0xFF141E1A).copy(alpha = 0.085f) else Color.White.copy(alpha = 0.12f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(154.dp)
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.22f),
                spotColor = Color.Black.copy(alpha = 0.30f)
            )
            .clip(shape)
            .background(skin.surface2)
            .border(0.75.dp, cardBorder, shape)
            .clickable(onClick = onClick)
    ) {
        CoverArt(
            albumId = lead?.albumId ?: -1L,
            seed = artist.name,
            sourceUri = lead?.uri,
            songId = lead?.id ?: -1L,
            coverKey = coverKey,
            sizePx = 320,
            cornerRadius = 0.dp,
            showPlaceholderMark = true,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.00f to Color.Transparent,
                        0.26f to Color.Black.copy(alpha = 0.06f),
                        0.70f to Color(0xFF080C0B).copy(alpha = 0.78f),
                        1.00f to Color(0xFF080C0B).copy(alpha = 0.95f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 10.dp)
        ) {
            Text(
                text = artist.name,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "${artist.songs.size} 首 · ${artist.albumCount} 专辑",
                    fontSize = 10.5.sp,
                    color = Color.White.copy(alpha = 0.74f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (artist.songs.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .border(0.75.dp, Color.White.copy(alpha = 0.30f), CircleShape)
                            .clickable(onClick = onPlayAll),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SonanceIcons.Play,
                            contentDescription = "播放歌手全部歌曲",
                            tint = Color.White,
                            modifier = Modifier.size(11.5.dp)
                        )
                    }
                }
            }
        }
    }
}

/* ============================================================
 * 文件夹
 * ============================================================ */

@Composable
fun FoldersScreen(
    vm: SonanceViewModel,
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    gridState: LazyGridState = rememberLazyGridState(),
    onOpenFolder: (String) -> Unit
) {
    val dense = LocalDenseLayout.current
    val folders = vm.folders

    // ===== 排除文件夹：多选 / 长按单排 / 置灰展示 / 点击恢复 =====
    var selectMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var singleExclude by remember { mutableStateOf<MusicFolder?>(null) }
    var batchConfirm by remember { mutableStateOf(false) }
    var restorePath by remember { mutableStateOf<String?>(null) }

    // 退出多选时清空勾选；多选态返回键只退出多选，不离开文件夹页。
    LaunchedEffect(selectMode) { if (!selectMode) selected = emptySet() }
    BackHandler(enabled = selectMode) { selectMode = false }

    val entries = remember(folders, vm.excludedDirs, vm.searchQuery, vm.sortField, vm.sortAscending) {
        val filteredFolders = if (vm.searchQuery.isBlank()) folders else folders.filter {
            it.name.contains(vm.searchQuery, ignoreCase = true) ||
                it.path.contains(vm.searchQuery, ignoreCase = true)
        }
        val sortedFolders = MediaRepository.sortFolders(
            filteredFolders,
            vm.sortField,
            vm.sortAscending,
            vm.songStats()
        )
        val visible = sortedFolders.map { FolderEntry(it, excluded = false) }
        val known = folders.mapTo(HashSet()) { it.path }
        val hidden = vm.excludedDirs
            .filter { it !in known }
            .filter { path ->
                vm.searchQuery.isBlank() || path.contains(vm.searchQuery, ignoreCase = true)
            }
            .map { path ->
                FolderEntry(
                    folder = MusicFolder(
                        path = path,
                        name = path.substringAfterLast('/').ifBlank { path },
                        songs = emptyList()
                    ),
                    excluded = true
                )
            }
            .sortedBy { it.folder.name.lowercase() }
        visible + hidden
    }

    // 文件夹专属动作（排除 / 重新扫描 / 多选态的取消 + 批量排除）。
    // 独立页时挂在 ListHeader 的 actions 槽；并入 Pager 后共享表头接管了搜索/排序，
    // 这一组就落到内容顶部单独一行，功能不丢。
    val folderActions: @Composable (Modifier) -> Unit = { m ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (selectMode) {
                GlassActionChip(
                    label = "取消",
                    onClick = { selectMode = false }
                )
                GlassActionChip(
                    label = "排除 (${selected.size})",
                    icon = SonanceIcons.FolderMinus,
                    accent = true,
                    onClick = { batchConfirm = true },
                    enabled = selected.isNotEmpty()
                )
            } else {
                GlassActionChip(
                    label = "排除",
                    icon = SonanceIcons.FolderMinus,
                    onClick = { selectMode = true }
                )
                GlassActionChip(
                    label = if (vm.scanState == ScanState.SCANNING) "扫描中…" else "重新扫描",
                    icon = SonanceIcons.Refresh,
                    accent = true,
                    onClick = { vm.scan() }
                )
            }
        }
    }

    val folderSkin = LocalSkin.current
    Column(modifier.fillMaxSize()) {
        if (showHeader) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .listLowerHeaderCurtain(vm.listHeaderDimPct, folderSkin)
            ) {
                ListHeader(
                    query = vm.searchQuery,
                    onQueryChange = vm::changeQuery,
                    sortField = vm.sortField,
                    sortAscending = vm.sortAscending,
                    onSort = vm::changeSort,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
                    actions = folderActions
                )
            }
            Spacer(Modifier.height(if (dense) 4.dp else 10.dp))
        } else {
            folderActions(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = if (dense) 2.dp else 6.dp)
            )
        }
        if (vm.scanState == ScanState.SCANNING && vm.songs.isEmpty()) {
            LoadingState(title = "正在扫描本地音乐…", subtitle = "首次扫描可能需要几秒钟")
        } else if (entries.isEmpty()) {
            EmptyState(
                icon = SonanceIcons.Folder,
                title = "还没有文件夹",
                subtitle = "把音乐文件放进设备存储后重新扫描"
            )
        } else {
            val skin = LocalSkin.current
            // 方案 C · 智能双层目录：曲目 >= 50 首的主力目录展示为顶部 2 列翡翠 Bento 卡，
            // 其余零散小目录与已排除目录收进下方统一柔光玻璃容器（若无 >=50 首目录则全部走柔光列表）。
            val (majorEntries, minorEntries) = remember(entries) {
                val activeList = entries.filter { !it.excluded }
                val high = activeList.filter { it.folder.songs.size >= 50 }
                if (high.isNotEmpty() && activeList.size > high.size) {
                    val majorSet = high.mapTo(HashSet()) { it.folder.path }
                    high to entries.filter { it.folder.path !in majorSet }
                } else if (high.isNotEmpty()) {
                    high to entries.filter { it.excluded }
                } else {
                    emptyList<FolderEntry>() to entries
                }
            }
            val tileSurface = when {
                skin.isLight -> Color.White.copy(alpha = 0.82f)
                skin.immersive -> Color.White.copy(alpha = 0.052f)
                else -> skin.surface2
            }
            val idleBorder = if (skin.isLight) Color(0xFF141E1A).copy(alpha = 0.08f) else Color.White.copy(alpha = 0.088f)
            val hairline = if (skin.isLight) Color(0xFF141E1A).copy(alpha = 0.068f) else Color.White.copy(alpha = 0.068f)

            val onFolderTap: (FolderEntry) -> Unit = { entry ->
                when {
                    entry.excluded -> restorePath = entry.folder.path
                    selectMode -> {
                        val path = entry.folder.path
                        selected = if (path in selected) selected - path else selected + path
                    }
                    else -> onOpenFolder(entry.folder.path)
                }
            }

            com.sonance.player.ui.components.TrackArtworkScrollPause(gridState) { gridState.isScrollInProgress }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(158.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 18.dp + com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                ),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (majorEntries.isNotEmpty()) {
                    item(key = "major_header", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 2.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "主力曲库目录",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = skin.textMuted
                            )
                            Text(
                                text = "${majorEntries.size} 个",
                                fontSize = 11.sp,
                                color = skin.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    items(majorEntries, key = { "major::${it.folder.path}" }, contentType = { "folder_major" }) { entry ->
                        FolderMajorBentoCard(
                            entry = entry,
                            selectMode = selectMode,
                            selected = entry.folder.path in selected,
                            tileSurface = tileSurface,
                            onClick = { onFolderTap(entry) },
                            onLongClick = if (!entry.excluded && !selectMode) {
                                { singleExclude = entry.folder }
                            } else null
                        )
                    }
                }

                if (minorEntries.isNotEmpty()) {
                    item(key = "minor_header", span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 2.dp,
                                    end = 2.dp,
                                    top = if (majorEntries.isNotEmpty()) 6.dp else 2.dp,
                                    bottom = 1.dp
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (majorEntries.isNotEmpty()) "其他零散目录" else "本地音乐目录",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = skin.textMuted
                            )
                            Text(
                                text = "${minorEntries.size} 个",
                                fontSize = 11.sp,
                                color = skin.textMuted
                            )
                        }
                    }
                    item(key = "minor_group", span = { GridItemSpan(maxLineSpan) }) {
                        val groupShape = RoundedCornerShape(20.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(groupShape)
                                .background(tileSurface)
                                .border(0.75.dp, idleBorder, groupShape)
                        ) {
                            minorEntries.forEachIndexed { idx, entry ->
                                if (idx > 0) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(start = 46.dp, end = 14.dp)
                                            .height(0.65.dp)
                                            .background(hairline)
                                    )
                                }
                                FolderMinorGroupRow(
                                    entry = entry,
                                    selectMode = selectMode,
                                    selected = entry.folder.path in selected,
                                    onClick = { onFolderTap(entry) },
                                    onLongClick = if (!entry.excluded && !selectMode) {
                                        { singleExclude = entry.folder }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- 单文件夹排除确认 ----
    singleExclude?.let { folder ->
        AlertDialog(
            onDismissRequest = { singleExclude = null },
            title = { Text("排除此文件夹？") },
            text = {
                Text(
                    if (folder.songs.isEmpty()) {
                        "「${folder.name}」将不再显示在文件夹列表和曲库中，文件不会被删除。"
                    } else {
                        "「${folder.name}」中的 ${folder.songs.size} 首歌曲将从列表中移除，文件不会被删除。"
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.excludeFolder(folder.path)
                    singleExclude = null
                }) { Text("排除") }
            },
            dismissButton = {
                TextButton(onClick = { singleExclude = null }) { Text("取消") }
            }
        )
    }

    // ---- 批量排除确认 ----
    if (batchConfirm) {
        AlertDialog(
            onDismissRequest = { batchConfirm = false },
            title = { Text("排除选中的文件夹？") },
            text = {
                Text("已选 ${selected.size} 个文件夹，其中的歌曲将从列表中移除，文件不会被删除。")
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.excludeFolders(selected)
                    batchConfirm = false
                    selectMode = false
                }) { Text("排除") }
            },
            dismissButton = {
                TextButton(onClick = { batchConfirm = false }) { Text("取消") }
            }
        )
    }

    // ---- 恢复已排除文件夹 ----
    restorePath?.let { path ->
        val name = path.substringAfterLast('/').ifBlank { path }
        AlertDialog(
            onDismissRequest = { restorePath = null },
            title = { Text("恢复此文件夹？") },
            text = { Text("「$name」将解除排除，并重新扫描把歌曲加回曲库。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.restoreExcludedFolder(path)
                    restorePath = null
                }) { Text("恢复") }
            },
            dismissButton = {
                TextButton(onClick = { restorePath = null }) { Text("取消") }
            }
        )
    }
}

private data class FolderEntry(val folder: MusicFolder, val excluded: Boolean)

/** 方案 C · 主力曲库目录 2 列氛围 Bento 卡 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FolderMajorBentoCard(
    entry: FolderEntry,
    selectMode: Boolean,
    selected: Boolean,
    tileSurface: Color,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val skin = LocalSkin.current
    val folder = entry.folder
    val shape = RoundedCornerShape(19.dp)
    val borderCol = if (selected) skin.accent else skin.accent.copy(alpha = if (skin.isLight) 0.24f else 0.26f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    0f to skin.accent.copy(alpha = if (selected) 0.24f else if (skin.isLight) 0.13f else 0.16f),
                    0.82f to tileSurface
                )
            )
            .border(if (selected) 1.1.dp else 0.75.dp, borderCol, shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selectMode) {
                FolderCheckCircle(selected = selected)
            } else {
                DuotoneFolderGlyph(major = true, muted = false)
            }
            Text(
                text = "${folder.songs.size} 首",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = skin.accent,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(skin.accent.copy(alpha = if (skin.isLight) 0.13f else 0.15f))
                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
            )
        }
        Column {
            Text(
                text = folder.name,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = folder.path,
                fontSize = 10.5.sp,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** 方案 C · 其他零散目录 / 已排除目录的统一柔光收纳行 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FolderMinorGroupRow(
    entry: FolderEntry,
    selectMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?
) {
    val skin = LocalSkin.current
    val folder = entry.folder
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (entry.excluded) Modifier.graphicsLayer { alpha = 0.52f } else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        if (selectMode && !entry.excluded) {
            FolderCheckCircle(selected = selected)
        } else {
            DuotoneFolderGlyph(major = false, muted = entry.excluded)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = folder.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = folder.path,
                fontSize = 10.5.sp,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (entry.excluded) {
            Text(
                text = "已排除 · 恢复",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = skin.textDim,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(skin.softPillBg())
                    .padding(horizontal = 8.dp, vertical = 2.5.dp)
            )
        } else {
            Text(
                text = "${folder.songs.size} 首",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.textDim,
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun FolderCheckCircle(selected: Boolean) {
    val skin = LocalSkin.current
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(if (selected) skin.accent else Color.Transparent)
            .border(1.5.dp, if (selected) skin.accent else skin.textMuted, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = SonanceIcons.Check,
                contentDescription = null,
                tint = skin.onAccent,
                modifier = Modifier.size(12.dp)
            )
        }
    }
}

@Composable
private fun DuotoneFolderGlyph(major: Boolean, muted: Boolean) {
    val skin = LocalSkin.current
    val base = when {
        muted -> skin.textMuted
        major -> skin.accent
        else -> if (skin.isLight) Color(0xFF7B5CE0) else Color(0xFFA78BFA)
    }
    Canvas(Modifier.size(22.dp)) {
        val u = size.minDimension / 24f
        val backPath = Path().apply {
            moveTo(3f * u, 7.6f * u)
            cubicTo(3f * u, 6f * u, 4.1f * u, 5f * u, 5.6f * u, 5f * u)
            lineTo(9.8f * u, 5f * u)
            lineTo(11.8f * u, 7.2f * u)
            lineTo(18.5f * u, 7.2f * u)
            cubicTo(20f * u, 7.2f * u, 21f * u, 8.2f * u, 21f * u, 9.7f * u)
            lineTo(21f * u, 17.5f * u)
            cubicTo(21f * u, 19f * u, 20f * u, 20f * u, 18.5f * u, 20f * u)
            lineTo(5.5f * u, 20f * u)
            cubicTo(4f * u, 20f * u, 3f * u, 19f * u, 3f * u, 17.5f * u)
            close()
        }
        drawPath(backPath, color = base.copy(alpha = 0.30f))
        drawRoundRect(
            color = base,
            topLeft = Offset(3f * u, 9.8f * u),
            size = Size(18f * u, 10.2f * u),
            cornerRadius = CornerRadius(2.6f * u, 2.6f * u)
        )
    }
}

/* ============================================================
 * 最近播放 / 我的收藏
 * ============================================================ */

@Composable
fun RecentScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    reportCurrentVisibility: Boolean = false
) {
    val dense = LocalDenseLayout.current
    // 依赖 recentEntries 而不是 recentIds —— 最近播放现在也含在线歌
    val list = remember(vm.songs, vm.recentEntries) { vm.recentSongs() }
    Column(modifier.fillMaxSize()) {
        ListHeader(
            query = vm.searchQuery,
            onQueryChange = vm::changeQuery,
            sortField = vm.sortField,
            sortAscending = vm.sortAscending,
            onSort = vm::changeSort,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
            actions = if (list.isNotEmpty()) {
                { m ->
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickActions(songs = list, vm = vm)
                        RecentClearButton(onClick = { vm.clearRecent() })
                    }
                }
            } else null
        )
        Spacer(Modifier.height(if (dense) 4.dp else 8.dp))
        // 本周听歌足迹概览卡（设置里可关，默认开；本周没听过歌时卡片自己不显示）
        if (vm.statsOverviewCardEnabled) {
            WeekOverviewCard(
                vm = vm,
                onOpenStats = { vm.selectTab(LibraryTab.STATS) },
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(if (dense) 4.dp else 8.dp))
        }
        if (list.isEmpty()) {
            EmptyState(
                icon = SonanceIcons.Clock,
                title = "还没有播放记录",
                subtitle = "听过的歌会自动出现在这里"
            )
        } else {
            SongList(
                songs = list,
                vm = vm,
                playerState = playerState,
                reportCurrentVisibility = reportCurrentVisibility
            )
        }
    }
}

@Composable
fun FavoritesScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    reportCurrentVisibility: Boolean = false
) {
    val dense = LocalDenseLayout.current
    val list = remember(vm.songs, vm.favorites, vm.sortField, vm.sortAscending, vm.searchQuery) {
        vm.favoriteSongs()
    }
    Column(modifier.fillMaxSize()) {
        ListHeader(
            query = vm.searchQuery,
            onQueryChange = vm::changeQuery,
            sortField = vm.sortField,
            sortAscending = vm.sortAscending,
            onSort = vm::changeSort,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
            actions = if (list.isNotEmpty()) {
                { m -> QuickActions(songs = list, vm = vm, modifier = m) }
            } else null
        )
        Spacer(Modifier.height(if (dense) 4.dp else 8.dp))
        if (list.isEmpty()) {
            EmptyState(
                icon = SonanceIcons.Heart,
                title = "还没有收藏",
                subtitle = "点歌单里的小心心，把喜欢的歌收进来"
            )
        } else {
            SongList(
                songs = list,
                vm = vm,
                playerState = playerState,
                reportCurrentVisibility = reportCurrentVisibility
            )
        }
    }
}

/* ============================================================
 * 详情页（专辑 / 艺术家 / 文件夹 共用）
 * ============================================================ */

@Composable
fun SongCollectionScreen(
    title: String,
    subtitle: String,
    songs: List<Song>,
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    coverAlbumId: Long = songs.firstOrNull()?.albumId ?: -1L,
    coverUri: android.net.Uri? = songs.firstOrNull()?.uri,
    showCover: Boolean = true,
    /**
     * 无封面头部（[showCover] = false，文件夹详情走这里）的 ⁝ 溢出菜单内容。
     * 传 null 就不显示这个按钮。
     */
    headerOverflow: (@Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit)? = null,
    /** 无封面头部右侧「播放全部」按钮（文件夹详情用）。null 不显示。 */
    onPlayAll: (() -> Unit)? = null,
    /** 无封面头部右侧「定位当前歌曲」按钮（文件夹详情用）。null 不显示。 */
    onLocate: (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    val dense = LocalDenseLayout.current
    val motion = LocalMotionConfig.current
    val totalSize = remember(songs) { formatSize(songs.sumOf { it.sizeBytes }) }
    Column(modifier.fillMaxSize()) {
        if (showCover) {
            val coverSize = if (dense) 132.dp else 168.dp
            val coverRadius = if (dense) 16.dp else 20.dp
            val coverShape = RoundedCornerShape(coverRadius)
            val secondaryBg = if (skin.immersive) Color.White.copy(alpha = 0.12f) else skin.surface2
            val secondaryBorder = if (skin.immersive) Color.White.copy(alpha = 0.18f) else skin.border

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = 24.dp,
                        vertical = if (dense) 10.dp else 16.dp
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CoverArt(
                    albumId = coverAlbumId,
                    seed = title,
                    modifier = Modifier
                        .size(coverSize)
                        .shadow(
                            elevation = 16.dp,
                            shape = coverShape,
                            ambientColor = Color.Black.copy(alpha = 0.25f),
                            spotColor = Color.Black.copy(alpha = 0.35f)
                        )
                        .clip(coverShape)
                        .border(0.6.dp, Color.White.copy(alpha = 0.14f), coverShape),
                    cornerRadius = coverRadius,
                    sizePx = 600,
                    sourceUri = coverUri,
                    songId = songs.firstOrNull()?.id ?: -1L,
                    coverKey = songs.firstOrNull()
                        ?.let { OnlineCover.keyOf(it.title, it.artist) }
                )

                Spacer(Modifier.height(if (dense) 12.dp else 16.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = skin.text,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = "$subtitle · $totalSize",
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textDim,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(if (dense) 14.dp else 18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .pressSpring(enabled = motion.touchSpringFeedback, pressedScale = 0.96f)
                            .clip(CircleShape)
                            .background(skin.accent)
                            .clickable { vm.playAll(songs) },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = SonanceIcons.Play,
                                contentDescription = null,
                                tint = skin.onAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "播放全部",
                                style = MaterialTheme.typography.labelLarge,
                                color = skin.onAccent,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .pressSpring(enabled = motion.touchSpringFeedback, pressedScale = 0.96f)
                            .clip(CircleShape)
                            .background(secondaryBg)
                            .border(0.8.dp, secondaryBorder, CircleShape)
                            .clickable { vm.playAll(songs, shuffled = true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = SonanceIcons.Shuffle,
                                contentDescription = null,
                                tint = skin.text,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "随机播放",
                                style = MaterialTheme.typography.labelLarge,
                                color = skin.text,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
            ListHeader(
                query = vm.searchQuery,
                onQueryChange = vm::changeQuery,
                sortField = vm.sortField,
                sortAscending = vm.sortAscending,
                onSort = vm::changeSort,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
                actions = { m ->
                    Row(
                        modifier = m,
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (onPlayAll != null) {
                            IconAction(
                                icon = SonanceIcons.Play,
                                contentDescription = "播放全部",
                                onClick = onPlayAll,
                                iconSize = 20.dp,
                                tint = skin.accent
                            )
                        }
                        if (onLocate != null) {
                            IconAction(
                                icon = SonanceIcons.Locate,
                                contentDescription = "定位当前歌曲",
                                onClick = onLocate,
                                iconSize = 20.dp,
                                tint = skin.textMuted
                            )
                        }
                        QuickActions(songs = songs, vm = vm)
                    }
                },
                overflow = headerOverflow
            )
        }

        if (!showCover) {
            Row(
                Modifier
                    .fillMaxWidth()
                    // 沉浸模式：用玻璃卡色（跟随背景明暗换深玻璃/白霜），
                    // 列表从它底下滚过时「曲目」这一行仍看得清
                    .background(if (skin.immersive) skin.surface else skin.bg)
                    .padding(horizontal = 16.dp, vertical = if (dense) 2.dp else 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("曲目", style = MaterialTheme.typography.labelMedium, color = skin.textMuted)
                Text(
                    "${songs.size} 首 · $totalSize",
                    style = MaterialTheme.typography.labelMedium,
                    color = skin.textMuted
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            // 专辑 / 艺术家 / 收藏 / 最近播放共用的这套列表也要有滚动条 ——
            // 平板布局没有 pager 那一层，以前这些页一律没有右侧拖动条
            val listState = rememberLazyListState()
            val scope = rememberCoroutineScope()
            SongList(
                songs = songs,
                vm = vm,
                playerState = playerState,
                scrollToCurrentSignal = vm.scrollToCurrentSignal,
                modifier = Modifier.fillMaxSize(),
                listState = listState
            )
            FastScrollBar(
                itemCount = { songs.size },
                visibleCount = { listState.layoutInfo.visibleItemsInfo.size },
                firstIndex = { listState.firstVisibleItemIndex },
                hapticEnabled = vm.scrollHaptic,
                onSeek = { index -> scope.launch { listState.scrollToItem(index) } },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 2.dp)
            )
        }
    }
}

/* ============================================================
 * 曲库分页（全部 / 最近 / 收藏 / 艺术家 / 歌单等 1~5 页）—— 紧凑屏专用
 *
 * 架构设计：
 *  - 使用**真实页数 `tabs.size`**（1~5 页），取代早期的 4000 页伪无限循环；
 *  - 首帧先保持 `beyondViewportPageCount = 0`，把全部 6 路封面解码带宽留给首屏秒出；
 *    约 350ms 首屏稳住后平滑展开到 `tabs.size - 1` 全页签常驻保活；
 *  - 每个页签永久持有唯一一份 `LazyListState` / `LazyGridState`，彻底根除横滑过 0.5 中线时
 *    现场销毁旧页、同步现造新页、恢复滚动位置与偶发列表卡死的全部历史病根。
 * ============================================================ */

/** 有歌曲列表、能「定位到正在播放」的页签（歌单 / 专辑 / 艺术家 / 文件夹是网格，没有歌曲定位）。 */
val LibraryTab.isSongListTab: Boolean
    get() = this == LibraryTab.SONGS || this == LibraryTab.RECENT || this == LibraryTab.FAVORITES

/** 切换栏 chip 用的短标签（比 [LibraryTab.label] 短，窄屏才放得下）。 */
fun pagerShortLabel(tab: LibraryTab): String = when (tab) {
    LibraryTab.SONGS -> "全部"
    LibraryTab.RECENT -> "最近"
    LibraryTab.FAVORITES -> "收藏"
    LibraryTab.PLAYLISTS -> "歌单"
    LibraryTab.ALBUMS -> "专辑"
    LibraryTab.ARTISTS -> "艺术家"
    LibraryTab.FOLDERS -> "文件夹"
    else -> tab.label
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryPagerScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    modifier: Modifier = Modifier,
    onOpenFolder: (String) -> Unit = {},
    onOpenAlbum: (Album) -> Unit = {},
    onOpenArtist: (String) -> Unit = {},
    onOpenCoverWall: () -> Unit = {}
) {
    val skin = LocalSkin.current
    val dense = LocalDenseLayout.current

    // 切换栏页签由用户在视图弹层里自定义（1~5 个，SONGS 恒在首位）。
    val tabs = vm.pagerTabs
    val n = tabs.size.coerceAtLeast(1)

    val pagerState = rememberPagerState(
        initialPage = tabs.indexOf(vm.tab).coerceIn(0, (n - 1).coerceAtLeast(0))
    ) { tabs.size }

    /**
     * 停稳后的当前页签（基于 `settledPage`，仅在翻页完全落定后变更 1 次）：
     * 顶部胶囊滑块与文字高亮通过 `pagePositionProvider` / `selectedProvider` 在极小局部作用域实时跟手，
     * 避免横滑途中触发整页重组。
     */
    val settledIndex by remember {
        derivedStateOf { pagerState.settledPage.coerceIn(0, (vm.pagerTabs.size - 1).coerceAtLeast(0)) }
    }
    val settledTab = tabs.getOrElse(settledIndex) { LibraryTab.SONGS }

    // 跨"进出设置页 / 冷启动"的位置靠 Prefs 恢复；每页签永久独享一份 LazyListState / LazyGridState，
    // 不再有虚拟页销毁重建与多列表抢状态的风险。
    val savedScroll = remember { vm.readLibraryScroll() }
    val gridMode by rememberUpdatedState(vm.viewMode == ViewMode.GRID)
    /** 网格类页签：歌单 / 专辑 / 艺术家 / 文件夹，以及「全部歌曲」的网格视图。 */
    fun isGridTab(t: LibraryTab): Boolean =
        t == LibraryTab.PLAYLISTS || t == LibraryTab.ALBUMS ||
            t == LibraryTab.ARTISTS || t == LibraryTab.FOLDERS ||
            (t == LibraryTab.SONGS && gridMode)

    val listStates = remember(tabs) {
        List(tabs.size) { i ->
            val (idx, off) = savedScroll.getOrElse(i) { 0 to 0 }
            LazyListState(
                firstVisibleItemIndex = idx.coerceAtLeast(0),
                firstVisibleItemScrollOffset = off.coerceAtLeast(0)
            )
        }
    }
    val gridStates = remember(tabs) {
        List(tabs.size) { i ->
            val (idx, off) = savedScroll.getOrElse(i) { 0 to 0 }
            LazyGridState(
                firstVisibleItemIndex = idx.coerceAtLeast(0),
                firstVisibleItemScrollOffset = off.coerceAtLeast(0)
            )
        }
    }
    val tabsNow by rememberUpdatedState(tabs)
    val listStatesNow by rememberUpdatedState(listStates)
    val gridStatesNow by rememberUpdatedState(gridStates)
    val scope = rememberCoroutineScope()

    // 离开本屏（进设置、进详情页、退出）时一次性落盘全部页签的滚动位置。
    DisposableEffect(Unit) {
        onDispose {
            val curTabs = tabsNow
            val out = List(curTabs.size) { i ->
                val tab = curTabs[i]
                if (isGridTab(tab)) {
                    val g = gridStatesNow.getOrNull(i)
                    if (g != null) g.firstVisibleItemIndex to g.firstVisibleItemScrollOffset else 0 to 0
                } else {
                    val st = listStatesNow.getOrNull(i)
                    if (st != null) st.firstVisibleItemIndex to st.firstVisibleItemScrollOffset else 0 to 0
                }
            }
            vm.saveLibraryScroll(out)
        }
    }

    val jumpToTop: () -> Unit = remember(scope) {
        {
            scope.launch {
                val curTabs = tabsNow
                val idx = pagerState.currentPage.coerceIn(0, (curTabs.size - 1).coerceAtLeast(0))
                val tab = curTabs.getOrElse(idx) { LibraryTab.SONGS }
                if (isGridTab(tab)) gridStatesNow.getOrNull(idx)?.animateScrollToItem(0)
                else listStatesNow.getOrNull(idx)?.animateScrollToItem(0)
            }
        }
    }

    // 外部改 tab（顶栏胶囊点击、视图弹层、侧栏、搜索跳转）→ 平滑滑到目标页。
    // 若用户当前正在手指拖拽或惯性横滑（isScrollInProgress），绝不半路强插 animateScrollToPage 抢锁。
    val cancelRipple = com.sonance.player.ui.components.LocalSongSwitchRippleCancel.current
    LaunchedEffect(vm.tab, tabs) {
        val idx = tabs.indexOf(vm.tab)
        if (idx < 0) return@LaunchedEffect
        if (pagerState.isScrollInProgress) return@LaunchedEffect
        if (pagerState.currentPage != idx) {
            pagerState.animateScrollToPage(
                page = idx,
                animationSpec = tween(durationMillis = 260, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            )
        }
    }
    // 滑动落定 → 回写 tab；跨页签真正切走时柔和收尾上一页残留的切歌波纹（普通上下滚列表绝不打断）。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val curTabs = vm.pagerTabs
            curTabs.getOrNull(page)?.let { tab ->
                if (vm.tab != tab) {
                    cancelRipple?.invoke()
                    vm.selectTab(tab)
                }
            }
        }
    }
    // 横滑期间接入引用计数降并发闸门，绝不会被子列表覆盖清空。
    com.sonance.player.ui.components.TrackArtworkScrollPause(pagerState) { pagerState.isScrollInProgress }

    // 阶梯保活预热：冷启动首帧先把 100% 封面解码带宽留给首屏「全部歌曲」，
    // 约 350ms 稳住后展开为全页签常驻（n - 1），此后任意横滑 0 销毁、0 重建。
    var keepAllPagesAlive by remember(tabs) { mutableStateOf(false) }
    LaunchedEffect(tabs) {
        keepAllPagesAlive = false
        if (tabs.size > 1) {
            kotlinx.coroutines.delay(350L)
            keepAllPagesAlive = true
        }
    }

    // sortKeys 就绪后排序键会变（码点序 → 拼音序），列表都得跟着重排，
    // 否则列表停在旧顺序、字母条却按新键分组，两边对不上。
    val all = remember(vm.songs, vm.sortField, vm.sortAscending, vm.searchQuery, vm.sortKeys) {
        vm.visibleSongs()
    }
    val recent = remember(vm.songs, vm.recentEntries, vm.sortField, vm.sortAscending, vm.searchQuery, vm.sortKeys) {
        vm.recentSongs()
    }
    val favorites = remember(vm.songs, vm.favorites, vm.sortField, vm.sortAscending, vm.searchQuery, vm.sortKeys) {
        vm.favoriteSongs()
    }

    val currentList = when (vm.tab) {
        LibraryTab.RECENT -> recent
        LibraryTab.FAVORITES -> favorites
        LibraryTab.SONGS -> all
        // 歌单 / 专辑 / 艺术家 / 文件夹是网格，没有歌曲列表：播放模式键随之隐藏，统计另算
        else -> emptyList()
    }

    // 「全部歌曲」页自身的右侧留白只取决于是否启用字母条，绝不随切页中途动态跳变引起整表重排！
    val allSongsUseLetters = letterRailEnabled(vm, isAllSongs = true)
    // 右侧字母轨道只服务「全部歌曲」列表视图；按停稳页签切换，绝不在横滑过中线那一帧销毁重建 28 个字母节点。
    val useLetters = letterRailEnabled(vm, isAllSongs = settledTab == LibraryTab.SONGS)
    val letterSections = rememberLetterSections(all, vm)

    // 「全部歌曲」搜索时的队列要传完整曲库：搜索是找入口，不是只听这几首
    // （规则本体在 MediaRepository.playQueue，和 SongsScreen 保持一致）
    val playQueue = remember(all, vm.searchQuery) {
        MediaRepository.playQueue(
            display = all,
            library = vm.librarySongs(),
            searching = vm.searchQuery.isNotBlank()
        )
    }
    val removeSong = remember(vm) { { song: Song -> vm.hideSong(song) } }

    // 首次进入的滑动提示：3.2 秒后自动消失，点一下也能立刻关掉。
    // 只提示一次（prefs 里记了"已看过"）—— 滑动是隐藏功能，不给提示发现不了，
    // 但每次都给又很烦。
    var showSwipeHint by remember { mutableStateOf(!vm.pagerHintShown) }
    LaunchedEffect(Unit) {
        if (showSwipeHint) {
            kotlinx.coroutines.delay(3_200)
            showSwipeHint = false
            vm.markPagerHintShown()
        }
    }

    val tabCountState = rememberUpdatedState(n)
    val pagePositionProvider = remember(pagerState) {
        {
            val maxIdx = (tabCountState.value - 1).coerceAtLeast(0).toFloat()
            (pagerState.currentPage.toFloat() + pagerState.currentPageOffsetFraction).coerceIn(0f, maxIdx)
        }
    }
    val liveIndexProvider = remember(pagerState) {
        { pagerState.currentPage.coerceIn(0, (tabCountState.value - 1).coerceAtLeast(0)) }
    }

    val inPlaylistDetail = settledTab == LibraryTab.PLAYLISTS && vm.activeUserPlaylistId != null
    val headerDimOn = !skin.inkTheme && vm.listHeaderDimPct > 0
    val headerDim = (vm.listHeaderDimPct / 100f).coerceIn(0f, 0.95f)
    val curtainBase = if (skin.isLight) skin.surface2 else Color(0xFF0A0705)

    Column(modifier.fillMaxSize()) {
        if (!inPlaylistDetail) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (headerDimOn) {
                            Modifier.drawBehind {
                                // 与上方 AppTopBar 底部（headerDim * 0.92f）精确无缝衔接，向下缓降至 0.54f
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0.00f to curtainBase.copy(alpha = headerDim * 0.92f),
                                        0.56f to curtainBase.copy(alpha = headerDim * 0.78f),
                                        1.00f to curtainBase.copy(alpha = headerDim * 0.56f)
                                    )
                                )
                                // 底部两端渐隐的柔银流光地平线分割线
                                val lineBase = if (skin.isLight) Color(0xFF141E1A) else Color.White
                                val linePeak = if (skin.isLight) 0.20f else 0.36f
                                val inset = 18.dp.toPx()
                                val lineH = 1.dp.toPx()
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0.00f to Color.Transparent,
                                        0.26f to lineBase.copy(alpha = linePeak * 0.78f),
                                        0.50f to lineBase.copy(alpha = linePeak),
                                        0.74f to lineBase.copy(alpha = linePeak * 0.78f),
                                        1.00f to Color.Transparent,
                                        startX = inset,
                                        endX = (size.width - inset).coerceAtLeast(inset + 1f)
                                    ),
                                    topLeft = Offset(inset, size.height - lineH),
                                    size = Size((size.width - inset * 2f).coerceAtLeast(0f), lineH)
                                )
                            }
                        } else Modifier
                    )
            ) {
                ListHeader(
                    query = vm.searchQuery,
                    onQueryChange = vm::changeQuery,
                    sortField = vm.sortField,
                    sortAscending = vm.sortAscending,
                    onSort = vm::changeSort,
                    modifier = Modifier.padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (dense) 4.dp else 8.dp
                    ),
                    leading = { m ->
                        if (vm.searchQuery.isNotBlank()) {
                            // 搜索时让位给结果统计；不同页签统计各自的口径
                            val q = vm.searchQuery
                            Text(
                                text = when (settledTab) {
                                    LibraryTab.PLAYLISTS ->
                                        "找到 ${vm.userPlaylists.filterPlaylistsByQuery(q).size} 个歌单"
                                    LibraryTab.ALBUMS ->
                                        "找到 ${vm.albums.count { it.name.contains(q, true) || it.artist.contains(q, true) }} 张专辑"
                                    LibraryTab.ARTISTS ->
                                        "找到 ${vm.artists.count { it.name.contains(q, true) }} 位艺术家"
                                    LibraryTab.FOLDERS ->
                                        "共 ${vm.folders.size} 个文件夹"
                                    else ->
                                        "找到 ${currentList.size} 首 · ${formatDuration(currentList.sumOf { it.durationMs })}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = skin.textDim,
                                maxLines = 1,
                                modifier = m
                            )
                        } else {
                            LibrarySegmented(
                                labels = tabs.map { pagerShortLabel(it) },
                                selected = settledIndex,
                                onSelect = { idx -> tabs.getOrNull(idx)?.let(vm::selectTab) },
                                modifier = m,
                                pagePositionProvider = pagePositionProvider,
                                selectedProvider = liveIndexProvider
                            )
                        }
                    },
                    // 这一行**永远占位**（空列表时只留高度）：
                    // 收藏页没歌时它一消失，整个表头就矮一截，上面那段
                    // 「全部 / 最近 / 收藏」会跟着上下跳一下 —— 滑动时最刺眼。
                    actions = { m ->
                        Row(
                            m.heightIn(min = 36.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 封面墙入口：从顶栏小图标移到这里（chips 右边、播放模式键左边），
                            // 图标 + 文字「随便听听」，空列表时也保留入口。
                            RandomListenEntry(onClick = onOpenCoverWall)
                            // 模式切换图标：显示与否由设置决定（QuickActions 内部读开关）；
                            // 显示时**不再按列表是否为空隐藏**，保证全部页签（含空页）都保留。
                            QuickActions(songs = currentList, vm = vm)
                        }
                    },
                    // 这里不再有 ⁝ 菜单：「扫描」属于设置类操作，已归到
                    // 「设置 → 媒体库 → 重新扫描本地音乐」，列表头只留日常动作。
                    // 双击指示器右边的空白 → 回到顶部（替代原来那个刷新图标的位置感）
                    onDoubleTapToTop = jumpToTop,
                    searchFocusSignal = vm.searchFocusSignal
                )

                PageDots(count = tabs.size, selected = settledIndex, pagePositionProvider = pagePositionProvider)
                if (headerDimOn) {
                    Spacer(Modifier.height(if (dense) 4.dp else 7.dp))
                }
            }
        }

        // 下拉刷新**整个去掉了**。
        //
        // 它在这套结构里（HorizontalPager + 三页列表）一直都是隐患：
        // 是整条嵌套滚动链上唯一会跟列表抢纵向手势的东西，列表不在顶部时
        // 也会偶尔接管拖拽 —— "停在半中间上下滑不动 + 莫名出现下拉刷新"。
        // 改"按住 0.5 秒"之后依然是个没人用的功能（曲库刷新本来就该自动做），
        // 所以直接删掉：每次打开应用时后台自动刷新一次（见 `refreshOnStart`），
        // 加上「媒体库 → 重新扫描本地音乐」这个显式入口，够用了。
        //
        // 内容区单独套一层 Box：滑动提示要**浮在列表上面**，
        // 不能像原来那样占一行 —— 它 3.2 秒后消失，一消失整个页面就会往上跳一下。
        Box(Modifier.weight(1f).fillMaxWidth()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                // 多选态或钻入歌单二级详情时锁定横滑换页，保持聚焦且防误切
                userScrollEnabled = !vm.selectionMode && !inPlaylistDetail,
                beyondViewportPageCount = if (keepAllPagesAlive) (tabs.size - 1).coerceAtLeast(0) else 0
            ) { page ->
                val tab = tabs.getOrElse(page) { LibraryTab.SONGS }
                val pageListState = listStates.getOrNull(page) ?: rememberLazyListState()
                val pageGridState = gridStates.getOrNull(page) ?: rememberLazyGridState()
                val isSettledPage = page == settledIndex
                when (tab) {
                    LibraryTab.SONGS -> {
                        when {
                            vm.scanState == ScanState.SCANNING && vm.songs.isEmpty() -> LoadingState(
                                title = "正在扫描本地音乐…",
                                subtitle = "首次扫描可能需要几秒钟"
                            )
                            all.isEmpty() -> EmptyState(
                                icon = SonanceIcons.Music,
                                title = if (vm.searchQuery.isNotBlank()) "没有找到匹配的歌曲" else "本地曲库还是空的",
                                subtitle = if (vm.searchQuery.isNotBlank()) "换个关键词试试"
                                    else "把音乐文件放进设备存储，点下面的「重新扫描」即可导入",
                                actionLabel = if (vm.searchQuery.isBlank()) "重新扫描" else null,
                                onAction = if (vm.searchQuery.isBlank()) ({ vm.scan() }) else null
                            )
                            vm.viewMode == ViewMode.GRID -> {
                                val gridAlbums = remember(vm.albums, vm.sortField, vm.sortAscending) {
                                    MediaRepository.sortAlbums(
                                        vm.albums,
                                        vm.sortField,
                                        vm.sortAscending,
                                        vm.songStats()
                                    )
                                }
                                AlbumGrid(
                                    albums = gridAlbums,
                                    vm = vm,
                                    playerState = playerState,
                                    gridState = pageGridState,
                                    onOpenAlbum = onOpenAlbum
                                )
                            }
                            else -> {
                                SongList(
                                    songs = all,
                                    vm = vm,
                                    playerState = playerState,
                                    scrollToCurrentSignal = vm.scrollToCurrentSignal,
                                    listState = pageListState,
                                    queueSongs = playQueue,
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = if (allSongsUseLetters) 30.dp else 16.dp,
                                        top = 0.dp,
                                        bottom = if (dense) 2.dp else 4.dp
                                    ),
                                    onRemoveFromLibrary = removeSong,
                                    reportCurrentVisibility = isSettledPage,
                                    acceptScrollToCurrent = isSettledPage
                                )
                            }
                        }
                    }

                    LibraryTab.RECENT -> {
                        if (recent.isEmpty()) {
                            EmptyState(
                                icon = SonanceIcons.Clock,
                                title = "还没有播放记录",
                                subtitle = "播几首歌，这里会按最近听的顺序排出来"
                            )
                        } else {
                            Column(Modifier.fillMaxSize()) {
                                RecentClearStrip(
                                    count = recent.size,
                                    onClear = { vm.clearRecent() }
                                )
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    SongList(
                                        songs = recent,
                                        vm = vm,
                                        playerState = playerState,
                                        scrollToCurrentSignal = vm.scrollToCurrentSignal,
                                        listState = pageListState,
                                        reportCurrentVisibility = isSettledPage,
                                        acceptScrollToCurrent = isSettledPage
                                    )
                                }
                            }
                        }
                    }

                    LibraryTab.FAVORITES -> {
                        if (favorites.isEmpty()) {
                            EmptyState(
                                icon = SonanceIcons.Heart,
                                title = "还没有收藏",
                                subtitle = "点歌单里的小心心，把喜欢的歌收进来"
                            )
                        } else {
                            SongList(
                                songs = favorites,
                                vm = vm,
                                playerState = playerState,
                                scrollToCurrentSignal = vm.scrollToCurrentSignal,
                                listState = pageListState,
                                reportCurrentVisibility = isSettledPage,
                                acceptScrollToCurrent = isSettledPage
                            )
                        }
                    }

                    LibraryTab.PLAYLISTS -> UserPlaylistsScreen(
                        vm = vm,
                        playerState = playerState,
                        gridState = pageGridState
                    )

                    // 浏览类视图：共享表头已接管搜索/排序/切换栏，这里只画内容（showHeader=false），
                    // 网格状态固定归属当前页签，外部「回到顶部」直接操控它。
                    LibraryTab.ALBUMS -> AlbumsScreen(
                        vm = vm,
                        playerState = playerState,
                        showHeader = false,
                        gridState = pageGridState,
                        onOpenAlbum = onOpenAlbum
                    )

                    LibraryTab.ARTISTS -> ArtistsScreen(
                        vm = vm,
                        showHeader = false,
                        gridState = pageGridState,
                        onOpenArtist = onOpenArtist
                    )

                    LibraryTab.FOLDERS -> FoldersScreen(
                        vm = vm,
                        showHeader = false,
                        gridState = pageGridState,
                        onOpenFolder = onOpenFolder
                    )

                    else -> {}
                }
            }

            // 顶部 24dp 丝绒羽化尾裙：让列表顶部歌曲自然融入上方深墨天幕，无生硬截断感（纯绘制不拦截手势）
            if (!inPlaylistDetail && headerDimOn) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(24.dp)
                        .drawBehind {
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.00f to curtainBase.copy(alpha = headerDim * 0.42f),
                                    0.48f to curtainBase.copy(alpha = headerDim * 0.14f),
                                    1.00f to Color.Transparent
                                )
                            )
                        }
                )
            }

            // 首次进入的滑动提示（浮在列表上，3.2 秒后自己消失；点一下也能立刻关）
            if (showSwipeHint && n > 1) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 14.dp)
                        .clip(RoundedCornerShape(50))
                        .background(skin.surface3.copy(alpha = 0.92f))
                        .clickable {
                            showSwipeHint = false
                            vm.markPagerHintShown()
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = "← 左右滑动切换「${tabs.joinToString(" / ") { pagerShortLabel(it) }}」→",
                        style = MaterialTheme.typography.labelSmall,
                        // textMuted 在深色皮肤下几乎不可读，提示必须一眼看到
                        color = skin.text
                    )
                }
            }

            // 右侧字母索引 / 快速滚动条：直接绑定当前停稳页的永久状态实例。
            val barOnGrid = settledTab == LibraryTab.SONGS && vm.viewMode == ViewMode.GRID
            val barState = listStates.getOrNull(settledIndex)
            val barGridState = gridStates.getOrNull(settledIndex)
            val railModifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    end = 2.dp,
                    bottom = com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                )
            if (useLetters && barState != null) {
                LetterIndexBar(
                    sections = letterSections,
                    firstIndex = { barState.firstVisibleItemIndex },
                    hapticEnabled = vm.scrollHaptic,
                    onSeek = { index -> scope.launch { barState.scrollToItem(index) } },
                    modifier = railModifier
                )
            } else if (settledTab.isSongListTab && (if (barOnGrid) barGridState != null else barState != null)) {
                FastScrollBar(
                    itemCount = { if (barOnGrid) vm.albums.size else currentList.size },
                    visibleCount = {
                        if (barOnGrid) barGridState?.layoutInfo?.visibleItemsInfo?.size ?: 0
                        else barState?.layoutInfo?.visibleItemsInfo?.size ?: 0
                    },
                    firstIndex = {
                        if (barOnGrid) barGridState?.firstVisibleItemIndex ?: 0
                        else barState?.firstVisibleItemIndex ?: 0
                    },
                    hapticEnabled = vm.scrollHaptic,
                    onSeek = { index ->
                        scope.launch {
                            if (barOnGrid) barGridState?.scrollToItem(index)
                            else barState?.scrollToItem(index)
                        }
                    },
                    modifier = railModifier
                )
            }
        }
    }

}

/** 「最近」列表右侧的轻量一键清空胶囊，视觉与顶部操作条保持统一。 */
@Composable
private fun RecentClearButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(skin.surface2.copy(alpha = if (skin.isLight) 0.82f else 0.58f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = SonanceIcons.Trash,
            contentDescription = null,
            tint = skin.textDim,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "一键清空",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = skin.textDim,
            maxLines = 1
        )
    }
}

/** 「最近」页顶部的直达操作条：统计最近听过的曲目数并支持一键清空。 */
@Composable
private fun RecentClearStrip(
    count: Int,
    onClear: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "最近播放 · 共 $count 首",
            style = MaterialTheme.typography.labelMedium,
            color = skin.textMuted
        )
        RecentClearButton(onClick = onClear)
    }
}

/**
 * 右侧快速滚动条。
 *
 * 取代了原来右下角那个「回到顶部」圆钮：那个只能回顶部，而这个能拖到任意位置，
 * 长曲库里找歌更实用。手感按"原生滚动条"来做 ——
 *
 * - 常态：5dp 宽、低透明度，几乎不干扰内容；
 * - 按住：加宽到 11dp、变成强调色，明确表示"我在拖它"；
 * - 滑块长度 = 可见条目占全量的比例，所以列表越长滑块越短，一眼能看出还剩多少。
 *
 * 三个读状态的 lambda 都是**闭包**：声明式的参数会在每次滚动时触发本组件重组，
 * 但重组范围只有这条 20dp 宽的滚动条，不会波及列表本身。
 */
@Composable
internal fun FastScrollBar(
    itemCount: () -> Int,
    visibleCount: () -> Int,
    firstIndex: () -> Int,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** 拖动时是否给震动反馈（设置里可关） */
    hapticEnabled: Boolean = true
) {
    val skin = LocalSkin.current
    val total = itemCount()
    if (total <= 1) return
    val visible = visibleCount().coerceAtLeast(1)
    // 一屏就装得下 → 没有滚动条存在的意义
    if (visible >= total) return

    val density = LocalDensity.current
    val rawRatio = (visible.toFloat() / total).coerceIn(0.06f, 0.22f)
    val progress = (firstIndex().toFloat() / (total - visible).coerceAtLeast(1)).coerceIn(0f, 1f)

    var trackPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }

    // 滑块高度：短列表（如收藏 20~50 首）不再无限撑大占满半屏，收束在 38..72dp 且不超过轨道 20%
    val minThumbPx = with(density) { 38.dp.toPx() }
    val maxThumbPx = with(density) { 72.dp.toPx() }
    val thumbPx = (trackPx * rawRatio)
        .coerceIn(minThumbPx.coerceAtMost(trackPx * 0.20f), maxThumbPx)
        .coerceAtMost((trackPx * 0.20f).coerceAtLeast(1f))
    val thumbDp = with(density) { thumbPx.toDp() }

    val latestTotal by rememberUpdatedState(total)
    val latestVisible by rememberUpdatedState(visible)
    val latestThumbPx by rememberUpdatedState(thumbPx)
    val latestTrackPx by rememberUpdatedState(trackPx)
    val latestOnSeek by rememberUpdatedState(onSeek)
    val latestHapticEnabled by rememberUpdatedState(hapticEnabled)

    // 触觉反馈：按"跨过多少行"节流，而不是每帧都震 ——
    // 每帧震会连成一片嗡嗡声，反而分不清拖动距离。
    // 步长按列表长度自适应：长曲库 1262 首时约每 15 行一下，短列表则更密。
    val haptics = LocalHapticFeedback.current
    var lastTickIndex by remember(total) { mutableIntStateOf(-1) }
    val barW by animateDpAsState(
        targetValue = if (dragging) 11.dp else 5.dp,
        animationSpec = tween(120),
        label = "scrollBarW"
    )

    // 把手指的 y 换算成 0~1，再交给调用方跳转。
    //
    // ⚠️ 分母是 `total - visible`（能当首行的最后一个下标），不是 `total - 1`：
    // 上面算 progress 用的就是它，两边必须同一把尺子。用 total - 1 的话，
    // 把滑块拖到最底下会冲过头（想跳到第 total-1 行当首行，可下面已经没有
    // 一屏内容了），列表被 clamp 到底、滑块却还没到手指 —— 拖到底会觉得"发飘"。
    fun seekAt(y: Float) {
        val curTotal = latestTotal
        val curVisible = latestVisible
        val curThumbPx = latestThumbPx
        val curTrackPx = latestTrackPx
        val span = (curTrackPx - curThumbPx).coerceAtLeast(1f)
        val p = ((y - curThumbPx / 2f) / span).coerceIn(0f, 1f)
        val target = (p * (curTotal - curVisible).coerceAtLeast(1)).roundToInt()
        latestOnSeek(target)

        // 跨过 hapticStep 行才震一次；第一次按下（lastTickIndex < 0）也给一下，
        // 让"抓住滑块了"这个动作有确认感
        if (latestHapticEnabled) {
            val hapticStep = (curTotal / 80).coerceAtLeast(3)
            if (lastTickIndex < 0 || kotlin.math.abs(target - lastTickIndex) >= hapticStep) {
                lastTickIndex = target
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxHeight()
            // 20dp 触摸区：比视觉上的 5dp 宽得多，但仍在屏幕最右侧，
            // 不会和列表的上下滑动抢手势（只有按在这条上才接管）
            .width(20.dp)
            .onSizeChanged { trackPx = it.height.coerceAtLeast(1) }
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f
                    var dy = 0f
                    var mode = 0 // 0=未判定, 1=快滚条拖动
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (mode == 0 && !change.isConsumed) {
                                    seekAt(down.position.y)
                                }
                                break
                            }
                            val delta = change.positionChange()
                            if (mode == 0) {
                                dx += delta.x
                                dy += delta.y
                                val ax = kotlin.math.abs(dx)
                                val ay = kotlin.math.abs(dy)
                                if (ax > slop || ay > slop) {
                                    if (ax > ay * 1.25f) {
                                        // 明确横向滑动意图：彻底放行给外层 HorizontalPager 切页
                                        break
                                    } else {
                                        mode = 1
                                        dragging = true
                                        lastTickIndex = -1
                                        change.consume()
                                        seekAt(change.position.y)
                                    }
                                }
                            } else {
                                change.consume()
                                seekAt(change.position.y)
                            }
                        }
                    } finally {
                        if (mode == 1) {
                            dragging = false
                            lastTickIndex = -1
                        }
                    }
                }
            },
        // ⚠️ 必须 TopEnd，不能 CenterEnd。
        //
        // 滑块是"先 fillMaxHeight(ratio) 定长，再用 offset 往下推 progress 的距离"——
        // 这个算法默认滑块**从轨道顶端**起算。外层一旦是 CenterEnd，滑块会先被
        // 垂直居中再下推，凭空多出 (轨道高 - 滑块高) / 2 的偏移：
        //   · 列表已经在顶部（progress = 0），滑块却停在轨道中间；
        //   · seekAt() 按"手指 = 滑块中心"反算进度，算出来的位置和画出来的位置
        //     刚好差这半个偏移 —— 拖动手感和滑块永远对不上。
        // 列表越长（滑块越短）偏得越明显。
        contentAlignment = Alignment.TopEnd
    ) {
        // 轨道
        Box(
            Modifier
                .fillMaxHeight()
                .width(barW)
                .clip(CircleShape)
                .background(skin.text.copy(alpha = if (dragging) 0.14f else 0.06f))
        )
        // 滑块：高度封顶 72dp 保持短列表精致比例，位置按进度与实际高度严格对齐
        Box(
            Modifier
                .width(barW)
                .height(thumbDp)
                .offset {
                    IntOffset(0, ((trackPx - thumbPx) * progress).roundToInt())
                }
                .clip(CircleShape)
                .background(
                    if (dragging) skin.accent
                    else skin.text.copy(alpha = 0.42f)
                )
        )
    }
}

/**
 * 右侧轨道该显示字母条还是滑块 —— **同一插槽、同一时刻只可能有一个**。
 *
 * 并列摆放会让两条组件抢同一块右侧竖直手势区，还会压住行尾收藏按钮；
 * 而且滑块表达「在列表的百分之几」、字母条表达「在哪一组」，同屏出现
 * 两套跳转语义会互相解释不了。所以这里只做条件判断，调用点用 if/else 二选一。
 *
 * 字母条只在「列表确实按某个文本字段有序」时成立；搜索态、行为类排序、
 * 网格视图、手机横屏矮列表、索引还没建好，一律回落到原来的比例滑块。
 */
@Composable
private fun letterRailEnabled(vm: SonanceViewModel, isAllSongs: Boolean): Boolean {
    val config = LocalConfiguration.current
    return vm.rightRailLetters &&
        isAllSongs &&
        vm.sortKeys.isNotEmpty() &&
        vm.searchQuery.isBlank() &&
        vm.viewMode == ViewMode.LIST &&
        vm.sortField in INDEXABLE_SORT_FIELDS &&
        !isCompactLandscapePhone(config)
}

/** 按**当前列表顺序**算分组表：只查预构建好的 Map，不做 ICU 转写，主线程也跑得动。 */
@Composable
internal fun rememberLetterSections(
    songs: List<Song>,
    vm: SonanceViewModel,
    field: com.sonance.player.data.SortField = vm.sortField,
    keys: Map<Long, com.sonance.player.data.IndexKeys> = vm.sortKeys
): LetterSections {
    return remember(songs, field, keys) {
        if (keys.isEmpty() || field !in INDEXABLE_SORT_FIELDS) LetterSections.EMPTY
        else LetterSections.build(songs.map { keys[it.id]?.forField(field) ?: "" })
    }
}

/**
 * 「全部歌曲」右侧 A–Z 字母索引。
 *
 * - 固定 `#` + A–Z 共 27 格：位置恒定、滑动映射线性。只显示有歌的字母
 *   会让字母随曲库变化来回跳，手指记不住位置。
 * - 空字母置灰，点击或滑到时吸附到最近的有歌字母，绝不「点了没反应」。
 * - 点击与滑动共用 [seekAt]；跳转用 `scrollToItem`，拖动时连续 animate 会互相打断。
 * - 跨字母直接驱动振动马达一次短脉冲，节流单位从行换成字母。
 * - 手指按住时左侧浮一个**跟着手指 y 走**的当前字母指示器；
 *   停止操作 5 秒后整条轨道缓慢淡到半透明。
 */

@Composable
internal fun LetterIndexBar(
    sections: LetterSections,
    firstIndex: () -> Int,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
    hapticEnabled: Boolean = true
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    var trackPx by remember { mutableIntStateOf(1) }
    var pressed by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Char?>(null) }
    /** 手指在轨道上的 y（px）—— 指示器跟着它走，而不是钉在轨道中间 */
    var pointerY by remember { mutableStateOf(0f) }
    var pickedSlot by remember { mutableIntStateOf(0) }
    var showIndicator by remember { mutableStateOf(false) }
    var idleDimmed by remember { mutableStateOf(false) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var lastPicked by remember { mutableStateOf<Char?>(null) }
    var lastTickAt by remember { mutableStateOf(0L) }

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (showIndicator) 1f else 0f,
        animationSpec = tween(160),
        label = "letterIndicator"
    )
    // 空闲 5 秒后轻微柔化，保持当前选中字母始终清晰可见
    val railAlpha by animateFloatAsState(
        targetValue = if (idleDimmed) 0.78f else 1f,
        animationSpec = tween(1000),
        label = "railIdle"
    )

    // 一次交互管两段时间：600ms 收起指示器，5s（从最后一次操作算起）整条淡下去。
    // interactionTick 初始为 0 也会跑，所以刚进页面不动手，5 秒后同样会淡。
    LaunchedEffect(interactionTick) {
        kotlinx.coroutines.delay(600)
        showIndicator = false
        kotlinx.coroutines.delay(4_400)
        idleDimmed = true
    }

    // 列表自己滚动时反查当前字母。重组范围只有这条 28dp 的轨道 ——
    // 和滑块一样用 lambda 闭包读状态，不波及列表本身。
    val active: Char? by remember(sections) {
        derivedStateOf { sections.letterOfItem.getOrNull(firstIndex()) }
    }

    fun seekAt(y: Float) {
        if (trackPx <= 1) return
        val slot = (y / trackPx * RAIL_LETTERS.size).toInt()
            .coerceIn(0, RAIL_LETTERS.lastIndex)
        val ch = RAIL_LETTERS[slot]
        val target = sections.nearest(ch) ?: return
        onSeek(target)
        pointerY = y
        pickedSlot = slot
        picked = ch
        showIndicator = true
        idleDimmed = false
        interactionTick++
        if (ch != lastPicked) {
            lastPicked = ch
            if (hapticEnabled) {
                // 快速划过好几个字母时别把马达震成一片嗡嗡声：最短间隔 35ms
                val now = android.os.SystemClock.uptimeMillis()
                if (now - lastTickAt >= 35L) {
                    lastTickAt = now
                    hapticTick(context)
                }
            }
        }
    }

    // ⚠️ 外层不能 clip：指示器要向左溢出来盖在列表上，父级一裁就没了。
    // 外层加宽到 42.dp 扩大触控与拖动热区，内层视觉轨道保持 28.dp 贴右，不挤压列表布局。
    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(42.dp)
            .graphicsLayer { alpha = railAlpha }
            .onSizeChanged { trackPx = it.height.coerceAtLeast(1) }
            .pointerInput(sections, trackPx) {
                val slop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var dx = 0f
                    var dy = 0f
                    var mode = 0 // 0=未判定, 1=A-Z 索引拖动
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                if (mode == 0 && !change.isConsumed) {
                                    seekAt(down.position.y)
                                }
                                break
                            }
                            val delta = change.positionChange()
                            if (mode == 0) {
                                dx += delta.x
                                dy += delta.y
                                val ax = kotlin.math.abs(dx)
                                val ay = kotlin.math.abs(dy)
                                if (ax > slop || ay > slop) {
                                    if (ax > ay * 1.25f) {
                                        // 保留 42dp 宽大好按热区的同时，遇到明显横向左滑立即放行给 HorizontalPager
                                        break
                                    } else {
                                        mode = 1
                                        pressed = true
                                        lastPicked = null
                                        change.consume()
                                        seekAt(change.position.y)
                                    }
                                }
                            } else {
                                change.consume()
                                seekAt(change.position.y)
                            }
                        }
                    } finally {
                        if (mode == 1) pressed = false
                    }
                }
            }
    ) {
        val highlightedChar = if (showIndicator && picked != null) picked else active
        val activeSlot = highlightedChar?.let { RAIL_LETTERS.indexOf(it) }?.takeIf { it >= 0 }

        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(
                    when {
                        skin.inkTheme && pressed -> skin.accent.copy(alpha = 0.16f)
                        skin.inkTheme && skin.isLight -> Color(0xFFFCF8F0).copy(alpha = 0.56f)
                        skin.inkTheme -> Color(0xFF13202C).copy(alpha = 0.54f)
                        pressed -> skin.accent.copy(alpha = 0.14f)
                        else -> skin.surface3.copy(alpha = 0.34f)
                    }
                )
                .then(
                    if (skin.inkTheme) Modifier.border(0.6.dp, skin.border, RoundedCornerShape(14.dp))
                    else Modifier
                )
        ) {
            // 当前字母高亮格常驻显示（拖动时跟手，松手或列表滚动时也始终保留在当前字母上）
            if (activeSlot != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .fillMaxHeight(1f / RAIL_LETTERS.size)
                        .width(28.dp)
                        .offset { IntOffset(0, activeSlot * trackPx / RAIL_LETTERS.size) }
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (showIndicator) skin.accent.copy(alpha = 0.42f)
                            else skin.accent.copy(alpha = 0.28f)
                        )
                )
            }
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                RAIL_LETTERS.forEach { ch ->
                    val has = sections.firstIndex.containsKey(ch)
                    val lit = ch == highlightedChar
                    Box(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = ch.toString(),
                            fontSize = 10.sp,
                            fontFamily = if (skin.inkTheme) androidx.compose.ui.text.font.FontFamily.Serif else null,
                            fontWeight = if (lit) FontWeight.Bold else FontWeight.Normal,
                            color = when {
                                lit -> skin.accent
                                has -> skin.text.copy(alpha = 0.76f)
                                else -> skin.text.copy(alpha = 0.25f)
                            },
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 跟手的当前字母指示器：垂直位置直接取手指 y，不再是钉在轨道中间的空圆块。
        // 放在外层（未被 clip），所以能完整浮到轨道左侧的列表上方。
        if (indicatorAlpha > 0f) {
            val ch = picked
            if (ch != null) {
                val sealShape = RoundedCornerShape(if (skin.inkTheme) 12.dp else 18.dp)
                val sealBg = when {
                    skin.inkTheme && skin.isLight -> Color(0xFFB83B2C).copy(alpha = 0.94f)
                    skin.inkTheme -> Color(0xFF1D3442).copy(alpha = 0.95f)
                    else -> skin.accent.copy(alpha = 0.95f)
                }
                val sealFg = when {
                    skin.inkTheme && skin.isLight -> Color(0xFFFCF7EE)
                    skin.inkTheme -> Color(0xFFE7C27E)
                    else -> skin.onAccent
                }
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                x = (-72).dp.roundToPx(),
                                y = (pointerY - 30.dp.toPx()).roundToInt()
                            )
                        }
                        .size(60.dp)
                        .graphicsLayer { alpha = indicatorAlpha }
                        .clip(sealShape)
                        .background(sealBg)
                        .then(
                            if (skin.inkTheme) Modifier.border(1.dp, sealFg.copy(alpha = 0.45f), sealShape)
                            else Modifier
                        )
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = ch.toString(),
                            fontSize = 24.sp,
                            fontFamily = if (skin.inkTheme) androidx.compose.ui.text.font.FontFamily.Serif else null,
                            fontWeight = FontWeight.SemiBold,
                            color = sealFg,
                            maxLines = 1
                        )
                        Text(
                            text = "${sections.counts[ch] ?: 0} 首",
                            fontSize = 9.sp,
                            color = sealFg.copy(alpha = 0.85f),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** 三段式页签（可点，与滑动双向联动）。 */
/**
 * 封面墙入口「随便听听」：筛选行右侧的强调色胶囊（图标 + 文字），
 * 替代原来顶栏里的小图标 —— 位置更显眼、语义更直白。
 * 底色 / 描边 / 文字统一走皮肤强调色，和选中 chip 同一套视觉语言。
 */
@Composable
private fun RandomListenEntry(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(if (skin.inkTheme) 12.dp else 16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                if (skin.inkTheme) {
                    if (skin.isLight) Color(0xFFFCF8F0).copy(alpha = 0.72f)
                    else Color(0xFF13202C).copy(alpha = 0.72f)
                } else skin.accent.copy(alpha = if (skin.isLight) 0.10f else 0.16f)
            )
            .border(
                width = if (skin.inkTheme) 0.9.dp else 1.dp,
                color = if (skin.inkTheme) skin.accent.copy(alpha = 0.42f) else skin.accent.copy(alpha = 0.35f),
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = SonanceIcons.CoverWall,
            contentDescription = null,
            tint = skin.accent,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = "封面墙",
            style = MaterialTheme.typography.labelMedium.let { st ->
                if (skin.inkTheme) st.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif) else st
            },
            fontWeight = FontWeight.SemiBold,
            color = skin.accent,
            maxLines = 1
        )
    }
}

@Composable
internal fun LibrarySegmented(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    pagePositionProvider: (() -> Float)? = null,
    selectedProvider: (() -> Int)? = null
) {
    val skin = LocalSkin.current
    val activeSelected by remember(selectedProvider, selected) {
        derivedStateOf { selectedProvider?.invoke() ?: selected }
    }
    // 四个 chip（含「歌单」）时收窄内边距：窄屏上表头左侧槽位只有 ~180dp，
    // 12dp 内边距会把最后一个 chip 挤出可视区
    val chipPadH = if (labels.size > 3) 9.dp else 12.dp
    val chipLefts = remember(labels.size) { FloatArray(labels.size) { Float.NaN } }
    val chipWidths = remember(labels.size) { FloatArray(labels.size) }
    val chipHeights = remember(labels.size) { FloatArray(labels.size) }
    val chipTops = remember(labels.size) { FloatArray(labels.size) }
    val pillColor = skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.24f)

    val segBg = if (skin.inkTheme) {
        if (skin.isLight) Color(0xFFEDE4D4).copy(alpha = 0.78f)
        else Color(0xFF13202C).copy(alpha = 0.74f)
    } else skin.surface2
    val inkDotColor = if (skin.isLight) Color(0xFFB83B2C) else Color(0xFFE7C27E)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            // 用 surface2 而不是 surface：列表页底色是 bg，surface 和它只差一点点，
            // 深色皮肤下几乎看不出这个控件的边界
            .background(segBg)
            .then(
                if (skin.inkTheme) Modifier.border(0.7.dp, skin.border, RoundedCornerShape(12.dp))
                else Modifier
            )
            .padding(3.dp)
            .drawBehind {
                if (pagePositionProvider == null || labels.isEmpty()) return@drawBehind
                val count = labels.size
                val pos = pagePositionProvider()
                val base = kotlin.math.floor(pos).toInt()
                val frac = (pos - base).coerceIn(0f, 1f)
                val i0 = Math.floorMod(base, count)
                val i1 = Math.floorMod(base + 1, count)
                val x0 = chipLefts.getOrElse(i0) { Float.NaN }
                val w0 = chipWidths.getOrElse(i0) { 0f }
                val h0 = chipHeights.getOrElse(i0) { 0f }
                val y0 = chipTops.getOrElse(i0) { 0f }
                if (x0.isNaN() || w0 <= 0f || h0 <= 0f) return@drawBehind
                val corner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                val x1 = chipLefts.getOrElse(i1) { Float.NaN }
                val w1 = chipWidths.getOrElse(i1) { 0f }
                if (i1 == i0 + 1 && !x1.isNaN() && w1 > 0f) {
                    val left = x0 + (x1 - x0) * frac
                    val width = w0 + (w1 - w0) * frac
                    drawRoundRect(
                        color = pillColor,
                        topLeft = Offset(left, y0),
                        size = Size(width, h0),
                        cornerRadius = corner
                    )
                    if (skin.inkTheme) {
                        drawCircle(
                            color = inkDotColor.copy(alpha = 0.85f),
                            radius = 1.6.dp.toPx(),
                            center = Offset(left + width * 0.5f, y0 + h0 - 2.2.dp.toPx())
                        )
                    }
                } else {
                    // 环绕边界（尾页↔首页）：在两端优雅交叉淡化，避免指示条横穿整个控件闪现
                    drawRoundRect(
                        color = pillColor.copy(alpha = pillColor.alpha * (1f - frac)),
                        topLeft = Offset(x0, y0),
                        size = Size(w0, h0),
                        cornerRadius = corner
                    )
                    if (skin.inkTheme) {
                        drawCircle(
                            color = inkDotColor.copy(alpha = 0.85f * (1f - frac)),
                            radius = 1.6.dp.toPx(),
                            center = Offset(x0 + w0 * 0.5f, y0 + h0 - 2.2.dp.toPx())
                        )
                    }
                    if (!x1.isNaN() && w1 > 0f && frac > 0.01f) {
                        val y1 = chipTops.getOrElse(i1) { y0 }
                        val h1 = chipHeights.getOrElse(i1) { h0 }
                        drawRoundRect(
                            color = pillColor.copy(alpha = pillColor.alpha * frac),
                            topLeft = Offset(x1, y1),
                            size = Size(w1, h1),
                            cornerRadius = corner
                        )
                        if (skin.inkTheme) {
                            drawCircle(
                                color = inkDotColor.copy(alpha = 0.85f * frac),
                                radius = 1.6.dp.toPx(),
                                center = Offset(x1 + w1 * 0.5f, y1 + h1 - 2.2.dp.toPx())
                            )
                        }
                    }
                }
            },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        labels.forEachIndexed { i, label ->
            val on = i == activeSelected
            Box(
                modifier = Modifier
                    .onPlaced { coords ->
                        val p = coords.positionInParent()
                        chipLefts[i] = p.x
                        chipTops[i] = p.y
                        chipWidths[i] = coords.size.width.toFloat()
                        chipHeights[i] = coords.size.height.toFloat()
                    }
                    .clip(RoundedCornerShape(9.dp))
                    // 跟手滑动时由外层 Row.drawBehind 绘制连续滑行胶囊；未传 provider 时保持原背景
                    .background(if (on && pagePositionProvider == null) pillColor else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = chipPadH, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.let { st ->
                        if (skin.inkTheme) st.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Serif) else st
                    },
                    // 恒定字重：滑过中线只切字色、绝不改变文字像素宽度，消除顶栏胶囊中线重排抖动
                    fontWeight = FontWeight.Medium,
                    color = if (on) skin.accent else skin.textDim,
                    maxLines = 1
                )
                if (skin.inkTheme && on && pagePositionProvider == null) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = 4.dp)
                            .size(3.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(inkDotColor.copy(alpha = 0.85f))
                    )
                }
            }
        }
    }
}

/**
 * 页码点：当前页拉长成小横条。
 *
 * 固定显示 [count] 个点（不做无限轮播），用户永远知道"一共几页、我在第几页"。
 * 传入 [pagePositionProvider] 后按 120Hz 绘制帧连续变形，跟随手指实时拉伸/收缩。
 */
@Composable
private fun PageDots(
    count: Int,
    selected: Int,
    pagePositionProvider: (() -> Float)? = null
) {
    if (count <= 0) return
    val skin = LocalSkin.current
    val accent = skin.accent
    val border = skin.border
    // 上下留白对称：表头只垫 top，底部间隙改由 PageDots 自己上下均分，
    // 总高度不变（普通 7+7=14 / 紧凑 3+3=6），指示条不再偏贴列表。
    val topPad = 0.dp
    // 总宽度：(count - 1) 个 5dp 圆点 + 1 个 14dp 激活条 + (count - 1) 个 5dp 间距
    val totalW = ((count - 1) * 5 + 14 + (count - 1).coerceAtLeast(0) * 5).dp
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPad),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .width(totalW)
                .height(4.dp)
        ) {
            val dotW = 5.dp.toPx()
            val activeW = 14.dp.toPx()
            val gap = 5.dp.toPx()
            val r = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            val pos = pagePositionProvider?.invoke() ?: selected.toFloat()
            val base = kotlin.math.floor(pos).toInt()
            val frac = (pos - base).coerceIn(0f, 1f)
            val i0 = Math.floorMod(base, count)
            val i1 = Math.floorMod(base + 1, count)
            var x = 0f
            for (i in 0 until count) {
                val weight = when {
                    i == i0 && i0 == i1 -> 1f
                    i == i0 -> 1f - frac
                    i == i1 -> frac
                    else -> 0f
                }
                val w = dotW + (activeW - dotW) * weight
                val color = androidx.compose.ui.graphics.lerp(border, accent, weight)
                drawRoundRect(
                    color = color,
                    topLeft = Offset(x, 0f),
                    size = Size(w, size.height),
                    cornerRadius = r
                )
                x += w + gap
            }
        }
    }
}
