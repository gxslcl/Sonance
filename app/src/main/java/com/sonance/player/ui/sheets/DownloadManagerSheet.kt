package com.sonance.player.ui.sheets

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonance.player.DownloadTaskItem
import com.sonance.player.DownloadTaskStatus
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.OnlineDownloader
import com.sonance.player.data.OnlineMode
import com.sonance.player.data.Song
import com.sonance.player.data.formatSize
import com.sonance.player.data.lx.LxQuality
import com.sonance.player.data.netease.NeteaseLevel
import com.sonance.player.ui.components.CoverArt
import com.sonance.player.ui.components.EmptyState
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.solidSurface

/**
 * 极简风格「下载管理」详情页：
 * 与当前宣纸 / 纯色 / 沉浸皮肤完全统一，分为「正在下载」与「已下载」两页：
 * - 正在下载：展示实时进度条、已下/总大小与百分比、队列等待状态，支持一键全部取消；
 * - 已下载：汇总本次完成的任务与本地「山水有清音下载」目录内的曲目，点击即可直接播放。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadManagerSheet(
    vm: SonanceViewModel,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val tasks = vm.downloadTasks

    val activeTasks = remember(tasks) {
        tasks.filter { it.status == DownloadTaskStatus.DOWNLOADING || it.status == DownloadTaskStatus.QUEUED }
    }
    val finishedTasks = remember(tasks) {
        tasks.filter {
            it.status == DownloadTaskStatus.COMPLETED ||
                it.status == DownloadTaskStatus.FAILED ||
                it.status == DownloadTaskStatus.SKIPPED
        }
    }
    val localDownloadedSongs = remember(vm.songs) {
        vm.songs.filter { song ->
            song.folderName.contains(OnlineDownloader.FOLDER_NAME, ignoreCase = true) ||
                song.folderPath.contains(OnlineDownloader.FOLDER_NAME, ignoreCase = true)
        }
    }

    var tab by remember { mutableIntStateOf(if (activeTasks.isNotEmpty()) 0 else 1) }
    var showQualityPicker by remember { mutableStateOf(false) }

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
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 640.dp)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        ) {
            // 1) 顶栏：标题 + 保存目录 + 右侧操作
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "下载管理",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = skin.text
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "保存目录 · Music/${OnlineDownloader.FOLDER_NAME}",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (tab == 0 && activeTasks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(skin.danger.copy(alpha = 0.12f))
                            .border(0.7.dp, skin.danger.copy(alpha = 0.45f), CircleShape)
                            .clickable { vm.cancelAllDownloads() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "全部取消",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.danger,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (tab == 1 && finishedTasks.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(skin.surface2)
                            .border(0.7.dp, skin.border, CircleShape)
                            .clickable { vm.clearFinishedDownloads() }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "清空记录",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.textDim,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 1.5) 下载音质快捷设置条（未单独设置时跟随播放音质）
            DownloadQualityBar(
                vm = vm,
                expanded = showQualityPicker,
                onToggleExpand = { showQualityPicker = !showQualityPicker }
            )

            Spacer(Modifier.height(12.dp))

            // 2) 极简双分段 Tab：正在下载 / 已下载
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(skin.surface2.copy(alpha = 0.72f))
                    .border(0.7.dp, skin.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    0 to "正在下载 (${activeTasks.size})",
                    1 to "已下载 (${maxOf(localDownloadedSongs.size, finishedTasks.count { it.status == DownloadTaskStatus.COMPLETED })})"
                ).forEach { (idx, title) ->
                    val selected = tab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) skin.surface else Color.Transparent)
                            .border(
                                0.8.dp,
                                if (selected) skin.accent.copy(alpha = 0.65f) else Color.Transparent,
                                RoundedCornerShape(9.dp)
                            )
                            .clickable { tab = idx }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) skin.accent else skin.textDim,
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // 3) 内容列表
            if (tab == 0) {
                if (activeTasks.isEmpty()) {
                    EmptyState(
                        icon = SonanceIcons.Download,
                        title = "当前没有正在下载的歌曲",
                        subtitle = "在在线音乐或歌单中点击下载后，这里会实时显示每首歌的进度",
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activeTasks, key = { it.key }) { item ->
                            ActiveDownloadTaskRow(item = item)
                        }
                    }
                }
            } else {
                if (finishedTasks.isEmpty() && localDownloadedSongs.isEmpty()) {
                    EmptyState(
                        icon = SonanceIcons.Music,
                        title = "还没有已下载的歌曲",
                        subtitle = "下载后的音乐会自动保存到本地「${OnlineDownloader.FOLDER_NAME}」文件夹",
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (finishedTasks.isNotEmpty()) {
                            item(key = "sec_recent_tasks") {
                                Text(
                                    text = "本次下载记录",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = skin.textMuted,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(finishedTasks, key = { "fin_${it.key}" }) { item ->
                                FinishedDownloadTaskRow(item = item)
                            }
                        }
                        if (localDownloadedSongs.isNotEmpty()) {
                            item(key = "sec_local_downloaded") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "本地已下载 (${localDownloadedSongs.size} 首)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = skin.textMuted
                                    )
                                    Text(
                                        text = "全部播放",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = skin.accent,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable {
                                                vm.playAll(localDownloadedSongs)
                                                onDismiss()
                                            }
                                            .padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            items(localDownloadedSongs, key = { "loc_${it.id}" }) { song ->
                                LocalDownloadedSongRow(
                                    song = song,
                                    onClick = {
                                        vm.playFrom(localDownloadedSongs, song)
                                        onDismiss()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveDownloadTaskRow(item: DownloadTaskItem) {
    val skin = LocalSkin.current
    val hasTotal = item.totalBytes > 0L
    val progress = if (hasTotal) {
        (item.downloadedBytes.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val statusText = when {
        item.status == DownloadTaskStatus.QUEUED -> "排队等待中…"
        item.hint.isNotBlank() -> item.hint
        hasTotal -> "${formatSize(item.downloadedBytes)} / ${formatSize(item.totalBytes)} · ${(progress * 100).toInt()}%"
        item.downloadedBytes > 0L -> "已下载 ${formatSize(item.downloadedBytes)}"
        else -> "连接下载中…"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(skin.surface2.copy(alpha = 0.62f))
            .border(0.7.dp, skin.border.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverArt(
                albumId = -1L,
                seed = item.title + item.artist,
                modifier = Modifier.size(40.dp),
                cornerRadius = 8.dp,
                sizePx = 120,
                coverKey = OnlineCover.keyOf(item.title, item.artist)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = skin.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.format.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(skin.accentGlow)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = item.format.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = skin.accent,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${item.artist} · $statusText",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (item.status == DownloadTaskStatus.DOWNLOADING && hasTotal) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = skin.accent,
                trackColor = skin.border.copy(alpha = 0.45f),
                strokeCap = StrokeCap.Round
            )
        } else if (item.status == DownloadTaskStatus.DOWNLOADING) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape),
                color = skin.accent,
                trackColor = skin.border.copy(alpha = 0.45f),
                strokeCap = StrokeCap.Round
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(skin.border.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
private fun FinishedDownloadTaskRow(item: DownloadTaskItem) {
    val skin = LocalSkin.current
    val badgeColor = when (item.status) {
        DownloadTaskStatus.COMPLETED -> skin.accent
        DownloadTaskStatus.FAILED -> skin.danger
        else -> skin.textMuted
    }
    val badgeLabel = when (item.status) {
        DownloadTaskStatus.COMPLETED -> "已完成"
        DownloadTaskStatus.FAILED -> "失败"
        else -> "已跳过"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2.copy(alpha = 0.48f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = listOfNotNull(
                    item.artist.takeIf { it.isNotBlank() },
                    item.hint.takeIf { it.isNotBlank() }
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = badgeLabel,
            style = MaterialTheme.typography.labelSmall,
            color = badgeColor,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun LocalDownloadedSongRow(song: Song, onClick: () -> Unit) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2.copy(alpha = 0.48f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverArt(
            albumId = song.albumId,
            seed = song.title + song.artist,
            modifier = Modifier.size(40.dp),
            cornerRadius = 8.dp,
            sizePx = 120,
            sourceUri = song.uri,
            songId = song.id,
            coverKey = OnlineCover.keyOf(song.title, song.artist)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium,
                color = skin.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${song.artist} · ${formatSize(song.sizeBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = SonanceIcons.Play,
            contentDescription = "播放",
            tint = skin.accent,
            modifier = Modifier.size(16.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadQualityBar(
    vm: SonanceViewModel,
    expanded: Boolean,
    onToggleExpand: () -> Unit
) {
    val skin = LocalSkin.current
    val isLx = vm.onlineMode == OnlineMode.LX
    val summary = if (isLx) {
        if (vm.lxDownloadQuality.isBlank()) {
            "跟随播放 (${LxQuality.byId(vm.lxQuality).badge})"
        } else {
            LxQuality.byId(vm.lxDownloadQuality).title
        }
    } else {
        if (vm.onlineDownloadQuality.isBlank()) {
            "跟随播放 (${vm.onlineQuality.label})"
        } else {
            NeteaseLevel.fromId(vm.onlineDownloadQuality).label
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2.copy(alpha = 0.56f))
            .border(0.7.dp, skin.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpand)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = SonanceIcons.Download,
                    contentDescription = null,
                    tint = skin.accent,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "下载音质",
                    style = MaterialTheme.typography.labelMedium,
                    color = skin.text,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.accent,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = SonanceIcons.ChevronDown,
                    contentDescription = if (expanded) "收起" else "展开",
                    tint = skin.textMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = if (expanded) 180f else 0f }
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isLx) {
                        val followSelected = vm.lxDownloadQuality.isBlank()
                        QualityOptionChip(
                            label = "跟随播放 (${LxQuality.byId(vm.lxQuality).badge})",
                            selected = followSelected,
                            onClick = { vm.changeLxDownloadQuality(null) }
                        )
                        LxQuality.entries.forEach { q ->
                            QualityOptionChip(
                                label = q.title,
                                selected = !followSelected && vm.lxDownloadQuality == q.id,
                                onClick = { vm.changeLxDownloadQuality(q.id) }
                            )
                        }
                    } else {
                        val followSelected = vm.onlineDownloadQuality.isBlank()
                        QualityOptionChip(
                            label = "跟随播放 (${vm.onlineQuality.label})",
                            selected = followSelected,
                            onClick = { vm.changeOnlineDownloadQuality(null) }
                        )
                        NeteaseLevel.entries.forEach { level ->
                            QualityOptionChip(
                                label = if (level.needsVip) "${level.label} · VIP" else level.label,
                                selected = !followSelected && vm.onlineDownloadQuality == level.apiValue,
                                onClick = { vm.changeOnlineDownloadQuality(level) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) skin.accent.copy(alpha = 0.16f) else skin.surface)
            .border(
                0.8.dp,
                if (selected) skin.accent else skin.border.copy(alpha = 0.7f),
                CircleShape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) skin.accent else skin.textDim,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}
