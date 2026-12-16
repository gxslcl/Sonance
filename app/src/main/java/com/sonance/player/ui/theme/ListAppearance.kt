package com.sonance.player.ui.theme

/**
 * 悬浮卡片上播放进度怎么显示。
 *
 * 之前是"环 + 底部细线"同时存在 —— 同一个进度说两遍，看着重复。
 * 现在交给用户挑：环贴在播放键上、线贴在卡片下沿，各有各的调性。
 *
 * 只影响 [MiniPlayerStyle.FLOAT]；经典贴底那条通栏本来就只有线。
 */
enum class MiniProgressStyle(val label: String) {
    RING("圆环（套在播放键上）"),
    BAR("长条（卡片下沿）"),
    BOTH("两者都显示"),
    ;

    val showsRing: Boolean get() = this != BAR
    val showsBar: Boolean get() = this != RING

    companion object {
        fun of(ordinal: Int): MiniProgressStyle =
            entries.getOrElse(ordinal) { RING }
    }
}

/**
 * 悬浮播放卡片的实时透底材质风格（柔光玻璃 / 暗幕玻璃 / 原有样式）。
 * - [LIQUID_GLASS]：柔光玻璃（中心通透、胶囊圆角边缘 AGSL 透镜折射 + 对角线镜面高光）
 * - [DARK_VEIL_GLASS]：暗幕玻璃（上半偏黑承托封面与字色、越往下越透出实时液态玻璃折射）
 * - [OFF]：原有样式（纯色或封面模糊卡片，不实时透出列表）
 */
enum class MiniBackdropMaterial(val id: String, val label: String, val hint: String) {
    LIQUID_GLASS(
        id = "liquid_glass",
        label = "柔光玻璃",
        hint = "中心通透、边缘弧面透镜折射与镜面高光，实时透出后方列表"
    ),
    DARK_VEIL_GLASS(
        id = "dark_veil_glass",
        label = "暗幕玻璃",
        hint = "上半偏黑深邃、越往下越通透的液态玻璃折射背景，文字清晰高级"
    ),
    OFF(
        id = "off",
        label = "原有样式",
        hint = "关闭实时透底，使用下方纯色或封面背景玻璃"
    );

    val isLiveBackdrop: Boolean get() = this != OFF

    companion object {
        fun fromId(id: String?): MiniBackdropMaterial = when (id) {
            "frosted" -> DARK_VEIL_GLASS
            else -> entries.firstOrNull { it.id == id } ?: LIQUID_GLASS
        }
    }
}

/**
 * 悬浮播放卡片左右滑动切歌时的动效样式。
 * 默认 [WHOLE_CARD]：整张卡片带投影与圆角完整滑出；
 * [INNER_SLOT]：保留微暗外框底座，内层圆角卡片在槽内滑动并渐隐。
 */
enum class MiniSwipeStyle(val label: String) {
    WHOLE_CARD("整卡滑动（默认）"),
    INNER_SLOT("槽内滑动"),
    ;

    companion object {
        fun of(ordinal: Int): MiniSwipeStyle =
            entries.getOrElse(ordinal) { WHOLE_CARD }
    }
}

/**
 * 悬浮播放卡片横向手势模式（解决左右切歌与拖动进度冲突）。
 * - [SWIPE_TRACK]：默认左右轻滑 1:1 切歌；按住卡片约 240ms 轻震后左右拖动即可精准调进度
 * - [SCRUB_PROGRESS]：左右滑动直接拖动进度，切歌通过卡片右侧上一首 / 下一首按钮完成
 */
enum class MiniHorizontalGesture(val id: String, val label: String, val hint: String) {
    SWIPE_TRACK(
        id = "swipe_track",
        label = "横滑切歌（长按拖进度）",
        hint = "左右轻滑 1:1 切歌；按住卡片轻震后左右拖动即可微调进度"
    ),
    SCRUB_PROGRESS(
        id = "scrub_progress",
        label = "横滑直接拖进度",
        hint = "在卡片上左右滑动直接拖动播放进度，松手立即定位"
    );

    companion object {
        fun fromId(id: String?): MiniHorizontalGesture =
            entries.firstOrNull { it.id == id } ?: SWIPE_TRACK
    }
}

/**
 * 列表行的分隔方式。
 *
 * 默认 [NONE] —— 保持原来那种靠留白和封面区分的清爽感，
 * 但行多的时候确实容易看串行，所以给两个"更清楚"的选项。
 */
enum class ListRowStyle(val label: String) {
    /** 无分界线（原来的样子） */
    NONE("无分界线"),
    /** 行与行之间一条极细的线，左右缩进对齐文字 */
    DIVIDER("细分隔线"),
    /** 无分界线，但行距更宽，靠留白分开 */
    SPACED("加宽行距"),
    ;

    companion object {
        fun of(ordinal: Int): ListRowStyle =
            entries.getOrElse(ordinal) { NONE }
    }
}

/**
 * 列表里封面的缩放倍数。
 *
 * 只放大封面本身，**不动文字区**：行还是垂直居中、标题/副标题的原点和字号都不变，
 * 所以放大之后看着只是"图更大了"，而不是整行被重新排过。
 * 封面按倍数一起提高解码尺寸（[sizePx]），否则 2 倍下会拿到一张被拉糊的小图。
 */
enum class ListCoverScale(val factor: Float, val label: String) {
    X1(1.0f, "1.0×"),
    X12(1.2f, "1.2×"),
    X15(1.5f, "1.5×"),
    X2(2.0f, "2×"),
    ;

    companion object {
        fun of(ordinal: Int): ListCoverScale =
            entries.getOrElse(ordinal) { X1 }
    }
}

/**
 * 播放主界面封面外右下角「Hi-Res AUDIO」小金标的尺寸档位。
 * [SMALL] 维持原有标准尺寸（24dp）；[MEDIUM]（30dp，默认）观感更舒展；[LARGE]（36dp）更醒目。
 */
enum class HiResBadgeSize(val label: String, val badgeDp: Int) {
    SMALL("小", 24),
    MEDIUM("中", 30),
    LARGE("大", 36),
    ;

    companion object {
        fun of(ordinal: Int): HiResBadgeSize =
            entries.getOrElse(ordinal) { MEDIUM }
    }
}

/**
 * 全局应用字体大小档位：默认 [MEDIUM]（1.00×，即当前标准字号）。
 */
enum class AppFontSize(val id: String, val label: String, val scale: Float) {
    SMALL("small", "小", 0.92f),
    MEDIUM("medium", "中", 1.00f),
    LARGE("large", "大", 1.12f),
    ;

    companion object {
        fun fromId(id: String?): AppFontSize =
            entries.firstOrNull { it.id == id } ?: MEDIUM
    }
}

/**
 * 音效工作室界面样式（3 套旗舰动态视觉，可在设置 → 均衡器与系统音效中随时切换）。
 */
enum class EqStudioStyle(
    val id: String,
    val shortLabel: String,
    val label: String,
    val description: String
) {
    MASTER_GALLERY(
        id = "master_gallery",
        shortLabel = "大师廊",
        label = "旗舰声光大师廊",
        description = "大师海报轮播 · 3D 丝绸声浪 · 三列微动效艺术卡"
    ),
    AURORA_SOUNDSTAGE(
        id = "aurora_soundstage",
        shortLabel = "极光舱",
        label = "赛博流体极光舱",
        description = "全息动态极光 Hero · 双列大画幅 · 底部悬浮玻璃 Dock"
    ),
    ORIENTAL_OBSIDIAN(
        id = "oriental_obsidian",
        shortLabel = "曜金阁",
        label = "东方曜金音画阁",
        description = "黑曜曜金青绿朱砂 · 东方流光海报 · 雅致三列卡"
    ),
    ;

    companion object {
        fun fromId(id: String?): EqStudioStyle =
            entries.firstOrNull { it.id == id } ?: MASTER_GALLERY
    }
}

/** 播放页进度条流光特效风格（设置 → 外观 → 播放页视觉与黑胶可切换） */
enum class ProgressGlowStyle(val id: String, val label: String) {
    MACH_CONE("mach_cone", "音爆马赫锥"),
    STARLIGHT("starlight", "极光星芒"),
    PLASMA("plasma", "液态能量");

    companion object {
        fun fromId(id: String?): ProgressGlowStyle =
            entries.firstOrNull { it.id == id } ?: PLASMA
    }
}
