package com.sonance.player.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.RemoteTrack
import com.sonance.player.data.lx.LxBoard
import com.sonance.player.data.lx.LxPlatform
import com.sonance.player.data.lx.LxQuality
import com.sonance.player.data.lx.LxSearchMode
import com.sonance.player.data.lx.LxSheetDetailTarget
import com.sonance.player.data.lx.LxSheetSummary
import com.sonance.player.data.lx.LxVisualStyle
import com.sonance.player.data.remoteSongId
import com.sonance.player.playback.PlayerUiState
import com.sonance.player.ui.components.EmptyState
import com.sonance.player.ui.components.isDpadNavigationMode
import com.sonance.player.ui.components.tvAdaptiveGridColumns
import com.sonance.player.ui.components.tvFocusHighlight
import com.sonance.player.ui.components.LoadingState
import com.sonance.player.ui.components.PillButton
import com.sonance.player.ui.components.PlaceholderCover
import com.sonance.player.ui.components.TagChip
import com.sonance.player.ui.components.hapticTick
import com.sonance.player.ui.components.rememberRemoteCover
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.Skin
import com.sonance.player.ui.theme.solidSurface
import kotlinx.coroutines.launch

/**
 * 洛雪自定义音源独立在线页面（与内置网易云 / 插件页完全分离）。
 *
 * 布局结构：
 * - 顶部脚本状态卡 + 多平台切换（酷我 / QQ / 酷狗 / 网易云）+ 一键导入 `.js`
 * - 搜索框（支持单曲 / 歌单切换与独立搜索历史）
 * - 默认探索区：精选歌单（带平台分类标签）+ 排行榜（按榜单分组）
 */
/**
 * 顶部居中「发现 | 榜单 | 云听（导入脚本音乐后出现）」切换栏（由 [SonanceRoot] 顶栏居中槽位挂载）。
 * 选中指示条严格水平居中对齐在对应 Tab 文字正下方。
 */
@Composable
internal fun LxTopDiscoverChartsToggle(
    selectedTab: Int,
    isSearching: Boolean,
    showCloudListen: Boolean = false,
    onSelectTab: (Int) -> Unit
) {
    val skin = LocalSkin.current
    val accent2 = androidx.compose.ui.graphics.lerp(
        skin.accent,
        if (skin.isLight) Color(0xFFE38646) else Color(0xFFFFC178),
        0.42f
    )
    val tabs = remember(showCloudListen) {
        buildList {
            add(0 to "发现")
            add(1 to "榜单")
            if (showCloudListen) add(2 to "云听")
        }
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (skin.isLight) Color.White.copy(alpha = 0.78f) else skin.surface2.copy(alpha = 0.82f))
            .border(0.75.dp, skin.border, CircleShape)
            .padding(horizontal = 6.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { (tabIdx, label) ->
            val selected = selectedTab == tabIdx && (!isSearching || tabIdx == 2)
            val indWidth by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (selected) 18.dp else 0.dp,
                animationSpec = androidx.compose.animation.core.tween(220),
                label = "lxTopTabInd"
            )
            Column(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) skin.accent.copy(alpha = if (skin.isLight) 0.14f else 0.18f) else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelectTab(tabIdx) }
                    .padding(horizontal = 13.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) skin.text else skin.textMuted,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.5.dp))
                Box(
                    modifier = Modifier
                        .width(indWidth)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(listOf(skin.accent, accent2))
                        )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LxOnlineScreen(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    onOpenSheet: (LxSheetDetailTarget) -> Unit,
    modifier: Modifier = Modifier,
    showScriptEntry: Boolean = false,
    onOpenScriptLibrary: (() -> Unit)? = null
) {
    val skin = LocalSkin.current
    val visualStyle = vm.lxVisualStyle
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importLxScriptFromUri(uri)
    }

    var showScriptPicker by remember { mutableStateOf(false) }
    var showUrlImportDialog by remember { mutableStateOf(false) }
    var actionTrack by remember { mutableStateOf<RemoteTrack?>(null) }

    val activeScript = vm.lxActiveScript
    val availablePlatforms = remember(activeScript) {
        activeScript?.supportedCatalogPlatforms()?.takeIf { it.isNotEmpty() } ?: LxPlatform.ALL
    }
    val currentPlatform = remember(vm.lxPlatform, availablePlatforms) {
        availablePlatforms.firstOrNull { it.id == vm.lxPlatform } ?: availablePlatforms.first()
    }

    LaunchedEffect(vm.onlineMusicEnabled, currentPlatform.id, vm.lxHomeSectionTab) {
        if (vm.onlineMusicEnabled && vm.lxHomeSectionTab != 2) {
            vm.loadLxHome()
        } else if (showScriptEntry && vm.lxHomeSectionTab == 2) {
            vm.loadScriptHome()
        }
    }

    // 「云听」Tab：导入脚本音乐后直接挂载在洛雪模式第 3 个页签下，无需二级跳转
    if (showScriptEntry && vm.lxHomeSectionTab == 2) {
        ScriptOnlineScreen(
            vm = vm,
            playerState = playerState,
            modifier = modifier.fillMaxSize()
        )
        return
    }

    Column(modifier = modifier.fillMaxSize()) {
        when (visualStyle) {
            LxVisualStyle.NOCTURNE -> NocturneHeaderSection(
                scriptName = activeScript?.meta?.name,
                qualityBadge = LxQuality.byId(vm.lxQuality).badge,
                importing = vm.lxImporting,
                platforms = availablePlatforms,
                selectedPlatformId = currentPlatform.id,
                query = vm.lxQuery,
                onPickScript = { showScriptPicker = true },
                onSelectPlatform = { vm.changeLxPlatform(it) },
                onQueryChange = { vm.updateLxQuery(it) },
                onSearch = {
                    keyboard?.hide()
                    vm.searchLx()
                },
                onClearQuery = { vm.clearLxSearch() },
                showScriptEntry = showScriptEntry,
                onOpenScriptLibrary = onOpenScriptLibrary
            )
            LxVisualStyle.LUMINOUS -> LuminousHeaderSection(
                scriptName = activeScript?.meta?.name,
                qualityBadge = LxQuality.byId(vm.lxQuality).badge,
                importing = vm.lxImporting,
                platforms = availablePlatforms,
                currentPlatform = currentPlatform,
                homeSectionTab = vm.lxHomeSectionTab,
                query = vm.lxQuery,
                onPickScript = { showScriptPicker = true },
                onSelectPlatform = { vm.changeLxPlatform(it) },
                onSelectSectionTab = { vm.changeLxHomeSectionTab(it) },
                onQueryChange = { vm.updateLxQuery(it) },
                onSearch = {
                    keyboard?.hide()
                    vm.searchLx()
                },
                onClearQuery = { vm.clearLxSearch() },
                showScriptEntry = showScriptEntry,
                onOpenScriptLibrary = onOpenScriptLibrary
            )
        }

        if (!vm.onlineMusicEnabled) {
            EmptyState(
                icon = SonanceIcons.Cloud,
                title = "在线音乐未开启",
                subtitle = "洛雪曲库搜索、榜单、歌单、歌词与封面需要联网访问平台接口",
                actionLabel = "开启在线音乐",
                onAction = { vm.changeOnlineMusic(true) },
                modifier = Modifier.weight(1f)
            )
        } else {
        vm.lxImportError?.let { err ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(skin.surface2)
                    .border(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = err,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { vm.dismissLxImportError() }) {
                    Text("关闭", style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
                }
            }
        }

        if (activeScript == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(skin.accentGlow)
                    .border(1.dp, skin.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(SonanceIcons.Info, null, tint = skin.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    "尚未导入洛雪 .js 音源：可浏览与搜索曲库，导入脚本后即可点播",
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.text,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                PillButton(
                    label = "URL",
                    compact = true,
                    filled = false,
                    enabled = !vm.lxImporting,
                    onClick = { showUrlImportDialog = true },
                    modifier = Modifier.border(1.dp, skin.accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                )
                Spacer(Modifier.width(6.dp))
                PillButton(
                    label = "本地 .js",
                    compact = true,
                    enabled = !vm.lxImporting,
                    onClick = {
                        importLauncher.launch(arrayOf("application/javascript", "text/javascript", "text/plain", "*/*"))
                    }
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (vm.lxQuery.isNotBlank()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 搜索结果页签（歌曲 / 歌单 / 歌手），切换即重新搜索
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            LxSearchMode.SONG to "歌曲",
                            LxSearchMode.SHEET to "歌单",
                            LxSearchMode.ARTIST to "歌手"
                        ).forEach { (mode, label) ->
                            val selected = vm.lxSearchMode == mode
                            Column(
                                modifier = Modifier
                                    .clickable { vm.changeLxSearchMode(mode) }
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = label,
                                    fontSize = if (selected) 15.sp else 13.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) skin.text else skin.textMuted
                                )
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    modifier = Modifier
                                        .width(16.dp)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (selected) skin.accent else Color.Transparent)
                                )
                            }
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (vm.lxSearchMode) {
                            LxSearchMode.SONG -> LxSongSearchBody(
                                vm = vm,
                                platform = currentPlatform,
                                playerState = playerState,
                                onLongClickTrack = {
                                    hapticTick(context)
                                    actionTrack = it
                                }
                            )
                            LxSearchMode.SHEET -> LxSheetSearchBody(
                                vm = vm,
                                onOpenSheet = { s ->
                                    onOpenSheet(
                                        LxSheetDetailTarget(
                                            id = s.id,
                                            platform = s.platform,
                                            title = s.name,
                                            subtitle = buildString {
                                                if (s.creatorName.isNotBlank()) append(s.creatorName)
                                                if (s.trackCount > 0) {
                                                    if (isNotEmpty()) append(" · ")
                                                    append("${s.trackCount} 首")
                                                }
                                            },
                                            coverUrl = s.coverUrl,
                                            isBoard = false
                                        )
                                    )
                                }
                            )
                            LxSearchMode.ARTIST -> LxArtistSearchBody(
                                vm = vm,
                                platform = currentPlatform,
                                playerState = playerState,
                                onLongClickTrack = {
                                    hapticTick(context)
                                    actionTrack = it
                                }
                            )
                        }
                    }
                }
            } else {
                LxExploreBody(
                    vm = vm,
                    visualStyle = visualStyle,
                    onOpenSheet = onOpenSheet
                )
            }
        }
        }
    }

    if (showScriptPicker) {
        LxScriptPickerDialog(
            vm = vm,
            onImportLocalClick = {
                showScriptPicker = false
                importLauncher.launch(arrayOf("application/javascript", "text/javascript", "text/plain", "*/*"))
            },
            onImportUrlClick = {
                showScriptPicker = false
                showUrlImportDialog = true
            },
            onDismiss = { showScriptPicker = false }
        )
    }

    if (showUrlImportDialog) {
        LxImportUrlDialog(
            importing = vm.lxImporting,
            onConfirm = { url ->
                showUrlImportDialog = false
                vm.importLxScriptFromUrl(url)
            },
            onDismiss = { showUrlImportDialog = false }
        )
    }

    val pendingTrack = actionTrack
    if (pendingTrack != null) {
        val trackIndex = remember(pendingTrack, vm.lxSongResults) {
            vm.lxSongResults.indexOfFirst { it.remoteId == pendingTrack.remoteId }.coerceAtLeast(0)
        }
        LxTrackActionDialog(
            track = pendingTrack,
            downloaded = vm.isLxTrackDownloaded(currentPlatform.id, pendingTrack),
            onPlayNow = {
                actionTrack = null
                vm.playLxTrackAt(vm.lxSongResults, trackIndex, currentPlatform.id)
            },
            onEnqueue = {
                actionTrack = null
                vm.enqueueLxTracks(listOf(pendingTrack), currentPlatform.id)
            },
            onDownload = {
                actionTrack = null
                vm.downloadSingleLxTrack(pendingTrack, currentPlatform.id)
            },
            onDismiss = { actionTrack = null }
        )
    }
}

@Composable
private fun LxSourceMicroPill(
    scriptName: String?,
    qualityBadge: String,
    importing: Boolean,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(skin.surface2.copy(alpha = 0.85f))
            .border(1.dp, skin.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (importing) {
            CircularProgressIndicator(
                modifier = Modifier.size(10.dp),
                strokeWidth = 1.5.dp,
                color = skin.accent
            )
        } else {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(
                        if (scriptName != null) {
                            if (skin.isLight) Color(0xFF22A06B) else Color(0xFF5EEAD4)
                        } else skin.accent
                    )
            )
        }
        Text(
            text = buildString {
                append(scriptName?.take(8) ?: "选择音源")
                if (scriptName != null) append(" · ").append(qualityBadge)
                append(" ▾")
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = skin.textDim,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LxPureSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClearQuery: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(skin.surface2.copy(alpha = 0.82f))
            .border(1.dp, skin.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(SonanceIcons.Search, null, tint = skin.textMuted, modifier = Modifier.size(16.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = skin.text),
                cursorBrush = SolidColor(skin.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                SonanceIcons.Close,
                "清空",
                tint = skin.textMuted,
                modifier = Modifier
                    .size(16.dp)
                    .clickable(onClick = onClearQuery)
            )
        }
    }
}

@Composable
private fun NocturneHeaderSection(
    scriptName: String?,
    qualityBadge: String,
    importing: Boolean,
    platforms: List<LxPlatform>,
    selectedPlatformId: String,
    query: String,
    onPickScript: () -> Unit,
    onSelectPlatform: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClearQuery: () -> Unit,
    showScriptEntry: Boolean,
    onOpenScriptLibrary: (() -> Unit)?
) {
    val skin = LocalSkin.current
    val currentPlatName = platforms.firstOrNull { it.id == selectedPlatformId }?.displayName ?: "曲库"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LxPureSearchBar(
            query = query,
            placeholder = "搜索${currentPlatName}歌曲或歌单",
            onQueryChange = onQueryChange,
            onSearch = onSearch,
            onClearQuery = onClearQuery
        )

        // 搜索框下方：左侧纯文字韵律平台切换，右侧音源选择胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                platforms.forEach { p ->
                    val selected = p.id == selectedPlatformId
                    Column(
                        modifier = Modifier
                            .clickable { onSelectPlatform(p.id) }
                            .padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = p.shortLabel,
                            fontSize = if (selected) 16.sp else 13.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) skin.text else skin.textMuted
                        )
                        Spacer(Modifier.height(3.dp))
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(2.5.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (selected) skin.accent else Color.Transparent)
                        )
                    }
                }
            }
            LxSourceMicroPill(
                scriptName = scriptName,
                qualityBadge = qualityBadge,
                importing = importing,
                onClick = onPickScript
            )
        }
    }
}

@Composable
private fun LuminousHeaderSection(
    scriptName: String?,
    qualityBadge: String,
    importing: Boolean,
    platforms: List<LxPlatform>,
    currentPlatform: LxPlatform,
    homeSectionTab: Int,
    query: String,
    onPickScript: () -> Unit,
    onSelectPlatform: (String) -> Unit,
    onSelectSectionTab: (Int) -> Unit,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClearQuery: () -> Unit,
    showScriptEntry: Boolean,
    onOpenScriptLibrary: (() -> Unit)?
) {
    val skin = LocalSkin.current
    var showPlatformMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 6.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LxPureSearchBar(
            query = query,
            placeholder = "搜索${currentPlatform.displayName}歌曲或歌单",
            onQueryChange = onQueryChange,
            onSearch = onSearch,
            onClearQuery = onClearQuery
        )

        // 搜索框下方：左侧平台快切钮，右侧音源选择胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(skin.text)
                        .clickable { showPlatformMenu = true }
                        .padding(horizontal = 13.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${currentPlatform.displayName} ▾",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.bg
                    )
                }
                DropdownMenu(
                    expanded = showPlatformMenu,
                    onDismissRequest = { showPlatformMenu = false },
                    modifier = Modifier.background(skin.surface)
                ) {
                    platforms.forEach { p ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = p.displayName,
                                    color = if (p.id == currentPlatform.id) skin.accent else skin.text,
                                    fontWeight = if (p.id == currentPlatform.id) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                showPlatformMenu = false
                                onSelectPlatform(p.id)
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            LxSourceMicroPill(
                scriptName = scriptName,
                qualityBadge = qualityBadge,
                importing = importing,
                onClick = onPickScript
            )
        }
    }
}

@Composable
private fun LxSearchBar(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dpadMode = isDpadNavigationMode()
    val barShape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp)
            .tvFocusHighlight(shape = barShape, borderWidth = 2.dp, focusedScale = 1.01f, includeChildren = true)
            .clip(barShape)
            .background(skin.surface2)
            .border(1.dp, skin.border2, barShape)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(SonanceIcons.Search, null, tint = skin.textMuted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = skin.text),
                cursorBrush = SolidColor(skin.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                            Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                            Key.DirectionLeft -> if (query.isEmpty()) focusManager.moveFocus(FocusDirection.Left) else false
                            Key.DirectionRight -> if (query.isEmpty()) focusManager.moveFocus(FocusDirection.Right) else false
                            Key.Enter, Key.DirectionCenter, Key.NumPadEnter -> {
                                if (dpadMode) {
                                    if (query.isNotBlank()) onSearch() else keyboard?.show()
                                    true
                                } else false
                            }
                            else -> false
                        }
                    }
            )
        }
        if (query.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClear),
                contentAlignment = Alignment.Center
            ) {
                Icon(SonanceIcons.Close, "清空", tint = skin.textMuted, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(4.dp))
            PillButton(label = "搜索", compact = true, onClick = onSearch)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LxExploreBody(
    vm: SonanceViewModel,
    visualStyle: LxVisualStyle,
    onOpenSheet: (LxSheetDetailTarget) -> Unit
) {
    val skin = LocalSkin.current
    val dpadMode = isDpadNavigationMode()

    fun openSheetSummary(s: LxSheetSummary) {
        onOpenSheet(
            LxSheetDetailTarget(
                id = s.id,
                platform = s.platform,
                title = s.name,
                subtitle = s.creatorName,
                coverUrl = s.coverUrl,
                isBoard = false
            )
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    val gridCols = tvAdaptiveGridColumns(maxWidth)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (vm.lxHomeSectionTab == 0) {
            when {
                vm.lxHomeSheetsLoading -> item(key = "sheets_loading") {
                    Box(Modifier.fillMaxWidth().height(220.dp)) {
                        LoadingState(title = "正在加载精选歌单…")
                    }
                }
                vm.lxHomeSheetsError != null -> item(key = "sheets_error") {
                    EmptyState(
                        icon = SonanceIcons.Album,
                        title = vm.lxHomeSheetsError ?: "歌单加载失败",
                        subtitle = "请检查网络或切换其他曲库平台",
                        actionLabel = "重试",
                        onAction = { vm.loadLxHome(force = true) },
                        modifier = Modifier.fillMaxWidth().height(220.dp)
                    )
                }
                vm.lxHomeSheets.isEmpty() -> item(key = "sheets_empty") {
                    EmptyState(
                        icon = SonanceIcons.Album,
                        title = "暂无歌单",
                        subtitle = "试试其他分类标签或搜索歌单关键词",
                        modifier = Modifier.fillMaxWidth().height(200.dp)
                    )
                }
                visualStyle == LxVisualStyle.NOCTURNE -> {
                    // 方案一：暗夜流光画廊（横滑画报轮播 + 极简文字标签 + 无框封面双列）
                    val featured = vm.lxHomeSheets.take(4)
                    val gallery = if (vm.lxHomeSheets.size > 4) vm.lxHomeSheets.drop(4) else vm.lxHomeSheets

                    item(key = "nocturne_carousel") {
                        val carouselState = rememberLazyListState()
                        LaunchedEffect(vm.lxPlatform, vm.lxSelectedSheetTag?.id, featured.firstOrNull()?.id) {
                            carouselState.scrollToItem(0)
                        }
                        LazyRow(
                            state = carouselState,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)
                        ) {
                            itemsIndexed(featured, key = { idx, it -> "feat_${idx}_${it.id}" }) { _, sheet ->
                                NocturneFeatureCard(
                                    sheet = sheet,
                                    onClick = { openSheetSummary(sheet) }
                                )
                            }
                        }
                    }

                    item(key = "nocturne_section_head") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "精选歌单",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = skin.text
                            )
                            Spacer(Modifier.width(12.dp))
                            if (vm.lxSheetTags.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    vm.lxSheetTags.forEach { tag ->
                                        val selected = vm.lxSelectedSheetTag?.id == tag.id && vm.lxSelectedSheetTag?.name == tag.name
                                        Text(
                                            text = tag.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) skin.accent else skin.textMuted,
                                            modifier = Modifier
                                                .clickable { vm.selectLxSheetTag(tag) }
                                                .padding(vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val rows = gallery.chunked(gridCols)
                    itemsIndexed(
                        items = rows,
                        key = { idx, pair -> "sheet_row_${idx}_${pair.first().id}" }
                    ) { _, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(13.dp)
                        ) {
                            pair.forEach { s ->
                                LxGalleryCard(
                                    sheet = s,
                                    darkStyle = true,
                                    onClick = { openSheetSummary(s) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(gridCols - pair.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                else -> {
                    // 方案二：宣纸雾光空间（下划线分类条 + 首推杂志横幅 + 浮影无框双列）
                    if (vm.lxSheetTags.isNotEmpty()) {
                        item(key = "luminous_tags") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                vm.lxSheetTags.forEach { tag ->
                                    val selected = vm.lxSelectedSheetTag?.id == tag.id && vm.lxSelectedSheetTag?.name == tag.name
                                    Column(
                                        modifier = Modifier.clickable { vm.selectLxSheetTag(tag) },
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = tag.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) skin.text else skin.textMuted
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Box(
                                            modifier = Modifier
                                                .width(18.dp)
                                                .height(2.dp)
                                                .background(if (selected) skin.accent else Color.Transparent)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val leadSheet = vm.lxHomeSheets.firstOrNull()
                    if (leadSheet != null) {
                        item(key = "luminous_lead_${leadSheet.id}") {
                            Box(Modifier.padding(horizontal = 16.dp)) {
                                LuminousLeadBanner(
                                    sheet = leadSheet,
                                    onClick = { openSheetSummary(leadSheet) }
                                )
                            }
                        }
                    }

                    val rest = if (vm.lxHomeSheets.size > 1) vm.lxHomeSheets.drop(1) else emptyList()
                    val rows = rest.chunked(gridCols)
                    itemsIndexed(
                        items = rows,
                        key = { idx, pair -> "sheet_row_${idx}_${pair.first().id}" }
                    ) { _, pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            pair.forEach { s ->
                                LxGalleryCard(
                                    sheet = s,
                                    darkStyle = false,
                                    onClick = { openSheetSummary(s) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(gridCols - pair.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        } else {
            when {
                vm.lxToplistsLoading -> item(key = "boards_loading") {
                    Box(Modifier.fillMaxWidth().height(220.dp)) {
                        LoadingState(title = "正在加载排行榜…")
                    }
                }
                vm.lxToplistsError != null -> item(key = "boards_error") {
                    EmptyState(
                        icon = SonanceIcons.EqualizerBars,
                        title = vm.lxToplistsError ?: "排行榜加载失败",
                        subtitle = "请检查网络连接后重试",
                        actionLabel = "重试",
                        onAction = { vm.loadLxHome(force = true) },
                        modifier = Modifier.fillMaxWidth().height(220.dp)
                    )
                }
                vm.lxToplists.isEmpty() -> item(key = "boards_empty") {
                    EmptyState(
                        icon = SonanceIcons.EqualizerBars,
                        title = "暂无榜单数据",
                        subtitle = "当前平台暂未返回榜单",
                        modifier = Modifier.fillMaxWidth().height(200.dp)
                    )
                }
                else -> {
                    vm.lxToplists.forEach { group ->
                        item(key = "group_${group.title}") {
                            Text(
                                group.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = skin.text,
                                modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp)
                            )
                        }
                        val rows = group.boards.chunked(gridCols)
                        itemsIndexed(
                            items = rows,
                            key = { idx, pair -> "board_${group.title}_${idx}_${pair.first().id}" }
                        ) { _, pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { board ->
                                    LxBoardCard(
                                        board = board,
                                        onClick = {
                                            onOpenSheet(
                                                LxSheetDetailTarget(
                                                    id = board.id,
                                                    platform = board.platform,
                                                    title = board.name,
                                                    subtitle = board.intro,
                                                    coverUrl = board.coverUrl,
                                                    isBoard = true,
                                                    boardPeriod = board.period
                                                )
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(gridCols - pair.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun LxSongSearchBody(
    vm: SonanceViewModel,
    platform: LxPlatform,
    playerState: PlayerUiState,
    onLongClickTrack: (RemoteTrack) -> Unit
) {
    val skin = LocalSkin.current
    when {
        vm.lxSongSearching -> LoadingState(title = "正在搜索${platform.displayName}单曲…")
        vm.lxSongError != null -> EmptyState(
            icon = SonanceIcons.Search,
            title = vm.lxSongError ?: "搜索失败",
            subtitle = "请检查网络或切换平台后重试",
            actionLabel = "重试",
            onAction = { vm.searchLx() }
        )
        vm.lxSongResults.isEmpty() -> EmptyState(
            icon = SonanceIcons.Music,
            title = "未找到相关单曲",
            subtitle = "可尝试更换关键词或切换顶部音乐平台"
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            item(key = "count_hint") {
                val totalText = if (vm.lxSongTotal > 0) "共 ${vm.lxSongTotal} 首 · " else ""
                Text(
                    "${totalText}已加载 ${vm.lxSongResults.size} 首 · 长按单曲可入队或下载",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            itemsIndexed(
                items = vm.lxSongResults,
                key = { idx, t -> "${idx}_${platform.id}:${t.remoteId}" }
            ) { index, track ->
                val songId = remoteSongId(platform.sourceId, track.remoteId)
                OnlineTrackRow(
                    track = track,
                    thumbUrl = track.coverUrl,
                    sourceLabel = platform.shortLabel,
                    downloaded = vm.isLxTrackDownloaded(platform.id, track),
                    isCurrent = playerState.mediaId == songId,
                    isPlaying = playerState.isPlaying,
                    onLongClick = { onLongClickTrack(track) },
                    onClick = { vm.playLxTrackAt(vm.lxSongResults, index, platform.id) }
                )
            }
            if (vm.lxSongHasMore) {
                item(key = "load_more_songs") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        PillButton(
                            label = if (vm.lxSongLoadingMore) "正在加载…" else "加载更多单曲",
                            enabled = !vm.lxSongLoadingMore,
                            filled = false,
                            onClick = { vm.loadMoreLx() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LxSheetSearchBody(
    vm: SonanceViewModel,
    onOpenSheet: (LxSheetSummary) -> Unit
) {
    when {
        vm.lxSheetSearching -> LoadingState(title = "正在搜索歌单…")
        vm.lxSheetError != null -> EmptyState(
            icon = SonanceIcons.Album,
            title = vm.lxSheetError ?: "歌单搜索失败",
            subtitle = "请检查网络或切换平台后重试",
            actionLabel = "重试",
            onAction = { vm.searchLx() }
        )
        vm.lxSheetResults.isEmpty() -> EmptyState(
            icon = SonanceIcons.Album,
            title = "未找到相关歌单",
            subtitle = "可尝试更换关键词或切换顶部音乐平台"
        )
        else -> {
            val rows = vm.lxSheetResults.chunked(2)
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(
                    items = rows,
                    key = { idx, pair -> "search_sheet_${idx}_${pair.first().id}" }
                ) { _, pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { s ->
                            LxSquareCard(
                                title = s.name,
                                subtitle = buildString {
                                    if (s.creatorName.isNotBlank()) append(s.creatorName)
                                    if (s.trackCount > 0) {
                                        if (isNotEmpty()) append(" · ")
                                        append("${s.trackCount}首")
                                    }
                                },
                                coverUrl = s.coverUrl,
                                seed = "lx_sheet_${s.id}",
                                onClick = { onOpenSheet(s) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                if (vm.lxSheetHasMore) {
                    item(key = "load_more_sheets") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            PillButton(
                                label = if (vm.lxSheetLoadingMore) "正在加载…" else "加载更多歌单",
                                enabled = !vm.lxSheetLoadingMore,
                                filled = false,
                                onClick = { vm.loadMoreLx() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LxArtistSearchBody(
    vm: SonanceViewModel,
    platform: LxPlatform,
    playerState: PlayerUiState,
    onLongClickTrack: (RemoteTrack) -> Unit
) {
    val skin = LocalSkin.current
    var selectedArtist by remember(vm.lxQuery, platform.id) { mutableStateOf<String?>(null) }

    val artistGroups = remember(vm.lxSongResults, vm.lxQuery) {
        val queryLower = vm.lxQuery.trim().lowercase()
        val grouped = linkedMapOf<String, MutableList<RemoteTrack>>()
        vm.lxSongResults.forEach { track ->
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
        vm.lxSongSearching -> LoadingState(title = "正在搜索${platform.displayName}歌手…")
        vm.lxSongError != null -> EmptyState(
            icon = SonanceIcons.Search,
            title = vm.lxSongError ?: "搜索失败",
            subtitle = "请检查网络或切换平台后重试",
            actionLabel = "重试",
            onAction = { vm.searchLx() }
        )
        artistGroups.isEmpty() -> EmptyState(
            icon = SonanceIcons.Users,
            title = "未找到相关歌手",
            subtitle = "可尝试更换关键词或切换音乐平台"
        )
        selectedArtist != null -> {
            val artistName = selectedArtist!!
            val seedTracks = artistGroups.firstOrNull { it.first == artistName }?.second.orEmpty()
            var artistTracks by remember(artistName, platform.id) { mutableStateOf(seedTracks) }
            var artistLoading by remember(artistName, platform.id) { mutableStateOf(false) }
            var artistLoadingMore by remember(artistName, platform.id) { mutableStateOf(false) }
            var artistHasMore by remember(artistName, platform.id) { mutableStateOf(false) }
            var artistOffset by remember(artistName, platform.id) { mutableStateOf(0) }
            val artistScope = androidx.compose.runtime.rememberCoroutineScope()

            LaunchedEffect(artistName, platform.id) {
                artistLoading = true
                val page = vm.fetchLxArtistTracksPage(platform.id, artistName, 0)
                artistLoading = false
                if (page != null && page.tracks.isNotEmpty()) {
                    val lower = artistName.lowercase()
                    val matched = page.tracks.filter { it.artist.lowercase().contains(lower) }
                        .ifEmpty { page.tracks }
                    val seen = HashSet<String>()
                    val merged = mutableListOf<RemoteTrack>()
                    (seedTracks + matched).forEach { t ->
                        if (seen.add(t.remoteId)) merged += t
                    }
                    artistTracks = merged
                    artistOffset = page.tracks.size
                    artistHasMore = page.hasMore(0, page.tracks.size.coerceAtLeast(30))
                }
            }

            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedArtist = null }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(SonanceIcons.ArrowLeft, "返回歌手列表", tint = skin.text, modifier = Modifier.size(18.dp))
                    Text(
                        text = "$artistName · ${artistTracks.size} 首歌曲",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.text
                    )
                    if (artistLoading) {
                        Spacer(Modifier.width(6.dp))
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 1.6.dp,
                            color = skin.accent
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 2.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = artistTracks,
                        key = { idx, t -> "artist_${artistName}_${idx}_${t.remoteId}" }
                    ) { index, track ->
                        val songId = remoteSongId(platform.sourceId, track.remoteId)
                        OnlineTrackRow(
                            track = track,
                            thumbUrl = track.coverUrl,
                            sourceLabel = platform.shortLabel,
                            downloaded = vm.isLxTrackDownloaded(platform.id, track),
                            isCurrent = playerState.mediaId == songId,
                            isPlaying = playerState.isPlaying,
                            onLongClick = { onLongClickTrack(track) },
                            onClick = { vm.playLxTrackAt(artistTracks, index, platform.id) }
                        )
                    }
                    if (artistHasMore) {
                        item(key = "artist_load_more") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                PillButton(
                                    label = if (artistLoadingMore) "正在加载…" else "加载更多歌曲",
                                    enabled = !artistLoadingMore,
                                    filled = false,
                                    onClick = {
                                        if (artistLoadingMore) return@PillButton
                                        artistLoadingMore = true
                                        artistScope.launch {
                                            val page = vm.fetchLxArtistTracksPage(platform.id, artistName, artistOffset)
                                            artistLoadingMore = false
                                            if (page != null && page.tracks.isNotEmpty()) {
                                                val lower = artistName.lowercase()
                                                val matched = page.tracks.filter { it.artist.lowercase().contains(lower) }
                                                    .ifEmpty { page.tracks }
                                                val seen = artistTracks.mapTo(HashSet()) { it.remoteId }
                                                val added = matched.filter { seen.add(it.remoteId) }
                                                if (added.isNotEmpty()) {
                                                    artistTracks = artistTracks + added
                                                }
                                                artistOffset += page.tracks.size
                                                artistHasMore = page.hasMore(artistOffset - page.tracks.size, page.tracks.size.coerceAtLeast(30))
                                            } else {
                                                artistHasMore = false
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
        else -> {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(artistGroups, key = { idx, pair -> "artist_card_${idx}_${pair.first}" }) { _, (name, tracks) ->
                    val cover = rememberRemoteCover(tracks.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl, 240)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(skin.surface2.copy(alpha = 0.78f))
                            .border(1.dp, skin.border, RoundedCornerShape(14.dp))
                            .clickable { selectedArtist = name }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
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
                                PlaceholderCover(seed = "artist_$name", showMark = false, modifier = Modifier.fillMaxSize())
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = skin.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${tracks.size} 首匹配歌曲 · ${platform.shortLabel}",
                                style = MaterialTheme.typography.labelSmall,
                                color = skin.textMuted
                            )
                        }
                        Text(
                            text = "查看 ▸",
                            style = MaterialTheme.typography.labelSmall,
                            color = skin.accent
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NocturneFeatureCard(
    sheet: LxSheetSummary,
    onClick: () -> Unit
) {
    val cover = rememberRemoteCover(sheet.coverUrl, 480)
    Box(
        modifier = Modifier
            .width(262.dp)
            .height(164.dp)
            .tvFocusHighlight(shape = RoundedCornerShape(22.dp), borderWidth = 2.5.dp, focusedScale = 1.03f)
            .clip(RoundedCornerShape(22.dp))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        if (cover != null) {
            Image(
                bitmap = cover,
                contentDescription = sheet.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PlaceholderCover(seed = "lx_feat_${sheet.id}", showMark = true, modifier = Modifier.fillMaxSize())
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0xFF080A0E).copy(alpha = 0.10f),
                        0.48f to Color(0xFF080A0E).copy(alpha = 0.38f),
                        1.0f to Color(0xFF080A0E).copy(alpha = 0.92f)
                    )
                )
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color(0xFF0C0E14).copy(alpha = 0.55f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                        .padding(horizontal = 9.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (sheet.trackCount > 0) "编辑精选 · ${sheet.trackCount} 首" else "编辑精选",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.92f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        SonanceIcons.Play,
                        contentDescription = "播放",
                        tint = Color(0xFF0A0C10),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column {
                Text(
                    text = sheet.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    lineHeight = 20.sp,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (sheet.creatorName.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = sheet.creatorName,
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.68f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LuminousLeadBanner(
    sheet: LxSheetSummary,
    onClick: () -> Unit
) {
    val cover = rememberRemoteCover(sheet.coverUrl, 520)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(132.dp)
            .tvFocusHighlight(shape = RoundedCornerShape(20.dp), borderWidth = 2.5.dp, focusedScale = 1.02f)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        if (cover != null) {
            Image(
                bitmap = cover,
                contentDescription = sheet.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            PlaceholderCover(seed = "lx_lead_${sheet.id}", showMark = true, modifier = Modifier.fillMaxSize())
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color(0xFF141210).copy(alpha = 0.90f),
                        0.55f to Color(0xFF141210).copy(alpha = 0.52f),
                        1.0f to Color(0xFF141210).copy(alpha = 0.14f)
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (sheet.trackCount > 0) "CURATED · ${sheet.trackCount} 首" else "CURATED",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp,
                    color = Color(0xFFE6B88A)
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    text = sheet.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (sheet.creatorName.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = sheet.creatorName,
                        fontSize = 11.5.sp,
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    SonanceIcons.Play,
                    contentDescription = "播放",
                    tint = Color(0xFF1A1917),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun LxGalleryCard(
    sheet: LxSheetSummary,
    darkStyle: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val cover = rememberRemoteCover(sheet.coverUrl, 360)
    Column(
        modifier = modifier
            .tvFocusHighlight(shape = RoundedCornerShape(16.dp), borderWidth = 2.5.dp, focusedScale = 1.03f)
            .clickable(onClick = onClick)
            .padding(bottom = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(skin.surface3)
                .then(
                    if (darkStyle) {
                        Modifier.border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                    } else {
                        Modifier
                    }
                )
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = sheet.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PlaceholderCover(seed = "lx_sheet_${sheet.id}", showMark = true, modifier = Modifier.fillMaxSize())
            }
            if (sheet.trackCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFF080A0E).copy(alpha = 0.58f))
                        .padding(horizontal = 7.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${sheet.trackCount} 首",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.90f)
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = sheet.name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = skin.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (sheet.creatorName.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = sheet.creatorName,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LxSquareCard(
    title: String,
    subtitle: String,
    coverUrl: String?,
    seed: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val cover = rememberRemoteCover(coverUrl, 360)
    Column(
        modifier = modifier
            .tvFocusHighlight(shape = RoundedCornerShape(10.dp), borderWidth = 2.5.dp, focusedScale = 1.03f)
            .clip(RoundedCornerShape(10.dp))
            .background(skin.surface2)
            .border(1.dp, skin.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(8.dp))
                .background(skin.surface3)
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PlaceholderCover(seed = seed, showMark = true, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = skin.text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LxBoardCard(
    board: LxBoard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LxSquareCard(
        title = board.name,
        subtitle = board.intro.ifBlank { "排行榜单" },
        coverUrl = board.coverUrl,
        seed = "lx_board_${board.platform}_${board.id}",
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun LxScriptPickerDialog(
    vm: SonanceViewModel,
    onImportLocalClick: () -> Unit,
    onImportUrlClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface2.solidSurface(),
        titleContentColor = skin.text,
        textContentColor = skin.textMuted,
        title = { Text(if (vm.lxScripts.isEmpty()) "导入洛雪音源脚本" else "切换洛雪音源脚本") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (vm.lxScripts.isEmpty()) {
                    Text(
                        "尚未导入任何洛雪 .js 音源脚本，可从本地文件选择或直接输入直链 URL 导入。",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    vm.lxScripts.forEach { rec ->
                        val active = rec.id == vm.lxActiveScriptId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) skin.accentGlow else skin.surface3)
                                .border(
                                    1.dp,
                                    if (active) skin.accent else skin.border,
                                    RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    vm.selectLxScript(rec.id)
                                    onDismiss()
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    rec.meta.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = skin.text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = rec.displayVersionLine()
                                if (sub.isNotBlank()) {
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = skin.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (active) {
                                Icon(SonanceIcons.Check, null, tint = skin.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onImportUrlClick) { Text("URL 导入", color = skin.accent) }
                TextButton(onClick = onImportLocalClick) { Text("本地 .js", color = skin.accent) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = skin.textMuted) }
        }
    )
}

@Composable
internal fun LxImportUrlDialog(
    importing: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    val clipboard = LocalClipboardManager.current
    var urlInput by remember { mutableStateOf("") }

    val trimmed = urlInput.trim().trim('"', '\'', '“', '”', '<', '>')
    val hasSchemeError = trimmed.isNotEmpty() &&
        !trimmed.startsWith("http://", ignoreCase = true) &&
        !trimmed.startsWith("https://", ignoreCase = true)
    val canSubmit = !importing && trimmed.isNotEmpty() && !hasSchemeError

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface2.solidSurface(),
        titleContentColor = skin.text,
        textContentColor = skin.textMuted,
        title = { Text("通过 URL 导入洛雪音源") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "请输入标准洛雪 v2（globalThis.lx）.js 脚本的 http / https 直链，导入后将自动校验并启用。",
                    style = MaterialTheme.typography.bodySmall,
                    color = skin.textMuted
                )
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = {
                        Text(
                            "https://example.com/lx-source.js",
                            style = MaterialTheme.typography.bodySmall,
                            color = skin.textDim
                        )
                    },
                    maxLines = 4,
                    isError = hasSchemeError,
                    textStyle = MaterialTheme.typography.bodySmall,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { if (canSubmit) onConfirm(trimmed) }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = skin.accent,
                        unfocusedBorderColor = skin.border2,
                        errorBorderColor = MaterialTheme.colorScheme.error,
                        focusedTextColor = skin.text,
                        unfocusedTextColor = skin.text,
                        cursorColor = skin.accent
                    )
                )
                if (hasSchemeError) {
                    Text(
                        "仅支持 http:// 或 https:// 开头的脚本直链",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (urlInput.isNotEmpty()) {
                        TextButton(onClick = { urlInput = "" }) {
                            Text("清空", style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
                        }
                    }
                    TextButton(
                        onClick = {
                            val clip = clipboard.getText()?.text?.trim().orEmpty()
                            if (clip.isNotEmpty()) urlInput = clip
                        }
                    ) {
                        Text("从剪贴板粘贴", style = MaterialTheme.typography.labelSmall, color = skin.accent)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSubmit,
                onClick = { onConfirm(trimmed) }
            ) {
                Text(
                    if (importing) "导入中…" else "导入",
                    color = if (canSubmit) skin.accent else skin.textDim
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = skin.textMuted) }
        }
    )
}

@Composable
internal fun LxTrackActionDialog(
    track: RemoteTrack,
    downloaded: Boolean,
    onPlayNow: () -> Unit,
    onEnqueue: () -> Unit,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val skin = LocalSkin.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = skin.surface2.solidSurface(),
        titleContentColor = skin.text,
        textContentColor = skin.textMuted,
        title = {
            Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val subtitle = listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = skin.textMuted)
                }
                val unavailableLabel = track.unavailableReason ?: "暂无可播音源"
                if (!track.playable) {
                    Text(
                        text = "$unavailableLabel，不支持播放或下载",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textMuted
                    )
                }
                LxDialogActionItem(
                    icon = SonanceIcons.Play,
                    label = "立即播放",
                    enabled = track.playable,
                    onClick = onPlayNow
                )
                LxDialogActionItem(
                    icon = SonanceIcons.Queue,
                    label = "加入播放队列",
                    enabled = track.playable,
                    onClick = onEnqueue
                )
                LxDialogActionItem(
                    icon = SonanceIcons.Download,
                    label = when {
                        downloaded -> "已下载到本地曲库"
                        !track.playable -> "不可下载（$unavailableLabel）"
                        else -> "下载这首歌到本地"
                    },
                    enabled = track.playable && !downloaded,
                    onClick = onDownload
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = skin.textMuted) }
        }
    )
}

@Composable
private fun LxDialogActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clip(RoundedCornerShape(8.dp))
            .background(skin.surface3)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            null,
            tint = if (enabled) skin.accent else skin.textMuted,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) skin.text else skin.textMuted
        )
    }
}
