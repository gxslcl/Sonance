package com.sonance.player.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.InkLyricVariant
import com.sonance.player.data.InkPaperTheme
import com.sonance.player.data.LyricLine
import com.sonance.player.data.LyricAdaptMode
import com.sonance.player.data.LyricStyle
import com.sonance.player.data.LyricPlaybarStyle
import com.sonance.player.data.Lyrics
import com.sonance.player.data.LyricsRepository
import com.sonance.player.data.LyricsResult
import com.sonance.player.data.LyricsSource
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Prefs
import com.sonance.player.data.Song
import com.sonance.player.data.formatDuration
import com.sonance.player.data.indexAt
import com.sonance.player.playback.PlayerUiState
import com.sonance.player.ui.icon.SonanceIcons
import com.sonance.player.ui.theme.GlassStyle
import com.sonance.player.ui.theme.LocalSkin
import com.sonance.player.ui.theme.MiniPlayerStyle
import com.sonance.player.ui.theme.MiniProgressStyle
import com.sonance.player.ui.theme.Skin
import com.sonance.player.ui.theme.solidSurface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 全屏歌词页。
 *
 * 布局是「顶栏 / 内容 / 底部歌名」三段式，**顶栏不再和内容叠在一起** ——
 * 之前的写法把关闭按钮和内容区同时塞进一个 Box，内容区的 LazyColumn 是可滚动的，
 * 会盖住按钮下半部分并吞掉点击，表现就是"叉号点了没反应"。
 *
 * 数据来自 [LyricsRepository]：内嵌歌词 → 本地缓存 → 在线（需用户开启）。
 */
@Composable
fun LyricsOverlay(
    song: Song,
    state: PlayerUiState,
    prefs: Prefs,
    /** 点歌词某一行时把播放进度跳到那一句 */
    onSeek: (Long) -> Unit,
    /** 底部播放控制（设置里开）用的三个控制回调 */
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    /** 与列表页点击卡片打开播放器一致：从歌词层返回播放主界面。 */
    onOpenPlayer: () -> Unit,
    /** 是否隐藏系统状态栏（**只作用于歌词页**；状态由 SonanceRoot 统一落地） */
    hideStatusBar: Boolean = false,
    /** 改「隐藏状态栏」开关 */
    onHideStatusBarChange: (Boolean) -> Unit = {},
    positionMsProvider: () -> Long = { state.positionMs },
    /** 与播放页第一页共用根背景：左右切页时背景静止不动，只切换前景控件 */
    sharedBackdrop: Boolean = false,
    /** 横向切页偏移读取器：驱动歌词页顶栏 / 歌词主体 / 底控逐层错峰甩入甩出 */
    layerOffsetProvider: () -> Float = { 0f },
    /** 由设置页「实时精调」触发时自动展开歌词设置弹层的递增序号 */
    externalSettingsOpenSeq: Long = 0L,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val isPlaying = state.isPlaying
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val onlineEnabled = prefs.onlineLyricsEnabled
    val apiBase = prefs.lyricsApiBase
    val neteaseFill = prefs.neteaseFillEnabled
    var fontSize by remember(song.id) { mutableIntStateOf(prefs.lyricsFontSizeSp) }
    var convertT2S by remember(song.id) { mutableStateOf(prefs.lyricsConvertToSimplified) }
    val initialLyrics = remember(song.id, song.title, song.artist, apiBase, convertT2S, song.source) {
        LyricsRepository.peek(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            remoteSource = song.source
        )
    }
    var result by remember(song.id) { mutableStateOf<LyricsResult?>(initialLyrics) }
    var loading by remember(song.id) { mutableStateOf(initialLyrics == null) }
    var showSearch by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    // 导入 / 删除等成功提示 1 秒后自动收起，错误提示稍多停留方便看清原因
    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        delay(if (current.startsWith("已")) 1_000L else 2_800L)
        if (notice == current) notice = null
    }

    /**
     * 「外观」面板是否展开。
     *
     * 原来背景玻璃和字号是两个按钮 + 两个面板（Layers / Sort），
     * 用户要求合成一个：这两件事都是"把这一页调成我看着舒服的样子"，
     * 分开放只是让顶栏多一个认不出来的图标。
     */
    var showAppearance by remember { mutableStateOf(false) }

    // 打开「隐藏状态栏」后，顶栏图标 5 秒后淡到几乎不可见（alpha 0.15），但仍可点击；
    // 打开外观或搜索面板期间保持高亮可见，方便点击右上角叉号收起。
    var chromeDimmed by remember { mutableStateOf(false) }
    LaunchedEffect(hideStatusBar, showAppearance, showSearch) {
        if (hideStatusBar && !showAppearance && !showSearch) {
            delay(5000)
            chromeDimmed = true
        } else {
            chromeDimmed = false
        }
    }

    // 背景玻璃：本地状态，改了立刻写回 prefs
    var glassStyle by remember(song.id) { mutableStateOf(GlassStyle.of(prefs.glassStyle)) }
    var glassBlur by remember(song.id) { mutableIntStateOf(prefs.glassBlurDp) }
    var glassVisibility by remember(song.id) { mutableIntStateOf(prefs.glassVisibility) }

    fun applyStyle(s: GlassStyle) {
        glassStyle = s
        glassBlur = s.defaultBlurDp
        glassVisibility = s.defaultVisibility
        prefs.glassStyle = s.ordinal
        prefs.glassBlurDp = s.defaultBlurDp
        prefs.glassVisibility = s.defaultVisibility
    }

    // 歌词加载配置已在顶部读取，这里保留注释锚点

    // ===== 手动搜索 / 导入 / 保存本地歌词回调 =====
    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { pickedUri ->
        if (pickedUri == null) return@rememberLauncherForActivityResult
        showSearch = false
        searching = true
        notice = null
        scope.launch {
            val rawText = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(pickedUri)?.use { stream ->
                        val bytes = stream.readBytes()
                        if (bytes.size > 2 * 1024 * 1024) return@use ""
                        LyricsRepository.decodeLyricsBytes(bytes)
                    }
                }.getOrNull()
            }
            if (rawText.isNullOrBlank()) {
                searching = false
                notice = "导入失败：文件为空或无法读取"
                return@launch
            }
            val imported = LyricsRepository.importManual(
                context = context,
                songId = song.id,
                title = song.title,
                artist = song.artist,
                apiBase = apiBase,
                rawText = rawText,
                convertToSimplified = convertT2S
            )
            searching = false
            if (imported.lyrics == null) {
                notice = "导入失败：未解析到有效歌词内容"
            } else {
                result = imported
                notice = "已导入本地歌词"
            }
        }
    }

    fun saveManualLyrics(rawText: String, successNotice: String) {
        showSearch = false
        searching = true
        notice = null
        scope.launch {
            val imported = LyricsRepository.importManual(
                context = context,
                songId = song.id,
                title = song.title,
                artist = song.artist,
                apiBase = apiBase,
                rawText = rawText,
                convertToSimplified = convertT2S
            )
            searching = false
            if (imported.lyrics == null) {
                notice = "保存失败：内容为空或无法解析歌词"
            } else {
                result = imported
                notice = successNotice
            }
        }
    }

    // 自动适配档位。和字号不一样，它是**全局设置**、和当前这首歌无关，
    // 所以不用 song.id 当 key（换歌时不该重新读一遍、也不该丢掉页面里的改动）。
    var adaptMode by rememberLyricsAdaptMode(prefs)
    // 全屏歌词手动颜色（0 = 自动，默认跟随皮肤与背景自适应；非 0 为用户手动指定色）
    var manualColorArgb by rememberLyricsTextColorArgb(prefs)

    // 全屏展现模式：全局设置，页内切换即时生效
    var style by remember { mutableStateOf(prefs.lyricsStyle) }
    var inkVariant by remember { mutableStateOf(prefs.lyricsInkVariant) }
    var inkPaper by remember { mutableStateOf(prefs.lyricsInkPaper) }
    var inkParallaxNudge by remember { mutableFloatStateOf(0f) }
    val clipboard = LocalClipboardManager.current

    // 页面常亮：只在本页组合期间生效（切走歌词层本组件离开组合，onDispose 复位）
    var keepScreenOn by remember { mutableStateOf(prefs.lyricsKeepScreenOn) }
    val rootView = LocalView.current
    DisposableEffect(keepScreenOn) {
        rootView.keepScreenOn = keepScreenOn
        onDispose { rootView.keepScreenOn = false }
    }
    // 手动滑动歌词跨行轻震：全局设置，与封面内嵌歌词共享，实时监听变更
    var scrollHaptic by rememberLyricsScrollHaptic(prefs)
    // 黑胶/彩胶/镜湖模式左上角歌曲信息胶囊显隐
    var showTopCapsule by remember { mutableStateOf(prefs.lyricsShowTopCapsule) }
    var showBottomInfo by remember { mutableStateOf(prefs.lyricsShowBottomInfo) }

    // 歌词进度偏移：**按歌记忆**。页内 ± 调整即时生效并写回 prefs，
    // 换歌时回到这首歌自己的偏移值
    var offsetMs by remember(song.id) {
        mutableLongStateOf(prefs.lyricsOffsetMs(song.title, song.artist))
    }
    fun stepOffset(dir: Int) {
        offsetMs = (offsetMs + dir * Prefs.LYRICS_OFFSET_STEP_MS)
            .coerceIn(-Prefs.MAX_LYRICS_OFFSET_MS, Prefs.MAX_LYRICS_OFFSET_MS)
        prefs.setLyricsOffsetMs(song.title, song.artist, offsetMs)
    }

    /**
     * 点击某句歌词：跳到那一句；如果当前没有播放意图（暂停 / 播完 / 出错），顺手开始播放。
     *
     * 只给「点歌词」用。拖动进度条仍然只 seek —— 否则拖一下就会开始播放。
     * `isPlaybackActive` 把缓冲也算作"在播"，所以切歌缓冲期间点歌词不会反而暂停。
     */
    val seekFromLyric: (Long) -> Unit = { lineMs ->
        onSeek((lineMs + offsetMs).coerceAtLeast(0L))
        if (!state.isPlaybackActive) onPlayPause()
    }

    val lyricsRev by LyricsRepository.revision.collectAsState()

    // 开关或导入/删除版本进 key：任何改动回到歌词页都会即时同步
    LaunchedEffect(song.id, song.uri, onlineEnabled, apiBase, convertT2S, neteaseFill, lyricsRev) {
        val peeked = LyricsRepository.peek(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            remoteSource = song.source
        )
        if (peeked != null) {
            result = peeked
            loading = false
        } else {
            loading = true
        }
        val loaded = peeked ?: LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = onlineEnabled,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            // 匹配网易云要靠时长排除同名翻唱 / Live 版
            durationMs = song.durationMs,
            neteaseEnabled = neteaseFill,
            remoteSource = song.source,
            remoteId = song.remoteId
        )
        result = loaded
        loading = false
        com.sonance.player.playback.PlaybackService.syncLiveLyrics(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            lines = (loaded.lyrics as? Lyrics.Synced)?.lines.orEmpty()
        )
    }

    val lyrics = result?.lyrics

    // 封面：先同步命中内存缓存（0ms），杜绝滑入歌词页中途才异步出图触发二次重组
    val lyricCoverKey = remember(song.title, song.artist) { OnlineCover.keyOf(song.title, song.artist) }
    var art by remember(song.id) {
        mutableStateOf<ImageBitmap?>(
            ArtworkLoader.peekSelected(song.albumId, 512, song.uri, song.id)
                ?: ArtworkLoader.peekSelected(song.albumId, 900, song.uri, song.id)
                ?: ArtworkLoader.online(song.id)
                ?: ArtworkLoader.peekAny(song.albumId, 320, song.uri, lyricCoverKey)
                ?: ArtworkLoader.peekAny(song.albumId, 512, song.uri, lyricCoverKey)
        )
    }
    LaunchedEffect(song.albumId, song.id, song.title, song.artist) {
        val loaded = ArtworkLoader.load(
            context = context,
            albumId = song.albumId,
            sizePx = 320,
            sourceUri = song.uri,
            coverKey = lyricCoverKey
        ) ?: ArtworkLoader.online(song.id)
        if (loaded != null) art = loaded
    }

    // 封面的分段平均色。像素读取放在后台线程、只在换图时算一次 ——
    // 下面的色带要跟着「透出」滑杆实时重算，那一步必须是纯数值运算，不能再读像素。
    var artBands by remember(song.id) { mutableStateOf<List<Color>?>(null) }
    LaunchedEffect(art) {
        val bmp = art
        artBands = if (bmp == null) null else withContext(Dispatchers.Default) {
            artBandColors(bmp)
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .then(if (sharedBackdrop) Modifier else Modifier.background(skin.bg))
    ) {

        // ===== 歌词自动适配背景 =====
        // 把「封面 + 遮罩」折算成一条自上而下的等效背景色带；取不到（没有封面，
        // 或者背景玻璃关着 —— 那时背景就是纯皮肤底色，皮肤自己的配色本来就是照它配的）
        // 就整条置空，歌词退回原本的颜色。
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        val bands = artBands
        val artW = art?.width ?: 0
        val artH = art?.height ?: 0
        val canBlur = supportsHardwareRenderBlur()
        // 色带只在"真的会用到"时才算：关掉自适应、或背景玻璃关着（那时背景就是纯皮肤底色，
        // 皮肤自己的配色本来就是照它配的）都直接置空。
        // 「只调当前句」档色带照算，只是非当前句不走它（见 shouldAdapt）。
        val bgProfile = remember(bands, artW, artH, boxW, boxH, skin, glassStyle, glassVisibility, canBlur, adaptMode) {
            if (bands == null || glassStyle == GlassStyle.OFF || adaptMode == LyricAdaptMode.OFF) {
                null
            } else {
                // liquid 要传下去：液态玻璃多叠了一道顶部镜面高光，色带得跟着算，
                // 否则顶部那几行的背景会被低估、歌词颜色浅一档。
                buildBgProfile(
                    bands, artW, artH, boxW, boxH, skin, glassVisibility, canBlur,
                    liquid = glassStyle.liquid
                )
            }
        }

        val inkPalette = remember(style, inkPaper, skin, artBands, inkVariant) {
            if (style == LyricStyle.INK_SCROLL) {
                resolveInkPoemPalette(inkPaper, skin, artBands, inkVariant)
            } else {
                null
            }
        }
        val effectiveBgProfile = if (manualColorArgb != 0) null else bgProfile
        val effectiveLyricSkin = remember(skin, manualColorArgb) {
            applyManualLyricColor(skin, manualColorArgb)
        }
        val effectiveInkPalette = remember(inkPalette, manualColorArgb) {
            if (inkPalette == null || manualColorArgb == 0) {
                inkPalette
            } else {
                val c = Color(manualColorArgb)
                inkPalette.copy(
                    inkCurrent = c,
                    inkUnsung = c.copy(alpha = 0.50f),
                    inkPast = c.copy(alpha = 0.34f),
                    inkSub = c.copy(alpha = 0.68f),
                    inkSubDim = c.copy(alpha = 0.40f),
                    accentLine = c
                )
            }
        }

        // ===== 背景层：宣纸诗笺独立活纸画卷 / 其余模式走玻璃背景 =====
        if (style == LyricStyle.INK_SCROLL && inkPalette != null) {
            InkPoemBackdrop(
                palette = inkPalette,
                variant = inkVariant,
                isPlaying = isPlaying,
                parallaxNudge = inkParallaxNudge,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            )
        } else if (!sharedBackdrop) {
            GlassBackdrop(
                art = art,
                style = glassStyle,
                blurDp = glassBlur,
                visibility = glassVisibility,
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            )
        }

        // ===== 三段式内容 =====
        Column(Modifier.fillMaxSize()) {

            // ---- 顶栏 ----
            val topBarIconSize by rememberTopBarIconSize(prefs)
            val topBarIconDp = topBarIconSize.actionIconDp.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .layerFling(
                        offsetProvider = layerOffsetProvider,
                        extraShiftDp = 44.dp,
                        liftDp = 10.dp,
                        fadeSpeed = 1.40f
                    )
                    .graphicsLayer { alpha = if (chromeDimmed) 0.15f else 1f }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 黑胶环形声轨 / 透明彩胶唱机 / 镜湖水波空间：顶栏展示圆形封面 + 歌名/歌手悬浮胶囊
                // （动态海报声纹自带更大的海报封面头，不重复显示胶囊；可在歌词设置中开关）
                val showSongCapsule = showTopCapsule && (
                    style == LyricStyle.VINYL ||
                        style == LyricStyle.CRYSTAL_VINYL ||
                        style == LyricStyle.MIRROR_LAKE
                    )
                if (showSongCapsule) {
                    val isDarkTop = effectiveBgProfile?.lighten ?: !skin.isLight
                    LyricTopSongCapsule(
                        song = song,
                        art = art,
                        isDarkCanvas = isDarkTop,
                        skin = effectiveLyricSkin,
                        modifier = Modifier
                            .padding(start = 14.dp, end = 8.dp)
                            .widthIn(max = 210.dp)
                    )
                }
                Spacer(Modifier.weight(1f))

                val useInkIcons = inkPalette != null || skin.inkTheme
                // 手动搜索 & 导入 / 删除歌词（与右侧外观弹窗统一顶部浮层交互与切换态）
                IconAction(
                    icon = if (showSearch) {
                        if (useInkIcons) com.sonance.player.ui.icon.InkIcons.InkClose else SonanceIcons.Close
                    } else {
                        if (useInkIcons) com.sonance.player.ui.icon.InkIcons.InkSearch else SonanceIcons.Search
                    },
                    contentDescription = if (showSearch) "关闭歌词搜索" else "搜索或管理歌词",
                    onClick = {
                        val next = !showSearch
                        showSearch = next
                        if (next) showAppearance = false
                    },
                    iconSize = topBarIconDp,
                    tint = if (showSearch) (inkPalette?.accentLine ?: skin.accent) else (inkPalette?.topChromeTint ?: skin.textDim)
                )
                // 外观：背景玻璃 + 字号 + 简繁，**合并成一个入口**。
                //
                // 原来是两个图标（Layers 背景 / Sort 字号），两个都不好认，
                // 而它们干的是同一件事 —— 把这一页调成我看着舒服的样子。
                //
                // 顶栏到这里就只剩「搜索 + 外观」两个图标。**关闭按钮去掉了**：
                // 收起播放页可以左右滑动切层、也可以按系统返回键（[FullPlayer] 里有
                // BackHandler），顶栏没必要再占一格。
                IconAction(
                    icon = if (showAppearance) {
                        if (useInkIcons) com.sonance.player.ui.icon.InkIcons.InkClose else SonanceIcons.Close
                    } else {
                        if (useInkIcons) com.sonance.player.ui.icon.InkIcons.ScrollLayers else SonanceIcons.Layers
                    },
                    contentDescription = if (showAppearance) "关闭外观设置" else "外观（背景与字号）",
                    onClick = {
                        val next = !showAppearance
                        showAppearance = next
                        if (next) showSearch = false
                    },
                    iconSize = topBarIconDp,
                    tint = if (showAppearance) (inkPalette?.accentLine ?: skin.accent) else (inkPalette?.topChromeTint ?: skin.textDim)
                )
            }

            notice?.let { msg ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(skin.surface2)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = skin.textDim)
                }
            }

            // ---- 歌词主体 ----
            // 这里原来挂了一个"轻点/长按唤出关闭按钮"的手势，关闭按钮去掉之后
            // 手势也没有意义了，一并删掉 —— 留着会白白拦一层 pointerInput。
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .layerFling(
                        offsetProvider = layerOffsetProvider,
                        extraShiftDp = 34.dp,
                        scaleDrop = 0.05f,
                        fadeSpeed = 1.15f
                    )
            ) {
                when {
                    searching -> Text(
                        "正在按你填的信息搜索…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = inkPalette?.inkSub ?: skin.textMuted,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    loading -> Text(
                        if (onlineEnabled) "正在读取歌词（本地 → 在线）…" else "正在读取歌词…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = inkPalette?.inkSub ?: skin.textMuted,
                        modifier = Modifier.align(Alignment.Center)
                    )

                    lyrics == null -> when {
                        style == LyricStyle.VERTICAL -> VerticalEmptyLyrics(
                            song = song,
                            onlineEnabled = onlineEnabled,
                            fontSizeSp = fontSize,
                            onManualSearch = { showSearch = true }
                        )
                        style == LyricStyle.INK_SCROLL && inkPalette != null -> InkPoemEmptyLyrics(
                            song = song,
                            art = art,
                            variant = inkVariant,
                            palette = inkPalette,
                            onlineEnabled = onlineEnabled,
                            onManualSearch = { showSearch = true }
                        )
                        else -> EmptyLyrics(
                            song = song,
                            onlineEnabled = onlineEnabled,
                            onManualSearch = { showSearch = true }
                        )
                    }

                    lyrics is Lyrics.Synced -> {
                        val lyricPosProvider = remember(positionMsProvider, offsetMs) {
                            { positionMsProvider() - offsetMs }
                        }
                        CompositionLocalProvider(LocalSkin provides effectiveLyricSkin) {
                        when (style) {
                        LyricStyle.CLASSIC -> SyncedLyrics(
                            lines = lyrics.lines,
                            positionMs = 0L,
                            positionMsProvider = lyricPosProvider,
                            isPlaying = isPlaying,
                            fontSizeSp = fontSize,
                            onSeek = seekFromLyric,
                            bgProfile = effectiveBgProfile,
                            adaptMode = adaptMode,
                            timelineOffsetMs = offsetMs,
                            scrollHaptic = scrollHaptic
                        )
                        LyricStyle.VERTICAL -> VerticalSyncedLyrics(
                            lines = lyrics.lines,
                            song = song,
                            positionMs = lyricPosProvider(),
                            durationMs = (song.durationMs - offsetMs).coerceAtLeast(0L),
                            timelineOffsetMs = offsetMs,
                            isPlaying = isPlaying,
                            fontSizeSp = fontSize,
                            onSeek = seekFromLyric,
                            bgProfile = effectiveBgProfile,
                            adaptMode = adaptMode,
                            skin = effectiveLyricSkin,
                            hasBackdrop = glassStyle != GlassStyle.OFF
                        )
                        LyricStyle.INK_SCROLL -> if (effectiveInkPalette != null) {
                            InkPoemSyncedLyrics(
                                lines = lyrics.lines,
                                song = song,
                                art = art,
                                variant = inkVariant,
                                palette = effectiveInkPalette,
                                positionMs = 0L,
                                positionMsProvider = lyricPosProvider,
                                durationMs = (song.durationMs - offsetMs).coerceAtLeast(0L),
                                timelineOffsetMs = offsetMs,
                                isPlaying = isPlaying,
                                fontSizeSp = fontSize,
                                onSeek = seekFromLyric,
                                onStampLine = { lineText ->
                                    clipboard.setText(AnnotatedString(lineText))
                                    notice = "已复制诗句「${lineText.take(16)}」（长按印章存明信片）"
                                },
                                onExportPostcard = { lyricText, translation ->
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            saveInkLyricPostcard(context, song, art, lyricText, translation, effectiveInkPalette)
                                        }
                                        notice = if (ok) "已存「一纸诗笺」明信片至相册 Pictures/Sonance" else "明信片保存失败，请检查存储权限"
                                    }
                                },
                                onParallaxNudgeChange = { inkParallaxNudge = it },
                                scrollHaptic = scrollHaptic
                            )
                        }
                        else -> FullscreenThemedLyrics(
                            style = style,
                            lines = lyrics.lines,
                            song = song,
                            art = art,
                            positionMs = lyricPosProvider(),
                            durationMs = (song.durationMs - offsetMs).coerceAtLeast(0L),
                            timelineOffsetMs = offsetMs,
                            isPlaying = isPlaying,
                            fontSizeSp = fontSize,
                            onSeek = seekFromLyric,
                            bgProfile = effectiveBgProfile,
                            adaptMode = adaptMode,
                            skin = effectiveLyricSkin,
                            scrollHaptic = scrollHaptic,
                            hasBackdrop = glassStyle != GlassStyle.OFF,
                            hasCustomColor = manualColorArgb != 0
                        )
                        }
                        }
                    }

                    else -> CompositionLocalProvider(LocalSkin provides effectiveLyricSkin) {
                        when {
                            style == LyricStyle.VERTICAL -> VerticalPlainLyrics(
                                lines = (lyrics as Lyrics.Plain).lines,
                                fontSizeSp = fontSize,
                                bgProfile = effectiveBgProfile,
                                adaptMode = adaptMode
                            )
                            style == LyricStyle.INK_SCROLL && effectiveInkPalette != null -> InkPoemPlainLyrics(
                                lines = (lyrics as Lyrics.Plain).lines,
                                song = song,
                                art = art,
                                variant = inkVariant,
                                palette = effectiveInkPalette,
                                fontSizeSp = fontSize,
                                onStampLine = { lineText ->
                                    clipboard.setText(AnnotatedString(lineText))
                                    notice = "已复制诗句「${lineText.take(16)}」（长按印章存明信片）"
                                },
                                onExportPostcard = { lyricText, translation ->
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            saveInkLyricPostcard(context, song, art, lyricText, translation, effectiveInkPalette)
                                        }
                                        notice = if (ok) "已存「一纸诗笺」明信片至相册 Pictures/Sonance" else "明信片保存失败，请检查存储权限"
                                    }
                                }
                            )
                            else -> PlainLyrics(
                                lines = (lyrics as Lyrics.Plain).lines,
                                fontSizeSp = fontSize,
                                bgProfile = effectiveBgProfile,
                                adaptMode = adaptMode
                            )
                        }
                    }
                }
            }

            // ---- 底部播放控制：原有三个按钮 / 复用列表页悬浮播放器 ----
            if (prefs.lyricsPlaybar && prefs.lyricsPlaybarStyle == LyricPlaybarStyle.FLOAT) {
                // 不给卡片再包横向内边距，也不重复绘制歌名；卡片自身负责间距与元信息。
                // 原组件消费横向拖动，卡片上的左右滑动用于切歌，不触发外层切换页面。
                MiniPlayer(
                    state = state,
                    song = song,
                    onOpen = onOpenPlayer,
                    onPlayPause = onPlayPause,
                    onNext = onNext,
                    onPrev = onPrev,
                    style = MiniPlayerStyle.FLOAT,
                    glass = GlassStyle.of(prefs.miniGlassStyle),
                    glassBlur = prefs.miniGlassBlurDp,
                    glassVisibility = prefs.miniGlassVisibility,
                    cardOpacity = prefs.miniCardOpacity,
                    progressStyle = MiniProgressStyle.of(prefs.miniProgressStyle),
                    showTime = prefs.miniShowTime,
                    swipeLeftPct = prefs.miniSwipeLeftPct,
                    swipeRightPct = prefs.miniSwipeRightPct,
                    heightScale = prefs.miniHeightScale / 100f,
                    coverScale = prefs.miniCoverScale / 100f,
                    cornerDp = prefs.miniFloatCornerDp,
                    topCornerDp = if (prefs.miniFloatCornerIndependent) prefs.miniFloatTopCornerDp else prefs.miniFloatCornerDp,
                    bottomCornerDp = if (prefs.miniFloatCornerIndependent) prefs.miniFloatBottomCornerDp else prefs.miniFloatCornerDp,
                    coverCornerDp = prefs.miniCoverCornerDp,
                    sideMarginDp = prefs.miniFloatSideMarginDp,
                    modifier = Modifier.navigationBarsPadding().padding(top = 8.dp)
                )
            } else if (style == LyricStyle.INK_SCROLL && inkPalette != null) {
                // 宣纸诗笺页眉已雅致呈现曲名与歌手，不重复堆叠底部标题；开启播控时按纸底/墨山自动反色。
                if (prefs.lyricsPlaybar) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        LyricsPlayBar(
                            isPlaying = state.isPlaybackActive,
                            onPrev = onPrev,
                            onPlayPause = onPlayPause,
                            onNext = onNext,
                            skin = skin.copy(text = inkPalette.bottomChromeTint)
                        )
                    }
                } else {
                    Spacer(Modifier.navigationBarsPadding().height(12.dp))
                }
            } else {
                val showPlaybar = prefs.lyricsPlaybar
                if (showBottomInfo || showPlaybar) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .layerFling(
                                offsetProvider = layerOffsetProvider,
                                extraShiftDp = 132.dp,
                                scaleDrop = 0.05f,
                                fadeSpeed = 1.50f
                            )
                            // 底部距导航栏 14.dp（有播控时）/ 26.dp（无播控时），与律动柱页面控制按钮高度严格对齐
                            .padding(
                                start = 28.dp,
                                end = 28.dp,
                                top = 10.dp,
                                bottom = if (showPlaybar) 14.dp else 26.dp
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (showBottomInfo) {
                            Text(
                                text = song.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = skin.text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = song.artist,
                                style = MaterialTheme.typography.labelSmall,
                                color = skin.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            if (showPlaybar) {
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                        if (showPlaybar) {
                            LyricsPlayBar(
                                isPlaying = state.isPlaybackActive,
                                onPrev = onPrev,
                                onPlayPause = onPlayPause,
                                onNext = onNext,
                                skin = skin
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.navigationBarsPadding().height(12.dp))
                }
            }
        }

        // ---- 外观调节面板（悬浮卡片，不再挤压歌词区）----
        // 原来嵌在三段式 Column 里，一展开就把歌词区挤掉一截；现在直接盖在
        // 歌词上方（顶栏之下）：展开时歌词照常滚动、面板下缘以下的当前句依旧
        // 可见。高度按内容撑开，矮屏给 72% 屏高上限 + 滚动兜底。
        // 面板打开时，先铺一层全屏触摸拦截：面板以外的区域既不响应点击、
        // 也不会触发任何「点外部关闭」。拦截层写在面板之前（绘制在其下），
        // 面板自身仍可交互；顶栏 54dp 不拦，保证「外观」按钮可关闭面板。
        if (showAppearance) {
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 54.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showAppearance = false }
            )
        }

        BackHandler(enabled = showAppearance) { showAppearance = false }
        LaunchedEffect(externalSettingsOpenSeq) {
            if (externalSettingsOpenSeq > 0L) showAppearance = true
        }

        if (showAppearance) {
            UnifiedPlayerBottomSheet(
                title = "歌词设置",
                onDismiss = { showAppearance = false }
            ) {
                // 实时歌词微预览视窗（完全跟随当前主题皮肤的柔和渐变与文字对比度）
                val previewTextColor = if (manualColorArgb != 0) Color(manualColorArgb) else skin.text
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 12.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    skin.accentGlow.copy(alpha = if (skin.isLight) 0.45f else 0.55f),
                                    skin.surface2
                                )
                            )
                        )
                        .border(0.8.dp, skin.border, RoundedCornerShape(18.dp))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "山水清音入梦来",
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.textMuted.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (convertT2S) "听见风的温度 · 实时预览" else "聽見風的溫度 · 實時預覽",
                        fontSize = fontSize.coerceIn(14, 28).sp,
                        fontWeight = FontWeight.Bold,
                        color = previewTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "字号 ${fontSize}sp · ${glassStyle.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.accent,
                        maxLines = 1
                    )
                }

                // 分组 1：排版与时间校准（把高频的时间偏移与字号/繁简放到最前面）
                Text(
                    text = "排版与时间校准",
                    style = MaterialTheme.typography.labelMedium,
                    color = skin.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                OffsetRow(
                    offsetMs = offsetMs,
                    onStep = ::stepOffset,
                    onReset = {
                        offsetMs = 0L
                        prefs.setLyricsOffsetMs(song.title, song.artist, 0L)
                    },
                    skin = skin
                )
                FontSizeRow(
                    fontSize = fontSize,
                    onFontSizeChange = {
                        fontSize = it
                        prefs.lyricsFontSizeSp = it
                    },
                    convertT2S = convertT2S,
                    onT2SChange = {
                        convertT2S = it
                        prefs.lyricsConvertToSimplified = it
                    },
                    skin = skin
                )

                Spacer(Modifier.height(10.dp))
                // 分组 2：背景与文字风格
                Text(
                    text = "背景与文字风格",
                    style = MaterialTheme.typography.labelMedium,
                    color = skin.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                GlassControls(
                    style = glassStyle,
                    blurDp = glassBlur,
                    visibility = glassVisibility,
                    onStyleChange = ::applyStyle,
                    onBlurChange = {
                        glassBlur = it
                        prefs.glassBlurDp = it
                    },
                    onVisibilityChange = {
                        glassVisibility = it
                        prefs.glassVisibility = it
                    },
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                AdaptModeRow(
                    mode = adaptMode,
                    onModeChange = {
                        adaptMode = it
                        prefs.lyricsAdaptMode = it
                    },
                    skin = skin
                )
                LyricColorRow(
                    colorArgb = manualColorArgb,
                    onColorChange = {
                        manualColorArgb = it
                        prefs.lyricsTextColorArgb = it
                    },
                    skin = skin
                )
                StyleRow(
                    style = style,
                    onStyleChange = {
                        style = it
                        prefs.lyricsStyle = it
                    },
                    inkVariant = inkVariant,
                    onInkVariantChange = {
                        inkVariant = it
                        prefs.lyricsInkVariant = it
                    },
                    inkPaper = inkPaper,
                    onInkPaperChange = {
                        inkPaper = it
                        prefs.lyricsInkPaper = it
                    },
                    skin = skin
                )

                Spacer(Modifier.height(10.dp))
                // 分组 3：沉浸显示
                Text(
                    text = "沉浸显示",
                    style = MaterialTheme.typography.labelMedium,
                    color = skin.textMuted,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
                ToggleSettingRow(
                    title = "左上角歌曲胶囊",
                    subtitle = "在黑胶、彩胶与镜湖歌词页左上角显示封面与歌名胶囊",
                    checked = showTopCapsule,
                    onCheckedChange = {
                        showTopCapsule = it
                        prefs.lyricsShowTopCapsule = it
                    },
                    skin = skin
                )
                ToggleSettingRow(
                    title = "底部歌曲信息",
                    subtitle = "在歌词页底部控制按钮上方显示歌名与歌手",
                    checked = showBottomInfo,
                    onCheckedChange = {
                        showBottomInfo = it
                        prefs.lyricsShowBottomInfo = it
                    },
                    skin = skin
                )
                ToggleSettingRow(
                    title = "隐藏状态栏",
                    subtitle = "仅对全屏歌词页生效；下拉可临时呼出",
                    checked = hideStatusBar,
                    onCheckedChange = onHideStatusBarChange,
                    skin = skin
                )
                ToggleSettingRow(
                    title = "页面常亮",
                    subtitle = "停留在歌词页时屏幕保持点亮，离开歌词页自动恢复",
                    checked = keepScreenOn,
                    onCheckedChange = {
                        keepScreenOn = it
                        prefs.lyricsKeepScreenOn = it
                    },
                    skin = skin
                )
                ToggleSettingRow(
                    title = "滚动歌词震动",
                    subtitle = "手动上下滑动歌词跨行时轻震反馈（全屏歌词与封面内嵌歌词同步生效）",
                    checked = scrollHaptic,
                    onCheckedChange = {
                        scrollHaptic = it
                        prefs.lyricsScrollHapticEnabled = it
                    },
                    skin = skin
                )
            }
        }

        // ===== 手动搜索 / 导入 / 编辑 / 删除歌词浮层弹窗（与右侧外观弹窗完全统一视觉与位置）=====
        if (showSearch) {
            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(top = 54.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showSearch = false }
            )
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .imePadding()
                    .padding(top = 50.dp, start = 12.dp, end = 12.dp, bottom = 12.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.78f)
                    .shadow(12.dp, RoundedCornerShape(16.dp))
                    .clip(RoundedCornerShape(16.dp))
                    .background(skin.surface.copy(alpha = 0.97f))
                    .border(1.dp, skin.border, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {}
            ) {
                LyricsSearchPanel(
                    initialTitle = song.title,
                    initialArtist = song.artist,
                    onlineEnabled = onlineEnabled,
                    hasLyrics = lyrics != null,
                    initialLyricsRaw = lyrics?.raw,
                    lyricsSource = result?.source,
                    durationMs = song.durationMs,
                    onDismiss = { showSearch = false },
                    onSearchCandidates = { title, artist ->
                        LyricsRepository.searchCandidates(
                            title = title,
                            artist = artist,
                            album = song.album,
                            apiBase = apiBase,
                            targetDurationMs = song.durationMs
                        )
                    },
                    onFetchCandidate = { candidate ->
                        LyricsRepository.fetchCandidateText(candidate)
                    },
                    onApplyCandidate = { candidate, rawText ->
                        val r = LyricsRepository.applyOnlineLyrics(
                            context = context,
                            title = candidate.title.ifBlank { song.title },
                            artist = candidate.artist.ifBlank { song.artist },
                            apiBase = apiBase,
                            rawText = rawText,
                            convertToSimplified = convertT2S,
                            originTitle = song.title,
                            originArtist = song.artist,
                            originSongId = song.id
                        )
                        result = r
                        if (r.lyrics != null) {
                            showSearch = false
                            notice = "已切换为「${candidate.title} · ${candidate.sourceLabel}」歌词"
                            true
                        } else {
                            notice = "该版本歌词内容无效，请尝试其他版本"
                            false
                        }
                    },
                    onImportFile = {
                        importFileLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
                    },
                    onImportText = { rawText -> saveManualLyrics(rawText, "已导入歌词") },
                    onSaveEditedLyrics = { rawText -> saveManualLyrics(rawText, "已保存歌词修改") },
                    onDeleteLyrics = {
                        showSearch = false
                        scope.launch {
                            LyricsRepository.deleteLyrics(
                                context = context,
                                songId = song.id,
                                title = song.title,
                                artist = song.artist,
                                apiBase = apiBase
                            )
                            result = LyricsResult(null, null)
                            notice = "已删除当前歌曲歌词"
                        }
                    }
                )
            }
        }
    }
}

/* ============================================================
 * 关闭图标的唤出手势
 * ============================================================ */

/* ============================================================
 * 毛玻璃背景
 * ============================================================ */

/**
 * 可调强度的玻璃背景。
 *
 * 三层叠加：
 *  1) 放大 + 模糊 + 提饱和度的专辑封面（可见度控制透多少出来）
 *  2) 一层渐变遮罩，保证文字对比度（可见度越高遮得越薄，但保留下限）
 *  3) 仅液态玻璃：顶部镜面高光 + 一道上边缘亮线，模拟玻璃的反射与折射
 *
 * API 31+ 才有 RenderEffect 真模糊；低于 31 只能靠降不透明度 + 加厚遮罩近似。
 */
/**
 * 歌词页的玻璃背景就是公共实现 [GlassBackdrop] 铺满整页。
 *
 * 封面由本页加载后传进去（「歌词自动适配背景」要用同一张图算色带）；
 * `clipToBounds` 不能省 —— 封面放大 1.35 倍后的溢出要裁在本页矩形内，
 * 否则会盖到播放页左右相邻的层上。
 */

/* ============================================================
 * 背景玻璃调节行（样式 + 模糊 + 可见度）
 * ============================================================ */

@Composable
fun GlassControls(
    style: GlassStyle,
    blurDp: Int,
    visibility: Int,
    onStyleChange: (GlassStyle) -> Unit,
    onBlurChange: (Int) -> Unit,
    onVisibilityChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    // 不自带卡片底/内边距 —— 调用方的容器（设置面板、悬浮卡片）已有自己的背景，
    // 这里再画一层就是「双层背景」，还会把内容宽度吃掉一圈导致文字收起。
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // 样式
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassStyle.entries.forEach { s ->
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (s == style) skin.accentGlow else skin.surface3)
                        .clickable { onStyleChange(s) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        s.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (s == style) skin.accent else skin.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 10.sp
                    )
                }
            }
        }

        if (style != GlassStyle.OFF) {
            SliderLine("模糊", "${blurDp}dp", (blurDp / 80f)) { f ->
                onBlurChange((f * 80).roundToInt())
            }
            SliderLine("透出", "$visibility%", visibility / 100f) { f ->
                onVisibilityChange((f * 100).roundToInt())
            }
        }
    }
}

@Composable
internal fun SliderLine(
    label: String,
    valueText: String,
    value: Float,
    onChange: (Float) -> Unit
) {
    val skin = LocalSkin.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = skin.textMuted, modifier = Modifier.widthIn(min = 28.dp))
        SonanceSlider(
            value = value,
            onValueChange = onChange,
            modifier = Modifier
                .weight(1f)
                .height(26.dp),
            trackHeight = 3.dp,
            thumbSize = 11.dp,
            alwaysShowThumb = true
        )
        Text(
            valueText,
            style = MaterialTheme.typography.labelSmall,
            color = skin.accent,
            modifier = Modifier.width(42.dp),
            textAlign = TextAlign.End
        )
    }
}

/**
 * 播放 3 界面（封面页 / 歌词页 / 律动柱页）共享的统一底部半屏面板容器：
 * 统一拖拽把手、统一 `skin.surface.solidSurface()` 底板、统一标题字重与底部安全区留白。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun UnifiedPlayerBottomSheet(
    title: String,
    onDismiss: () -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 0.dp,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    val skin = LocalSkin.current
    val sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val peekState = rememberSheetPeekState()
    val contentAlpha = rememberPeekAlpha(
        targetAlpha = when {
            peekState.holdPeeking -> 0f
            peekState.isSliderPeeking -> 0.24f
            else -> 1f
        },
        peeking = peekState.isPeeking
    )
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        scrimColor = Color.Transparent,
        containerColor = Color.Transparent,
        dragHandle = null
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            LocalSheetPeekState provides peekState
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                PeekSheetBackground(
                    peekState = peekState,
                    color = skin.surface.solidSurface(),
                    sliderPeekAlpha = 0.12f,
                    modifier = Modifier.matchParentSize()
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = horizontalPadding)
                        .padding(bottom = 24.dp)
                ) {
                    PeekSheetDragHandle(peekState = peekState)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = if (horizontalPadding == 0.dp) 20.dp else 0.dp,
                                end = if (horizontalPadding == 0.dp) 20.dp else 0.dp,
                                bottom = 12.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = skin.text,
                            modifier = Modifier.peekChromeAlpha(peekState, sliderPeekAlpha = 0.20f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            headerAction?.let { action ->
                                Box(Modifier.peekChromeAlpha(peekState, sliderPeekAlpha = 0.20f)) {
                                    action()
                                }
                            }
                            PeekEyeButton(peekState = peekState)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = contentAlpha },
                        content = content
                    )
                }
            }
        }
    }
}

/* ============================================================
 * 字号 / 简繁调节
 * ============================================================ */

@Composable
private fun FontSizeRow(
    fontSize: Int,
    onFontSizeChange: (Int) -> Unit,
    convertT2S: Boolean,
    onT2SChange: (Boolean) -> Unit,
    skin: Skin
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(skin.surface2)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("A", style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
        SonanceSlider(
            value = (fontSize - Prefs.MIN_LYRICS_FONT).toFloat() /
                (Prefs.MAX_LYRICS_FONT - Prefs.MIN_LYRICS_FONT).toFloat(),
            onValueChange = { f ->
                val v = Prefs.MIN_LYRICS_FONT +
                    (f * (Prefs.MAX_LYRICS_FONT - Prefs.MIN_LYRICS_FONT)).roundToInt()
                onFontSizeChange(v.coerceIn(Prefs.MIN_LYRICS_FONT, Prefs.MAX_LYRICS_FONT))
            },
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
            trackHeight = 3.dp,
            thumbSize = 12.dp,
            alwaysShowThumb = true
        )
        Text(
            "$fontSize",
            style = MaterialTheme.typography.labelSmall,
            color = skin.accent,
            modifier = Modifier.width(24.dp),
            textAlign = TextAlign.End
        )
        Box(Modifier.width(1.dp).height(20.dp).background(skin.border))
        Text(
            "简",
            style = MaterialTheme.typography.labelSmall,
            color = if (convertT2S) skin.accent else skin.textMuted
        )
        androidx.compose.material3.Switch(
            checked = convertT2S,
            onCheckedChange = onT2SChange,
            modifier = Modifier.height(24.dp),
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = skin.onAccent,
                checkedTrackColor = skin.accent,
                uncheckedThumbColor = skin.textMuted,
                uncheckedTrackColor = skin.surface3
            )
        )
    }
}

/* ============================================================
 * 歌词自动适配背景（档位）
 * ============================================================ */

/**
 * 「歌词跟着背景自动调色」的三档。
 *
 * 为什么不是简单的开关：这套调色再克制，也是**动了**用户选的那套配色 ——
 * 有人只在意当前唱到的那一句，有人想要原样。给三档，让他自己决定干预到什么程度。
 */
@Composable
fun AdaptModeRow(
    mode: LyricAdaptMode,
    onModeChange: (LyricAdaptMode) -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ChipsRow(
            chips = LyricAdaptMode.entries.map { it.label to (it == mode) },
            onSelect = { onModeChange(LyricAdaptMode.entries[it]) }
        )
        // 当前档位是干什么的，写在下面一行 —— 标签只有两个字，光看标签猜不出差别
        Text(
            mode.hint,
            style = MaterialTheme.typography.labelSmall,
            color = skin.textMuted,
            fontSize = 10.sp
        )
    }
}

private val FULLSCREEN_LYRIC_COLOR_PRESETS: List<Pair<String, Int>> = listOf(
    "纯白" to 0xFFFFFFFF.toInt(),
    "暖白" to 0xFFF7EEDB.toInt(),
    "墨黑" to 0xFF1A1614.toInt(),
    "鎏金" to 0xFFF2C96B.toInt(),
    "青碧" to 0xFF4FB8A8.toInt(),
    "天青" to 0xFF6BB4FF.toInt(),
    "绯红" to 0xFFFF6B7A.toInt(),
    "丁香" to 0xFFC59BFF.toInt(),
    "松绿" to 0xFF7AD98A.toInt()
)

/**
 * 全屏歌词颜色手动调节面板：默认「自动」（跟随皮肤与背景自动对比），
 * 也支持一键选取常用色或通过色相/亮度滑杆自由微调，实时预览生效。
 */
@Composable
private fun LyricColorRow(
    colorArgb: Int,
    onColorChange: (Int) -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    val isAuto = colorArgb == 0
    val isPreset = FULLSCREEN_LYRIC_COLOR_PRESETS.any { it.second == colorArgb }
    var showCustomSliders by remember { mutableStateOf(!isAuto && !isPreset) }

    val initialHsv = remember(colorArgb) {
        FloatArray(3).also { out ->
            val src = if (colorArgb != 0) colorArgb else 0xFF6BB4FF.toInt()
            android.graphics.Color.colorToHSV(src, out)
        }
    }
    var hue by remember(colorArgb) { mutableFloatStateOf(initialHsv[0]) }
    var sat by remember(colorArgb) { mutableFloatStateOf(if (colorArgb == 0) 0.55f else initialHsv[1]) }
    var brightness by remember(colorArgb) { mutableFloatStateOf(if (colorArgb == 0) 0.96f else initialHsv[2]) }

    val activeLabel = when {
        isAuto -> "自动（跟随皮肤与背景自适应）"
        else -> FULLSCREEN_LYRIC_COLOR_PRESETS.firstOrNull { it.second == colorArgb }?.first
            ?: String.format(java.util.Locale.US, "自定义 #%06X", colorArgb and 0xFFFFFF)
    }

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "歌词颜色",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = skin.text
            )
            Text(
                text = activeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = if (isAuto) skin.textMuted else skin.accent,
                fontSize = 10.5.sp
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 默认「自动」胶囊
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isAuto) skin.accent.copy(alpha = 0.18f) else skin.surface3)
                    .border(
                        width = if (isAuto) 1.2.dp else 0.7.dp,
                        color = if (isAuto) skin.accent else skin.border,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable {
                        showCustomSliders = false
                        onColorChange(0)
                    }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "自动",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    fontWeight = if (isAuto) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isAuto) skin.accent else skin.textDim
                )
            }

            FULLSCREEN_LYRIC_COLOR_PRESETS.forEach { (_, argb) ->
                val selected = colorArgb == argb
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.2.dp else 1.dp,
                            color = if (selected) skin.accent else skin.border,
                            shape = CircleShape
                        )
                        .clickable {
                            showCustomSliders = false
                            onColorChange(argb)
                        }
                )
            }

            // 「自调」展开 HSV 自由调色
            val customActive = showCustomSliders || (!isAuto && !isPreset)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (customActive) skin.accent.copy(alpha = 0.18f) else skin.surface3)
                    .border(
                        width = if (customActive) 1.2.dp else 0.7.dp,
                        color = if (customActive) skin.accent else skin.border,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .clickable {
                        val nextShow = !showCustomSliders
                        showCustomSliders = nextShow
                        if (nextShow && isAuto) {
                            val rgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, brightness))
                            onColorChange(rgb)
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "自调",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    fontWeight = if (customActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (customActive) skin.accent else skin.textDim
                )
            }
        }

        if (showCustomSliders) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("色相", style = MaterialTheme.typography.labelSmall, color = skin.textMuted, fontSize = 10.sp)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    Brush.horizontalGradient(
                                        listOf(
                                            Color(0xFFFF4D4D),
                                            Color(0xFFFFD84D),
                                            Color(0xFF4DFF88),
                                            Color(0xFF4DD2FF),
                                            Color(0xFF7A6BFF),
                                            Color(0xFFFF4DD2),
                                            Color(0xFFFF4D4D)
                                        )
                                    )
                                )
                        )
                        Slider(
                            value = hue,
                            onValueChange = { h ->
                                hue = h
                                sat = sat.coerceAtLeast(0.45f)
                                val rgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, brightness))
                                onColorChange(rgb)
                            },
                            valueRange = 0f..360f,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("明度", style = MaterialTheme.typography.labelSmall, color = skin.textMuted, fontSize = 10.sp)
                    Slider(
                        value = brightness,
                        onValueChange = { v ->
                            brightness = v
                            val rgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, brightness))
                            onColorChange(rgb)
                        },
                        valueRange = 0.12f..1f,
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                    )
                    Text("饱和", style = MaterialTheme.typography.labelSmall, color = skin.textMuted, fontSize = 10.sp)
                    Slider(
                        value = sat,
                        onValueChange = { s ->
                            sat = s
                            val rgb = android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, brightness))
                            onColorChange(rgb)
                        },
                        valueRange = 0f..1f,
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                    )
                }
            }
        }
    }
}

/**
 * 全屏歌词模式选择：经典列表、竖屏古风、宣纸诗笺（内置三种版式状态与纸底切换）与空间舞台。
 * 同时供全屏歌词外观弹窗与设置页「歌词显示与外观」复用。
 */
@Composable
fun StyleRow(
    style: LyricStyle,
    onStyleChange: (LyricStyle) -> Unit,
    inkVariant: InkLyricVariant,
    onInkVariantChange: (InkLyricVariant) -> Unit,
    inkPaper: InkPaperTheme,
    onInkPaperChange: (InkPaperTheme) -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier,
    outerHorizontalPadding: androidx.compose.ui.unit.Dp = 16.dp
) {
    val rows = remember {
        listOf(
            listOf(
                LyricStyle.CLASSIC to 0.85f,
                LyricStyle.VERTICAL to 1.05f,
                LyricStyle.INK_SCROLL to 1.1f
            ),
            listOf(
                LyricStyle.VINYL to 1.0f,
                LyricStyle.POSTER_WAVE to 1.0f
            ),
            listOf(
                LyricStyle.CRYSTAL_VINYL to 1.0f,
                LyricStyle.MIRROR_LAKE to 1.0f
            )
        )
    }
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = outerHorizontalPadding, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // 两排三列自适应胶囊栅格，完整容纳 6 种全屏歌词模式
        rows.forEach { rowEntries ->
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowEntries.forEach { (entry, weight) ->
                    val selected = entry == style
                    Box(
                        Modifier
                            .weight(weight)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) skin.accent.copy(alpha = 0.14f) else skin.surface3)
                            .clickable { onStyleChange(entry) }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = entry.label,
                            color = if (selected) skin.accent else skin.textDim,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 「宣纸诗笺」模式下的三种构图状态 + 纸底选择
        if (style == LyricStyle.INK_SCROLL) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "诗笺状态",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    fontSize = 10.sp
                )
                InkLyricVariant.entries.forEach { v ->
                    val selected = v == inkVariant
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) skin.accent.copy(alpha = 0.18f) else skin.surface3)
                            .border(
                                width = if (selected) 1.dp else 0.dp,
                                color = if (selected) skin.accent.copy(alpha = 0.55f) else Color.Transparent,
                                shape = RoundedCornerShape(7.dp)
                            )
                            .clickable { onInkVariantChange(v) }
                            .padding(horizontal = 4.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = v.label,
                            color = if (selected) skin.accent else skin.textDim,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "宣纸色调",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    fontSize = 10.sp
                )
                InkPaperTheme.entries.forEach { p ->
                    val selected = p == inkPaper
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) skin.accent.copy(alpha = 0.14f) else skin.surface3)
                            .clickable { onInkPaperChange(p) }
                            .padding(horizontal = 4.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = p.label,
                            color = if (selected) skin.accent else skin.textDim,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Text(
            when (style) {
                LyricStyle.CLASSIC -> "逐行列表，当前句高亮滚动，偏「跟唱」"
                LyricStyle.VERTICAL -> "古风右起竖排诗卷，支持中英混排自适应与横向滑动浏览"
                LyricStyle.INK_SCROLL -> "${inkVariant.label}：${inkVariant.hint}"
                LyricStyle.VINYL -> "优化版左侧半露旋转封面黑胶与唱针，歌词沿柔和弧轨轮转"
                LyricStyle.POSTER_WAVE -> "潮流海报视觉：左上封面角标 + 右侧建筑感流动声纹带 + 2倍字重反差"
                LyricStyle.CRYSTAL_VINYL -> "右上半透明磨砂水晶彩胶配极简线性唱臂，左下非对称现代大字排版"
                LyricStyle.MIRROR_LAKE -> "镜湖水波空间：58% 地平线下实时涟漪倒影，3D 悬浮歌词浮于湖面之上"
            },
            style = MaterialTheme.typography.labelSmall,
            color = skin.textMuted,
            fontSize = 10.sp
        )
    }
}

/**
 * 弹窗里的通用开关行（隐藏状态栏 / 滚动歌词震动），统一视觉节奏与 Switch 配色。
 */
@Composable
private fun ToggleSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                color = skin.text
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                fontSize = 10.sp
            )
        }
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.height(24.dp),
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = skin.onAccent,
                checkedTrackColor = skin.accent,
                uncheckedThumbColor = skin.textMuted,
                uncheckedTrackColor = skin.surface3
            )
        )
    }
}

/**
 * 「歌词偏移」微调行：歌词和音频对不上时整体提前 / 推迟。
 * ±0.1 秒步进，**按歌记忆** —— 这首歌调好了，别的歌不受影响。
 * 「复原」一键归零（只在调过的时候出现）。
 */
@Composable
private fun OffsetRow(
    offsetMs: Long,
    onStep: (Int) -> Unit,
    onReset: () -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(skin.surface2)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("歌词偏移", style = MaterialTheme.typography.labelLarge, color = skin.text)
                if (offsetMs != 0L) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "复原",
                        style = MaterialTheme.typography.labelMedium,
                        color = skin.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(skin.accent.copy(alpha = 0.12f))
                            .clickable { onReset() }
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                "歌词慢了往提前调，快了往推迟调；只对这首歌生效",
                style = MaterialTheme.typography.labelSmall,
                color = skin.textMuted,
                fontSize = 10.sp
            )
        }
        // − / +：0.5 秒步进，固定在行尾，不随「复原」按钮显隐而位移
        StepDot("−", skin) { onStep(-1) }
        Text(
            text = String.format("%+.1fs", offsetMs / 1000.0),
            style = MaterialTheme.typography.labelLarge,
            color = if (offsetMs == 0L) skin.textMuted else skin.accent,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .widthIn(min = 52.dp)
                .padding(horizontal = 6.dp)
        )
        StepDot("+", skin) { onStep(1) }
    }
}

/** 偏移行的 ± 小圆钮 */
@Composable
private fun StepDot(symbol: String, skin: Skin, onClick: () -> Unit) {
    Text(
        text = symbol,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = skin.text,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(skin.surface3)
            .clickable { onClick() }
            .wrapContentSize(Alignment.Center)
    )
}

/**
 * 歌词页底部的三个播放按钮（上一曲 / 播放暂停 / 下一曲）。
 * 显不显示由设置里的「歌词页播放按钮」开关控制，四种全屏模式共用。
 */
@Composable
internal fun LyricsPlayBar(
    isPlaying: Boolean,
    onPrev: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
            Icon(SonanceIcons.Prev, "上一曲", tint = skin.text, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(18.dp))
        IconButton(onClick = onPlayPause, modifier = Modifier.size(60.dp)) {
            Icon(
                if (isPlaying) SonanceIcons.Pause else SonanceIcons.Play,
                if (isPlaying) "暂停" else "播放",
                tint = skin.text,
                modifier = Modifier.size(30.dp)
            )
        }
        Spacer(Modifier.width(18.dp))
        IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
            Icon(SonanceIcons.Next, "下一曲", tint = skin.text, modifier = Modifier.size(24.dp))
        }
    }
}

/* ============================================================
 * 增强型 LRC：逐字（卡拉 OK）高亮
 * ============================================================ */

/**
 * 最后一段没有「下一段」时间时，用它当一个虚拟的结束时间来铺开扫光。
 * 真实文件里最后一段通常就是一两个字，450ms 足够自然。
 */
private const val KARAOKE_TAIL_MS = 450L

/**
 * 把播放进度变成**平滑**的毫秒位置。
 *
 * 现有进度（[positionMs]）每 500ms 才更新一次，直接拿它逐字高亮会看到
 * 「每半秒跳一批字」。这里以它当锚点：播放时用 `withFrameNanos` 按帧外推，
 * 每来一次新进度就重新对齐 —— 不是定时器，不累积漂移。
 *
 * 三个必须立即对齐的场景（不靠 500ms 轮询）：
 * - 暂停（`isPlaying = false`）：直接采用 [positionMs]，不再外推；
 * - seek / 拖进度条：位置跳变超过正常刷新步长，直接采用新值；
 * - positionMs 更新：只要跳变在正常范围内就保持单调，避免进度采样稍晚
 *   造成的零点几秒回跳。
 */
@Composable
internal fun rememberSmoothPosition(
    positionMs: Long,
    isPlaying: Boolean,
    enabled: Boolean = true,
    alignmentKey: Any? = null,
    stepMs: Long = 33L
): LongState {
    // A user-adjusted offset must realign even when it is smaller than the polling interval.
    val smooth = remember(alignmentKey) { mutableLongStateOf(positionMs) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val clampedStepMs = stepMs.coerceIn(16L, 100L)
    LaunchedEffect(positionMs, isPlaying, enabled, smooth, lifecycleOwner, clampedStepMs) {
        val prev = smooth.longValue
        val jump = positionMs - prev
        // 正常 200ms 刷新之间保持单调；点击跳行或手动 seek（即使只差几百毫秒）立即生效
        smooth.longValue = if (isPlaying && jump in -180L..320L) {
            maxOf(prev, positionMs)
        } else {
            positionMs
        }
        // 普通 LRC（整份文件都没有逐字片段）不需要逐帧推进，省掉这个循环
        if (!isPlaying || !enabled) return@LaunchedEffect
        // 节流至目标步长（默认 33ms ≈ 30fps）并绑定前台 RESUMED 生命周期：
        // - 息屏/退后台即刻 0fps 休眠；
        // - 不再以 120Hz 唤醒 Choreographer，同时保持逐字晕墨肉眼丝滑。
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var lastMs = android.os.SystemClock.uptimeMillis()
            while (true) {
                delay(clampedStepMs)
                val nowMs = android.os.SystemClock.uptimeMillis()
                smooth.longValue += (nowMs - lastMs).coerceIn(0L, 120L)
                lastMs = nowMs
            }
        }
    }
    return smooth
}

/**
 * 回调式单协程平滑播放进度源：
 * - 接收 [positionMsProvider] 而非把高频跳动的 `positionMs` 放进组合参数，彻底根除播放页/歌词页每秒 5 次
 *   整页重组与 `LaunchedEffect` 反复取消/重建协程的开销；
 * - 内部按单条长生命周期协程平滑外推并与真实进度无漂移对齐（支持手动 seek、切歌与偏移即时响应）；
 * - 绑定前台 RESUMED 生命周期：息屏或退后台即刻 0fps 休眠。
 */
@Composable
internal fun rememberSmoothPositionProvider(
    positionMsProvider: () -> Long,
    isPlaying: Boolean,
    enabled: Boolean = true,
    alignmentKey: Any? = null,
    stepMs: Long = 33L
): LongState {
    val latestProvider by rememberUpdatedState(positionMsProvider)
    val smooth = remember(alignmentKey) { mutableLongStateOf(latestProvider()) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val clampedStepMs = stepMs.coerceIn(16L, 100L)
    LaunchedEffect(isPlaying, enabled, smooth, lifecycleOwner, clampedStepMs) {
        smooth.longValue = latestProvider()
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            if (!isPlaying || !enabled) {
                snapshotFlow { latestProvider() }.collect { pos ->
                    smooth.longValue = pos
                }
            } else {
                var lastAnchor = latestProvider()
                smooth.longValue = lastAnchor
                var lastMs = android.os.SystemClock.uptimeMillis()
                while (true) {
                    delay(clampedStepMs)
                    val nowMs = android.os.SystemClock.uptimeMillis()
                    val dt = (nowMs - lastMs).coerceIn(0L, 120L)
                    lastMs = nowMs
                    var next = smooth.longValue + dt
                    val anchor = latestProvider()
                    if (anchor != lastAnchor) {
                        lastAnchor = anchor
                        val jump = anchor - next
                        next = if (jump in -180L..320L) {
                            maxOf(next, anchor)
                        } else {
                            anchor
                        }
                    }
                    smooth.longValue = next
                }
            }
        }
    }
    return smooth
}

/**
 * 按片段把一整行拆成 [AnnotatedString]，每个字按自己的时间从「未唱色」过渡到
 * 「已唱色」。同一片段里有多个字时，按字数把片段时长均分 —— 这样即使标签是
 * 整词而不是逐字，高亮也是连续扫过去的，不会整块跳。
 *
 * 过渡用 smoothstep 缓动，避免线性色带看起来像硬切。
 */
private fun buildKaraokeText(
    line: LyricLine,
    positionMs: Long,
    unsungColor: Color,
    sungColor: Color
): AnnotatedString {
    val segments = line.segments ?: return AnnotatedString(line.text)
    val builder = AnnotatedString.Builder()
    for (k in segments.indices) {
        val seg = segments[k]
        val segStart = seg.timeMs
        val segEnd = (segments.getOrNull(k + 1)?.timeMs ?: (segStart + KARAOKE_TAIL_MS))
            .coerceAtLeast(segStart + 1L)
        val text = seg.text
        if (text.isEmpty()) continue
        val count = text.length
        val span = segEnd - segStart
        for (ci in 0 until count) {
            val charStart = segStart + span * ci / count
            val charEnd = segStart + span * (ci + 1) / count
            val charSpan = charEnd - charStart
            val progress = if (charSpan <= 0L) {
                if (positionMs >= charStart) 1f else 0f
            } else {
                ((positionMs - charStart).toFloat() / charSpan).coerceIn(0f, 1f)
            }
            val eased = progress * progress * (3f - 2f * progress)
            val start = builder.length
            builder.append(text[ci])
            builder.addStyle(SpanStyle(color = lerp(unsungColor, sungColor, eased)), start, builder.length)
        }
    }
    return builder.toAnnotatedString()
}

/**
 * 零重组逐字歌词渲染器：
 * - 底层绘制未唱色文本，顶层叠加同排版已唱色文本；
 * - 仅在换行/换字号时执行 1 次文本测量并缓存 [TextLayoutResult]；
 * - 播放推进期间仅在顶层 `drawWithContent` 绘制期读取 [smoothPos]，按字符精确边界做逐行
 *   `clipRect` 像素级平滑扫色，彻底消除每秒 30 次 Compose 重组、`AnnotatedString` 分配与 `TextLayout` 重排。
 */
@Composable
internal fun KaraokeLineText(
    line: LyricLine,
    smoothPos: LongState,
    unsungColor: Color,
    sungColor: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    fontWeight: FontWeight,
    textAlign: TextAlign = TextAlign.Start,
    style: TextStyle = TextStyle.Default
) {
    val segments = line.segments
    if (segments.isNullOrEmpty()) {
        Text(
            text = line.text,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            color = sungColor,
            textAlign = textAlign,
            style = style
        )
        return
    }

    // 预计算每个字符的起止毫秒表（只在换行时算 1 次，绘制期 O(log n) 零分配查询）
    val timeline = remember(line) {
        val fullText = StringBuilder()
        val starts = ArrayList<Long>()
        val ends = ArrayList<Long>()
        for (k in segments.indices) {
            val seg = segments[k]
            val segStart = seg.timeMs
            val segEnd = (segments.getOrNull(k + 1)?.timeMs ?: (segStart + KARAOKE_TAIL_MS))
                .coerceAtLeast(segStart + 1L)
            val txt = seg.text
            if (txt.isEmpty()) continue
            val span = segEnd - segStart
            val len = txt.length
            for (ci in 0 until len) {
                fullText.append(txt[ci])
                starts.add(segStart + span * ci / len)
                ends.add((segStart + span * (ci + 1) / len).coerceAtLeast(segStart + span * ci / len + 1L))
            }
        }
        Triple(fullText.toString(), starts.toLongArray(), ends.toLongArray())
    }
    val displayText = timeline.first
    val charStarts = timeline.second
    val charEnds = timeline.third
    var layoutResult by remember(displayText, fontSize, lineHeight, fontWeight, textAlign, style) {
        mutableStateOf<TextLayoutResult?>(null)
    }

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = displayText,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            color = unsungColor,
            textAlign = textAlign,
            style = style,
            modifier = Modifier.fillMaxWidth(),
            onTextLayout = { layoutResult = it }
        )
        Text(
            text = displayText,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = fontWeight,
            color = sungColor,
            textAlign = textAlign,
            style = style,
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer()
                .drawWithContent {
                    val layout = layoutResult ?: return@drawWithContent
                    val pos = smoothPos.longValue
                    val totalChars = charStarts.size
                    if (totalChars == 0) return@drawWithContent
                    if (pos <= charStarts[0]) return@drawWithContent
                    if (pos >= charEnds[totalChars - 1]) {
                        drawContent()
                        return@drawWithContent
                    }

                    // 二分查找当前时间所落字符索引
                    var lo = 0
                    var hi = totalChars - 1
                    var curIdx = 0
                    while (lo <= hi) {
                        val mid = (lo + hi) ushr 1
                        if (charStarts[mid] <= pos) {
                            curIdx = mid
                            lo = mid + 1
                        } else {
                            hi = mid - 1
                        }
                    }

                    val charStart = charStarts[curIdx]
                    val charEnd = charEnds[curIdx]
                    val rawFrac = ((pos - charStart).toFloat() / (charEnd - charStart).coerceAtLeast(1L)).coerceIn(0f, 1f)
                    val frac = rawFrac * rawFrac * (3f - 2f * rawFrac)
                    val curLine = layout.getLineForOffset(curIdx.coerceAtMost(displayText.length - 1))

                    // 1) 当前行之前的整行直接全部揭示
                    if (curLine > 0) {
                        val prevBottom = layout.getLineBottom(curLine - 1)
                        clipRect(left = 0f, top = 0f, right = size.width, bottom = prevBottom) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    // 2) 当前行按字符精确边界平滑扫过
                    val box = layout.getBoundingBox(curIdx.coerceAtMost(displayText.length - 1))
                    val revealX = (box.left + (box.right - box.left) * frac).coerceIn(0f, size.width)
                    val lineTop = layout.getLineTop(curLine)
                    val lineBottom = layout.getLineBottom(curLine)
                    if (revealX > 0f && lineBottom > lineTop) {
                        clipRect(left = 0f, top = lineTop, right = revealX, bottom = lineBottom) {
                            this@drawWithContent.drawContent()
                        }
                    }
                }
        )
    }
}

/* ============================================================
 * 播放页主区域内的歌词（不是全屏歌词页）
 * ============================================================ */

/**
 * 播放页主区域里的歌词 —— 就是主流播放器在播放页上放歌词的那种：
 * 封面那一块直接换成歌词，多行居中，当前句高亮，随播放滚动，点一句跳到那一句。
 *
 * 与全屏歌词页共用 [LyricsRepository] 加载、共用 [SyncedLyrics] / [PlainLyrics] 渲染，
 * 所以内嵌 / 缓存 / 在线三条来源、字号设置、简繁转换都保持一致；
 * 全屏歌词页仍然保留（那里能看完整歌词、调字号、手动搜索）。
 */
@Composable
fun InlineLyrics(
    song: Song,
    positionMs: Long = 0L,
    prefs: Prefs,
    onSeek: (Long) -> Unit,
    /** 播放状态：逐字歌词据此在播放时按帧推进、暂停时立即定格 */
    isPlaying: Boolean = false,
    /** 当前页的晕染烘焙位图 —— 歌词颜色跟随全屏歌词页的调色设置时，拿它折算背景色带 */
    glowImage: ImageBitmap? = null,
    /** 紧凑模式：只渲染「上一句 / 当前句 / 下一句」三行，行距收紧、两侧字号与透明度降级 */
    compact: Boolean = false,
    /** 同步歌词行点击是否跳进度；封面内歌词只读浏览设为 false */
    seekEnabled: Boolean = true,
    /** 是否仅根据背景明暗采用亮/暗两色，不随主题色变换 */
    binaryContrast: Boolean = false,
    /** 当前句在可视容器中的纵向锚点比例（默认 0.34f；封面内嵌模式传更偏上的值避免留白过大） */
    anchorFraction: Float = LYRIC_ANCHOR_FRACTION,
    /** 覆写同步歌词的左右内边距（null 时走默认 28dp / 横屏 40dp）；外层已有水平边距时传小值避免多余折行 */
    horizontalPadding: Dp? = null,
    positionMsProvider: (() -> Long)? = null,
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val context = LocalContext.current

    var result by remember(song.id) { mutableStateOf<LyricsResult?>(null) }
    var loading by remember(song.id) { mutableStateOf(true) }

    val onlineEnabled = prefs.onlineLyricsEnabled
    val apiBase = prefs.lyricsApiBase
    val convertT2S = prefs.lyricsConvertToSimplified
    val fontSize = prefs.lyricsFontSizeSp
    val neteaseFill = prefs.neteaseFillEnabled
    val scrollHaptic by rememberLyricsScrollHaptic(prefs)
    val lyricsRev by LyricsRepository.revision.collectAsState()

    LaunchedEffect(song.id, song.uri, onlineEnabled, apiBase, convertT2S, neteaseFill, lyricsRev) {
        val peeked = LyricsRepository.peek(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            remoteSource = song.source
        )
        if (peeked != null) {
            result = peeked
            loading = false
            return@LaunchedEffect
        }
        loading = true
        // 快速上下甩切歌曲时延后发起本地 MMR / 在线歌词请求，滑过即取消
        kotlinx.coroutines.delay(280L)
        val loaded = LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = onlineEnabled,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            durationMs = song.durationMs,
            neteaseEnabled = neteaseFill,
            remoteSource = song.source,
            remoteId = song.remoteId
        )
        result = loaded
        loading = false
        com.sonance.player.playback.PlaybackService.syncLiveLyrics(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            lines = (loaded.lyrics as? Lyrics.Synced)?.lines.orEmpty()
        )
    }

    val lyrics = result?.lyrics

    // 字体大小、调色档位、手动歌词颜色都与全屏歌词页的设置统一实时联动。
    // 这里的背景是晕染层不是封面模糊，色带从晕染烘焙位图直接采样（见 [buildInlineBgProfile]），
    // 手动选色或关闭自适应时不再叠加自动调色。
    val adaptMode by rememberLyricsAdaptMode(prefs)
    val manualColorArgb by rememberLyricsTextColorArgb(prefs)
    val effectiveLyricSkin = remember(skin, manualColorArgb) {
        applyManualLyricColor(skin, manualColorArgb)
    }
    val binaryPalette = remember(binaryContrast, manualColorArgb, glowImage, effectiveLyricSkin) {
        if (binaryContrast && manualColorArgb == 0) {
            binaryLyricPaletteForBg(sampleInlineBackdropAreaColor(glowImage, effectiveLyricSkin))
        } else {
            null
        }
    }
    val bgProfile = remember(binaryContrast, manualColorArgb, glowImage, effectiveLyricSkin, adaptMode) {
        if (manualColorArgb != 0 || binaryContrast || adaptMode == LyricAdaptMode.OFF) {
            null
        } else {
            buildInlineBgProfile(glowImage, effectiveLyricSkin)
        }
    }
    // 歌词偏移同样跟全屏歌词页按歌记忆的值走。直接读 prefs（走内存缓存）：
    // positionMs 每 500ms 驱动重组，在歌词页调完关掉这里最多半秒就跟上
    val offsetMs = prefs.lyricsOffsetMs(song.title, song.artist)

    if (compact) {
        val coverLyricFontSize by rememberPlayerCoverLyricFontSp(prefs)
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (lyrics) {
                is Lyrics.Synced -> ThreeLineLyrics(
                    lyrics.lines,
                    (positionMsProvider?.invoke() ?: positionMs) - offsetMs,
                    coverLyricFontSize,
                    effectiveLyricSkin
                )
                is Lyrics.Plain -> ThreeLinePlain(lyrics.lines, coverLyricFontSize, effectiveLyricSkin)
                else -> Unit
            }
        }
        return
    }

    CompositionLocalProvider(LocalSkin provides effectiveLyricSkin) {
        Box(modifier.fillMaxSize()) {
            when {
                loading -> Text(
                    "正在读取歌词…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = binaryPalette?.inactive ?: effectiveLyricSkin.textMuted,
                    modifier = Modifier.align(Alignment.Center)
                )

                lyrics == null -> Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "这首歌还没有歌词",
                        style = MaterialTheme.typography.bodyMedium,
                        color = binaryPalette?.inactive ?: effectiveLyricSkin.textMuted
                    )
                    if (onlineEnabled) {
                        Text(
                            "打开歌词页可以按歌名搜索",
                            style = MaterialTheme.typography.labelSmall,
                            color = binaryPalette?.inactive ?: effectiveLyricSkin.textDim
                        )
                    }
                }

                lyrics is Lyrics.Synced -> SyncedLyrics(
                    lines = lyrics.lines,
                    positionMs = (positionMsProvider?.invoke() ?: positionMs) - offsetMs,
                    isPlaying = isPlaying,
                    fontSizeSp = fontSize,
                    onSeek = onSeek,
                    bgProfile = bgProfile,
                    adaptMode = adaptMode,
                    seekEnabled = seekEnabled,
                    timelineOffsetMs = offsetMs,
                    scrollHaptic = scrollHaptic,
                    binaryPalette = binaryPalette,
                    anchorFraction = anchorFraction,
                    horizontalPadding = horizontalPadding
                )

                else -> PlainLyrics((lyrics as Lyrics.Plain).lines, fontSize, bgProfile, adaptMode, binaryPalette = binaryPalette)
            }
        }
    }
}

@Composable
internal fun rememberTopBarIconSize(prefs: Prefs): MutableState<com.sonance.player.data.TopBarIconSize> {
    val size = remember(prefs) { mutableStateOf(prefs.topBarIconSize) }
    DisposableEffect(prefs) {
        size.value = prefs.topBarIconSize
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || Prefs.isTopBarIconSizeKey(key)) {
                size.value = prefs.topBarIconSize
            }
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    return size
}

@Composable
internal fun rememberPlayerCoverLyricFontSp(prefs: Prefs): MutableState<Int> {
    val sizeSp = remember(prefs) { mutableIntStateOf(prefs.playerCoverLyricFontSizeSp) }
    DisposableEffect(prefs) {
        sizeSp.intValue = prefs.playerCoverLyricFontSizeSp
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || Prefs.isPlayerCoverLyricFontKey(key)) {
                sizeSp.intValue = prefs.playerCoverLyricFontSizeSp
            }
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    return sizeSp
}

@Composable
private fun rememberLyricsScrollHaptic(prefs: Prefs): MutableState<Boolean> {
    val enabled = remember(prefs) { mutableStateOf(prefs.lyricsScrollHapticEnabled) }
    DisposableEffect(prefs) {
        enabled.value = prefs.lyricsScrollHapticEnabled
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || Prefs.isLyricsScrollHapticKey(key)) {
                enabled.value = prefs.lyricsScrollHapticEnabled
            }
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    return enabled
}

@Composable
private fun rememberLyricsAdaptMode(prefs: Prefs): MutableState<LyricAdaptMode> {
    val mode = remember(prefs) { mutableStateOf(prefs.lyricsAdaptMode) }
    DisposableEffect(prefs) {
        mode.value = prefs.lyricsAdaptMode
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || Prefs.isLyricsAdaptModeKey(key)) {
                mode.value = prefs.lyricsAdaptMode
            }
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    return mode
}

@Composable
private fun rememberLyricsTextColorArgb(prefs: Prefs): MutableState<Int> {
    val colorArgb = remember(prefs) { mutableIntStateOf(prefs.lyricsTextColorArgb) }
    DisposableEffect(prefs) {
        colorArgb.intValue = prefs.lyricsTextColorArgb
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || Prefs.isLyricsTextColorKey(key)) {
                colorArgb.intValue = prefs.lyricsTextColorArgb
            }
        }
        prefs.registerChangeListener(listener)
        onDispose { prefs.unregisterChangeListener(listener) }
    }
    return colorArgb
}

private fun applyManualLyricColor(skin: Skin, manualColorArgb: Int): Skin {
    if (manualColorArgb == 0) return skin
    val c = Color(manualColorArgb)
    return skin.copy(
        accent = c,
        text = c,
        textDim = c.copy(alpha = 0.62f),
        textMuted = c.copy(alpha = 0.42f)
    )
}

/** 紧凑三行：上一句 / 当前句 / 下一句，字号与透明度向两侧递减，行距 6dp。 */
@Composable
private fun ThreeLineLyrics(lines: List<LyricLine>, positionMs: Long, fontSizeSp: Int, skin: Skin) {
    if (lines.isEmpty()) return
    val idx = lines.indexAt(positionMs).coerceIn(0, lines.size - 1)
    val side = (fontSizeSp - 4).coerceAtLeast(11)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.getOrNull(idx - 1)?.let {
            Text(
                it.text,
                fontSize = side.sp,
                color = skin.textMuted.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
        Text(
            lines[idx].text,
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.W500,
            color = skin.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
        lines.getOrNull(idx + 1)?.let {
            Text(
                it.text,
                fontSize = side.sp,
                color = skin.textMuted.copy(alpha = 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ThreeLinePlain(lines: List<String>, fontSizeSp: Int, skin: Skin) {
    if (lines.isEmpty()) return
    val side = (fontSizeSp - 4).coerceAtLeast(11)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.take(3).forEachIndexed { i, text ->
            Text(
                text,
                fontSize = if (i == 0) fontSizeSp.sp else side.sp,
                fontWeight = if (i == 0) FontWeight.W500 else FontWeight.Normal,
                color = if (i == 0) skin.text else skin.textMuted.copy(alpha = if (i == 1) 0.55f else 0.4f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/* ============================================================
 * 带时间轴：跟随播放高亮 + 自动居中
 * ============================================================ */

/**
 * 歌词区里「当前句」停在屏幕的什么位置。
 *
 * LazyColumn 上下各留这么一块 contentPadding，`animateScrollToItem(当前句)`
 * 会把当前句推到距顶这么高的地方。这个值同时管两件事：
 *  - 首尾两句也能滚到偏中间来（上下留白）；
 *  - 每行歌词换算"自己在屏幕哪一段"时的锚点（见 [SyncedLyrics] 的 `bgProfile`）。
 */
private const val LYRIC_ANCHOR_FRACTION = 0.42f

/** 触摸后多久恢复自动跟随（毫秒）。与 FLUID / VINYL / SPATIAL 三种主题保持一致，都是 5 秒。 */
private const val LYRIC_SCROLL_HOLD_MS = 5_000L

/** 手动滚动的触觉窗口：触摸后这段时间内认为"是用户在滚"，跨行才给震动 */
private const val SCROLL_HAPTIC_WINDOW_MS = 1_500L

@Composable
internal fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: Long = 0L,
    isPlaying: Boolean,
    fontSizeSp: Int,
    onSeek: (Long) -> Unit,
    /**
     * 背景色带。给了就按每行**在屏幕上的位置**取该处的背景色，把歌词颜色调到看得清
     * （见 [lyricColor]）；不给（播放页里的歌词、律动柱那一页）就维持皮肤原本的配色。
     */
    bgProfile: BgProfile? = null,
    /**
     * 调色的档位（见 [LyricAdaptMode]）。[LyricAdaptMode.CURRENT_ONLY] 时只有当前句
     * 走色带，其余行保持皮肤原色。[bgProfile] 为 null 时这个参数不起作用。
     */
    adaptMode: LyricAdaptMode = LyricAdaptMode.ALL,
    /**
     * 是否允许用户手动上下滚动。
     *
     * 平板右侧面板是**只读展示层**：那里上下滑要留给切歌，不能被歌词列表吃掉，
     * 所以面板传 false。手机播放页保持默认 true，行为不变。
     */
    userScrollEnabled: Boolean = true,
    /**
     * 点某一行是否跳转进度。面板同样只做展示，传 false 后整行不再挂 clickable。
     */
    seekEnabled: Boolean = true,
    timelineOffsetMs: Long = 0L,
    scrollHaptic: Boolean = true,
    binaryPalette: BinaryLyricPalette? = null,
    anchorFraction: Float = LYRIC_ANCHOR_FRACTION,
    horizontalPadding: Dp? = null,
    positionMsProvider: (() -> Long)? = null
) {
    val skin = LocalSkin.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val hasSegments = remember(lines) { lines.any { it.segments != null } }
    val smoothPos = if (positionMsProvider != null) {
        rememberSmoothPositionProvider(
            positionMsProvider = positionMsProvider,
            isPlaying = isPlaying,
            enabled = hasSegments,
            alignmentKey = timelineOffsetMs
        )
    } else {
        rememberSmoothPosition(
            positionMs,
            isPlaying,
            enabled = hasSegments,
            alignmentKey = timelineOffsetMs
        )
    }
    val current by remember(lines, smoothPos) {
        androidx.compose.runtime.derivedStateOf { lines.indexAt(smoothPos.longValue) }
    }

    val scope = rememberCoroutineScope()
    var pendingSeek by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    val effectiveCurrent = pendingSeek?.let { (idx, at) ->
        if (idx != current && android.os.SystemClock.uptimeMillis() - at < 1_500L) idx else current
    } ?: current

    LaunchedEffect(current) {
        if (pendingSeek?.first == current) pendingSeek = null
    }

    val lastTouch = remember { longArrayOf(0L) }
    val returnJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val latestCurrent by rememberUpdatedState(effectiveCurrent)
    val latestScrollHaptic by rememberUpdatedState(scrollHaptic)

    // 当前行变化时滚到中间（contentPadding 让首尾也能居中），但用户正在浏览时不打扰
    LaunchedEffect(effectiveCurrent) {
        if (effectiveCurrent < 0) return@LaunchedEffect
        if (android.os.SystemClock.uptimeMillis() - lastTouch[0] < LYRIC_SCROLL_HOLD_MS) return@LaunchedEffect
        runCatching { listState.animateScrollToItem(effectiveCurrent) }
    }

    // 按需定时回位：仅在用户触摸翻阅后启动一次性 5 秒倒计时，平时 0 轮询唤醒
    fun scheduleAutoReturn() {
        returnJob[0]?.cancel()
        returnJob[0] = scope.launch {
            while (true) {
                val remain = LYRIC_SCROLL_HOLD_MS - (android.os.SystemClock.uptimeMillis() - lastTouch[0])
                if (remain > 0L) {
                    delay(remain)
                }
                if (listState.isScrollInProgress) {
                    delay(200L)
                    continue
                }
                if (android.os.SystemClock.uptimeMillis() - lastTouch[0] < LYRIC_SCROLL_HOLD_MS) continue
                if (latestCurrent >= 0) runCatching { listState.animateScrollToItem(latestCurrent) }
                break
            }
        }
    }

    // 手动滚动时每跨过一行轻震一次；自动跟随不震，否则播放时会一直嗡嗡响。
    // firstVisibleItemIndex 每变一次 ≈ 一行滚过顶部，节拍和看到的内容一致。
    LaunchedEffect(listState, userScrollEnabled) {
        if (!userScrollEnabled) return@LaunchedEffect
        var previous = listState.firstVisibleItemIndex
        snapshotFlow { listState.firstVisibleItemIndex }.collect { index ->
            if (index != previous) {
                previous = index
                if (latestScrollHaptic && android.os.SystemClock.uptimeMillis() - lastTouch[0] < SCROLL_HAPTIC_WINDOW_MS) {
                    hapticTick(context)
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // 只**观察**指针事件，不消费 —— LazyColumn 自己的滚动不受影响。
            // 用 PointerEventPass.Initial 在分发链最前面拿到，确保不会漏。
            // 面板只读（不允许手动滚动）时不需要这套"触摸后暂停自动跟随"，干脆不挂。
            .then(
                if (userScrollEnabled) {
                    Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(PointerEventPass.Initial)
                                if (e.changes.any { it.pressed }) {
                                    lastTouch[0] = android.os.SystemClock.uptimeMillis()
                                    scheduleAutoReturn()
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
    ) {
        val isLandscape = maxWidth > maxHeight * 1.15f
        val effectiveFontSizeSp = if (isLandscape) (fontSizeSp * 1.15f).roundToInt() else fontSizeSp
        val clampedAnchor = anchorFraction.coerceIn(0.18f, 0.48f)
        val effectiveAnchor = if (isLandscape) minOf(0.32f, clampedAnchor) else clampedAnchor
        val centerPad = maxHeight * effectiveAnchor

        // 「行号差 → 屏幕纵向比例」的换算：当前句停在锚点处，往上 / 往下每行移动
        // linePx（行高 + 行距 + 上下各 2dp 的 padding）。有了它，某一行歌词就能
        // 拿到**自己那一块**的背景色，只在这一块背景偏亮时才提亮自己。
        //
        // 注意：这个换算默认"当前句是居中的"（自动跟随滚动时的状态）。
        // 用户手动翻到别处时会有偏差 —— 但那种时候他正在读的也不是当前句，
        // 颜色差一点点看不出来，不值得为此挂一层逐项布局回调。
        val containerPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val lineSpacingDp = if (isLandscape) (effectiveFontSizeSp * 0.45f).dp else (fontSizeSp * 0.68f).dp
        val linePx = with(density) {
            (effectiveFontSizeSp * 1.5f).sp.toPx() + lineSpacingDp.toPx() + 4.dp.toPx()
        }
        val anchorPx = containerPx * effectiveAnchor
        val sidePad = horizontalPadding ?: if (isLandscape) 40.dp else 28.dp

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = sidePad,
                end = sidePad,
                top = centerPad,
                bottom = centerPad
            ),
            verticalArrangement = Arrangement.spacedBy(lineSpacingDp),
            userScrollEnabled = userScrollEnabled
        ) {
            itemsIndexed(lines) { index, line ->
                val isCurrent = index == effectiveCurrent
                // 有时间轴的行才可点：点了把播放进度跳到那一句。
                // 只读展示（平板面板）时不挂 clickable，避免看起来能编辑却只是翻页。
                val seekable = seekEnabled && line.timeMs >= 0
                val baseColor = when {
                    isCurrent -> skin.accent
                    index < effectiveCurrent -> skin.textMuted
                    else -> skin.textDim
                }
                val adaptActive = binaryPalette == null && bgProfile != null && shouldAdapt(isCurrent, adaptMode)
                val color = if (binaryPalette != null) {
                    if (isCurrent) binaryPalette.active else binaryPalette.inactive
                } else if (!adaptActive) {
                    baseColor
                } else {
                    lyricColor(
                        base = baseColor,
                        screenFraction = (anchorPx + (index - effectiveCurrent) * linePx) / containerPx,
                        isCurrent = isCurrent,
                        profile = bgProfile!!
                    )
                }
                val lineStyle = if (adaptActive) {
                    TextStyle(
                        shadow = Shadow(
                            color = if (bgProfile!!.lighten) Color.Black.copy(alpha = 0.55f)
                            else Color.White.copy(alpha = 0.65f),
                            offset = Offset.Zero,
                            blurRadius = 8f
                        )
                    )
                } else {
                    TextStyle.Default
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (seekable) {
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        lastTouch[0] = 0L
                                        returnJob[0]?.cancel()
                                        pendingSeek = index to android.os.SystemClock.uptimeMillis()
                                        onSeek(line.timeMs)
                                        scope.launch { runCatching { listState.animateScrollToItem(index) } }
                                    }
                            } else {
                                Modifier
                            }
                        )
                        .padding(vertical = 2.dp)
                ) {
                    val lineFontSize = (effectiveFontSizeSp + if (isCurrent) 2 else 0).sp
                    val lineLineHeight = (effectiveFontSizeSp * 1.5f).sp
                    val lineWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal
                    if (isCurrent && line.segments != null) {
                        // 增强型 LRC：当前句逐字高亮
                        KaraokeLineText(
                            line = line,
                            smoothPos = smoothPos,
                            unsungColor = color.copy(alpha = 0.38f),
                            sungColor = color,
                            fontSize = lineFontSize,
                            lineHeight = lineLineHeight,
                            fontWeight = lineWeight,
                            textAlign = TextAlign.Center,
                            style = lineStyle
                        )
                    } else {
                        Text(
                            text = line.text,
                            fontSize = lineFontSize,
                            lineHeight = lineLineHeight,
                            fontWeight = lineWeight,
                            color = color,
                            textAlign = TextAlign.Center,
                            style = lineStyle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    // 译文：网易云 tlyric 拆出来的（见 LyricLine.translation），
                    // 画在原文下方、小一号、淡一档 —— 当前句最清楚，远处几乎隐去
                    line.translation?.let { tr ->
                        Text(
                            text = tr,
                            fontSize = (fontSizeSp * 0.72f).sp,
                            lineHeight = (fontSizeSp * 0.72f * 1.4f).sp,
                            fontWeight = if (isCurrent) FontWeight.Medium else FontWeight.Normal,
                            color = color.copy(alpha = if (isCurrent) 0.85f else 0.55f),
                            textAlign = TextAlign.Center,
                            style = lineStyle,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

/* ============================================================
 * 纯文本
 * ============================================================ */

@Composable
internal fun PlainLyrics(
    lines: List<String>,
    fontSizeSp: Int,
    /** 同 [SyncedLyrics]：给了就按背景把颜色调到看得清 */
    bgProfile: BgProfile? = null,
    /**
     * 同 [SyncedLyrics]。纯文本歌词**每一行都是"非当前句"**（没有高亮句），
     * 所以 [LyricAdaptMode.CURRENT_ONLY] 在这一页等同关闭 —— 由 [shouldAdapt] 自动成立。
     */
    adaptMode: LyricAdaptMode = LyricAdaptMode.ALL,
    /** 同 [SyncedLyrics]：平板面板传 false，把上下滑留给切歌 */
    userScrollEnabled: Boolean = true,
    binaryPalette: BinaryLyricPalette? = null
) {
    val skin = LocalSkin.current

    // 纯文本歌词没有时间轴，推不出"第几行在屏幕哪一块"；行高也不齐（长句会折行），
    // 所以不能像 [SyncedLyrics] 那样用"当前句 + 行号差"算。
    // 这里直接问 LazyColumn 要它刚量出来的位置，让每一行按**自己那一块**背景取色。
    // 量不到位置的（视口高度拿不到、或刚进视口还没来得及量）退回"整页按中段取色"。
    val listState = rememberLazyListState()
    val layout = listState.layoutInfo
    val fractions = remember(layout) {
        visibleFractions(
            boxes = layout.visibleItemsInfo.map { VisibleLine(it.index, it.offset, it.size) },
            viewportHeightPx = layout.viewportSize.height
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy((fontSizeSp * 0.5f).dp),
        userScrollEnabled = userScrollEnabled
    ) {
        itemsIndexed(lines) { index, line ->
            val adaptActive = binaryPalette == null && bgProfile != null && shouldAdapt(isCurrent = false, mode = adaptMode)
            val color = if (binaryPalette != null) {
                binaryPalette.inactive
            } else if (!adaptActive) {
                skin.textDim
            } else {
                lyricColor(skin.textDim, fractions[index] ?: 0.5f, false, bgProfile!!)
            }
            val lineStyle = if (adaptActive) {
                TextStyle(
                    shadow = Shadow(
                        color = if (bgProfile!!.lighten) Color.Black.copy(alpha = 0.55f)
                        else Color.White.copy(alpha = 0.65f),
                        offset = Offset.Zero,
                        blurRadius = 8f
                    )
                )
            } else {
                TextStyle.Default
            }
            Text(
                text = line,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * 1.5f).sp,
                color = color,
                textAlign = TextAlign.Center,
                style = lineStyle,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/* ============================================================
 * 平板右侧面板：只读歌词层
 * ============================================================ */

/**
 * 右侧面板的歌词层。
 *
 * 解析和渲染与手机播放页完全同一套（[LyricsRepository] + [SyncedLyrics]，
 * 含增强型 LRC 的逐字高亮），但**没有任何设置入口**：没有搜索 / 外观 / 字号 /
 * 对齐 / 偏移入口，也不允许手动滚动或点行 seek —— 面板里上下滑永远留给切歌。
 *
 * 字号跟随全局设置，但夹在 13~22sp：右侧面板只有 300 多 dp 宽，再大就会一行
 * 只剩一两个字。文字本身按 `fillMaxWidth` 换行居中，不会横向溢出。
 */
@Composable
fun PanelLyrics(
    song: Song,
    positionMs: Long,
    prefs: Prefs,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val skin = LocalSkin.current
    val context = LocalContext.current

    var result by remember(song.id) { mutableStateOf<LyricsResult?>(null) }
    var loading by remember(song.id) { mutableStateOf(true) }

    // 这些是**全局设置**（手机设置页里的开关），面板只读，只按它去取歌词，不提供入口
    val onlineEnabled = prefs.onlineLyricsEnabled
    val apiBase = prefs.lyricsApiBase
    val neteaseFill = prefs.neteaseFillEnabled
    val convertT2S = prefs.lyricsConvertToSimplified
    val lyricsRev by LyricsRepository.revision.collectAsState()

    LaunchedEffect(song.id, song.uri, onlineEnabled, apiBase, convertT2S, neteaseFill, lyricsRev) {
        val peeked = LyricsRepository.peek(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            remoteSource = song.source
        )
        if (peeked != null) {
            result = peeked
            loading = false
            com.sonance.player.playback.PlaybackService.syncLiveLyrics(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                lines = (peeked.lyrics as? Lyrics.Synced)?.lines.orEmpty()
            )
            return@LaunchedEffect
        }
        loading = true
        // 快速上下甩切歌曲时延后发起本地 MMR / 在线歌词请求，滑过即取消
        kotlinx.coroutines.delay(280L)
        val loaded = LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = onlineEnabled,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            durationMs = song.durationMs,
            neteaseEnabled = neteaseFill,
            remoteSource = song.source,
            remoteId = song.remoteId
        )
        result = loaded
        loading = false
        com.sonance.player.playback.PlaybackService.syncLiveLyrics(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            lines = (loaded.lyrics as? Lyrics.Synced)?.lines.orEmpty()
        )
    }

    val lyrics = result?.lyrics
    // 偏移是手机歌词页里按歌记忆的设置；面板不改它，只跟着它走，保证两边同一时间轴
    val offsetMs = prefs.lyricsOffsetMs(song.title, song.artist)
    val fontSizeSp = prefs.lyricsFontSizeSp.coerceIn(13, 22)

    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            loading -> Text(
                "正在读取歌词…",
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted
            )

            lyrics == null -> Text(
                "这首歌没有歌词",
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted
            )

            lyrics is Lyrics.Synced -> SyncedLyrics(
                lines = lyrics.lines,
                positionMs = positionMs - offsetMs,
                isPlaying = isPlaying,
                fontSizeSp = fontSizeSp,
                onSeek = onSeek,
                userScrollEnabled = true,
                seekEnabled = true
            )

            else -> PlainLyrics(
                lines = (lyrics as Lyrics.Plain).lines,
                fontSizeSp = fontSizeSp,
                userScrollEnabled = true
            )
        }
    }
}

/* ============================================================
 * 没有歌词
 * ============================================================ */

@Composable
private fun EmptyLyrics(song: Song, onlineEnabled: Boolean, onManualSearch: () -> Unit) {
    val skin = LocalSkin.current
    val context = LocalContext.current

    Box(
        Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(skin.surface2)
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                androidx.compose.material3.Icon(
                    imageVector = SonanceIcons.Music,
                    contentDescription = null,
                    tint = skin.textMuted,
                    modifier = Modifier.size(30.dp)
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                if (onlineEnabled) "本地和在线都没找到歌词" else "这首歌没有内嵌歌词",
                style = MaterialTheme.typography.titleMedium,
                color = skin.text,
                textAlign = TextAlign.Center
            )
            val needAllFilesForSidecar = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
                song.isLocal &&
                !com.sonance.player.data.SidecarAssetResolver.hasAllFilesAccess()
            Text(
                if (onlineEnabled) {
                    "已尝试：① 文件内嵌与同文件夹歌词\n" +
                        "② 在线歌词接口（LrcAPI）\n" +
                        if (needAllFilesForSidecar) "同文件夹 .lrc 歌词需开启「所有文件访问」权限才能读取。" else "歌名/歌手标签不准的话，可以手动填一次。"
                } else {
                    "支持直接读取音频内嵌歌词及同文件夹下的同名 .lrc 歌词。\n" +
                        if (needAllFilesForSidecar) {
                            "Android 11+ 读取同文件夹 .lrc 需开启「所有文件访问」权限，授权后即自动匹配。"
                        } else {
                            "纯本地解析，不联网、不上传。想要联网补歌词，可到「设置 → 歌词」打开在线歌词。"
                        }
                },
                style = MaterialTheme.typography.bodySmall,
                color = skin.textMuted,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PillButton(
                    label = if (onlineEnabled) "搜索 / 导入歌词" else "导入歌词",
                    onClick = onManualSearch
                )
                PillButton(
                    label = "清除本首缓存",
                    onClick = {
                        val base = Prefs(context).lyricsApiBase
                        LyricsRepository.forget(context, song.title, song.artist, base)
                    },
                    filled = false
                )
            }
            if (needAllFilesForSidecar) {
                PillButton(
                    label = "授权读取同文件夹歌词",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                com.sonance.player.data.SidecarAssetResolver.createAllFilesAccessIntent(context)
                            )
                        }
                    },
                    filled = false
                )
            }
        }
    }
}

/* ============================================================
 * 手动搜索对话框
 * ============================================================ */

/** 生成可直接粘贴给 AI 的 LRC 歌词生成提示词（带歌名、歌手与时长约束）。 */
internal fun buildAiLrcPrompt(
    title: String,
    artist: String,
    durationMs: Long = 0L
): String = buildString {
    val cleanTitle = title.trim().ifBlank { "未知歌曲" }
    val cleanArtist = artist.trim()
    appendLine("请帮我为下面这首歌曲生成标准 LRC 格式（含准确或合理节奏时间轴）的歌词：")
    appendLine("- 歌曲名称：$cleanTitle")
    if (cleanArtist.isNotBlank()) appendLine("- 歌手/艺术家：$cleanArtist")
    if (durationMs > 0L) appendLine("- 歌曲总时长：${formatDuration(durationMs)}")
    appendLine()
    appendLine("格式要求（非常重要，请严格遵守）：")
    appendLine("1. 时间轴：必须使用标准 LRC 时间标签 `[mm:ss.xx]`（例如 `[00:11.20]`），所有时间轴严格递增，且最后一句时间不超过歌曲总时长。")
    val arTag = if (cleanArtist.isNotBlank()) "、`[ar:$cleanArtist]`" else ""
    appendLine("2. 元数据：可在开头包含 `[ti:$cleanTitle]`$arTag，每行只放一句歌词。")
    appendLine("3. 双语歌词规范（若为外文歌曲需要翻译）：原文和翻译必须放在同一行，中文翻译前面绝对不要单独换行或再加 `[mm:ss.xx]` 时间标签；原文与译文之间只留一个空格，不要加破折号（-）、斜杠（/）或竖线（|）等分隔符。")
    appendLine("4. 标点符号：歌词及中文翻译的句尾绝对不要加句号或逗号。")
    appendLine("5. 输出纯净度：不要输出任何解释说明、标题或 Markdown 代码块，只直接输出纯 LRC 文本内容，方便我一键复制粘贴导入播放器。")
    appendLine()
    appendLine("标准双语 LRC 示例格式如下：")
    appendLine("[00:11.20]When I was young I'd listen to the radio 当我年少时，我会聆听收音机")
    appendLine("[00:18.50]Waiting for my favorite songs 等待我最爱的歌曲")
    appendLine("[00:25.80]When they played I'd sing along 当它们播放时，我会跟着一起唱")
    appendLine("[00:32.60]It made me smile 那让我微笑")
    appendLine("[00:39.50]But it's just like yesterday 但这一切恍如昨日")
}.trimEnd()

private enum class LyricsDialogMode { MANAGE, PASTE, EDIT }

@Composable
private fun LyricsSearchPanel(
    initialTitle: String,
    initialArtist: String,
    onlineEnabled: Boolean,
    hasLyrics: Boolean,
    initialLyricsRaw: String? = null,
    lyricsSource: LyricsSource? = null,
    durationMs: Long = 0L,
    onDismiss: () -> Unit,
    onSearchCandidates: suspend (title: String, artist: String) -> List<com.sonance.player.data.LyricsCandidate>,
    onFetchCandidate: suspend (com.sonance.player.data.LyricsCandidate) -> String?,
    onApplyCandidate: suspend (com.sonance.player.data.LyricsCandidate, String) -> Boolean,
    onImportFile: () -> Unit,
    onImportText: (rawText: String) -> Unit,
    onSaveEditedLyrics: (rawText: String) -> Unit,
    onDeleteLyrics: () -> Unit
) {
    val skin = LocalSkin.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf(initialTitle) }
    var artist by remember { mutableStateOf(initialArtist) }
    var mode by remember { mutableStateOf(LyricsDialogMode.MANAGE) }
    var pasteText by remember { mutableStateOf("") }
    var editText by remember(initialLyricsRaw) { mutableStateOf(initialLyricsRaw.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var copiedLyrics by remember { mutableStateOf(false) }

    var searchingCandidates by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<com.sonance.player.data.LyricsCandidate>>(emptyList()) }
    var candidateError by remember { mutableStateOf<String?>(null) }
    var previewMap by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loadingCandidateId by remember { mutableStateOf<String?>(null) }
    var expandedCandidateId by remember { mutableStateOf<String?>(null) }

    fun triggerCandidateSearch() {
        val qTitle = title.trim()
        val qArtist = artist.trim()
        if (qTitle.isBlank() || searchingCandidates) return
        searchingCandidates = true
        candidateError = null
        expandedCandidateId = null
        scope.launch {
            val found = runCatching { onSearchCandidates(qTitle, qArtist) }.getOrDefault(emptyList())
            candidates = found
            val preloaded = found.mapNotNull { c -> c.preloadedRaw?.let { c.id to it } }.toMap()
            if (preloaded.isNotEmpty()) {
                previewMap = previewMap + preloaded
            }
            searchingCandidates = false
            if (found.isEmpty()) {
                candidateError = "未找到「$qTitle${if (qArtist.isNotBlank()) " - $qArtist" else ""}」的在线歌词版本，可修改歌名/歌手重试"
            }
        }
    }

    LaunchedEffect(copiedLyrics) {
        if (!copiedLyrics) return@LaunchedEffect
        delay(1_200L)
        copiedLyrics = false
    }

    val sourceLabel = when (lyricsSource) {
        LyricsSource.EMBEDDED -> "本地内嵌 / 同目录歌词"
        LyricsSource.ONLINE -> "已下载（在线缓存）"
        LyricsSource.IMPORTED -> "本地导入 / 已编辑"
        null -> "暂无歌词"
    }

    BackHandler(enabled = true) {
        if (mode == LyricsDialogMode.MANAGE) onDismiss() else mode = LyricsDialogMode.MANAGE
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // 顶部紧凑标题栏（与外观浮层卡片风格保持一致）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (mode != LyricsDialogMode.MANAGE) {
                IconAction(
                    icon = SonanceIcons.ArrowLeft,
                    contentDescription = "返回",
                    onClick = { mode = LyricsDialogMode.MANAGE },
                    iconSize = 18.dp,
                    tint = skin.text
                )
                Spacer(Modifier.width(4.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = when (mode) {
                        LyricsDialogMode.MANAGE -> "搜索与管理歌词"
                        LyricsDialogMode.PASTE -> "粘贴导入歌词"
                        LyricsDialogMode.EDIT -> "查看与编辑歌词"
                    },
                    style = MaterialTheme.typography.titleSmall.let { st ->
                        if (skin.inkTheme) st.copy(fontFamily = FontFamily.Serif) else st
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = skin.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${initialTitle.ifBlank { "未知歌曲" }} · $sourceLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = skin.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            when (mode) {
                LyricsDialogMode.MANAGE -> {
                    if (onlineEnabled) {
                        PillButton(
                            label = if (searchingCandidates) "搜索中…" else "搜索",
                            onClick = { triggerCandidateSearch() }
                        )
                    }
                }
                LyricsDialogMode.PASTE -> {
                    PillButton(
                        label = "确认导入",
                        onClick = {
                            if (pasteText.isNotBlank()) onImportText(pasteText)
                        }
                    )
                }
                LyricsDialogMode.EDIT -> {
                    PillButton(
                        label = "保存",
                        onClick = {
                            if (editText.isNotBlank()) onSaveEditedLyrics(editText)
                        }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(skin.border)
        )

        when (mode) {
            LyricsDialogMode.PASTE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "粘贴 LRC（带 [mm:ss.xx] 时间轴）或纯文本歌词，导入后立即覆盖当前显示。",
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.textMuted
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 190.dp, max = 300.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(skin.surface2)
                            .border(0.8.dp, skin.border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (pasteText.isEmpty()) {
                            Text(
                                "[00:12.34] 在此粘贴歌词内容…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = skin.textDim
                            )
                        }
                        BasicTextField(
                            value = pasteText,
                            onValueChange = { pasteText = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = skin.text,
                                fontFamily = FontFamily.Monospace
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(skin.accent),
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            }

            LyricsDialogMode.EDIT -> {
                val lineCount = remember(editText) {
                    if (editText.isBlank()) 0 else editText.lines().size
                }
                val hasTimestamps = remember(editText) {
                    editText.contains(Regex("""\[\d{1,2}:\d{2}"""))
                }
                val isModified = editText != initialLyricsRaw.orEmpty()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (lineCount == 0) {
                                "当前内容为空，可直接输入 LRC 或纯文本歌词"
                            } else {
                                "共 $lineCount 行 · ${if (hasTimestamps) "含时间轴" else "纯文本"}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = skin.textMuted,
                            modifier = Modifier.weight(1f)
                        )
                        DialogActionChip(
                            label = if (copiedLyrics) "已复制 ✓" else "复制全部",
                            onClick = {
                                if (editText.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(editText))
                                    copiedLyrics = true
                                }
                            },
                            highlighted = copiedLyrics,
                            skin = skin
                        )
                        if (isModified) {
                            DialogActionChip(
                                label = "还原",
                                onClick = { editText = initialLyricsRaw.orEmpty() },
                                skin = skin
                            )
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 210.dp, max = 320.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(skin.surface2)
                            .border(0.8.dp, skin.border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        if (editText.isEmpty()) {
                            Text(
                                "[00:00.00] 在此查看或编辑歌词（支持 LRC 时间轴或纯文本）…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = skin.textDim
                            )
                        }
                        BasicTextField(
                            value = editText,
                            onValueChange = { editText = it },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = skin.text,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 22.sp
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(skin.accent),
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        )
                    }

                    Text(
                        "保存后将作为自定义歌词优先展示，不影响原始音频文件。",
                        style = MaterialTheme.typography.labelSmall,
                        color = skin.textDim
                    )
                }
            }

            LyricsDialogMode.MANAGE -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (onlineEnabled) {
                            "默认填的是当前歌曲的标签信息。可修改歌名/歌手重新搜索，或直接查看、编辑与导入本地歌词。"
                        } else {
                            "当前未开启在线歌词（可在「设置 → 歌词」开启），可在此直接查看、编辑已加载的歌词或导入外部 .lrc / .ttml 文件。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = skin.textMuted
                    )

                    // 在线搜索卡片
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(skin.surface2)
                            .border(0.8.dp, skin.border, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            "在线搜索条件",
                            style = MaterialTheme.typography.labelMedium,
                            color = skin.text
                        )
                        LabeledField(
                            label = "歌曲名",
                            value = title,
                            onValueChange = { title = it },
                            skin = skin
                        )
                        LabeledField(
                            label = "歌手",
                            value = artist,
                            onValueChange = { artist = it },
                            skin = skin
                        )
                    }

                    // 多版本歌词候选列表（与封面搜索类似，可预览并挑选最匹配版本）
                    if (searchingCandidates || candidateError != null || candidates.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(skin.surface2)
                                .border(0.8.dp, skin.border, RoundedCornerShape(12.dp))
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                searchingCandidates -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            color = skin.accent,
                                            trackColor = skin.surface3,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            "正在从多平台搜索歌词版本…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = skin.textDim
                                        )
                                    }
                                }
                                candidateError != null -> {
                                    Text(
                                        candidateError!!,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = skin.danger
                                    )
                                }
                                candidates.isNotEmpty() -> {
                                    Text(
                                        "找到 ${candidates.size} 个版本 · 可先预览再应用",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = skin.text
                                    )
                                    candidates.forEach { c ->
                                        val isExpanded = expandedCandidateId == c.id
                                        val isBusy = loadingCandidateId == c.id
                                        val previewText = previewMap[c.id]
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(skin.surface)
                                                .border(
                                                    width = if (isExpanded) 1.dp else 0.6.dp,
                                                    color = if (isExpanded) skin.accent else skin.border,
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .padding(horizontal = 10.dp, vertical = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        Text(
                                                            text = c.title.ifBlank { "未知曲目" },
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = skin.text,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        Text(
                                                            text = c.sourceLabel,
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = skin.accent,
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(4.dp))
                                                                .background(skin.accent.copy(alpha = 0.14f))
                                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                    val meta = buildString {
                                                        append(c.artist.ifBlank { "未知歌手" })
                                                        if (c.album.isNotBlank()) append(" · ").append(c.album)
                                                        if (c.durationMs > 0L) {
                                                            val totalSec = (c.durationMs / 1000L).toInt()
                                                            append(" · %d:%02d".format(totalSec / 60, totalSec % 60))
                                                        }
                                                    }
                                                    Text(
                                                        text = meta,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = skin.textMuted,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                DialogActionChip(
                                                    label = if (isExpanded) "收起" else "预览",
                                                    onClick = {
                                                        if (isExpanded) {
                                                            expandedCandidateId = null
                                                        } else if (previewText != null) {
                                                            expandedCandidateId = c.id
                                                        } else if (loadingCandidateId == null) {
                                                            loadingCandidateId = c.id
                                                            scope.launch {
                                                                val fetched = runCatching { onFetchCandidate(c) }.getOrNull()
                                                                loadingCandidateId = null
                                                                if (fetched != null) {
                                                                    previewMap = previewMap + (c.id to fetched)
                                                                    expandedCandidateId = c.id
                                                                } else {
                                                                    candidateError = "「${c.title} · ${c.sourceLabel}」暂无歌词内容"
                                                                }
                                                            }
                                                        }
                                                    },
                                                    highlighted = isExpanded,
                                                    skin = skin
                                                )
                                                DialogActionChip(
                                                    label = if (isBusy) "…" else "应用",
                                                    onClick = {
                                                        if (loadingCandidateId != null) return@DialogActionChip
                                                        loadingCandidateId = c.id
                                                        scope.launch {
                                                            val raw = previewText ?: runCatching { onFetchCandidate(c) }.getOrNull()
                                                            if (raw != null) {
                                                                previewMap = previewMap + (c.id to raw)
                                                                val ok = onApplyCandidate(c, raw)
                                                                if (!ok) {
                                                                    candidateError = "「${c.title} · ${c.sourceLabel}」歌词解析失败，请试其他版本"
                                                                }
                                                            } else {
                                                                candidateError = "「${c.title} · ${c.sourceLabel}」暂无歌词内容"
                                                            }
                                                            loadingCandidateId = null
                                                        }
                                                    },
                                                    highlighted = true,
                                                    skin = skin
                                                )
                                            }
                                            if (isExpanded && previewText != null) {
                                                val snippet = remember(previewText) {
                                                    previewText
                                                        .lineSequence()
                                                        .map { it.replace(Regex("""\[[^\]]*]"""), "").replace(Regex("""<[^>]*>"""), "").trim() }
                                                        .filter { it.isNotEmpty() }
                                                        .take(8)
                                                        .joinToString("\n")
                                                        .ifBlank { previewText.take(240) }
                                                }
                                                Text(
                                                    text = snippet,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = skin.textDim,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(skin.surface2)
                                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 本地与已下载歌词管理
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(skin.surface2)
                            .border(0.8.dp, skin.border, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Text(
                            "歌词查看、编辑与导入",
                            style = MaterialTheme.typography.labelMedium,
                            color = skin.text
                        )
                        DialogActionChip(
                            label = if (!initialLyricsRaw.isNullOrBlank()) {
                                "查看与编辑当前歌词（$sourceLabel）"
                            } else {
                                "新建 / 编写歌词"
                            },
                            onClick = {
                                editText = initialLyricsRaw.orEmpty()
                                mode = LyricsDialogMode.EDIT
                            },
                            highlighted = !initialLyricsRaw.isNullOrBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            skin = skin
                        )

                        var aiPromptCopied by remember { mutableStateOf(false) }
                        LaunchedEffect(aiPromptCopied) {
                            if (!aiPromptCopied) return@LaunchedEffect
                            delay(1_200L)
                            aiPromptCopied = false
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DialogActionChip(
                                label = "导入文件",
                                onClick = onImportFile,
                                modifier = Modifier.weight(1f),
                                skin = skin
                            )
                            DialogActionChip(
                                label = "粘贴文本",
                                onClick = { mode = LyricsDialogMode.PASTE },
                                modifier = Modifier.weight(1f),
                                skin = skin
                            )
                        }
                        DialogActionChip(
                            label = if (aiPromptCopied) "已复制 AI 生成词提示词 ✓" else "一键复制 AI 提示词（生成 LRC）",
                            onClick = {
                                clipboard.setText(
                                    AnnotatedString(
                                        buildAiLrcPrompt(
                                            title = title.trim().ifBlank { initialTitle },
                                            artist = artist.trim().ifBlank { initialArtist },
                                            durationMs = durationMs
                                        )
                                    )
                                )
                                aiPromptCopied = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            highlighted = aiPromptCopied,
                            skin = skin
                        )
                        if (hasLyrics) {
                            DialogActionChip(
                                label = if (confirmDelete) "再点一次确认删除当前歌词" else "删除当前歌词",
                                onClick = {
                                    if (confirmDelete) onDeleteLyrics() else confirmDelete = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                destructive = true,
                                highlighted = confirmDelete,
                                skin = skin
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogActionChip(
    label: String,
    onClick: () -> Unit,
    skin: Skin,
    modifier: Modifier = Modifier,
    destructive: Boolean = false,
    highlighted: Boolean = false
) {
    val bg = when {
        highlighted && destructive -> skin.accent.copy(alpha = 0.22f)
        destructive -> skin.surface.copy(alpha = 0.85f)
        else -> skin.surface
    }
    val fg = when {
        highlighted && destructive -> skin.accent
        destructive -> skin.textMuted
        else -> skin.text
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(
                width = 0.8.dp,
                color = if (highlighted) skin.accent else skin.border,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    skin: Skin
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = skin.textMuted)
        Spacer(Modifier.height(4.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(skin.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = skin.text),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(skin.accent),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/* ============================================================
 * 律动柱页面：歌名上方那条「单行歌词」
 * ============================================================ */

/**
 * 律动柱页面里、歌名正上方那条**单行歌词**（用户要求单行）。
 *
 * 只填掉歌名上方本来就空着的那条带子：显示**当前句**，
 * 不滚、不点、**不吃任何手势** —— 律动柱那一页的左右滑动要留给"切层"。
 *
 * 只认**带时间轴**的歌词（[Lyrics.Synced]）。纯文本歌词没有时间信息，
 * 摆在这儿就是一段和播放无关的静态文字，所以宁可不显示（那块本来就是空的，
 * 不显示不会留下占位文字或空格）。取词链路和歌词页完全共用（本地内嵌 →
 * 本地缓存 → 在线 / 网易云），设置里的字号、简繁转换在这里一样生效。
 *
 * @param fontSizeSp 已经算好的字号（比歌词页小几号，免得压到律动柱主体）
 */
@Composable
fun LyricStrip(
    song: Song,
    positionMs: Long = 0L,
    prefs: Prefs,
    fontSizeSp: Int,
    positionMsProvider: (() -> Long)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var lines by remember(song.id) { mutableStateOf<List<LyricLine>?>(null) }

    val onlineEnabled = prefs.onlineLyricsEnabled
    val apiBase = prefs.lyricsApiBase
    val convertT2S = prefs.lyricsConvertToSimplified
    val neteaseFill = prefs.neteaseFillEnabled
    val lyricsRev by LyricsRepository.revision.collectAsState()

    LaunchedEffect(song.id, song.uri, onlineEnabled, apiBase, convertT2S, neteaseFill, lyricsRev) {
        val peeked = LyricsRepository.peek(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            remoteSource = song.source
        )
        if (peeked != null) {
            val synced = (peeked.lyrics as? Lyrics.Synced)?.lines
            lines = synced
            com.sonance.player.playback.PlaybackService.syncLiveLyrics(
                songId = song.id,
                title = song.title,
                artist = song.artist,
                lines = synced.orEmpty()
            )
            return@LaunchedEffect
        }
        lines = null
        // 快速上下甩切歌曲时延后发起本地 MMR / 在线歌词请求，滑过即取消，避免 GC 与 UI 线程抖动
        kotlinx.coroutines.delay(280L)
        val loaded = LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = onlineEnabled,
            apiBase = apiBase,
            convertToSimplified = convertT2S,
            durationMs = song.durationMs,
            neteaseEnabled = neteaseFill,
            remoteSource = song.source,
            remoteId = song.remoteId
        )
        val synced = (loaded?.lyrics as? Lyrics.Synced)?.lines
        lines = synced
        com.sonance.player.playback.PlaybackService.syncLiveLyrics(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            lines = synced.orEmpty()
        )
    }

    // 还没取到 / 不是同步歌词 / 当前还在前奏（indexAt 返回 -1）→ 什么都不画。
    // 三种情况都返回而不是显示占位文字：那块地方是律动柱的留白，
    // 写"正在读取歌词…"这类字反而比空着更吵。
    val all = lines ?: return
    val livePos = positionMsProvider?.invoke() ?: positionMs
    val current = remember(livePos, all) { all.indexAt(livePos) }
    if (current < 0) return

    val skin = LocalSkin.current
    Text(
        text = all[current].text,
        fontSize = fontSizeSp.sp,
        // 行高写死且比字号大一截：句子切换时高度不变，整条不抖
        lineHeight = (fontSizeSp * 1.45f).sp,
        fontWeight = FontWeight.SemiBold,
        color = skin.accent,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.fillMaxWidth()
    )
}

private data class CoverLyricUiState(
    val key: Long,
    val currentText: String,
    val isCurrentActive: Boolean,
    val nextText: String
)

private val CoverLyricEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * 封面下方的两行歌词：第一行是当前句，第二行是即将到来的下一句。
 *
 * 与 [InlineLyrics] 的区别：这里不接管封面、脱离主文档流居中悬浮在封面与歌名之间，
 * 靠字号、字重与透明度区分当前句与下一句，两行协同平滑推入切换。
 * 数据加载走同一个 [LyricsRepository]，所以手动导入、在线补全、繁转简都与全屏歌词一致。
 */
@Composable
fun CoverInlineLyrics(
    song: Song,
    positionMs: Long = 0L,
    prefs: Prefs,
    onClick: (() -> Unit)? = null,
    backdropColor: Color? = null,
    positionMsProvider: (() -> Long)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val skin = LocalSkin.current
    val adaptMode by rememberLyricsAdaptMode(prefs)
    val manualColorArgb by rememberLyricsTextColorArgb(prefs)
    val binaryPalette = remember(backdropColor, skin, adaptMode, manualColorArgb) {
        val effectiveSkin = applyManualLyricColor(skin, manualColorArgb)
        if (manualColorArgb != 0 || backdropColor == null || adaptMode == LyricAdaptMode.OFF) {
            BinaryLyricPalette(
                active = effectiveSkin.accent,
                inactive = effectiveSkin.textDim
            )
        } else {
            val lighten = pickLighten(
                listOf(effectiveSkin.textDim, effectiveSkin.accent),
                listOf(backdropColor),
                TARGET_OTHER
            )
            BinaryLyricPalette(
                active = if (shouldAdapt(true, adaptMode)) {
                    ensureReadable(effectiveSkin.accent, backdropColor, TARGET_CURRENT, lighten)
                } else {
                    effectiveSkin.accent
                },
                inactive = if (shouldAdapt(false, adaptMode)) {
                    ensureReadable(effectiveSkin.textDim, backdropColor, TARGET_OTHER, lighten)
                } else {
                    effectiveSkin.textDim
                }
            )
        }
    }
    var result by remember(song.id) { mutableStateOf<LyricsResult?>(null) }
    var loaded by remember(song.id) { mutableStateOf(false) }
    val lyricsRev by LyricsRepository.revision.collectAsState()

    LaunchedEffect(song.id, song.uri, prefs.onlineLyricsEnabled, prefs.lyricsApiBase,
        prefs.lyricsConvertToSimplified, prefs.neteaseFillEnabled, lyricsRev) {
        val peeked = LyricsRepository.peek(
            songId = song.id,
            title = song.title,
            artist = song.artist,
            apiBase = prefs.lyricsApiBase,
            convertToSimplified = prefs.lyricsConvertToSimplified,
            remoteSource = song.source
        )
        if (peeked != null) {
            result = peeked
            loaded = true
            return@LaunchedEffect
        }
        // 快速上下甩切歌曲时延后发起本地 MMR / 在线歌词请求，滑过即取消，避免 GC 与 UI 线程抖动
        kotlinx.coroutines.delay(280L)
        val loadedResult = LyricsRepository.load(
            context = context,
            songId = song.id,
            uri = song.uri,
            title = song.title,
            artist = song.artist,
            album = song.album,
            onlineEnabled = prefs.onlineLyricsEnabled,
            apiBase = prefs.lyricsApiBase,
            convertToSimplified = prefs.lyricsConvertToSimplified,
            durationMs = song.durationMs,
            neteaseEnabled = prefs.neteaseFillEnabled,
            remoteSource = song.source,
            remoteId = song.remoteId
        )
        result = loadedResult
        loaded = true
    }

    val offsetMs = prefs.lyricsOffsetMs(song.title, song.artist)
    val lyrics = result?.lyrics
    val syncedLines = (lyrics as? Lyrics.Synced)?.lines?.filter { it.text.isNotBlank() }.orEmpty()
    val plainLines = (lyrics as? Lyrics.Plain)?.lines?.filter { it.isNotBlank() }.orEmpty()

    // 无背景、无边框，通透漂浮在封面与歌名之间；整体垂直居中，切句两行协同平滑滚动
    Box(
        modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clipToBounds(),
        contentAlignment = Alignment.Center
    ) {
        when {
            syncedLines.isNotEmpty() -> {
                val effectivePosMs = (positionMsProvider?.invoke() ?: positionMs) - offsetMs
                val currentIndex = syncedLines.indexAt(effectivePosMs)
                val current = syncedLines.getOrNull(currentIndex)
                val next = if (currentIndex >= 0) syncedLines.getOrNull(currentIndex + 1) else syncedLines.firstOrNull()
                val targetUi = CoverLyricUiState(
                    key = current?.timeMs ?: -1L,
                    currentText = current?.text ?: "♪",
                    isCurrentActive = current != null,
                    nextText = next?.text ?: "· · ·"
                )
                AnimatedContent(
                    targetState = targetUi,
                    contentKey = { it.key },
                    transitionSpec = {
                        val forward = targetState.key >= initialState.key
                        val enter = fadeIn(
                            tween(durationMillis = 320, delayMillis = 40, easing = LinearOutSlowInEasing)
                        ) + slideInVertically(
                            tween(durationMillis = 380, easing = CoverLyricEase)
                        ) { h ->
                            val offset = (h * 0.42f).toInt().coerceAtLeast(1)
                            if (forward) offset else -offset
                        }
                        val exit = fadeOut(
                            tween(durationMillis = 220, easing = LinearOutSlowInEasing)
                        ) + slideOutVertically(
                            tween(durationMillis = 300, easing = CoverLyricEase)
                        ) { h ->
                            val offset = (h * 0.42f).toInt().coerceAtLeast(1)
                            if (forward) -offset else offset
                        }
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    contentAlignment = Alignment.Center,
                    label = "coverLyricPair"
                ) { state ->
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = state.currentText,
                            fontSize = 17.sp,
                            lineHeight = 23.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.isCurrentActive) {
                                binaryPalette.active
                            } else {
                                binaryPalette.inactive
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = state.nextText,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Normal,
                            color = binaryPalette.inactive,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            plainLines.isNotEmpty() -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = plainLines[0],
                        fontSize = 17.sp,
                        lineHeight = 23.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = binaryPalette.active,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = plainLines.getOrNull(1) ?: "纯文本歌词",
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Normal,
                        color = binaryPalette.inactive,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            else -> {
                Text(
                    text = if (loaded) "暂无歌词" else "···",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = binaryPalette.inactive,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
