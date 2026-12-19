package com.sonance.player.data

import android.content.Context
import android.content.SharedPreferences
import com.sonance.player.playback.EqPreset
import com.sonance.player.ui.theme.AppIcons
import com.sonance.player.ui.theme.GlassStyle
import com.sonance.player.ui.theme.HiResBadgeSize
import com.sonance.player.ui.theme.ListCoverScale
import com.sonance.player.ui.theme.ListRowStyle
import com.sonance.player.ui.theme.MiniPlayerStyle
import com.sonance.player.ui.theme.MiniProgressStyle
import com.sonance.player.ui.theme.MiniSwipeStyle
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** 轻量持久化：收藏、最近播放、皮肤、排序、视图模式 */
class Prefs(context: Context) {

    private val appContext: Context = context.applicationContext
    private val appFilesDir: File = appContext.filesDir

    private val rawPrefs: SharedPreferences =
        appContext.getSharedPreferences("sonance_prefs", Context.MODE_PRIVATE)

    /**
     * 出厂基线（见 [SettingsBaseline]）：
     * - 首次启动 / 清数据后自动写入基线；
     * - 当打包基线升级了 `revision >= 2` 时，新装与覆盖更新都会按该基线对齐外观/行为偏好一次（不动用户数据）。
     */
    private val baselineBundle: SettingsBaseline.Bundle = SettingsBaseline.loadBundle(context.applicationContext)
    private val baseline: Map<String, Any> = baselineBundle.settings
    private val baselineApplied: Boolean = SettingsBaseline.seedOrUpgrade(rawPrefs, baselineBundle)
    private val sp: SharedPreferences =
        BaselineSharedPreferences(rawPrefs, baseline, baselineApplied)

    /** 播放页封面颜色往背景上晕开的包裹方式（见 [GlowMode]） */
    var glowMode: String
        get() = sp.getString(KEY_GLOW_MODE, null) ?: GlowMode.AROUND.id
        set(v) = sp.edit().putString(KEY_GLOW_MODE, v).apply()

    /**
     * 播放页封面的「黑碟播放器」样式：封面变圆形原色、外圈包一层黑色黑胶，
     * 播放时缓慢旋转。双击封面打开的面板和设置页里都能切。
     */
    var vinylMode: Boolean
        get() = sp.getBoolean(KEY_VINYL_MODE, false)
        set(v) = sp.edit().putBoolean(KEY_VINYL_MODE, v).apply()

    /**
     * 沉浸黑胶页（全屏 WebView 唱机）的机械音效开关与音量。
     * 默认关闭（音效与歌曲声音相冲突，触感反馈保留），设置页可开；
     * 进入黑胶页时经 setSfx 推给页面。
     */
    var vinylSfxEnabled: Boolean
        get() = sp.getBoolean(KEY_VINYL_SFX_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_VINYL_SFX_ENABLED, v).apply()

    /** 机械音效轨音量 0~1（页面内 masterGain），与媒体音量互相独立 */
    var vinylSfxVolume: Float
        get() = sp.getFloat(KEY_VINYL_SFX_VOLUME, 0.9f)
        set(v) = sp.edit().putFloat(KEY_VINYL_SFX_VOLUME, v.coerceIn(0f, 1f)).apply()

    /**
     * 播放/暂停按钮的触感震动反馈。默认开启 ——
     * 用户要求「点击暂停和播放的时候要有震动反馈」，设置页可关。
     */
    var playBtnHaptics: Boolean
        get() = sp.getBoolean(KEY_PLAY_BTN_HAPTICS, true)
        set(v) = sp.edit().putBoolean(KEY_PLAY_BTN_HAPTICS, v).apply()

    /**
     * 播放/暂停按钮的外圈光晕。默认开启（参考样机默认亮着光晕），
     * 播放态光晕会随呼吸律动；设置页可关，关掉后只保留按钮本体的干净渐变。
     */
    var playBtnGlow: Boolean
        get() = sp.getBoolean(KEY_PLAY_BTN_GLOW, true)
        set(v) = sp.edit().putBoolean(KEY_PLAY_BTN_GLOW, v).apply()

    /**
     * USB 独占输出（bit-perfect 直通，参考海贝音乐的实现思路）。
     * 需要 Android 14+ 且接着 USB 音频设备：绕过系统混音器，
     * 让媒体流按原始采样率/位深直达 USB DAC。默认关闭。
     */
    var usbExclusiveEnabled: Boolean
        get() = sp.getBoolean(KEY_USB_EXCLUSIVE, false)
        set(v) = sp.edit().putBoolean(KEY_USB_EXCLUSIVE, v).apply()

    /**
     * USB 独占采样率策略："auto" = 自动选设备支持的最优采样率（可能升频）；
     * "source" = 尽量按源文件采样率输出，不升频。默认 auto。
     */
    var usbExclusiveRatePolicy: String
        get() = sp.getString(KEY_USB_RATE_POLICY, "auto") ?: "auto"
        set(v) = sp.edit().putString(KEY_USB_RATE_POLICY, v).apply()

    /** USB 独占驱动模式："auto" | "uac_only" | "system_only" */
    var usbExclusiveDriverMode: String
        get() = sp.getString(KEY_USB_DRIVER_MODE, "auto") ?: "auto"
        set(v) = sp.edit().putString(KEY_USB_DRIVER_MODE, v).apply()

    /** USB 独占位深策略："source" | "24" | "32" */
    var usbExclusiveBitDepthPolicy: String
        get() = sp.getString(KEY_USB_BIT_DEPTH_POLICY, "source") ?: "source"
        set(v) = sp.edit().putString(KEY_USB_BIT_DEPTH_POLICY, v).apply()

    /** USB 独占音量控制方式："auto" | "hardware" | "software" | "fixed" */
    var usbExclusiveVolumeMode: String
        get() = sp.getString(KEY_USB_VOLUME_MODE, "auto") ?: "auto"
        set(v) = sp.edit().putString(KEY_USB_VOLUME_MODE, v).apply()

    /** USB 独占接入安全音量上限（20..100%，100 表示不限制） */
    var usbExclusiveSafeVolumePct: Int
        get() = sp.getInt(KEY_USB_SAFE_VOLUME_PCT, 100).coerceIn(20, 100)
        set(v) = sp.edit().putInt(KEY_USB_SAFE_VOLUME_PCT, v.coerceIn(20, 100)).apply()

    /** 检测到 USB DAC 接入时自动请求授权并开启独占 */
    var usbExclusiveAutoAttach: Boolean
        get() = sp.getBoolean(KEY_USB_AUTO_ATTACH, false)
        set(v) = sp.edit().putBoolean(KEY_USB_AUTO_ATTACH, v).apply()

    /** 开启 USB 独占期间临时旁路 EQ/音效以追求严格位完美，退出后自动恢复 */
    var usbExclusiveAutoBypassEq: Boolean
        get() = sp.getBoolean(KEY_USB_AUTO_BYPASS_EQ, false)
        set(v) = sp.edit().putBoolean(KEY_USB_AUTO_BYPASS_EQ, v).apply()

    /** USB 同步缓冲档位偏好："low" | "balanced" | "stable" */
    var usbExclusiveBufferProfile: String
        get() = sp.getString(KEY_USB_BUFFER_PROFILE, "balanced") ?: "balanced"
        set(v) = sp.edit().putString(KEY_USB_BUFFER_PROFILE, v).apply()

    /** 切换采样率时的静音保护延迟（0..300 ms，抑制部分继电器 DAC 咔哒声） */
    var usbExclusiveRateSwitchMuteMs: Int
        get() = sp.getInt(KEY_USB_RATE_SWITCH_MUTE_MS, 0).coerceIn(0, 300)
        set(v) = sp.edit().putInt(KEY_USB_RATE_SWITCH_MUTE_MS, v.coerceIn(0, 300)).apply()

    /** USB 直驱后台 WakeLock 与 ADPF 性能提示保活（默认开启） */
    var usbExclusiveKeepAlive: Boolean
        get() = sp.getBoolean(KEY_USB_KEEP_ALIVE, true)
        set(v) = sp.edit().putBoolean(KEY_USB_KEEP_ALIVE, v).apply()

    /**
     * 蓝牙车载歌词：连着蓝牙 A2DP（车机/音箱）播放时，把媒体会话标题逐行改写成当前歌词，
     * 车机按 AVRCP 歌名显示歌词。代价是车机（及手机通知/锁屏）标题变为歌词行。默认关闭。
     */
    var carBluetoothLyrics: Boolean
        get() = sp.getBoolean(KEY_CAR_BT_LYRICS, false)
        set(v) = sp.edit().putBoolean(KEY_CAR_BT_LYRICS, v).apply()

    /** 连接车载/蓝牙音频设备时自动推送 AVRCP 实时歌词（默认开启，仅在蓝牙连接期间生效，断开立即还原原歌名）。 */
    var carBluetoothAutoLyrics: Boolean
        get() = sp.getBoolean(KEY_CAR_BT_AUTO_LYRICS, true)
        set(v) = sp.edit().putBoolean(KEY_CAR_BT_AUTO_LYRICS, v).apply()

    /** 允许与其他应用（视频/游戏等）同时发声，不抢占或响应系统音频焦点暂停。默认关闭。 */
    var allowMixWithOthers: Boolean
        get() = sp.getBoolean(KEY_ALLOW_MIX_WITH_OTHERS, false)
        set(v) = sp.edit().putBoolean(KEY_ALLOW_MIX_WITH_OTHERS, v).apply()

    /** 打开应用恢复播放现场后自动开始播放。默认关闭。 */
    var autoPlayOnLaunch: Boolean
        get() = sp.getBoolean(KEY_AUTO_PLAY_ON_LAUNCH, false)
        set(v) = sp.edit().putBoolean(KEY_AUTO_PLAY_ON_LAUNCH, v).apply()

    /** 连接蓝牙音频设备后自动开始播放，断开蓝牙后自动暂停。默认关闭。 */
    var bluetoothAutoPlay: Boolean
        get() = sp.getBoolean(KEY_BLUETOOTH_AUTO_PLAY, false)
        set(v) = sp.edit().putBoolean(KEY_BLUETOOTH_AUTO_PLAY, v).apply()

    /** 无缝播放（gapless）。默认开启：曲目之间无间隙衔接；关闭后曲间插入短暂停顿。 */
    var gaplessEnabled: Boolean
        get() = sp.getBoolean(KEY_GAPLESS, true)
        set(v) = sp.edit().putBoolean(KEY_GAPLESS, v).apply()

    /** 淡入淡出（兼容旧读取，与 [autoMixMode] 同步）。 */
    var crossfadeEnabled: Boolean
        get() = autoMixMode != AutoMixMode.OFF && (autoMixMode != AutoMixMode.FIXED || crossfadeSec > 0)
        set(v) {
            sp.edit().putBoolean(KEY_CROSSFADE, v).apply()
            if (!v) {
                autoMixMode = AutoMixMode.OFF
            } else if (autoMixMode == AutoMixMode.OFF) {
                autoMixMode = AutoMixMode.FIXED
                if (crossfadeSec <= 0) crossfadeSec = 3
            }
        }

    /** 曲目自然切换时的自动混音模式。 */
    var autoMixMode: AutoMixMode
        get() {
            val saved = sp.getString(KEY_AUTO_MIX_MODE, null)
            return AutoMixMode.fromId(saved, fallbackEnabled = sp.getBoolean(KEY_CROSSFADE, true))
        }
        set(v) {
            sp.edit()
                .putString(KEY_AUTO_MIX_MODE, v.id)
                .putBoolean(KEY_CROSSFADE, v != AutoMixMode.OFF)
                .apply()
        }

    /** 固定时长交叉淡入淡出时长（秒），0–12，默认 3；设为 0 秒时关闭重叠混音。 */
    var crossfadeSec: Int
        get() = sp.getInt(KEY_CROSSFADE_SEC, 3).coerceIn(0, 12)
        set(v) = sp.edit().putInt(KEY_CROSSFADE_SEC, v.coerceIn(0, 12)).apply()

    /** 手动改变音轨（上一首/下一首/选歌）的淡出切换模式。 */
    var manualSwitchFadeMode: ManualSwitchFadeMode
        get() {
            val saved = sp.getString(KEY_MANUAL_SWITCH_FADE_MODE, null)
            return ManualSwitchFadeMode.fromId(saved, fallbackEnabled = sp.getBoolean(KEY_CROSSFADE, true))
        }
        set(v) = sp.edit().putString(KEY_MANUAL_SWITCH_FADE_MODE, v.id).apply()

    /** 手动切歌平滑淡出时长（ms），150–1200，默认 420。 */
    var manualSwitchFadeMs: Int
        get() = sp.getInt(KEY_MANUAL_SWITCH_FADE_MS, 420).coerceIn(150, 1200)
        set(v) = sp.edit().putInt(KEY_MANUAL_SWITCH_FADE_MS, v.coerceIn(150, 1200)).apply()

    /** 播放、暂停与停止平滑淡入淡出。 */
    var playPauseFadeEnabled: Boolean
        get() = sp.getBoolean(KEY_PLAY_PAUSE_FADE_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_PLAY_PAUSE_FADE_ENABLED, v).apply()

    /** 点击播放/恢复时的淡入时长（ms），80–1000，默认 260。 */
    var playFadeInMs: Int
        get() = sp.getInt(KEY_PLAY_FADE_IN_MS, 260).coerceIn(80, 1000)
        set(v) = sp.edit().putInt(KEY_PLAY_FADE_IN_MS, v.coerceIn(80, 1000)).apply()

    /** 点击暂停/停止时的淡出时长（ms），80–1000，默认 240。 */
    var pauseFadeOutMs: Int
        get() = sp.getInt(KEY_PAUSE_FADE_OUT_MS, 240).coerceIn(80, 1000)
        set(v) = sp.edit().putInt(KEY_PAUSE_FADE_OUT_MS, v.coerceIn(80, 1000)).apply()

    /** 调整进度条时的防爆音淡入淡出。 */
    var seekFadeEnabled: Boolean
        get() = sp.getBoolean(KEY_SEEK_FADE_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_SEEK_FADE_ENABLED, v).apply()

    /** 调整进度条防爆音过渡总时长（ms），60–300，默认 120。 */
    var seekFadeMs: Int
        get() = sp.getInt(KEY_SEEK_FADE_MS, 120).coerceIn(60, 300)
        set(v) = sp.edit().putInt(KEY_SEEK_FADE_MS, v.coerceIn(60, 300)).apply()

    /** 播放失败自动切换下一曲的等待时长（秒）：0 = 关闭自动切歌，1–10 秒，默认 3 秒。 */
    var errorAutoSkipSec: Int
        get() = sp.getInt(KEY_ERROR_AUTO_SKIP_SEC, 3).coerceIn(0, 10)
        set(v) = sp.edit().putInt(KEY_ERROR_AUTO_SKIP_SEC, v.coerceIn(0, 10)).apply()

    /** 播放提示：切歌/起播时 toast「正在播放 · 歌名」。默认关闭，设置里可开。 */
    var playToastEnabled: Boolean
        get() = sp.getBoolean(KEY_PLAY_TOAST, false)
        set(v) = sp.edit().putBoolean(KEY_PLAY_TOAST, v).apply()

    var playBtnColorMode: PlayButtonColorMode
        get() = PlayButtonColorMode.fromId(sp.getString(KEY_PLAY_BTN_COLOR_MODE, null))
        set(v) = sp.edit().putString(KEY_PLAY_BTN_COLOR_MODE, v.id).apply()

    /** 播放主界面播放/暂停按钮形态：水滴流动形态或经典正圆普通按钮，默认水滴按钮。 */
    var playBtnShape: PlayButtonShape
        get() = PlayButtonShape.fromId(sp.getString(KEY_PLAY_BTN_SHAPE, null))
        set(v) = sp.edit().putString(KEY_PLAY_BTN_SHAPE, v.id).apply()

    /** 悬浮卡片 / 底部迷你播放器播放按钮形态：可与播放主界面分别设置（未单独设置时继承主界面形态）。 */
    var miniPlayBtnShape: PlayButtonShape
        get() = sp.getString(KEY_MINI_PLAY_BTN_SHAPE, null)?.let(PlayButtonShape::fromId) ?: playBtnShape
        set(v) = sp.edit().putString(KEY_MINI_PLAY_BTN_SHAPE, v.id).apply()

    /** 播放主界面播放/暂停按钮尺寸（小 / 中 / 大，默认大）。 */
    var playBtnSize: PlayButtonSize
        get() = PlayButtonSize.fromId(sp.getString(KEY_PLAY_BTN_SIZE, null))
        set(v) = sp.edit().putString(KEY_PLAY_BTN_SIZE, v.id).apply()

    fun registerChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterChangeListener(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) {
        sp.unregisterOnSharedPreferenceChangeListener(listener)
    }

    /**
     * 播放/暂停按钮内部的图标样式。0=经典（实心播放/暂停图标）、
     * 1=液态（参考样机的三杆弹簧变形）、2=极简（细线三角/双杠）。
     * 默认 1 —— 用户指定参考那个液态按钮。
     */
    var playBtnIconStyle: Int
        get() = sp.getInt(KEY_PLAY_BTN_ICON_STYLE, 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt(KEY_PLAY_BTN_ICON_STYLE, v.coerceIn(0, 2)).apply()

    /** 播放/暂停按钮内部图标的大小档（百分比 60~170，100 为原设计值） */
    var playBtnIconScale: Int
        get() = sp.getInt(KEY_PLAY_BTN_ICON_SCALE, 100).coerceIn(60, 170)
        set(v) = sp.edit().putInt(KEY_PLAY_BTN_ICON_SCALE, v.coerceIn(60, 170)).apply()

    /**
     * 全局图标套系：0=原型原版（HTML 1:1）、1=极简线条、2=实心圆润。
     * 播放页控制排、顶栏、信息行、列表行、队列面板一起跟随。
     */
    var iconSet: Int
        get() = sp.getInt(KEY_ICON_SET, 0).coerceIn(0, 2)
        set(v) = sp.edit().putInt(KEY_ICON_SET, v.coerceIn(0, 2)).apply()

    /**
     * 晕染浓度。
     *
     * 默认 0.60 是「能一眼看出来、但不抢封面」的档位 ——
     * 早先默认 0.10 那版太含蓄，用户以为功能根本没做出来。
     */
    var glowStrength: Float
        get() = sp.getFloat(KEY_GLOW_STRENGTH, DEFAULT_GLOW_STRENGTH)
            .coerceIn(MIN_GLOW_STRENGTH, MAX_GLOW_STRENGTH)
        set(v) = sp.edit()
            .putFloat(KEY_GLOW_STRENGTH, v.coerceIn(MIN_GLOW_STRENGTH, MAX_GLOW_STRENGTH))
            .apply()

    /** 换歌时颜色的过渡方式（见 [GlowTransition]）。默认「跟手」—— 和页面位移同步，观感最实 */
    var glowTransition: String
        get() = sp.getString(KEY_GLOW_TRANSITION, null) ?: GlowTransition.SWIPE.id
        set(v) = sp.edit().putString(KEY_GLOW_TRANSITION, v).apply()

    /** 普通播放页点击上一曲 / 下一曲的切换动效方案（见 [PlayerSwitchMotion]）。 */
    var playerSwitchMotion: String
        get() = sp.getString(KEY_PLAYER_SWITCH_MOTION, null) ?: PlayerSwitchMotion.POWERAMP_SLIDE.id
        set(v) = sp.edit().putString(KEY_PLAYER_SWITCH_MOTION, v).apply()

    /** 普通播放主界面样式（见 [PlayerLayoutStyle]）。默认经典样式。 */
    var playerLayoutStyle: String
        get() = sp.getString(KEY_PLAYER_LAYOUT_STYLE, null) ?: PlayerLayoutStyle.CLASSIC.id
        set(v) = sp.edit().putString(KEY_PLAYER_LAYOUT_STYLE, v).apply()

    /** 封面墙样式是否用歌曲真实封面替换程序艺术替代封面（背景与唱片中心色同步重算）。默认关闭。 */
    var coverWallUseRealCover: Boolean
        get() = sp.getBoolean(KEY_COVER_WALL_USE_REAL_COVER, false)
        set(v) = sp.edit().putBoolean(KEY_COVER_WALL_USE_REAL_COVER, v).apply()

    /** 全局流体动效手感（见 [MotionFeel]）。 */
    var motionFeel: String
        get() = sp.getString(KEY_MOTION_FEEL, null) ?: MotionFeel.FLUID.id
        set(v) = sp.edit().putString(KEY_MOTION_FEEL, v).apply()

    /** 全屏播放页展开/收起动效样式（见 [PlayerSheetStyle]）。 */
    var playerSheetStyle: String
        get() = sp.getString(KEY_PLAYER_SHEET_STYLE, null) ?: PlayerSheetStyle.DEPTH_SHEET.id
        set(v) = sp.edit().putString(KEY_PLAYER_SHEET_STYLE, v).apply()

    /** 页面跳转转场样式（见 [PageTransitionStyle]）。 */
    var pageTransitionStyle: String
        get() = sp.getString(KEY_PAGE_TRANSITION_STYLE, null) ?: PageTransitionStyle.FLUID_DEPTH.id
        set(v) = sp.edit().putString(KEY_PAGE_TRANSITION_STYLE, v).apply()

    /** 播放页三层横向切换是否启用「共用背景 + 错峰甩开」动效；关闭则恢复原有各页独立背景平滑切换。 */
    var playerSharedBackdropFling: Boolean
        get() = sp.getBoolean(KEY_PLAYER_SHARED_BACKDROP_FLING, true)
        set(v) = sp.edit().putBoolean(KEY_PLAYER_SHARED_BACKDROP_FLING, v).apply()

    /** 列表切歌动效独立开关（封面微动效 + 背景光潮/液镜折射） */
    var listSwitchEffectEnabled: Boolean
        get() = sp.getBoolean(KEY_LIST_SWITCH_EFFECT_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_LIST_SWITCH_EFFECT_ENABLED, v).apply()

    /** 底部悬浮卡片切歌动效独立开关（封面 90° 翻转换图 + 玻璃内导光潮点亮边框） */
    var miniSwitchEffectEnabled: Boolean
        get() = sp.getBoolean(KEY_MINI_SWITCH_EFFECT_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_MINI_SWITCH_EFFECT_ENABLED, v).apply()

    /** 切歌封面动效时长 (140..800ms，默认 210ms 复刻参考视频干脆节奏) */
    var listSwitchFlipMs: Int
        get() = sp.getInt(KEY_LIST_SWITCH_FLIP_MS, DEFAULT_LIST_SWITCH_FLIP_MS).coerceIn(140, 800)
        set(v) = sp.edit().putInt(KEY_LIST_SWITCH_FLIP_MS, v.coerceIn(140, 800)).apply()

    /** 切歌封面微动效风格："flip"(干脆3D翻面) | "dip"(水滴轻触) */
    var listSwitchCoverFx: String
        get() = sp.getString(KEY_LIST_SWITCH_COVER_FX, DEFAULT_LIST_SWITCH_COVER_FX)
            ?: DEFAULT_LIST_SWITCH_COVER_FX
        set(v) = sp.edit().putString(KEY_LIST_SWITCH_COVER_FX, v).apply()

    /** 切歌光潮/水波扩散时长 (450..3400ms) */
    var listSwitchRippleMs: Int
        get() = sp.getInt(KEY_LIST_SWITCH_RIPPLE_MS, DEFAULT_LIST_SWITCH_RIPPLE_MS).coerceIn(450, 3400)
        set(v) = sp.edit().putInt(KEY_LIST_SWITCH_RIPPLE_MS, v.coerceIn(450, 3400)).apply()

    /** 切歌光潮宽度 (24..160dp) */
    var listSwitchRippleWidthDp: Int
        get() = sp.getInt(KEY_LIST_SWITCH_RIPPLE_WIDTH_DP, DEFAULT_LIST_SWITCH_RIPPLE_WIDTH_DP).coerceIn(24, 160)
        set(v) = sp.edit().putInt(KEY_LIST_SWITCH_RIPPLE_WIDTH_DP, v.coerceIn(24, 160)).apply()

    /** 切歌光潮浓度 (15..100%) */
    var listSwitchRippleAlphaPct: Int
        get() = sp.getInt(KEY_LIST_SWITCH_RIPPLE_ALPHA_PCT, DEFAULT_LIST_SWITCH_RIPPLE_ALPHA_PCT).coerceIn(15, 100)
        set(v) = sp.edit().putInt(KEY_LIST_SWITCH_RIPPLE_ALPHA_PCT, v.coerceIn(15, 100)).apply()

    /** 切歌动效样式："glass_tide"(宽幅玻璃光潮) | "velvet_mist"(丝绒慢散柔雾) | "crystal_refract"(琉璃液镜波) */
    var listSwitchRippleStyle: String
        get() = sp.getString(KEY_LIST_SWITCH_RIPPLE_STYLE, DEFAULT_LIST_SWITCH_RIPPLE_STYLE)
            ?: DEFAULT_LIST_SWITCH_RIPPLE_STYLE
        set(v) = sp.edit().putString(KEY_LIST_SWITCH_RIPPLE_STYLE, v).apply()

    /** 切歌光潮扩散变淡强度 (20..100%，越大衰减越快) */
    var listSwitchRippleFadePct: Int
        get() = sp.getInt(KEY_LIST_SWITCH_RIPPLE_FADE_PCT, DEFAULT_LIST_SWITCH_RIPPLE_FADE_PCT).coerceIn(20, 100)
        set(v) = sp.edit().putInt(KEY_LIST_SWITCH_RIPPLE_FADE_PCT, v.coerceIn(20, 100)).apply()

    /** 琉璃液镜波折射深度 (40..170%，对应 v9 原型折射深度滑杆) */
    var listSwitchRefractPct: Int
        get() = sp.getInt(KEY_LIST_SWITCH_REFRACT_PCT, DEFAULT_LIST_SWITCH_REFRACT_PCT).coerceIn(40, 170)
        set(v) = sp.edit().putInt(KEY_LIST_SWITCH_REFRACT_PCT, v.coerceIn(40, 170)).apply()

    /** 触控微弹反馈（按钮/卡片按压轻盈回弹） */
    var touchSpringFeedback: Boolean
        get() = sp.getBoolean(KEY_TOUCH_SPRING_FEEDBACK, true)
        set(v) = sp.edit().putBoolean(KEY_TOUCH_SPRING_FEEDBACK, v).apply()

    /** 全屏播放页封面圆角 (8~32dp) */
    var playerCoverCornerDp: Int
        get() = sp.getInt(KEY_PLAYER_COVER_CORNER_DP, 20).coerceIn(8, 32)
        set(v) = sp.edit().putInt(KEY_PLAYER_COVER_CORNER_DP, v.coerceIn(8, 32)).apply()

    /** 经典播放页封面大小档位（小 / 中 / 大） */
    var playerCoverSize: PlayerCoverSize
        get() = PlayerCoverSize.fromId(sp.getString(KEY_PLAYER_COVER_SIZE, null))
        set(v) = sp.edit().putString(KEY_PLAYER_COVER_SIZE, v.id).apply()

    /** 播放页背景是否跟随列表（封面铺底主题专属；非封面铺底主题下强制关闭） */
    var playerBgFollowList: Boolean
        get() = sp.getBoolean(KEY_PLAYER_BG_FOLLOW_LIST, false)
        set(v) = sp.edit().putBoolean(KEY_PLAYER_BG_FOLLOW_LIST, v).apply()

    /** 底部迷你播放条上滑跟手展开播放页 */
    var miniSwipeUpToOpen: Boolean
        get() = sp.getBoolean(KEY_MINI_SWIPE_UP_TO_OPEN, true)
        set(v) = sp.edit().putBoolean(KEY_MINI_SWIPE_UP_TO_OPEN, v).apply()

    /**
     * 「渐变」模式下的补间时长（毫秒）。只在 [glowTransition] 为 FADE 时有意义。
     *
     * 默认 420：再短（<250）看着还像硬切，再长（>900）会明显滞后于已经切过去的封面。
     */
    var glowFadeMs: Int
        get() = sp.getInt(KEY_GLOW_FADE_MS, DEFAULT_GLOW_FADE_MS)
            .coerceIn(MIN_GLOW_FADE_MS, MAX_GLOW_FADE_MS)
        set(v) = sp.edit()
            .putInt(KEY_GLOW_FADE_MS, v.coerceIn(MIN_GLOW_FADE_MS, MAX_GLOW_FADE_MS))
            .apply()

    /**
     * 主界面玻璃背景的封面切换过渡："slide" = 左右滑动（播放页轮播同款），
     * "fade" = 直接渐变过去（不左右滑）。设置页「背景切换」里选。
     */
    var artTransitionMode: String
        get() = sp.getString(KEY_ART_TRANSITION, "slide") ?: "slide"
        set(v) = sp.edit()
            .putString(KEY_ART_TRANSITION, if (v == "fade") "fade" else "slide")
            .apply()

    /**
     * 「渐变」模式的过渡时长（毫秒）。只在新封面淡入旧封面淡出这条路径上生效。
     */
    var artFadeMs: Int
        get() = sp.getInt(KEY_ART_FADE_MS, DEFAULT_ART_FADE_MS)
            .coerceIn(MIN_ART_FADE_MS, MAX_ART_FADE_MS)
        set(v) = sp.edit()
            .putInt(KEY_ART_FADE_MS, v.coerceIn(MIN_ART_FADE_MS, MAX_ART_FADE_MS))
            .apply()

    var skinId: String
        get() = sp.getString(KEY_SKIN, null) ?: "immersive"
        set(v) = sp.edit().putString(KEY_SKIN, v).apply()

    /** 主题跟随系统深浅色（默认关）。开启后按系统深色模式在亮/暗两套皮肤间自动切换。 */
    var skinFollowSystem: Boolean
        get() = sp.getBoolean(KEY_SKIN_FOLLOW_SYSTEM, false)
        set(v) = sp.edit().putBoolean(KEY_SKIN_FOLLOW_SYSTEM, v).apply()

    /** 全局应用字体大小（small / medium / large），默认 medium（当前标准字号） */
    var karaokeStrength: Float
        get() = sp.getFloat(KEY_KARAOKE_STRENGTH, 0.88f).coerceIn(0f, 1f)
        set(v) = sp.edit().putFloat(KEY_KARAOKE_STRENGTH, v.coerceIn(0f, 1f)).apply()

    var karaokePitch: Int
        get() = sp.getInt(KEY_KARAOKE_PITCH, 0).coerceIn(-6, 6)
        set(v) = sp.edit().putInt(KEY_KARAOKE_PITCH, v.coerceIn(-6, 6)).apply()

    var appFontSize: String
        get() = sp.getString(KEY_APP_FONT_SIZE, null) ?: "medium"
        set(v) = sp.edit().putString(KEY_APP_FONT_SIZE, v).apply()

    var eqStudioStyle: String
        get() = sp.getString(KEY_EQ_STUDIO_STYLE, null) ?: "master_gallery"
        set(v) = sp.edit().putString(KEY_EQ_STUDIO_STYLE, v).apply()

    /** 跟随系统时，系统浅色模式用的皮肤 id。 */
    var skinLightId: String
        get() = sp.getString(KEY_SKIN_LIGHT, null) ?: "xuan_paper"
        set(v) = sp.edit().putString(KEY_SKIN_LIGHT, v).apply()

    /** 跟随系统时，系统深色模式用的皮肤 id。 */
    var skinDarkId: String
        get() = sp.getString(KEY_SKIN_DARK, null) ?: "immersive"
        set(v) = sp.edit().putString(KEY_SKIN_DARK, v).apply()

    var sortField: String
        get() = sp.getString(KEY_SORT, SortField.TITLE.name) ?: SortField.TITLE.name
        set(v) = sp.edit().putString(KEY_SORT, v).apply()

    var sortAscending: Boolean
        get() = sp.getBoolean(KEY_SORT_ASC, true)
        set(v) = sp.edit().putBoolean(KEY_SORT_ASC, v).apply()

    var viewMode: String
        get() = sp.getString(KEY_VIEW, ViewMode.LIST.name) ?: ViewMode.LIST.name
        set(v) = sp.edit().putString(KEY_VIEW, v).apply()

    var lastTab: String
        get() = sp.getString(KEY_TAB, LibraryTab.SONGS.id) ?: LibraryTab.SONGS.id
        set(v) = sp.edit().putString(KEY_TAB, v).apply()

    /** 上次打开的文件夹路径（冷启动恢复文件夹详情用）；null 表示没有打开的文件夹。 */
    var lastFolderPath: String?
        get() = sp.getString(KEY_LAST_FOLDER, null)
        set(v) = sp.edit().putString(KEY_LAST_FOLDER, v).apply()

    /**
     * 冷启动是否直接进入全屏播放页（默认开）。
     *
     * 只在启动后恢复出当前歌时生效；没有可播的歌就停在列表。
     * 关掉它的人通常更想一进来就浏览曲库。
     */
    var openPlayerOnLaunch: Boolean
        get() = sp.getBoolean(KEY_OPEN_PLAYER_ON_LAUNCH, true)
        set(v) = sp.edit().putBoolean(KEY_OPEN_PLAYER_ON_LAUNCH, v).apply()

    /**
     * 固定在列表顶部的切换栏页签（[LibraryTab] 的 id，逗号分隔，按显示顺序）。
     *
     * 默认「全部 / 最近 / 收藏 / 歌单」四页；最多 5 个，「全部歌曲」必选且排第一。
     * 候选浏览类视图：专辑 / 艺术家 / 文件夹。空值或非法值回退到默认四页。
     */
    var pagerTabIds: String
        get() = sp.getString(KEY_PAGER_TABS, null) ?: ""
        set(v) = sp.edit().putString(KEY_PAGER_TABS, v).apply()

    /**
     * 顶栏右上角的呈现方式："icons" = 三个独立图标（视图 / 在线 / 设置），
     * "menu" = 一个竖向三点菜单，把这三项收进去。默认 icons。
     */
    var topBarIconMode: String
        get() = sp.getString(KEY_TOP_BAR_ICON_MODE, "icons") ?: "icons"
        set(v) = sp.edit().putString(KEY_TOP_BAR_ICON_MODE, if (v == "menu") "menu" else "icons").apply()

    /** 顶栏图标大小（小 / 中 / 大，默认小；仅影响列表页右上角、播放页顶栏、歌词页右上角、律动柱页右上角）。 */
    var topBarIconSize: TopBarIconSize
        get() = TopBarIconSize.fromId(sp.getString(KEY_TOP_BAR_ICON_SIZE, null))
        set(v) = sp.edit().putString(KEY_TOP_BAR_ICON_SIZE, v.id).apply()

    /** 三图标模式下是否显示「视图切换」图标（默认开）。设置图标恒显，不受此开关影响。 */
    var showViewIcon: Boolean
        get() = sp.getBoolean(KEY_SHOW_VIEW_ICON, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_VIEW_ICON, v).apply()

    /** 三图标模式下是否显示「在线音乐」图标（默认开）。设置图标恒显，不受此开关影响。 */
    var showOnlineIcon: Boolean
        get() = sp.getBoolean(KEY_SHOW_ONLINE_ICON, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_ONLINE_ICON, v).apply()

    /** 列表筛选行「封面墙」右边的随机播放图标是否显示（默认开）。 */
    var showPlayModeIcon: Boolean
        get() = sp.getBoolean(KEY_SHOW_PLAY_MODE_ICON, true)
        set(v) = sp.edit().putBoolean(KEY_SHOW_PLAY_MODE_ICON, v).apply()

    /** 主列表顶部区域（顶栏 + 搜索 + 切换胶囊）深墨天幕压暗程度（0..95%，0%=关闭，默认 76%）。 */
    var listHeaderDimPct: Int
        get() = sp.getInt(KEY_LIST_HEADER_DIM_PCT, DEFAULT_LIST_HEADER_DIM_PCT).coerceIn(0, 95)
        set(v) = sp.edit().putInt(KEY_LIST_HEADER_DIM_PCT, v.coerceIn(0, 95)).apply()

    /** 播放主界面封面下方双行歌词是否开启（持久化保存，打开即保持打开，关闭即保持关闭） */
    var coverLyricsInline: Boolean
        get() = sp.getBoolean(KEY_COVER_LYRICS_INLINE, false)
        set(v) = sp.edit().putBoolean(KEY_COVER_LYRICS_INLINE, v).apply()

    var lastSongId: Long
        get() = sp.getLong(KEY_LAST_SONG, -1L)
        set(v) = sp.edit().putLong(KEY_LAST_SONG, v).apply()

    // ===== 上次的播放现场（冷启动恢复用）=====

    /**
     * 上次的播放队列（歌曲 id，逗号分隔）。
     *
     * 存整个队列而不是只存一首：恢复之后「上一首 / 下一首 / 队列」都还能用 ——
     * 只恢复一首的话队列里就孤零零一条，点下一首直接没反应。
     */
    var playQueueIds: String
        get() = sp.getString(KEY_PLAY_QUEUE, null) ?: ""
        set(v) = sp.edit().putString(KEY_PLAY_QUEUE, v).apply()

    /** 上次播到队列里的第几首 */
    var playQueueIndex: Int
        get() = sp.getInt(KEY_PLAY_INDEX, 0)
        set(v) = sp.edit().putInt(KEY_PLAY_INDEX, v).apply()

    /** 上次离开时的播放进度（毫秒），下次接着听 */
    var playPositionMs: Long
        get() = sp.getLong(KEY_PLAY_POS, 0L)
        set(v) = sp.edit().putLong(KEY_PLAY_POS, v).apply()

    /**
     * 播放模式（[PlayMode] 的 name：SHUFFLE / REPEAT_ALL / REPEAT_ONE / SEQUENTIAL）。
     *
     * 用字符串而不是 ordinal：以后模式顺序变了，旧值也不会错位成另一种模式。
     * 默认「列表循环」—— 与 UI 的首个图标一致。
     */
    var playMode: String
        get() = sp.getString(KEY_PLAY_MODE, "REPEAT_ALL") ?: "REPEAT_ALL"
        set(v) = sp.edit().putString(KEY_PLAY_MODE, v).apply()

    var scanFilterShortAudio: Boolean
        get() = sp.getBoolean(KEY_FILTER_SHORT, true)
        set(v) = sp.edit().putBoolean(KEY_FILTER_SHORT, v).apply()

    /** 扫描过滤：排除加密容器（按文件头确认，避免误杀已转换的成品） */
    var scanExcludeLocked: Boolean
        get() = sp.getBoolean(KEY_EXCLUDE_LOCKED, true)
        set(v) = sp.edit().putBoolean(KEY_EXCLUDE_LOCKED, v).apply()

    /** 扫描过滤：排除系统解码器不支持的格式（ape / wma / dsf …） */
    var scanExcludeUnsupported: Boolean
        get() = sp.getBoolean(KEY_EXCLUDE_UNSUPPORTED, true)
        set(v) = sp.edit().putBoolean(KEY_EXCLUDE_UNSUPPORTED, v).apply()

    /** 扫描过滤：排除录音 / 系统提示音等非歌曲目录 */
    var scanExcludeNonSongFolders: Boolean
        get() = sp.getBoolean(KEY_EXCLUDE_NON_SONG, true)
        set(v) = sp.edit().putBoolean(KEY_EXCLUDE_NON_SONG, v).apply()

    /**
     * 上次「扫描」面板里勾选的目录（换行分隔）。
     *
     * 空 = 还没选过，下次打开面板不预选任何目录；老用户没有这个键时读到的也是空，
     * 不会因为升级而误扫某些目录。
     */
    var scanScopePaths: String
        get() = sp.getString(KEY_SCAN_SCOPE, "") ?: ""
        set(v) = sp.edit().putString(KEY_SCAN_SCOPE, v).apply()

    /** 当前选中的应用图标（对应 manifest 里的 activity-alias 后缀）；没选过时用全局默认（s2_4） */
    var appIconId: String
        get() = sp.getString(KEY_APP_ICON, null) ?: AppIcons.DEFAULT_ID
        set(v) = sp.edit().putString(KEY_APP_ICON, v).apply()

    // ===== 律动柱（音频可视化）=====

    /** 0=镜像柱 1=柱状 2=波形 */
    var vizStyle: Int
        get() = sp.getInt(KEY_VIZ_STYLE, 0)
        set(v) = sp.edit().putInt(KEY_VIZ_STYLE, v).apply()

    var vizBarCount: Int
        get() = sp.getInt(KEY_VIZ_BARS, 48)
        set(v) = sp.edit().putInt(KEY_VIZ_BARS, v).apply()

    /**
     * 律动幅度 0.5~1.0。
     *
     * 它作用在**整套映射之后**（软顶之后等比缩放），所以往下拖是真的等比降高。
     * 旧语义是 FFT 之前的增益，会被 AGC 的 `v / peak` 约掉 —— 那时拖动几乎没效果。
     */
    var vizSensitivity: Float
        get() = sp.getFloat(KEY_VIZ_SENS, 1.0f).coerceIn(0.5f, 1f)
        set(v) = sp.edit().putFloat(KEY_VIZ_SENS, v.coerceIn(0.5f, 1f)).apply()

    var vizMirror: Boolean
        get() = sp.getBoolean(KEY_VIZ_MIRROR, true)
        set(v) = sp.edit().putBoolean(KEY_VIZ_MIRROR, v).apply()

    /** 柱子配色档位，0 = 跟随皮肤 */
    var vizColorIndex: Int
        get() = sp.getInt(KEY_VIZ_COLOR, 0)
        set(v) = sp.edit().putInt(KEY_VIZ_COLOR, v).apply()

    /** 柱子宽度：占单个槽位的比例，0.25 ~ 1.0 */
    var vizBarWidth: Float
        get() = sp.getFloat(KEY_VIZ_BARW, 0.62f)
        set(v) = sp.edit().putFloat(KEY_VIZ_BARW, v.coerceIn(0.25f, 1f)).apply()

    /** 直立柱顶角形态：false = 圆头（默认），true = 方头 */
    var vizBarSquareCap: Boolean
        get() = sp.getBoolean(KEY_VIZ_BAR_SQUARE_CAP, false)
        set(v) = sp.edit().putBoolean(KEY_VIZ_BAR_SQUARE_CAP, v).apply()

    // ===== 律动柱物理手感（见 playback/VizPhysics）=====

    /**
     * 上升系数：**每 1/60 秒**逼近目标的比例。
     *
     * 语义定在 60fps 基准上是为了和面板上的数字直觉一致；执行时按 dt 换算，
     * 所以 120Hz 下的实际手感是同一个。
     */
    var vizAttack: Float
        get() = sp.getFloat(KEY_VIZ_ATTACK, 0.62f).coerceIn(0.15f, 0.95f)
        set(v) = sp.edit().putFloat(KEY_VIZ_ATTACK, v.coerceIn(0.15f, 0.95f)).apply()

    /** 空气阻尼系数（1/秒）。越大下落越"黏"，自由落体感越弱 */
    var vizDecayDamping: Float
        get() = sp.getFloat(KEY_VIZ_DAMPING, 3.4f).coerceIn(0.5f, 8f)
        set(v) = sp.edit().putFloat(KEY_VIZ_DAMPING, v.coerceIn(0.5f, 8f)).apply()

    /** 重力加速度（单位/秒²）。越大落得越快 */
    var vizGravity: Float
        get() = sp.getFloat(KEY_VIZ_GRAVITY, 6.5f).coerceIn(1f, 15f)
        set(v) = sp.edit().putFloat(KEY_VIZ_GRAVITY, v.coerceIn(1f, 15f)).apply()

    /** 峰值悬停时长，单位是 **60fps 基准的帧数**（内部换算成秒，保证帧率无关） */
    var vizPeakHoldTicks: Int
        get() = sp.getInt(KEY_VIZ_PEAK_HOLD, 10).coerceIn(0, 90)
        set(v) = sp.edit().putInt(KEY_VIZ_PEAK_HOLD, v.coerceIn(0, 90)).apply()

    /** 是否画峰值条 */
    var vizShowPeak: Boolean
        get() = sp.getBoolean(KEY_VIZ_PEAK, true)
        set(v) = sp.edit().putBoolean(KEY_VIZ_PEAK, v).apply()

    /** EMA 平滑系数 0..1。越小越平滑但越迟钝，低于 0.3 会明显削弱打击感 */
    var vizEmaAlpha: Float
        get() = sp.getFloat(KEY_VIZ_EMA, 0.55f).coerceIn(0.1f, 1f)
        set(v) = sp.edit().putFloat(KEY_VIZ_EMA, v.coerceIn(0.1f, 1f)).apply()

    /** 律动柱是否开启「实时频谱频率自动对齐」（比对歌曲与律动频率并自动微调进度） */
    var vizLatencyAutoSync: Boolean
        get() = sp.getBoolean(KEY_VIZ_LATENCY_AUTO, true)
        set(v) = sp.edit().putBoolean(KEY_VIZ_LATENCY_AUTO, v).apply()

    /** 手动设置的律动柱相对偏移（ms，-500..+1000，步幅 50ms = 0.05s；相对歌曲实时播放进度） */
    var vizLatencyMs: Long
        get() = sp.getLong(KEY_VIZ_SYNC_OFFSET_MS, 0L).coerceIn(MIN_VIZ_OFFSET_MS, MAX_VIZ_OFFSET_MS)
        set(v) = sp.edit().putLong(KEY_VIZ_SYNC_OFFSET_MS, v.coerceIn(MIN_VIZ_OFFSET_MS, MAX_VIZ_OFFSET_MS)).apply()

    /** 在律动柱左下角显示实时帧率（排查性能用） */
    var vizShowFps: Boolean
        get() = sp.getBoolean(KEY_VIZ_FPS, false)
        set(v) = sp.edit().putBoolean(KEY_VIZ_FPS, v).apply()

    /**
     * 律动柱页面在歌名上方显示 3 行歌词。
     *
     * 默认**开**：那块本来就是空白，歌词填进去既有信息量又不挡可视化的主体
     * （只占 3 行，落在那条底部压暗的带子里）。没有歌词时不显示，不会留一行占位文字。
     */
    var vizShowLyrics: Boolean
        get() = sp.getBoolean(KEY_VIZ_LYRICS, true)
        set(v) = sp.edit().putBoolean(KEY_VIZ_LYRICS, v).apply()

    /** 律动柱页面底部是否显示上一曲 / 播放暂停 / 下一曲三个控制按钮（与歌词页三按钮同款样式） */
    var vizShowControls: Boolean
        get() = sp.getBoolean(KEY_VIZ_CONTROLS, true)
        set(v) = sp.edit().putBoolean(KEY_VIZ_CONTROLS, v).apply()

    // ===== 在线歌词 =====

    /**
     * 是否允许联网取歌词。默认打开。
     */
    var onlineLyricsEnabled: Boolean
        get() = sp.getBoolean(KEY_ONLINE_LYRICS, true)
        set(v) = sp.edit().putBoolean(KEY_ONLINE_LYRICS, v).apply()

    /** 歌词服务地址，默认 LrcAPI 的公开实例；可改成自建地址 */
    var lyricsApiBase: String
        get() = sp.getString(KEY_LYRICS_API, null) ?: "https://api.lrc.cx/lyrics"
        set(v) = sp.edit().putString(KEY_LYRICS_API, v).apply()

    /**
     * 歌词里的繁体自动转简体。默认开启 ——
     * 在线歌词源返回的不少是繁体，直接显示对简体用户不友好。
     * 只影响展示，缓存里存的仍是原始文本，关掉开关无需重新联网。
     */
    var lyricsConvertToSimplified: Boolean
        get() = sp.getBoolean(KEY_LYRICS_T2S, true)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_T2S, v).apply()

    /** 歌词字号（sp），范围 14~30 */
    var lyricsFontSizeSp: Int
        get() = sp.getInt(KEY_LYRICS_FONT, DEFAULT_LYRICS_FONT).coerceIn(14, 30)
        set(v) = sp.edit().putInt(KEY_LYRICS_FONT, v.coerceIn(14, 30)).apply()

    /**
     * 歌词要不要跟着背景自动调色（见 [LyricAdaptMode]）。
     *
     * 默认 [LyricAdaptMode.ALL] —— 这正是当初做这个功能的原因：封面透出来和歌词撞色时，
     * 撞的通常只是屏幕某一段的那几行。但它是**动用户选的那套配色**，所以能关。
     */
    var lyricsAdaptMode: LyricAdaptMode
        get() = LyricAdaptMode.fromId(sp.getString(KEY_LYRICS_ADAPT, null))
        set(v) = sp.edit().putString(KEY_LYRICS_ADAPT, v.id).apply()

    /** 全屏歌词手动指定颜色（ARGB Int；0 = 自动，默认 0 跟随皮肤与背景自适应）。 */
    var lyricsTextColorArgb: Int
        get() = sp.getInt(KEY_LYRICS_TEXT_COLOR, 0)
        set(v) = sp.edit().putInt(KEY_LYRICS_TEXT_COLOR, v).apply()

    /** 全屏歌词的展现模式，全局设置 */
    var lyricsStyle: LyricStyle
        get() = LyricStyle.fromId(sp.getString(KEY_LYRICS_STYLE, null))
        set(v) = sp.edit().putString(KEY_LYRICS_STYLE, v.id).apply()

    /** 「宣纸诗笺」模式下的三种构图状态 */
    var lyricsInkVariant: InkLyricVariant
        get() = InkLyricVariant.fromId(sp.getString(KEY_LYRICS_INK_VARIANT, null))
        set(v) = sp.edit().putString(KEY_LYRICS_INK_VARIANT, v.id).apply()

    /** 「宣纸诗笺」模式的纸底（跟随皮肤 / 生宣素笺 / 磁青洒金） */
    var lyricsInkPaper: InkPaperTheme
        get() = InkPaperTheme.fromId(sp.getString(KEY_LYRICS_INK_PAPER, null))
        set(v) = sp.edit().putString(KEY_LYRICS_INK_PAPER, v.id).apply()

    /** 「宣纸诗画」播放主界面是否显示封面与歌名之间的润墨歌词 */
    var inkPlayerShowLyrics: Boolean
        get() = sp.getBoolean(KEY_INK_PLAYER_SHOW_LYRICS, true)
        set(v) = sp.edit().putBoolean(KEY_INK_PLAYER_SHOW_LYRICS, v).apply()

    /** 「宣纸诗画」平板横屏右栏歌词排版对齐（左齐长卷 / 居中雅正），完全独立于手机全屏歌词三种模式 */
    var inkTabletLyricAlign: InkTabletLyricAlign
        get() = InkTabletLyricAlign.fromId(sp.getString(KEY_INK_TABLET_LYRIC_ALIGN, null))
        set(v) = sp.edit().putString(KEY_INK_TABLET_LYRIC_ALIGN, v.id).apply()

    /** 「宣纸诗画」播放主界面专属切歌动效（展卷墨雾 / 翻笺轻揭 / 云岚化景） */
    var inkSwitchMotion: InkSwitchMotion
        get() = InkSwitchMotion.fromId(sp.getString(KEY_INK_SWITCH_MOTION, null))
        set(v) = sp.edit().putString(KEY_INK_SWITCH_MOTION, v.id).apply()

    /** 应用级屏幕常亮（不锁屏），默认关闭。 */
    var keepScreenOn: Boolean
        get() = sp.getBoolean(KEY_APP_KEEP_SCREEN_ON, false)
        set(v) = sp.edit().putBoolean(KEY_APP_KEEP_SCREEN_ON, v).apply()

    /** 播放主界面封面下方内嵌歌词字号（12–24 sp，独立于全屏歌词字号） */
    var playerCoverLyricFontSizeSp: Int
        get() = sp.getInt(KEY_PLAYER_COVER_LYRIC_FONT, DEFAULT_PLAYER_COVER_LYRIC_FONT)
            .coerceIn(MIN_PLAYER_COVER_LYRIC_FONT, MAX_PLAYER_COVER_LYRIC_FONT)
        set(v) = sp.edit()
            .putInt(KEY_PLAYER_COVER_LYRIC_FONT, v.coerceIn(MIN_PLAYER_COVER_LYRIC_FONT, MAX_PLAYER_COVER_LYRIC_FONT))
            .apply()

    /**
     * 歌词页底部播放控制显不显示（三个按钮或悬浮播放器）。
     * 独立于展现模式 —— 四种模式都遵循这一个开关。
     */
    var lyricsPlaybar: Boolean
        get() = sp.getBoolean(KEY_LYRICS_PLAYBAR, false)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_PLAYBAR, v).apply()

    /** 新样式不改变旧开关；没有保存过样式的用户继续使用原有三个按钮。 */
    var lyricsPlaybarStyle: LyricPlaybarStyle
        get() = LyricPlaybarStyle.fromId(sp.getString(KEY_LYRICS_PLAYBAR_STYLE, null))
        set(v) = sp.edit().putString(KEY_LYRICS_PLAYBAR_STYLE, v.id).apply()

    /** 歌词页常亮：停留在歌词页时保持屏幕点亮，离开歌词页自动恢复 */
    var lyricsKeepScreenOn: Boolean
        get() = sp.getBoolean(KEY_LYRICS_KEEP_SCREEN_ON, false)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_KEEP_SCREEN_ON, v).apply()

    /** 隐藏普通播放页底部音量条；音效入口随之收进右上角「更多」菜单 */
    var playerHideVolumeBar: Boolean
        get() = sp.getBoolean(KEY_PLAYER_HIDE_VOLUME_BAR, false)
        set(v) = sp.edit().putBoolean(KEY_PLAYER_HIDE_VOLUME_BAR, v).apply()

    /**
     * 睡眠定时（倒计时模式）到点的 elapsedRealtime 时刻，0 = 未开启。
     * 落盘是为了进程被杀后服务重建时仍能恢复/执行定时关闭。
     */
    var sleepTimerDeadlineElapsed: Long
        get() = sp.getLong(KEY_SLEEP_TIMER_DEADLINE, 0L)
        set(v) = sp.edit().putLong(KEY_SLEEP_TIMER_DEADLINE, v).apply()

    /** 睡眠定时（播完当前曲模式）锚定的 mediaId，-1 = 未开启 */
    var sleepTimerAfterCurrentAnchor: Long
        get() = sp.getLong(KEY_SLEEP_TIMER_ANCHOR, -1L)
        set(v) = sp.edit().putLong(KEY_SLEEP_TIMER_ANCHOR, v).apply()

    /**
     * 歌词进度偏移，**按歌记忆**：不同歌的歌词源不同、偏差方向也不同，
     * 全局一个值会互相打架。正数 = 歌词比音频慢（提前显示），负数 = 歌词快了（推迟显示）。
     *
     * 渲染侧用 `positionMs - offset`，歌词整体提前/延后，不碰真实播放进度。
     * 存储是一张「歌名|歌手 → 毫秒」的表，落在一个 SP key 里；
     * 内存缓存一份：播放页的内嵌歌词每 500ms 随进度重组时都要读一次，不能每次都解析文本。
     */
    fun lyricsOffsetMs(title: String, artist: String): Long {
        loadOffsetsOnce()
        return offsetsCache[offsetKey(title, artist)] ?: 0L
    }

    /** 写入某首歌的歌词偏移；0 表示清除该歌的条目（防止表无限膨胀） */
    fun setLyricsOffsetMs(title: String, artist: String, ms: Long) {
        loadOffsetsOnce()
        val key = offsetKey(title, artist)
        val v = ms.coerceIn(-MAX_LYRICS_OFFSET_MS, MAX_LYRICS_OFFSET_MS)
        if (v == 0L) offsetsCache.remove(key) else offsetsCache[key] = v
        val text = offsetsCache.entries.joinToString("\n") { "${it.key}\t${it.value}" }
        sp.edit().putString(KEY_LYRICS_OFFSETS, text).apply()
    }

    private fun offsetKey(title: String, artist: String) =
        "${title.trim().replace('\t', ' ').replace('\n', ' ')}|${artist.trim().replace('\t', ' ').replace('\n', ' ')}"

    @Volatile
    private var offsetsLoaded = false
    private val offsetsCache = HashMap<String, Long>()

    private fun loadOffsetsOnce() {
        if (offsetsLoaded) return
        synchronized(offsetsCache) {
            if (offsetsLoaded) return
            sp.getString(KEY_LYRICS_OFFSETS, null)?.let { text ->
                for (line in text.split('\n')) {
                    val tab = line.indexOf('\t')
                    if (tab <= 0) continue
                    val ms = line.substring(tab + 1).trim().toLongOrNull() ?: continue
                    offsetsCache[line.substring(0, tab)] = ms
                }
            }
            offsetsLoaded = true
        }
    }

    // ===== 一次性迁移 =====

    /**
     * 把「默认值改了」这件事对**已经装过旧版本的用户**也生效。
     *
     * 只改 `getX()` 的默认值只对新装机有用：老用户的 SharedPreferences 里已经存了旧值，
     * 默认值根本不会被读到。所以这里显式搬一次，用标志位保证只做一次 ——
     * 之后用户在设置里怎么调，都不会被覆盖回来。
     *
     * 在 [com.sonance.player.SonanceApplication.onCreate] 里调用。
     */
    fun migrateOnce() {
        val ed = sp.edit()

        // 歌词字号：反馈偏小，整体抬 2sp。
        // 没写过字号的吃新默认 20sp（旧默认 18）；写过的一律 +2（夹在 14~30）。
        // 于是无论之前有没有手动调过，看到的都会比现在大 2。
        if (!sp.getBoolean(KEY_LYRICS_FONT_BUMPED, false)) {
            if (sp.contains(KEY_LYRICS_FONT)) {
                val v = sp.getInt(KEY_LYRICS_FONT, DEFAULT_LYRICS_FONT)
                ed.putInt(KEY_LYRICS_FONT, (v + 2).coerceIn(MIN_LYRICS_FONT, MAX_LYRICS_FONT))
            }
            ed.putBoolean(KEY_LYRICS_FONT_BUMPED, true)
        }

        // 歌词页背景：默认不再铺背景（模糊封面 / 渐变都不要）。
        // 之前选过样式的用户也一并清成「关闭」。
        if (!sp.getBoolean(KEY_GLASS_CLEARED, false)) {
            if (sp.contains(KEY_GLASS_STYLE)) {
                ed.putInt(KEY_GLASS_STYLE, GlassStyle.OFF.ordinal)
            }
            ed.putBoolean(KEY_GLASS_CLEARED, true)
        }

        ed.apply()
    }

    /**
     * 只读导出当前设置 → `Android/data/<包名>/files/settings_baseline.json`。
     *
     * 入口在设置「关于」长按版本号。导出内容只包含 [SettingsBaseline.specs]
     * 白名单里的外观/行为偏好，不含路径、播放现场、收藏歌单等设备相关数据。
     */
    fun exportSettingsBaseline(context: Context): java.io.File? =
        SettingsBaseline.export(context.applicationContext, rawPrefs)

    // ===== 歌词页背景玻璃 =====

    /**
     * 玻璃样式：[GlassStyle] 的 ordinal。
     *
     * 默认是**关闭**：歌词页不铺背景。想要的话在设置里打开（见 [migrateOnce]）。
     */
    var glassStyle: Int
        get() = sp.getInt(KEY_GLASS_STYLE, GlassStyle.OFF.ordinal)
        set(v) = sp.edit().putInt(KEY_GLASS_STYLE, v).apply()

    /** 模糊半径 dp，0~80 */
    var glassBlurDp: Int
        get() = sp.getInt(KEY_GLASS_BLUR, GlassStyle.NORMAL.defaultBlurDp).coerceIn(0, 80)
        set(v) = sp.edit().putInt(KEY_GLASS_BLUR, v.coerceIn(0, 80)).apply()

    /** 背景可见度 0~100 */
    var glassVisibility: Int
        get() = sp.getInt(KEY_GLASS_VIS, GlassStyle.NORMAL.defaultVisibility).coerceIn(0, 100)
        set(v) = sp.edit().putInt(KEY_GLASS_VIS, v.coerceIn(0, 100)).apply()

    // ===== 沉浸皮肤主界面背景（与歌词页那套玻璃设置相互独立）=====

    /** 沉浸主界面玻璃样式：[GlassStyle] 的 ordinal（OFF = 不铺封面背景，退回纯色深底） */
    var shellGlassStyle: Int
        get() = sp.getInt(KEY_SHELL_GLASS_STYLE, GlassStyle.LIQUID.ordinal)
        set(v) = sp.edit().putInt(KEY_SHELL_GLASS_STYLE, v).apply()

    /** 沉浸主界面模糊半径 0~80dp（默认 40 = 原写死值） */
    var shellGlassBlurDp: Int
        get() = sp.getInt(KEY_SHELL_GLASS_BLUR, 40).coerceIn(0, 80)
        set(v) = sp.edit().putInt(KEY_SHELL_GLASS_BLUR, v.coerceIn(0, 80)).apply()

    /** 沉浸主界面背景可见度 0~100（默认 100 = 原写死值） */
    var shellGlassVisibility: Int
        get() = sp.getInt(KEY_SHELL_GLASS_VIS, 100).coerceIn(0, 100)
        set(v) = sp.edit().putInt(KEY_SHELL_GLASS_VIS, v.coerceIn(0, 100)).apply()

    /** 列表/主界面自定义上传背景图片 */
    var customShellBgEnabled: Boolean
        get() = sp.getBoolean(KEY_CUSTOM_SHELL_BG_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_CUSTOM_SHELL_BG_ENABLED, v).apply()

    var customShellBgRev: Long
        get() = sp.getLong(KEY_CUSTOM_SHELL_BG_REV, 0L)
        set(v) = sp.edit().putLong(KEY_CUSTOM_SHELL_BG_REV, v).apply()

    var customShellBgBlurDp: Int
        get() = sp.getInt(KEY_CUSTOM_SHELL_BG_BLUR, 6).coerceIn(0, 32)
        set(v) = sp.edit().putInt(KEY_CUSTOM_SHELL_BG_BLUR, v.coerceIn(0, 32)).apply()

    var customShellBgDimPct: Int
        get() = sp.getInt(KEY_CUSTOM_SHELL_BG_DIM, 38).coerceIn(0, 85)
        set(v) = sp.edit().putInt(KEY_CUSTOM_SHELL_BG_DIM, v.coerceIn(0, 85)).apply()

    /** 播放主界面自定义上传背景图片 */
    var customPlayerBgEnabled: Boolean
        get() = sp.getBoolean(KEY_CUSTOM_PLAYER_BG_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_CUSTOM_PLAYER_BG_ENABLED, v).apply()

    var customPlayerBgRev: Long
        get() = sp.getLong(KEY_CUSTOM_PLAYER_BG_REV, 0L)
        set(v) = sp.edit().putLong(KEY_CUSTOM_PLAYER_BG_REV, v).apply()

    var customPlayerBgBlurDp: Int
        get() = sp.getInt(KEY_CUSTOM_PLAYER_BG_BLUR, 8).coerceIn(0, 32)
        set(v) = sp.edit().putInt(KEY_CUSTOM_PLAYER_BG_BLUR, v.coerceIn(0, 32)).apply()

    var customPlayerBgDimPct: Int
        get() = sp.getInt(KEY_CUSTOM_PLAYER_BG_DIM, 42).coerceIn(0, 85)
        set(v) = sp.edit().putInt(KEY_CUSTOM_PLAYER_BG_DIM, v.coerceIn(0, 85)).apply()

    // ===== 律动柱页背景（与歌词页同一套玻璃参数，但各自独立可调）=====

    /**
     * 律动柱页的背景原来只有一条「底色 → 表面色 → 底色」的渐变，看久了很单调。
     * 这里给它和歌词页一样的玻璃背景（糊开的封面 + 遮罩），曲线和柱体压在上面。
     *
     * 之所以**不和歌词页共用一份设置**：律动柱页要的是"背景有东西但别抢戏"，
     * 通常比歌词页压得更暗，共用一份会顾此失彼。
     */
    var vizGlassStyle: Int
        get() = sp.getInt(KEY_VIZ_GLASS_STYLE, GlassStyle.NORMAL.ordinal)
        set(v) = sp.edit().putInt(KEY_VIZ_GLASS_STYLE, v).apply()

    var vizGlassBlurDp: Int
        get() = sp.getInt(KEY_VIZ_GLASS_BLUR, GlassStyle.NORMAL.defaultBlurDp).coerceIn(0, 80)
        set(v) = sp.edit().putInt(KEY_VIZ_GLASS_BLUR, v.coerceIn(0, 80)).apply()

    var vizGlassVisibility: Int
        get() = sp.getInt(KEY_VIZ_GLASS_VIS, GlassStyle.NORMAL.defaultVisibility).coerceIn(0, 100)
        set(v) = sp.edit().putInt(KEY_VIZ_GLASS_VIS, v.coerceIn(0, 100)).apply()

    // ===== 迷你播放条（列表页底部那个「正在播放」）=====

    /** 形态：[MiniPlayerStyle] 的 ordinal。默认悬浮卡片。 */
    var miniPlayerStyle: Int
        get() = sp.getInt(KEY_MINI_STYLE, MiniPlayerStyle.FLOAT.ordinal)
        set(v) = sp.edit().putInt(KEY_MINI_STYLE, v).apply()

    /** 悬浮卡片的玻璃样式：[GlassStyle] 的 ordinal */
    var miniGlassStyle: Int
        get() = sp.getInt(KEY_MINI_GLASS_STYLE, GlassStyle.NORMAL.ordinal)
        set(v) = sp.edit().putInt(KEY_MINI_GLASS_STYLE, v).apply()

    var miniGlassBlurDp: Int
        get() = sp.getInt(KEY_MINI_GLASS_BLUR, GlassStyle.NORMAL.defaultBlurDp).coerceIn(0, 80)
        set(v) = sp.edit().putInt(KEY_MINI_GLASS_BLUR, v.coerceIn(0, 80)).apply()

    var miniGlassVisibility: Int
        get() = sp.getInt(KEY_MINI_GLASS_VIS, GlassStyle.NORMAL.defaultVisibility).coerceIn(0, 100)
        set(v) = sp.edit().putInt(KEY_MINI_GLASS_VIS, v.coerceIn(0, 100)).apply()

    /**
     * 卡片自身底色的不透明度 0~100。
     *
     * 和「透出」不是一回事：透出调的是**封面糊开那层**露多少，
     * 这里调的是卡片底色盖多实 —— 调到 0 就只剩玻璃和投影，卡片几乎"消失"。
     */
    var miniCardOpacity: Int
        get() = sp.getInt(KEY_MINI_OPACITY, 82).coerceIn(0, 100)
        set(v) = sp.edit().putInt(KEY_MINI_OPACITY, v.coerceIn(0, 100)).apply()

    /**
     * 是否把歌词发布到系统的 `MediaMetadata["lyricInfo"]`。
     *
     * 打开后 ColorOS / OPlus 的原生锁屏歌词页就能显示逐行歌词（小米/华为等
     * 不支持这个字段的机型会直接忽略，没有副作用）。
     * 只发**逐行**时间轴，且只用手上已有的歌词（内嵌 / 本地缓存），不会为它联网。
     */
    var lockScreenLyrics: Boolean
        get() = sp.getBoolean(KEY_LOCK_LYRICS, true)
        set(v) = sp.edit().putBoolean(KEY_LOCK_LYRICS, v).apply()

    /** 是否已主动发起过一次系统通知权限申请（避免覆盖安装或只授了存储权限时漏掉控制中心权限弹窗）。 */
    var hasRequestedNotificationPermission: Boolean
        get() = sp.getBoolean(KEY_ASKED_NOTIFY_PERM, false)
        set(v) = sp.edit().putBoolean(KEY_ASKED_NOTIFY_PERM, v).apply()

    /** 桌面歌词（悬浮窗逐行歌词）总开关 */
    var desktopLyricsEnabled: Boolean
        get() = sp.getBoolean(KEY_DESKTOP_LYRICS_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_DESKTOP_LYRICS_ENABLED, v).apply()

    /** 桌面歌词锁定（锁定后手势穿透，从通知栏解锁） */
    var desktopLyricsLocked: Boolean
        get() = sp.getBoolean(KEY_DESKTOP_LYRICS_LOCKED, false)
        set(v) = sp.edit().putBoolean(KEY_DESKTOP_LYRICS_LOCKED, v).apply()

    /** 桌面歌词字号 (sp)，大范围可调（12~120） */
    var desktopLyricsFontSizeSp: Int
        get() = sp.getInt(KEY_DESKTOP_LYRICS_FONT_SIZE, 18).coerceIn(12, 120)
        set(v) = sp.edit().putInt(KEY_DESKTOP_LYRICS_FONT_SIZE, v.coerceIn(12, 120)).apply()

    /** 桌面歌词保存的 X 轴坐标（px，旧版 START 坐标保留兼容） */
    var desktopLyricsX: Int
        get() = sp.getInt(KEY_DESKTOP_LYRICS_X, -1)
        set(v) = sp.edit().putInt(KEY_DESKTOP_LYRICS_X, v).apply()

    /** 桌面歌词相对对齐基准边的水平偏移（px，默认 0 严格居中） */
    var desktopLyricsOffsetX: Int
        get() = sp.getInt(KEY_DESKTOP_LYRICS_OFFSET_X, 0)
        set(v) = sp.edit().putInt(KEY_DESKTOP_LYRICS_OFFSET_X, v).apply()

    /** 桌面歌词保存的 Y 轴坐标（px） */
    var desktopLyricsY: Int
        get() = sp.getInt(KEY_DESKTOP_LYRICS_Y, -1)
        set(v) = sp.edit().putInt(KEY_DESKTOP_LYRICS_Y, v).apply()

    /** 桌面歌词对齐方式：0 = 居中，1 = 居左，2 = 居右 */
    var desktopLyricsAlign: Int
        get() = sp.getInt(KEY_DESKTOP_LYRICS_ALIGN, 0).coerceIn(0, 2)
        set(v) = sp.edit().putInt(KEY_DESKTOP_LYRICS_ALIGN, v.coerceIn(0, 2)).apply()

    /** 桌面歌词背景模式：NONE("none", 无背景), LIGHT("light", 浅色半透明), DARK("dark", 深色半透明) */
    var desktopLyricsBgMode: String
        get() = sp.getString(KEY_DESKTOP_LYRICS_BG_MODE, "none") ?: "none"
        set(v) = sp.edit().putString(KEY_DESKTOP_LYRICS_BG_MODE, v).apply()

    /** 桌面歌词文字颜色（ARGB）；0 = 跟随背景模式自带配色；-1 = 跟随专辑封面色彩 */
    var desktopLyricsTextColor: Int
        get() = sp.getInt(KEY_DESKTOP_LYRICS_TEXT_COLOR, 0)
        set(v) = sp.edit().putInt(KEY_DESKTOP_LYRICS_TEXT_COLOR, v).apply()

    /** 状态栏歌词扩展（HyperLyric / LyricGetter 标准广播） */
    var externalLyricsEnabled: Boolean
        get() = sp.getBoolean(KEY_EXTERNAL_LYRICS_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_EXTERNAL_LYRICS_ENABLED, v).apply()

    /** 摇一摇切歌总开关 */
    var shakeNextEnabled: Boolean
        get() = sp.getBoolean(KEY_SHAKE_NEXT_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_SHAKE_NEXT_ENABLED, v).apply()

    /** 息屏状态下允许摇一摇切歌 */
    var shakeScreenOffEnabled: Boolean
        get() = sp.getBoolean(KEY_SHAKE_SCREEN_OFF_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_SHAKE_SCREEN_OFF_ENABLED, v).apply()

    /** 摇一摇防口袋误触（距离传感器遮挡时屏蔽触发） */
    var shakePocketGuardEnabled: Boolean
        get() = sp.getBoolean(KEY_SHAKE_POCKET_GUARD_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_SHAKE_POCKET_GUARD_ENABLED, v).apply()

    /** 摇一摇切歌灵敏度：0 = 低（防误触），1 = 中（推荐），2 = 高 */
    var shakeSensitivity: Int
        get() = sp.getInt(KEY_SHAKE_SENSITIVITY, 1).coerceIn(0, 2)
        set(v) = sp.edit().putInt(KEY_SHAKE_SENSITIVITY, v.coerceIn(0, 2)).apply()

    /** 悬浮卡片距屏幕底部的留白 (dp)，默认 10 */
    var miniFloatBottomDp: Int
        get() = sp.getInt(KEY_MINI_FLOAT_BOTTOM_DP, 10).coerceIn(0, 48)
        set(v) = sp.edit().putInt(KEY_MINI_FLOAT_BOTTOM_DP, v.coerceIn(0, 48)).apply()

    /** 悬浮卡片圆角 (dp)，默认 22 */
    var miniFloatCornerDp: Int
        get() = sp.getInt(KEY_MINI_FLOAT_CORNER_DP, 22).coerceIn(0, 40)
        set(v) = sp.edit().putInt(KEY_MINI_FLOAT_CORNER_DP, v.coerceIn(0, 40)).apply()

    /** 悬浮卡片是否开启上下圆角独立调节 */
    var miniFloatCornerIndependent: Boolean
        get() = sp.getBoolean(KEY_MINI_FLOAT_CORNER_INDEPENDENT, false)
        set(v) = sp.edit().putBoolean(KEY_MINI_FLOAT_CORNER_INDEPENDENT, v).apply()

    /** 悬浮卡片顶部圆角 (dp)，开启独立调节时生效 */
    var miniFloatTopCornerDp: Int
        get() = sp.getInt(KEY_MINI_FLOAT_TOP_CORNER_DP, miniFloatCornerDp).coerceIn(0, 40)
        set(v) = sp.edit().putInt(KEY_MINI_FLOAT_TOP_CORNER_DP, v.coerceIn(0, 40)).apply()

    /** 悬浮卡片底部圆角 (dp)，开启独立调节时生效 */
    var miniFloatBottomCornerDp: Int
        get() = sp.getInt(KEY_MINI_FLOAT_BOTTOM_CORNER_DP, miniFloatCornerDp).coerceIn(0, 40)
        set(v) = sp.edit().putInt(KEY_MINI_FLOAT_BOTTOM_CORNER_DP, v.coerceIn(0, 40)).apply()

    /** 悬浮卡片内封面圆角 (dp)，默认 10 */
    var miniCoverCornerDp: Int
        get() = sp.getInt(KEY_MINI_COVER_CORNER_DP, 10).coerceIn(0, 28)
        set(v) = sp.edit().putInt(KEY_MINI_COVER_CORNER_DP, v.coerceIn(0, 28)).apply()

    /** 悬浮卡片左右边距 (dp)，默认 12 */
    var miniFloatSideMarginDp: Int
        get() = sp.getInt(KEY_MINI_FLOAT_SIDE_MARGIN_DP, 12).coerceIn(4, 28)
        set(v) = sp.edit().putInt(KEY_MINI_FLOAT_SIDE_MARGIN_DP, v.coerceIn(4, 28)).apply()

    /**
     * 悬浮卡片上的进度怎么显示：[MiniProgressStyle] 的 ordinal。
     *
     * 环和线同时开着会重复（一个进度说两遍），默认只留环 —— 玻璃卡片上环更自然。
     */
    var miniProgressStyle: Int
        get() = sp.getInt(KEY_MINI_PROGRESS, MiniProgressStyle.RING.ordinal)
        set(v) = sp.edit().putInt(KEY_MINI_PROGRESS, v).apply()

    /** 悬浮卡片歌手行下方是否显示「当前进度 / 总时长」数字时间。默认开启。 */
    var miniShowTime: Boolean
        get() = sp.getBoolean(KEY_MINI_SHOW_TIME, true)
        set(v) = sp.edit().putBoolean(KEY_MINI_SHOW_TIME, v).apply()

    /** 悬浮卡片丝绸声浪律动开关。默认关闭（省电）。 */
    var miniVisualizerEnabled: Boolean
        get() = sp.getBoolean(KEY_MINI_VISUALIZER_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_MINI_VISUALIZER_ENABLED, v).apply()

    /** 悬浮卡片横向手势模式（横滑切歌+长按拖进度 / 横滑直接拖进度）。 */
    var miniHorizontalGesture: String
        get() = sp.getString(KEY_MINI_HORIZONTAL_GESTURE, "swipe_track") ?: "swipe_track"
        set(v) = sp.edit().putString(KEY_MINI_HORIZONTAL_GESTURE, v).apply()

    /** 悬浮卡片实时透底材质风格（柔光玻璃 / 轻透磨砂 / 原有样式）。默认柔光玻璃。 */
    var miniBackdropMaterial: String
        get() = sp.getString(KEY_MINI_BACKDROP_MATERIAL, "liquid_glass") ?: "liquid_glass"
        set(v) = sp.edit().putString(KEY_MINI_BACKDROP_MATERIAL, v).apply()

    /**
     * 悬浮卡片左右滑动切歌时的动效样式：[MiniSwipeStyle] 的 ordinal。
     * 默认整卡滑动；也支持保留外圈底座槽、内卡在槽内带圆角滑动渐隐。
     */
    var miniSwipeStyle: Int
        get() = sp.getInt(KEY_MINI_SWIPE_STYLE, MiniSwipeStyle.WHOLE_CARD.ordinal)
        set(v) = sp.edit().putInt(KEY_MINI_SWIPE_STYLE, v).apply()

    /**
     * 左右滑动切歌的触发阈值，单位是**卡宽的百分比**。
     *
     * 两个方向分开存，因为手感本来就不不对称：大多数人右手持机，
     * "从右往左"（左滑）顺手，拇指一摆就到；反过来"从左往右"要往回够，
     * 同样的距离划不满 —— 所以右滑的默认阈值比左滑低。
     */
    var miniSwipeLeftPct: Int
        get() = sp.getInt(KEY_MINI_SWIPE_LEFT, 20).coerceIn(5, 60)
        set(v) = sp.edit().putInt(KEY_MINI_SWIPE_LEFT, v.coerceIn(5, 60)).apply()

    var miniSwipeRightPct: Int
        get() = sp.getInt(KEY_MINI_SWIPE_RIGHT, 12).coerceIn(5, 60)
        set(v) = sp.edit().putInt(KEY_MINI_SWIPE_RIGHT, v.coerceIn(5, 60)).apply()

    /** 悬浮条高度倍数（×100，100~200）。只加高卡片，不改里面的元素 */
    var miniHeightScale: Int
        get() = sp.getInt(KEY_MINI_HEIGHT, 100).coerceIn(100, 200)
        set(v) = sp.edit().putInt(KEY_MINI_HEIGHT, v.coerceIn(100, 200)).apply()

    /** 悬浮条里封面的大小倍数（×100，100~200） */
    var miniCoverScale: Int
        get() = sp.getInt(KEY_MINI_COVER, 100).coerceIn(100, 200)
        set(v) = sp.edit().putInt(KEY_MINI_COVER, v.coerceIn(100, 200)).apply()

    // ===== 列表外观 =====

    /** 列表行的分隔方式：[ListRowStyle] 的 ordinal。默认细分隔线 */
    var listRowStyle: Int
        get() = sp.getInt(KEY_LIST_ROW_STYLE, ListRowStyle.DIVIDER.ordinal)
        set(v) = sp.edit().putInt(KEY_LIST_ROW_STYLE, v).apply()

    /** 列表封面的缩放倍数：[ListCoverScale] 的 ordinal。默认 1.2 倍 */
    var listCoverScale: Int
        get() = sp.getInt(KEY_LIST_COVER_SCALE, ListCoverScale.X12.ordinal)
        set(v) = sp.edit().putInt(KEY_LIST_COVER_SCALE, v).apply()

    /** 隐藏列表行首的序号（正在播放的均衡器动画仍然保留）。默认显示 */
    var hideListIndex: Boolean
        get() = sp.getBoolean(KEY_HIDE_LIST_INDEX, false)
        set(v) = sp.edit().putBoolean(KEY_HIDE_LIST_INDEX, v).apply()

    /** 隐藏列表行尾的时长。默认显示 */
    var hideListDuration: Boolean
        get() = sp.getBoolean(KEY_HIDE_LIST_DURATION, false)
        set(v) = sp.edit().putBoolean(KEY_HIDE_LIST_DURATION, v).apply()

    /** 在列表每首歌第三行显示播放次数。默认关闭 */
    var showListPlayCount: Boolean
        get() = sp.getBoolean(KEY_SHOW_LIST_PLAY_COUNT, false)
        set(v) = sp.edit().putBoolean(KEY_SHOW_LIST_PLAY_COUNT, v).apply()

    // ===== 播放页 Hi-Res 小金标 =====

    /** 强制开启小金标：开启时沿用原逻辑统一展示 Hi·Res 小金标；关闭时严格按真实规格分级显示（默认关闭） */
    var hiResBadgeEnabled: Boolean
        get() = sp.getBoolean(KEY_HIRES_BADGE_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_HIRES_BADGE_ENABLED, v).apply()

    /** 小金标尺寸：[HiResBadgeSize] 的 ordinal（0=小 1=中 2=大，默认中） */
    var hiResBadgeSize: Int
        get() = sp.getInt(KEY_HIRES_BADGE_SIZE, HiResBadgeSize.MEDIUM.ordinal)
        set(v) = sp.edit().putInt(KEY_HIRES_BADGE_SIZE, v).apply()

    /** 播放页进度条末端彗尾流光特效开关（默认开启） */
    var progressBarGlowEnabled: Boolean
        get() = sp.getBoolean(KEY_PROGRESS_BAR_GLOW, true)
        set(v) = sp.edit().putBoolean(KEY_PROGRESS_BAR_GLOW, v).apply()

    /** 播放页进度条流光风格 ID（默认音爆马赫锥） */
    var progressGlowStyle: String
        get() = sp.getString(KEY_PROGRESS_GLOW_STYLE, "plasma") ?: "plasma"
        set(v) = sp.edit().putString(KEY_PROGRESS_GLOW_STYLE, v).apply()

    // ===== 顶栏品牌 =====

    /**
     * 顶栏标题左边那个小方块的图案（[AppIcons] 的 id）。
     *
     * ⚠️ 和 [appIconId] 不是一回事：那个换的是**桌面启动器**图标，
     * 这个只换应用内部的顶栏 logo，不影响桌面。
     */
    var topBarLogoId: String
        get() = sp.getString(KEY_TOP_BAR_LOGO, null) ?: ""
        set(v) = sp.edit().putString(KEY_TOP_BAR_LOGO, v).apply()

    /**
     * 拖动右侧快速滚动条时是否给震动反馈。
     *
     * 默认开启：长列表里拖滚动条是"盲操作"，没有触觉反馈很难判断拖了多远。
     * 关掉它的人通常是嫌震动烦，或者手机马达是转子式的（手感差）。
     */
    var scrollHapticEnabled: Boolean
        get() = sp.getBoolean(KEY_SCROLL_HAPTIC, true)
        set(v) = sp.edit().putBoolean(KEY_SCROLL_HAPTIC, v).apply()

    /**
     * 「全部歌曲」右侧轨道用哪一种：true = A–Z 字母索引，false = 原来的比例滑块。
     *
     * 两者**共用同一个右侧位置**、同一时刻只渲染一个。并列摆放会抢同一条竖直
     * 手势区，还会压住行尾的收藏按钮，所以做成一个二选一的开关而不是两套组件叠加。
     * 字母索引只在「列表按文本字段有序」时生效，其余场景自动回落到滑块。
     */
    var rightRailLetters: Boolean
        get() = sp.getBoolean(KEY_RIGHT_RAIL_LETTERS, true)
        set(v) = sp.edit().putBoolean(KEY_RIGHT_RAIL_LETTERS, v).apply()

    // ===== B 站缓存 =====

    /**
     * B 站缓存视频的播放模式。默认**列表循环**（复试 1：与音乐播放器一致的初始选择）。
     *
     * 存的是 ordinal，取的时候夹一层范围检查 —— 哪天枚举顺序变了、或者
     * 读到越界值，直接退回默认而不是崩。
     */
    var biliPlayMode: Int
        get() = sp.getInt(KEY_BILI_PLAY_MODE, 1)
        set(v) = sp.edit().putInt(KEY_BILI_PLAY_MODE, v).apply()

    /**
     * 画面提亮档位：0=关 1=弱 2=中 3=强（对应 gain 1.0/1.15/1.30/1.45）。
     *
     * 和播放模式一样存 ordinal 并夹范围：跨视频、跨会话沿用，
     * 用户调一次就该一直是那个档，切视频不重置。
     */
    var biliBrightnessGain: Int
        get() = sp.getInt(KEY_BILI_BRIGHTNESS_GAIN, 0).coerceIn(0, 3)
        set(v) = sp.edit().putInt(KEY_BILI_BRIGHTNESS_GAIN, v.coerceIn(0, 3)).apply()

    /**
     * B 站播放页操作菜单**被用户拖动后的位置**，存的是菜单中心点的屏幕比例（0~1）。
     *
     * -1 = 还没拖过。按比例存是为了横竖屏、不同分辨率下位置不跑偏；
     * 跨视频、跨会话都沿用，切换视频或重进页面不会把它重置回屏幕正中。
     */
    var biliMenuX: Float
        get() = sp.getFloat(KEY_BILI_MENU_X, -1f)
        set(v) = sp.edit().putFloat(KEY_BILI_MENU_X, v.coerceIn(0f, 1f)).apply()

    var biliMenuY: Float
        get() = sp.getFloat(KEY_BILI_MENU_Y, -1f)
        set(v) = sp.edit().putFloat(KEY_BILI_MENU_Y, v.coerceIn(0f, 1f)).apply()

    /** 用户是否手动拖过菜单。没拖过时按「上次点击锚点」定位，拖动后固定用拖动位置 */
    var biliMenuDragged: Boolean
        get() = sp.getBoolean(KEY_BILI_MENU_DRAGGED, false)
        set(v) = sp.edit().putBoolean(KEY_BILI_MENU_DRAGGED, v).apply()

    /**
     * 菜单**上次出现时的点击锚点**（屏幕比例）。用户没拖过菜单时，下次显示就落在
     * 这个锚点上 —— 这样"上次点哪儿、菜单就在哪儿"，而不是每次回到屏幕中央。
     */
    var biliMenuAnchorX: Float
        get() = sp.getFloat(KEY_BILI_MENU_ANCHOR_X, -1f)
        set(v) = sp.edit().putFloat(KEY_BILI_MENU_ANCHOR_X, v.coerceIn(0f, 1f)).apply()

    var biliMenuAnchorY: Float
        get() = sp.getFloat(KEY_BILI_MENU_ANCHOR_Y, -1f)
        set(v) = sp.edit().putFloat(KEY_BILI_MENU_ANCHOR_Y, v.coerceIn(0f, 1f)).apply()

    /**
     * 视频浮窗中心点的屏幕比例（0~1），-1 = 还没拖过。
     *
     * 和 [biliMenuX] 一样按比例存：换分辨率、横竖屏后位置不会跑到屏幕外。
     */
    var biliFloatX: Float
        get() = sp.getFloat(KEY_BILI_FLOAT_X, -1f)
        set(v) = sp.edit().putFloat(KEY_BILI_FLOAT_X, v.coerceIn(0f, 1f)).apply()

    var biliFloatY: Float
        get() = sp.getFloat(KEY_BILI_FLOAT_Y, -1f)
        set(v) = sp.edit().putFloat(KEY_BILI_FLOAT_Y, v.coerceIn(0f, 1f)).apply()

    /**
     * 锁屏 / 切后台时是否继续播放视频音频。默认关闭（与音乐不同，视频默认不该在后台偷偷出声）。
     *
     * 状态持久化：用户改一次，下次冷启动保持上次选择。
     */
    var biliBackgroundPlay: Boolean
        get() = sp.getBoolean(KEY_BILI_BACKGROUND_PLAY, false)
        set(v) = sp.edit().putBoolean(KEY_BILI_BACKGROUND_PLAY, v).apply()

    // ===== 在线封面（默认打开，与在线歌词同一步调）=====

    var onlineCoverEnabled: Boolean
        get() = sp.getBoolean(KEY_COVER_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_COVER_ENABLED, v).apply()

    /** 手动指定过的封面：songId → 图片 URL（覆盖自动匹配的结果） */
    fun pinnedCoverUrl(songId: Long): String? = sp.getString("$KEY_COVER_PIN$songId", null)

    fun pinCoverUrl(songId: Long, url: String?) {
        if (url == null) sp.edit().remove("$KEY_COVER_PIN$songId").apply()
        else sp.edit().putString("$KEY_COVER_PIN$songId", url).apply()
    }

    // ===== 在线音乐（默认打开，与在线歌词 / 在线封面同一步调）=====

    /**
     * 是否启用在线音源（搜索 + 播放）。默认打开。
     *
     * 关掉时「在线音乐」页只显示一个开启入口，**不发任何网络请求**。
     */
    var onlineMusicEnabled: Boolean
        get() = sp.getBoolean(KEY_ONLINE_MUSIC, true)
        set(v) = sp.edit().putBoolean(KEY_ONLINE_MUSIC, v).apply()

    /**
     * 是否已经给用户看过「左右滑动切换」的提示。
     *
     * 只提示一次：滑动是隐藏功能，新用户第一次进来不给提示就永远发现不了；
     * 但每次进来都提示又很烦，所以只记一个"已看过"。
     */
    var pagerHintShown: Boolean
        get() = sp.getBoolean(KEY_PAGER_HINT, false)
        set(v) = sp.edit().putBoolean(KEY_PAGER_HINT, v).apply()

    /**
     * 三页列表（全部 / 最近 / 收藏）各自的滚动位置。
     *
     * 形如 `"12:340|0:0|3:18"` = 每页的「首个可见项下标 : 像素偏移」。
     * 跨进程重启也要留住 —— 否则杀掉应用再进来，列表又从头开始，
     * 而用户明明是听着歌翻到中间才退出的。
     *
     * 存首项而不是"当前歌曲"：用户自己滚到哪就是哪，这是他上一次真正的位置。
     */
    var libraryScroll: String
        get() = sp.getString(KEY_LIBRARY_SCROLL, "") ?: ""
        set(v) = sp.edit().putString(KEY_LIBRARY_SCROLL, v).apply()

    /**
     * 顶栏标题显示的应用名。
     *
     * 顶栏原来跟着页签走（"全部歌曲 · 共 N 首 · 21 小时"），每次切页文字都在变；
     * 固定成应用名之后它才是"这是哪个应用"的锚点。允许用户改 —— 想显示
     * 自己起的名字（比如"我的音乐"）也随他。
     *
     * 从未设置过（null）回退到 "Sonance"；用户**显式存空**（""）则保持空，
     * 顶栏据此收起名称、不占空间（见 #108）。
     */
    var appDisplayName: String
        get() = sp.getString(KEY_APP_NAME, null) ?: "Sonance"
        set(v) = sp.edit().putString(KEY_APP_NAME, v.trim()).apply()

    /**
     * 选中的音源 id（见 [OnlineSources]）。
     *
     * 存字符串而不是下标：若旧版本持久化了已下线的插件 id，自动回退到当前可用默认音源。
     */
    var onlineSourceId: String
        get() = sp.getString(KEY_ONLINE_SOURCE, null)
            ?.takeIf { saved -> OnlineSources.all.any { it.id == saved } }
            ?: OnlineSources.all.firstOrNull()?.id.orEmpty()
        set(v) = sp.edit().putString(KEY_ONLINE_SOURCE, v).apply()

    /**
     * 在线搜索结果里，把**播不了的**过滤掉。**默认关闭**。
     *
     * 以前默认开，代价是"搜不到全部"：实测搜「晴天」有 335 条，其中绝大多数是
     * 会员曲目，被这个开关整条隐藏了 —— 用户以为网易云没有这些歌。
     * 现在默认如实展示，播不了的打徽标（VIP / 无版权），点了会给出明确原因。
     *
     * 只影响**显示**，不影响结果集本身、也不影响分页条数。
     */
    var onlineHideUnplayable: Boolean
        get() = sp.getBoolean(KEY_ONLINE_HIDE_UNPLAYABLE, false)
        set(v) = sp.edit().putBoolean(KEY_ONLINE_HIDE_UNPLAYABLE, v).apply()

    /**
     * 播放音质档位（[com.sonance.player.data.netease.NeteaseLevel] 的 id）。
     *
     * 默认 `exhigh`：未登录也有意义（实测免费歌匿名就能拿 320k），
     * 登录会员后可以在设置里往上选无损 / Hi-Res。
     *
     * **下载音质跟随这个值** —— 定过的交互是"听什么存什么"，
     * 不单独维护第二个档位，省得两边不一致。
     */
    var onlineQuality: String
        get() = sp.getString(KEY_ONLINE_QUALITY, null).orEmpty().ifBlank { "exhigh" }
        set(v) = sp.edit().putString(KEY_ONLINE_QUALITY, v).apply()

    /**
     * 独立下载音质（内置网易云）；空字符串表示「未单独设置，跟随播放音质 [onlineQuality]」。
     */
    var onlineDownloadQuality: String
        get() = sp.getString(KEY_ONLINE_DOWNLOAD_QUALITY, null).orEmpty()
        set(v) = sp.edit().putString(KEY_ONLINE_DOWNLOAD_QUALITY, v).apply()

    // ===== 在线搜索历史 =====

    /**
     * 最近搜过的词，**最新的在前**，最多 [MAX_ONLINE_HISTORY] 个。
     *
     * 词与词之间用换行分隔 —— 搜索词来自单行输入框，正常不会有换行；
     * 万一粘贴进来的词带换行，存之前会先剥掉。
     */
    fun onlineHistory(): List<String> = readHistory(KEY_ONLINE_HISTORY)

    /**
     * 记一次搜索。
     *
     * **去重并把这条提到最前** —— 同一个词搜第二次，它应该还在原来的位置上吗？
     * 不该，用户现在关心的就是它。
     *
     * 只存 [MAX_ONLINE_HISTORY] 个：再多这一行就翻不动了，而且没人会翻回去用。
     */
    fun pushOnlineHistory(term: String) {
        val next = nextOnlineHistory(onlineHistory(), term, MAX_ONLINE_HISTORY)
        sp.edit().putString(KEY_ONLINE_HISTORY, next.joinToString("\n")).apply()
    }

    /** 删掉某一条（历史胶囊上那个 × ） */
    fun removeOnlineHistory(term: String) {
        if (!onlineHistory().contains(term)) return
        sp.edit().putString(KEY_ONLINE_HISTORY, onlineHistory().filter { it != term }.joinToString("\n"))
            .apply()
    }

    fun clearOnlineHistory() = sp.edit().remove(KEY_ONLINE_HISTORY).apply()

    // ===== 洛雪音源模式（与内置在线模式二选一）=====

    /** 当前在线音乐模式：内置网易云 或 洛雪音源。默认 [OnlineMode.BUILTIN] */
    var onlineMode: OnlineMode
        get() = OnlineMode.fromStored(sp.getString(KEY_ONLINE_MODE, null))
        set(v) = sp.edit().putString(KEY_ONLINE_MODE, v.name).apply()

    /** 当前启用的洛雪音源脚本 id（对应 `LxRepository` 保存的记录 id） */
    var lxActiveSourceId: String
        get() = sp.getString(KEY_LX_ACTIVE_SOURCE, null).orEmpty()
        set(v) = sp.edit().putString(KEY_LX_ACTIVE_SOURCE, v).apply()

    /** 洛雪模式当前选中的曲库平台（`kw` / `kg` / `tx` / `wy`） */
    var lxPlatform: String
        get() = sp.getString(KEY_LX_PLATFORM, null).orEmpty().ifBlank { "kw" }
        set(v) = sp.edit().putString(KEY_LX_PLATFORM, v).apply()

    /** 洛雪模式请求音质（`128k` / `320k` / `flac` / `flac24bit`） */
    var lxQuality: String
        get() = sp.getString(KEY_LX_QUALITY, null).orEmpty().ifBlank { "320k" }
        set(v) = sp.edit().putString(KEY_LX_QUALITY, v).apply()

    /**
     * 洛雪模式独立下载音质；空字符串表示「未单独设置，跟随播放音质 [lxQuality]」。
     */
    var lxDownloadQuality: String
        get() = sp.getString(KEY_LX_DOWNLOAD_QUALITY, null).orEmpty()
        set(v) = sp.edit().putString(KEY_LX_DOWNLOAD_QUALITY, v).apply()

    /** 实际生效的洛雪下载音质（未单独设置时跟随 [lxQuality]）。 */
    val effectiveLxDownloadQuality: String
        get() = lxDownloadQuality.ifBlank { lxQuality }

    /** 洛雪在线乐库视觉风格（暗夜流光画廊 / 宣纸雾光空间） */
    var lxVisualStyle: com.sonance.player.data.lx.LxVisualStyle
        get() = com.sonance.player.data.lx.LxVisualStyle.fromId(sp.getString(KEY_LX_VISUAL_STYLE, null))
        set(v) = sp.edit().putString(KEY_LX_VISUAL_STYLE, v.id).apply()

    /** 洛雪模式播放并下载开关，独立于内置开关，默认关闭 */
    var lxDownloadEnabled: Boolean
        get() = sp.getBoolean(KEY_LX_DOWNLOAD_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_LX_DOWNLOAD_ENABLED, v).apply()

    /**
     * 洛雪播放无感多音源兜底：当前平台拿不到播放地址时，按脚本支持的其它平台
     * 逐个临时借一次地址，不改用户选中的音源；全部失败才提示。默认开启。
     */
    var lxAutoFallback: Boolean
        get() = sp.getBoolean(KEY_LX_AUTO_FALLBACK, true)
        set(v) = sp.edit().putBoolean(KEY_LX_AUTO_FALLBACK, v).apply()

    /** 洛雪页面最近搜索历史，最新的在前 */
    fun lxHistory(): List<String> = readHistory(KEY_LX_HISTORY)

    fun pushLxHistory(term: String) {
        val next = nextOnlineHistory(lxHistory(), term, MAX_ONLINE_HISTORY)
        sp.edit().putString(KEY_LX_HISTORY, next.joinToString("\n")).apply()
    }

    fun removeLxHistory(term: String) {
        val current = lxHistory()
        if (!current.contains(term)) return
        sp.edit().putString(KEY_LX_HISTORY, current.filter { it != term }.joinToString("\n"))
            .apply()
    }

    fun clearLxHistory() = sp.edit().remove(KEY_LX_HISTORY).apply()

    // ===== 脚本音源（隐藏彩蛋区块内开启后才可导入）=====

    /** 是否允许脚本音源功能（隐藏区块内的总开关，默认关闭） */
    var scriptSourceEnabled: Boolean
        get() = sp.getBoolean(KEY_SCRIPT_SOURCE_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_SCRIPT_SOURCE_ENABLED, v).apply()

    /** 脚本音源优先音质档位（`mp3_128` / `mp3_320` / `lossless` / `hires`） */
    var scriptQuality: String
        get() = sp.getString(KEY_SCRIPT_QUALITY, null).orEmpty().ifBlank { "mp3_320" }
        set(v) = sp.edit().putString(KEY_SCRIPT_QUALITY, v).apply()

    fun scriptHistory(): List<String> = readHistory(KEY_SCRIPT_HISTORY)

    fun pushScriptHistory(term: String) {
        val next = nextOnlineHistory(scriptHistory(), term, MAX_ONLINE_HISTORY)
        sp.edit().putString(KEY_SCRIPT_HISTORY, next.joinToString("\n")).apply()
    }

    fun removeScriptHistory(term: String) {
        val current = scriptHistory()
        if (!current.contains(term)) return
        sp.edit().putString(KEY_SCRIPT_HISTORY, current.filter { it != term }.joinToString("\n")).apply()
    }

    fun clearScriptHistory() = sp.edit().remove(KEY_SCRIPT_HISTORY).apply()

    private fun readHistory(key: String): List<String> =
        (sp.getString(key, "") ?: "")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    /**
     * 用网易云补全**本地歌**的封面与歌词。**默认关闭**。
     *
     * 为什么需要它：本地曲库的封面和歌词经常取不到 —— 内嵌标签缺失、
     * iTunes 对华语曲库覆盖差（还经常返回同名翻唱的封面）、LrcAPI 偶发没有。
     * 网易云那边命中率高得多，而且歌词**免登录、带翻译**。
     *
     * 和「在线封面」「在线歌词」是并列的第三个联网开关，同样是默认关。
     */
    var neteaseFillEnabled: Boolean
        get() = sp.getBoolean(KEY_NETEASE_FILL, false)
        set(v) = sp.edit().putBoolean(KEY_NETEASE_FILL, v).apply()

    // ===== 嗅探目标 =====

    /**
     * 嗅探音乐缓存的目标 App（[com.sonance.player.data.netease.SniffApp.name] 集合）。
     * 默认网易云 + 酷狗 + QQ 音乐；汽水不进默认（其 MDL 加密无公开解密方案）。
     */
    var sniffTargets: Set<String>
        get() = (sp.getStringSet(KEY_SNIFF_TARGETS, DEFAULT_SNIFF_TARGETS) ?: DEFAULT_SNIFF_TARGETS)
            .filter { it in VALID_SNIFF_TARGETS }.toSet()
        set(v) = sp.edit().putStringSet(KEY_SNIFF_TARGETS, v).apply()

    // ===== 播放并下载 =====

    /**
     * 播放在线歌时自动存一份到本地。**默认关闭**。
     *
     * 存的是**正在播的那条流**（标准音质），不是官方下载接口给的高音质版本 ——
     * 这是刻意的：不去碰那些需要登录 / 会员的下载端点。
     */
    var onlineDownloadEnabled: Boolean
        get() = sp.getBoolean(KEY_DL_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_DL_ENABLED, v).apply()

    /** 已登录用户是否已执行过「默认关闭听 8 秒自动下载」的一次性重置。 */
    var loggedInAutoDownloadResetDone: Boolean
        get() = sp.getBoolean(KEY_LOGGED_IN_DL_RESET, false)
        set(v) = sp.edit().putBoolean(KEY_LOGGED_IN_DL_RESET, v).apply()

    /**
     * 只在 Wi-Fi 下下载。**默认开** ——
     * 不然在移动网络下随便听几张专辑就悄悄吃掉几百 MB。
     */
    var onlineDownloadWifiOnly: Boolean
        get() = sp.getBoolean(KEY_DL_WIFI_ONLY, true)
        set(v) = sp.edit().putBoolean(KEY_DL_WIFI_ONLY, v).apply()

    /** 下载音乐时同时下载封面（默认开启） */
    var downloadWithCover: Boolean
        get() = sp.getBoolean(KEY_DL_WITH_COVER, true)
        set(v) = sp.edit().putBoolean(KEY_DL_WITH_COVER, v).apply()

    /** 下载音乐时同时下载歌词（默认开启） */
    var downloadWithLyrics: Boolean
        get() = sp.getBoolean(KEY_DL_WITH_LYRICS, true)
        set(v) = sp.edit().putBoolean(KEY_DL_WITH_LYRICS, v).apply()

    /** 下载音乐时写入歌名/歌手/专辑等元数据标签（默认开启） */
    var downloadWithMetadata: Boolean
        get() = sp.getBoolean(KEY_DL_WITH_METADATA, true)
        set(v) = sp.edit().putBoolean(KEY_DL_WITH_METADATA, v).apply()

    /**
     * 已下载过的歌，键是 `音源:远端id`（见 `downloadKeyOf`）。
     *
     * 用这个而不是"文件在不在"来判断重复：文件可能被用户删掉、也可能被移走，
     * 而这两个字段就在 `Song` 里，判断成本几乎为零。
     */
    fun downloadedKeys(): MutableSet<String> =
        (sp.getStringSet(KEY_DL_KEYS, emptySet()) ?: emptySet()).toMutableSet()

    fun markDownloaded(key: String) {
        val set = downloadedKeys()
        if (set.add(key)) sp.edit().putStringSet(KEY_DL_KEYS, set).apply()
    }

    fun forgetDownloaded(key: String) {
        val set = downloadedKeys()
        if (set.remove(key)) sp.edit().putStringSet(KEY_DL_KEYS, set).apply()
    }

    fun clearDownloadedKeys() = sp.edit().remove(KEY_DL_KEYS).apply()


    // ===== 均衡器 =====

    /** 均衡器总开关。默认关闭 —— 不动用户的原始音色 */
    var eqEnabled: Boolean
        get() = sp.getBoolean(KEY_EQ_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_EQ_ENABLED, v).apply()

    /** 当前预设名（[EqPreset] 的 `name`），脏数据回落到 `OFF` */
    var eqPreset: String
        get() = sp.getString(KEY_EQ_PRESET, null) ?: EqPreset.OFF.name
        set(v) = sp.edit().putString(KEY_EQ_PRESET, v).apply()

    /**
     * 手动拖动后的各段增益（dB，逗号分隔）。
     *
     * 只有用户真的拖过滑杆才会写这里；点预设时不写，让它继续跟预设走 ——
     * 否则以后想微调预设曲线，老用户的旧数值会一直盖着。
     */
    var eqCustomBands: String
        get() = sp.getString(KEY_EQ_BANDS, null) ?: ""
        set(v) = sp.edit().putString(KEY_EQ_BANDS, v).apply()

    // ===== 音效预设（叠加在 10 段 EQ 之上）=====

    /** 音效总开关。默认关闭：不动用户的原始音色 */
    var soundFxEnabled: Boolean
        get() = sp.getBoolean(KEY_SOUND_FX_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_SOUND_FX_ENABLED, v).apply()

    /** 当前音效预设 id，脏数据回落到「原声」 */
    var soundPresetId: String
        get() = sp.getString(KEY_SOUND_PRESET, null) ?: "off"
        set(v) = sp.edit().putString(KEY_SOUND_PRESET, v).apply()

    /** 效果参数，逗号分隔（见 SoundFxParams.toStore）；空串 = 中性 */
    var soundFxParams: String
        get() = sp.getString(KEY_SOUND_FX_PARAMS, null) ?: ""
        set(v) = sp.edit().putString(KEY_SOUND_FX_PARAMS, v).apply()

    /** 预置音效三档整体强度（low / medium / high），默认 medium */
    var soundPresetIntensity: String
        get() = sp.getString(KEY_SOUND_PRESET_INTENSITY, null) ?: "medium"
        set(v) = sp.edit().putString(KEY_SOUND_PRESET_INTENSITY, v).apply()

    /** 是否随输出设备（外放/耳机/蓝牙/USB）自动记忆与切换音效预设；默认关闭以免打扰习惯固定音效的用户 */
    var autoPresetByOutputEnabled: Boolean
        get() = sp.getBoolean(KEY_SOUND_AUTO_ROUTE, false)
        set(v) = sp.edit().putBoolean(KEY_SOUND_AUTO_ROUTE, v).apply()

    fun presetIdForRoute(routeId: String): String? =
        sp.getString(KEY_SOUND_ROUTE_PREFIX + routeId, null)

    fun setPresetIdForRoute(routeId: String, presetId: String) =
        sp.edit().putString(KEY_SOUND_ROUTE_PREFIX + routeId, presetId).apply()

    /** 单事务批量提交音效预设与 EQ 配置，避免切换预设时在主线程触发 7 次独立 SharedPreferences.apply() 卡帧 */
    fun saveSoundPresetBatch(
        eqEnabled: Boolean,
        eqPresetName: String,
        eqCustomBands: String,
        soundPresetId: String,
        soundFxParams: String,
        soundFxEnabled: Boolean,
        routeId: String? = null
    ) {
        sp.edit().apply {
            putBoolean(KEY_EQ_ENABLED, eqEnabled)
            putString(KEY_EQ_PRESET, eqPresetName)
            putString(KEY_EQ_BANDS, eqCustomBands)
            putString(KEY_SOUND_PRESET, soundPresetId)
            putString(KEY_SOUND_FX_PARAMS, soundFxParams)
            putBoolean(KEY_SOUND_FX_ENABLED, soundFxEnabled)
            if (routeId != null) {
                putString(KEY_SOUND_ROUTE_PREFIX + routeId, soundPresetId)
            }
        }.apply()
    }

    /** 是否将播放器音频会话开放给手机/平板系统音效（杜比全景声 / 厂商音效等）。默认关闭。 */
    var systemAudioEffectEnabled: Boolean
        get() = sp.getBoolean(KEY_SYSTEM_AUDIO_EFFECT, false)
        set(v) = sp.edit().putBoolean(KEY_SYSTEM_AUDIO_EFFECT, v).apply()

    // ===== 播放速度 =====

    /** 播放速度（0.5–2.5 倍）。音调保持不变（time-stretch） */
    var playSpeed: Float
        get() = sp.getFloat(KEY_PLAY_SPEED, 1f).coerceIn(0.5f, 2.5f)
        set(v) = sp.edit().putFloat(KEY_PLAY_SPEED, v.coerceIn(0.5f, 2.5f)).apply()

    // ===== 人声/伴奏（卡拉OK）=====

    /** true = 伴奏模式（中置消除），false = 原唱直通 */
    var karaokeEnabled: Boolean
        get() = sp.getBoolean(KEY_KARAOKE_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_KARAOKE_ENABLED, v).apply()

    // ===== 全屏歌词页 =====

    /** 全屏歌词页是否隐藏系统状态栏（**只作用于歌词页**，下拉可临时呼出） */
    var lyricsHideStatusBar: Boolean
        get() = sp.getBoolean(KEY_LYRICS_HIDE_STATUS_BAR, false)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_HIDE_STATUS_BAR, v).apply()

    /** 全屏歌词页左上角是否显示歌曲封面+标题胶囊（默认开启） */
    var lyricsShowTopCapsule: Boolean
        get() = sp.getBoolean(KEY_LYRICS_SHOW_TOP_CAPSULE, true)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_SHOW_TOP_CAPSULE, v).apply()

    /** 全屏歌词页底部控制按钮上方是否显示歌名与歌手信息（默认开启） */
    var lyricsShowBottomInfo: Boolean
        get() = sp.getBoolean(KEY_LYRICS_SHOW_BOTTOM_INFO, true)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_SHOW_BOTTOM_INFO, v).apply()

    /** 播放主界面（封面页）是否全屏隐藏系统状态栏（默认关闭，下拉可临时呼出） */
    var playerHideStatusBar: Boolean
        get() = sp.getBoolean(KEY_PLAYER_HIDE_STATUS_BAR, false)
        set(v) = sp.edit().putBoolean(KEY_PLAYER_HIDE_STATUS_BAR, v).apply()

    /** 播放主界面是否开启「播放呼吸封面缩放」（默认开启） */
    var playerCoverBreathEnabled: Boolean
        get() = sp.getBoolean(KEY_PLAYER_COVER_BREATH, true)
        set(v) = sp.edit().putBoolean(KEY_PLAYER_COVER_BREATH, v).apply()

    /** 左上角顶栏自定义上传图片版本号（每次换图自增以触发界面即时刷新） */
    var customTopBarLogoRev: Int
        get() = sp.getInt(KEY_CUSTOM_TOP_BAR_LOGO_REV, 0)
        set(v) = sp.edit().putInt(KEY_CUSTOM_TOP_BAR_LOGO_REV, v).apply()

    /** 全屏歌词页手动滚动歌词跨行时是否触发触觉轻震反馈 */
    var lyricsScrollHapticEnabled: Boolean
        get() = sp.getBoolean(KEY_LYRICS_SCROLL_HAPTIC, true)
        set(v) = sp.edit().putBoolean(KEY_LYRICS_SCROLL_HAPTIC, v).apply()

    // ===== 全屏律动柱页 =====

    /**
     * 律动柱页是否隐藏系统状态栏（**只作用于律动柱页**）。
     * 和歌词页各存一份：两个页面的沉浸偏好互不牵连，封面主界面两者都不认。
     */
    var visualizerHideStatusBar: Boolean
        get() = sp.getBoolean(KEY_VISUALIZER_HIDE_STATUS_BAR, false)
        set(v) = sp.edit().putBoolean(KEY_VISUALIZER_HIDE_STATUS_BAR, v).apply()

    // ===== 曲库隐藏（清理重复 / 同名歌曲只从列表隐藏，不动文件）=====

    /** 被隐藏的曲目 id，逗号分隔 */
    var hiddenSongIds: String
        get() = sp.getString(KEY_HIDDEN_IDS, null) ?: ""
        set(v) = sp.edit().putString(KEY_HIDDEN_IDS, v).apply()

    fun hiddenIdSet(): Set<Long> {
        val raw = hiddenSongIds
        if (raw.isBlank()) return emptySet()
        return raw.split(',').mapNotNull { it.trim().toLongOrNull() }.toSet()
    }

    // ===== 排除文件夹（歌曲不再出现在列表中，文件不动）=====

    /** 被排除的文件夹路径（`Song.folderPath` 同款相对路径），stringSet 存储 */
    var excludedDirs: Set<String>
        get() = sp.getStringSet(KEY_EXCLUDED_DIRS, emptySet()) ?: emptySet()
        set(v) = sp.edit().putStringSet(KEY_EXCLUDED_DIRS, v).apply()

    /**
     * 某个文件夹（含其子文件夹）是否被排除。
     *
     * 精确匹配 + 前缀匹配（加 `/` 防止「/Music/A」误伤「/Music/AB」）。
     * 扫描过滤与缓存曲库的显示过滤都用这一条规则，两边口径永远一致。
     */
    fun isFolderExcluded(folderPath: String): Boolean {
        if (folderPath.isBlank() || excludedDirs.isEmpty()) return false
        return excludedDirs.any { ex ->
            folderPath == ex || folderPath.startsWith("$ex/")
        }
    }

    // ===== 歌曲库缓存：独立原子落盘 JSON + 时间戳 =====
    // 避免把几百KB~几MB曲库JSON塞进 SharedPreferences.apply() 异步队列丢缓存，确保冷启动秒开。
    private val songsCacheFile: File get() = File(appFilesDir, FILE_SONGS_CACHE)
    private val libraryIndexFile: File get() = File(appFilesDir, FILE_LIBRARY_INDEX)

    var songsCacheJson: String?
        get() = readDurableTextCache(
            file = songsCacheFile,
            legacyFallback = { rawPrefs.getString(KEY_SONGS_CACHE, null) },
            clearLegacy = { rawPrefs.edit().remove(KEY_SONGS_CACHE).apply() }
        )
        set(v) = writeDurableTextCache(
            file = songsCacheFile,
            value = v,
            clearLegacy = {
                if (rawPrefs.contains(KEY_SONGS_CACHE)) {
                    rawPrefs.edit().remove(KEY_SONGS_CACHE).apply()
                }
            }
        )

    /**
     * 拼音搜索索引 + 归一化排序键，与 [songsCacheJson] 配套。
     * 冷启动同步加载它，列表第一帧就是最终排序，不再"先码点序、后台算完再整表重排"。
     */
    var libraryIndexJson: String?
        get() = readDurableTextCache(
            file = libraryIndexFile,
            legacyFallback = { rawPrefs.getString(KEY_LIBRARY_INDEX, null) },
            clearLegacy = { rawPrefs.edit().remove(KEY_LIBRARY_INDEX).apply() }
        )
        set(v) = writeDurableTextCache(
            file = libraryIndexFile,
            value = v,
            clearLegacy = {
                if (rawPrefs.contains(KEY_LIBRARY_INDEX)) {
                    rawPrefs.edit().remove(KEY_LIBRARY_INDEX).apply()
                }
            }
        )

    var lastScanAt: Long
        get() = sp.getLong(KEY_SCAN_AT, 0L)
        set(v) = sp.edit().putLong(KEY_SCAN_AT, v).apply()

    /**
     * 启动时是否后台自动刷新本地曲库（默认关闭：有缓存即秒开，需要增量查新可在设置开启或手动扫描）。
     */
    var autoScanOnLaunch: Boolean
        get() = sp.getBoolean(KEY_AUTO_SCAN_ON_LAUNCH, false)
        set(v) = sp.edit().putBoolean(KEY_AUTO_SCAN_ON_LAUNCH, v).apply()

    /** 多艺术家拆分与同名合并匹配（默认开启） */
    var artistMatchingEnabled: Boolean
        get() = sp.getBoolean(KEY_ARTIST_MATCHING_ENABLED, true)
        set(v) = sp.edit().putBoolean(KEY_ARTIST_MATCHING_ENABLED, v).apply()

    /**
     * 列表长按提示是否已经看过。
     *
     * 行尾去掉 ⋮ 之后长按是唯一入口，这条灰字只提示一次；用户第一次长按后写 true，
     * 之后不再打扰。
     */
    var longPressHintShown: Boolean
        get() = sp.getBoolean(KEY_LONG_PRESS_HINT, false)
        set(v) = sp.edit().putBoolean(KEY_LONG_PRESS_HINT, v).apply()

    /** 用户授权用于检查不可播放文件的目录（SAF tree uri） */
    var compatTreeUri: String?
        get() = sp.getString(KEY_COMPAT_TREE, null)
        set(v) = sp.edit().putString(KEY_COMPAT_TREE, v).apply()

    var compatTreeLabel: String?
        get() = sp.getString(KEY_COMPAT_TREE_LABEL, null)
        set(v) = sp.edit().putString(KEY_COMPAT_TREE_LABEL, v).apply()

    /** 已授权的外部扫描目录（SAF tree uri 与显示名，按 `uri\tlabel` 换行存，用于车机 U 盘等未入库外置存储） */
    var safScanTrees: String
        get() = sp.getString(KEY_SAF_SCAN_TREES, "") ?: ""
        set(v) = sp.edit().putString(KEY_SAF_SCAN_TREES, v).apply()

    /** 还原输出目录（SAF tree uri） */
    var restoreOutputTreeUri: String?
        get() = sp.getString(KEY_RESTORE_OUT_URI, null)
        set(v) = sp.edit().putString(KEY_RESTORE_OUT_URI, v).apply()

    var restoreOutputTreeLabel: String?
        get() = sp.getString(KEY_RESTORE_OUT_LABEL, null)
        set(v) = sp.edit().putString(KEY_RESTORE_OUT_LABEL, v).apply()

    /**
     * 「私有格式还原」入口的解锁截止时间（epoch 毫秒）。
     *
     * 这个区块默认不出现在设置里：在「关于」里连点署名 10 次才解锁，
     * 解锁后只保持一小时，之后自动回到隐藏状态。
     * 存的是**截止时间点**而不是布尔值 —— 这样即使进程被杀、App 重启，
     * 也不会把一小时的窗口重置成「永远解锁」。
     */
    var conversionUnlockUntil: Long
        get() = sp.getLong(KEY_CONVERSION_UNLOCK_UNTIL, 0L)
        set(v) = sp.edit().putLong(KEY_CONVERSION_UNLOCK_UNTIL, v).apply()

    // ===== 收藏 =====
    private fun favSet(): MutableSet<String> =
        (sp.getStringSet(KEY_FAV, emptySet()) ?: emptySet()).toMutableSet()

    var favorites: Set<Long>
        get() = favSet().mapNotNull { it.toLongOrNull() }.toSet()
        set(v) = sp.edit().putStringSet(KEY_FAV, v.map { it.toString() }.toSet()).apply()

    fun toggleFavorite(id: Long): Boolean {
        val set = favSet()
        val liked = if (set.contains(id.toString())) {
            set.remove(id.toString()); false
        } else {
            set.add(id.toString()); true
        }
        sp.edit().putStringSet(KEY_FAV, set).apply()
        return liked
    }

    /** 在线收藏完整条目列表（支持离线保留、点播及下载落盘后自动迁移到本地收藏 ID）。 */
    var onlineFavorites: List<OnlineFavoriteEntry>
        get() = OnlineFavorites.decodeJson(sp.getString(KEY_ONLINE_FAVORITES, null))
        set(v) {
            sp.edit().putString(KEY_ONLINE_FAVORITES, OnlineFavorites.encodeJson(v)).apply()
        }

    fun isAnyFavoriteId(id: Long): Boolean =
        OnlineFavorites.isFavoriteId(id, favorites, onlineFavorites)

    /** 「转换本机缓存（免 Shizuku）」附加选择的本机 SAF 目录 URI 与可读展示名。 */
    var localCacheTreeUri: String?
        get() = sp.getString(KEY_LOCAL_CACHE_TREE_URI, null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString(KEY_LOCAL_CACHE_TREE_URI, v).apply()

    var localCacheTreeLabel: String?
        get() = sp.getString(KEY_LOCAL_CACHE_TREE_LABEL, null)?.takeIf { it.isNotBlank() }
        set(v) = sp.edit().putString(KEY_LOCAL_CACHE_TREE_LABEL, v).apply()

    // ===== 最近播放（有序，最新在前）=====

    /**
     * 「最近播放」里的一条。
     *
     * 在线歌**必须带完整信息**（[StoredOnlineSong]），不能只存 id ——
     * 在线歌的 id 是从 (音源, 远端 id) 哈希出来的负数，冷启动后本地曲库里
     * 查不到任何歌；只存 id 会得到一条"看得见、点不开、还删不掉"的幽灵记录。
     */
    data class RecentEntry(
        /** 本地歌的 id；在线歌为 0 */
        val localId: Long = 0L,
        /** 在线歌的完整信息；本地歌为 null */
        val online: StoredOnlineSong? = null,
        /** 记进来的时间。列表顺序本身就是时间顺序，这个字段供将来按时间筛选用 */
        val at: Long = 0L
    ) {
        val isOnline: Boolean get() = online != null

        fun toJson(): JSONObject = JSONObject().apply {
            if (online != null) {
                put("online", storedOnlineSongToJson(online))
            } else {
                put("localId", localId)
            }
            put("at", at)
        }
    }

    private fun recentEntryFromJson(o: JSONObject): RecentEntry? {
        val onlineJson = o.optJSONObject("online")
        if (onlineJson != null) {
            val song = storedOnlineSongFromJson(onlineJson) ?: return null
            return RecentEntry(online = song, at = o.optLong("at"))
        }
        val id = o.optLong("localId", 0L)
        if (id <= 0L) return null
        return RecentEntry(localId = id, at = o.optLong("at"))
    }

    /** 两条记录指的是不是同一首歌（用于去重） */
    private fun isSameEntry(a: RecentEntry, b: RecentEntry): Boolean = when {
        a.isOnline && b.isOnline -> a.online?.songId() == b.online?.songId()
        !a.isOnline && !b.isOnline -> a.localId == b.localId
        else -> false
    }

    /**
     * 最近播放条目（**只含本地歌**），最新在前。
     *
     * 读取时**过滤掉在线条目**（用户要求在线歌不进最近播放）：
     * 这样不止是"以后不记"，历史遗留的在线条目也会自然从列表里消失。
     * 在线歌的**播放现场**（lastOnlineSongJson 等）是独立的键，不受影响。
     *
     * 存储升级过一次：以前这个键存的是「逗号分隔的本地歌曲 id」。
     * 所以读到旧格式要能接着用（解析不出来就退回旧格式），
     * 否则用户一升级「最近播放」就整个空了。
     */
    fun recentEntries(): List<RecentEntry> {
        val raw = sp.getString(KEY_RECENT, null)
        if (raw.isNullOrBlank()) return emptyList()
        if (raw.trimStart().startsWith("[")) {
            return runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        recentEntryFromJson(o)?.let { add(it) }
                    }
                }
            }.getOrDefault(emptyList()).filterNot { it.isOnline }
        }
        // 旧格式：逗号分隔的本地 id
        return raw.split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .map { RecentEntry(localId = it) }
    }

    /** 本地歌曲 id 列表（不含在线歌）。给「按最近播放排序」用 —— 在线歌不参与曲库排序 */
    fun recentIds(limit: Int = RECENT_LIMIT): List<Long> =
        recentEntries().mapNotNull { if (it.isOnline) null else it.localId.takeIf { id -> id > 0L } }
            .take(limit)

    fun pushRecentLocal(id: Long) =
        pushRecent(RecentEntry(localId = id, at = System.currentTimeMillis()))

    // 在线歌不进最近播放（用户要求）：没有 pushRecentOnline，
    // 读取侧（recentEntries）也会把历史遗留的在线条目过滤掉。

    private fun pushRecent(entry: RecentEntry) {
        val list = recentEntries().toMutableList()
        list.removeAll { isSameEntry(it, entry) }
        list.add(0, entry)
        val arr = JSONArray()
        list.take(RECENT_LIMIT).forEach { arr.put(it.toJson()) }
        sp.edit().putString(KEY_RECENT, arr.toString()).apply()
    }

    fun clearRecent() = sp.edit().remove(KEY_RECENT).apply()

    // ===== 在线播放现场（冷启动恢复用）=====

    /**
     * 上次播的在线歌（[StoredOnlineSong] 的 JSON）。null = 上次播的是本地歌 / 没播过。
     *
     * 为什么在线歌也得存：它们的 id 是**负数**，而恢复逻辑按"在不在本地曲库里"
     * 过滤，负数 id 会被整条滤掉 —— 于是回到软件，播放页摆的是**上一次的本地歌**，
     * 在线歌看着就像"消失了一样"。
     */
    var lastOnlineSongJson: String?
        get() = sp.getString(KEY_ONLINE_LAST, null)
        set(v) = sp.edit().putString(KEY_ONLINE_LAST, v).apply()

    /** 上次播的在线队列（[StoredOnlineSong] 的 JSON 数组） */
    var onlineQueueJson: String?
        get() = sp.getString(KEY_ONLINE_QUEUE, null)
        set(v) = sp.edit().putString(KEY_ONLINE_QUEUE, v).apply()

    var onlineQueueIndex: Int
        get() = sp.getInt(KEY_ONLINE_QUEUE_INDEX, 0)
        set(v) = sp.edit().putInt(KEY_ONLINE_QUEUE_INDEX, v).apply()

    /**
     * 最后一次播的是**在线歌**还是本地歌。
     *
     * 恢复时两条路都要走，得有个字段说清楚该走哪条 ——
     * 只看"有没有 lastSongId"不行：那个字段永远指向上次播的**本地**歌。
     */
    var lastPlayedOnline: Boolean
        get() = sp.getBoolean(KEY_LAST_PLAYED_ONLINE, false)
        set(v) = sp.edit().putBoolean(KEY_LAST_PLAYED_ONLINE, v).apply()

    /** 单次批量持久化播放快照，避免快速切歌期间连续提交多次 SharedPreferences 事务。 */
    fun saveServicePlaybackSnapshot(
        mediaId: Long,
        queueIndex: Int,
        positionMs: Long,
        isRemote: Boolean
    ) {
        sp.edit().apply {
            putLong(KEY_PLAY_POS, positionMs)
            putBoolean(KEY_LAST_PLAYED_ONLINE, isRemote)
            if (isRemote) {
                putInt(KEY_ONLINE_QUEUE_INDEX, queueIndex)
            } else {
                putLong(KEY_LAST_SONG, mediaId)
                putInt(KEY_PLAY_INDEX, queueIndex)
            }
        }.apply()
    }

    // ===== 播放统计 =====
    fun playCount(id: Long): Int = sp.getInt("$KEY_COUNT$id", 0)

    fun bumpPlayCount(id: Long) {
        sp.edit().putInt("$KEY_COUNT$id", playCount(id) + 1).apply()
    }

    /** 在“最近播放”里按最近使用顺序重排歌曲列表 */
    /**
     * 最近播放的顺序表：songId -> 序号（越小越近）。
     *
     * 抽出来给排序用；顺带说明为什么删掉了原来的 `orderByRecent(songs)` ——
     * 那个函数全项目零调用，是死代码，而它唯一有价值的中间结果就是这个 map。
     */
    fun recentOrderMap(): Map<Long, Int> =
        recentIds().withIndex().associate { (i, id) -> id to i }

    /**
     * 一次读出所有播放次数。
     *
     * 不要逐首调 [playCount] —— 那是 300+ 次 SharedPreferences 查询（每次都要加锁 + 解析 XML 缓存），
     * 在排序热路径上会明显卡。这里只遍历一遍 `sp.all`。
     */
    fun allPlayCounts(): Map<Long, Int> = buildMap {
        for ((k, v) in sp.all) {
            if (!k.startsWith(KEY_COUNT)) continue
            val id = k.removePrefix(KEY_COUNT).toLongOrNull() ?: continue
            (v as? Int)?.let { put(id, it) }
        }
    }

    // ===== 自建歌单 / 听歌统计 =====

    val userPlaylistStore: UserPlaylistStore by lazy { UserPlaylistStore(sp) }
    val listenStatsStore: ListenStatsStore by lazy { ListenStatsStore(sp) }

    /** 「最近」页顶部的本周听歌足迹概览卡。默认开，设置里可关。 */
    var statsOverviewCardEnabled: Boolean
        get() = sp.getBoolean(KEY_STATS_OVERVIEW_CARD, true)
        set(v) = sp.edit().putBoolean(KEY_STATS_OVERVIEW_CARD, v).apply()

    // ===== D-LAN (DLNA / UPnP) 手动设备记录 =====

    fun dlnaManualHosts(): List<String> =
        (sp.getString(KEY_DLNA_MANUAL_HOSTS, "") ?: "")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()

    fun addDlnaManualHost(host: String) {
        val clean = host.trim()
        if (clean.isEmpty()) return
        val next = (listOf(clean) + dlnaManualHosts()).distinct().take(12)
        sp.edit().putString(KEY_DLNA_MANUAL_HOSTS, next.joinToString("\n")).apply()
    }

    fun removeDlnaManualHost(host: String) {
        val clean = host.trim()
        val next = dlnaManualHosts().filter { it != clean }
        sp.edit().putString(KEY_DLNA_MANUAL_HOSTS, next.joinToString("\n")).apply()
    }

    companion object {
        /** 晕染浓度的可调范围（界面上的滑块直接用这两个值） */
        const val MIN_GLOW_STRENGTH = 0.02f
        const val MAX_GLOW_STRENGTH = 1.20f
        const val DEFAULT_GLOW_STRENGTH = 0.60f

        /** 「渐变」模式的补间时长范围（毫秒） */
        const val MIN_GLOW_FADE_MS = 120
        const val MAX_GLOW_FADE_MS = 1500
        const val DEFAULT_GLOW_FADE_MS = 420
        const val MIN_ART_FADE_MS = 200
        const val MAX_ART_FADE_MS = 1500
        const val DEFAULT_ART_FADE_MS = 500

        private const val KEY_GLOW_MODE = "glow_mode"
        private const val KEY_GLOW_STRENGTH = "glow_strength"
        private const val KEY_ICON_SET = "icon_set"
        private const val KEY_GLOW_TRANSITION = "glow_transition"
        private const val KEY_GLOW_FADE_MS = "glow_fade_ms"
        private const val KEY_ART_TRANSITION = "art_transition_mode"
        private const val KEY_ART_FADE_MS = "art_fade_ms"
        private const val KEY_VINYL_MODE = "player_vinyl_mode"
        private const val KEY_VINYL_SFX_ENABLED = "player_vinyl_sfx_enabled"
        private const val KEY_VINYL_SFX_VOLUME = "player_vinyl_sfx_volume"
        private const val KEY_PLAYER_SWITCH_MOTION = "player_switch_motion"
        private const val KEY_PLAYER_LAYOUT_STYLE = "player_layout_style"
        private const val KEY_COVER_WALL_USE_REAL_COVER = "cover_wall_use_real_cover"
        private const val KEY_MOTION_FEEL = "motion_feel"
        private const val KEY_PLAYER_SHEET_STYLE = "player_sheet_style"
        private const val KEY_PAGE_TRANSITION_STYLE = "page_transition_style"
        private const val KEY_TOUCH_SPRING_FEEDBACK = "touch_spring_feedback"
        private const val KEY_PLAYER_COVER_CORNER_DP = "player_cover_corner_dp"
        private const val KEY_MINI_SWIPE_UP_TO_OPEN = "mini_swipe_up_to_open"
        private const val KEY_PLAY_BTN_HAPTICS = "play_btn_haptics"
        private const val KEY_PLAY_BTN_GLOW = "play_btn_glow"
        private const val KEY_USB_EXCLUSIVE = "usb_exclusive_enabled"
        private const val KEY_USB_RATE_POLICY = "usb_exclusive_rate_policy"
        private const val KEY_USB_DRIVER_MODE = "usb_exclusive_driver_mode"
        private const val KEY_USB_BIT_DEPTH_POLICY = "usb_exclusive_bit_depth_policy"
        private const val KEY_USB_VOLUME_MODE = "usb_exclusive_volume_mode"
        private const val KEY_USB_SAFE_VOLUME_PCT = "usb_exclusive_safe_volume_pct"
        private const val KEY_USB_AUTO_ATTACH = "usb_exclusive_auto_attach"
        private const val KEY_USB_AUTO_BYPASS_EQ = "usb_exclusive_auto_bypass_eq"
        private const val KEY_USB_BUFFER_PROFILE = "usb_exclusive_buffer_profile"
        private const val KEY_USB_RATE_SWITCH_MUTE_MS = "usb_exclusive_rate_switch_mute_ms"
        private const val KEY_USB_KEEP_ALIVE = "usb_exclusive_keep_alive"
        private const val KEY_CAR_BT_LYRICS = "car_bluetooth_lyrics"
        private const val KEY_CAR_BT_AUTO_LYRICS = "car_bluetooth_auto_lyrics"
        private const val KEY_GAPLESS = "gapless_enabled"
        private const val KEY_CROSSFADE = "crossfade_enabled"
        private const val KEY_CROSSFADE_SEC = "crossfade_sec"
        private const val KEY_AUTO_MIX_MODE = "auto_mix_mode"
        private const val KEY_MANUAL_SWITCH_FADE_MODE = "manual_switch_fade_mode"
        private const val KEY_MANUAL_SWITCH_FADE_MS = "manual_switch_fade_ms"
        private const val KEY_PLAY_PAUSE_FADE_ENABLED = "play_pause_fade_enabled"
        private const val KEY_PLAY_FADE_IN_MS = "play_fade_in_ms"
        private const val KEY_PAUSE_FADE_OUT_MS = "pause_fade_out_ms"
        private const val KEY_SEEK_FADE_ENABLED = "seek_fade_enabled"
        private const val KEY_SEEK_FADE_MS = "seek_fade_ms"
        private const val KEY_PLAY_TOAST = "play_toast_enabled"
        private const val KEY_PLAY_BTN_COLOR_MODE = "play_btn_color_mode"
        private const val KEY_PLAY_BTN_SHAPE = "play_btn_shape"
        private const val KEY_MINI_PLAY_BTN_SHAPE = "mini_play_btn_shape"
        private const val KEY_PLAY_BTN_ICON_STYLE = "play_btn_icon_style"
        private const val KEY_PLAY_BTN_ICON_SCALE = "play_btn_icon_scale"
        private const val KEY_SKIN = "skin_id"
        private const val KEY_SKIN_FOLLOW_SYSTEM = "skin_follow_system"
        private const val KEY_KARAOKE_STRENGTH = "karaoke_strength"
        private const val KEY_KARAOKE_PITCH = "karaoke_pitch"
        private const val KEY_APP_FONT_SIZE = "app_font_size"
        private const val KEY_EQ_STUDIO_STYLE = "eq_studio_style"
        private const val KEY_SKIN_LIGHT = "skin_light_id"
        private const val KEY_SKIN_DARK = "skin_dark_id"
        private const val KEY_SORT = "sort_field"
        private const val KEY_SORT_ASC = "sort_asc"
        private const val KEY_VIEW = "view_mode"
        private const val KEY_TAB = "last_tab"
        private const val KEY_LAST_FOLDER = "last_folder_path"
        private const val KEY_OPEN_PLAYER_ON_LAUNCH = "open_player_on_launch"
        private const val KEY_PAGER_TABS = "pager_tab_ids"
        private const val KEY_TOP_BAR_ICON_MODE = "top_bar_icon_mode"
        private const val KEY_TOP_BAR_ICON_SIZE = "top_bar_icon_size"
        fun isTopBarIconSizeKey(key: String?): Boolean = key == KEY_TOP_BAR_ICON_SIZE
        private const val KEY_SHOW_VIEW_ICON = "show_view_icon"
        private const val KEY_SHOW_ONLINE_ICON = "show_online_icon"
        private const val KEY_SHOW_PLAY_MODE_ICON = "show_play_mode_icon"
        const val DEFAULT_LIST_HEADER_DIM_PCT = 76
        private const val KEY_LIST_HEADER_DIM_PCT = "list_header_dim_pct"
        private const val KEY_FAV = "favorites"
        private const val KEY_ONLINE_FAVORITES = "online_favorites"
        private const val KEY_RECENT = "recent"
        private const val KEY_ONLINE_LAST = "online_last_song"
        private const val KEY_ONLINE_QUEUE = "online_queue"
        private const val KEY_ONLINE_QUEUE_INDEX = "online_queue_index"
        private const val KEY_LAST_PLAYED_ONLINE = "last_played_online"
        private const val KEY_DLNA_MANUAL_HOSTS = "dlna_manual_hosts"

        /** 最近播放保留多少条。再往上翻既没人看，也会把 SharedPreferences 撑大 */
        private const val RECENT_LIMIT = 250
        private const val KEY_LAST_SONG = "last_song"
        private const val KEY_PLAY_QUEUE = "play_queue_ids"
        private const val KEY_PLAY_INDEX = "play_queue_index"
        private const val KEY_PLAY_POS = "play_position_ms"
        private const val KEY_PLAY_MODE = "play_mode"
        private const val KEY_COUNT = "play_count_"
        private const val KEY_STATS_OVERVIEW_CARD = "stats_overview_card"
        private const val KEY_FILTER_SHORT = "filter_short"
        private const val KEY_EXCLUDE_LOCKED = "scan_exclude_locked"
        private const val KEY_EXCLUDE_UNSUPPORTED = "scan_exclude_unsupported"
        private const val KEY_EXCLUDE_NON_SONG = "scan_exclude_nonsong"
        private const val KEY_SCAN_SCOPE = "scan_scope_paths"
        private const val KEY_LONG_PRESS_HINT = "long_press_hint_shown"
        private const val KEY_APP_ICON = "app_icon_id"
        private const val KEY_VIZ_STYLE = "viz_style"
        private const val KEY_VIZ_BARS = "viz_bars"
        private const val KEY_VIZ_SENS = "viz_sensitivity"
        private const val KEY_VIZ_MIRROR = "viz_mirror"
        private const val KEY_VIZ_COLOR = "viz_color_index"
        private const val KEY_VIZ_BARW = "viz_bar_width"
        private const val KEY_VIZ_FPS = "viz_show_fps"
        private const val KEY_VIZ_LYRICS = "viz_show_lyrics"
        private const val KEY_VIZ_CONTROLS = "viz_show_controls"
        private const val KEY_VIZ_ATTACK = "viz_attack"
        private const val KEY_VIZ_DAMPING = "viz_decay_damping"
        private const val KEY_VIZ_GRAVITY = "viz_gravity"
        private const val KEY_VIZ_PEAK_HOLD = "viz_peak_hold_ticks"
        private const val KEY_VIZ_PEAK = "viz_show_peak"
        private const val KEY_VIZ_EMA = "viz_ema_alpha"
        private const val KEY_ONLINE_LYRICS = "online_lyrics_enabled"
        private const val KEY_LYRICS_API = "lyrics_api_base"
        private const val KEY_ONLINE_MUSIC = "online_music_enabled"
        private const val KEY_PAGER_HINT = "pager_hint_shown"
        private const val KEY_LIBRARY_SCROLL = "library_scroll"
        private const val KEY_APP_NAME = "app_display_name"
        private const val KEY_ONLINE_SOURCE = "online_music_source"
        private const val KEY_ONLINE_HIDE_UNPLAYABLE = "online_hide_unplayable"
        private const val KEY_ONLINE_QUALITY = "online_music_quality"
        private const val KEY_ONLINE_DOWNLOAD_QUALITY = "online_download_quality"
        private const val KEY_ONLINE_HISTORY = "online_search_history"
        private const val KEY_ONLINE_MODE = "online_music_mode"
        private const val KEY_LX_ACTIVE_SOURCE = "lx_active_source_id"
        private const val KEY_LX_PLATFORM = "lx_platform"
        private const val KEY_LX_QUALITY = "lx_quality"
        private const val KEY_LX_DOWNLOAD_QUALITY = "lx_download_quality"
        private const val KEY_LX_VISUAL_STYLE = "lx_visual_style"
        private const val KEY_LX_DOWNLOAD_ENABLED = "lx_download_enabled"
        private const val KEY_LX_AUTO_FALLBACK = "lx_auto_fallback"
        private const val KEY_LX_HISTORY = "lx_search_history"
        private const val KEY_SCRIPT_SOURCE_ENABLED = "script_source_enabled"
        private const val KEY_SCRIPT_QUALITY = "script_source_quality"
        private const val KEY_SCRIPT_HISTORY = "script_search_history"

        /** 搜索历史最多存几条。再多这一行胶囊就翻不动了，而且没人会翻回去用 */
        const val MAX_ONLINE_HISTORY = 12
        private const val KEY_NETEASE_FILL = "netease_fill_enabled"
        private const val KEY_SNIFF_TARGETS = "sniff_targets"
        private val DEFAULT_SNIFF_TARGETS = setOf("NETEASE", "KUGOU", "TENCENT")
        private val VALID_SNIFF_TARGETS =
            com.sonance.player.data.netease.SniffApp.entries.map { it.name }.toSet()
        private const val KEY_DL_ENABLED = "online_download_enabled"
        private const val KEY_LOGGED_IN_DL_RESET = "logged_in_auto_dl_reset"
        private const val KEY_DL_WIFI_ONLY = "online_download_wifi_only"
        private const val KEY_DL_WITH_COVER = "online_download_with_cover"
        private const val KEY_DL_WITH_LYRICS = "online_download_with_lyrics"
        private const val KEY_DL_WITH_METADATA = "online_download_with_metadata"
        private const val KEY_DL_KEYS = "online_download_keys"
        private const val KEY_LYRICS_T2S = "lyrics_t2s"
        private const val KEY_LYRICS_FONT = "lyrics_font_sp"
        private const val KEY_LYRICS_ADAPT = "lyrics_adapt_mode"
        private const val KEY_LYRICS_TEXT_COLOR = "lyrics_text_color_argb"
        private const val KEY_LYRICS_FONT_BUMPED = "lyrics_font_bumped"
        private const val KEY_LYRICS_STYLE = "lyrics_style"
        private const val KEY_LYRICS_INK_VARIANT = "lyrics_ink_variant"
        private const val KEY_LYRICS_INK_PAPER = "lyrics_ink_paper"
        private const val KEY_INK_PLAYER_SHOW_LYRICS = "ink_player_show_lyrics"
        private const val KEY_INK_TABLET_LYRIC_ALIGN = "ink_tablet_lyric_align"
        private const val KEY_INK_SWITCH_MOTION = "ink_switch_motion"
        private const val KEY_APP_KEEP_SCREEN_ON = "app_keep_screen_on"
        private const val KEY_PLAYER_COVER_LYRIC_FONT = "player_cover_lyric_font_sp"

        const val MIN_PLAYER_COVER_LYRIC_FONT = 12
        const val MAX_PLAYER_COVER_LYRIC_FONT = 24
        const val DEFAULT_PLAYER_COVER_LYRIC_FONT = 17

        fun isPlayerCoverLyricFontKey(key: String?): Boolean = key == KEY_PLAYER_COVER_LYRIC_FONT
        fun isInkTabletLyricAlignKey(key: String?): Boolean = key == KEY_INK_TABLET_LYRIC_ALIGN
        private const val KEY_LYRICS_PLAYBAR = "lyrics_playbar"
        private const val KEY_LYRICS_PLAYBAR_STYLE = "lyrics_playbar_style"
        private const val KEY_LYRICS_OFFSETS = "lyrics_offsets"

        /** 歌词偏移的步进与上限（±30 秒） */
        const val LYRICS_OFFSET_STEP_MS = 500L
        const val MAX_LYRICS_OFFSET_MS = 30_000L

        /** 律动柱频谱同步手动微调步进与范围（-0.50s .. +1.00s，步幅 0.05s） */
        const val VIZ_LATENCY_STEP_MS = 50L
        const val MIN_VIZ_OFFSET_MS = -500L
        const val MAX_VIZ_OFFSET_MS = 1000L
        private const val KEY_VIZ_LATENCY_AUTO = "viz_latency_auto_sync"
        private const val KEY_VIZ_SYNC_OFFSET_MS = "viz_sync_manual_offset_ms"

        private const val KEY_GLASS_CLEARED = "glass_cleared"
        private const val KEY_GLASS_STYLE = "glass_style"
        private const val KEY_GLASS_BLUR = "glass_blur_dp"
        private const val KEY_GLASS_VIS = "glass_visibility"
        private const val KEY_SHELL_GLASS_STYLE = "shell_glass_style"
        private const val KEY_SHELL_GLASS_BLUR = "shell_glass_blur_dp"
        private const val KEY_SHELL_GLASS_VIS = "shell_glass_visibility"
        private const val KEY_VIZ_GLASS_STYLE = "viz_glass_style"
        private const val KEY_VIZ_GLASS_BLUR = "viz_glass_blur_dp"
        private const val KEY_VIZ_GLASS_VIS = "viz_glass_visibility"
        private const val KEY_MINI_STYLE = "mini_player_style"
        private const val KEY_MINI_GLASS_STYLE = "mini_glass_style"
        private const val KEY_MINI_GLASS_BLUR = "mini_glass_blur_dp"
        private const val KEY_MINI_GLASS_VIS = "mini_glass_visibility"
        private const val KEY_MINI_OPACITY = "mini_card_opacity"
        private const val KEY_MINI_PROGRESS = "mini_progress_style"
        private const val KEY_MINI_SHOW_TIME = "mini_show_time"
        private const val KEY_MINI_VISUALIZER_ENABLED = "mini_visualizer_enabled"
        private const val KEY_MINI_HORIZONTAL_GESTURE = "mini_horizontal_gesture"
        private const val KEY_MINI_BACKDROP_MATERIAL = "mini_backdrop_material"
        private const val KEY_MINI_SWIPE_STYLE = "mini_swipe_style"
        private const val KEY_LOCK_LYRICS = "lock_screen_lyrics"
        private const val KEY_DESKTOP_LYRICS_ENABLED = "desktop_lyrics_enabled"
        private const val KEY_DESKTOP_LYRICS_LOCKED = "desktop_lyrics_locked"
        private const val KEY_DESKTOP_LYRICS_FONT_SIZE = "desktop_lyrics_font_size"
        private const val KEY_DESKTOP_LYRICS_X = "desktop_lyrics_x"
        private const val KEY_DESKTOP_LYRICS_OFFSET_X = "desktop_lyrics_offset_x"
        private const val KEY_DESKTOP_LYRICS_Y = "desktop_lyrics_y"
        private const val KEY_DESKTOP_LYRICS_ALIGN = "desktop_lyrics_align"
        private const val KEY_DESKTOP_LYRICS_BG_MODE = "desktop_lyrics_bg_mode"
        private const val KEY_DESKTOP_LYRICS_TEXT_COLOR = "desktop_lyrics_text_color"
        private const val KEY_MINI_FLOAT_BOTTOM_DP = "mini_float_bottom_dp"
        private const val KEY_MINI_FLOAT_CORNER_DP = "mini_float_corner_dp"
        private const val KEY_MINI_FLOAT_CORNER_INDEPENDENT = "mini_float_corner_independent"
        private const val KEY_MINI_FLOAT_TOP_CORNER_DP = "mini_float_top_corner_dp"
        private const val KEY_MINI_FLOAT_BOTTOM_CORNER_DP = "mini_float_bottom_corner_dp"
        private const val KEY_MINI_COVER_CORNER_DP = "mini_cover_corner_dp"
        private const val KEY_MINI_FLOAT_SIDE_MARGIN_DP = "mini_float_side_margin_dp"
        private const val KEY_COVER_LYRICS_INLINE = "cover_lyrics_inline"
        private const val KEY_MINI_SWIPE_LEFT = "mini_swipe_left_pct"
        private const val KEY_MINI_SWIPE_RIGHT = "mini_swipe_right_pct"
        private const val KEY_MINI_HEIGHT = "mini_height_scale"
        private const val KEY_MINI_COVER = "mini_cover_scale"
        private const val KEY_LIST_ROW_STYLE = "list_row_style"
        private const val KEY_LIST_COVER_SCALE = "list_cover_scale"
        private const val KEY_HIDE_LIST_INDEX = "hide_list_index"
        private const val KEY_HIDE_LIST_DURATION = "hide_list_duration"
        private const val KEY_SHOW_LIST_PLAY_COUNT = "show_list_play_count"
        private const val KEY_HIRES_BADGE_ENABLED = "hires_badge_enabled"
        private const val KEY_HIRES_BADGE_SIZE = "hires_badge_size"
        private const val KEY_PROGRESS_BAR_GLOW = "progress_bar_glow_enabled"
        private const val KEY_PROGRESS_GLOW_STYLE = "progress_glow_style"
        private const val KEY_TOP_BAR_LOGO = "top_bar_logo_id"
        private const val KEY_PLAYER_SHARED_BACKDROP_FLING = "player_shared_backdrop_fling"
        private const val KEY_LIST_SWITCH_EFFECT_ENABLED = "list_switch_effect_enabled"
        private const val KEY_MINI_SWITCH_EFFECT_ENABLED = "mini_switch_effect_enabled"
        private const val KEY_LIST_SWITCH_FLIP_MS = "list_switch_flip_ms"
        private const val KEY_LIST_SWITCH_COVER_FX = "list_switch_cover_fx"
        private const val KEY_LIST_SWITCH_RIPPLE_MS = "list_switch_ripple_ms"
        private const val KEY_LIST_SWITCH_RIPPLE_WIDTH_DP = "list_switch_ripple_width_dp"
        private const val KEY_LIST_SWITCH_RIPPLE_ALPHA_PCT = "list_switch_ripple_alpha_pct"
        private const val KEY_LIST_SWITCH_RIPPLE_STYLE = "list_switch_ripple_style"
        private const val KEY_LIST_SWITCH_RIPPLE_FADE_PCT = "list_switch_ripple_fade_pct"
        private const val KEY_LIST_SWITCH_REFRACT_PCT = "list_switch_refract_pct"
        const val DEFAULT_LIST_SWITCH_FLIP_MS = 210
        const val DEFAULT_LIST_SWITCH_COVER_FX = "flip"
        const val DEFAULT_LIST_SWITCH_RIPPLE_MS = 870
        const val DEFAULT_LIST_SWITCH_RIPPLE_WIDTH_DP = 96
        const val DEFAULT_LIST_SWITCH_RIPPLE_ALPHA_PCT = 52
        const val DEFAULT_LIST_SWITCH_RIPPLE_STYLE = "glass_tide"
        const val DEFAULT_LIST_SWITCH_RIPPLE_FADE_PCT = 45
        const val DEFAULT_LIST_SWITCH_REFRACT_PCT = 100
        private const val KEY_PLAYER_COVER_SIZE = "player_cover_size"
        private const val KEY_PLAYER_BG_FOLLOW_LIST = "player_bg_follow_list"
        private const val KEY_SCROLL_HAPTIC = "scroll_haptic_enabled"
        private const val KEY_RIGHT_RAIL_LETTERS = "right_rail_letters"

        /** B 站缓存视频的播放模式，存 [com.sonance.player.playback.PlayMode.ordinal] */
        private const val KEY_BILI_PLAY_MODE = "bili_play_mode"

        /** 播放页画面提亮档位（0=关 1=弱 2=中 3=强） */
        private const val KEY_BILI_BRIGHTNESS_GAIN = "bili_brightness_gain"

        /** B 站播放页操作菜单的位置（屏幕比例，-1 = 未设置）与拖动标记 */
        private const val KEY_BILI_MENU_X = "bili_menu_x"
        private const val KEY_BILI_MENU_Y = "bili_menu_y"
        private const val KEY_BILI_MENU_DRAGGED = "bili_menu_dragged"
        private const val KEY_BILI_MENU_ANCHOR_X = "bili_menu_anchor_x"
        private const val KEY_BILI_MENU_ANCHOR_Y = "bili_menu_anchor_y"
        private const val KEY_BILI_FLOAT_X = "bili_float_x"
        private const val KEY_BILI_FLOAT_Y = "bili_float_y"
        private const val KEY_BILI_BACKGROUND_PLAY = "bili_background_play"
        private const val KEY_COVER_ENABLED = "online_cover_enabled"
        private const val KEY_COVER_PIN = "cover_pin_"
        private const val KEY_EQ_ENABLED = "eq_enabled"
        private const val KEY_EQ_PRESET = "eq_preset"
        private const val KEY_EQ_BANDS = "eq_custom_bands"
        private const val KEY_SOUND_FX_ENABLED = "sound_fx_enabled"
        private const val KEY_SOUND_PRESET = "sound_preset_id"
        private const val KEY_SOUND_FX_PARAMS = "sound_fx_params"
        private const val KEY_SOUND_PRESET_INTENSITY = "sound_preset_intensity"
        private const val KEY_SOUND_AUTO_ROUTE = "sound_auto_route"
        private const val KEY_SOUND_ROUTE_PREFIX = "sound_route_preset_"
        private const val KEY_SYSTEM_AUDIO_EFFECT = "system_audio_effect_enabled"

        /** 歌词字号默认值 20sp（旧版是 18sp，反馈偏小，见 [migrateOnce]） */
        const val DEFAULT_LYRICS_FONT = 20
        const val MIN_LYRICS_FONT = 14
        const val MAX_LYRICS_FONT = 30
        private const val KEY_HIDDEN_IDS = "hidden_song_ids"
        private const val KEY_PLAY_SPEED = "play_speed"
        private const val KEY_KARAOKE_ENABLED = "karaoke_enabled"
        private const val KEY_LYRICS_HIDE_STATUS_BAR = "lyrics_hide_status_bar"
        private const val KEY_LYRICS_SCROLL_HAPTIC = "lyrics_scroll_haptic"
        private const val KEY_LYRICS_KEEP_SCREEN_ON = "lyrics_keep_screen_on"
        private const val KEY_PLAYER_HIDE_VOLUME_BAR = "player_hide_volume_bar"
        private const val KEY_SLEEP_TIMER_DEADLINE = "sleep_timer_deadline_elapsed"
        private const val KEY_SLEEP_TIMER_ANCHOR = "sleep_timer_after_current_anchor"
        private const val KEY_VISUALIZER_HIDE_STATUS_BAR = "visualizer_hide_status_bar"
        private const val KEY_EXCLUDED_DIRS = "excluded_dirs"
        private const val KEY_SONGS_CACHE = "songs_cache_json"
        private const val KEY_LIBRARY_INDEX = "library_index_json"
        private const val KEY_SCAN_AT = "last_scan_at"
        private const val KEY_AUTO_SCAN_ON_LAUNCH = "auto_scan_on_launch"
        private const val KEY_ARTIST_MATCHING_ENABLED = "artist_matching_enabled"
        private const val FILE_SONGS_CACHE = "library_songs_cache.json"
        private const val FILE_LIBRARY_INDEX = "library_index_cache.json"
        private const val KEY_COMPAT_TREE = "compat_tree_uri"
        private const val KEY_COMPAT_TREE_LABEL = "compat_tree_label"
        private const val KEY_SAF_SCAN_TREES = "saf_scan_trees"
        private const val KEY_RESTORE_OUT_URI = "restore_out_uri"
        private const val KEY_RESTORE_OUT_LABEL = "restore_out_label"
        private const val KEY_LOCAL_CACHE_TREE_URI = "local_cache_tree_uri"
        private const val KEY_LOCAL_CACHE_TREE_LABEL = "local_cache_tree_label"
        private const val KEY_CONVERSION_UNLOCK_UNTIL = "conversion_unlock_until"
        private const val KEY_ASKED_NOTIFY_PERM = "asked_notify_perm"
        private const val KEY_EXTERNAL_LYRICS_ENABLED = "external_lyrics_enabled"
        private const val KEY_SHAKE_NEXT_ENABLED = "shake_next_enabled"
        private const val KEY_SHAKE_SCREEN_OFF_ENABLED = "shake_screen_off_enabled"
        private const val KEY_SHAKE_POCKET_GUARD_ENABLED = "shake_pocket_guard_enabled"
        private const val KEY_SHAKE_SENSITIVITY = "shake_sensitivity"
        private const val KEY_CUSTOM_SHELL_BG_ENABLED = "custom_shell_bg_enabled"
        private const val KEY_CUSTOM_SHELL_BG_REV = "custom_shell_bg_rev"
        private const val KEY_CUSTOM_SHELL_BG_BLUR = "custom_shell_bg_blur"
        private const val KEY_CUSTOM_SHELL_BG_DIM = "custom_shell_bg_dim"
        private const val KEY_CUSTOM_PLAYER_BG_ENABLED = "custom_player_bg_enabled"
        private const val KEY_CUSTOM_PLAYER_BG_REV = "custom_player_bg_rev"
        private const val KEY_CUSTOM_PLAYER_BG_BLUR = "custom_player_bg_blur"
        private const val KEY_CUSTOM_PLAYER_BG_DIM = "custom_player_bg_dim"
        private const val KEY_ALLOW_MIX_WITH_OTHERS = "allow_mix_with_others"
        private const val KEY_AUTO_PLAY_ON_LAUNCH = "auto_play_on_launch"
        private const val KEY_BLUETOOTH_AUTO_PLAY = "bluetooth_auto_play"
        private const val KEY_ERROR_AUTO_SKIP_SEC = "error_auto_skip_sec"
        private const val KEY_PLAY_BTN_SIZE = "play_btn_size"
        private const val KEY_LYRICS_SHOW_TOP_CAPSULE = "lyrics_show_top_capsule"
        private const val KEY_LYRICS_SHOW_BOTTOM_INFO = "lyrics_show_bottom_info"
        private const val KEY_PLAYER_HIDE_STATUS_BAR = "player_hide_status_bar"
        private const val KEY_PLAYER_COVER_BREATH = "player_cover_breath_enabled"
        private const val KEY_VIZ_BAR_SQUARE_CAP = "viz_bar_square_cap"
        private const val KEY_CUSTOM_TOP_BAR_LOGO_REV = "custom_top_bar_logo_rev"

        fun isPlayButtonPrefKey(key: String?): Boolean = key == KEY_PLAY_BTN_GLOW ||
            key == KEY_PLAY_BTN_SHAPE ||
            key == KEY_MINI_PLAY_BTN_SHAPE ||
            key == KEY_PLAY_BTN_SIZE ||
            key == KEY_PLAY_BTN_ICON_STYLE ||
            key == KEY_PLAY_BTN_ICON_SCALE ||
            key == KEY_PLAY_BTN_HAPTICS

        fun isLyricsScrollHapticKey(key: String?): Boolean = key == KEY_LYRICS_SCROLL_HAPTIC

        fun isLyricsAdaptModeKey(key: String?): Boolean = key == KEY_LYRICS_ADAPT

        fun isLyricsTextColorKey(key: String?): Boolean = key == KEY_LYRICS_TEXT_COLOR
    }
}

/**
 * 算出存完这个词之后，搜索历史应该长什么样。
 *
 * ## 三条规则
 *
 * 1. **去重并提到最前** —— 同一个词搜第二次，它不该留在原地：用户现在关心的就是它
 * 2. **截断到 [max] 条** —— 再多这排胶囊就翻不动了，而且没人会翻回去用
 * 3. **空词不动** —— 空着输入框触发的搜索（清空那次）不该往历史里塞一个空条
 *
 * 放在**文件级**而不是 `Prefs` 类里：纯函数，JVM 单测不用构造 SharedPreferences。
 *
 * @param existing 现在的历史（最新在前）
 * @param term     这次搜到的词
 * @param max      最多留几条
 */
internal fun nextOnlineHistory(existing: List<String>, term: String, max: Int): List<String> {
    val t = term.replace('\n', ' ').trim()
    if (t.isEmpty()) return existing
    return (listOf(t) + existing.filter { it != t }).take(max.coerceAtLeast(1))
}

/**
 * 从原子持久文件读取文本缓存；若文件尚未创建，则平滑迁移旧 SharedPreferences 字段并清理旧 key。
 */
internal fun readDurableTextCache(
    file: File,
    legacyFallback: () -> String?,
    clearLegacy: () -> Unit
): String? {
    val existing = DurableCacheFile.read(file)?.toString(Charsets.UTF_8)
    if (!existing.isNullOrBlank()) return existing
    val legacy = legacyFallback()?.takeIf { it.isNotBlank() } ?: return null
    val migrated = DurableCacheFile.write(
        file = file,
        bytes = legacy.toByteArray(Charsets.UTF_8),
        sync = true,
        preserveNonEmpty = true
    )
    if (migrated) clearLegacy()
    return legacy
}

/**
 * 将曲库/索引等大块 JSON 同步原子落盘，避免 SharedPreferences.apply() 在强杀或切桌面图标时丢缓存。
 */
internal fun writeDurableTextCache(
    file: File,
    value: String?,
    clearLegacy: () -> Unit
) {
    if (value.isNullOrBlank()) {
        DurableCacheFile.delete(file)
    } else {
        DurableCacheFile.write(
            file = file,
            bytes = value.toByteArray(Charsets.UTF_8),
            sync = true,
            preserveNonEmpty = false
        )
    }
    clearLegacy()
}
