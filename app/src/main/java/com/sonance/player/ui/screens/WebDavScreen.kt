package com.sonance.player.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
import com.sonance.player.data.webdav.WebDavEntry
import com.sonance.player.data.webdav.WebDavFolder
import com.sonance.player.data.webdav.WebDavPlayMode
import com.sonance.player.data.webdav.WebDavServer
import com.sonance.player.data.webdav.WebDavTestResult
import com.sonance.player.data.webdav.normalizeWebDavPath
import com.sonance.player.playback.OnlineStreamCache
import com.sonance.player.ui.components.LocalBottomOverlayReserve
import com.sonance.player.ui.components.PillButton
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.solidSurface
import kotlinx.coroutines.launch
import java.util.UUID

private data class WebDavPreset(
    val id: String,
    val label: String,
    val defaultName: String,
    val defaultUrl: String,
    val defaultRoot: String,
    val defaultUser: String
)

private val WEBDAV_PRESETS = listOf(
    WebDavPreset("alist", "Alist / OpenList", "我的 Alist 音乐库", "https://example.com/dav", "/音乐", ""),
    WebDavPreset("jianguo", "坚果云", "坚果云音乐", "https://dav.jianguoyun.com/dav", "/Music", ""),
    WebDavPreset("synology", "群晖 NAS", "群晖 NAS 曲库", "https://nas.example.com:5006", "/music", ""),
    WebDavPreset("fnos", "飞牛 fnOS", "飞牛 fnOS 音乐", "https://fnos.example.com:5006", "/Music", ""),
    WebDavPreset("custom", "自定义", "", "https://", "/", "")
)

/**
 * WebDAV 云盘音乐浏览与管理页。
 *
 * 支持：
 * - 多 WebDAV 服务器配置与加密凭证存储（Keystore AES-256-GCM）；
 * - 默认强制 HTTPS（可按服务器勾选允许局域网 HTTP）；
 * - 面包屑多级目录浏览、播放本目录、边下边播缓存或完整缓存后播放；
 * - 云盘本地缓存占用查看与一键清理。
 */
@Composable
fun WebDavHubScreen(
    vm: SonanceViewModel,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val context = LocalContext.current
    val bottomReserve = LocalBottomOverlayReserve.current
    val playerState by vm.player.state.collectAsStateWithLifecycle()

    var editingServer by remember { mutableStateOf<WebDavServer?>(null) }
    var showServerEditor by remember { mutableStateOf(false) }
    var showCacheDialog by remember { mutableStateOf(false) }
    var cacheSizeBytes by remember { mutableStateOf(0L) }

    LaunchedEffect(Unit) {
        vm.ensureWebDavLoaded()
    }

    LaunchedEffect(showCacheDialog, vm.webDavCacheRev) {
        cacheSizeBytes = WebDavClient.getCacheSizeBytes(context)
    }

    // 在子目录时按系统返回键先回退上级目录，不直接退出 WebDAV 页面
    BackHandler(enabled = vm.webDavBrowseStack.size > 1) {
        vm.navigateUpWebDav()
    }

    val cardBg = if (skin.isLight) Color.White.copy(alpha = 0.86f) else skin.surface2.copy(alpha = 0.86f)
    val cardBorder = if (skin.isLight) Color(0xFF14201C).copy(alpha = 0.09f) else Color.White.copy(alpha = 0.09f)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // 顶部服务器切换胶囊条 + 添加按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                vm.webDavServers.forEach { server ->
                    val selected = vm.webDavSelectedServer?.id == server.id
                    val chipShape = RoundedCornerShape(14.dp)
                    Row(
                        modifier = Modifier
                            .clip(chipShape)
                            .background(if (selected) skin.accentGlow else cardBg)
                            .border(
                                width = if (selected) 1.dp else 0.7.dp,
                                color = if (selected) skin.accent.copy(alpha = 0.55f) else cardBorder,
                                shape = chipShape
                            )
                            .clickable { vm.selectWebDavServer(server) }
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (server.isHttps) skin.accent else Color(0xFFF2C97D))
                        )
                        Column {
                            Text(
                                text = server.name,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) skin.accent else skin.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${if (server.isHttps) "HTTPS" else "HTTP"} · ${server.normalizedRootPath}",
                                fontSize = 10.sp,
                                color = skin.textMuted,
                                maxLines = 1
                            )
                        }
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(skin.text.copy(alpha = 0.08f))
                                    .clickable {
                                        editingServer = server
                                        showServerEditor = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = SonanceIcons.Settings,
                                    contentDescription = "编辑云盘",
                                    tint = skin.accent,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }
            }
            PillButton(
                label = "+ 添加",
                filled = true,
                compact = true,
                onClick = {
                    editingServer = null
                    showServerEditor = true
                }
            )
        }

        val activeServer = vm.webDavSelectedServer
        if (vm.webDavServers.isEmpty() || activeServer == null) {
            WebDavEmptyGuide(
                cardBg = cardBg,
                cardBorder = cardBorder,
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
            // 完整缓存下载进度条（仅在「完整缓存后播放」下载期间显示）
            vm.webDavDownloadingTitle?.let { title ->
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(shape)
                        .background(skin.accentGlow)
                        .border(0.8.dp, skin.accent.copy(alpha = 0.35f), shape)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "正在缓存：$title",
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
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp)),
                        color = skin.accent,
                        trackColor = skin.text.copy(alpha = 0.14f)
                    )
                }
            }

            // 面包屑目录栏
            val crumbShape = RoundedCornerShape(13.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(crumbShape)
                    .background(cardBg)
                    .border(0.7.dp, cardBorder, crumbShape)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (vm.webDavBrowseStack.size > 1) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(skin.text.copy(alpha = 0.08f))
                            .clickable { vm.navigateUpWebDav() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SonanceIcons.ArrowLeft,
                            contentDescription = "上级目录",
                            tint = skin.text,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Spacer(Modifier.width(2.dp))
                }
                vm.webDavBrowseStack.forEachIndexed { idx, crumb ->
                    val isLast = idx == vm.webDavBrowseStack.lastIndex
                    if (idx > 0) {
                        Text("›", fontSize = 12.sp, color = skin.textMuted)
                    }
                    Text(
                        text = crumb.label,
                        fontSize = 12.sp,
                        fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isLast) skin.accent else skin.textDim,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(enabled = !isLast) { vm.popWebDavBreadcrumb(idx) }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(9.dp))

            // 目录操作条
            val folderCount = vm.webDavEntries.count { it is WebDavFolder }
            val audioCount = vm.webDavEntries.count { it is WebDavAudioFile }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PillButton(
                    label = "▶ 播放本目录",
                    filled = true,
                    compact = true,
                    onClick = { vm.playAllWebDavFolderTracks() }
                )
                PillButton(
                    label = if (vm.webDavBrowseLoading) "刷新中…" else "刷新",
                    filled = false,
                    compact = true,
                    onClick = { vm.refreshCurrentWebDavFolder() }
                )
                PillButton(
                    label = "缓存",
                    filled = false,
                    compact = true,
                    onClick = { showCacheDialog = true }
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "$folderCount 目录 · $audioCount 首",
                    fontSize = 11.sp,
                    color = skin.textMuted
                )
            }

            // 错误提示条
            vm.webDavError?.let { err ->
                val errShape = RoundedCornerShape(14.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clip(errShape)
                        .background(skin.danger.copy(alpha = 0.12f))
                        .border(0.8.dp, skin.danger.copy(alpha = 0.35f), errShape)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = SonanceIcons.Info,
                        contentDescription = null,
                        tint = skin.danger,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = err,
                        fontSize = 12.sp,
                        color = skin.text,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "重试",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.accent,
                        modifier = Modifier.clickable { vm.refreshCurrentWebDavFolder() }
                    )
                }
            }

            // 主列表
            if (vm.webDavBrowseLoading && vm.webDavEntries.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            color = skin.accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text("正在读取云盘目录…", fontSize = 12.5.sp, color = skin.textDim)
                    }
                }
            } else if (vm.webDavEntries.isEmpty() && vm.webDavError == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = SonanceIcons.Cloud,
                            contentDescription = null,
                            tint = skin.textMuted,
                            modifier = Modifier.size(36.dp)
                        )
                        Text("当前目录下没有子文件夹或受支持的音频", fontSize = 13.sp, color = skin.textDim)
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(bottom = bottomReserve + 24.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    itemsIndexed(
                        items = vm.webDavEntries,
                        key = { idx, entry -> "${entry.javaClass.simpleName}:${entry.path}:$idx" }
                    ) { _, entry ->
                        when (entry) {
                            is WebDavFolder -> WebDavFolderRow(
                                folder = entry,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                                onClick = { vm.openWebDavFolder(entry) }
                            )
                            is WebDavAudioFile -> {
                                val remoteId = "${activeServer.id}${entry.path}"
                                val songId = vm.webDavSongIdFor(activeServer, entry)
                                val isCurrent = playerState.hasItem && playerState.mediaId == songId
                                val cachedLocally = remember(activeServer.id, entry.path, vm.webDavCacheRev) {
                                    WebDavClient.isAudioCachedLocally(context, activeServer.id, entry.path, entry.ext) ||
                                        OnlineStreamCache.isFullyCached(OnlineStreamCache.cacheKeyFor("webdav", remoteId))
                                }
                                WebDavAudioRow(
                                    file = entry,
                                    isCurrent = isCurrent,
                                    isPlaying = isCurrent && playerState.isPlaying,
                                    cachedLocally = cachedLocally,
                                    cardBg = cardBg,
                                    cardBorder = cardBorder,
                                    onClick = { vm.playWebDavAudioFile(entry) },
                                    onPlayNext = { vm.enqueueWebDavAudioFile(entry) },
                                    onPrecache = { vm.precacheWebDavAudioFile(entry) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showServerEditor) {
        WebDavServerEditorDialog(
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

    if (showCacheDialog) {
        AlertDialog(
            onDismissRequest = { showCacheDialog = false },
            containerColor = skin.surface.solidSurface(),
            title = {
                Text("WebDAV 本地缓存", fontWeight = FontWeight.Bold, color = skin.text)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "当前完整音频缓存占用：${formatSize(cacheSizeBytes)}",
                        fontSize = 13.5.sp,
                        color = skin.text
                    )
                    Text(
                        text = "缓存上限 512 MB，超出时按最近使用自动淘汰。清理缓存不会删除云盘服务器账号配置。",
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
private fun WebDavEmptyGuide(
    cardBg: Color,
    cardBorder: Color,
    onAddWithPreset: (WebDavPreset) -> Unit,
    onAddCustom: () -> Unit
) {
    val skin = LocalSkin.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        val heroShape = RoundedCornerShape(22.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(heroShape)
                .background(
                    Brush.linearGradient(
                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.18f),
                        1f to cardBg
                    )
                )
                .border(0.8.dp, skin.accent.copy(alpha = 0.34f), heroShape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = SonanceIcons.Cloud,
                contentDescription = null,
                tint = skin.accent,
                modifier = Modifier.size(30.dp)
            )
            Text(
                text = "挂载你的私有云盘与 NAS 曲库",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text
            )
            Text(
                text = "支持标准 WebDAV 协议（Alist / OpenList / 坚果云 / 群晖 / 飞牛等），支持逐级浏览文件夹、自动读取同目录 LRC 歌词，密码默认隐藏并采用本机 Keystore AES-256-GCM 加密保存。",
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
                color = skin.textDim
            )
            Spacer(Modifier.height(4.dp))
            PillButton(
                label = "+ 添加第一个 WebDAV 云盘",
                filled = true,
                onClick = onAddCustom
            )
        }

        Text(
            text = "常用服务快捷模板",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = skin.textMuted,
            modifier = Modifier.padding(start = 4.dp)
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WEBDAV_PRESETS.filter { it.id != "custom" }.forEach { preset ->
                val shape = RoundedCornerShape(16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(cardBg)
                        .border(0.7.dp, cardBorder, shape)
                        .clickable { onAddWithPreset(preset) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(skin.accentGlow),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SonanceIcons.Cloud,
                            contentDescription = null,
                            tint = skin.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text(preset.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = skin.text)
                        Text(preset.defaultUrl, fontSize = 11.5.sp, color = skin.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("配置 ›", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = skin.accent)
                }
            }
        }
    }
}

@Composable
private fun WebDavFolderRow(
    folder: WebDavFolder,
    cardBg: Color,
    cardBorder: Color,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(15.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cardBg)
            .border(0.7.dp, cardBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF2C97D).copy(alpha = if (skin.isLight) 0.22f else 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = SonanceIcons.Folder,
                contentDescription = null,
                tint = if (skin.isLight) Color(0xFFB57A16) else Color(0xFFF2C97D),
                modifier = Modifier.size(20.dp)
            )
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
            Text(
                text = "云盘文件夹",
                fontSize = 11.sp,
                color = skin.textMuted
            )
        }
        Text("›", fontSize = 16.sp, color = skin.textMuted)
    }
}

@Composable
private fun WebDavAudioRow(
    file: WebDavAudioFile,
    isCurrent: Boolean,
    isPlaying: Boolean,
    cachedLocally: Boolean,
    cardBg: Color,
    cardBorder: Color,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onPrecache: () -> Unit
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(15.dp)
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isCurrent) skin.accentGlow else cardBg)
            .border(
                width = if (isCurrent) 1.dp else 0.7.dp,
                color = if (isCurrent) skin.accent.copy(alpha = 0.5f) else cardBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(if (isCurrent) skin.accent.copy(alpha = 0.20f) else skin.surface3),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isPlaying) SonanceIcons.Pause else SonanceIcons.Music,
                contentDescription = null,
                tint = if (isCurrent) skin.accent else skin.textDim,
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
                val badgeBg = if (file.isHiResCandidate) {
                    Color(0xFFF2C97D).copy(alpha = if (skin.isLight) 0.22f else 0.16f)
                } else {
                    skin.text.copy(alpha = 0.08f)
                }
                val badgeFg = if (file.isHiResCandidate) {
                    if (skin.isLight) Color(0xFFB57A16) else Color(0xFFF2C97D)
                } else {
                    skin.textDim
                }
                Text(
                    text = file.ext,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = badgeFg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(badgeBg)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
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
        Box {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable { menuExpanded = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = SonanceIcons.MoreVertical,
                    contentDescription = "更多操作",
                    tint = skin.textMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text("下一首播放") },
                    onClick = {
                        menuExpanded = false
                        onPlayNext()
                    }
                )
                DropdownMenuItem(
                    text = { Text(if (cachedLocally) "重新缓存到本地" else "立即缓存到本地") },
                    onClick = {
                        menuExpanded = false
                        onPrecache()
                    }
                )
            }
        }
    }
}

@Composable
private fun WebDavServerEditorDialog(
    initial: WebDavServer?,
    onDismiss: () -> Unit,
    onTest: suspend (WebDavServer) -> WebDavTestResult,
    onSave: (WebDavServer) -> Unit,
    onDelete: (() -> Unit)?
) {
    val skin = LocalSkin.current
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

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = skin.accent,
        unfocusedBorderColor = skin.border,
        focusedTextColor = skin.text,
        unfocusedTextColor = skin.text,
        focusedLabelColor = skin.accent,
        unfocusedLabelColor = skin.textDim,
        cursorColor = skin.accent
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface.solidSurface(),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (initial?.id?.isNotBlank() == true) "编辑 WebDAV 云盘" else "添加 WebDAV 云盘",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.text
                )
                if (onDelete != null) {
                    Text(
                        text = "删除",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.danger,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initial?.id.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WEBDAV_PRESETS.forEach { preset ->
                            val chipShape = RoundedCornerShape(999.dp)
                            Text(
                                text = preset.label,
                                fontSize = 11.5.sp,
                                color = skin.textDim,
                                modifier = Modifier
                                    .clip(chipShape)
                                    .background(skin.surface2)
                                    .border(0.7.dp, skin.border, chipShape)
                                    .clickable {
                                        name = preset.defaultName
                                        serverUrl = preset.defaultUrl
                                        rootPath = preset.defaultRoot
                                        if (preset.defaultUser.isNotEmpty()) username = preset.defaultUser
                                        testResult = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("云盘名称（选填）") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it; testResult = null },
                    label = { Text("服务地址（推荐 https://）") },
                    placeholder = { Text("https://dav.jianguoyun.com/dav") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = rootPath,
                    onValueChange = { rootPath = it; testResult = null },
                    label = { Text("起始目录（如 /Music）") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it; testResult = null },
                    label = { Text("用户名") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it; testResult = null },
                    label = { Text("密码 / 应用授权码") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        Text(
                            text = if (passwordVisible) "隐藏" else "显示",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = skin.accent,
                            modifier = Modifier
                                .clickable { passwordVisible = !passwordVisible }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    },
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "密码默认隐藏，账号信息使用本机 Keystore AES-256-GCM 加密保存。",
                    fontSize = 11.sp,
                    color = skin.textMuted
                )

                // 播放与缓存策略
                Text(
                    text = "播放缓存策略",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.textDim
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WebDavPlayMode.entries.forEach { mode ->
                        val selected = playMode == mode
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(if (selected) skin.accentGlow else skin.surface2)
                                .border(
                                    width = if (selected) 1.dp else 0.7.dp,
                                    color = if (selected) skin.accent else skin.border,
                                    shape = shape
                                )
                                .clickable { playMode = mode }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = mode.label,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) skin.accent else skin.text
                            )
                            Text(
                                text = mode.desc,
                                fontSize = 9.5.sp,
                                color = skin.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 局域网 HTTP 开关
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("允许局域网 HTTP 连接", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = skin.text)
                        Text("关闭时仅允许 HTTPS，开启可连接家用内网 NAS", fontSize = 10.5.sp, color = skin.textMuted)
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

                // 测试连接反馈
                testResult?.let { res ->
                    val boxColor = if (res.ok) skin.accentGlow else skin.danger.copy(alpha = 0.12f)
                    val fgColor = if (res.ok) skin.accent else skin.danger
                    Text(
                        text = res.message,
                        fontSize = 11.5.sp,
                        color = fgColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(boxColor)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    enabled = !testing,
                    onClick = {
                        val candidate = buildCandidate()
                        testing = true
                        testResult = null
                        scope.launch {
                            testResult = onTest(candidate)
                            testing = false
                        }
                    }
                ) {
                    Text(if (testing) "测试中…" else "测试连接", color = skin.textDim)
                }
                TextButton(
                    enabled = !testing,
                    onClick = {
                        val candidate = buildCandidate()
                        val err = WebDavClient.validateServerUrl(candidate)
                        if (err != null) {
                            testResult = WebDavTestResult(ok = false, latencyMs = 0L, message = err)
                        } else {
                            onSave(candidate)
                        }
                    }
                ) {
                    Text("保存并连接", color = skin.accent, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消", color = skin.textMuted)
            }
        }
    )
}
