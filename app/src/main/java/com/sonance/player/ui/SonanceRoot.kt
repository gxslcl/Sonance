package com.sonance.player.ui

import com.sonance.player.ui.screens.DlnaCastSheet
import com.sonance.player.ui.screens.DlnaHubScreen

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import com.sonance.player.ui.components.LocalSearchFocusTracker
import com.sonance.player.ui.components.SearchFocusTracker
import com.sonance.player.ui.components.supportsHardwareRenderBlur
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineStart
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonance.player.ScanState
import com.sonance.player.SonanceViewModel
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.CustomBackdropStore
import com.sonance.player.data.LaunchCoverSnapshot
import com.sonance.player.data.LibraryTab
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.OnlineMode
import com.sonance.player.data.PlayerSheetStyle
import com.sonance.player.data.Prefs
import com.sonance.player.data.RemotePlaylist
import com.sonance.player.data.Song
import com.sonance.player.data.SongMetaEditor
import com.sonance.player.data.formatDuration
import com.sonance.player.data.formatSize
import com.sonance.player.data.lx.LxPlatform
import com.sonance.player.data.lx.LxSheetDetailTarget
import com.sonance.player.playback.BiliVideoSession
import com.sonance.player.playback.PlayerUiState
import com.sonance.player.ui.components.AppTopBar
import com.sonance.player.ui.components.ArtTransition
import com.sonance.player.ui.components.BiliFloatWindow
import com.sonance.player.ui.components.EmptyState
import com.sonance.player.ui.components.FullPlayer
import com.sonance.player.ui.components.GlassBackdrop
import com.sonance.player.ui.components.artBandColors
import com.sonance.player.ui.components.buildBgProfile
import com.sonance.player.ui.components.ensureReadable
import com.sonance.player.ui.components.equalizeScrimAlphas
import com.sonance.player.ui.components.IconAction
import com.sonance.player.ui.components.LocalDenseLayout
import com.sonance.player.ui.components.MiniPlayer
import com.sonance.player.ui.components.captureBackdropForGlass
import com.sonance.player.ui.components.MenuRow
import com.sonance.player.ui.components.NowPlayingPanel
import com.sonance.player.ui.components.PillButton
import com.sonance.player.ui.components.PlayerBar
import com.sonance.player.ui.components.PlayerLayer
import com.sonance.player.ui.components.PlayerListBackdrop
import com.sonance.player.ui.components.SideNavigation
import com.sonance.player.ui.components.SongAudioSpecCard
import com.sonance.player.ui.components.ToastHost
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.screens.AlbumsScreen
import com.sonance.player.ui.screens.AddToPlaylistSheet
import com.sonance.player.ui.screens.ArtistsScreen
import com.sonance.player.ui.screens.BiliCacheScreen
import com.sonance.player.ui.screens.FavoritesScreen
import com.sonance.player.ui.screens.FoldersScreen
import com.sonance.player.ui.screens.LibraryPagerScreen
import com.sonance.player.ui.screens.ListenStatsScreen
import com.sonance.player.ui.screens.LxOnlineScreen
import com.sonance.player.ui.screens.ScriptOnlineScreen
import com.sonance.player.ui.screens.LxSheetDetailScreen
import com.sonance.player.ui.screens.OnlinePlaylistScreen
import com.sonance.player.ui.screens.OnlineScreen
import com.sonance.player.ui.screens.RecentScreen
import com.sonance.player.ui.screens.SettingsScreen
import com.sonance.player.ui.screens.SongCollectionScreen
import com.sonance.player.ui.screens.SongsScreen
import com.sonance.player.ui.screens.UserPlaylistsScreen
import com.sonance.player.ui.screens.isSongListTab
import com.sonance.player.ui.screens.pagerShortLabel
import com.sonance.player.ui.sheets.EqualizerStudioScreen
import com.sonance.player.ui.sheets.QueueSheet
import com.sonance.player.ui.sheets.SleepTimerSheet
import com.sonance.player.ui.theme.GlassStyle
import com.sonance.player.ui.theme.LocalPrefs
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.LocalMotionConfig
import com.sonance.player.ui.theme.MiniPlayerStyle
import com.sonance.player.ui.theme.MotionConfig
import com.sonance.player.ui.theme.SonanceTheme
import com.sonance.player.ui.theme.glassCardBorder
import com.sonance.player.ui.theme.pageTransitionSpec
import com.sonance.player.ui.theme.resolveSheetTargetOpen
import com.sonance.player.ui.theme.sheetSpringSpec
import com.sonance.player.ui.theme.softPillBg
import com.sonance.player.ui.theme.solidSurface
import com.sonance.player.ui.vinyl.VinylWebScreen
import com.sonance.player.ui.wall.NativeCoverWallScreen
import com.sonance.player.ui.components.CoverPickerDialog

/* ============================================================
 * 自适应断点
 * ============================================================ */

enum class LayoutMode { COMPACT, MEDIUM, EXPANDED }

private fun resolveLayout(widthDp: Int, heightDp: Int): LayoutMode = when {
    widthDp < 600 -> LayoutMode.COMPACT
    widthDp < 960 -> LayoutMode.MEDIUM
    else -> LayoutMode.EXPANDED
}

/**
 * 按条件隐藏/恢复状态栏。
 *
 * 隐藏之后系统不再派发 `statusBars` insets，Compose 的 `statusBarsPadding()`
 * 会自动归零 —— 于是播放页顶栏、歌词页、律动柱那几处 padding 一起失效，
 * 内容自己顶到屏幕最上沿，**不需要改任何一处布局代码**。
 *
 * 只隐藏 statusBars，不动 navigationBars：横屏手势条还在，返回操作不会丢。
 * 用 `BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE`，用户下拉仍能临时看到时间/通知。
 */
@Composable
private fun PlayerStatusBarImmersive(enabled: Boolean) {
    val view = LocalView.current

    fun apply(hide: Boolean) {
        val window = (view.context as? Activity)?.window ?: return
        val controller = WindowCompat.getInsetsController(window, view)
        if (hide) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    DisposableEffect(enabled) {
        apply(enabled)
        onDispose {
            // 组合销毁（退出页面 / Activity 结束）一定把状态栏还回去，
            // 否则整个应用此后都没有状态栏
            apply(false)
        }
    }

    // 切后台再回来时，系统可能已经把状态栏恢复了；重新对齐一次。
    // ON_STOP 主动恢复，避免把「隐藏」状态带到最近任务列表/其他界面。
    LifecycleEventEffect(Lifecycle.Event.ON_START) { apply(enabled) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { apply(false) }
}

sealed interface Detail {
    data class AlbumDetail(val albumId: Long) : Detail
    data class ArtistDetail(val name: String) : Detail
    data class FolderDetail(val path: String) : Detail

    /**
     * B 站离线缓存（平板布局专有）。
     *
     * 不用 LibraryTab 是有意的：它只存在于宽屏侧栏，如果做成 tab，`lastTab`
     * 就会把一个手机布局下不存在的值持久化下来，下次在手机上冷启动会落到空页面。
     */
    data object BiliCache : Detail

    /** D-LAN（DLNA / UPnP 局域网曲库与无线投屏） */
    data object Dlna : Detail

    /** WebDAV 云盘与私有 NAS 音乐浏览 */
    data object WebDav : Detail

    /**
     * 在线歌单详情。
     *
     * 直接带上 [RemotePlaylist] 本身，而不是一个 id：详情页的标题 / 封面 / 曲目数
     * 都要用它，而歌单**不在任何本地查找表里**（不像专辑 / 艺术家能按 id 反查）。
     */
    data class PlaylistDetail(val playlist: RemotePlaylist) : Detail

    /** 洛雪模式歌单 / 排行榜详情页（独立页面，与内置模式隔离）。 */
    data class LxSheetDetail(val target: LxSheetDetailTarget) : Detail
}

private data class ContentStageKey(
    val detail: Detail?,
    val nonPagerTab: LibraryTab?
)

/* ============================================================
 * 根
 * ============================================================ */

@Composable
fun SonanceRoot(vm: SonanceViewModel) {
    // 进程级前后台：视频浮动/后台续播行为按「整个应用是否退到后台」判断，
    // 而不是单看某个 Activity（视频全屏页盖住主界面时应用仍是前台）
    val hostContext = LocalContext.current
    val appContext = hostContext.applicationContext
    // 应用级屏幕常亮（不锁屏）：作用于 Activity Window，与歌词页局部 keepScreenOn 互不覆盖
    DisposableEffect(hostContext, vm.keepScreenOn) {
        var ctx = hostContext
        while (ctx is android.content.ContextWrapper && ctx !is android.app.Activity) {
            ctx = ctx.baseContext
        }
        val window = (ctx as? android.app.Activity)?.window
        if (vm.keepScreenOn) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    DisposableEffect(Unit) {
        val session = BiliVideoSession.of(appContext)
        val owner = androidx.lifecycle.ProcessLifecycleOwner.get()
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    session.onAppBackground()
                    vm.onAppBackground()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    session.onAppForeground()
                    vm.onAppForeground()
                }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    // 主题跟随系统：观察系统深浅色，开启跟随时在亮/暗两套皮肤间自动切换。
    // 键里带上两个槽位 id，用户在设置里改亮/暗皮肤时也会立即重算套用。
    val systemDark = isSystemInDarkTheme()
    LaunchedEffect(systemDark, vm.skinFollowSystem, vm.skinLightId, vm.skinDarkId) {
        vm.onSystemThemeMaybeChanged(systemDark)
    }

    val prefsSingleton = remember(appContext) { Prefs(appContext) }
    val motionConfig = MotionConfig(
        feel = vm.motionFeel,
        sheetStyle = vm.playerSheetStyle,
        pageStyle = vm.pageTransitionStyle,
        touchSpringFeedback = vm.touchSpringFeedback,
        playerCoverCornerDp = vm.playerCoverCornerDp,
        miniSwipeUpToOpen = vm.miniSwipeUpToOpen
    )

    CompositionLocalProvider(
        LocalPrefs provides prefsSingleton,
        LocalMotionConfig provides motionConfig
    ) {
        SonanceTheme(vm.skin, fontScaleMultiplier = vm.appFontSize.scale) {
            val rawPlayerState by vm.player.state.collectAsStateWithLifecycle()
            val playerState = remember(
                rawPlayerState,
                vm.dlnaActiveRenderer,
                vm.dlnaTransportState,
                vm.dlnaCastDurationMs
            ) {
                vm.effectivePlayerState(rawPlayerState)
            }
            PermissionGate(vm) {
                Shell(vm, playerState)
                if (vm.showDownloadManager) {
                    com.sonance.player.ui.sheets.DownloadManagerSheet(
                        vm = vm,
                        onDismiss = { vm.closeDownloadManager() }
                    )
                }
            }
        }
    }
}

/* ============================================================
 * 权限门
 * ============================================================ */

@Composable
private fun PermissionGate(vm: SonanceViewModel, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val permission = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        )
    }

    val notifyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val mediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        granted = ok
        if (ok && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val prefs = com.sonance.player.data.Prefs(context)
            val notifyGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifyGranted && !prefs.hasRequestedNotificationPermission) {
                prefs.hasRequestedNotificationPermission = true
                runCatching { notifyLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
        if (vm.scanState == ScanState.IDLE) {
            // 首次启动尚无缓存：扫一遍建立缓存（走加载态）
            vm.scan()
        } else if (vm.autoScanOnLaunch) {
            // 已有缓存默认直接秒开；仅当用户在设置中开启「启动时自动刷新曲库」时才后台静默刷新
            vm.refreshOnStart()
        }
    }

    if (granted || vm.externalSessionActive) {
        content()
    } else {
        PermissionScreen(
            onGrant = { mediaLauncher.launch(permission) },
            onRescan = {
                granted = ContextCompat.checkSelfPermission(context, permission) ==
                    PackageManager.PERMISSION_GRANTED
            }
        )
    }
}

@Composable
private fun PermissionScreen(onGrant: () -> Unit, onRescan: () -> Unit) {
    val skin = LocalSkin.current
    Box(
        Modifier
            .fillMaxSize()
            .background(skin.bg)
            .systemBarsPadding()
    ) {
        EmptyState(
            icon = SonanceIcons.Music,
            title = "Sonance 需要读取本地音频",
            subtitle = "授权后即可扫描设备上的音乐文件。\n所有数据都留在本机，不会联网上传。",
            actionLabel = "授予权限",
            onAction = onGrant
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PillButton(label = "已授权？点此重新检测", onClick = onRescan, filled = false)
        }
    }
}

/* ============================================================
 * 封面写回文件的授权
 * ============================================================ */

/**
 * 把封面写进歌曲文件时，如果系统要求用户确认，就把那个确认框拉起来。
 *
 * 两个 launcher 对应两代权限模型：
 * - API 29+：系统给一个 `IntentSender`，走「允许修改此文件？」（`StartIntentSenderForResult`）
 * - API 28 及以下：没有 `IntentSender`，只能先要 `WRITE_EXTERNAL_STORAGE`
 *
 * ViewModel 拿不到 Activity，所以这件事只能由界面来做 ——
 * ViewModel 那边只负责把「待授权的请求」放进 [SonanceViewModel.pendingCoverWrite]。
 */
@Composable
private fun CoverWritePermissionGate(vm: SonanceViewModel) {
    val pending = vm.pendingCoverWrite

    val writeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        vm.onCoverWritePermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    val storageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onCoverWritePermissionResult(granted) }

    LaunchedEffect(pending) {
        val request = pending ?: return@LaunchedEffect
        val sender = request.intentSender
        if (sender != null) {
            val launched = runCatching {
                writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }.isSuccess
            // 拉不起来（IntentSender 已失效等）也要收尾，否则 pendingCoverWrite
            // 会一直挂着，用户下次换封面时又弹一次
            if (!launched) vm.onCoverWritePermissionResult(false)
        } else {
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

/**
 * 编辑歌曲信息写盘被系统拦下时，把确认框拉起来 —— 结构照着 [CoverWritePermissionGate] 来，
 * 只是回调换成 [SonanceViewModel.onMetaEditPermissionResult]。
 */
@Composable
private fun MetaEditPermissionGate(vm: SonanceViewModel) {
    val pending = vm.pendingMetaEdit

    val writeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        vm.onMetaEditPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    val storageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onMetaEditPermissionResult(granted) }

    LaunchedEffect(pending) {
        val request = pending ?: return@LaunchedEffect
        val sender = request.intentSender
        if (sender != null) {
            val launched = runCatching {
                writeLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }.isSuccess
            // 拉不起来也要收尾，否则 pendingMetaEdit 会一直挂着
            if (!launched) vm.onMetaEditPermissionResult(false)
        } else {
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

/* ============================================================
 * 听歌识曲的进度与结果
 * ============================================================ */

/**
 * 识别进行中：阶段文案 + 转圈（整条链路只有几秒，不做取消）。
 * 出结果：确认卡片，用户点「应用」才写盘 —— 与手动编辑共用同一条
 * 写盘链路（含系统「允许修改此文件？」授权）。
 */
@Composable
private fun RecognizeSheet(vm: SonanceViewModel) {
    val state = vm.recognizeState
    when (state) {
        is SonanceViewModel.RecognizeState.Running -> {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("听歌识曲") },
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.5.dp
                        )
                        Text(
                            state.phase,
                            modifier = Modifier.padding(start = 14.dp)
                        )
                    }
                },
                confirmButton = { }
            )
        }
        is SonanceViewModel.RecognizeState.Done -> {
            val r = state.result
            val song = vm.songById(state.songId)
            AlertDialog(
                onDismissRequest = { vm.dismissRecognition() },
                title = { Text("识别到歌曲") },
                text = {
                    Column {
                        Text("「${r.title}」- ${r.artist}")
                        if (r.album.isNotBlank()) {
                            Text(
                                "专辑：${r.album}",
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (song != null) {
                            SongAudioSpecCard(
                                song = song,
                                modifier = Modifier.padding(top = 10.dp)
                            )
                        }
                        Text(
                            "应用后将写入文件标签，并把文件改名为" +
                                "「${SongMetaEditor.outputStem(r.title, r.artist)}」。",
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { vm.applyRecognition() }) { Text("应用") }
                },
                dismissButton = {
                    TextButton(onClick = { vm.dismissRecognition() }) { Text("放弃") }
                }
            )
        }
        else -> Unit
    }
}

/* ============================================================
 * 删除音频文件的授权
 * ============================================================ */
/**
 * 删除歌曲文件被系统拦下时，把确认框拉起来。结构照着 [CoverWritePermissionGate] 来：
 * - `intentSender` 非空：`StartIntentSenderForResult` 拉起「允许删除这些文件？」，
 *   用户同意后**系统已把文件删掉**；
 * - 为空（API 28 及以下）：先要 `WRITE_EXTERNAL_STORAGE`，拿到后 ViewModel 会重新执行删除。
 */
@Composable
private fun SongDeletePermissionGate(vm: SonanceViewModel) {
    val pending = vm.pendingSongDelete

    val senderLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        vm.onSongDeletePermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    val storageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> vm.onSongDeletePermissionResult(granted) }

    LaunchedEffect(pending) {
        val request = pending ?: return@LaunchedEffect
        val sender = request.intentSender
        if (sender != null) {
            val launched = runCatching {
                senderLauncher.launch(IntentSenderRequest.Builder(sender).build())
            }.isSuccess
            // 拉不起来也要收尾，否则 pendingSongDelete 会一直挂着
            if (!launched) vm.onSongDeletePermissionResult(false)
        } else {
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
}

/* ============================================================
 * 自适应外壳
 * ============================================================ */

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Shell(vm: SonanceViewModel, playerState: PlayerUiState) {
    val skin = LocalSkin.current
    val configuration = LocalConfiguration.current
    val layout = resolveLayout(configuration.screenWidthDp, configuration.screenHeightDp)

    // 冷启动首帧即播放页：开关打开时**第一帧就是展开态**（sheetProgress 直接=1，无展开动画），
    // 关闭时第一帧就是列表。用 remember 而非 rememberSaveable：每次进程启动都重新读开关，
    // 保证「进入应用」永远落在开关指定的页面，而不是上次的残留状态。
    var fullPlayerOpen by remember { mutableStateOf(vm.openPlayerOnLaunch) }
    var playerPreviewTarget by remember { mutableStateOf(com.sonance.player.ui.components.SettingsPreviewTarget.NONE) }
    var playerPreviewTargetSeq by remember { mutableLongStateOf(0L) }
    LaunchedEffect(vm.tab) {
        if (vm.tab != LibraryTab.SETTINGS && vm.settingsListPreviewActive) {
            vm.settingsListPreviewActive = false
        }
    }

    // 状态栏只由**当前播放层**决定：歌词页 / 律动柱页各自的外观开关，
    // 封面主界面两个开关都不认（只保留手机横屏那条自动沉浸，在 FullPlayer 里算）。
    // FullPlayer 把结果报上来，这里一处落地；收起播放页 / 切层 / 切后台都会自动恢复。
    var immersiveByLayer by remember { mutableStateOf(false) }
    val compactLandscapePhone = isCompactLandscapePhone(configuration)
    val hideStatusBar = compactLandscapePhone || (fullPlayerOpen && immersiveByLayer)
    PlayerStatusBarImmersive(enabled = hideStatusBar)

    /** 沉浸式黑胶模式（铺在一切之上；关闭后音频不受影响） */
    var vinylOpen by remember { mutableStateOf(false) }
    // 等黑胶页淡入完成再停止下层绘制；退出时立即恢复，保留原页面的组合状态。
    var vinylCovered by remember { mutableStateOf(false) }
    LaunchedEffect(vinylOpen) {
        if (vinylOpen) {
            delay(320)
            vinylCovered = true
        } else {
            vinylCovered = false
        }
    }
    /** 沉浸式封面墙（原生 Compose）：与黑胶同一套「盖稳即停绘」范式 */
    var nativeWallOpen by remember { mutableStateOf(false) }
    var nativeWallCovered by remember { mutableStateOf(false) }
    var hadOpenedWall by remember { mutableStateOf(false) }
    LaunchedEffect(nativeWallOpen) {
        vm.isCoverWallOpen = nativeWallOpen
        if (nativeWallOpen) {
            hadOpenedWall = true
            delay(320)
            nativeWallCovered = true
        } else {
            nativeWallCovered = false
            if (hadOpenedWall) {
                hadOpenedWall = false
                vm.onExitCoverWall()
            }
        }
    }
    // 黑胶 / 封面墙任一盖稳后，下层（主界面 + 播放页）统一停绘、冻结动画
    val suppressVinylUnderlay = (vinylOpen && vinylCovered) || (nativeWallOpen && nativeWallCovered)
    // 全屏播放页跟手连续进度（0f=收起，1f=完全展开）与拖拽状态：
    // 兼顾点击展开、迷你条上滑跟手展开与顶栏下拉跟手收起。
    val sheetScope = rememberCoroutineScope()
    val sheetProgress = remember { Animatable(if (fullPlayerOpen) 1f else 0f) }
    var sheetDragging by remember { mutableStateOf(false) }
    var pendingSheetVel by remember { mutableFloatStateOf(0f) }
    var sheetSnapSignal by remember { mutableIntStateOf(0) }
    LaunchedEffect(fullPlayerOpen, sheetSnapSignal, vm.motionFeel) {
        if (!sheetDragging) {
            val target = if (fullPlayerOpen) 1f else 0f
            val initVel = pendingSheetVel
            pendingSheetVel = 0f
            if (kotlin.math.abs(sheetProgress.value - target) > 0.001f || kotlin.math.abs(initVel) > 0.01f) {
                sheetProgress.animateTo(
                    targetValue = target,
                    initialVelocity = initVel,
                    animationSpec = sheetSpringSpec(vm.motionFeel)
                )
            } else {
                sheetProgress.snapTo(target)
            }
        }
    }
    // 全屏播放页完全落定覆盖后（>=0.998f 且非拖拽态）冻结底层主界面，退出起手瞬间立即恢复。
    val fullPlayerCovered by remember {
        derivedStateOf { fullPlayerOpen && !sheetDragging && sheetProgress.value >= 0.998f }
    }
    val suppressHomeUnderlay = fullPlayerCovered || suppressVinylUnderlay
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var queuePickSeq by remember { mutableLongStateOf(0L) }
    // 均衡器 / 睡眠定时器面板。不用 rememberSaveable：这两个是"当场调完就走"的
    // 临时面板，旋转屏幕后自动收起比留着一个半开的 sheet 更自然。
    var eqOpen by remember { mutableStateOf(false) }
    var usbExclusiveOpen by remember { mutableStateOf(false) }
    var sleepOpen by remember { mutableStateOf(false) }
    var dlnaCastSheetOpen by remember { mutableStateOf(false) }
    var detail by remember { mutableStateOf<Detail?>(null) }
    var returnToPlayerFromDetail by remember { mutableStateOf(false) }
    var artistPickerState by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }
    val openArtistOrPick: (String, Boolean) -> Unit = { rawName, fromFullPlayer ->
        val raw = rawName.trim()
        if (raw.isNotEmpty()) {
            val targets = vm.resolveArtistTargets(raw)
            if (targets.size > 1) {
                artistPickerState = targets to fromFullPlayer
            } else {
                val chosen = targets.firstOrNull() ?: raw
                if (fromFullPlayer) {
                    returnToPlayerFromDetail = true
                    detail = Detail.ArtistDetail(chosen)
                    fullPlayerOpen = false
                } else {
                    detail = Detail.ArtistDetail(chosen)
                }
            }
        }
    }
    val closeDetail: () -> Unit = {
        detail = null
        if (returnToPlayerFromDetail) {
            returnToPlayerFromDetail = false
            fullPlayerOpen = true
        }
    }
    // 从全屏播放页返回（系统返回键 / 收起按钮 / 下滑手势）时，始终直接回到主曲库列表，
    // 清掉底层残留的艺术家 / 专辑 / 文件夹等二级详情，不再误退回详情页。
    val closeFullPlayer: () -> Unit = {
        fullPlayerOpen = false
        detail = null
        returnToPlayerFromDetail = false
    }

    LaunchedEffect(vm.onlineMode) {
        if ((vm.onlineMode == OnlineMode.LX && detail is Detail.PlaylistDetail) ||
            (vm.onlineMode == OnlineMode.BUILTIN && detail is Detail.LxSheetDetail)
        ) {
            detail = null
        }
    }

    // ===== 冷启动恢复文件夹详情 =====
    // 先把上次保存的路径快照住：必须在任何 effect 改写它之前读，
    // 否则初始 detail=null 的持久化会把待恢复的值清掉。
    val savedFolderPath = remember { vm.savedFolderPath() }
    var folderRestored by remember { mutableStateOf(false) }
    // folders 异步加载：等它非空再恢复，避免先闪一下「文件夹不存在」。
    // 只在「上次停在文件夹页」时恢复；一次性，恢复过就不再管。
    LaunchedEffect(vm.folders) {
        if (folderRestored) return@LaunchedEffect
        // 启动首帧即播放页时跳过文件夹恢复：恢复出的 detail 会触发「打开详情收起播放页」，
        // 把本该是第一帧的播放页顶掉。关闭该开关时恢复行为照旧。
        if (vm.openPlayerOnLaunch) {
            folderRestored = true
            return@LaunchedEffect
        }
        if (vm.tab != LibraryTab.FOLDERS || savedFolderPath == null) {
            folderRestored = true
            return@LaunchedEffect
        }
        if (vm.folders.isEmpty()) return@LaunchedEffect
        if (vm.folderByPath(savedFolderPath) != null) {
            detail = Detail.FolderDetail(savedFolderPath)
        }
        folderRestored = true
    }
    // detail 变化时记录/清除文件夹路径。跳过首次发射（初始 null，不清待恢复值）。
    var folderPersistInitialized by remember { mutableStateOf(false) }
    LaunchedEffect(detail) {
        if (!folderPersistInitialized) {
            folderPersistInitialized = true
            return@LaunchedEffect
        }
        vm.persistFolderDetail((detail as? Detail.FolderDetail)?.path)
    }

    // 冷启动不再做「进入后再自动打开」的动作：首帧状态已由 fullPlayerOpen 初值决定
    // （见 Shell 顶部），这里无需任何延迟 / 窗口 / 自动展开逻辑。

    /**
     * 收掉输入法焦点。
     *
     * ## 为什么必须显式清，而不是靠层级盖住
     *
     * 输入法的**光标手柄**（那个蓝色水滴）是系统级 `PopupWindow`，
     * 挂在 Window 上、**不在 Compose 的层级里** —— 播放页用 `zIndex(20f)` 盖上来
     * 也压不住它，于是搜索框的光标会飘在播放页封面上面（用户截图报的就是这个）。
     *
     * Compose 里没有任何"层级"手段能治它，唯一的办法是让输入框**失去焦点**，
     * 手柄自己就会收起来。
     *
     * 顺带也把键盘收掉 —— 切页面时键盘还杵在那里同样是这类问题。
     */
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val dismissInput: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
    }

    // 切 tab / 进详情页时也收一下：这两种操作都会把当前页面换掉，
    // 留着输入焦点就会出现"键盘浮在另一个页面上"
    LaunchedEffect(vm.tab) { dismissInput() }
    LaunchedEffect(detail) { dismissInput() }

    BackHandler(enabled = fullPlayerOpen) { closeFullPlayer() }
    BackHandler(enabled = !fullPlayerOpen && detail != null) { closeDetail() }
    // 未放进顶栏分段器的独立页（如设置 / 在线音乐 / 听歌统计，或通过视图弹层进入的页签）
    // 按返回 → 回主页面（「全部歌曲」）；已放在顶栏分段器内的平级页签不再截走返回键。
    BackHandler(
        enabled = !fullPlayerOpen && detail == null &&
            vm.tab !in vm.pagerTabs &&
            (vm.tab == LibraryTab.SETTINGS || vm.tab == LibraryTab.ONLINE ||
                vm.tab == LibraryTab.ALBUMS || vm.tab == LibraryTab.ARTISTS ||
                vm.tab == LibraryTab.FOLDERS ||
                vm.tab == LibraryTab.STATS)
    ) {
        val onScriptPage = vm.tab == LibraryTab.ONLINE &&
            vm.scriptSourceEnabled && vm.scriptRecord != null &&
            (vm.scriptOnlineActive || (vm.onlineMode == OnlineMode.LX && vm.lxHomeSectionTab == 2))
        if (onScriptPage) {
            if (vm.scriptDetailPlaylist != null) {
                vm.closeScriptPlaylist()
            } else {
                vm.exitScriptOnline()
                vm.selectTab(LibraryTab.SONGS)
            }
        } else {
            vm.selectTab(LibraryTab.SONGS)
        }
    }

    // 曲库搜索框有内容时，返回键先清空搜索，而不是直接退出应用。
    //
    // 注册在上面那条之后：同一层级里「后注册且 enabled 的优先」，所以
    // 「清空搜索」优先于「非歌曲 tab 退回全部歌曲」。清空之后：
    //   - 仍在别的 tab → 下一次返回走上面那条，回到「全部歌曲」；
    //   - 在「全部歌曲」→ 搜索已空，下一次返回交给系统退出应用。
    // 设置页 / 在线音乐页各有自己的搜索状态（settings / onlineQuery），不在这里处理。
    BackHandler(
        enabled = !fullPlayerOpen && detail == null &&
            vm.tab != LibraryTab.SETTINGS && vm.tab != LibraryTab.ONLINE &&
            vm.searchQuery.isNotEmpty()
    ) {
        vm.changeQuery("")
        dismissInput()
    }

    val dense = configuration.screenHeightDp < 520

    // onlineRevision / externalRevision 是必须的 key：在线歌与外部直开歌不在 vm.songs 里，
    // 队列页 / 播放页要按 id 反查它们，映射必须重建。
    val songMap = remember(vm.songs, vm.onlineRevision, vm.externalRevision, vm.dlnaRevision, vm.webDavRevision) { vm.songMap() }

    // 分页器的数据源必须和播放器时间轴严格 1:1：
    // `queueIds` 里可能有被隐藏/清理、或扫描后已不在 songs 里的曲目，
    // 之前用 mapNotNull 会把这些 id 静默丢掉，导致页号与播放器索引错位 ——
    // 用户滑到第 N 页时声音切到播放器第 N 首，页面却显示压缩列表里的另一首
    // （表现为「切歌后封面/歌名还停在上一首」）。这里改成占位补位，绝不丢项。
    val queue = remember(
        playerState.queueIds,
        songMap,
        playerState.hasItem,
        playerState.mediaId,
        playerState.title,
        playerState.artist,
        playerState.album,
        playerState.albumId,
        playerState.durationMs,
        playerState.sourceUri
    ) {
        if (playerState.queueIds.isNotEmpty()) {
            playerState.queueIds.map { id ->
                songMap[id] ?: Song(
                    id = id,
                    title = if (id == playerState.mediaId && playerState.title.isNotBlank()) playerState.title else "未知歌曲",
                    artist = if (id == playerState.mediaId) playerState.artist else "",
                    album = if (id == playerState.mediaId) playerState.album else "",
                    albumId = if (id == playerState.mediaId) playerState.albumId else -1L,
                    durationMs = if (id == playerState.mediaId) playerState.durationMs else 0L,
                    uri = if (id == playerState.mediaId && !playerState.sourceUri.isNullOrBlank()) {
                        runCatching { android.net.Uri.parse(playerState.sourceUri) }.getOrDefault(android.net.Uri.EMPTY)
                    } else android.net.Uri.EMPTY,
                    folderPath = "",
                    folderName = "",
                    displayName = "",
                    sizeBytes = 0L,
                    dateAddedSec = 0L,
                    track = 0
                )
            }
        } else if (playerState.hasItem) {
            listOf(
                songMap[playerState.mediaId] ?: Song(
                    id = playerState.mediaId,
                    title = playerState.title.ifBlank { "未知歌曲" },
                    artist = playerState.artist,
                    album = playerState.album,
                    albumId = playerState.albumId,
                    durationMs = playerState.durationMs,
                    uri = playerState.sourceUri?.takeIf { it.isNotBlank() }?.let {
                        runCatching { android.net.Uri.parse(it) }.getOrDefault(android.net.Uri.EMPTY)
                    } ?: android.net.Uri.EMPTY,
                    folderPath = "",
                    folderName = "",
                    displayName = "",
                    sizeBytes = 0L,
                    dateAddedSec = 0L,
                    track = 0
                )
            )
        } else {
            emptyList()
        }
    }
    val currentSong = songMap[playerState.mediaId]

    // ===== 沉浸皮肤：背景 = 当前播放封面的液态玻璃，字色随封面明暗自适应 =====
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenW = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenH = with(density) { configuration.screenHeightDp.dp.toPx() }

    // 封面与歌词页同一来源、同一张图：背景画它，字色也从它算，两边不能各拿各的。
    // 状态**不按歌曲 id 重置** —— 换歌时旧图保留到新图加载完成，GlassBackdrop 才能做
    // 一次连贯的滑动过渡；若在这里清空，背景会「先消失、再淡入」两段闪变。
    // 初值直接取「上次播放封面」落盘快照：冷启动第一帧就有封面和色带，
    // 不经历「兜底色 → 黑 → 渐变到封面」的闪变
    var shellArt by remember { mutableStateOf(LaunchCoverSnapshot.peekAnyCover(context)) }
    // 封面的分段平均色：**与封面同一帧换上**（先算色带、再换图）——
    // 均衡遮罩由色带算出，两者错帧的话新封面会顶着旧遮罩闪一帧错误的亮度
    var shellBands by remember { mutableStateOf(LaunchCoverSnapshot.peekAnyBands(context)) }
    // 启动种子只消费一次：同一张图不重复赋值（避免 GlassBackdrop 对同图做过渡），
    // 之后的正常切歌照常走滑动过渡
    var launchSeedConsumed by remember { mutableStateOf(false) }
    val keepListBackdropAlive = vm.playerBgFollowList && skin.immersive
    LaunchedEffect(skin.immersive, suppressHomeUnderlay, keepListBackdropAlive, currentSong?.albumId, currentSong?.id, currentSong?.title, currentSong?.artist) {
        // 已有封面时才允许被「播放页覆盖」跳过（省解码）；**首帧还没封面时必须照加载**。
        // 否则重进应用直接落在播放页时 suppress 恒真，背景一直停在兜底色，
        // 等回到列表才第一次加载 → 用户看到「闪一下再渐变到封面」。
        // 种子图只在「确实是当前这首歌」时才允许跳过加载；若播放页背景跟随列表，同样保持实时更新。
        if (suppressHomeUnderlay && !keepListBackdropAlive && shellArt != null &&
            (launchSeedConsumed || currentSong == null || LaunchCoverSnapshot.anySongId(context) == currentSong.id)
        ) return@LaunchedEffect
        val s = currentSong
        if (!skin.immersive) {
            shellArt = null
            shellBands = null
            return@LaunchedEffect
        }
        // 队列还没恢复出来时保留种子图，不清空 —— 清空会露出兜底色造成闪变
        if (s == null) return@LaunchedEffect
        // 连续快速切歌时轻度防抖，避免 GPU 同时跑多次全屏高斯模糊与切歌动效抢帧
        if (shellArt != null && launchSeedConsumed) {
            kotlinx.coroutines.delay(90L)
        }
        val bmp = ArtworkLoader.load(
            context = context,
            albumId = s.albumId,
            sizePx = 320,
            sourceUri = s.uri,
            coverKey = OnlineCover.keyOf(s.title, s.artist)
        ) ?: ArtworkLoader.online(s.id)
        // 像素读取放后台线程（320px 位图几千次采样，毫秒级）；色带先就位、
        // 封面后换，两个赋值在同一次重组里一起生效
        val bands = if (bmp == null) null else withContext(Dispatchers.Default) { artBandColors(bmp) }
        val sameAsSeed = !launchSeedConsumed && shellArt != null && LaunchCoverSnapshot.anySongId(context) == s.id
        launchSeedConsumed = true
        if (sameAsSeed) {
            // 种子就是当前封面：不重新赋值（同图过渡会闪），只补齐/落盘色带
            if (bands != null) {
                if (shellBands == null) shellBands = bands
                withContext(Dispatchers.IO) { LaunchCoverSnapshot.saveBands(context, s.id, bands) }
            }
            return@LaunchedEffect
        }
        shellBands = bands
        shellArt = bmp
        if (bmp != null) {
            LaunchCoverSnapshot.saveCoverDebounced(context, s.id, bmp)
        }
        if (bands != null) {
            withContext(Dispatchers.IO) { LaunchCoverSnapshot.saveBands(context, s.id, bands) }
        }
    }

    LaunchedEffect(
        vm.desktopLyricsEnabled,
        vm.desktopLyricsTextColor,
        currentSong?.id,
        currentSong?.albumId,
        currentSong?.uri,
        shellArt
    ) {
        if (!vm.desktopLyricsEnabled ||
            !com.sonance.player.desktoplyrics.DesktopLyricsManager.usesCoverAccent(vm.desktopLyricsTextColor)
        ) {
            return@LaunchedEffect
        }
        val s = currentSong ?: return@LaunchedEffect
        val img = shellArt ?: ArtworkLoader.load(
            context = context,
            albumId = s.albumId,
            sizePx = 128,
            sourceUri = s.uri,
            coverKey = OnlineCover.keyOf(s.title, s.artist)
        ) ?: ArtworkLoader.online(s.id)
        if (img != null) {
            val argb = withContext(Dispatchers.Default) {
                com.sonance.player.desktoplyrics.DesktopLyricsManager.extractVibrantAccent(img.asAndroidBitmap())
            }
            if (argb != 0) {
                com.sonance.player.desktoplyrics.DesktopLyricsManager.updateCoverColor(context, argb)
            }
        } else {
            val tint = ArtworkLoader.tintOf(s.albumId, s.uri, OnlineCover.keyOf(s.title, s.artist))
            if (tint != null && tint.center != 0) {
                com.sonance.player.desktoplyrics.DesktopLyricsManager.updateCoverColor(context, tint.center)
            }
        }
    }

    // 切歌方向：下一首新图从右滑入（+1）、上一首从左滑入（-1），对齐播放页轮播
    var artSlideDir by remember { mutableStateOf(1) }
    var lastQueueIndex by remember { mutableStateOf(Int.MIN_VALUE) }
    var lastArtMediaId by remember { mutableStateOf(playerState.mediaId) }
    LaunchedEffect(playerState.queueIndex, playerState.mediaId, suppressHomeUnderlay, keepListBackdropAlive) {
        if (suppressHomeUnderlay && !keepListBackdropAlive) return@LaunchedEffect
        val idx = playerState.queueIndex
        val sameTrackReordered = playerState.mediaId != 0L && playerState.mediaId == lastArtMediaId
        if (!sameTrackReordered && lastQueueIndex != Int.MIN_VALUE && idx >= 0 && idx != lastQueueIndex) {
            artSlideDir = if (idx > lastQueueIndex) 1 else -1
        }
        lastArtMediaId = playerState.mediaId
        lastQueueIndex = idx
    }

    // 方案 C「统一压暗」：先用色带算出每个停靠点的均衡遮罩 —— 把「底色 × 封面 ×
    // 遮罩」的合成亮度钉在恒定深色区间（封面越亮遮罩越浓、越暗越薄）。
    // 这份值同时交给 GlassBackdrop 画背景和 buildBgProfile 折算字色，画和算同参。
    // 玻璃「关闭」档不铺封面背景，遮罩和字色 profile 一起退到皮肤兜底
    val shellGlassOn = vm.shellGlassStyle != GlassStyle.OFF
    val equalScrims = remember(shellBands, shellArt, screenW, screenH, skin, shellGlassOn, vm.shellGlassVisibility) {
        if (!shellGlassOn) return@remember null
        val bands = shellBands ?: return@remember null
        equalizeScrimAlphas(
            bands = bands,
            artW = shellArt?.width ?: 0,
            artH = shellArt?.height ?: 0,
            boxW = screenW,
            boxH = screenH,
            skin = skin,
            visibility = vm.shellGlassVisibility,
            canBlur = supportsHardwareRenderBlur()
        )
    }

    // 按 GlassBackdrop 的真实画法（Crop → 放大 1.35 → 遮罩）折算等效背景色带。
    // 画和算必须是同一套参数（同一样式 / 同一可见度 / 同一份均衡遮罩），字色才对得准
    val bgProfile = remember(shellBands, shellArt, screenW, screenH, skin, equalScrims, shellGlassOn, vm.shellGlassVisibility) {
        if (!shellGlassOn) return@remember null
        val bands = shellBands ?: return@remember null
        buildBgProfile(
            bands = bands,
            artW = shellArt?.width ?: 0,
            artH = shellArt?.height ?: 0,
            boxW = screenW,
            boxH = screenH,
            skin = skin,
            visibility = vm.shellGlassVisibility,
            canBlur = supportsHardwareRenderBlur(),
            liquid = true,
            // 与上面 GlassBackdrop 的画法严格同参，字色才对得准
            scrimSpread = 0.10f,
            topHighlight = false,
            scrimAlphas = equalScrims
        )
    }
    // 方案 C：背景亮度恒定（深色钉在深灰档 / 浅色沉浸钉在浅白档）→ 组件 / 文字
    // 固定一套样式，**不再随封面明暗翻转**。ensureReadable 只作兜底：个别停靠点
    // 没压 / 抬到位（无封面 / 极暗封面遮罩趋零）或强调色与封面色相撞时，把字色
    // 朝达标方向推到刚好够 —— 背景亮度钉死，推出来的颜色逐歌几乎不变。
    // 方向按皮肤明暗：深色底往亮推、取最亮带做基准；浅色底往暗推、取最暗带。
    val customShellRaw by produceState<android.graphics.Bitmap?>(
        initialValue = null,
        vm.customShellBgEnabled,
        vm.customShellBgRev
    ) {
        value = if (vm.customShellBgEnabled) {
            withContext(Dispatchers.IO) {
                CustomBackdropStore.loadBitmap(context, CustomBackdropStore.Slot.SHELL)
            }
        } else null
    }
    val customShellRendered by produceState<ImageBitmap?>(
        initialValue = null,
        customShellRaw,
        vm.customShellBgBlurDp
    ) {
        val raw = customShellRaw
        value = if (raw == null) {
            null
        } else if (vm.customShellBgBlurDp <= 0) {
            raw.asImageBitmap()
        } else {
            withContext(Dispatchers.Default) {
                CustomBackdropStore.softBlur(raw, vm.customShellBgBlurDp).asImageBitmap()
            }
        }
    }

    val adaptedSkin = if (customShellRaw != null) {
        val dimAlpha = vm.customShellBgDimPct / 100f
        val rep = Color.Black.copy(alpha = dimAlpha).let { scrim ->
            Color(
                red = 0.45f * (1f - dimAlpha),
                green = 0.45f * (1f - dimAlpha),
                blue = 0.45f * (1f - dimAlpha)
            )
        }
        val lighten = true
        val accent = ensureReadable(skin.accent, rep, 3.2f, lighten)
        skin.copy(
            text = ensureReadable(skin.text, rep, 4.5f, lighten),
            textDim = ensureReadable(skin.textDim, rep, 3.8f, lighten),
            textMuted = ensureReadable(skin.textMuted, rep, 3.4f, lighten),
            accent = accent,
            accentDim = ensureReadable(skin.accentDim, rep, 2.8f, lighten),
            onAccent = ensureReadable(skin.onAccent, accent, 4.5f, false),
            danger = ensureReadable(skin.danger, rep, 3.0f, lighten)
        )
    } else if (skin.immersive && bgProfile != null) {
        val lighten = !skin.isLight
        val samples = listOf(bgProfile.at(0.10f), bgProfile.at(0.5f), bgProfile.at(0.85f))
        val rep = if (lighten) samples.maxBy { it.luminance() } else samples.minBy { it.luminance() }
        val accent = ensureReadable(skin.accent, rep, 3.2f, lighten)
        skin.copy(
            text = ensureReadable(skin.text, rep, 4.5f, lighten),
            textDim = ensureReadable(skin.textDim, rep, 3.8f, lighten),
            textMuted = ensureReadable(skin.textMuted, rep, 3.4f, lighten),
            accent = accent,
            accentDim = ensureReadable(skin.accentDim, rep, 2.8f, lighten),
            // onAccent 是「accent 实底上的字/图标」——开关圆点、实心按钮、播放键。
            // 与 accent 相反方向适配（accent 亮它就暗），保证实底上永远看得清
            onAccent = ensureReadable(skin.onAccent, accent, 4.5f, !lighten),
            danger = ensureReadable(skin.danger, rep, 3.0f, lighten)
        )
    } else skin

    fun openAlbum(albumId: Long) {
        detail = Detail.AlbumDetail(albumId)
        fullPlayerOpen = false
    }

    // 播放页底栏、设置页的"调节"按钮都汇到这里，避免同时渲染两个面板
    val openEqualizer: () -> Unit = {
        vm.openEqualizer()
        eqOpen = true
    }
    val openUsbExclusive: () -> Unit = {
        vm.refreshUsbStatus()
        usbExclusiveOpen = true
    }

    // 封面墙入口（顶栏图标 / 视图弹层共用）：先收输入法，避免光标手柄飘在墙上
    val openCoverWall: () -> Unit = {
        dismissInput()
        nativeWallOpen = true
    }

    // 独立订阅高频 positionMs 流，使亮屏播放期间根树 SonanceApp → Shell 从 5 次/秒重组降至 0 重组；
    // 迷你条 / 播放栏 / 进度条只在绘制期或 1Hz 秒级文本中读取 positionMsProvider()。
    val latestPositionMs = remember { mutableLongStateOf(vm.player.currentPositionMs.coerceAtLeast(playerState.positionMs)) }
    LaunchedEffect(vm.player) {
        vm.player.positionMs.collect { pos ->
            latestPositionMs.longValue = pos
        }
    }
    val positionMsProvider = remember(vm) {
        {
            if (vm.dlnaActiveRenderer != null) vm.currentDlnaPositionMs()
            else latestPositionMs.longValue
        }
    }
    val zeroedPlayerState = playerState.copy(positionMs = 0L)
    val structuralStateHolder = remember { mutableStateOf(zeroedPlayerState) }
    if (structuralStateHolder.value != zeroedPlayerState) {
        structuralStateHolder.value = zeroedPlayerState
    }
    val structuralPlayerState = structuralStateHolder.value

    // 播放页完全覆盖后冻结传给主界面的状态，让 Compact/Medium/ExpandedLayout 完全跳过重组。
    val frozenShellPlayerState = remember { mutableStateOf(structuralPlayerState) }
    val frozenShellSongTitle = remember { mutableStateOf(currentSong?.title) }
    val frozenShellAdaptedSkin = remember { mutableStateOf(adaptedSkin) }
    if (!suppressHomeUnderlay) {
        frozenShellPlayerState.value = structuralPlayerState
        frozenShellSongTitle.value = currentSong?.title
        frozenShellAdaptedSkin.value = adaptedSkin
    }
    val activeShellPlayerState = frozenShellPlayerState.value
    val activeShellSongTitle = frozenShellSongTitle.value
    val activeShellAdaptedSkin = frozenShellAdaptedSkin.value

    val onSheetDragStart: () -> Unit = {
        dismissInput()
        sheetDragging = true
        sheetScope.launch(start = CoroutineStart.UNDISPATCHED) {
            sheetProgress.stop()
        }
    }
    val onSheetDragDelta: (Float) -> Unit = { dy ->
        val h = screenH.coerceAtLeast(1f)
        val next = (sheetProgress.value - dy / h).coerceIn(0f, 1f)
        sheetScope.launch(start = CoroutineStart.UNDISPATCHED) {
            sheetProgress.snapTo(next)
        }
    }
    val onSheetDragEnd: (Float) -> Unit = { vy ->
        val targetOpen = resolveSheetTargetOpen(
            progress = sheetProgress.value,
            velocityPxPerSec = vy,
            currentlyOpen = fullPlayerOpen
        )
        val h = screenH.coerceAtLeast(1f)
        pendingSheetVel = (-vy / h).coerceIn(-12f, 12f)
        sheetDragging = false
        if (!targetOpen && fullPlayerOpen) {
            closeFullPlayer()
        } else {
            fullPlayerOpen = targetOpen
        }
        sheetSnapSignal++
    }

    val searchFocusTracker = remember { SearchFocusTracker() }

    CompositionLocalProvider(
        LocalDenseLayout provides dense,
        LocalSearchFocusTracker provides searchFocusTracker,
        com.sonance.player.ui.components.LocalProgressBarGlowEnabled provides vm.progressBarGlowEnabled,
        com.sonance.player.ui.components.LocalProgressGlowStyle provides vm.progressGlowStyle,
        com.sonance.player.ui.components.LocalProgressGlowPlaying provides structuralPlayerState.isPlaying,
        com.sonance.player.ui.components.LocalSettingsLivePreview provides remember(vm) {
            { target ->
                if (target == com.sonance.player.ui.components.SettingsPreviewTarget.LIST) {
                    vm.settingsListPreviewActive = true
                } else if (target != com.sonance.player.ui.components.SettingsPreviewTarget.NONE) {
                    playerPreviewTarget = target
                    playerPreviewTargetSeq++
                    fullPlayerOpen = true
                }
            }
        }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(searchFocusTracker) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitPointerEventScope {
                        var startPos: androidx.compose.ui.geometry.Offset? = null
                        var dismissedThisGesture = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val bounds = searchFocusTracker.focusedBounds
                            val first = event.changes.firstOrNull()
                            if (first == null) continue
                            if (first.changedToDownIgnoreConsumed()) {
                                startPos = first.position
                                dismissedThisGesture = false
                                if (bounds != null && !bounds.contains(first.position)) {
                                    dismissedThisGesture = true
                                    dismissInput()
                                }
                            } else if (first.pressed && !dismissedThisGesture && bounds != null) {
                                val origin = startPos
                                if (origin != null && (first.position - origin).getDistance() > touchSlop) {
                                    dismissedThisGesture = true
                                    dismissInput()
                                }
                            } else if (!first.pressed) {
                                startPos = null
                                dismissedThisGesture = false
                            }
                        }
                    }
                }
        ) {

        // 沉浸皮肤：整块主界面铺「当前播放封面的玻璃背景」。样式 / 模糊 / 透出强度
        // 由设置页「主界面背景」区块控制（默认 = 原写死的液态玻璃 40 / 100）。
        // 画在根上 —— 列表 / 详情页 / 设置页都叠在它上面；下面那层 skin.bg 实底
        // 在沉浸模式下跳过，否则会把封面盖死。没有封面时只剩遮罩，仍然成立
        val shellCustomImg = customShellRendered
        val rootLiveMiniGlass = !suppressHomeUnderlay &&
            vm.miniPlayerStyle == MiniPlayerStyle.FLOAT &&
            vm.miniBackdropMaterial.isLiveBackdrop &&
            !skin.inkTheme &&
            playerState.hasItem
        val shellBgCapture = com.sonance.player.ui.components.rememberBackdropCaptureState()
        Box(
            Modifier
                .matchParentSize()
                .captureBackdropForGlass(shellBgCapture, enabled = rootLiveMiniGlass)
        ) {
        if (shellCustomImg != null && !suppressHomeUnderlay) {
            Box(
                Modifier
                    .matchParentSize()
                    .clipToBounds()
            ) {
                Image(
                    bitmap = shellCustomImg,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                if (vm.customShellBgDimPct > 0) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(Color.Black.copy(alpha = vm.customShellBgDimPct / 100f))
                    )
                }
            }
        } else if (skin.immersive && !suppressHomeUnderlay) {
            GlassBackdrop(
                art = shellArt,
                style = vm.shellGlassStyle,
                blurDp = vm.shellGlassBlur,
                visibility = vm.shellGlassVisibility,
                modifier = Modifier
                    .matchParentSize()
                    // 1.35 倍放大的封面会溢出边界，裁掉（歌词页同款）
                    .clipToBounds(),
                scrimColor = skin.bg,
                // 整页铺底不描边：顶部那道折射亮线在列表页太抢戏
                edgeHighlight = false,
                // 遮罩压平 + 关顶部高光：让背景亮度上下均匀，字色按一处算全程有效。
                // 之前浅色封面上，顶部被高光提得比中部亮一大截，标题和搜索框全糊掉
                scrimSpread = 0.10f,
                topHighlight = false,
                // 换歌时的背景过渡：滑动（随切歌方向）/ 渐变 + 时长，设置页可选
                transition = if (vm.artTransitionMode == "fade") ArtTransition.FADE
                else ArtTransition.SLIDE,
                transitionMs = if (vm.artTransitionMode == "fade") vm.artFadeMs else 380,
                slideDir = artSlideDir,
                // 方案 C：均衡遮罩 —— 背景合成亮度钉在恒定深色区间，
                // 与下面 buildBgProfile 用的是同一份值（画和算同参）
                scrimAlphas = equalScrims
            )
        } else if (skin.inkTheme && !suppressHomeUnderlay) {
            val inkTint = currentSong?.let { s ->
                ArtworkLoader.tintOf(s.albumId, s.uri, OnlineCover.keyOf(s.title, s.artist))
                    ?.let { Color(it.center) }
            }
            com.sonance.player.ui.components.InkShellBackdrop(
                isNight = !skin.isLight,
                isPlaying = playerState.isPlaying,
                accentSeed = inkTint,
                modifier = Modifier.matchParentSize()
            )
        }
        }
        // 沉浸模式或宣纸国风主题下由底层画卷负责铺底，自定义列表图启用时跳过实底以露出自定义图片
        Box(
            Modifier.fillMaxSize().then(
                if (!suppressHomeUnderlay && shellCustomImg == null && !skin.inkTheme && (!skin.immersive || vm.shellGlassStyle == GlassStyle.OFF)) {
                    Modifier.background(skin.bg)
                } else Modifier
            )
        ) {

        // 沉浸皮肤的字色随封面明暗逐歌重算 —— 只包住主界面子树；
        // 全屏播放页有自己的晕染背景与调色逻辑，维持原皮肤
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (suppressHomeUnderlay) {
                        alpha = 0f
                    } else {
                        alpha = 1f
                        val p = sheetProgress.value.coerceIn(0f, 1f)
                        if (vm.playerSheetStyle == PlayerSheetStyle.DEPTH_SHEET && p > 0.002f && p < 0.998f) {
                            val s = 1f - 0.055f * p
                            scaleX = s
                            scaleY = s
                            if (supportsHardwareRenderBlur()) {
                                val r = (p * 24f).dp.toPx()
                                if (r >= 1f) {
                                    shape = RoundedCornerShape(r)
                                    clip = true
                                }
                            }
                        }
                    }
                }
                .then(
                    if (!suppressHomeUnderlay && vm.playerSheetStyle == PlayerSheetStyle.DEPTH_SHEET) {
                        Modifier.drawWithContent {
                            drawContent()
                            val p = sheetProgress.value.coerceIn(0f, 1f)
                            if (p > 0.002f) {
                                drawRect(Color.Black.copy(alpha = 0.38f * p))
                            }
                        }
                    } else Modifier
                )
                .then(if (suppressHomeUnderlay) Modifier.clearAndSetSemantics {} else Modifier)
        ) {
        CompositionLocalProvider(
            LocalSkin provides activeShellAdaptedSkin,
            com.sonance.player.ui.components.LocalHomeVisible provides !suppressHomeUnderlay,
            com.sonance.player.ui.components.LocalShellBgCapture provides shellBgCapture
        ) {
        val switchEffectConfig = remember(
            vm.listSwitchEffectEnabled,
            vm.miniSwitchEffectEnabled,
            vm.listSwitchFlipMs,
            vm.listSwitchCoverFx,
            vm.listSwitchRippleMs,
            vm.listSwitchRippleWidthDp,
            vm.listSwitchRippleAlphaPct,
            vm.listSwitchRippleStyle,
            vm.listSwitchRippleFadePct,
            vm.listSwitchRefractPct
        ) {
            com.sonance.player.ui.components.SongSwitchEffectConfig(
                enabled = vm.listSwitchEffectEnabled,
                miniEnabled = vm.miniSwitchEffectEnabled,
                flipDurationMs = vm.listSwitchFlipMs,
                coverFx = vm.listSwitchCoverFx,
                rippleDurationMs = vm.listSwitchRippleMs,
                rippleWidthDp = vm.listSwitchRippleWidthDp,
                rippleAlphaPct = vm.listSwitchRippleAlphaPct,
                rippleStyle = vm.listSwitchRippleStyle,
                rippleFadePct = vm.listSwitchRippleFadePct,
                refractPct = vm.listSwitchRefractPct
            )
        }
        com.sonance.player.ui.components.SongSwitchRippleHost(config = switchEffectConfig) {
        when (layout) {
            LayoutMode.COMPACT -> CompactLayout(
                vm = vm,
                playerState = activeShellPlayerState,
                positionMsProvider = positionMsProvider,
                detail = detail,
                currentSongTitle = activeShellSongTitle,
                onOpenDetail = { returnToPlayerFromDetail = false; detail = it },
                onCloseDetail = closeDetail,
                // 打开播放页前先收掉输入法焦点 —— 否则搜索框的光标手柄会飘在播放页上
                onOpenFullPlayer = { dismissInput(); fullPlayerOpen = true },
                onExpandDragStart = onSheetDragStart,
                onExpandDragDelta = onSheetDragDelta,
                onExpandDragEnd = onSheetDragEnd,
                onOpenQueue = { queueOpen = true },
                onOpenEqualizer = openEqualizer,
                onOpenUsbExclusive = openUsbExclusive,
                onOpenCoverWall = openCoverWall
            )

            LayoutMode.MEDIUM -> MediumLayout(
                vm = vm,
                playerState = activeShellPlayerState,
                positionMsProvider = positionMsProvider,
                detail = detail,
                onOpenDetail = { returnToPlayerFromDetail = false; detail = it },
                onCloseDetail = closeDetail,
                // 打开播放页前先收掉输入法焦点 —— 否则搜索框的光标手柄会飘在播放页上
                onOpenFullPlayer = { dismissInput(); fullPlayerOpen = true },
                onExpandDragStart = onSheetDragStart,
                onExpandDragDelta = onSheetDragDelta,
                onExpandDragEnd = onSheetDragEnd,
                onOpenQueue = { queueOpen = true },
                onOpenEqualizer = openEqualizer,
                onOpenUsbExclusive = openUsbExclusive,
                onOpenCoverWall = openCoverWall
            )

            LayoutMode.EXPANDED -> ExpandedLayout(
                vm = vm,
                playerState = activeShellPlayerState,
                positionMsProvider = positionMsProvider,
                detail = detail,
                onOpenDetail = { returnToPlayerFromDetail = false; detail = it },
                onCloseDetail = closeDetail,
                // 打开播放页前先收掉输入法焦点 —— 否则搜索框的光标手柄会飘在播放页上
                onOpenFullPlayer = { dismissInput(); fullPlayerOpen = true },
                onExpandDragStart = onSheetDragStart,
                onExpandDragDelta = onSheetDragDelta,
                onExpandDragEnd = onSheetDragEnd,
                onOpenQueue = { queueOpen = true },
                onOpenEqualizer = openEqualizer,
                onOpenUsbExclusive = openUsbExclusive,
                onOpenCoverWall = openCoverWall
            )
        }
        }
        }
        }

        // ===== 全屏播放页（连续 Animatable 跟手展开/收起，支持景深/经典上推/焦点缩放）=====
        // 播放页「更多 → 添加到歌单」的目标歌（弹层挂在根布局，盖住播放页）
        var playerAddToPlaylistTarget by remember { mutableStateOf<Song?>(null) }
        val showPlayerSheet by remember {
            derivedStateOf { fullPlayerOpen || sheetDragging || sheetProgress.value > 0.002f }
        }
        if (showPlayerSheet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(20f)
                    .graphicsLayer {
                        if (suppressVinylUnderlay) {
                            alpha = 0f
                        } else {
                            val p = sheetProgress.value.coerceIn(0f, 1f)
                            when (vm.playerSheetStyle) {
                                PlayerSheetStyle.DEPTH_SHEET -> {
                                    alpha = 1f
                                    translationY = (1f - p) * screenH
                                    if (p < 0.998f && supportsHardwareRenderBlur()) {
                                        val r = ((1f - p) * 28f).dp.toPx()
                                        if (r >= 1f) {
                                            shape = RoundedCornerShape(
                                                topStart = r,
                                                topEnd = r,
                                                bottomStart = 0f,
                                                bottomEnd = 0f
                                            )
                                            clip = true
                                        }
                                    }
                                }
                                PlayerSheetStyle.SLIDE_UP -> {
                                    alpha = 1f
                                    translationY = (1f - p) * screenH
                                }
                                PlayerSheetStyle.ZOOM_FADE -> {
                                    val sc = 0.92f + 0.08f * p
                                    scaleX = sc
                                    scaleY = sc
                                    translationY = (1f - p) * screenH * 0.12f
                                    alpha = p
                                }
                            }
                        }
                    }
                    // 兜底：个别 ROM 在横屏 hide() 之后仍会派发非零的 statusBars
                    // insets，那几处 statusBarsPadding() 就还会把内容往下推。
                    // 这里在播放页根节点把这段 inset 消费掉，子层统一拿到 0。
                    // 只对「手机横屏播放页」生效，其它形态的 padding 原样保留。
                    .then(
                        if (hideStatusBar) Modifier.consumeWindowInsets(WindowInsets.statusBars)
                        else Modifier
                    )
            ) {
            FullPlayer(
                state = structuralPlayerState,
                queue = queue,
                positionMsProvider = positionMsProvider,
                // 在线歌实际拿到的音质（本地歌为 null），显示在专辑后面
                streamQuality = vm.nowPlayingQuality,
                favorites = vm.favorites,
                isSongFavorite = remember(vm) { { song -> vm.isSongFavorite(song) } },
                isDownloadBusy = { it.id in vm.downloadingSongIds },
                isDownloaded = { vm.isOnlineSongDownloaded(it) },
                onDownloadSong = remember(vm) { { song -> vm.downloadOnlineSong(song) } },
                onClose = remember { { closeFullPlayer() } },
                onPlayAt = remember(vm) { { idx -> vm.dispatchPlayAt(idx, toggleIfCurrent = false) } },
                onToggleFavorite = remember(vm) { { id -> vm.toggleFavorite(id) } },
                onCyclePlayMode = remember(vm) { { vm.cyclePlayMode() } },
                onPrev = remember(vm) { { vm.dispatchPrevious(allowRandomFallback = true) } },
                onPlayPause = remember(vm) { { vm.dispatchPlayPause() } },
                onNext = remember(vm) { { vm.dispatchNext(allowRandomFallback = true) } },
                onSeek = remember(vm) { { ms -> vm.dispatchSeekTo(ms) } },
                onVolume = remember(vm) { { v -> vm.player.setVolume(v) } },
                onOpenQueue = remember { { queueOpen = true } },
                onOpenCover = remember(vm, structuralPlayerState.mediaId) { { vm.openCoverPicker(structuralPlayerState.mediaId) } },
                onOpenArtist = remember {
                    { artistName ->
                        openArtistOrPick(artistName, true)
                    }
                },
                onOpenEqualizer = openEqualizer,
                dlnaActive = vm.dlnaActiveRenderer != null,
                onOpenDlna = remember { { dlnaCastSheetOpen = true } },
                onOpenSleepTimer = remember { { sleepOpen = true } },
                onAddToPlaylist = remember { { song -> playerAddToPlaylistTarget = song } },
                onOpenVinyl = remember { { vinylOpen = true } },
                coveredByVinyl = suppressVinylUnderlay,
                coveredByQueue = queueOpen,
                queuePickSeq = queuePickSeq,
                sleepTimerActive = vm.sleepTimerLabel != null,
                eqEnabled = vm.eqEnabled,
                playbackSpeed = vm.playbackSpeed,
                onSetSpeed = remember(vm) { { sp -> vm.changePlaybackSpeed(sp) } },
                onToggleAbLoop = remember(vm) { { vm.toggleAbLoop() } },
                playerHideStatusBar = vm.playerHideStatusBar,
                lyricsHideStatusBar = vm.lyricsHideStatusBar,
                onLyricsHideStatusBarChange = remember(vm) { { hide -> vm.changeLyricsHideStatusBar(hide) } },
                visualizerHideStatusBar = vm.visualizerHideStatusBar,
                onVisualizerHideStatusBarChange = remember(vm) { { hide -> vm.changeVisualizerHideStatusBar(hide) } },
                sharedBackdropStaggeredFling = vm.playerSharedBackdropFling,
                visualizerShowControls = vm.vizShowControls,
                onVisualizerShowControlsChange = remember(vm) { { show -> vm.changeVizShowControls(show) } },
                onImmersiveChange = remember { { im -> immersiveByLayer = im } },
                glowMode = vm.glowMode,
                glowStrength = vm.glowStrength,
                glowTransition = vm.glowTransition,
                glowFadeMs = vm.glowFadeMs,
                switchMotion = vm.playerSwitchMotion,
                inkSwitchMotion = vm.inkSwitchMotion,
                layoutStyle = vm.playerLayoutStyle,
                coverWallUseRealCover = vm.coverWallUseRealCover,
                motionFeel = vm.motionFeel,
                coverCornerDp = vm.playerCoverCornerDp.dp,
                coverSizeScale = vm.playerCoverSize.scale,
                coverBreathEnabled = vm.playerCoverBreathEnabled,
                followListBackdrop = keepListBackdropAlive,
                onFollowListBackdropChange = remember(vm) { { on -> vm.changePlayerBgFollowList(on) } },
                listBackdrop = if (keepListBackdropAlive) {
                    PlayerListBackdrop(
                        customImage = shellCustomImg,
                        customDimPct = vm.customShellBgDimPct,
                        art = shellArt,
                        glassStyle = vm.shellGlassStyle,
                        blurDp = vm.shellGlassBlur,
                        visibility = vm.shellGlassVisibility,
                        transitionMode = vm.artTransitionMode,
                        fadeMs = vm.artFadeMs,
                        slideDir = artSlideDir,
                        equalScrims = equalScrims,
                        adaptedSkin = adaptedSkin
                    )
                } else null,
                previewTarget = playerPreviewTarget,
                previewTargetSeq = playerPreviewTargetSeq,
                onSheetDragStart = onSheetDragStart,
                onSheetDragDelta = onSheetDragDelta,
                onSheetDragEnd = onSheetDragEnd,
                onGlowModeChange = remember(vm) { { m -> vm.changeGlowMode(m) } },
                onGlowStrengthChange = remember(vm) { { st -> vm.changeGlowStrength(st) } },
                onGlowTransitionChange = remember(vm) { { tr -> vm.changeGlowTransition(tr) } },
                onGlowFadeMsChange = remember(vm) { { ms -> vm.changeGlowFadeMs(ms) } },
                onSwitchMotionChange = remember(vm) { { sm -> vm.changePlayerSwitchMotion(sm) } },
                onInkSwitchMotionChange = remember(vm) { { im -> vm.changeInkSwitchMotion(im) } },
                onLayoutStyleChange = remember(vm) { { ls -> vm.changePlayerLayoutStyle(ls) } },
                onCoverWallUseRealCoverChange = remember(vm) { { v -> vm.changeCoverWallUseRealCover(v) } },
                vinylMode = vm.vinylMode,
                onVinylModeChange = remember(vm) { { v -> vm.changeVinylMode(v) } },
                hiResBadgeEnabled = vm.hiResBadgeEnabled,
                hiResBadgeSize = vm.hiResBadgeSize,
                usbExclusiveActive = vm.usbExclusiveEnabled,
                usbDeviceConnected = vm.usbDeviceConnected,
                usbOutputLabel = vm.usbOutputLabel,
                onToggleUsbExclusive = remember(vm) { { on -> vm.changeUsbExclusive(on) } },
                onClickUsbExclusive = openUsbExclusive,
                customPlayerBgEnabled = vm.customPlayerBgEnabled,
                customPlayerBgRev = vm.customPlayerBgRev,
                customPlayerBgBlurDp = vm.customPlayerBgBlurDp,
                customPlayerBgDimPct = vm.customPlayerBgDimPct
            )
            }
        }

        playerAddToPlaylistTarget?.let { target ->
            AddToPlaylistSheet(
                vm = vm,
                songs = listOf(target),
                onDismiss = { playerAddToPlaylistTarget = null }
            )
        }

        // ===== 沉浸式黑胶模式 =====
        AnimatedVisibility(
            visible = vinylOpen,
            enter = fadeIn(tween(280)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(35f)
        ) {
            VinylWebScreen(
                state = playerState.copy(positionMs = positionMsProvider()),
                queue = queue,
                onClose = { vinylOpen = false },
                // 唱臂抬起时 150ms 极短淡出，音频渐弱与「啪嗒」机械声衔接更温润
                onPlayAt = { vm.dispatchPlayAt(it, fadeMs = 150) },
                onTogglePlay = { vm.dispatchPlayPause() },
                onSeek = { vm.dispatchSeekTo(it) },
                onVolume = { vm.player.setVolume(it) },
                // 黑胶页模式按钮走主界面同一套三态逻辑；页面自己弹风格化 toast，抑制原生 toast
                onPlayMode = { vm.cyclePlayMode(quiet = true) }
            )
        }

        // ===== 沉浸式封面墙（原生 Compose） =====
        AnimatedVisibility(
            visible = nativeWallOpen,
            enter = fadeIn(tween(280)),
            exit = fadeOut(tween(240)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(37f)
        ) {
            NativeCoverWallScreen(
                state = playerState.copy(positionMs = positionMsProvider()),
                albums = vm.albums,
                songs = vm.songs,
                favorites = vm.favorites,
                onClose = { nativeWallOpen = false },
                onPlayAlbum = { wa, idx ->
                    val song = wa.tracks.getOrNull(idx) ?: wa.tracks.firstOrNull()
                    if (song != null) vm.playOrdered(wa.tracks, song)
                },
                onQueueAlbum = { wa -> wa.tracks.asReversed().forEach { vm.player.playNext(it) } },
                onTogglePlay = { vm.dispatchPlayPause() },
                onPrev = { vm.dispatchPrevious() },
                onNext = { vm.dispatchNext() },
                onSeek = { vm.dispatchSeekTo(it) },
                coverWallUseRealCover = vm.coverWallUseRealCover,
                onCoverWallUseRealCoverChange = { vm.changeCoverWallUseRealCover(it) }
            )
        }

        // ===== 全屏音效工作室（位于播放页 zIndex(20) 之上、轻提示 zIndex(30) 之下） =====
        AnimatedVisibility(
            visible = eqOpen,
            enter = slideInVertically(tween(260)) { it / 6 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(210)) { it / 8 } + fadeOut(tween(180)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(26f)
        ) {
            EqualizerStudioScreen(vm = vm, onDismiss = { eqOpen = false })
        }

        // ===== 全屏 USB 独占独立设置页（支持播放页一键直达 & 设置页进入） =====
        AnimatedVisibility(
            visible = usbExclusiveOpen,
            enter = slideInVertically(tween(260)) { it / 6 } + fadeIn(tween(220)),
            exit = slideOutVertically(tween(210)) { it / 8 } + fadeOut(tween(180)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(27f)
        ) {
            com.sonance.player.ui.screens.UsbExclusiveSettingsScreen(
                vm = vm,
                onDismiss = { usbExclusiveOpen = false }
            )
        }

        // ===== 轻提示 =====
        ToastHost(
            message = vm.toastMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 28.dp)
                .padding(bottom = if (layout == LayoutMode.EXPANDED) 104.dp else 150.dp)
                .zIndex(30f)
        )

        // ===== 应用内视频浮窗 =====
        // 放在根布局最上层：切到主界面 / 列表 / 设置都还看得见；
        // 它只是视频会话的宿主视图，播放器本身不随页面销毁
        BiliFloatWindow(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(40f)
        )
    }
    }
    }

    // 手动选封面（设置页和播放页的入口都汇到这里，避免同时渲染两个对话框）
    CoverPickerDialog(vm = vm)

    // 把封面写进原文件时，系统可能要用户点一下「允许修改此文件？」
    CoverWritePermissionGate(vm)

    // 删除歌曲文件被系统拦下时，拉起「允许删除这些文件？」
    SongDeletePermissionGate(vm)

    // 编辑歌曲信息写盘被系统拦下时，拉起「允许修改此文件？」
    MetaEditPermissionGate(vm)

    // 听歌识曲的进度框 / 结果确认卡片
    RecognizeSheet(vm)

    if (queueOpen) {
        QueueSheet(
            queue = queue,
            state = playerState,
            onDismiss = { queueOpen = false },
            onPlayAt = {
                queuePickSeq++
                vm.dispatchPlayAt(it)
            },
            onRemoveAt = { vm.player.removeAt(it) },
            onShuffle = { vm.toggleShuffle() },
            onClear = {
                vm.player.clearQueue()
                queueOpen = false
            }
        )
    }

    if (sleepOpen) {
        SleepTimerSheet(vm = vm, onDismiss = { sleepOpen = false })
    }

    if (dlnaCastSheetOpen) {
        DlnaCastSheet(
            vm = vm,
            onOpenDlnaHub = {
                fullPlayerOpen = false
                detail = Detail.Dlna
            },
            onDismiss = { dlnaCastSheetOpen = false }
        )
    }

    artistPickerState?.let { (candidates, fromFullPlayer) ->
        val pickerSkin = LocalSkin.current
        AlertDialog(
            onDismissRequest = { artistPickerState = null },
            title = { Text("选择要查看的艺术家") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    candidates.forEach { artistName ->
                        val artistObj = vm.artistByName(artistName)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    artistPickerState = null
                                    if (fromFullPlayer) {
                                        returnToPlayerFromDetail = true
                                        detail = Detail.ArtistDetail(artistName)
                                        fullPlayerOpen = false
                                    } else {
                                        detail = Detail.ArtistDetail(artistName)
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = artistName,
                                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                                color = pickerSkin.text
                            )
                            if (artistObj != null) {
                                Text(
                                    text = "${artistObj.songs.size} 首",
                                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                    color = pickerSkin.textMuted
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { artistPickerState = null }) { Text("取消") }
            }
        )
    }

    // 打开专辑详情时收起全屏播放页
    LaunchedEffect(detail) {
        if (detail != null) fullPlayerOpen = false
    }

    // 从文件管理器等外部意图打开单曲：收起弹层并展开播放页，立即显示并播放新打开的歌曲
    LaunchedEffect(vm.externalOpenSignal) {
        if (vm.externalOpenSignal > 0) {
            detail = null
            queueOpen = false
            eqOpen = false
            sleepOpen = false
            vinylOpen = false
            nativeWallOpen = false
            dismissInput()
            fullPlayerOpen = true
        }
    }

    // 播放失败时明确告知原因，而不是静默跳过
    LaunchedEffect(playerState.errorMessage) {
        val message = playerState.errorMessage
        if (message != null) {
            vm.showToast(message)
            vm.player.clearError()
        }
    }
}

/**
 * 悬浮迷你播放条占掉的那一条高度（内容要给它让出来）。
 * 含独立时间行后初始预留 86dp（后续由 onSizeChanged 实时量取），避免第一帧压住列表底行。
 */
private val MINI_FLOAT_RESERVE = 86.dp

/* ============================================================
 * 手机布局：顶栏 + 内容 + 迷你播放条 + 底部导航
 * ============================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompactLayout(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    positionMsProvider: () -> Long,
    detail: Detail?,
    currentSongTitle: String?,
    onOpenDetail: (Detail) -> Unit,
    onCloseDetail: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    onExpandDragStart: () -> Unit,
    onExpandDragDelta: (Float) -> Unit,
    onExpandDragEnd: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenUsbExclusive: () -> Unit = {},
    onOpenCoverWall: () -> Unit
) {
    val skin = LocalSkin.current
    // 「视图」弹层：专辑 / 艺术家 / 文件夹 —— 从底栏下沉到这里
    var showViewSheet by remember { mutableStateOf(false) }
    // 双击顶栏标题 / logo 弹出的「应用名 + 桌面图标」编辑面板
    var showBrandEditor by remember { mutableStateOf(false) }

    // 悬浮卡片要叠在内容上：内容按卡片高度让出一条底边距，
    // 免得列表最后一行被卡片压住（贴底通栏本来就在内容下面，不需要让）
    val floating = vm.miniPlayerStyle == MiniPlayerStyle.FLOAT

    // 悬浮卡的**实测高度**。设置里能把卡片调到 2 倍高，原来那个写死的
    // MINI_FLOAT_RESERVE(76dp) 就兜不住了 —— 卡片会压住内容底部，
    // 连右下角「回到顶部」都被盖在里面。改成量一次高度，内容让位和那个按钮
    // 都跟着走，用户怎么调都不会再互相挡。
    var miniBarHeightPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val miniBarHeight = with(density) { miniBarHeightPx.toDp() }
    // 还没测到之前先按老值垫着，避免第一帧内容跳动
    val miniReserve = if (miniBarHeightPx > 0) miniBarHeight + 8.dp else MINI_FLOAT_RESERVE
    val liveGlassOn = floating && playerState.hasItem && vm.miniBackdropMaterial.isLiveBackdrop && !skin.inkTheme
    val backdropCapture = com.sonance.player.ui.components.rememberBackdropCaptureState()
    val bottomReserve = if (floating && playerState.hasItem) miniReserve else 0.dp

    Column(Modifier.fillMaxSize()) {

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // 悬浮播放条叠在列表 Box 内：导航栏内边距挂在 Box；经典贴底移出到外层 Column 底部并自带延伸贴底背景与手势避让
                .then(if (floating || !playerState.hasItem) Modifier.navigationBarsPadding() else Modifier)
        ) {
            val shellBg = com.sonance.player.ui.components.LocalShellBgCapture.current
            CompositionLocalProvider(
                com.sonance.player.ui.components.LocalBottomOverlayReserve provides bottomReserve
            ) {
            Column(Modifier.fillMaxSize()) {
            val hasCloudListenTab = vm.scriptSourceEnabled && vm.scriptRecord != null
            val inScriptLibrary = detail == null && vm.tab == LibraryTab.ONLINE &&
                vm.onlineMode != OnlineMode.LX &&
                vm.scriptOnlineActive && hasCloudListenTab
            val inLxHome = detail == null && vm.tab == LibraryTab.ONLINE &&
                vm.onlineMode == OnlineMode.LX && !inScriptLibrary
            val inLxCloudListenDetail = inLxHome && hasCloudListenTab &&
                vm.lxHomeSectionTab == 2 && vm.scriptDetailPlaylist != null
            val topHeaderDimOn = detail == null &&
                !skin.inkTheme &&
                vm.listHeaderDimPct > 0 &&
                (vm.tab != LibraryTab.SETTINGS || vm.settingsListPreviewActive) &&
                vm.tab != LibraryTab.STATS &&
                vm.tab != LibraryTab.ONLINE
            val topHeaderContinues = topHeaderDimOn && (
                (vm.tab in vm.pagerTabs && !(vm.tab == LibraryTab.PLAYLISTS && vm.activeUserPlaylistId != null)) ||
                    vm.tab == LibraryTab.ALBUMS ||
                    vm.tab == LibraryTab.ARTISTS ||
                    vm.tab == LibraryTab.FOLDERS
                )
            val topBarCurtainMod = if (topHeaderDimOn) {
                val dim = (vm.listHeaderDimPct / 100f).coerceIn(0f, 0.95f)
                val curtainBase = if (skin.isLight) skin.surface2 else Color(0xFF0A0705)
                Modifier.drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to curtainBase.copy(alpha = dim * if (topHeaderContinues) 1.00f else 0.92f),
                            1.0f to curtainBase.copy(alpha = dim * if (topHeaderContinues) 0.92f else 0.54f)
                        )
                    )
                    if (!topHeaderContinues) {
                        val lineBase = if (skin.isLight) Color(0xFF141E1A) else Color.White
                        val lineA = if (skin.isLight) 0.16f else 0.28f
                        val inset = 18.dp.toPx()
                        drawRect(
                            brush = Brush.horizontalGradient(
                                0.00f to Color.Transparent,
                                0.28f to lineBase.copy(alpha = lineA * 0.80f),
                                0.50f to lineBase.copy(alpha = lineA),
                                0.72f to lineBase.copy(alpha = lineA * 0.80f),
                                1.00f to Color.Transparent,
                                startX = inset,
                                endX = (size.width - inset).coerceAtLeast(inset + 1f)
                            ),
                            topLeft = Offset(inset, size.height - 1.dp.toPx()),
                            size = Size((size.width - inset * 2f).coerceAtLeast(0f), 1.dp.toPx())
                        )
                    }
                }
            } else Modifier
            AppTopBar(
                // 主页面标题固定成**应用名**：原来跟着页签换（"全部歌曲 · 共 N 首 ·
                // 21 小时"），每切一次页文字都在变，顶栏永远没有稳定锚点。
                // 详情页仍是专辑/艺术家名 —— 那是"我在看什么"的位置指示。
                title = when {
                    detail != null -> detailTitle(vm, detail)
                    inLxHome && hasCloudListenTab -> ""
                    else -> vm.appDisplayName
                },
                subtitle = when {
                    inLxHome -> null
                    inScriptLibrary -> {
                        val name = vm.scriptRecord?.name.orEmpty()
                        if (name.isNotBlank()) "云听 · $name" else "云听"
                    }
                    else -> detail?.let { detailSubtitle(vm, it) } ?: tabSubtitle(vm)
                },
                // 列表页把统计并进标题行（省一整行）；详情页标题可能是长专辑名，
                // 挤一行会把标题截没，所以保持两行
                subtitleInline = detail == null,
                modifier = topBarCurtainMod.statusBarsPadding(),
                centerContent = if (inLxHome) {
                    {
                        com.sonance.player.ui.screens.LxTopDiscoverChartsToggle(
                            selectedTab = vm.lxHomeSectionTab,
                            isSearching = vm.lxQuery.isNotBlank(),
                            showCloudListen = hasCloudListenTab,
                            onSelectTab = { tabIdx ->
                                if (vm.lxQuery.isNotBlank()) vm.clearLxSearch()
                                vm.changeLxHomeSectionTab(tabIdx)
                            }
                        )
                    }
                } else null,
                // 双击标题/logo → 改应用名、换**顶栏图标**（不是桌面图标）
                onTitleDoubleTap = if (detail == null) {
                    { showBrandEditor = true }
                } else null,
                logoId = vm.topBarLogoId,
                customLogoRev = vm.customTopBarLogoRev,
                // 图标选「无」时左上角那块透明区域单击进设置（不至于把入口弄丢）
                onLogoClick = {
                    vm.selectTab(LibraryTab.SETTINGS)
                    onCloseDetail()
                },
                // 只要当前页签已在顶栏分段器内（如 全部/最近/文件夹/艺术家/专辑/收藏/歌单），
                // 左上角始终保留品牌图标不显示返回箭头；仅钻进二级详情或未放进顶栏的独立页才显示返回键。
                onBack = when {
                    detail != null -> { { onCloseDetail() } }
                    inLxCloudListenDetail -> { { vm.closeScriptPlaylist() } }
                    inScriptLibrary -> {
                        if (vm.scriptDetailPlaylist != null) {
                            { vm.closeScriptPlaylist() }
                        } else {
                            {
                                vm.exitScriptOnline()
                                vm.selectTab(LibraryTab.SONGS)
                            }
                        }
                    }
                    vm.tab in vm.pagerTabs -> {
                        if (vm.tab == LibraryTab.PLAYLISTS && vm.activeUserPlaylistId != null) {
                            { vm.closeUserPlaylist() }
                        } else {
                            null
                        }
                    }
                    vm.tab == LibraryTab.ALBUMS || vm.tab == LibraryTab.ARTISTS ||
                        vm.tab == LibraryTab.FOLDERS || vm.tab == LibraryTab.ONLINE ||
                        vm.tab == LibraryTab.STATS ->
                        { { vm.selectTab(LibraryTab.SONGS) } }
                    else -> null
                },
                actions = {
                    val inOnline = vm.tab == LibraryTab.ONLINE
                    // 在线音乐关闭时，这一格不再有「进在线页」的意义，改成刷新本地曲库。
                    val refreshOnly = !inOnline && !vm.onlineMusicEnabled
                    val inSettings = detail == null && vm.tab == LibraryTab.SETTINGS
                    val viewActive = vm.tab == LibraryTab.ALBUMS ||
                        vm.tab == LibraryTab.ARTISTS ||
                        vm.tab == LibraryTab.FOLDERS ||
                        vm.tab == LibraryTab.PLAYLISTS ||
                        vm.tab == LibraryTab.STATS
                    val onlineIcon = when {
                        inOnline -> if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.InkClose else SonanceIcons.Close
                        refreshOnly -> if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.RefreshFlow else SonanceIcons.Refresh
                        else -> if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.CloudMist else SonanceIcons.Cloud
                    }
                    val onlineLabel = when {
                        inOnline -> "关闭在线音乐"
                        refreshOnly -> "刷新本地曲库"
                        else -> "在线音乐"
                    }
                    val onOnlineClick: () -> Unit = {
                        if (inOnline) {
                            vm.selectTab(LibraryTab.SONGS)
                        } else if (refreshOnly) {
                            vm.scan()
                        } else {
                            vm.selectTab(LibraryTab.ONLINE)
                            onCloseDetail()
                        }
                    }
                    // 已经停在设置页时齿轮变成 ✕ ——「全屏接管」页原样图标点上去没反应，看着像坏了。
                    val onSettingsClick: () -> Unit = {
                        if (inSettings) {
                            vm.selectTab(LibraryTab.SONGS)
                        } else {
                            vm.selectTab(LibraryTab.SETTINGS)
                            onCloseDetail()
                        }
                    }

                    val topBarIconDp = vm.topBarIconSize.actionIconDp.dp
                    val showDownloadEntry = vm.hasActiveDownloads && !inOnline
                    if (vm.topBarIconsMode) {
                        // 下载管理智能入口：仅在有下载任务或处于在线音乐页时出现，平时不占主界面顶栏空间
                        if (showDownloadEntry) {
                            Box(contentAlignment = Alignment.TopEnd) {
                                IconAction(
                                    icon = SonanceIcons.Download,
                                    contentDescription = if (vm.hasActiveDownloads) "正在下载 (${vm.activeDownloadCount})" else "下载管理",
                                    onClick = { vm.openDownloadManager() },
                                    iconSize = topBarIconDp,
                                    tint = if (vm.hasActiveDownloads) skin.accent else skin.textDim
                                )
                                if (vm.hasActiveDownloads) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 7.dp, end = 7.dp)
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(skin.accent)
                                    )
                                }
                            }
                        }
                        if (detail == null) {
                            // ① 视图切换（设置里可隐藏）
                            if (vm.showViewIcon) {
                                IconAction(
                                    icon = if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.ScrollLayers else SonanceIcons.Layers,
                                    contentDescription = "切换视图",
                                    onClick = { showViewSheet = true },
                                    iconSize = topBarIconDp,
                                    tint = if (viewActive) skin.accent else skin.textDim
                                )
                            }
                            // ② 在线音乐 / 刷新（设置里可隐藏）
                            if (vm.showOnlineIcon) {
                                IconAction(
                                    icon = onlineIcon,
                                    contentDescription = onlineLabel,
                                    onClick = onOnlineClick,
                                    iconSize = topBarIconDp,
                                    tint = if (inOnline) skin.accent else skin.textDim
                                )
                            }
                        }
                        // ③ 设置：三图标模式下固定保留在最右
                        IconAction(
                            icon = if (inSettings) {
                                if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.InkClose else SonanceIcons.Close
                            } else {
                                if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.LotusSettings else SonanceIcons.Settings
                            },
                            contentDescription = if (inSettings) "关闭设置" else "皮肤与设置",
                            onClick = onSettingsClick,
                            iconSize = topBarIconDp,
                            tint = if (inSettings) skin.accent else skin.textDim
                        )
                    } else {
                        // 三点菜单模式：视图 / 在线 / 设置全部收进一个竖向 ⁝
                        var menuOpen by remember { mutableStateOf(false) }
                        Box {
                            IconAction(
                                icon = if (skin.inkTheme) com.sonance.player.ui.icon.InkIcons.InkMore else SonanceIcons.MoreVertical,
                                contentDescription = "更多",
                                onClick = { menuOpen = true },
                                iconSize = topBarIconDp,
                                tint = if (menuOpen) skin.accent else skin.textDim
                            )
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false }
                            ) {
                                if (detail == null) {
                                    MenuRow(
                                        icon = SonanceIcons.Layers,
                                        label = "切换视图",
                                        selected = viewActive,
                                        onClick = { menuOpen = false; showViewSheet = true }
                                    )
                                    MenuRow(
                                        icon = onlineIcon,
                                        label = onlineLabel,
                                        selected = inOnline,
                                        onClick = { menuOpen = false; onOnlineClick() }
                                    )
                                }
                                MenuRow(
                                    icon = SonanceIcons.Download,
                                    label = if (vm.hasActiveDownloads) "下载管理 (${vm.activeDownloadCount})" else "下载管理",
                                    selected = vm.hasActiveDownloads,
                                    onClick = { menuOpen = false; vm.openDownloadManager() }
                                )
                                MenuRow(
                                    icon = if (inSettings) SonanceIcons.Close else SonanceIcons.Settings,
                                    label = if (inSettings) "关闭设置" else "皮肤与设置",
                                    selected = inSettings,
                                    onClick = { menuOpen = false; onSettingsClick() }
                                )
                            }
                        }
                    }
                }
            )
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // 仅录制列表/内容视口本身，将顶栏 AppTopBar 完全隔离在液态玻璃捕获范围之外
                        .captureBackdropForGlass(
                            state = backdropCapture,
                            enabled = liveGlassOn,
                            underlayer = shellBg,
                            fallbackBg = skin.bg
                        )
                ) {
                    com.sonance.player.ui.components.SongSwitchRippleSurface(
                        modifier = Modifier.fillMaxSize()
                    ) {
                    val routeKey = ContentStageKey(
                        detail = detail,
                        nonPagerTab = if (detail == null && vm.tab in vm.pagerTabs) null else vm.tab
                    )
                    AnimatedContent(
                        targetState = routeKey,
                        transitionSpec = {
                            val forward = (targetState.detail != null && initialState.detail == null) ||
                                (initialState.nonPagerTab == null && targetState.nonPagerTab != null)
                            pageTransitionSpec(vm.pageTransitionStyle, vm.motionFeel, forward = forward)
                        },
                        label = "compactContentRoute",
                        modifier = Modifier.fillMaxSize()
                    ) { key ->
                        if (key.detail == null && key.nonPagerTab == null) {
                            // 左右滑动的曲库页（页签集合可在视图弹层里自定义）
                            LibraryPagerScreen(
                                vm = vm,
                                playerState = playerState,
                                onOpenFolder = { path -> onOpenDetail(Detail.FolderDetail(path)) },
                                onOpenAlbum = { album -> onOpenDetail(Detail.AlbumDetail(album.albumId)) },
                                onOpenArtist = { name -> onOpenDetail(Detail.ArtistDetail(name)) },
                                onOpenCoverWall = onOpenCoverWall
                            )
                        } else {
                            ScreenBody(
                                vm = vm,
                                playerState = playerState,
                                detail = key.detail,
                                onOpenDetail = onOpenDetail,
                                onOpenEqualizer = onOpenEqualizer,
                                onOpenUsbExclusive = onOpenUsbExclusive,
                                reportCurrentVisibility = key.detail == null,
                                tabOverride = key.nonPagerTab ?: vm.tab
                            )
                        }
                    }
                    }

                    // 右下角悬浮按钮组：放大镜（聚焦搜索框 + 弹键盘）在上，
                    // 定位（回到正在播放）在下。放大镜在曲库滑动页常驻；
                    // 定位按钮只在歌曲列表页（全部 / 最近 / 收藏）且当前歌不在可视区时出现。
                    if (detail == null && vm.tab == LibraryTab.ONLINE) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 19.dp, bottom = if (floating && playerState.hasItem) miniReserve + 5.dp else 13.dp)
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(skin.surface.copy(alpha = 0.68f))
                                .border(1.dp, skin.border, CircleShape)
                                .clickable { vm.openDownloadManager() },
                            contentAlignment = Alignment.Center
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = SonanceIcons.Download,
                                contentDescription = if (vm.hasActiveDownloads) "正在下载 (${vm.activeDownloadCount})" else "下载管理",
                                tint = if (vm.hasActiveDownloads) skin.accent else skin.textDim,
                                modifier = Modifier.size(20.dp)
                            )
                            if (vm.hasActiveDownloads) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 8.dp, end = 8.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(skin.accent)
                                )
                            }
                        }
                    }

                    if (detail == null && vm.tab in vm.pagerTabs) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(end = 19.dp, bottom = if (floating && playerState.hasItem) miniReserve + 5.dp else 13.dp),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SearchCurrentButton(onClick = { vm.requestSearchFocus() })
                            if (vm.tab.isSongListTab &&
                                playerState.hasItem && !vm.currentSongVisible
                            ) {
                                LocateCurrentSongButton(onClick = { vm.requestScrollToCurrent() })
                            }
                        }
                    }
                }
            }
            }

            // 悬浮播放条：叠在列表 Box 上（Align.BottomCenter），处于录制容器外部避免递归自采样
            if (floating && playerState.hasItem) {
                CompositionLocalProvider(
                    com.sonance.player.ui.components.LocalBackdropCapture provides backdropCapture
                ) {
                MiniPlayer(
                    state = playerState,
                    song = null,
                    onOpen = onOpenFullPlayer,
                    onPlayPause = { vm.dispatchPlayPause() },
                    onNext = { vm.dispatchNext() },
                    onPrev = { vm.dispatchPrevious() },
                    style = vm.miniPlayerStyle,
                    glass = vm.miniGlassStyle,
                    glassBlur = vm.miniGlassBlur,
                    glassVisibility = vm.miniGlassVisibility,
                    cardOpacity = vm.miniCardOpacity,
                    progressStyle = vm.miniProgressStyle,
                    showTime = vm.miniShowTime,
                    swipeStyle = vm.miniSwipeStyle,
                    swipeLeftPct = vm.miniSwipeLeftPct,
                    swipeRightPct = vm.miniSwipeRightPct,
                    heightScale = vm.miniHeightScale / 100f,
                    coverScale = vm.miniCoverScale / 100f,
                    bottomDp = vm.miniFloatBottomDp,
                    cornerDp = vm.miniFloatCornerDp,
                    topCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatTopCornerDp else vm.miniFloatCornerDp,
                    bottomCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatBottomCornerDp else vm.miniFloatCornerDp,
                    coverCornerDp = vm.miniCoverCornerDp,
                    sideMarginDp = vm.miniFloatSideMarginDp,
                    positionMsProvider = positionMsProvider,
                    onSeek = { vm.dispatchSeekTo(it) },
                    backdropMaterial = vm.miniBackdropMaterial,
                    visualizerEnabled = vm.miniVisualizerEnabled,
                    horizontalGesture = vm.miniHorizontalGesture,
                    swipeUpToOpen = vm.miniSwipeUpToOpen,
                    onExpandDragStart = onExpandDragStart,
                    onExpandDragDelta = onExpandDragDelta,
                    onExpandDragEnd = onExpandDragEnd,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        // 量出真实高度：内容让位、回到顶部按钮的避让都靠它
                        .onSizeChanged { miniBarHeightPx = it.height }
                )
                }
            }
        }
        // 经典贴底通栏：放在外层 Column 最底部，不遮挡列表底行，内部把底色延伸进系统导航栏并避开手势区
        if (!floating && playerState.hasItem) {
            MiniPlayer(
                state = playerState,
                song = null,
                onOpen = onOpenFullPlayer,
                onPlayPause = { vm.dispatchPlayPause() },
                onNext = { vm.dispatchNext() },
                onPrev = { vm.dispatchPrevious() },
                style = vm.miniPlayerStyle,
                glass = vm.miniGlassStyle,
                glassBlur = vm.miniGlassBlur,
                glassVisibility = vm.miniGlassVisibility,
                cardOpacity = vm.miniCardOpacity,
                progressStyle = vm.miniProgressStyle,
                showTime = vm.miniShowTime,
                swipeStyle = vm.miniSwipeStyle,
                swipeLeftPct = vm.miniSwipeLeftPct,
                swipeRightPct = vm.miniSwipeRightPct,
                heightScale = vm.miniHeightScale / 100f,
                coverScale = vm.miniCoverScale / 100f,
                bottomDp = vm.miniFloatBottomDp,
                cornerDp = vm.miniFloatCornerDp,
                topCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatTopCornerDp else vm.miniFloatCornerDp,
                bottomCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatBottomCornerDp else vm.miniFloatCornerDp,
                coverCornerDp = vm.miniCoverCornerDp,
                sideMarginDp = vm.miniFloatSideMarginDp,
                positionMsProvider = positionMsProvider,
                swipeUpToOpen = vm.miniSwipeUpToOpen,
                onExpandDragStart = onExpandDragStart,
                onExpandDragDelta = onExpandDragDelta,
                onExpandDragEnd = onExpandDragEnd
            )
        }
        // 底栏已移除：五个入口重新分层（三页滑动 / 视图弹层 / 右上角在线）
    }

    if (showViewSheet) {
        val viewSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showViewSheet = false },
            sheetState = viewSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = skin.surface.solidSurface(),
            scrimColor = Color.Black.copy(alpha = 0.56f),
            dragHandle = null
        ) {
            ViewPickerSheet(
                vm = vm,
                current = vm.tab,
                onPick = { tab ->
                    vm.selectTab(tab)
                    onCloseDetail()
                    showViewSheet = false
                },
                onScan = {
                    if (vm.scanState != ScanState.SCANNING) vm.scan()
                },
                onOpenWall = {
                    showViewSheet = false
                    onOpenCoverWall()
                },
                onOpenDlna = {
                    showViewSheet = false
                    onOpenDetail(Detail.Dlna)
                },
                onOpenWebDav = {
                    showViewSheet = false
                    onOpenDetail(Detail.WebDav)
                }
            )
        }
    }

    if (showBrandEditor) {
        BrandEditorDialog(vm = vm, onDismiss = { showBrandEditor = false })
    }
}

/**
 * 方案 A · 琉璃中枢（Bento 黄金拼图 + 顶部扫描胶囊 + 统一柔光探索组 + 二级滑入顶部切换栏管理页）。
 */
private enum class ViewSheetGlyph {
    SONGS, PLAYLISTS, ALBUMS, ARTISTS, FOLDERS, STATS, COVER_WALL, DLAN, WEBDAV, TAB_BAR
}

private fun formatViewCount(n: Int): String {
    val s = n.coerceAtLeast(0).toString()
    if (s.length <= 3) return s
    return buildString {
        val rem = s.length % 3
        if (rem > 0) {
            append(s.substring(0, rem))
            if (rem < s.length) append(',')
        }
        var i = rem
        while (i < s.length) {
            append(s.substring(i, i + 3))
            i += 3
            if (i < s.length) append(',')
        }
    }
}

@Composable
private fun ViewPickerSheet(
    vm: SonanceViewModel,
    current: LibraryTab,
    onPick: (LibraryTab) -> Unit,
    onScan: () -> Unit,
    onOpenWall: () -> Unit,
    onOpenDlna: () -> Unit = {},
    onOpenWebDav: () -> Unit = {}
) {
    val skin = LocalSkin.current
    var managingTabs by remember { mutableStateOf(false) }
    BackHandler(enabled = managingTabs) { managingTabs = false }

    val tileSurface = when {
        skin.isLight -> Color.White.copy(alpha = 0.84f)
        skin.immersive -> Color.White.copy(alpha = 0.052f)
        else -> skin.surface2
    }
    val idleBorder = if (skin.isLight) {
        Color(0xFF141E1A).copy(alpha = 0.08f)
    } else {
        Color.White.copy(alpha = 0.085f)
    }
    val hairline = if (skin.isLight) {
        Color(0xFF141E1A).copy(alpha = 0.065f)
    } else {
        Color.White.copy(alpha = 0.068f)
    }
    val scanning = vm.scanState == ScanState.SCANNING

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                // 顶部极轻主题微晕，从弹窗顶边圆角无缝向下过渡
                val glowH = (size.height * 0.42f).coerceAtLeast(180f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.08f else 0.11f),
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = glowH
                    ),
                    size = Size(size.width, glowH)
                )
            }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // 与播放页「更多」弹窗一致的紧凑拖动把手（总高 24dp，融入背景无色差断层）
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(skin.textMuted.copy(alpha = 0.36f))
                )
            }
            AnimatedContent(
                targetState = managingTabs,
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it / 3 } +
                            fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it / 5 } +
                                fadeOut(tween(160)))
                    } else {
                        (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { -it / 5 } +
                            fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { it / 3 } +
                                fadeOut(tween(160)))
                    }
                },
                label = "viewSheetLevel"
            ) { inManager ->
                if (!inManager) {
                    ViewSheetMainPage(
                        vm = vm,
                        current = current,
                        scanning = scanning,
                        tileSurface = tileSurface,
                        idleBorder = idleBorder,
                        hairline = hairline,
                        onPick = onPick,
                        onScan = onScan,
                        onOpenWall = onOpenWall,
                        onOpenDlna = onOpenDlna,
                        onOpenWebDav = onOpenWebDav,
                        onOpenTabManager = { managingTabs = true }
                    )
                } else {
                    PagerTabBarSubPage(
                        vm = vm,
                        tileSurface = tileSurface,
                        idleBorder = idleBorder,
                        onBack = { managingTabs = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun ViewSheetMainPage(
    vm: SonanceViewModel,
    current: LibraryTab,
    scanning: Boolean,
    tileSurface: Color,
    idleBorder: Color,
    hairline: Color,
    onPick: (LibraryTab) -> Unit,
    onScan: () -> Unit,
    onOpenWall: () -> Unit,
    onOpenDlna: () -> Unit,
    onOpenWebDav: () -> Unit,
    onOpenTabManager: () -> Unit
) {
    val skin = LocalSkin.current
    val songCountText = formatViewCount(vm.songs.size)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1) 顶部轻标题栏 + 右上角「扫描曲库」胶囊
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "曲库视图",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = skin.text
                )
                Text(
                    text = if (scanning) "正在扫描本地音频与元数据…" else "本地曲库 · 共 $songCountText 首",
                    fontSize = 11.5.sp,
                    color = skin.textDim
                )
            }
            ViewSheetScanPill(
                scanning = scanning,
                onClick = onScan
            )
        }

        // 2) 5 格黄金 Bento 拼图（左大右双 + 下方均分双格，零奇数空缺）
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                // 左大 Hero 卡：全部歌曲
                val songsActive = current == LibraryTab.SONGS
                val heroShape = RoundedCornerShape(20.dp)
                val heroBorderColor = if (songsActive) skin.accent.copy(alpha = 0.48f) else idleBorder
                Box(
                    modifier = Modifier
                        .weight(1.16f)
                        .height(132.dp)
                        .clip(heroShape)
                        .then(
                            if (songsActive) {
                                Modifier.background(
                                    Brush.linearGradient(
                                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.18f else 0.22f),
                                        1f to skin.accent.copy(alpha = if (skin.isLight) 0.05f else 0.06f)
                                    )
                                )
                            } else {
                                Modifier.background(tileSurface)
                            }
                        )
                        .drawBehind {
                            if (songsActive) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        0f to skin.accent.copy(alpha = if (skin.isLight) 0.18f else 0.24f),
                                        1f to Color.Transparent,
                                        center = Offset(size.width * 0.92f, size.height * 0.92f),
                                        radius = size.minDimension * 0.72f
                                    ),
                                    radius = size.minDimension * 0.72f,
                                    center = Offset(size.width * 0.92f, size.height * 0.92f)
                                )
                            }
                        }
                        .border(if (songsActive) 1.dp else 0.7.dp, heroBorderColor, heroShape)
                        .clickable { onPick(LibraryTab.SONGS) }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ViewSheetDuotoneIcon(ViewSheetGlyph.SONGS, size = 24.dp)
                            if (songsActive) {
                                Box(
                                    Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(skin.accent)
                                )
                            }
                        }
                        Column {
                            Text(
                                text = songCountText,
                                fontSize = 25.sp,
                                fontWeight = FontWeight.Bold,
                                color = skin.text,
                                style = androidx.compose.material3.MaterialTheme.typography.headlineSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = if (songsActive) "全部歌曲 · 当前浏览" else "全部歌曲",
                                fontSize = 11.5.sp,
                                color = if (songsActive) skin.accent else skin.textDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                // 右侧竖排双格：歌单 + 专辑
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    ViewSheetBentoTile(
                        glyph = ViewSheetGlyph.PLAYLISTS,
                        title = "歌单",
                        countText = "${vm.userPlaylists.size} 个自建",
                        active = current == LibraryTab.PLAYLISTS,
                        tileSurface = tileSurface,
                        idleBorder = idleBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(61.5.dp),
                        onClick = { onPick(LibraryTab.PLAYLISTS) }
                    )
                    ViewSheetBentoTile(
                        glyph = ViewSheetGlyph.ALBUMS,
                        title = "专辑",
                        countText = "${formatViewCount(vm.albums.size)} 张",
                        active = current == LibraryTab.ALBUMS,
                        tileSurface = tileSurface,
                        idleBorder = idleBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(61.5.dp),
                        onClick = { onPick(LibraryTab.ALBUMS) }
                    )
                }
            }

            // 下方均分双格：艺术家 + 文件夹
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                ViewSheetBentoTile(
                    glyph = ViewSheetGlyph.ARTISTS,
                    title = "艺术家",
                    countText = "${formatViewCount(vm.artists.size)} 位",
                    active = current == LibraryTab.ARTISTS,
                    tileSurface = tileSurface,
                    idleBorder = idleBorder,
                    modifier = Modifier
                        .weight(1f)
                        .height(61.5.dp),
                    onClick = { onPick(LibraryTab.ARTISTS) }
                )
                ViewSheetBentoTile(
                    glyph = ViewSheetGlyph.FOLDERS,
                    title = "文件夹",
                    countText = "${formatViewCount(vm.folders.size)} 个目录",
                    active = current == LibraryTab.FOLDERS,
                    tileSurface = tileSurface,
                    idleBorder = idleBorder,
                    modifier = Modifier
                        .weight(1f)
                        .height(61.5.dp),
                    onClick = { onPick(LibraryTab.FOLDERS) }
                )
            }
        }

        // 3) 更多探索（无重框统一柔光玻璃分组容器）
        Text(
            text = "更多探索",
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = skin.textMuted,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )
        val groupShape = RoundedCornerShape(20.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(groupShape)
                .background(tileSurface)
                .border(0.7.dp, idleBorder, groupShape)
        ) {
            ViewSheetExploreRow(
                glyph = ViewSheetGlyph.STATS,
                title = "听歌统计",
                subtitle = "收听时长 · 歌手偏好 · 连续天数",
                selected = current == LibraryTab.STATS,
                onClick = { onPick(LibraryTab.STATS) }
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp, end = 14.dp)
                    .height(0.65.dp)
                    .background(hairline)
            )
            ViewSheetExploreRow(
                glyph = ViewSheetGlyph.COVER_WALL,
                title = "封面墙 · 随便听听",
                subtitle = "沉浸式 3D 浏览全部专辑",
                selected = false,
                onClick = onOpenWall
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp, end = 14.dp)
                    .height(0.65.dp)
                    .background(hairline)
            )
            ViewSheetExploreRow(
                glyph = ViewSheetGlyph.DLAN,
                title = "D-LAN 共享与投屏",
                subtitle = "浏览局域网曲库并投屏到音箱或电视",
                selected = false,
                onClick = onOpenDlna
            )
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 48.dp, end = 14.dp)
                    .height(0.65.dp)
                    .background(hairline)
            )
            ViewSheetExploreRow(
                glyph = ViewSheetGlyph.WEBDAV,
                title = "WebDAV 云盘音乐",
                subtitle = if (vm.webDavServers.isNotEmpty()) {
                    "已配置 ${vm.webDavServers.size} 个云盘 · NAS / Alist / 坚果云"
                } else {
                    "挂载 NAS / Alist / 坚果云 · 加密保存在线听"
                },
                selected = false,
                onClick = onOpenWebDav
            )
        }

        // 4) 底部收拢的「自定义顶部切换栏」预览入口条 → 点击丝滑左滑进二级页
        val tabs = vm.pagerTabs
        val entryShape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp)
                .clip(entryShape)
                .background(tileSurface)
                .border(0.7.dp, idleBorder, entryShape)
                .clickable(onClick = onOpenTabManager)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            ViewSheetDuotoneIcon(ViewSheetGlyph.TAB_BAR, size = 21.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "自定义顶部切换栏",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = skin.text,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${tabs.size} / 5",
                        fontSize = 11.sp,
                        color = skin.textMuted
                    )
                    Spacer(Modifier.width(3.dp))
                    androidx.compose.material3.Icon(
                        imageVector = SonanceIcons.ArrowLeft,
                        contentDescription = null,
                        tint = skin.textMuted,
                        modifier = Modifier
                            .size(13.dp)
                            .rotate(180f)
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    tabs.forEachIndexed { idx, tab ->
                        val pinned = idx == 0
                        val chipBg = if (pinned) {
                            skin.accent.copy(alpha = if (skin.isLight) 0.13f else 0.15f)
                        } else {
                            if (skin.isLight) Color.Black.copy(alpha = 0.045f) else Color.White.copy(alpha = 0.065f)
                        }
                        val chipBorder = if (pinned) skin.accent.copy(alpha = 0.30f) else hairline
                        Text(
                            text = pagerShortLabel(tab),
                            fontSize = 10.5.sp,
                            fontWeight = if (pinned) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (pinned) skin.accent else skin.textDim,
                            maxLines = 1,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(chipBg)
                                .border(0.6.dp, chipBorder, CircleShape)
                                .padding(horizontal = 7.5.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewSheetScanPill(
    scanning: Boolean,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    val spinAngle = if (scanning) {
        val transition = rememberInfiniteTransition(label = "viewScanSpin")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "viewScanDeg"
        )
        deg
    } else 0f

    val shape = CircleShape
    Row(
        modifier = Modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    0f to skin.accent.copy(alpha = if (skin.isLight) 0.16f else 0.18f),
                    1f to skin.accent.copy(alpha = if (skin.isLight) 0.07f else 0.07f)
                )
            )
            .border(0.85.dp, skin.accent.copy(alpha = 0.34f), shape)
            .clickable(enabled = !scanning, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        androidx.compose.material3.Icon(
            imageVector = SonanceIcons.Refresh,
            contentDescription = "扫描本地歌曲",
            tint = skin.accent,
            modifier = Modifier
                .size(14.dp)
                .rotate(spinAngle)
        )
        Text(
            text = if (scanning) "扫描中…" else "扫描曲库",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = skin.accent,
            maxLines = 1
        )
    }
}

@Composable
private fun ViewSheetBentoTile(
    glyph: ViewSheetGlyph,
    title: String,
    countText: String,
    active: Boolean,
    tileSurface: Color,
    idleBorder: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    val shape = RoundedCornerShape(17.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(
                if (active) skin.accent.copy(alpha = if (skin.isLight) 0.13f else 0.15f)
                else tileSurface
            )
            .border(
                width = if (active) 1.dp else 0.7.dp,
                color = if (active) skin.accent.copy(alpha = 0.45f) else idleBorder,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ViewSheetDuotoneIcon(glyph, size = 21.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (active) skin.accent else skin.text,
                maxLines = 1
            )
            Text(
                text = countText,
                fontSize = 11.sp,
                color = skin.textMuted,
                style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum"
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (active) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(skin.accent)
            )
        }
    }
}

@Composable
private fun ViewSheetExploreRow(
    glyph: ViewSheetGlyph,
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (selected) Modifier.background(skin.accent.copy(alpha = if (skin.isLight) 0.10f else 0.12f))
                else Modifier
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ViewSheetDuotoneIcon(glyph, size = 21.dp)
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) skin.accent else skin.text,
                maxLines = 1
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                color = skin.textDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        androidx.compose.material3.Icon(
            imageVector = SonanceIcons.ArrowLeft,
            contentDescription = null,
            tint = if (selected) skin.accent else skin.textMuted,
            modifier = Modifier
                .size(14.dp)
                .rotate(180f)
        )
    }
}

/** 二级页：管理顶部切换栏（增删、调序，从主面板丝滑滑入） */
@Composable
private fun PagerTabBarSubPage(
    vm: SonanceViewModel,
    tileSurface: Color,
    idleBorder: Color,
    onBack: () -> Unit
) {
    val skin = LocalSkin.current
    val tabs = vm.pagerTabs
    val maxTabs = 5
    val available = vm.pagerTabCandidates.filter { it !in tabs }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 18.dp)
            .padding(bottom = 22.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(tileSurface)
                    .border(0.7.dp, idleBorder, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.Icon(
                    imageVector = SonanceIcons.ArrowLeft,
                    contentDescription = "返回",
                    tint = skin.text,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = "管理顶部切换栏",
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = skin.text,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${tabs.size} / $maxTabs",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.accent,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(skin.accent.copy(alpha = 0.14f))
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }

        Text(
            text = "「全部」固定在首位，其余可自由增删与调整左右滑动顺序，最多保留 5 个页签。",
            fontSize = 12.sp,
            color = skin.textDim,
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 2.dp)
        )

        tabs.forEachIndexed { index, tab ->
            val locked = tab == LibraryTab.SONGS
            val rowShape = RoundedCornerShape(14.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(tileSurface)
                    .border(0.7.dp, idleBorder, rowShape)
                    .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (skin.isLight) Color.Black.copy(alpha = 0.06f)
                            else Color.White.copy(alpha = 0.07f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${index + 1}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = skin.textMuted
                    )
                }
                Text(
                    text = pagerShortLabel(tab),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text,
                    modifier = Modifier.weight(1f)
                )
                if (locked) {
                    Text(
                        text = "固定首位",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = skin.accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(skin.accent.copy(alpha = 0.13f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                } else {
                    ManagerIconButton(
                        icon = SonanceIcons.ArrowUp,
                        enabled = index > 1,
                        onClick = {
                            val list = tabs.toMutableList()
                            val moved = list.removeAt(index)
                            list.add(index - 1, moved)
                            vm.changePagerTabs(list)
                        }
                    )
                    ManagerIconButton(
                        icon = SonanceIcons.ArrowUp,
                        rotate = 180f,
                        enabled = index < tabs.lastIndex,
                        onClick = {
                            val list = tabs.toMutableList()
                            val moved = list.removeAt(index)
                            list.add(index + 1, moved)
                            vm.changePagerTabs(list)
                        }
                    )
                    ManagerIconButton(
                        icon = SonanceIcons.Close,
                        enabled = tabs.size > 1,
                        onClick = { vm.changePagerTabs(tabs.filter { it != tab }) }
                    )
                }
            }
        }

        if (available.isNotEmpty()) {
            Text(
                text = "可添加的页签",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = skin.textMuted,
                modifier = Modifier.padding(start = 2.dp, top = 8.dp)
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                available.forEach { tab ->
                    val canAdd = tabs.size < maxTabs
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (canAdd) skin.accent.copy(alpha = if (skin.isLight) 0.10f else 0.11f)
                                else tileSurface
                            )
                            .border(
                                width = 0.8.dp,
                                color = if (canAdd) skin.accent.copy(alpha = 0.36f) else idleBorder,
                                shape = CircleShape
                            )
                            .clickable(enabled = canAdd) { vm.changePagerTabs(tabs + tab) }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = SonanceIcons.Plus,
                            contentDescription = null,
                            tint = if (canAdd) skin.accent else skin.textDim,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = pagerShortLabel(tab),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (canAdd) skin.text else skin.textDim
                        )
                    }
                }
            }
        }
    }
}

/** 方案 A 专属无框双色精致彩色图标（矢量绘制，零额外资源膨胀，自适应明暗主题） */
@Composable
private fun ViewSheetDuotoneIcon(
    glyph: ViewSheetGlyph,
    size: Dp = 21.dp
) {
    val skin = LocalSkin.current
    val mint = if (skin.isLight) Color(0xFF0EA57A) else Color(0xFF3ED6A8)
    val amber = if (skin.isLight) Color(0xFFE08E2A) else Color(0xFFF6B365)
    val sky = if (skin.isLight) Color(0xFF2B87E8) else Color(0xFF6EB5FF)
    val rose = if (skin.isLight) Color(0xFFE0526B) else Color(0xFFF47C8E)
    val violet = if (skin.isLight) Color(0xFF7B5CE0) else Color(0xFFA78BFA)
    val neutral = if (skin.isLight) Color(0xFF1A2420).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.16f)

    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension / 24f
        when (glyph) {
            ViewSheetGlyph.SONGS -> {
                drawRoundRect(
                    color = mint.copy(alpha = 0.22f),
                    topLeft = Offset(3f * u, 4f * u),
                    size = Size(18f * u, 16f * u),
                    cornerRadius = CornerRadius(5f * u, 5f * u)
                )
                // 双音符主杆 + 符头
                drawLine(
                    color = mint,
                    start = Offset(10f * u, 15.6f * u),
                    end = Offset(10f * u, 8.6f * u),
                    strokeWidth = 2.0f * u,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = mint,
                    start = Offset(16.2f * u, 14.4f * u),
                    end = Offset(16.2f * u, 7.4f * u),
                    strokeWidth = 2.0f * u,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = mint,
                    start = Offset(10f * u, 8.6f * u),
                    end = Offset(16.2f * u, 7.4f * u),
                    strokeWidth = 2.2f * u,
                    cap = StrokeCap.Round
                )
                drawCircle(color = mint, radius = 2.15f * u, center = Offset(8.4f * u, 16.0f * u))
                drawCircle(color = mint, radius = 2.15f * u, center = Offset(14.6f * u, 14.8f * u))
            }

            ViewSheetGlyph.PLAYLISTS -> {
                drawRoundRect(amber, Offset(3f * u, 5.2f * u), Size(14f * u, 2.4f * u), CornerRadius(1.2f * u, 1.2f * u))
                drawRoundRect(amber.copy(alpha = 0.72f), Offset(3f * u, 10.6f * u), Size(10.8f * u, 2.4f * u), CornerRadius(1.2f * u, 1.2f * u))
                drawRoundRect(amber.copy(alpha = 0.44f), Offset(3f * u, 16.0f * u), Size(8f * u, 2.4f * u), CornerRadius(1.2f * u, 1.2f * u))
                drawCircle(amber, radius = 3.2f * u, center = Offset(17.5f * u, 15.6f * u))
            }

            ViewSheetGlyph.ALBUMS -> {
                val c = Offset(12f * u, 12f * u)
                drawCircle(sky.copy(alpha = 0.24f), radius = 9f * u, center = c)
                drawCircle(sky, radius = 5.9f * u, center = c, style = Stroke(width = 1.8f * u))
                drawCircle(sky, radius = 2.2f * u, center = c)
            }

            ViewSheetGlyph.ARTISTS -> {
                drawCircle(rose, radius = 3.6f * u, center = Offset(10f * u, 8.5f * u))
                drawCircle(rose.copy(alpha = 0.52f), radius = 2.3f * u, center = Offset(17.2f * u, 9.8f * u))
                val bodyPath = Path().apply {
                    moveTo(3.5f * u, 19.2f * u)
                    cubicTo(4.2f * u, 15.6f * u, 6.8f * u, 14f * u, 10f * u, 14f * u)
                    cubicTo(13.2f * u, 14f * u, 15.8f * u, 15.6f * u, 16.5f * u, 19.2f * u)
                    close()
                }
                drawPath(bodyPath, color = rose.copy(alpha = 0.36f))
            }

            ViewSheetGlyph.FOLDERS -> {
                val tabPath = Path().apply {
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
                drawPath(tabPath, color = violet.copy(alpha = 0.30f))
                drawRoundRect(
                    color = violet,
                    topLeft = Offset(3f * u, 9.6f * u),
                    size = Size(18f * u, 10.4f * u),
                    cornerRadius = CornerRadius(2.6f * u, 2.6f * u)
                )
            }

            ViewSheetGlyph.STATS -> {
                drawRoundRect(mint.copy(alpha = 0.56f), Offset(4f * u, 12f * u), Size(3.6f * u, 8f * u), CornerRadius(1.8f * u, 1.8f * u))
                drawRoundRect(mint, Offset(10.2f * u, 5.8f * u), Size(3.6f * u, 14.2f * u), CornerRadius(1.8f * u, 1.8f * u))
                drawRoundRect(sky, Offset(16.4f * u, 9.4f * u), Size(3.6f * u, 10.6f * u), CornerRadius(1.8f * u, 1.8f * u))
            }

            ViewSheetGlyph.COVER_WALL -> {
                val r = CornerRadius(2.4f * u, 2.4f * u)
                val sz = Size(7.5f * u, 7.5f * u)
                drawRoundRect(amber, Offset(3.5f * u, 3.5f * u), sz, r)
                drawRoundRect(rose.copy(alpha = 0.85f), Offset(13f * u, 3.5f * u), sz, r)
                drawRoundRect(violet.copy(alpha = 0.80f), Offset(3.5f * u, 13f * u), sz, r)
                drawRoundRect(mint.copy(alpha = 0.88f), Offset(13f * u, 13f * u), sz, r)
            }

            ViewSheetGlyph.DLAN -> {
                drawRoundRect(
                    color = sky.copy(alpha = 0.22f),
                    topLeft = Offset(3f * u, 4.5f * u),
                    size = Size(18f * u, 13.5f * u),
                    cornerRadius = CornerRadius(3f * u, 3f * u)
                )
                val sw = 2.0f * u
                drawCircle(sky, radius = 1.4f * u, center = Offset(5.6f * u, 18.6f * u))
                drawArc(
                    color = sky,
                    startAngle = -90f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(0.4f * u, 13.4f * u),
                    size = Size(10.4f * u, 10.4f * u),
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
                drawArc(
                    color = sky,
                    startAngle = -90f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(-3.2f * u, 9.8f * u),
                    size = Size(17.6f * u, 17.6f * u),
                    style = Stroke(width = sw, cap = StrokeCap.Round)
                )
            }

            ViewSheetGlyph.WEBDAV -> {
                // 双色云朵 + 清音圆点
                drawCircle(mint.copy(alpha = 0.28f), radius = 5.4f * u, center = Offset(10.5f * u, 10.6f * u))
                drawCircle(mint.copy(alpha = 0.24f), radius = 4.2f * u, center = Offset(15.6f * u, 12.2f * u))
                drawRoundRect(
                    color = mint,
                    topLeft = Offset(3.5f * u, 11.2f * u),
                    size = Size(17f * u, 7.2f * u),
                    cornerRadius = CornerRadius(3.6f * u, 3.6f * u)
                )
                drawCircle(Color.White.copy(alpha = 0.92f), radius = 1.3f * u, center = Offset(9.2f * u, 14.8f * u))
                drawCircle(Color.White.copy(alpha = 0.72f), radius = 1.3f * u, center = Offset(13.2f * u, 14.8f * u))
                drawCircle(Color.White.copy(alpha = 0.52f), radius = 1.3f * u, center = Offset(17.0f * u, 14.8f * u))
            }

            ViewSheetGlyph.TAB_BAR -> {
                drawRoundRect(
                    color = mint.copy(alpha = 0.26f),
                    topLeft = Offset(3f * u, 5f * u),
                    size = Size(18f * u, 5.2f * u),
                    cornerRadius = CornerRadius(2.6f * u, 2.6f * u)
                )
                drawRoundRect(
                    color = mint,
                    topLeft = Offset(4.1f * u, 6.1f * u),
                    size = Size(7f * u, 3f * u),
                    cornerRadius = CornerRadius(1.5f * u, 1.5f * u)
                )
                drawRoundRect(
                    color = neutral,
                    topLeft = Offset(3f * u, 13f * u),
                    size = Size(18f * u, 6f * u),
                    cornerRadius = CornerRadius(2.6f * u, 2.6f * u)
                )
            }
        }
    }
}

@Composable
private fun ManagerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    rotate: Float = 0f,
    onClick: () -> Unit
) {
    val skin = LocalSkin.current
    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) skin.textMuted else skin.textDim.copy(alpha = 0.35f),
            modifier = Modifier
                .size(15.dp)
                .rotate(rotate)
        )
    }
}

/* ============================================================
 * 中等宽度（小平板 / 手机横屏）：侧栏 + 内容 + 迷你播放条
 * ============================================================ */

@Composable
private fun MediumLayout(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    positionMsProvider: () -> Long,
    detail: Detail?,
    onOpenDetail: (Detail) -> Unit,
    onCloseDetail: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    onExpandDragStart: () -> Unit,
    onExpandDragDelta: (Float) -> Unit,
    onExpandDragEnd: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenUsbExclusive: () -> Unit = {},
    onOpenCoverWall: () -> Unit
) {
    val skin = LocalSkin.current
    val compactLandscape = isCompactLandscapePhone(LocalConfiguration.current)
    Row(
        Modifier
            .fillMaxSize()
            .then(
                if (compactLandscape) {
                    Modifier
                        .consumeWindowInsets(WindowInsets.statusBars)
                        .padding(horizontal = 24.dp)
                } else Modifier
            )
    ) {
        SideNavigation(
            selected = vm.tab,
            onSelect = {
                vm.selectTab(it)
                onCloseDetail()
            },
            expanded = false,
            songCount = vm.songs.size,
            favoriteCount = vm.favorites.size,
            storageText = "",
            storageFraction = 0f,
            // 沉浸皮肤下侧栏也半透明，与右侧面板同一层背景；系统栏内边距由侧栏内部处理
            translucent = skin.immersive,
            dlnaVisible = true,
            dlnaSelected = detail is Detail.Dlna,
            onOpenDlna = { onOpenDetail(Detail.Dlna) },
            webDavVisible = true,
            webDavSelected = detail is Detail.WebDav,
            onOpenWebDav = { onOpenDetail(Detail.WebDav) },
            appName = vm.appDisplayName,
            logoId = vm.topBarLogoId,
            customLogoRev = vm.customTopBarLogoRev,
            modifier = Modifier
        )
        if (!compactLandscape) {
            Row(Modifier.width(1.dp).fillMaxHeight().background(skin.border)) {}
        }

        val mediumFloating = vm.miniPlayerStyle == MiniPlayerStyle.FLOAT
        var mediumMiniHeightPx by remember { mutableStateOf(0) }
        val mediumDensity = LocalDensity.current
        val mediumMiniReserve = if (mediumMiniHeightPx > 0) {
            with(mediumDensity) { mediumMiniHeightPx.toDp() } + 8.dp
        } else MINI_FLOAT_RESERVE
        val mediumLiveGlass = mediumFloating && playerState.hasItem && vm.miniBackdropMaterial.isLiveBackdrop && !skin.inkTheme
        val mediumBackdropCapture = com.sonance.player.ui.components.rememberBackdropCaptureState()

        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (mediumFloating || !playerState.hasItem) Modifier.navigationBarsPadding() else Modifier)
            ) {
                val mediumShellBg = com.sonance.player.ui.components.LocalShellBgCapture.current
                CompositionLocalProvider(
                    com.sonance.player.ui.components.LocalBottomOverlayReserve provides
                        if (mediumFloating && playerState.hasItem) mediumMiniReserve else 0.dp
                ) {
                    Column(Modifier.fillMaxSize()) {
                        AppTopBar(
                            title = detail?.let { detailTitle(vm, it) } ?: vm.tab.label,
                            subtitle = detail?.let { detailSubtitle(vm, it) } ?: tabSubtitle(vm),
                            subtitleInline = detail == null,
                            modifier = Modifier.statusBarsPadding(),
                            onBack = detail?.let { { onCloseDetail() } },
                            logoId = vm.topBarLogoId,
                            customLogoRev = vm.customTopBarLogoRev,
                            actions = {
                                if (detail == null && vm.tab != LibraryTab.SETTINGS &&
                                    vm.tab != LibraryTab.ONLINE
                                ) {
                                    IconAction(
                                        icon = SonanceIcons.CoverWall,
                                        contentDescription = "封面墙",
                                        onClick = onOpenCoverWall,
                                        iconSize = vm.topBarIconSize.actionIconDp.dp,
                                        tint = skin.textDim
                                    )
                                }
                            }
                        )
                        Box(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .captureBackdropForGlass(
                                    state = mediumBackdropCapture,
                                    enabled = mediumLiveGlass,
                                    underlayer = mediumShellBg,
                                    fallbackBg = skin.bg
                                )
                        ) {
                            com.sonance.player.ui.components.SongSwitchRippleSurface(
                                modifier = Modifier.fillMaxSize()
                            ) {
                            val mediumRouteKey = ContentStageKey(detail = detail, nonPagerTab = vm.tab)
                            AnimatedContent(
                                targetState = mediumRouteKey,
                                transitionSpec = {
                                    val forward = targetState.detail != null && initialState.detail == null
                                    pageTransitionSpec(vm.pageTransitionStyle, vm.motionFeel, forward = forward)
                                },
                                label = "mediumContentRoute",
                                modifier = Modifier.fillMaxSize()
                            ) { key ->
                                ScreenBody(
                                    vm = vm,
                                    playerState = playerState,
                                    detail = key.detail,
                                    onOpenDetail = onOpenDetail,
                                    onOpenEqualizer = onOpenEqualizer,
                                    reportCurrentVisibility = key.detail == null,
                                    tabOverride = key.nonPagerTab ?: vm.tab
                                )
                            }
                            }
                        }
                    }
                }

                if (mediumFloating && playerState.hasItem) {
                    CompositionLocalProvider(
                        com.sonance.player.ui.components.LocalBackdropCapture provides mediumBackdropCapture
                    ) {
                        MiniPlayer(
                            state = playerState,
                            song = null,
                            onOpen = onOpenFullPlayer,
                            onPlayPause = { vm.dispatchPlayPause() },
                            onNext = { vm.dispatchNext() },
                            onPrev = { vm.dispatchPrevious() },
                            style = vm.miniPlayerStyle,
                            glass = vm.miniGlassStyle,
                            glassBlur = vm.miniGlassBlur,
                            glassVisibility = vm.miniGlassVisibility,
                            cardOpacity = vm.miniCardOpacity,
                            progressStyle = vm.miniProgressStyle,
                            showTime = vm.miniShowTime,
                            swipeStyle = vm.miniSwipeStyle,
                            swipeLeftPct = vm.miniSwipeLeftPct,
                            swipeRightPct = vm.miniSwipeRightPct,
                            heightScale = vm.miniHeightScale / 100f,
                            coverScale = vm.miniCoverScale / 100f,
                            bottomDp = vm.miniFloatBottomDp,
                            cornerDp = vm.miniFloatCornerDp,
                            topCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatTopCornerDp else vm.miniFloatCornerDp,
                            bottomCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatBottomCornerDp else vm.miniFloatCornerDp,
                            coverCornerDp = vm.miniCoverCornerDp,
                            sideMarginDp = vm.miniFloatSideMarginDp,
                            positionMsProvider = positionMsProvider,
                            onSeek = { vm.dispatchSeekTo(it) },
                            backdropMaterial = vm.miniBackdropMaterial,
                            visualizerEnabled = vm.miniVisualizerEnabled,
                            horizontalGesture = vm.miniHorizontalGesture,
                            swipeUpToOpen = vm.miniSwipeUpToOpen,
                            onExpandDragStart = onExpandDragStart,
                            onExpandDragDelta = onExpandDragDelta,
                            onExpandDragEnd = onExpandDragEnd,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .onSizeChanged { mediumMiniHeightPx = it.height }
                        )
                    }
                }
            }

            if (!mediumFloating && playerState.hasItem) {
                MiniPlayer(
                    state = playerState,
                    song = null,
                    onOpen = onOpenFullPlayer,
                    onPlayPause = { vm.dispatchPlayPause() },
                    onNext = { vm.dispatchNext() },
                    onPrev = { vm.dispatchPrevious() },
                    style = vm.miniPlayerStyle,
                    glass = vm.miniGlassStyle,
                    glassBlur = vm.miniGlassBlur,
                    glassVisibility = vm.miniGlassVisibility,
                    cardOpacity = vm.miniCardOpacity,
                    progressStyle = vm.miniProgressStyle,
                    showTime = vm.miniShowTime,
                    swipeStyle = vm.miniSwipeStyle,
                    swipeLeftPct = vm.miniSwipeLeftPct,
                    swipeRightPct = vm.miniSwipeRightPct,
                    heightScale = vm.miniHeightScale / 100f,
                    coverScale = vm.miniCoverScale / 100f,
                    bottomDp = vm.miniFloatBottomDp,
                    cornerDp = vm.miniFloatCornerDp,
                    topCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatTopCornerDp else vm.miniFloatCornerDp,
                    bottomCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatBottomCornerDp else vm.miniFloatCornerDp,
                    coverCornerDp = vm.miniCoverCornerDp,
                    sideMarginDp = vm.miniFloatSideMarginDp,
                    positionMsProvider = positionMsProvider,
                    swipeUpToOpen = vm.miniSwipeUpToOpen,
                    onExpandDragStart = onExpandDragStart,
                    onExpandDragDelta = onExpandDragDelta,
                    onExpandDragEnd = onExpandDragEnd
                )
            }
        }
    }
}

/* ============================================================
 * 宽屏（平板横屏 / 桌面）：侧栏 + 内容 + 正在播放面板 + 底部播放条
 * ============================================================ */

@Composable
private fun ExpandedLayout(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    positionMsProvider: () -> Long,
    detail: Detail?,
    onOpenDetail: (Detail) -> Unit,
    onCloseDetail: () -> Unit,
    onOpenFullPlayer: () -> Unit,
    onExpandDragStart: () -> Unit,
    onExpandDragDelta: (Float) -> Unit,
    onExpandDragEnd: (Float) -> Unit,
    onOpenQueue: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenUsbExclusive: () -> Unit = {},
    onOpenCoverWall: () -> Unit
) {
    val skin = LocalSkin.current
    val configuration = LocalConfiguration.current
    val wide = configuration.screenWidthDp >= 1200

    // 双击左上角品牌块 = 手机「双击顶栏标题」的等价入口（改应用名 / 换顶栏图标）
    var showBrandEditor by remember { mutableStateOf(false) }
    // 悬浮迷你播放卡：设置里选「悬浮」档时，平板也用它，而不是底部通栏
    val floating = vm.miniPlayerStyle == MiniPlayerStyle.FLOAT
    var miniBarHeightPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val miniBarHeight = with(density) { miniBarHeightPx.toDp() }
    // 还没量到高度前先用老值垫着，避免第一帧列表跳动
    val miniReserve = if (miniBarHeightPx > 0) miniBarHeight + 8.dp else MINI_FLOAT_RESERVE

    Row(Modifier.fillMaxSize()) {
        SideNavigation(
            selected = vm.tab,
            onSelect = {
                vm.selectTab(it)
                onCloseDetail()
            },
            expanded = wide,
            songCount = vm.songs.size,
            favoriteCount = vm.favorites.size,
            storageText = "${formatSize(vm.totalSizeBytes)} · ${vm.songs.size} 首",
            storageFraction = runCatching {
                vm.totalSizeBytes.toFloat() / (24f * 1024f * 1024f * 1024f)
            }.getOrDefault(0f),
            // 平板布局专有入口：读 B 站离线缓存（需要 Shizuku）
            biliVisible = true,
            biliSelected = detail is Detail.BiliCache,
            onOpenBili = { onOpenDetail(Detail.BiliCache) },
            dlnaVisible = true,
            dlnaSelected = detail is Detail.Dlna,
            onOpenDlna = { onOpenDetail(Detail.Dlna) },
            webDavVisible = true,
            webDavSelected = detail is Detail.WebDav,
            onOpenWebDav = { onOpenDetail(Detail.WebDav) },
            appName = vm.appDisplayName,
            logoId = vm.topBarLogoId,
            customLogoRev = vm.customTopBarLogoRev,
            onBrandDoubleTap = { showBrandEditor = true },
            // 沉浸皮肤下侧栏也半透明，与右侧面板同一层背景；系统栏内边距由侧栏内部处理
            translucent = skin.immersive,
            modifier = Modifier.focusGroup()
        )
        Row(Modifier.width(1.dp).fillMaxHeight().background(skin.border)) {}

        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Column(Modifier.weight(1f).fillMaxHeight().focusGroup()) {
                    AppTopBar(
                        title = detail?.let { detailTitle(vm, it) } ?: vm.tab.label,
                        subtitle = detail?.let { detailSubtitle(vm, it) } ?: tabSubtitle(vm),
                        // 列表页把统计并进标题行（省一整行）；详情页标题可能是长专辑名，
                        // 挤一行会把标题截没，所以保持两行
                        subtitleInline = detail == null,
                        onBack = detail?.let { { onCloseDetail() } },
                        // 和手机同一条规则：双击标题 = 改应用名 / 换顶栏图标
                        logoId = vm.topBarLogoId,
                customLogoRev = vm.customTopBarLogoRev,
                        onTitleDoubleTap = if (detail == null) {
                            { showBrandEditor = true }
                        } else null,
                        onLogoClick = {
                            vm.selectTab(LibraryTab.SETTINGS)
                            onCloseDetail()
                        },
                        // 刷新图标去掉了：列表页有下拉刷新，其它页面走「设置 → 重新扫描」。
                        // 顶栏只留真正一步到不了的入口，图标多了反而每个都不像入口。
                        actions = {
                            if (detail == null && vm.tab != LibraryTab.SETTINGS &&
                                vm.tab != LibraryTab.ONLINE
                            ) {
                                IconAction(
                                    icon = SonanceIcons.CoverWall,
                                    contentDescription = "封面墙",
                                    onClick = onOpenCoverWall,
                                    iconSize = vm.topBarIconSize.actionIconDp.dp,
                                    tint = skin.textDim
                                )
                            }
                        }
                    )
                    val expandedLiveGlass = floating && playerState.hasItem && vm.miniBackdropMaterial.isLiveBackdrop && !skin.inkTheme
                    val expandedBackdropCapture = com.sonance.player.ui.components.rememberBackdropCaptureState()
                    val expandedShellBg = com.sonance.player.ui.components.LocalShellBgCapture.current
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                        CompositionLocalProvider(
                            com.sonance.player.ui.components.LocalBottomOverlayReserve provides
                                if (floating && playerState.hasItem) miniReserve else 0.dp
                        ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .captureBackdropForGlass(
                                    state = expandedBackdropCapture,
                                    enabled = expandedLiveGlass,
                                    underlayer = expandedShellBg,
                                    fallbackBg = skin.bg
                                )
                        ) {
                            com.sonance.player.ui.components.SongSwitchRippleSurface(
                                modifier = Modifier.fillMaxSize()
                            ) {
                            val expandedRouteKey = ContentStageKey(detail = detail, nonPagerTab = vm.tab)
                            AnimatedContent(
                                targetState = expandedRouteKey,
                                transitionSpec = {
                                    val forward = targetState.detail != null && initialState.detail == null
                                    pageTransitionSpec(vm.pageTransitionStyle, vm.motionFeel, forward = forward)
                                },
                                label = "expandedContentRoute",
                                modifier = Modifier.fillMaxSize()
                            ) { key ->
                                ScreenBody(
                                    vm = vm,
                                    playerState = playerState,
                                    detail = key.detail,
                                    onOpenDetail = onOpenDetail,
                                    onOpenEqualizer = onOpenEqualizer,
                                    reportCurrentVisibility = key.detail == null,
                                    tabOverride = key.nonPagerTab ?: vm.tab
                                )
                            }
                            }
                        }
                        }

                        // 「定位到正在播放」：与手机布局同一个按钮、同一套滚动逻辑。
                        // 只在歌曲列表页（全部 / 最近 / 收藏）出现，浏览类网格没有歌曲定位。
                        if (detail == null && vm.tab.isSongListTab &&
                        playerState.hasItem && !vm.currentSongVisible
                    ) {
                            LocateCurrentSongButton(
                                onClick = { vm.requestScrollToCurrent() },
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(
                                        end = 19.dp,
                                        // 悬浮卡是整宽贴底的，按钮要抬到卡片上方才不被压住
                                        bottom = if (floating) miniReserve + 11.dp else 13.dp
                                    )
                            )
                        }

                        // 悬浮播放卡：设置里选了「悬浮」才出现（经典档仍是底部通栏）
                        if (floating && playerState.hasItem) {
                            CompositionLocalProvider(
                                com.sonance.player.ui.components.LocalBackdropCapture provides expandedBackdropCapture
                            ) {
                            MiniPlayer(
                                state = playerState,
                                song = null,
                                onOpen = onOpenFullPlayer,
                                onPlayPause = { vm.dispatchPlayPause() },
                                onNext = { vm.dispatchNext() },
                                onPrev = { vm.dispatchPrevious() },
                                style = vm.miniPlayerStyle,
                                glass = vm.miniGlassStyle,
                                glassBlur = vm.miniGlassBlur,
                                glassVisibility = vm.miniGlassVisibility,
                                cardOpacity = vm.miniCardOpacity,
                                progressStyle = vm.miniProgressStyle,
                                showTime = vm.miniShowTime,
                                swipeStyle = vm.miniSwipeStyle,
                                swipeLeftPct = vm.miniSwipeLeftPct,
                                swipeRightPct = vm.miniSwipeRightPct,
                                heightScale = vm.miniHeightScale / 100f,
                                coverScale = vm.miniCoverScale / 100f,
                                bottomDp = vm.miniFloatBottomDp,
                                cornerDp = vm.miniFloatCornerDp,
                                topCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatTopCornerDp else vm.miniFloatCornerDp,
                                bottomCornerDp = if (vm.miniFloatCornerIndependent) vm.miniFloatBottomCornerDp else vm.miniFloatCornerDp,
                                coverCornerDp = vm.miniCoverCornerDp,
                                sideMarginDp = vm.miniFloatSideMarginDp,
                                positionMsProvider = positionMsProvider,
                                onSeek = { vm.dispatchSeekTo(it) },
                                backdropMaterial = vm.miniBackdropMaterial,
                                visualizerEnabled = vm.miniVisualizerEnabled,
                                horizontalGesture = vm.miniHorizontalGesture,
                                swipeUpToOpen = vm.miniSwipeUpToOpen,
                                onExpandDragStart = onExpandDragStart,
                                onExpandDragDelta = onExpandDragDelta,
                                onExpandDragEnd = onExpandDragEnd,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    // 量出真实高度：内容让位靠它（设置里能把卡片调到 2 倍高）
                                    .onSizeChanged { miniBarHeightPx = it.height }
                            )
                            }
                        }
                    }
                }

                Row(Modifier.width(1.dp).fillMaxHeight().background(skin.border)) {}

                NowPlayingPanel(
                    state = playerState,
                    // 右侧面板的歌词/律动柱层需要完整 Song（uri、album、时长等），
                    // 原来这里传 null，导致只能展示封面
                    song = vm.songById(playerState.mediaId),
                    onCyclePlayMode = { vm.cyclePlayMode() },
                    onPrev = { vm.dispatchPrevious(allowRandomFallback = true) },
                    onPlayPause = { vm.dispatchPlayPause() },
                    onNext = { vm.dispatchNext(allowRandomFallback = true) },
                    onVolume = { vm.player.setVolume(it) },
                    onSeek = { vm.dispatchSeekTo(it) },
                    onOpenQueue = onOpenQueue,
                    onFavorite = {
                        vm.songById(playerState.mediaId)?.let { vm.toggleFavorite(it.id) }
                    },
                    isFavorite = vm.isSongFavoriteId(playerState.mediaId),
                    // 沉浸皮肤：右侧面板也半透明，让整页封面玻璃透上来，
                    // 与左侧列表是同一层背景（不再是一块实心色）
                    translucent = skin.immersive,
                    // 面板内上下滑切歌，方向和手机播放页一致：上滑下一首、下滑上一首
                    onSwipeUp = { vm.nextOrRandom() },
                    onSwipeDown = { vm.previousOrRandom() },
                    positionMsProvider = positionMsProvider,
                    modifier = Modifier
                        .width(if (wide) 344.dp else 312.dp)
                        .fillMaxHeight()
                        .focusGroup()
                )
            }

            // 悬浮档不画底部通栏（卡片会叠在列表上）；经典档保持原样
            if (playerState.hasItem && !floating) {
                PlayerBar(
                    state = playerState,
                    song = null,
                    onOpen = onOpenFullPlayer,
                    onCyclePlayMode = { vm.cyclePlayMode() },
                    onPrev = { vm.dispatchPrevious() },
                    onPlayPause = { vm.dispatchPlayPause() },
                    onNext = { vm.dispatchNext() },
                    onVolume = { vm.player.setVolume(it) },
                    onSeek = { vm.dispatchSeekTo(it) },
                    onOpenQueue = onOpenQueue,
                    positionMsProvider = positionMsProvider
                )
            } else {
                // 没有通栏时也要给系统手势条留高度
                Box(Modifier.navigationBarsPadding())
            }
        }
    }

    if (showBrandEditor) {
        BrandEditorDialog(vm = vm, onDismiss = { showBrandEditor = false })
    }
}

/* ============================================================
 * 内容路由
 * ============================================================ */

@Composable
private fun ScreenBody(
    vm: SonanceViewModel,
    playerState: PlayerUiState,
    detail: Detail?,
    onOpenDetail: (Detail) -> Unit,
    /** 设置页里的"调节均衡器"要打开的是 Shell 层的面板，所以把回调透传下去 */
    onOpenEqualizer: () -> Unit,
    onOpenUsbExclusive: () -> Unit = {},
    /**
     * 是否上报「当前播放歌曲是否在列表可见区内」。只有宽屏（无 Pager）
     * 的歌曲/最近/收藏列表传 true；手机 Pager 由 LibraryPagerScreen 自己处理。
     */
    reportCurrentVisibility: Boolean = false,
    tabOverride: LibraryTab = vm.tab
) {
    val skin = LocalSkin.current

    if (detail != null) {
        when (detail) {
            is Detail.AlbumDetail -> {
                val album = vm.albumById(detail.albumId)
                if (album == null) {
                    EmptyState(SonanceIcons.Album, "专辑不存在", "可能已被移除或重新扫描")
                } else {
                    SongCollectionScreen(
                        title = album.name,
                        subtitle = "${album.artist} · ${album.songs.size} 首 · ${formatDuration(album.durationMs)}",
                        songs = album.songs,
                        vm = vm,
                        playerState = playerState,
                        coverAlbumId = album.albumId
                    )
                }
            }

            is Detail.ArtistDetail -> {
                val artist = vm.artistByName(detail.name)
                if (artist == null) {
                    EmptyState(SonanceIcons.Users, "艺术家不存在", "可能已被移除或重新扫描")
                } else {
                    SongCollectionScreen(
                        title = artist.name,
                        subtitle = "${artist.songs.size} 首 · ${artist.albumCount} 张专辑 · ${
                            formatDuration(artist.songs.sumOf { it.durationMs })
                        }",
                        songs = artist.songs,
                        vm = vm,
                        playerState = playerState,
                        coverAlbumId = artist.songs.firstOrNull()?.albumId ?: -1L
                    )
                }
            }

            is Detail.FolderDetail -> {
                val folder = vm.folderByPath(detail.path)
                if (folder == null) {
                    EmptyState(SonanceIcons.Folder, "文件夹不存在", "可能已被移除或重新扫描")
                } else {
                    SongCollectionScreen(
                        title = folder.name,
                        subtitle = "${folder.songs.size} 首 · ${folder.path}",
                        songs = folder.songs,
                        vm = vm,
                        playerState = playerState,
                        showCover = false,
                        onPlayAll = { vm.playAll(folder.songs) },
                        onLocate = {
                            val currentId = playerState.mediaId
                            when {
                                currentId <= 0L -> vm.showToast("当前没有正在播放的歌曲")
                                folder.songs.any { it.id == currentId } ->
                                    vm.requestScrollToCurrent()
                                else -> {
                                    // 当前歌不在本文件夹：找到它所在的文件夹，切过去再定位。
                                    val target = vm.folders.firstOrNull { f ->
                                        f.songs.any { it.id == currentId }
                                    }
                                    if (target == null) {
                                        vm.showToast("当前歌曲不在任何文件夹中")
                                    } else {
                                        onOpenDetail(Detail.FolderDetail(target.path))
                                        vm.requestScrollToCurrent()
                                    }
                                }
                            }
                        }
                    )
                }
            }

            is Detail.PlaylistDetail -> OnlinePlaylistScreen(
                playlist = detail.playlist,
                vm = vm,
                currentMediaId = playerState.mediaId,
                isPlaying = playerState.isPlaying
            )

            is Detail.LxSheetDetail -> LxSheetDetailScreen(
                target = detail.target,
                vm = vm,
                playerState = playerState
            )

            Detail.BiliCache -> BiliCacheScreen()
            Detail.Dlna -> DlnaHubScreen(vm = vm)
            Detail.WebDav -> com.sonance.player.ui.screens.WebDavHubScreen(vm = vm)
        }
        return
    }

    when (tabOverride) {
        LibraryTab.SONGS -> SongsScreen(
            vm = vm,
            playerState = playerState,
            onOpenFolder = { onOpenDetail(Detail.FolderDetail(it)) },
            onOpenAlbum = { onOpenDetail(Detail.AlbumDetail(it.albumId)) },
            reportCurrentVisibility = reportCurrentVisibility
        )

        LibraryTab.ALBUMS -> AlbumsScreen(
            vm = vm,
            playerState = playerState,
            onOpenAlbum = { onOpenDetail(Detail.AlbumDetail(it.albumId)) }
        )

        LibraryTab.ARTISTS -> ArtistsScreen(
            vm = vm,
            onOpenArtist = { onOpenDetail(Detail.ArtistDetail(it)) }
        )

        LibraryTab.FOLDERS -> FoldersScreen(
            vm = vm,
            onOpenFolder = { onOpenDetail(Detail.FolderDetail(it)) }
        )

        LibraryTab.RECENT -> RecentScreen(
            vm = vm,
            playerState = playerState,
            reportCurrentVisibility = reportCurrentVisibility
        )

        LibraryTab.ONLINE -> {
            val hasScript = vm.scriptSourceEnabled && vm.scriptRecord != null
            val scriptStandalonePage = vm.onlineMode != OnlineMode.LX &&
                vm.scriptOnlineActive && hasScript
            if (scriptStandalonePage) {
                ScriptOnlineScreen(
                    vm = vm,
                    playerState = playerState
                )
            } else if (vm.onlineMode == OnlineMode.LX) {
                LxOnlineScreen(
                    vm = vm,
                    playerState = playerState,
                    onOpenSheet = { onOpenDetail(Detail.LxSheetDetail(it)) },
                    showScriptEntry = hasScript,
                    onOpenScriptLibrary = { vm.enterScriptOnline() }
                )
            } else {
                OnlineScreen(
                    vm = vm,
                    currentMediaId = playerState.mediaId,
                    isPlaying = playerState.isPlaying,
                    onOpenPlaylist = { onOpenDetail(Detail.PlaylistDetail(it)) }
                )
            }
        }

        LibraryTab.FAVORITES -> FavoritesScreen(
            vm = vm,
            playerState = playerState,
            reportCurrentVisibility = reportCurrentVisibility
        )

        LibraryTab.PLAYLISTS -> UserPlaylistsScreen(
            vm = vm,
            playerState = playerState
        )

        LibraryTab.STATS -> ListenStatsScreen(vm = vm)

        LibraryTab.SETTINGS -> if (vm.settingsListPreviewActive) {
            Box(Modifier.fillMaxSize()) {
                SongsScreen(
                    vm = vm,
                    playerState = playerState,
                    onOpenFolder = {},
                    onOpenAlbum = {},
                    reportCurrentVisibility = false
                )
                SettingsScreen(
                    vm = vm,
                    onOpenEqualizer = onOpenEqualizer,
                    onOpenUsbExclusive = onOpenUsbExclusive,
                    onOpenDlna = { onOpenDetail(Detail.Dlna) }
                )
            }
        } else {
            SettingsScreen(
                vm = vm,
                onOpenEqualizer = onOpenEqualizer,
                onOpenUsbExclusive = onOpenUsbExclusive,
                onOpenDlna = { onOpenDetail(Detail.Dlna) }
            )
        }
    }
}

/* ============================================================
 * 文案
 * ============================================================ */

private fun tabSubtitle(vm: SonanceViewModel): String {
    // 扫描刚完成：先用副标题位顶几秒结果，再自动退回常规文案
    vm.scanHint?.let { return it }
    return when (vm.tab) {
    // 时间汇总去掉了：找歌的人不关心曲库总共多少小时，
    // 而且它跟着扫描结果变，挂在那里只是噪音
    LibraryTab.SONGS -> "共 ${vm.songs.size} 首"
    // 曲目数原来挂在 ListHeader 的统计行上，那行删掉之后并进这里，信息不丢
    LibraryTab.ALBUMS -> "共 ${vm.albums.size} 张专辑 · ${vm.songs.size} 首"
    LibraryTab.ARTISTS -> "共 ${vm.artists.size} 位艺术家"
    LibraryTab.FOLDERS -> "共 ${vm.folders.size} 个文件夹"
    // 用 recentEntries 而不是 recentIds —— 在线歌不在 recentIds 里，
    // 用它会让"最近听过 N 首"比列表里实际少几首
    LibraryTab.RECENT -> "最近听过 ${vm.recentEntries.size} 首"
    LibraryTab.ONLINE -> when {
        vm.onlineMode == OnlineMode.LX && !vm.onlineMusicEnabled -> "在线乐库 · 未开启"
        vm.onlineMode == OnlineMode.LX -> "在线乐库"
        vm.onlineMusicEnabled -> "在线乐库"
        else -> "未开启 · 点击开启"
    }
    LibraryTab.FAVORITES -> "已收藏 ${vm.favorites.size} 首"
    LibraryTab.PLAYLISTS -> if (vm.activeUserPlaylistId != null) {
        vm.userPlaylistById(vm.activeUserPlaylistId!!)?.let { "${vm.userPlaylistSongs(it).size} 首" } ?: "我的歌单"
    } else {
        "共 ${vm.userPlaylists.size} 个歌单"
    }
    LibraryTab.STATS -> "收听时长与偏好"
    LibraryTab.SETTINGS -> vm.skin.name
    }
}

private fun detailTitle(vm: SonanceViewModel, detail: Detail): String = when (detail) {
    is Detail.AlbumDetail -> vm.albumById(detail.albumId)?.name ?: "专辑"
    is Detail.ArtistDetail -> detail.name
    is Detail.FolderDetail -> vm.folderByPath(detail.path)?.name ?: "文件夹"
    is Detail.PlaylistDetail -> detail.playlist.name
    is Detail.LxSheetDetail -> detail.target.title
    Detail.BiliCache -> "B站缓存"
    Detail.Dlna -> "D-LAN 共享与投屏"
    Detail.WebDav -> "WebDAV 云盘音乐"
}

private fun detailSubtitle(vm: SonanceViewModel, detail: Detail): String = when (detail) {
    is Detail.AlbumDetail -> vm.albumById(detail.albumId)?.let { "${it.artist} · ${it.songs.size} 首" }
        ?: ""

    is Detail.ArtistDetail -> vm.artistByName(detail.name)?.let { "${it.songs.size} 首" } ?: ""
    is Detail.FolderDetail -> vm.folderByPath(detail.path)?.path ?: ""

    is Detail.PlaylistDetail -> buildString {
        if (detail.playlist.creatorName.isNotBlank()) append("${detail.playlist.creatorName} · ")
        append("${detail.playlist.trackCount} 首")
    }

    is Detail.LxSheetDetail -> buildString {
        LxPlatform.byId(detail.target.platform)?.shortLabel?.let { append(it) }
        val extra = detail.target.subtitle.ifBlank { detail.target.boardPeriod }
        if (extra.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(extra)
        }
    }

    Detail.BiliCache -> "本机离线缓存"
    Detail.Dlna -> vm.dlnaActiveRenderer?.let { "当前投屏：${it.friendlyName}" } ?: "局域网 DLNA / UPnP 媒体库与音箱投屏"
    Detail.WebDav -> vm.webDavSelectedServer?.let { "${it.name} · ${if (it.isHttps) "HTTPS" else "HTTP"}" } ?: "私有 NAS / Alist / 坚果云加密挂载"
}

/**
 * 列表右下角「定位到正在播放」悬浮按钮：
 * 外层 42dp 保留充足点击热区，内层圆形背景收至 34dp 配合 18dp 准星图标。
 */
@Composable
private fun LocateCurrentSongButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(skin.text.copy(alpha = 0.06f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                imageVector = SonanceIcons.Locate,
                contentDescription = "定位到正在播放的歌曲",
                tint = skin.text.copy(alpha = 0.86f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

/**
 * 列表右下角「搜索」悬浮按钮，位于定位按钮正上方：
 * 点击让顶部搜索框获取焦点并弹出键盘。外观与定位按钮同一套（42dp 热区 / 34dp 圆底 / 18dp 图标）。
 */
@Composable
private fun SearchCurrentButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(skin.text.copy(alpha = 0.06f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.Icon(
                imageVector = SonanceIcons.Search,
                contentDescription = "搜索",
                tint = skin.text.copy(alpha = 0.86f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
