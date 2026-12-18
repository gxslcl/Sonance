package com.sonance.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.formatSize
import com.sonance.player.data.webdav.WebDavAudioFile
import com.sonance.player.data.webdav.WebDavClient
import com.sonance.player.data.webdav.WebDavFolder
import com.sonance.player.data.webdav.WebDavPlayMode
import com.sonance.player.data.webdav.WebDavServer
import com.sonance.player.data.webdav.WebDavTestResult
import com.sonance.player.data.webdav.normalizeWebDavPath
import com.sonance.player.playback.OnlineStreamCache
import com.sonance.player.ui.components.LocalBottomOverlayReserve
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.sheets.LiveEqualizerMiniBars
import com.sonance.player.ui.sheets.rememberEqStudioClock
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.Skin
import com.sonance.player.ui.theme.solidSurface
import kotlinx.coroutines.launch
import java.util.UUID

private data class WebDavPreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val defaultName: String,
    val defaultUrl: String,
    val defaultRoot: String,
    val defaultUser: String
)

private val WEBDAV_PRESETS = listOf(
    WebDavPreset("alist", "Alist / OpenList", "聚合多网盘 · https://域名/dav", "我的 Alist 音乐库", "https://example.com/dav", "/音乐", ""),
    WebDavPreset("jianguo", "坚果云 Nutstore", "稳定 HTTPS · 支持应用授权码", "坚果云音乐", "https://dav.jianguoyun.com/dav", "/Music", ""),
    WebDavPreset("synology", "群晖 Synology NAS", "标准 5006 端口 · 私有无损母带库", "群晖 NAS 曲库", "https://nas.example.com:5006", "/music", ""),
    WebDavPreset("fnos", "飞牛 fnOS / 极空间", "家用 NAS 局域网与公网直连", "飞牛 fnOS 音乐", "https://fnos.example.com:5006", "/Music", ""),
    WebDavPreset("custom", "自定义", "任意标准 WebDAV 服务地址", "", "https://", "/", "")
)

private fun wdAccent2(skin: Skin): Color =
    lerp(skin.accent, if (skin.isLight) Color(0xFFE38646) else Color(0xFFFFC178), 0.42f)

private fun wdGlassBg(skin: Skin, strong: Boolean = false): Color = when {
    skin.immersive && skin.isLight -> Color.White.copy(alpha = if (strong) 0.88f else 0.76f)
    skin.immersive -> Color(0xFF10141C).copy(alpha = if (strong) 0.74f else 0.56f)
    skin.isLight -> Color.White.copy(alpha = if (strong) 0.96f else 0.86f)
    else -> skin.surface.copy(alpha = if (strong) 0.90f else 0.74f)
}

private fun wdGlassBorder(skin: Skin, highlighted: Boolean = false): Color = when {
    highlighted -> skin.accent.copy(alpha = if (skin.isLight) 0.36f else 0.42f)
    skin.isLight -> Color(0xFF14201C).copy(alpha = 0.075f)
    else -> Color.White.copy(alpha = 0.095f)
}

private fun wdHairline(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.068f) else Color.White.copy(alpha = 0.072f)

private fun wdSoftFill(skin: Skin): Color =
    if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.052f) else Color.White.copy(alpha = 0.068f)

/**
 * WebDAV 云盘音乐高定浏览与管理页。
 * 视觉体系对齐「设置页视觉中枢 · 音效工作室丝绸声光 · 听歌统计声迹年鉴」：
 * - 无框大字多服务器切换（指示条居中）+ 轻盈圆搜/添加按钮；
 * - 丝绸声光主舞台 Hero 卡（动态 4 柱微频谱缓存徽章 + 精密三列指标）；
 * - 去重框统一琉璃分组容器 + 0.65dp 发丝分割线；
 * - 沉浸式底部抽屉配置页（密码默认隐藏 + Keystore AES-256-GCM 加密存储）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebDavHubScreen(
    vm: SonanceViewModel,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val bottomReserve = LocalBottomOverlayReserve.current
    val playerState by vm.player.state.collectAsStateWithLifecycle()
    val studioClock = rememberEqStudioClock(enabled = true)

    var editingServer by remember { mutableStateOf<WebDavServer?>(null) }
    var showServerEditor by remember { mutableStateOf(false) }
    var showCacheDialog by remember { mutableStateOf(false) }
    var cacheSizeBytes by remember { mutableStateOf(0L) }
    var searchOpen by remember { mutableStateOf(false) }
    var filterQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        vm.ensureWebDavLoaded()
    }

    LaunchedEffect(showCacheDialog, vm.webDavCacheRev, vm.webDavSelectedServer?.id) {
        cacheSizeBytes = WebDavClient.getCacheSizeBytes(context)
    }

    LaunchedEffect(vm.webDavSelectedServer?.id, vm.webDavBrowseStack.lastOrNull()?.path) {
        filterQuery = ""
    }

    BackHandler(enabled = searchOpen && filterQuery.isNotBlank()) {
        filterQuery = ""
    }
    BackHandler(enabled = vm.webDavBrowseStack.size > 1 && !(searchOpen && filterQuery.isNotBlank())) {
        vm.navigateUpWebDav()
    }

    val activeServer = vm.webDavSelectedServer
    val accent2 = wdAccent2(skin)

    Column(modifier = modifier.fillMaxSize()) {
        // 1) 无框大字多盘切换顶栏（指示条精准居中对齐）
        WebDavFramelessTopBar(
            servers = vm.webDavServers,
            selectedId = activeServer?.id,
            searchOpen = searchOpen,
            hasServers = vm.webDavServers.isNotEmpty(),
            onSelectServer = { vm.selectWebDavServer(it) },
            onToggleSearch = {
                searchOpen = !searchOpen
                if (!searchOpen) filterQuery = ""
            },
            onAddServer = {
                editingServer = null
                showServerEditor = true
            }
        )

        // 可折叠目录内轻盈搜索条
        AnimatedVisibility(
            visible = searchOpen && activeServer != null,
            enter = expandVertically(tween(200)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(120))
        ) {
            WebDavInlineFilterBar(
                query = filterQuery,
                onQueryChange = { filterQuery = it },
                onClear = { filterQuery = "" },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 10.dp)
            )
        }

        if (vm.webDavServers.isEmpty() || activeServer == null) {
            WebDavEmptyGuideStage(
                bottomReserve = bottomReserve,
                onAddWithPreset = { preset ->
                    editingServer = WebDavServer(
                        id = "",
                        name = preset.defaultName,
                        serverUrl = preset.defaultUrl,
                        rootPath = preset.defaultRoot,
                        username = preset.defaultUser,
                        password = ""
                    )
                    showServerEditor = true
                },
                onAddCustom = {
                    editingServer = null
                    showServerEditor = true
                }
            )
        } else {
            val trimmedFilter = filterQuery.trim().lowercase()
            val folders = remember(vm.webDavEntries, trimmedFilter) {
                vm.webDavEntries.filterIsInstance<WebDavFolder>().filter {
                    trimmedFilter.isEmpty() || it.name.lowercase().contains(trimmedFilter)
                }
            }
            val audios = remember(vm.webDavEntries, trimmedFilter) {
                vm.webDavEntries.filterIsInstance<WebDavAudioFile>().filter {
                    trimmedFilter.isEmpty() ||
                        it.title.lowercase().contains(trimmedFilter) ||
                        it.artist.lowercase().contains(trimmedFilter) ||
                        it.name.lowercase().contains(trimmedFilter)
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 2.dp,
                    bottom = 24.dp + bottomReserve
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 2) 丝绸声光主舞台 Hero 卡
                item(key = "wd_hero_stage") {
                    val curCrumb = vm.webDavBrowseStack.lastOrNull()?.label ?: "根目录"
                    val displayFolder = if (curCrumb == "根目录") {
                        activeServer.normalizedRootPath.trim('/').ifEmpty { activeServer.name }
                    } else curCrumb
                    WebDavHeroStageCard(
                        server = activeServer,
                        displayFolder = displayFolder,
                        folderCount = folders.size,
                        audioCount = audios.size,
                        cacheSizeBytes = cacheSizeBytes,
                        clock = studioClock,
                        onEditServer = {
                            editingServer = activeServer
                            showServerEditor = true
                        },
                        onOpenCache = { showCacheDialog = true }
                    )
                }

                // 下载缓存进度条（仅在完整缓存模式下下载中显示）
                vm.webDavDownloadingTitle?.let { title ->
                    item(key = "wd_download_banner") {
                        val shape = RoundedCornerShape(18.dp)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .background(skin.accent.copy(alpha = if (skin.isLight) 0.10f else 0.14f))
                                .border(0.75.dp, wdGlassBorder(skin, highlighted = true), shape)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "正在缓存 · $title",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = skin.accent,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${(vm.webDavDownloadProgress * 100).toInt().coerceIn(0, 100)}%",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = skin.accent
                                )
                            }
                            LinearProgressIndicator(
                                progress = { vm.webDavDownloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.5.dp)
                                    .clip(CircleShape),
                                color = skin.accent,
                                trackColor = skin.text.copy(alpha = 0.12f)
                            )
                        }
                    }
                }

                // 3) 纤细面包屑 + 轻盈操作胶囊
                item(key = "wd_nav_and_actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (vm.webDavBrowseStack.size > 1) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(wdSoftFill(skin))
                                        .border(0.65.dp, wdGlassBorder(skin), CircleShape)
                                        .clickable { vm.navigateUpWebDav() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = SonanceIcons.ArrowLeft,
                                        contentDescription = "返回上级",
                                        tint = skin.text,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                vm.webDavBrowseStack.forEachIndexed { idx, crumb ->
                                    val isLast = idx == vm.webDavBrowseStack.lastIndex
                                    if (idx > 0) Text("›", fontSize = 12.sp, color = skin.textMuted)
                                    Text(
                                        text = crumb.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (isLast) skin.accent else skin.textDim,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (isLast) skin.accent.copy(alpha = 0.13f) else wdSoftFill(skin))
                                            .clickable(enabled = !isLast) { vm.popWebDavBreadcrumb(idx) }
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 渐变主色播放胶囊
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        Brush.horizontalGradient(listOf(skin.accent, lerp(skin.accent, accent2, 0.25f)))
                                    )
                                    .clickable { vm.playAllWebDavFolderTracks() }
                                    .padding(horizontal = 15.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = SonanceIcons.Play,
                                    contentDescription = null,
                                    tint = skin.onAccent,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "播放本目录",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = skin.onAccent
                                )
                            }

                            WebDavSoftCapsule(
                                label = if (vm.webDavBrowseLoading) "刷新中…" else "刷新",
                                icon = if (vm.webDavBrowseLoading) null else SonanceIcons.Refresh,
                                onClick = { vm.refreshCurrentWebDavFolder() }
                            )
                            WebDavSoftCapsule(
                                label = "缓存管理",
                                icon = null,
                                onClick = { showCacheDialog = true }
                            )
                        }
                    }
                }

                // 错误提示
                vm.webDavError?.let { err ->
                    item(key = "wd_err") {
                        val errShape = RoundedCornerShape(16.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(errShape)
                                .background(skin.danger.copy(alpha = 0.11f))
                                .border(0.75.dp, skin.danger.copy(alpha = 0.30f), errShape)
                                .clickable { vm.refreshCurrentWebDavFolder() }
                                .padding(horizontal = 13.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(SonanceIcons.Info, null, tint = skin.danger, modifier = Modifier.size(15.dp))
                            Text(err, fontSize = 12.sp, color = skin.text, modifier = Modifier.weight(1f))
                            Text("重试", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = skin.accent)
                        }
                    }
                }

                // 加载态 / 空态
                if (vm.webDavBrowseLoading && vm.webDavEntries.isEmpty()) {
                    item(key = "wd_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    color = skin.accent,
                                    strokeWidth = 2.4.dp,
                                    modifier = Modifier.size(26.dp)
                                )
                                Text("正在读取云盘目录…", fontSize = 12.5.sp, color = skin.textDim)
                            }
                        }
                    }
                } else if (folders.isEmpty() && audios.isEmpty() && vm.webDavError == null) {
                    item(key = "wd_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(SonanceIcons.Cloud, null, tint = skin.textMuted, modifier = Modifier.size(34.dp))
                                Text(
                                    text = if (trimmedFilter.isNotEmpty()) "未匹配到「$filterQuery」" else "当前目录暂无文件夹或音频",
                                    fontSize = 13.sp,
                                    color = skin.textDim
                                )
                            }
                        }
                    }
                }

                // 4) 文件夹统一琉璃分组（零重框，0.65dp 发丝线）
                if (folders.isNotEmpty()) {
                    item(key = "wd_folders_group") {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            WebDavSectionEyebrow(title = "云盘目录", trailing = "${folders.size} 个文件夹")
                            val groupShape = RoundedCornerShape(22.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(groupShape)
                                    .background(wdGlassBg(skin))
                                    .border(0.75.dp, wdGlassBorder(skin), groupShape)
                            ) {
                                folders.forEachIndexed { idx, folder ->
                                    if (idx > 0) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = 64.dp, end = 14.dp)
                                                .height(0.65.dp)
                                                .background(wdHairline(skin))
                                        )
                                    }
                                    WebDavFolderHairlineRow(
                                        folder = folder,
                                        accent2 = accent2,
                                        onClick = { vm.openWebDavFolder(folder) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 5) 曲目统一琉璃分组（播放态翡翠极光 + 动态微频谱）
                if (audios.isNotEmpty()) {
                    item(key = "wd_audios_group") {
                        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            WebDavSectionEyebrow(title = "云端曲目", trailing = "${audios.size} 首")
                            val groupShape = RoundedCornerShape(22.dp)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(groupShape)
                                    .background(wdGlassBg(skin))
                                    .border(0.75.dp, wdGlassBorder(skin), groupShape)
                            ) {
                                audios.forEachIndexed { idx, file ->
                                    if (idx > 0) {
                                        Box(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(start = 64.dp, end = 14.dp)
                                                .height(0.65.dp)
                                                .background(wdHairline(skin))
                                        )
                                    }
                                    val remoteId = "${activeServer.id}${file.path}"
                                    val songId = vm.webDavSongIdFor(activeServer, file)
                                    val isCurrent = playerState.hasItem && playerState.mediaId == songId
                                    val cachedLocally = remember(activeServer.id, file.path, vm.webDavCacheRev) {
                                        WebDavClient.isAudioCachedLocally(context, activeServer.id, file.path, file.ext) ||
                                            OnlineStreamCache.isFullyCached(OnlineStreamCache.cacheKeyFor("webdav", remoteId))
                                    }
                                    WebDavAudioHairlineRow(
                                        file = file,
                                        isCurrent = isCurrent,
                                        isPlaying = isCurrent && playerState.isPlaying,
                                        cachedLocally = cachedLocally,
                                        accent2 = accent2,
                                        clock = studioClock,
                                        onClick = { vm.playWebDavAudioFile(file) },
                                        onPlayNext = { vm.enqueueWebDavAudioFile(file) },
                                        onPrecache = { vm.precacheWebDavAudioFile(file) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // 底部抽屉式加密配置页
    if (showServerEditor) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showServerEditor = false },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = skin.surface.solidSurface(),
            scrimColor = Color.Black.copy(alpha = 0.56f),
            dragHandle = null
        ) {
            WebDavServerEditorSheet(
                initial = editingServer,
                onDismiss = { showServerEditor = false },
                onTest = { candidate -> vm.testWebDavServer(candidate) },
                onSave = { server ->
                    vm.saveWebDavServer(server)
                    showServerEditor = false
                },
                onDelete = editingServer?.takeIf { it.id.isNotBlank() }?.let { existing ->
                    {
                        vm.deleteWebDavServer(existing.id)
                        showServerEditor = false
                    }
                }
            )
        }
    }

    if (showCacheDialog) {
        AlertDialog(
            onDismissRequest = { showCacheDialog = false },
            containerColor = skin.surface.solidSurface(),
            title = { Text("WebDAV 本地缓存", fontWeight = FontWeight.Bold, color = skin.text) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "当前完整音频缓存占用：${formatSize(cacheSizeBytes)}",
                        fontSize = 13.5.sp,
                        color = skin.text
                    )
                    Text(
                        text = "缓存上限 512 MB，超出时按最近使用自动淘汰。清理缓存不会影响已保存的云盘账号配置。",
                        fontSize = 12.sp,
                        color = skin.textDim
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.clearWebDavAudioCache()
                        showCacheDialog = false
                    }
                ) {
                    Text("清空缓存", color = skin.danger, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCacheDialog = false }) {
                    Text("关闭", color = skin.textDim)
                }
            }
        )
    }
}

@Composable
private fun WebDavFramelessTopBar(
    servers: List<WebDavServer>,
    selectedId: String?,
    searchOpen: Boolean,
    hasServers: Boolean,
    onSelectServer: (WebDavServer) -> Unit,
    onToggleSearch: () -> Unit,
    onAddServer: () -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = wdAccent2(skin)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            if (servers.isEmpty()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "云盘音乐",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.text,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .width(20.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(listOf(skin.accent, accent2)))
                    )
                }
            } else {
                servers.forEach { server ->
                    val active = server.id == selectedId
                    val indW by animateDpAsState(
                        targetValue = if (active) 20.dp else 0.dp,
                        animationSpec = tween(220),
                        label = "wdServerTabInd"
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelectServer(server) }
                    ) {
                        Text(
                            text = server.name,
                            fontSize = if (active) 20.sp else 15.sp,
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
        }

        if (hasServers) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (searchOpen) skin.accentGlow else wdSoftFill(skin))
                    .border(0.75.dp, wdGlassBorder(skin, highlighted = searchOpen), CircleShape)
                    .clickable(onClick = onToggleSearch),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (searchOpen) SonanceIcons.Close else SonanceIcons.Search,
                    contentDescription = if (searchOpen) "收起筛选" else "筛选当前目录",
                    tint = if (searchOpen) skin.accent else skin.text,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.18f))
                .border(0.75.dp, wdGlassBorder(skin, highlighted = true), CircleShape)
                .clickable(onClick = onAddServer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SonanceIcons.Plus,
                contentDescription = "添加 WebDAV 云盘",
                tint = skin.accent,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun WebDavInlineFilterBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(wdGlassBg(skin))
            .border(0.75.dp, wdGlassBorder(skin, highlighted = query.isNotBlank()), shape)
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(SonanceIcons.Search, null, tint = skin.textMuted, modifier = Modifier.size(15.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text("筛选当前目录的文件夹或歌曲…", fontSize = 12.5.sp, color = skin.textMuted)
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(color = skin.text, fontSize = 13.sp),
                cursorBrush = SolidColor(skin.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                imageVector = SonanceIcons.Close,
                contentDescription = "清空",
                tint = skin.textMuted,
                modifier = Modifier
                    .size(15.dp)
                    .clickable(onClick = onClear)
            )
        }
    }
}

@Composable
private fun WebDavHeroStageCard(
    server: WebDavServer,
    displayFolder: String,
    folderCount: Int,
    audioCount: Int,
    cacheSizeBytes: Long,
    clock: androidx.compose.runtime.State<Float>,
    onEditServer: () -> Unit,
    onOpenCache: () -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = wdAccent2(skin)
    val shape = RoundedCornerShape(24.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(wdGlassBg(skin))
            .drawBehind {
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.20f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.92f, size.height * 0.12f),
                        radius = size.minDimension * 1.1f
                    ),
                    radius = size.minDimension * 1.1f,
                    center = Offset(size.width * 0.92f, size.height * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to accent2.copy(alpha = if (skin.isLight) 0.10f else 0.13f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.10f, size.height * 0.94f),
                        radius = size.minDimension * 0.95f
                    ),
                    radius = size.minDimension * 0.95f,
                    center = Offset(size.width * 0.10f, size.height * 0.94f)
                )
            }
            .border(0.8.dp, wdGlassBorder(skin), shape)
            .padding(horizontal = 17.dp, vertical = 15.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (server.isHttps) skin.accent else accent2)
                )
                Text(
                    text = if (server.isHttps) "HTTPS 加密直连" else "局域网 HTTP 连接",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (server.isHttps) skin.accent else accent2
                )
            }
            Text(
                text = "配置 ›",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = skin.textDim,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onEditServer)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = displayFolder,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = "${server.playMode.label} · 自动匹配同目录 LRC",
                    fontSize = 11.5.sp,
                    color = skin.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(wdSoftFill(skin))
                    .border(0.7.dp, wdGlassBorder(skin), CircleShape)
                    .clickable(onClick = onOpenCache)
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
                    text = if (cacheSizeBytes > 0L) formatSize(cacheSizeBytes) else "云端缓存",
                    fontSize = 11.sp,
                    color = skin.textDim
                )
            }
        }

        Spacer(Modifier.height(13.dp))
        Box(Modifier.fillMaxWidth().height(0.65.dp).background(wdHairline(skin)))
        Spacer(Modifier.height(11.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            WebDavHeroMetric("$folderCount", "当前子目录", Modifier.weight(1f))
            WebDavHeroMetric("$audioCount 首", "受支持音频", Modifier.weight(1f))
            WebDavHeroMetric("AES-GCM", "本机加密库", Modifier.weight(1f))
        }
    }
}

@Composable
private fun WebDavHeroMetric(value: String, label: String, modifier: Modifier = Modifier) {
    val skin = LocalSkin.current
    Column(modifier = modifier) {
        Text(
            text = value,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            color = skin.text,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1
        )
        Text(
            text = label,
            fontSize = 10.5.sp,
            color = skin.textMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun WebDavSoftCapsule(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(wdSoftFill(skin))
            .border(0.7.dp, wdGlassBorder(skin), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = skin.textDim, modifier = Modifier.size(13.dp))
        }
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = skin.textDim)
    }
}

@Composable
private fun WebDavSectionEyebrow(title: String, trailing: String) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = skin.text)
        Text(trailing, fontSize = 11.sp, color = skin.textMuted)
    }
}

@Composable
private fun WebDavFolderHairlineRow(
    folder: WebDavFolder,
    accent2: Color,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            accent2.copy(alpha = if (skin.isLight) 0.22f else 0.20f),
                            accent2.copy(alpha = 0.06f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(SonanceIcons.Folder, null, tint = accent2, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = folder.name,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text("云盘文件夹", fontSize = 11.sp, color = skin.textMuted)
        }
        Text("›", fontSize = 16.sp, color = skin.textMuted)
    }
}

@Composable
private fun WebDavAudioHairlineRow(
    file: WebDavAudioFile,
    isCurrent: Boolean,
    isPlaying: Boolean,
    cachedLocally: Boolean,
    accent2: Color,
    clock: androidx.compose.runtime.State<Float>,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onPrecache: () -> Unit
) {
    val skin = LocalSkin.current
    var menuExpanded by remember { mutableStateOf(false) }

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
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            skin.accent.copy(alpha = if (isCurrent) 0.26f else 0.16f),
                            skin.accent.copy(alpha = 0.05f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) SonanceIcons.Pause else SonanceIcons.Music,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = file.title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (isCurrent) skin.accent else skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badgeBg = if (file.isHiResCandidate) accent2.copy(alpha = 0.16f) else wdSoftFill(skin)
                val badgeFg = if (file.isHiResCandidate) accent2 else skin.textDim
                Text(
                    text = file.ext,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(badgeBg)
                        .padding(horizontal = 5.5.dp, vertical = 1.dp)
                )
                Text(
                    text = buildString {
                        append(file.artist)
                        if (file.sizeBytes > 0L) append(" · ").append(formatSize(file.sizeBytes))
                    },
                    fontSize = 11.sp,
                    color = skin.textDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = if (cachedLocally) "● 已缓存" else "○ 云端",
                    fontSize = 10.sp,
                    color = if (cachedLocally) skin.accent else skin.textMuted
                )
            }
        }
        if (isCurrent && isPlaying) {
            LiveEqualizerMiniBars(
                clock = clock,
                color = skin.accent,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(width = 14.dp, height = 12.dp)
            )
        }
        Box {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { menuExpanded = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(SonanceIcons.MoreVertical, "更多", tint = skin.textMuted, modifier = Modifier.size(16.dp))
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("下一首播放") },
                    onClick = { menuExpanded = false; onPlayNext() }
                )
                DropdownMenuItem(
                    text = { Text(if (cachedLocally) "重新缓存到本地" else "立即缓存到本地") },
                    onClick = { menuExpanded = false; onPrecache() }
                )
            }
        }
    }
}

@Composable
private fun WebDavEmptyGuideStage(
    bottomReserve: androidx.compose.ui.unit.Dp,
    onAddWithPreset: (WebDavPreset) -> Unit,
    onAddCustom: () -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = wdAccent2(skin)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp + bottomReserve),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val heroShape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .background(wdGlassBg(skin))
                .drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            0f to skin.accent.copy(alpha = if (skin.isLight) 0.15f else 0.22f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.90f, size.height * 0.14f),
                            radius = size.minDimension * 1.15f
                        ),
                        radius = size.minDimension * 1.15f,
                        center = Offset(size.width * 0.90f, size.height * 0.14f)
                    )
                }
                .border(0.8.dp, wdGlassBorder(skin), heroShape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(skin.accent))
                    Text("端到端本机加密", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = skin.accent)
                }
                Text("RFC 4918", fontSize = 10.5.sp, color = skin.textMuted)
            }
            Text(
                text = "把私有 NAS 变成随身无损乐库",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text
            )
            Text(
                text = "无需第三方中转，直连你的 Alist、坚果云、群晖或飞牛 NAS。支持 FLAC / WAV / DSD 原声流式缓存与同目录 LRC 歌词，密码默认隐藏并采用本机 Keystore AES-256-GCM 加密保存。",
                fontSize = 12.5.sp,
                lineHeight = 19.sp,
                color = skin.textDim
            )
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(listOf(skin.accent, lerp(skin.accent, accent2, 0.25f))))
                    .clickable(onClick = onAddCustom)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(SonanceIcons.Plus, null, tint = skin.onAccent, modifier = Modifier.size(14.dp))
                Text("挂载我的云盘", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = skin.onAccent)
            }
        }

        WebDavSectionEyebrow(title = "快捷服务模板", trailing = "点选自动填充 ›")
        val groupShape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(groupShape)
                .background(wdGlassBg(skin))
                .border(0.75.dp, wdGlassBorder(skin), groupShape)
        ) {
            WEBDAV_PRESETS.filter { it.id != "custom" }.forEachIndexed { idx, preset ->
                if (idx > 0) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(start = 64.dp, end = 14.dp)
                            .height(0.65.dp)
                            .background(wdHairline(skin))
                    )
                }
                val tint = if (idx % 2 == 0) skin.accent else accent2
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAddWithPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(Brush.linearGradient(listOf(tint.copy(alpha = 0.22f), tint.copy(alpha = 0.06f)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(SonanceIcons.Cloud, null, tint = tint, modifier = Modifier.size(19.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(preset.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = skin.text)
                        Text(preset.subtitle, fontSize = 11.sp, color = skin.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("›", fontSize = 16.sp, color = skin.textMuted)
                }
            }
        }
    }
}

@Composable
private fun WebDavServerEditorSheet(
    initial: WebDavServer?,
    onDismiss: () -> Unit,
    onTest: suspend (WebDavServer) -> WebDavTestResult,
    onSave: (WebDavServer) -> Unit,
    onDelete: (() -> Unit)?
) {
    val skin = LocalSkin.current
    val accent2 = wdAccent2(skin)
    val scope = rememberCoroutineScope()

    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var serverUrl by remember(initial) { mutableStateOf(initial?.serverUrl?.ifBlank { "https://" } ?: "https://") }
    var rootPath by remember(initial) { mutableStateOf(initial?.rootPath?.ifBlank { "/" } ?: "/") }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf(initial?.password.orEmpty()) }
    var passwordVisible by remember { mutableStateOf(false) }
    var allowInsecureHttp by remember(initial) { mutableStateOf(initial?.allowInsecureHttp ?: false) }
    var playMode by remember(initial) { mutableStateOf(initial?.playMode ?: WebDavPlayMode.STREAM_CACHE) }

    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<WebDavTestResult?>(null) }

    fun buildCandidate(): WebDavServer {
        val cleanedUrl = serverUrl.trim()
        val fallbackName = runCatching { java.net.URL(cleanedUrl).host }.getOrNull().orEmpty().ifBlank { "WebDAV 云盘" }
        return WebDavServer(
            id = initial?.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString(),
            name = name.trim().ifEmpty { fallbackName },
            serverUrl = cleanedUrl,
            rootPath = normalizeWebDavPath(rootPath),
            username = username.trim(),
            password = password,
            allowInsecureHttp = allowInsecureHttp,
            playMode = playMode
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val glowH = (size.height * 0.34f).coerceAtLeast(160f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.08f else 0.12f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = glowH
                    ),
                    size = androidx.compose.ui.geometry.Size(size.width, glowH)
                )
            }
            .navigationBarsPadding()
    ) {
        // 顶部柔和拖条
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .width(38.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(skin.textMuted.copy(alpha = 0.36f))
            )
        }

        // 标题行
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (initial?.id?.isNotBlank() == true) "编辑 WebDAV 云盘" else "配置 WebDAV 云盘",
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.text
                )
                Text(
                    text = "标准协议直连 · 账号密码仅存本机加密库",
                    fontSize = 11.5.sp,
                    color = skin.textDim
                )
            }
            if (onDelete != null) {
                Text(
                    text = "删除",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.danger,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(skin.danger.copy(alpha = 0.11f))
                        .clickable(onClick = onDelete)
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(8.dp))
            }
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(wdSoftFill(skin))
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(SonanceIcons.Close, "关闭", tint = skin.textDim, modifier = Modifier.size(15.dp))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (initial?.id.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    WEBDAV_PRESETS.forEach { preset ->
                        Text(
                            text = preset.label.substringBefore(' '),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.textDim,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(wdSoftFill(skin))
                                .border(0.7.dp, wdGlassBorder(skin), CircleShape)
                                .clickable {
                                    name = preset.defaultName
                                    serverUrl = preset.defaultUrl
                                    rootPath = preset.defaultRoot
                                    if (preset.defaultUser.isNotEmpty()) username = preset.defaultUser
                                    testResult = null
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 统一琉璃行内无框表单
            val formShape = RoundedCornerShape(20.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(formShape)
                    .background(wdGlassBg(skin))
                    .border(0.75.dp, wdGlassBorder(skin), formShape)
            ) {
                WebDavSheetFormRow(
                    label = "云盘名称",
                    value = name,
                    placeholder = "选填，如 群晖无损库",
                    onValueChange = { name = it }
                )
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(0.65.dp).background(wdHairline(skin)))
                WebDavSheetFormRow(
                    label = "服务地址",
                    value = serverUrl,
                    placeholder = "https://dav.jianguoyun.com/dav",
                    onValueChange = { serverUrl = it; testResult = null }
                )
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(0.65.dp).background(wdHairline(skin)))
                WebDavSheetFormRow(
                    label = "起始目录",
                    value = rootPath,
                    placeholder = "/Music",
                    onValueChange = { rootPath = it; testResult = null }
                )
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(0.65.dp).background(wdHairline(skin)))
                WebDavSheetFormRow(
                    label = "用户名",
                    value = username,
                    placeholder = "账号或邮箱",
                    onValueChange = { username = it; testResult = null }
                )
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(0.65.dp).background(wdHairline(skin)))
                WebDavSheetFormRow(
                    label = "访问密码",
                    value = password,
                    placeholder = "默认隐藏（坚果云请填应用密码）",
                    onValueChange = { password = it; testResult = null },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        Text(
                            text = if (passwordVisible) "隐藏" else "显示",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.accent,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { passwordVisible = !passwordVisible }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                )
            }

            // 加密信任带
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(skin.accent.copy(alpha = if (skin.isLight) 0.09f else 0.12f))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(SonanceIcons.Check, null, tint = skin.accent, modifier = Modifier.size(14.dp))
                Text(
                    text = "密码默认密文隐藏，由 AndroidKeyStore AES-256-GCM 仅在本机加密保存。",
                    fontSize = 11.sp,
                    color = skin.textDim,
                    lineHeight = 15.5.sp
                )
            }

            // 播放与缓存方式
            Text("播放与缓存方式", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = skin.textDim, modifier = Modifier.padding(start = 4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                WebDavPlayMode.entries.forEach { mode ->
                    val selected = playMode == mode
                    val shape = RoundedCornerShape(16.dp)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (selected) skin.accentGlow else wdGlassBg(skin))
                            .border(if (selected) 1.dp else 0.75.dp, wdGlassBorder(skin, highlighted = selected), shape)
                            .clickable { playMode = mode }
                            .padding(horizontal = 11.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = mode.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) skin.accent else skin.text
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = mode.desc,
                            fontSize = 10.5.sp,
                            color = skin.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // 局域网 HTTP 开关
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(wdGlassBg(skin))
                    .border(0.75.dp, wdGlassBorder(skin), RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("允许局域网 HTTP 连接", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = skin.text)
                    Text("关闭时仅允许 HTTPS，开启可直连内网 NAS", fontSize = 11.sp, color = skin.textMuted)
                }
                Switch(
                    checked = allowInsecureHttp,
                    onCheckedChange = { allowInsecureHttp = it; testResult = null },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = skin.accent
                    )
                )
            }

            // 测连反馈
            testResult?.let { res ->
                val fg = if (res.ok) skin.accent else skin.danger
                val bg = if (res.ok) skin.accent.copy(alpha = 0.12f) else skin.danger.copy(alpha = 0.12f)
                Text(
                    text = res.message,
                    fontSize = 12.sp,
                    color = fg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(bg)
                        .border(0.75.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                )
            }
            Spacer(Modifier.height(2.dp))
        }

        // 底部双按钮操作栏
        Box(Modifier.fillMaxWidth().height(0.65.dp).background(wdHairline(skin)))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(15.dp))
                    .background(wdSoftFill(skin))
                    .border(0.8.dp, wdGlassBorder(skin), RoundedCornerShape(15.dp))
                    .clickable(enabled = !testing) {
                        val candidate = buildCandidate()
                        testing = true
                        testResult = null
                        scope.launch {
                            testResult = onTest(candidate)
                            testing = false
                        }
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (testing) "测试中…" else "测试连接",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text
                )
            }
            Box(
                modifier = Modifier
                    .weight(1.45f)
                    .clip(RoundedCornerShape(15.dp))
                    .background(Brush.horizontalGradient(listOf(skin.accent, lerp(skin.accent, accent2, 0.22f))))
                    .clickable(enabled = !testing) {
                        val candidate = buildCandidate()
                        val err = WebDavClient.validateServerUrl(candidate)
                        if (err != null) {
                            testResult = WebDavTestResult(ok = false, latencyMs = 0L, message = err)
                        } else {
                            onSave(candidate)
                        }
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "保存并连接",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.onAccent
                )
            }
        }
    }
}

@Composable
private fun WebDavSheetFormRow(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = skin.textDim,
            modifier = Modifier.width(64.dp)
        )
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, fontSize = 12.5.sp, color = skin.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = skin.text, fontSize = 13.sp),
                cursorBrush = SolidColor(skin.accent),
                visualTransformation = visualTransformation,
                modifier = Modifier.fillMaxWidth()
            )
        }
        trailing?.invoke()
    }
}
