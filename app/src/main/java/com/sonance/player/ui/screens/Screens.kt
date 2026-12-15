package com.sonance.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.ScanState
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.Album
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
    // 播放进度每次跳动都会让可见的每一行跟着重组
    val currentId = playerState.mediaId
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

    // 滚动期间**降低**封面解码并发（不是停掉，见 ArtworkLoader.withDecodeGate）。
    // 这一句同时被下面几个列表复用，所以放在 SongList 里，不散到每个调用点。
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { ArtworkLoader.paused = it }
    }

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
    LaunchedEffect(scrollToCurrentSignal) {
        if (scrollToCurrentSignal <= 0) return@LaunchedEffect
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
                    LaunchedEffect(gridState) {
                        snapshotFlow { gridState.isScrollInProgress }.collect { ArtworkLoader.paused = it }
                    }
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
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { ArtworkLoader.paused = it }
    }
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

    Column(modifier.fillMaxSize()) {
        if (showHeader) {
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

    Column(modifier.fillMaxSize()) {
        if (showHeader) {
            ListHeader(
                query = vm.searchQuery,
                onQueryChange = vm::changeQuery,
                sortField = vm.sortField,
                sortAscending = vm.sortAscending,
                onSort = vm::changeSort,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
            )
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
            LaunchedEffect(gridState) {
                snapshotFlow { gridState.isScrollInProgress }.collect { ArtworkLoader.paused = it }
            }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(300.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 18.dp + com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(artists, key = { it.name }, contentType = { "artist_row" }) { artist ->
                    ArtistRow(artist = artist, onClick = { onOpenArtist(artist.name) })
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

    Column(modifier.fillMaxSize()) {
        if (showHeader) {
            ListHeader(
                query = vm.searchQuery,
                onQueryChange = vm::changeQuery,
                sortField = vm.sortField,
                sortAscending = vm.sortAscending,
                onSort = vm::changeSort,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = if (dense) 4.dp else 10.dp),
                actions = folderActions
            )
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
            LaunchedEffect(gridState) {
                snapshotFlow { gridState.isScrollInProgress }.collect { ArtworkLoader.paused = it }
            }
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(320.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 18.dp + com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                ),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(entries, key = { it.folder.path }, contentType = { "folder_row" }) { entry ->
                    val folder = entry.folder
                    FolderRow(
                        folder = folder,
                        excluded = entry.excluded,
                        selectMode = selectMode,
                        selected = folder.path in selected,
                        onClick = {
                            when {
                                entry.excluded -> restorePath = folder.path
                                selectMode -> {
                                    selected = if (folder.path in selected) {
                                        selected - folder.path
                                    } else {
                                        selected + folder.path
                                    }
                                }
                                else -> onOpenFolder(folder.path)
                            }
                        },
                        onLongClick = if (!entry.excluded && !selectMode) {
                            { singleExclude = folder }
                        } else {
                            null
                        }
                    )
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
 * 资料库三页（全部 / 最近 / 收藏）—— 紧凑屏专用
 *
 * 设计取舍：
 *  - 手机上去掉 5 项底栏，把「歌曲 / 最近 / 收藏」做成可左右滑的三页；
 *    专辑 / 艺术家 / 文件夹 收进右上角「视图」弹层 —— 它们本来就是
 *    「同一批歌的另一种视角」，不该和页签平铺在同一层。
 *  - **循环滑动**：三页首尾相接，一直往一个方向滑总能回到「全部」。
 *    到边回弹的做法（老版本）在收藏页往右滑会"撞墙"，而三页本来就没有
 *    "最后一页"的概念 —— 撞墙感是假的，用户只会以为这一页坏了。
 *  - 指示器**实时**跟随手指：它读的是 pager 的当前页，不是等页面停稳才回写的
 *    tab，否则手指都滑过去半页了，上面的「全部 / 最近 / 收藏」还停在原处。
 *  - 指示器可点：滑动是隐藏功能，光靠滑动新用户发现不了。
 * ============================================================ */

/**
 * 循环用的"虚拟页数"：固定一大圈，从正中间起步。
 *
 * 这么做的代价是 Pager 会为这么多页建状态 —— 但它只为**可见的那几页**组合内容，
 * 状态本身只是一个整数列表，开销可以忽略。换来的是滑到任何方向都不会撞墙。
 *
 * 页数固定（不随页签数量变）：页签数可在 1~5 之间被用户改，固定页数能保证
 * 改完之后当前页码不会越界；真实下标用 [realIndex] 对页签数取模得到。
 */
private const val PAGER_LOOP_PAGES = 4 * 1000
private const val PAGER_LOOP_START = 4 * 500

/** 虚拟页码 → 真实页下标（对负数也成立，往左滑出起点时会用到） */
private fun realIndex(page: Int, n: Int): Int = Math.floorMod(page, n)

/**
 * 滚动状态的"池子"大小 —— **故意比真实页数大**。
 *
 * 分页器是循环的，翻页时必然"销毁一个虚拟页 + 新建一个虚拟页"，而这俩的
 * [realIndex] 是同一个。如果按"几个页签几份状态"来存，被销毁的那个
 * `LazyColumn` 和新建的那个会有一小段时间**同时抓着同一个 `LazyListState`**
 * （Compose 的销毁是下一帧才生效的）。一份滚动状态被两个列表同时 attach，
 * 内部的测量回调与位置记录会互相覆盖，表现就是：这一页**纵向彻底滑不动**，
 * 而横向翻页、点浮窗全都正常 —— 正是那个偶发的卡死。
 *
 * 池化之后相邻虚拟页落在不同槽位，刚销毁的和新建的至少隔 [SCROLL_SLOTS]
 * 页才可能撞到同一个槽，而一次滑动跨 8 页不会发生。页签数哪怕只有 1~2 个
 * （相邻虚拟页是同一页签）也靠它错开，不会共享状态。
 */
private const val SCROLL_SLOTS = 8

/** 虚拟页码 → 状态槽位 */
private fun slotFor(page: Int): Int = Math.floorMod(page, SCROLL_SLOTS)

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
    val n = tabs.size

    // 起步页码对齐到 n 的整数倍，保证 realIndex(initialPage) 正好落在 vm.tab 上。
    // 页数固定（PAGER_LOOP_PAGES），改页签数量不会让当前页码越界。
    val alignedStart = PAGER_LOOP_START - Math.floorMod(PAGER_LOOP_START, n)
    val pagerState = rememberPagerState(
        initialPage = alignedStart + tabs.indexOf(vm.tab).coerceAtLeast(0)
    ) { PAGER_LOOP_PAGES }

    /**
     * 指示器用的「当前是第几页」——**必须读 pager 自己**。
     *
     * 早先读的是 vm.tab，而 vm.tab 要等页面停稳才回写（见下面 settledPage 那条），
     * 于是手指滑过半页、页面都换好了，上面那段切换栏还停在原处，
     * 松手才"啪"地跳一下 —— 就是那个慢半拍。
     */
    val liveIndex by remember { derivedStateOf { realIndex(pagerState.currentPage, vm.pagerTabs.size) } }
    /** 当前停在哪一个页签：表头 / 滚动条 / 自愈都按它分流，而不是按死下标。 */
    val liveTab = tabs.getOrElse(liveIndex) { LibraryTab.SONGS }

    // 滚动状态 hoist 到分页器外面：表头的「回到顶部」、右侧快速滚动条、卡死自愈
    // 都要操作/观察**当前这一页**的列表，状态放在页面内部就拿不到。
    //
    // ⚠️ 状态**必须留在组合里**，不能挂到 ViewModel 上常驻（试过，见
    // `SonanceViewModel.readLibraryScroll` 的注释：会导致纵向滚动偶发彻底失效）。
    // 跨"进出设置页 / 冷启动"的位置靠 Prefs 里的"下标 + 偏移"恢复。
    val savedScroll = remember { vm.readLibraryScroll() }

    // 「列表卡死」的兜底自愈开关：见下面 healConnection 的说明。
    var healEpoch by remember { mutableIntStateOf(0) }

    // 每个页签上次离开时的位置：**下标 + 偏移**。状态对象按虚拟页池化，
    // 绕一圈回来是另一份状态，所以位置按页签单独记一份。页签数变了就重建。
    val scrollSave = remember(n) {
        Array(n) { i -> savedScroll.getOrElse(i) { 0 to 0 } }
    }

    val gridMode by rememberUpdatedState(vm.viewMode == ViewMode.GRID)
    /** 网格类页签：歌单 / 专辑 / 艺术家 / 文件夹，以及「全部歌曲」的网格视图。 */
    fun isGridTab(t: LibraryTab): Boolean =
        t == LibraryTab.PLAYLISTS || t == LibraryTab.ALBUMS ||
            t == LibraryTab.ARTISTS || t == LibraryTab.FOLDERS ||
            (t == LibraryTab.SONGS && gridMode)

    // 列表状态池（全部·列表视图 / 最近 / 收藏）。为什么不是几页几份，见 SCROLL_SLOTS。
    val slotStates = remember(healEpoch, n) {
        List(SCROLL_SLOTS) { slot ->
            // 首屏就用上次的位置建，省掉"先显示第一首再跳走"的闪一下
            val (idx, off) = scrollSave[realIndex(slot, n)]
            LazyListState(
                firstVisibleItemIndex = idx.coerceAtLeast(0),
                firstVisibleItemScrollOffset = off
            )
        }
    }
    // 各个回调（回到顶部、滚动条跳转、自愈探针）都是**延迟执行**的，捕获
    // 状态列表本身会在自愈换掉那一批之后还指向旧的 —— 走 UpdatedState 拿最新。
    val slotStatesNow by rememberUpdatedState(slotStates)
    // 网格状态池（歌单 / 专辑 / 艺术家 / 文件夹 / 全部·网格视图）：同样按虚拟页池化，
    // 取代原来「歌单一份 + 全部网格单独一份」，任何页签数（哪怕 1~2 个）都不会共享状态。
    val gridStates = remember(healEpoch, n) {
        List(SCROLL_SLOTS) { slot ->
            val (idx, off) = scrollSave[realIndex(slot, n)]
            LazyGridState(
                firstVisibleItemIndex = idx.coerceAtLeast(0),
                firstVisibleItemScrollOffset = off
            )
        }
    }
    val gridStatesNow by rememberUpdatedState(gridStates)
    val scope = rememberCoroutineScope()

    // 离开本屏（进设置、进详情页、退出）时把位置写进 Prefs，下次进来/冷启动接着用。
    // 正在看的这一页还没走 onDispose，所以要现取一次补进去。
    DisposableEffect(Unit) {
        onDispose {
            val out = scrollSave.toMutableList()
            val slot = slotFor(pagerState.currentPage)
            out[liveIndex] = if (isGridTab(liveTab)) {
                val g = gridStatesNow[slot]
                g.firstVisibleItemIndex to g.firstVisibleItemScrollOffset
            } else {
                val st = slotStatesNow[slot]
                st.firstVisibleItemIndex to st.firstVisibleItemScrollOffset
            }
            vm.saveLibraryScroll(out)
        }
    }

    // 读的是**调用那一刻**的页码 / 页签 / 视图模式，所以这个 lambda 不用跟着重组换实例 ——
    // 表头的 pointerInput 也就不会因为换实例而反复重启手势检测。
    val pageNow by rememberUpdatedState(liveIndex)
    val tabNow by rememberUpdatedState(liveTab)
    val jumpToTop: () -> Unit = remember(scope) {
        {
            scope.launch {
                val slot = slotFor(pagerState.currentPage)
                if (isGridTab(tabNow)) gridStatesNow[slot].animateScrollToItem(0)
                else slotStatesNow[slot].animateScrollToItem(0)
            }
        }
    }

    /** 当前页是不是停在顶部（决定右下角那个「回到顶部」出不出来） */
    val atTop by remember {
        derivedStateOf {
            // 直接读 vm.pagerTabs / currentPage（都是快照状态），不能捕获重组期的临时 val
            val curTabs = vm.pagerTabs
            val curTab = curTabs.getOrElse(realIndex(pagerState.currentPage, curTabs.size)) { LibraryTab.SONGS }
            val slot = slotFor(pagerState.currentPage)
            if (isGridTab(curTab)) {
                val g = gridStatesNow[slot]
                g.firstVisibleItemIndex == 0 && g.firstVisibleItemScrollOffset == 0
            } else {
                val st = slotStatesNow[slot]
                st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset == 0
            }
        }
    }

    // 外部改 tab（视图弹层、侧栏、搜索跳转）或页签集合变化 → 滚到**最近**的那一页。
    // 循环之后同一个页签对应上千个页码，随便挑一个会让页面绕一大圈。
    LaunchedEffect(vm.tab, tabs) {
        val idx = tabs.indexOf(vm.tab)
        if (idx < 0) return@LaunchedEffect
        val cur = pagerState.currentPage
        val base = cur - Math.floorMod(cur, n)
        val target = listOf(base + idx - n, base + idx, base + idx + n)
            .minByOrNull { kotlin.math.abs(it - cur) } ?: return@LaunchedEffect
        if (target != cur) {
            pagerState.animateScrollToPage(
                page = target,
                animationSpec = tween(durationMillis = 280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
            )
        }
    }
    // 滑动落定 → 回写 tab。用 settledPage 而不是 currentPage：
    // 后者在拖拽过程中就变，会让顶栏标题在手指还没松时就来回跳。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            // 在协程里现读 vm.pagerTabs：页签集合可能被用户改过，不能用组合期捕获的旧值
            val curTabs = vm.pagerTabs
            curTabs.getOrNull(realIndex(page, curTabs.size))?.let { tab ->
                // 滑动切页不触发「滚到正在播放」——那会把用户在全部歌曲里的位置重置
                if (vm.tab != tab) vm.selectTab(tab)
            }
        }
    }
    // 横滑期间**暂停封面解码**。
    //
    // 这是滑动卡顿的主因：切页瞬间两侧页面同时布局、同时发现自己"可见"，
    // 几十张封面的解码请求一起进队列，UI 线程等的就是这一批。
    // 列表自己的滚动也写了同一个开关（见 SongList），两者不会同时为真，
    // 谁先结束谁把它放回去 —— 暂停只是延后，不会丢请求。
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }
            .collect { swiping -> ArtworkLoader.paused = swiping }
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

    // 右侧字母轨道只服务「全部歌曲」列表视图；其它页签 useLetters 会是 false。
    val useLetters = letterRailEnabled(vm, isAllSongs = liveTab == LibraryTab.SONGS)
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
            val cnt = tabCountState.value.coerceAtLeast(1)
            Math.floorMod(pagerState.currentPage, cnt).toFloat() + pagerState.currentPageOffsetFraction
        }
    }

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
                top = if (dense) 4.dp else 8.dp
            ),
            leading = { m ->
                if (vm.searchQuery.isNotBlank()) {
                    // 搜索时让位给结果统计；不同页签统计各自的口径
                    val q = vm.searchQuery
                    Text(
                        text = when (liveTab) {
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
                        selected = liveIndex,
                        onSelect = { idx -> tabs.getOrNull(idx)?.let(vm::selectTab) },
                        modifier = m,
                        pagePositionProvider = pagePositionProvider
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

        PageDots(count = tabs.size, selected = liveIndex, pagePositionProvider = pagePositionProvider)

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
            // ★ 「列表卡死」自愈探针
            //
            // 偶发过的现象：某一页列表**纵向彻底滑不动**（横向翻页、点浮窗都正常），
            // 过一会或者重进页面才好。这说明 LazyColumn 的滚动链路本身哑了 ——
            // 手指的位移送到了，列表一个像素都没吃。
            //
            // 这个连接挂在列表**外面**只做观察，判定用两道关：
            //  ① 竖直方向有明显剩余位移，而列表自己报告"我本来还能往这边滚"；
            //  ② 连续几个事件下来，列表的**位置一个字都没变**。
            // 两道都过 → 把列表节点重挂一次（healEpoch++），并按记录的可见位置
            // 重建状态池，用户看到的就是"卡一下又好了"，位置不丢。
            // 比"卡死到重启应用"强得多。
            //
            // 只加一道关不够准：惯性滚动收尾那一两帧、或者在列表首尾继续用力拖，
            // 都会出现"有剩余位移但没滚"，光看 ① 会误判 —— 误判会让列表白跳一下，
            // 比卡住还烦。加上 ② 之后，只有真的"动了但没动"才触发。
            val onGridPage = isGridTab(liveTab)
            val probeState = rememberUpdatedState<(Float) -> Boolean> { availY ->
                val slot = slotFor(pagerState.currentPage)
                if (availY > 0f) {
                    if (onGridPage) gridStatesNow[slot].canScrollBackward
                    else slotStatesNow[slot].canScrollBackward
                } else {
                    if (onGridPage) gridStatesNow[slot].canScrollForward
                    else slotStatesNow[slot].canScrollForward
                }
            }
            /** 当前列表位置的指纹：下标 × 大质数 + 偏移，两条一起变才算动过 */
            val posState = rememberUpdatedState {
                val slot = slotFor(pagerState.currentPage)
                if (onGridPage) {
                    val g = gridStatesNow[slot]
                    g.firstVisibleItemIndex * 1_000_003 + g.firstVisibleItemScrollOffset
                } else {
                    val st = slotStatesNow[slot]
                    st.firstVisibleItemIndex * 1_000_003 + st.firstVisibleItemScrollOffset
                }
            }
            val healAction = rememberUpdatedState {
                // 自愈前补记一下当前页的位置：其它页签在离开时已经存进 scrollSave 了，
                // 正在看的这一页还没走 onDispose，这里先落一次，重建后按它还原。
                val slot = slotFor(pagerState.currentPage)
                scrollSave[liveIndex] = if (onGridPage) {
                    val g = gridStatesNow[slot]
                    g.firstVisibleItemIndex to g.firstVisibleItemScrollOffset
                } else {
                    val st = slotStatesNow[slot]
                    st.firstVisibleItemIndex to st.firstVisibleItemScrollOffset
                }
                healEpoch++
            }
            val healConnection = remember {
                object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                    private var misses = 0
                    private var lastPos = Int.MIN_VALUE
                    private var lastHealAt = 0L

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: androidx.compose.ui.input.nestedscroll.NestedScrollSource
                    ): Offset {
                        val vertical = kotlin.math.abs(available.y) >= kotlin.math.abs(available.x)
                        if (kotlin.math.abs(available.y) < 1.5f || !vertical) {
                            misses = 0
                            lastPos = Int.MIN_VALUE
                            return Offset.Zero
                        }
                        if (!probeState.value(available.y)) {
                            misses = 0
                            lastPos = Int.MIN_VALUE
                            return Offset.Zero
                        }
                        val pos = posState.value()
                        if (pos == lastPos) misses++ else {
                            misses = 0
                            lastPos = pos
                        }
                        // 自愈后 2 秒内不再触发：真要还没好，也让用户先滑两下看看，
                        // 免得连续重建把界面抖成一团。
                        val now = android.os.SystemClock.uptimeMillis()
                        if (misses >= 4 && now - lastHealAt > 2_000L) {
                            misses = 0
                            lastPos = Int.MIN_VALUE
                            lastHealAt = now
                            healAction.value()
                        }
                        return Offset.Zero
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxSize()
                    .nestedScroll(healConnection)
            ) {
            key(healEpoch) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
                // 多选态下不允许横滑换页：勾选状态是按列表页维护的，换页会让数量和目标对不上
                userScrollEnabled = !vm.selectionMode,
                beyondViewportPageCount = 1
            ) { page ->
                // 本虚拟页对应的页签 + 池化滚动状态（见 SCROLL_SLOTS 的注释）
                val idx = realIndex(page, n)
                val tab = tabs.getOrElse(idx) { LibraryTab.SONGS }
                val grid = isGridTab(tab)
                val pageListState = slotStatesNow[slotFor(page)]
                val pageGridState = gridStatesNow[slotFor(page)]
                //
                // 位置**按页签**存取，不跟着状态对象走：状态是池化的，同一个页签
                // 在不同虚拟页上拿到的是不同对象，位置存在对象里就会串。
                // key 含 idx / grid：翻页回来、自愈重建、全部歌曲切列表↔网格、
                // 页签集合变化，都靠它们把"停在第几首"接上。
                LaunchedEffect(page, idx, grid) {
                    val (si, so) = scrollSave[idx]
                    if (si != 0 || so != 0) {
                        if (grid) pageGridState.scrollToItem(si, so)
                        else pageListState.scrollToItem(si, so)
                    }
                }
                DisposableEffect(page, idx, grid) {
                    onDispose {
                        scrollSave[idx] = if (grid) {
                            pageGridState.firstVisibleItemIndex to pageGridState.firstVisibleItemScrollOffset
                        } else {
                            pageListState.firstVisibleItemIndex to pageListState.firstVisibleItemScrollOffset
                        }
                    }
                }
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
                                        end = if (useLetters) 30.dp else 16.dp,
                                        top = 0.dp,
                                        bottom = if (dense) 2.dp else 4.dp
                                    ),
                                    onRemoveFromLibrary = removeSong,
                                    reportCurrentVisibility = idx == liveIndex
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
                                        reportCurrentVisibility = idx == liveIndex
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
                                reportCurrentVisibility = idx == liveIndex
                            )
                        }
                    }

                    LibraryTab.PLAYLISTS -> UserPlaylistsScreen(
                        vm = vm,
                        playerState = playerState,
                        gridState = pageGridState
                    )

                    // 浏览类视图：共享表头已接管搜索/排序/切换栏，这里只画内容（showHeader=false），
                    // 网格状态用池化的那一份，外部「回到顶部」/ 自愈才能操作到它。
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

            // 右侧快速滚动条（取代原来的「回到顶部」圆钮）。
            //
            // 滑块长度 = 可见比例，拖动即可快速跳转；按住时变粗变亮。
            // 同样是**独立组件**：它每帧读滚动位置，放在主函数体里会让整页每帧重组。
            val barOnGrid = liveTab == LibraryTab.SONGS && vm.viewMode == ViewMode.GRID
            val barSlot = slotFor(pagerState.currentPage)
            val barState = slotStatesNow[barSlot]
            val barGridState = gridStatesNow[barSlot]
            val railModifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(
                    end = 2.dp,
                    bottom = com.sonance.player.ui.components.LocalBottomOverlayReserve.current
                )
            if (useLetters) {
                LetterIndexBar(
                    sections = letterSections,
                    firstIndex = { barState.firstVisibleItemIndex },
                    hapticEnabled = vm.scrollHaptic,
                    onSeek = { index -> scope.launch { barState.scrollToItem(index) } },
                    modifier = railModifier
                )
            } else if (liveTab.isSongListTab) {
                // 歌单 / 专辑 / 艺术家 / 文件夹是网格、没有歌曲滚动状态，不画快速滚动条（否则是条死轨）
                FastScrollBar(
                    itemCount = { if (barOnGrid) vm.albums.size else currentList.size },
                    visibleCount = {
                        if (barOnGrid) barGridState.layoutInfo.visibleItemsInfo.size
                        else barState.layoutInfo.visibleItemsInfo.size
                    },
                    firstIndex = {
                        if (barOnGrid) barGridState.firstVisibleItemIndex
                        else barState.firstVisibleItemIndex
                    },
                    hapticEnabled = vm.scrollHaptic,
                    onSeek = { index ->
                        scope.launch {
                            if (barOnGrid) barGridState.scrollToItem(index)
                            else barState.scrollToItem(index)
                        }
                    },
                    modifier = railModifier
                )
            }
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

    val ratio = (visible.toFloat() / total).coerceIn(0.08f, 1f)
    val progress = (firstIndex().toFloat() / (total - visible).coerceAtLeast(1)).coerceIn(0f, 1f)

    var trackPx by remember { mutableIntStateOf(1) }
    var dragging by remember { mutableStateOf(false) }

    // 触觉反馈：按"跨过多少行"节流，而不是每帧都震 ——
    // 每帧震会连成一片嗡嗡声，反而分不清拖动距离。
    // 步长按列表长度自适应：长曲库 1262 首时约每 15 行一下，短列表则更密。
    val haptics = LocalHapticFeedback.current
    var lastTickIndex by remember(total) { mutableIntStateOf(-1) }
    val hapticStep = (total / 80).coerceAtLeast(3)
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
        val thumbPx = trackPx * ratio
        val span = (trackPx - thumbPx).coerceAtLeast(1f)
        val p = ((y - thumbPx / 2f) / span).coerceIn(0f, 1f)
        val target = (p * (total - visible)).roundToInt()
        onSeek(target)

        // 跨过 hapticStep 行才震一次；第一次按下（lastTickIndex < 0）也给一下，
        // 让"抓住滑块了"这个动作有确认感
        if (hapticEnabled) {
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
            .pointerInput(total, ratio) {
                detectVerticalDragGestures(
                    onDragStart = { o ->
                        dragging = true
                        lastTickIndex = -1
                        seekAt(o.y)
                    },
                    onDragEnd = {
                        dragging = false
                        lastTickIndex = -1
                    },
                    onDragCancel = {
                        dragging = false
                        lastTickIndex = -1
                    }
                ) { change, _ -> seekAt(change.position.y) }
            }
            .pointerInput(total, ratio) {
                detectTapGestures { o -> seekAt(o.y) }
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
        // 滑块：高度按可见比例，位置按进度
        Box(
            Modifier
                .width(barW)
                .fillMaxHeight(ratio)
                .offset {
                    val thumbPx = trackPx * ratio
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
                detectVerticalDragGestures(
                    onDragStart = { o ->
                        pressed = true
                        lastPicked = null
                        seekAt(o.y)
                    },
                    onDragEnd = { pressed = false },
                    onDragCancel = { pressed = false }
                ) { change, _ -> seekAt(change.position.y) }
            }
            .pointerInput(sections, trackPx) {
                detectTapGestures { o -> seekAt(o.y) }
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
    pagePositionProvider: (() -> Float)? = null
) {
    val skin = LocalSkin.current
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
            val on = i == selected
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
                    fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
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
