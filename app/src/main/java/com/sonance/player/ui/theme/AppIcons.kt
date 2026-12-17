package com.sonance.player.ui.theme

import androidx.annotation.DrawableRes
import com.sonance.player.R

/**
 * 桌面应用图标分组。
 * - [LUXURY]：方案 B 现代微质感扁平（半步通透）19 款高定图标，每款均配齐「暗色 / 亮色」双套风格。
 * - [CLASSIC]：原有 53 款经典全集，完全保留不变。
 */
enum class AppIconCategory(val title: String, val subtitle: String) {
    LUXURY("微质感高定", "19 款雕塑级扁平 · 暗色 / 亮色一键切换"),
    CLASSIC("经典全集", "原有 53 款多样风格"),
}

/** 微质感高定图标的暗色 / 亮色风格维度 */
enum class AppIconTone(val title: String) {
    DARK("暗色"),
    LIGHT("亮色"),
}

/**
 * 可选的应用图标。切换靠 [android.content.pm.PackageManager.setComponentEnabledSetting]
 * 在 manifest 里声明的 activity-alias 之间互切——这是 Android 上换桌面图标的唯一官方途径。
 */
data class AppIconVariant(
    val id: String,
    val label: String,
    @DrawableRes val preview: Int,
    val aliasName: String,
    @DrawableRes val icon: Int,
    /** 自适应图标背景色（ARGB），设置页预览用 */
    val bgColor: androidx.compose.ui.graphics.Color,
    val category: AppIconCategory = AppIconCategory.CLASSIC,
    /** 预览图本身已包含完整满幅底板微光渐变时为 true，设置页卡片无需额外内边距 */
    val fullBleedPreview: Boolean = false,
    /** 仅 [AppIconCategory.LUXURY] 使用：标识该图标属于暗色套系还是亮色套系 */
    val tone: AppIconTone = AppIconTone.DARK,
)

object AppIcons {

    /**
     * 默认图标：lux_crest「曜墨漆器 · 朱砂双澜」（暗色高定）。
     * manifest 里默认启用的 alias 与 [com.sonance.player.data.Prefs.appIconId]
     * 的兜底值都以它为准 —— 三处要一起改。
     */
    const val DEFAULT_ID = "lux_crest"

    private fun v(
        id: String,
        label: String,
        preview: Int,
        icon: Int,
        bgArgb: Long,
        category: AppIconCategory = AppIconCategory.CLASSIC,
        fullBleedPreview: Boolean = false,
        tone: AppIconTone = AppIconTone.DARK,
    ) =
        AppIconVariant(
            id = id,
            label = label,
            preview = preview,
            aliasName = "com.sonance.player.alias.Icon_$id",
            icon = icon,
            bgColor = androidx.compose.ui.graphics.Color(bgArgb),
            category = category,
            fullBleedPreview = fullBleedPreview,
            tone = tone,
        )

    private fun lux(
        id: String,
        label: String,
        preview: Int,
        icon: Int,
        bgArgb: Long,
        tone: AppIconTone = AppIconTone.DARK,
    ) = v(id, label, preview, icon, bgArgb, category = AppIconCategory.LUXURY, fullBleedPreview = true, tone = tone)

    /** 19 款微质感高定 · 暗色套系（保留原有 16 款暗色完全不变 + 为原有 3 款浅瓷补齐暗色版） */
    val luxuryDark: List<AppIconVariant> = listOf(
        lux("lux_swave", "清韵双涟 · S 丝带", R.drawable.logo_lux_swave, R.mipmap.ic_launcher_lux_swave, 0xFF0A201C, AppIconTone.DARK),
        lux("lux_crest", "曜墨漆器 · 朱砂双澜", R.drawable.logo_lux_crest, R.mipmap.ic_launcher_lux_crest, 0xFF12141A, AppIconTone.DARK),
        lux("lux_petal", "静谧回响 · 渐收声翼", R.drawable.logo_lux_petal, R.mipmap.ic_launcher_lux_petal, 0xFF0A201C, AppIconTone.DARK),
        lux("lux_silk_disc", "丝绸黑曜 · 静谧唱片", R.drawable.logo_lux_silk_disc, R.mipmap.ic_launcher_lux_silk_disc, 0xFF13151B, AppIconTone.DARK),
        lux("lux_glass_chord", "琉璃和弦 · 三层音片", R.drawable.logo_lux_glass_chord, R.mipmap.ic_launcher_lux_glass_chord, 0xFF0C101C, AppIconTone.DARK),
        lux("lux_d_porcelain_wing", "月白玉翼 · 暗瓷旗舰", R.drawable.logo_lux_d_porcelain_wing, R.mipmap.ic_launcher_lux_d_porcelain_wing, 0xFF14161D, AppIconTone.DARK),
        lux("lux_celadon_flow", "松烟流金 · 声螺新韵", R.drawable.logo_lux_celadon_flow, R.mipmap.ic_launcher_lux_celadon_flow, 0xFF0E221E, AppIconTone.DARK),
        lux("lux_crimson_note", "丝绒绯韵 · 琉璃音符", R.drawable.logo_lux_crimson_note, R.mipmap.ic_launcher_lux_crimson_note, 0xFF9A182D, AppIconTone.DARK),
        lux("lux_obsidian_aura", "曜黑声场 · 静谧空间", R.drawable.logo_lux_obsidian_aura, R.mipmap.ic_launcher_lux_obsidian_aura, 0xFF101218, AppIconTone.DARK),
        lux("lux_glacier_arc", "冰川音弧 · 三阶折光", R.drawable.logo_lux_glacier_arc, R.mipmap.ic_launcher_lux_glacier_arc, 0xFF0A111E, AppIconTone.DARK),
        lux("lux_gilded_crescent", "鎏金弦月 · 双弧环抱", R.drawable.logo_lux_gilded_crescent, R.mipmap.ic_launcher_lux_gilded_crescent, 0xFF11100E, AppIconTone.DARK),
        lux("lux_d_calligraphy_disc", "宣纸墨韵 · 玄墨禅环", R.drawable.logo_lux_d_calligraphy_disc, R.mipmap.ic_launcher_lux_d_calligraphy_disc, 0xFF131418, AppIconTone.DARK),
        lux("lux_velvet_chord", "绯金双柱 · 斜切声阶", R.drawable.logo_lux_velvet_chord, R.mipmap.ic_launcher_lux_velvet_chord, 0xFF310A15, AppIconTone.DARK),
        lux("lux_optical_layers", "棱镜叠层 · 空间解析", R.drawable.logo_lux_optical_layers, R.mipmap.ic_launcher_lux_optical_layers, 0xFF0E1017, AppIconTone.DARK),
        lux("lux_jade_resonance", "翡翠玉玦 · 偏心玉环", R.drawable.logo_lux_jade_resonance, R.mipmap.ic_launcher_lux_jade_resonance, 0xFF0A201C, AppIconTone.DARK),
        lux("lux_d_dawn_glass", "晨曦双片 · 暮色磨砂", R.drawable.logo_lux_d_dawn_glass, R.mipmap.ic_launcher_lux_d_dawn_glass, 0xFF141620, AppIconTone.DARK),
        lux("lux_nocturne_platter", "夜曲破框 · 偏心黑胶", R.drawable.logo_lux_nocturne_platter, R.mipmap.ic_launcher_lux_nocturne_platter, 0xFF101218, AppIconTone.DARK),
        lux("lux_abyssal_ribbon", "深海折浪 · 宽幅丝绸", R.drawable.logo_lux_abyssal_ribbon, R.mipmap.ic_launcher_lux_abyssal_ribbon, 0xFF0A1224, AppIconTone.DARK),
        lux("lux_stealth_play", "暗刻曜黑 · 低奢声翼", R.drawable.logo_lux_stealth_play, R.mipmap.ic_launcher_lux_stealth_play, 0xFF0E1014, AppIconTone.DARK),
    )

    /** 19 款微质感高定 · 亮色套系（与暗色套系一一对应原位切换，保留原有 3 款浅瓷原样不变） */
    val luxuryLight: List<AppIconVariant> = listOf(
        lux("lux_l_swave", "清韵双涟 · 亮色青瓷", R.drawable.logo_lux_l_swave, R.mipmap.ic_launcher_lux_l_swave, 0xFFEAF6F1, AppIconTone.LIGHT),
        lux("lux_l_crest", "月白宣瓷 · 朱砂双澜", R.drawable.logo_lux_l_crest, R.mipmap.ic_launcher_lux_l_crest, 0xFFF7F5F0, AppIconTone.LIGHT),
        lux("lux_l_petal", "静谧回响 · 亮色青瓷", R.drawable.logo_lux_l_petal, R.mipmap.ic_launcher_lux_l_petal, 0xFFEAF6F1, AppIconTone.LIGHT),
        lux("lux_l_silk_disc", "丝绸黑曜 · 亮色羊脂", R.drawable.logo_lux_l_silk_disc, R.mipmap.ic_launcher_lux_l_silk_disc, 0xFFF4EFE6, AppIconTone.LIGHT),
        lux("lux_l_glass_chord", "琉璃和弦 · 亮色晴空", R.drawable.logo_lux_l_glass_chord, R.mipmap.ic_launcher_lux_l_glass_chord, 0xFFECF3FF, AppIconTone.LIGHT),
        lux("lux_porcelain_wing", "月白玉翼 · 浅瓷旗舰", R.drawable.logo_lux_porcelain_wing, R.mipmap.ic_launcher_lux_porcelain_wing, 0xFFF3EFE7, AppIconTone.LIGHT),
        lux("lux_l_celadon_flow", "松烟流金 · 亮色天青", R.drawable.logo_lux_l_celadon_flow, R.mipmap.ic_launcher_lux_l_celadon_flow, 0xFFECF5F1, AppIconTone.LIGHT),
        lux("lux_l_crimson_note", "丝绒绯韵 · 亮色粉瓷", R.drawable.logo_lux_l_crimson_note, R.mipmap.ic_launcher_lux_l_crimson_note, 0xFFFCEEF1, AppIconTone.LIGHT),
        lux("lux_l_obsidian_aura", "曜黑声场 · 亮色冰银", R.drawable.logo_lux_l_obsidian_aura, R.mipmap.ic_launcher_lux_l_obsidian_aura, 0xFFEFF3FA, AppIconTone.LIGHT),
        lux("lux_l_glacier_arc", "冰川音弧 · 亮色冰川", R.drawable.logo_lux_l_glacier_arc, R.mipmap.ic_launcher_lux_l_glacier_arc, 0xFFEAF5FE, AppIconTone.LIGHT),
        lux("lux_l_gilded_crescent", "鎏金弦月 · 亮色象牙", R.drawable.logo_lux_l_gilded_crescent, R.mipmap.ic_launcher_lux_l_gilded_crescent, 0xFFF6F1E5, AppIconTone.LIGHT),
        lux("lux_calligraphy_disc", "宣纸墨韵 · 东方禅环", R.drawable.logo_lux_calligraphy_disc, R.mipmap.ic_launcher_lux_calligraphy_disc, 0xFFF2EDE4, AppIconTone.LIGHT),
        lux("lux_l_velvet_chord", "绯金双柱 · 亮色粉瓷", R.drawable.logo_lux_l_velvet_chord, R.mipmap.ic_launcher_lux_l_velvet_chord, 0xFFFBEFF1, AppIconTone.LIGHT),
        lux("lux_l_optical_layers", "棱镜叠层 · 亮色雪瓷", R.drawable.logo_lux_l_optical_layers, R.mipmap.ic_launcher_lux_l_optical_layers, 0xFFEEF2FC, AppIconTone.LIGHT),
        lux("lux_l_jade_resonance", "翡翠玉玦 · 亮色青白", R.drawable.logo_lux_l_jade_resonance, R.mipmap.ic_launcher_lux_l_jade_resonance, 0xFFEBF7F2, AppIconTone.LIGHT),
        lux("lux_dawn_glass", "晨曦双片 · 柔光磨砂", R.drawable.logo_lux_dawn_glass, R.mipmap.ic_launcher_lux_dawn_glass, 0xFFF5EFE6, AppIconTone.LIGHT),
        lux("lux_l_nocturne_platter", "夜曲破框 · 亮色云母", R.drawable.logo_lux_l_nocturne_platter, R.mipmap.ic_launcher_lux_l_nocturne_platter, 0xFFF3F1EC, AppIconTone.LIGHT),
        lux("lux_l_abyssal_ribbon", "深海折浪 · 亮色清泉", R.drawable.logo_lux_l_abyssal_ribbon, R.mipmap.ic_launcher_lux_l_abyssal_ribbon, 0xFFECF4FE, AppIconTone.LIGHT),
        lux("lux_l_stealth_play", "暗刻曜黑 · 亮色钛银", R.drawable.logo_lux_l_stealth_play, R.mipmap.ic_launcher_lux_l_stealth_play, 0xFFF1F3F7, AppIconTone.LIGHT),
    )

    /** 全部 38 款微质感高定图标（19 款暗色 + 19 款亮色） */
    val luxury: List<AppIconVariant> = luxuryDark + luxuryLight

    fun luxuryByTone(tone: AppIconTone): List<AppIconVariant> = when (tone) {
        AppIconTone.DARK -> luxuryDark
        AppIconTone.LIGHT -> luxuryLight
    }

    /** 原有 53 款经典全集，保持完全不变 */
    val classic: List<AppIconVariant> = listOf(
        v("s2_4", "均衡器 · 圆弧波形", R.drawable.logo_s2_4, R.mipmap.ic_launcher_s2_4, 0xFF0D2826),
        v("sonance_dial", "回响之钮 · 触感徽章", R.drawable.logo_sonance_dial, R.mipmap.ic_launcher_sonance_dial, 0xFF131518),
        v("min_vinyl", "极简黑胶 · 同心韵律", R.drawable.logo_min_vinyl, R.mipmap.ic_launcher_min_vinyl, 0xFF141416),
        v("bauhaus_play", "包豪斯 · 几何棱镜", R.drawable.logo_bauhaus_play, R.mipmap.ic_launcher_bauhaus_play, 0xFFF2ECE1),
        v("tuning_fork", "音叉 · 共振之声", R.drawable.logo_tuning_fork, R.mipmap.ic_launcher_tuning_fork, 0xFF1A2228),
        v("metronome", "节拍器 · 黄金律动", R.drawable.logo_metronome, R.mipmap.ic_launcher_metronome, 0xFF241E1A),
        v("golden_pause", "双柱 · 静谧停顿", R.drawable.logo_golden_pause, R.mipmap.ic_launcher_golden_pause, 0xFFEDE6D8),
        v("retro_cassette", "复古磁带 · 双轮卡座", R.drawable.logo_retro_cassette, R.mipmap.ic_launcher_retro_cassette, 0xFF1E1B18),
        v("turntable_arm", "黑胶唱机 · 落针时刻", R.drawable.logo_turntable_arm, R.mipmap.ic_launcher_turntable_arm, 0xFF261C16),
        v("vacuum_tube", "电子管 · 暖光胆机", R.drawable.logo_vacuum_tube, R.mipmap.ic_launcher_vacuum_tube, 0xFF141010),
        v("studio_fader", "调音台 · 三轨推子", R.drawable.logo_studio_fader, R.mipmap.ic_launcher_studio_fader, 0xFF1C2127),
        v("hifi_headphones", "监听耳机 · 声学架构", R.drawable.logo_hifi_headphones, R.mipmap.ic_launcher_hifi_headphones, 0xFF162032),
        v("speaker_driver", "发烧音箱 · 同轴单元", R.drawable.logo_speaker_driver, R.mipmap.ic_launcher_speaker_driver, 0xFF202022),
        v("aurora_wave", "极光声波 · 流体渐变", R.drawable.logo_aurora_wave, R.mipmap.ic_launcher_aurora_wave, 0xFF090D16),
        v("synth_grid", "合成器 · 脉冲矩阵", R.drawable.logo_synth_grid, R.mipmap.ic_launcher_synth_grid, 0xFF120B24),
        v("midnight_gold", "午夜鎏金 · 黑胶徽章", R.drawable.logo_midnight_gold, R.mipmap.ic_launcher_midnight_gold, 0xFF0B0B0D),
        v("spatial_sonar", "空间音频 · 声呐脉冲", R.drawable.logo_spatial_sonar, R.mipmap.ic_launcher_spatial_sonar, 0xFF071A1D),
        v("cyber_eq", "赛博频谱 · 峰值跃动", R.drawable.logo_cyber_eq, R.mipmap.ic_launcher_cyber_eq, 0xFF140E1C),
        v("gramophone", "留声机 · 晨曦铜号", R.drawable.logo_gramophone, R.mipmap.ic_launcher_gramophone, 0xFFF5EBE0),
        v("acoustic_shell", "海螺共鸣 · 声学螺旋", R.drawable.logo_acoustic_shell, R.mipmap.ic_launcher_acoustic_shell, 0xFF152824),
        v("kalimba_tines", "卡林巴 · 拇指琴键", R.drawable.logo_kalimba_tines, R.mipmap.ic_launcher_kalimba_tines, 0xFF2C1D14),
        v("sunset_tape", "日落磁带 · 暖阳沙丘", R.drawable.logo_sunset_tape, R.mipmap.ic_launcher_sunset_tape, 0xFFF4DFD0),
        v("bamboo_flute", "竹笛 · 东方清韵", R.drawable.logo_bamboo_flute, R.mipmap.ic_launcher_bamboo_flute, 0xFF182218),
        v("sonance_s", "Sonance · 声纹 S 徽章", R.drawable.logo_sonance_s, R.mipmap.ic_launcher_sonance_s, 0xFF111318),
        v("mobius_loop", "莫比乌斯 · 无限循环", R.drawable.logo_mobius_loop, R.mipmap.ic_launcher_mobius_loop, 0xFF1A1826),
        v("dot_matrix", "点阵声场 · 像素律动", R.drawable.logo_dot_matrix, R.mipmap.ic_launcher_dot_matrix, 0xFF0F172A),
        v("acoustic_prism", "声学棱镜 · 折射音束", R.drawable.logo_acoustic_prism, R.mipmap.ic_launcher_acoustic_prism, 0xFF121214),
        v("stereo_wings", "双声道 · 蝴蝶振翅", R.drawable.logo_stereo_wings, R.mipmap.ic_launcher_stereo_wings, 0xFF24101C),
        v("mint_vinyl", "薄荷黑胶 · 清新唱片", R.drawable.logo_mint_vinyl, R.mipmap.ic_launcher_mint_vinyl, 0xFFDFF2EA),
        v("lavender_note", "薰衣草 · 灵动双音符", R.drawable.logo_lavender_note, R.mipmap.ic_launcher_lavender_note, 0xFFEAE4F7),
        v("coral_wave", "珊瑚暖波 · 柔光律动", R.drawable.logo_coral_wave, R.mipmap.ic_launcher_coral_wave, 0xFFFCE8E4),
        v("sky_cloudphone", "晴空云朵 · 轻盈漫步", R.drawable.logo_sky_cloudphone, R.mipmap.ic_launcher_sky_cloudphone, 0xFFE3F0FA),
        v("lemon_disc", "柑橘光盘 · 闪耀 CD", R.drawable.logo_lemon_disc, R.mipmap.ic_launcher_lemon_disc, 0xFFFFF5D6),
        v("saturn_ring", "土星环 · 星际漫游", R.drawable.logo_saturn_ring, R.mipmap.ic_launcher_saturn_ring, 0xFF0B1021),
        v("crescent_cat", "月夜猫影 · 静谧窗台", R.drawable.logo_crescent_cat, R.mipmap.ic_launcher_crescent_cat, 0xFF181A2F),
        v("paper_plane", "折纸飞船 · 逆风启航", R.drawable.logo_paper_plane, R.mipmap.ic_launcher_paper_plane, 0xFFE0F2FE),
        v("origami_crane", "千纸鹤 · 几何折纸", R.drawable.logo_origami_crane, R.mipmap.ic_launcher_origami_crane, 0xFFFDF2F8),
        v("crystal_hourglass", "星沙漏 · 时间胶囊", R.drawable.logo_crystal_hourglass, R.mipmap.ic_launcher_crystal_hourglass, 0xFF1C1427),
        v("nebula_portal", "虫洞 · 折叠时空", R.drawable.logo_nebula_portal, R.mipmap.ic_launcher_nebula_portal, 0xFF090910),
        v("compass_star", "北极星 · 航海罗盘", R.drawable.logo_compass_star, R.mipmap.ic_launcher_compass_star, 0xFF132226),
        v("fuji_mist", "雪顶山峦 · 晨雾微光", R.drawable.logo_fuji_mist, R.mipmap.ic_launcher_fuji_mist, 0xFFECE7DF),
        v("koi_pond", "双鲤戏水 · 太极锦鲤", R.drawable.logo_koi_pond, R.mipmap.ic_launcher_koi_pond, 0xFF0E272A),
        v("matcha_tea", "抹茶碗 · 一期一会", R.drawable.logo_matcha_tea, R.mipmap.ic_launcher_matcha_tea, 0xFFF0EDE4),
        v("paper_lantern", "夜灯笼 · 暖光微醺", R.drawable.logo_paper_lantern, R.mipmap.ic_launcher_paper_lantern, 0xFF1A1110),
        v("torii_gate", "朱红鸟居 · 静谧之门", R.drawable.logo_torii_gate, R.mipmap.ic_launcher_torii_gate, 0xFFF7E8D8),
        v("ink_bamboo", "墨竹 · 留白印章", R.drawable.logo_ink_bamboo, R.mipmap.ic_launcher_ink_bamboo, 0xFFF4F1EA),
        v("pixel_heart", "像素之心 · 8-Bit 脉冲", R.drawable.logo_pixel_heart, R.mipmap.ic_launcher_pixel_heart, 0xFF16161D),
        v("floppy_disk", "3.5寸软盘 · 复古记忆", R.drawable.logo_floppy_disk, R.mipmap.ic_launcher_floppy_disk, 0xFF1D2B53),
        v("arcade_ghost", "街机幽灵 · 霓虹迷宫", R.drawable.logo_arcade_ghost, R.mipmap.ic_launcher_arcade_ghost, 0xFF0D0D1A),
        v("melting_clock", "液态时钟 · 超现实", R.drawable.logo_melting_clock, R.mipmap.ic_launcher_melting_clock, 0xFF26201B),
        v("coffee_steam", "浓缩咖啡 · 灵感热气", R.drawable.logo_coffee_steam, R.mipmap.ic_launcher_coffee_steam, 0xFFF5EBE1),
        v("rubber_duck", "波普小鸭 · 浴室哲学", R.drawable.logo_rubber_duck, R.mipmap.ic_launcher_rubber_duck, 0xFF2563EB),
        v("bonsai_tree", "悬浮盆景 · 微观生态", R.drawable.logo_bonsai_tree, R.mipmap.ic_launcher_bonsai_tree, 0xFF17201C),
    )

    val all: List<AppIconVariant> = luxury + classic

    fun byCategory(category: AppIconCategory): List<AppIconVariant> = when (category) {
        AppIconCategory.LUXURY -> luxury
        AppIconCategory.CLASSIC -> classic
    }

    fun byId(id: String?): AppIconVariant =
        all.firstOrNull { it.id == id } ?: byIdDefault()

    private fun byIdDefault(): AppIconVariant = all.first { it.id == DEFAULT_ID }
}
