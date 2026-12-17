package com.sonance.player.data

import android.net.Uri
import androidx.compose.runtime.Immutable

/**
 * 一首本地歌曲。
 *
 * 标 [Immutable] 是性能关键：`uri` 是外部类型（Compose 推断为 unstable），
 * 不标的话 `Song` 会被判成 unstable，`SongRow` 等列表项的参数比较退化为引用相等，
 * 列表滚动 / 重组时开销明显上升。这个类所有字段都是 val，标 Immutable 是成立的。
 */
@Immutable
data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val durationMs: Long,
    val uri: Uri,
    val folderPath: String,
    val folderName: String,
    val displayName: String,
    val sizeBytes: Long,
    val dateAddedSec: Long,
    val track: Int,
    /**
     * 音源标识。[LOCAL_SOURCE] 是本地文件；其余是在线音源（见 [OnlineSource.id]）。
     *
     * 给默认值是为了**零回归**：本地歌的所有构造点、JSON 编解码、排序分组
     * 全都不用改，行为和以前一模一样。
     */
    val source: String = LOCAL_SOURCE,
    /** 音源侧的 id（在线歌才有）。本地歌为 null */
    val remoteId: String? = null,
    /**
     * 音源直接给的封面地址（在线歌才有）。
     *
     * 本地歌为 null —— 它们的封面走 MediaStore / 内嵌 / 在线补全那条链路。
     * 在线歌**自带**封面地址，不该再去 iTunes 猜一次（猜中的概率还很低，
     * 因为在线歌的歌名经常带「(Live)」「feat. xxx」这类后缀）。
     */
    val coverUrl: String? = null
) {
    val durationText: String get() = formatDuration(durationMs)

    /** 是不是本地文件。用它来决定要不要走「最近播放 / 播放次数 / 封面补全」这些本地逻辑 */
    val isLocal: Boolean get() = source == LOCAL_SOURCE

    /** 是不是局域网 DLNA / UPnP 媒体服务器上的曲目（临时会话流，不写入离线在线歌存档） */
    val isDlna: Boolean get() = source == DLNA_SOURCE

    /** 是不是 WebDAV 云盘/NAS 曲目 */
    val isWebDav: Boolean get() = source == WEBDAV_SOURCE

    companion object {
        const val LOCAL_SOURCE = "local"
        const val DLNA_SOURCE = "dlna"
        const val WEBDAV_SOURCE = "webdav"
    }
}

/** 曲目自然切换时的自动混音方式。 */
enum class AutoMixMode(val id: String, val label: String, val desc: String) {
    OFF("off", "关闭", "自然切歌时不进行交叉淡化"),
    AUTO_CROSSFADE("auto_crossfade", "自动交叉淡入淡出", "结合歌词和音量判断交接时机。"),
    FIXED("fixed", "固定时长交叉淡入淡出", "设为 0 秒时关闭重叠混音。"),
    SMART_MIX("smart_mix", "智能混音", "分析相邻歌曲的节拍和切点。无法对拍时，按合适切点交接或交叉淡出。");

    companion object {
        fun fromId(raw: String?, fallbackEnabled: Boolean = true): AutoMixMode =
            entries.firstOrNull { it.id == raw }
                ?: if (fallbackEnabled) FIXED else OFF
    }
}

/** 手动改变音轨（上一首、下一首、点歌、滑切）时的切换方式。 */
enum class ManualSwitchFadeMode(val id: String, val label: String, val desc: String) {
    OFF("off", "关闭", "手动切歌立即切换，不淡出旧曲"),
    SMOOTH("smooth", "平滑淡出切换", "先柔和淡出旧曲再切入新曲，衔接更自然"),
    QUICK("quick", "快速淡出切换", "180ms 轻快淡出，兼顾连续手势响应与柔和度");

    companion object {
        fun fromId(raw: String?, fallbackEnabled: Boolean = true): ManualSwitchFadeMode =
            entries.firstOrNull { it.id == raw }
                ?: if (fallbackEnabled) SMOOTH else OFF
    }
}

/** 专辑聚合 */
@Immutable
data class Album(
    val albumId: Long,
    val name: String,
    val artist: String,
    val songs: List<Song>
) {
    val durationMs: Long get() = songs.sumOf { it.durationMs }
    val year: Int get() = 0
}

/** 艺术家聚合 */
@Immutable
data class Artist(
    val name: String,
    val songs: List<Song>,
    val albumCount: Int
)

/** 文件夹聚合 */
@Immutable
data class MusicFolder(
    val path: String,
    val name: String,
    val songs: List<Song>
)

enum class SortField(val label: String) {
    TITLE("标题"),
    ARTIST("艺术家"),
    ALBUM("专辑"),
    DURATION("时长"),
    DATE_ADDED("添加时间"),
    FILE_NAME("文件名"),

    /**
     * 按播放次数排序。
     *
     * 播放次数其实一直在记（每次切歌写一次），但此前**只写不读** —— 属于无效 IO。
     * 这里把它用起来，让"我最常听的是哪些"有地方体现。
     */
    PLAY_COUNT("播放最多"),

    /** 按最近播放时间排序（没播过的排在最后） */
    RECENT_PLAYED("最近播放")
}

enum class ViewMode { LIST, GRID }

/**
 * 歌词要不要跟着背景自动调色。
 *
 * 起因：歌词页的背景是封面模糊后透出来的，有些封面透出来以后正好和歌词撞色，
 * 屏幕上某一段的歌词就糊进背景里了。做法是按每行**在屏幕上的位置**取那一段的
 * 背景色，把歌词的明度挪到刚好看得清（色相不动，所以还是原来那套颜色）。
 *
 * 默认 [ALL] —— 撞色往往只发生在屏幕某一段的那几行，只调当前句解决不了它。
 * 但这件事终究是**动了用户选的那套配色**，所以必须留一个能关的开关。
 */
enum class LyricAdaptMode(val id: String, val label: String, val hint: String) {
    OFF("off", "关闭", "歌词保持皮肤原本的颜色，不跟着背景调"),
    CURRENT_ONLY("current", "只调当前句", "只有唱到的那一句跟着背景调，其余行保持原色（纯文本歌词没有高亮句，此档等同关闭）"),
    ALL("all", "全部", "当前句和其它行都按所在区域调：压在偏亮背景上的那几行会被压暗，偏暗的会被提亮");

    companion object {
        fun fromId(id: String?): LyricAdaptMode = entries.firstOrNull { it.id == id } ?: ALL
    }
}

/**
 * 歌词页的**展现模式**。
 *
 * 仅用于全屏歌词；其他入口继续使用经典列表。
 * 旧圆盘的 tilted id 已移除，读取旧设置时回退到经典模式。
 */
enum class LyricStyle(val id: String, val label: String) {
    CLASSIC("classic", "经典"),
    VERTICAL("vertical", "竖屏歌词"),
    INK_SCROLL("ink_scroll", "宣纸诗笺"),
    VINYL("vinyl", "黑胶环形声轨"),
    POSTER_WAVE("poster_wave", "动态海报声纹"),
    CRYSTAL_VINYL("crystal_vinyl", "透明彩胶唱机"),
    MIRROR_LAKE("mirror_lake", "镜湖水波空间");

    companion object {
        fun fromId(id: String?): LyricStyle = when (id) {
            "fluid" -> POSTER_WAVE
            "spatial" -> MIRROR_LAKE
            else -> entries.firstOrNull { it.id == id } ?: CLASSIC
        }
    }
}

/** 「宣纸诗笺」模式下的三种版式状态。 */
enum class InkLyricVariant(val id: String, val label: String, val hint: String) {
    SCROLL("scroll", "长卷疏朗", "竖排曲名题跋配右上水墨羽化封面，左对齐疏朗读词"),
    AXIS("axis", "居中画轴", "乌丝栏极细内框配居中团扇封面，居中错落排版，仪式感更强"),
    LANDSCAPE("landscape", "青绿叠翠", "歌词纯净落在云岚之上零遮挡，底部双层墨山古亭随韵微动");

    companion object {
        fun fromId(id: String?): InkLyricVariant = entries.firstOrNull { it.id == id } ?: SCROLL
    }
}

/** 「宣纸诗画」平板横屏右栏歌词排版对齐（独立于手机全屏歌词三种版式）。 */
enum class InkTabletLyricAlign(val id: String, val label: String, val shortLabel: String) {
    LEFT("left", "左齐长卷", "左齐"),
    CENTER("center", "居中雅正", "居中");

    companion object {
        fun fromId(id: String?): InkTabletLyricAlign = entries.firstOrNull { it.id == id } ?: LEFT
    }
}

/** 顶栏图标尺寸档位（仅作用于列表页右上角、播放页顶栏、歌词页右上角、律动柱页右上角；默认小）。 */
enum class TopBarIconSize(
    val id: String,
    val label: String,
    val actionIconDp: Int,
    val playerBarHeightDp: Int,
    val playerBackIconDp: Int,
    val playerPillIconDp: Int,
    val playerPillSlotWidthDp: Int
) {
    SMALL("small", "小", actionIconDp = 19, playerBarHeightDp = 34, playerBackIconDp = 18, playerPillIconDp = 17, playerPillSlotWidthDp = 30),
    MEDIUM("medium", "中", actionIconDp = 23, playerBarHeightDp = 39, playerBackIconDp = 21, playerPillIconDp = 20, playerPillSlotWidthDp = 35),
    LARGE("large", "大", actionIconDp = 27, playerBarHeightDp = 44, playerBackIconDp = 24, playerPillIconDp = 23, playerPillSlotWidthDp = 40);

    companion object {
        fun fromId(id: String?): TopBarIconSize = entries.firstOrNull { it.id == id } ?: SMALL
    }
}

/** 「宣纸诗笺」模式的纸底风格。 */
enum class InkPaperTheme(val id: String, val label: String) {
    FOLLOW_SKIN("follow", "跟随皮肤"),
    DAY_XUAN("day", "生宣素笺"),
    NIGHT_INDIGO("night", "磁青洒金");

    companion object {
        fun fromId(id: String?): InkPaperTheme = entries.firstOrNull { it.id == id } ?: FOLLOW_SKIN
    }
}

/** 全屏歌词底部控制样式，独立于列表页迷你播放器的形态。 */
enum class LyricPlaybarStyle(val id: String, val label: String) {
    BUTTONS("buttons", "三个播放按钮"),
    FLOAT("float", "悬浮播放器");

    companion object {
        fun fromId(id: String?): LyricPlaybarStyle = entries.firstOrNull { it.id == id } ?: BUTTONS
    }
}

/** 播放页、列表播放条与歌词悬浮播放器共用的播放/暂停按钮配色。 */
enum class PlayButtonColorMode(val id: String, val label: String) {
    ORIGINAL("original", "当前风格"),
    THEME("theme", "跟随主题"),
    COVER("cover", "跟随封面");

    companion object {
        fun fromId(id: String?): PlayButtonColorMode = entries.firstOrNull { it.id == id } ?: COVER
    }
}

/** 播放/暂停按钮形态：有机流动水滴 vs 经典正圆普通按钮。 */
enum class PlayButtonShape(val id: String, val label: String) {
    DROPLET("droplet", "水滴按钮"),
    NORMAL("normal", "普通按钮");

    companion object {
        fun fromId(id: String?): PlayButtonShape = entries.firstOrNull { it.id == id } ?: DROPLET
    }
}

/** 播放主界面播放/暂停按钮尺寸：小 / 中 / 大（默认「大」，与现行 66dp 尺寸一致）。 */
enum class PlayButtonSize(val id: String, val label: String, val scale: Float) {
    SMALL("small", "小", 0.78f),
    MEDIUM("medium", "中", 0.89f),
    LARGE("large", "大", 1.0f);

    companion object {
        fun fromId(id: String?): PlayButtonSize = entries.firstOrNull { it.id == id } ?: LARGE
    }
}

/**
 * 播放页封面颜色的「包裹方式」—— 决定颜色从封面的哪一侧向外晕开。
 *
 * 默认 [AROUND]：这是最初的需求本身（「图片四周的颜色渐变到背景上」），
 * 只在下方那一版是当时选项受限的产物。
 */
enum class GlowMode(val id: String, val label: String, val hint: String) {
    BOTTOM("bottom", "下方", "只从封面下边缘向外晕开"),
    SIDES("sides", "左右", "从封面左右两侧向外晕开"),
    AROUND("around", "四周", "封面四条边都向外晕开，上方也带一点"),
    FULL("full", "全屏", "扩散到屏幕边缘才淡出，范围最大"),
    IMMERSIVE("immersive", "沉浸", "整屏铺满封面主色，浓度更深，底部按钮区自动减淡");

    companion object {
        fun fromId(id: String?): GlowMode = entries.firstOrNull { it.id == id } ?: AROUND
    }
}

/**
 * 换歌时晕染颜色的**过渡方式**。
 *
 * 两种都能消除「颜色直接跳变」，区别在于**什么时候换**：
 */
enum class GlowTransition(val id: String, val label: String, val hint: String) {

    /**
     * 跟手：颜色由上下滑动的**滚动位置**驱动。
     *
     * 手指滑到一半，颜色就混到一半；页面滑到位，颜色也正好到位。
     * 按钮切歌走的是同一个分页动画，所以两种切歌方式自动一致。
     * 因为颜色和页面位移是同一件事的两个投影，看起来最「实」。
     */
    SWIPE("swipe", "跟手", "颜色跟着上下滑动的位置走，和页面完全同步"),

    /**
     * 渐变：页面落定之后，颜色在设定时长内补间过去。
     *
     * 颜色变化发生在页面切换**之后**，和位移没有绑定关系；
     * 好处是时长可调，慢一点更柔和。
     */
    FADE("fade", "渐变", "页面切完之后，颜色在设定时长内平滑过渡");

    companion object {
        fun fromId(id: String?): GlowTransition = entries.firstOrNull { it.id == id } ?: SWIPE
    }
}

/**
 * 普通播放页点击「上一曲 / 下一曲」时的专属切换动效（仅作用于按钮切歌，不影响上下滑手势）。
 */
enum class PlayerSwitchMotion(val id: String, val label: String, val hint: String) {
    POWERAMP_SLIDE("poweramp_slide", "丝滑横推", "双封面并排横滑切换，标题同步随动"),
    DEPTH_SLIDE("depth_slide", "景深叠切", "旧封面退后滑离，新封面弹性推入，文字错峰轻跟"),
    TILT_3D("tilt_3d", "3D 轻掀", "空间透视旋换 + 丝绸高光掠过，歌名纵向微滚切换"),
    OPTICAL_DISSOLVE("optical_dissolve", "焦点溶切", "光学呼吸缩放 + 主色光雾溶切，东方留白静谧手感");

    companion object {
        fun fromId(id: String?): PlayerSwitchMotion =
            entries.firstOrNull { it.id == id } ?: POWERAMP_SLIDE
    }
}

/**
 * 「宣纸诗画」主题专属切歌动效（仅在宣纸诗画播放主界面生效，契合纸、墨、卷、岚的东方书画气韵）。
 */
enum class InkSwitchMotion(val id: String, val label: String, val hint: String) {
    SCROLL_MIST("scroll_mist", "展卷墨雾", "外框稳重微呼吸，画芯以宽柔水墨雾边揭幕换画"),
    PAPER_PEEL("paper_peel", "翻笺轻揭", "旧画轻掀微倾飘落，底层新画如宣纸画册般温润浮升"),
    CLOUD_WASH("cloud_wash", "云岚化景", "画框纹丝不动，薄岚斜掠过画心，新画润墨显影");

    companion object {
        fun fromId(id: String?): InkSwitchMotion =
            entries.firstOrNull { it.id == id } ?: SCROLL_MIST
    }
}

/**
 * 普通播放主界面布局样式：经典样式 vs 封面墙样式。
 */
enum class PlayerLayoutStyle(val id: String, val label: String, val hint: String) {
    CLASSIC("classic", "经典样式", "大封面居中 · 完整三行歌名与底部音量条"),
    COVER_WALL("cover_wall", "封面墙样式", "黑胶封套封面 · 常驻滚动歌词 · 极简通透播控"),
    INK_SCROLL("ink_scroll", "宣纸诗画", "装裱圆角画芯 · 活水远山 · 琴弦游丝进度与润墨歌词");

    companion object {
        fun fromId(id: String?): PlayerLayoutStyle =
            entries.firstOrNull { it.id == id } ?: CLASSIC
    }
}

/**
 * 经典播放页封面大小档位：小 / 中 / 大。
 * 保持在「大」为主导视觉的前提下微调，保证与三行歌名、进度与播控区的协调比例。
 */
enum class PlayerCoverSize(
    val id: String,
    val label: String,
    val scale: Float
) {
    SMALL("small", "小", 0.84f),
    MEDIUM("medium", "中", 0.92f),
    LARGE("large", "大", 1.00f);

    companion object {
        fun fromId(id: String?): PlayerCoverSize =
            entries.firstOrNull { it.id == id } ?: LARGE
    }
}

/** 时辰微意落款（按当前自然时间返回两字诗意提示）。 */
fun poeticTimeOfDayLabel(): String {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..8 -> "晨露"
        in 9..16 -> "清昼"
        in 17..19 -> "暮霞"
        else -> "夜阑"
    }
}

/**
 * 全局流体动效手感档位。
 * 控制全屏播放页展开/收起、切页转场与按钮切歌的弹簧阻尼与时长倍率。
 */
enum class MotionFeel(
    val id: String,
    val label: String,
    val hint: String,
    val durationScale: Float,
    val springStiffness: Float,
    val springDamping: Float
) {
    SNAPPY("snappy", "灵动极速", "干脆利落，贴近 Poweramp 高速响应", 0.78f, 620f, 0.86f),
    FLUID("fluid", "丝滑自然", "柔韧平衡的默认黄金阻尼手感", 1.0f, 460f, 0.88f),
    GENTLE("gentle", "舒缓优雅", "更舒展柔和的过渡与视觉呼吸", 1.25f, 340f, 0.90f);

    companion object {
        fun fromId(id: String?): MotionFeel =
            entries.firstOrNull { it.id == id } ?: FLUID
    }
}

/**
 * 播放页展开/收起过渡样式（支持从迷你条上滑、顶栏下拉的跟手连续物理手势）。
 */
enum class PlayerSheetStyle(val id: String, val label: String, val hint: String) {
    DEPTH_SHEET("depth_sheet", "景深浮层", "跟手上滑带动态圆角，底层曲库同步微缩压暗"),
    SLIDE_UP("slide_up", "经典上推", "纯净垂直跟手上滑，底层保持静止"),
    ZOOM_FADE("zoom_fade", "焦点缩放", "弹性微缩淡入淡出，轻盈利落");

    companion object {
        fun fromId(id: String?): PlayerSheetStyle =
            entries.firstOrNull { it.id == id } ?: DEPTH_SHEET
    }
}

/**
 * 曲库列表与专辑/艺术家/文件夹/歌单/设置页之间的跳转转场样式。
 */
enum class PageTransitionStyle(val id: String, val label: String, val hint: String) {
    FLUID_DEPTH("fluid_depth", "景深缩放", "进入微放大淡入、返回微缩淡出"),
    SLIDE("slide", "横向推入", "经典左右推片式页面切换"),
    FADE("fade", "轻柔淡化", "零位移极简交叉淡入"),
    NONE("none", "极速直切", "零延迟立即切换页面");

    companion object {
        fun fromId(id: String?): PageTransitionStyle =
            entries.firstOrNull { it.id == id } ?: FLUID_DEPTH
    }
}

enum class LibraryTab(val id: String, val label: String) {
    SONGS("songs", "全部歌曲"),
    ALBUMS("albums", "专辑"),
    ARTISTS("artists", "艺术家"),
    FOLDERS("folders", "文件夹"),
    RECENT("recent", "最近播放"),
    ONLINE("online", "在线音乐"),
    FAVORITES("favorites", "我的收藏"),
    PLAYLISTS("playlists", "我的歌单"),
    STATS("stats", "听歌统计"),
    SETTINGS("settings", "皮肤与设置");

    companion object {
        /** 侧边导航（完整） */
        val rail = listOf(SONGS, ALBUMS, ARTISTS, FOLDERS, RECENT, ONLINE, FAVORITES, SETTINGS)

        fun fromId(id: String?): LibraryTab = entries.firstOrNull { it.id == id } ?: SONGS
    }
}

fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val m = total / 60
    val s = total % 60
    val h = m / 60
    return if (h > 0) "%d:%02d:%02d".format(h, m % 60, s) else "%d:%02d".format(m, s)
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

/** 无 ID3 信息时的兜底 */
const val UNKNOWN_ARTIST = "未知艺术家"
const val UNKNOWN_ALBUM = "未知专辑"
