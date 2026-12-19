package com.sonance.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * 一套皮肤的全部设计令牌。深色 / 浅色皮肤共用同一份结构。
 */
@Immutable
data class Skin(
    val id: String,
    val name: String,
    val tagline: String,
    val isLight: Boolean,
    // 背景层次
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    // 描边
    val border: Color,
    val border2: Color,
    // 文字
    val text: Color,
    val textDim: Color,
    val textMuted: Color,
    // 强调色
    val accent: Color,
    val accentDim: Color,
    val onAccent: Color,
    val accentGlow: Color,
    // 状态色
    val danger: Color,
    // 无封面时的占位渐变
    val gradients: List<List<Color>>,
    /**
     * 这套皮肤**自带**的玻璃质感；null = 普通皮肤。
     *
     * 「毛玻璃 / 液态玻璃」光靠颜色令牌表达不出来 —— 它得让歌词页、律动柱页、
     * 悬浮迷你播放条真的去糊一层封面。所以带玻璃的皮肤在**被选中的那一刻**
     * 会把这几处的玻璃样式一起切到这一档（见 ViewModel.changeSkin）：
     * 选主题 = 一次点完整套观感，不用再去三个地方各调一次。
     */
    val glass: GlassStyle? = null,
    /**
     * 沉浸皮肤：主界面没有自己的底色，背景就是当前播放封面的液态玻璃
     * （模糊 40 / 透出 100，见 SonanceRoot.Shell），文字颜色按封面明暗逐歌自适应。
     */
    val immersive: Boolean = false,
    /**
     * 宣纸国风旗舰主题（生宣素笺 / 磁青洒金）：
     * 启用全屏宣纸纤维 / 夜间洒金底纹、墨丝分割线、书签长笺迷你条，并在选肤时自动成套联动
     * 宣纸诗画播放页、宣纸诗笺歌词页与水墨声韵律动柱。
     */
    val inkTheme: Boolean = false,
) {
    /**
     * 依据种子取一组稳定的占位渐变。
     *
     * 只有 3 组固定渐变时，同一套皮肤下的专辑看起来几乎一模一样 —— 这里在
     * 命中基础渐变后再按种子做 ±14° 的色相偏移，等效把可区分度放大到
     * 3 组 × 28 档 ≈ 84 种，列表里就不会"全都一样"了。
     */
    fun gradientFor(seed: String): List<Color> {
        if (gradients.isEmpty()) return listOf(surface3, surface2)
        val h = seedHash(seed)
        val base = gradients[h % gradients.size]
        val shift = ((h ushr 7) % 29) - 14f
        if (shift == 0f) return base
        return base.map { shiftHue(it, shift) }
    }

    companion object {
        /** 稳定的字符串散列（跨进程/跨启动一致） */
        fun seedHash(seed: String): Int {
            var h = 7
            for (c in seed) h = (h * 31 + c.code) and 0x7fffffff
            return h
        }

        /**
         * 在 HSV 空间里旋转色相，保持明度/饱和度。
         * HSV 数组每次新建 —— 它是极小的临时对象，而共享一个静态数组会在
         * 多线程（组合、预览、后台预热）同时调用时出现竞态。
         */
        private fun shiftHue(c: Color, deg: Float): Color {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(c.toArgb(), hsv)
            hsv[0] = (hsv[0] + deg + 360f) % 360f
            return Color(
                android.graphics.Color.HSVToColor(
                    (c.alpha * 255f).toInt().coerceIn(0, 255),
                    hsv
                )
            )
        }
    }
}

private fun c(hex: Long) = Color(hex)

/** 36 套皮肤：20 套深色（含 8 套深色封面铺底）+ 16 套浅色（含霜华玻璃与 4 套浅色宣纸封面铺底） */
object Skins {

    /** 1 · 午夜琥珀 —— 原型默认 */
    val MidnightAmber = Skin(
        id = "midnight_amber",
        name = "午夜琥珀",
        tagline = "原型默认 · 暗金",
        isLight = false,
        bg = c(0xFF121212), surface = c(0xFF1A1A1A), surface2 = c(0xFF222222), surface3 = c(0xFF2A2A2A),
        border = c(0xFF2A2A2A), border2 = c(0xFF333333),
        text = c(0xFFEDE8E0), textDim = c(0xFF9A958E), textMuted = c(0xFF5A5550),
        accent = c(0xFFE8A838), accentDim = c(0xFFB8860B), onAccent = c(0xFF121212),
        accentGlow = c(0x2EE8A838), danger = c(0xFFE05555),
        gradients = listOf(
            listOf(c(0xFF3A2A10), c(0xFF1A1408)),
            listOf(c(0xFF2E2416), c(0xFF15120C)),
            listOf(c(0xFF3D3117), c(0xFF201A0F)),
        )
    )

    /** 2 · 石墨黑夜 */
    val Graphite = Skin(
        id = "graphite",
        name = "石墨黑夜",
        tagline = "极简中性 · 冷灰",
        isLight = false,
        bg = c(0xFF0D0D0F), surface = c(0xFF161618), surface2 = c(0xFF1E1E21), surface3 = c(0xFF27272B),
        border = c(0xFF26262A), border2 = c(0xFF33333A),
        text = c(0xFFF2F2F4), textDim = c(0xFF9E9EA7), textMuted = c(0xFF63636C),
        accent = c(0xFF8EA2FF), accentDim = c(0xFF5A6ED6), onAccent = c(0xFF0D0D0F),
        accentGlow = c(0x2E8EA2FF), danger = c(0xFFFF5A6E),
        gradients = listOf(
            listOf(c(0xFF242A44), c(0xFF14161F)),
            listOf(c(0xFF1F2438), c(0xFF101218)),
            listOf(c(0xFF2A2F3D), c(0xFF16181E)),
        )
    )

    /** 3 · 深海静默 */
    val Ocean = Skin(
        id = "ocean",
        name = "深海静默",
        tagline = "海蓝 · 深夜",
        isLight = false,
        bg = c(0xFF08131F), surface = c(0xFF0E1E2E), surface2 = c(0xFF14283C), surface3 = c(0xFF1C344C),
        border = c(0xFF17304A), border2 = c(0xFF204264),
        text = c(0xFFE6F2FA), textDim = c(0xFF87A8C2), textMuted = c(0xFF4E6E88),
        accent = c(0xFF3FC1F5), accentDim = c(0xFF1E8CBE), onAccent = c(0xFF04121C),
        accentGlow = c(0x2E3FC1F5), danger = c(0xFFFF6B6B),
        gradients = listOf(
            listOf(c(0xFF123A55), c(0xFF08151F)),
            listOf(c(0xFF0E2E46), c(0xFF061019)),
            listOf(c(0xFF164A6B), c(0xFF0A1C29)),
        )
    )

    /** 4 · 霓虹紫夜 */
    val NeonViolet = Skin(
        id = "neon_violet",
        name = "霓虹紫夜",
        tagline = "赛博 · 电紫",
        isLight = false,
        bg = c(0xFF0F0718), surface = c(0xFF180C24), surface2 = c(0xFF211134), surface3 = c(0xFF2C1745),
        border = c(0xFF2A1542), border2 = c(0xFF3A1E58),
        text = c(0xFFF0E8FA), textDim = c(0xFFA78FC4), textMuted = c(0xFF6B5288),
        accent = c(0xFFB478FF), accentDim = c(0xFF7C46C9), onAccent = c(0xFF0F0718),
        accentGlow = c(0x2EB478FF), danger = c(0xFFFF5C8A),
        gradients = listOf(
            listOf(c(0xFF3A1B5E), c(0xFF150A22)),
            listOf(c(0xFF2C1450), c(0xFF120A1C)),
            listOf(c(0xFF4A1F6E), c(0xFF1B0D2A)),
        )
    )

    /** 5 · 松林幽谷 */
    val Forest = Skin(
        id = "forest",
        name = "松林幽谷",
        tagline = "自然 · 森绿",
        isLight = false,
        bg = c(0xFF0A1210), surface = c(0xFF0F1B17), surface2 = c(0xFF152520), surface3 = c(0xFF1D332C),
        border = c(0xFF1A2F28), border2 = c(0xFF264439),
        text = c(0xFFE8F3EC), textDim = c(0xFF8AA99A), textMuted = c(0xFF537165),
        accent = c(0xFF4ADE80), accentDim = c(0xFF2A9D5C), onAccent = c(0xFF04140B),
        accentGlow = c(0x2E4ADE80), danger = c(0xFFE86A6A),
        gradients = listOf(
            listOf(c(0xFF17402D), c(0xFF08130E)),
            listOf(c(0xFF1E4A33), c(0xFF0A1711)),
            listOf(c(0xFF123A2A), c(0xFF07110D)),
        )
    )

    /** 6 · 绯红夜幕 */
    val Crimson = Skin(
        id = "crimson",
        name = "绯红夜幕",
        tagline = "热烈 · 酒红",
        isLight = false,
        bg = c(0xFF140A0C), surface = c(0xFF1E1013), surface2 = c(0xFF29151A), surface3 = c(0xFF371C22),
        border = c(0xFF331A20), border2 = c(0xFF47242C),
        text = c(0xFFF7EAEC), textDim = c(0xFFC2949B), textMuted = c(0xFF7E5A62),
        accent = c(0xFFFF5A6E), accentDim = c(0xFFC13A4C), onAccent = c(0xFF140A0C),
        accentGlow = c(0x2EFF5A6E), danger = c(0xFFFF9A5A),
        gradients = listOf(
            listOf(c(0xFF4A1720), c(0xFF160A0D)),
            listOf(c(0xFF3A121A), c(0xFF120809)),
            listOf(c(0xFF5A1C28), c(0xFF1A0C10)),
        )
    )

    /** 7 · 象牙白昼 */
    val Ivory = Skin(
        id = "ivory",
        name = "象牙白昼",
        tagline = "明亮 · 暖米",
        isLight = true,
        bg = c(0xFFF7F4EF), surface = c(0xFFFFFFFF), surface2 = c(0xFFF1ECE4), surface3 = c(0xFFE5DFD4),
        border = c(0xFFE7E1D6), border2 = c(0xFFD6CFC2),
        text = c(0xFF1E1B16), textDim = c(0xFF6B6459), textMuted = c(0xFF9C958A),
        accent = c(0xFFC8791A), accentDim = c(0xFF9A5B10), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33C8791A), danger = c(0xFFD64545),
        gradients = listOf(
            listOf(c(0xFFF3DFC0), c(0xFFE8D3B0)),
            listOf(c(0xFFEDE0CC), c(0xFFDCCDB4)),
            listOf(c(0xFFF6E8D2), c(0xFFE3D2B8)),
        )
    )

    /** 8 · 樱花浅粉 */
    val Sakura = Skin(
        id = "sakura",
        name = "樱花浅粉",
        tagline = "温柔 · 浅粉",
        isLight = true,
        bg = c(0xFFFDF6F7), surface = c(0xFFFFFFFF), surface2 = c(0xFFF9EDF0), surface3 = c(0xFFF0DFE4),
        border = c(0xFFF0E2E6), border2 = c(0xFFE2CCD3),
        text = c(0xFF2A1E22), textDim = c(0xFF7A6270), textMuted = c(0xFFA99AA2),
        accent = c(0xFFE0568A), accentDim = c(0xFFB23D6C), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33E0568A), danger = c(0xFFD94B4B),
        gradients = listOf(
            listOf(c(0xFFFBDCE6), c(0xFFF2C2D3)),
            listOf(c(0xFFF6D8E2), c(0xFFEBBFCE)),
            listOf(c(0xFFFCE4EC), c(0xFFF0C9D8)),
        )
    )

    /** 9 · 薄荷清晨 */
    val Mint = Skin(
        id = "mint",
        name = "薄荷清晨",
        tagline = "清爽 · 浅绿",
        isLight = true,
        bg = c(0xFFF2F8F6), surface = c(0xFFFFFFFF), surface2 = c(0xFFE8F2EF), surface3 = c(0xFFD7E8E3),
        border = c(0xFFE0EDE9), border2 = c(0xFFC6DED7),
        text = c(0xFF152420), textDim = c(0xFF5A7570), textMuted = c(0xFF93AAA5),
        accent = c(0xFF0E9F6E), accentDim = c(0xFF0A7A54), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x330E9F6E), danger = c(0xFFD2483F),
        gradients = listOf(
            listOf(c(0xFFCDE9DF), c(0xFFB2DCCD)),
            listOf(c(0xFFD9EDE6), c(0xFFBEDDD3)),
            listOf(c(0xFFC4E4D8), c(0xFFA8D6C6)),
        )
    )

    /** 10 · 雾霭蓝 */
    val Mist = Skin(
        id = "mist",
        name = "雾霭蓝",
        tagline = "清冷 · 雾蓝",
        isLight = true,
        bg = c(0xFFF3F6FA), surface = c(0xFFFFFFFF), surface2 = c(0xFFE9EFF6), surface3 = c(0xFFDAE3EE),
        border = c(0xFFE1E8F0), border2 = c(0xFFC9D5E4),
        text = c(0xFF17202B), textDim = c(0xFF5A6879), textMuted = c(0xFF93A1B2),
        accent = c(0xFF2E6DB4), accentDim = c(0xFF1F5490), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x332E6DB4), danger = c(0xFFD1453D),
        gradients = listOf(
            listOf(c(0xFFDCE8F6), c(0xFFBCCFE8)),
            listOf(c(0xFFD2E0F0), c(0xFFB3C8E3)),
            listOf(c(0xFFE4EEF9), c(0xFFC6D8EC)),
        )
    )

    /** 11 · 素白极简 */
    val Cloud = Skin(
        id = "cloud",
        name = "素白极简",
        tagline = "中性 · 极简",
        isLight = true,
        bg = c(0xFFF5F6F8), surface = c(0xFFFFFFFF), surface2 = c(0xFFECEEF1), surface3 = c(0xFFDFE2E7),
        border = c(0xFFE4E7EB), border2 = c(0xFFCFD4DB),
        text = c(0xFF1B1E23), textDim = c(0xFF5F656F), textMuted = c(0xFF969CA6),
        accent = c(0xFF4A63E7), accentDim = c(0xFF3649B8), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x334A63E7), danger = c(0xFFD1453D),
        gradients = listOf(
            listOf(c(0xFFE3E6EC), c(0xFFC9CFD9)),
            listOf(c(0xFFDADEE6), c(0xFFC1C7D3)),
            listOf(c(0xFFEAEDF2), c(0xFFD2D8E0)),
        )
    )

    /** 12 · 薰衣草田 */
    val Lavender = Skin(
        id = "lavender",
        name = "薰衣草田",
        tagline = "柔和 · 浅紫",
        isLight = true,
        bg = c(0xFFF8F6FC), surface = c(0xFFFFFFFF), surface2 = c(0xFFEFEAF8), surface3 = c(0xFFE1D9F0),
        border = c(0xFFE9E3F5), border2 = c(0xFFD5CBE9),
        text = c(0xFF1F1A2B), textDim = c(0xFF615878), textMuted = c(0xFF9C93B2),
        accent = c(0xFF7A5AD0), accentDim = c(0xFF5E41AB), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x337A5AD0), danger = c(0xFFD1453D),
        gradients = listOf(
            listOf(c(0xFFE7DEF8), c(0xFFCFC0EE)),
            listOf(c(0xFFDED4F4), c(0xFFC4B3E8)),
            listOf(c(0xFFEDE6FA), c(0xFFD8CCF1)),
        )
    )

    /** 13 · 珊瑚暖阳 */
    val Coral = Skin(
        id = "coral",
        name = "珊瑚暖阳",
        tagline = "暖阳 · 珊瑚",
        isLight = true,
        bg = c(0xFFFDF6F2), surface = c(0xFFFFFFFF), surface2 = c(0xFFFAEBE3), surface3 = c(0xFFF2DBCD),
        border = c(0xFFF6E4DA), border2 = c(0xFFE8CBBA),
        text = c(0xFF2B1C14), textDim = c(0xFF77584A), textMuted = c(0xFFB0968A),
        accent = c(0xFFDE6239), accentDim = c(0xFFB44A28), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33DE6239), danger = c(0xFFC9403A),
        gradients = listOf(
            listOf(c(0xFFFBDDCC), c(0xFFF3C3AA)),
            listOf(c(0xFFF8D5C4), c(0xFFEFB99D)),
            listOf(c(0xFFFCE4D6), c(0xFFF5CDB6)),
        )
    )

    /** 14 · 陶土暖棕 */
    val Clay = Skin(
        id = "clay",
        name = "陶土暖棕",
        tagline = "质朴 · 陶土",
        isLight = true,
        bg = c(0xFFF9F4F0), surface = c(0xFFFFFFFF), surface2 = c(0xFFF2E7E0), surface3 = c(0xFFE5D5C9),
        border = c(0xFFEFE1D8), border2 = c(0xFFDCC6B8),
        text = c(0xFF26190F), textDim = c(0xFF6D5442), textMuted = c(0xFFA8917F),
        accent = c(0xFF9C5B3C), accentDim = c(0xFF7A432A), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x339C5B3C), danger = c(0xFFC9403A),
        gradients = listOf(
            listOf(c(0xFFEDD9C8), c(0xFFDCC0AA)),
            listOf(c(0xFFE6CEBB), c(0xFFD3B49C)),
            listOf(c(0xFFF2E2D4), c(0xFFE0C8B4)),
        )
    )

    /** 15 · 霓虹青柠 —— 高饱和酸绿 */
    val NeonLime = Skin(
        id = "neon_lime",
        name = "霓虹青柠",
        tagline = "高饱和 · 酸绿",
        isLight = false,
        bg = c(0xFF0A1004), surface = c(0xFF121A09), surface2 = c(0xFF18240D), surface3 = c(0xFF223313),
        border = c(0xFF253612), border2 = c(0xFF354D1C),
        text = c(0xFFF4FFE2), textDim = c(0xFFA9C88C), textMuted = c(0xFF6D8A56),
        accent = c(0xFFC9FF33), accentDim = c(0xFF8FD015), onAccent = c(0xFF0A1004),
        accentGlow = c(0x2EC9FF33), danger = c(0xFFFF5470),
        gradients = listOf(
            listOf(c(0xFF2C4A0E), c(0xFF0C1405)),
            listOf(c(0xFF395C12), c(0xFF101A07)),
            listOf(c(0xFF1F380A), c(0xFF080F04)),
        )
    )

    /** 16 · 赛博洋红 */
    val CyberMagenta = Skin(
        id = "cyber_magenta",
        name = "赛博洋红",
        tagline = "高饱和 · 电粉",
        isLight = false,
        bg = c(0xFF120516), surface = c(0xFF1D0A24), surface2 = c(0xFF270E32), surface3 = c(0xFF341444),
        border = c(0xFF31123F), border2 = c(0xFF451A58),
        text = c(0xFFFDEAFB), textDim = c(0xFFD292C7), textMuted = c(0xFF8C5C85),
        accent = c(0xFFFF2FD0), accentDim = c(0xFFC2149F), onAccent = c(0xFF120516),
        accentGlow = c(0x2EFF2FD0), danger = c(0xFFFF6B6B),
        gradients = listOf(
            listOf(c(0xFF5A0A4E), c(0xFF160619)),
            listOf(c(0xFF42103C), c(0xFF110512)),
            listOf(c(0xFF6B0F5C), c(0xFF1A0720)),
        )
    )

    /** 17 · 电光冰蓝 */
    val ElectricCyan = Skin(
        id = "electric_cyan",
        name = "电光冰蓝",
        tagline = "高饱和 · 电蓝",
        isLight = false,
        bg = c(0xFF030B18), surface = c(0xFF07152B), surface2 = c(0xFF0B1E3C), surface3 = c(0xFF122A50),
        border = c(0xFF12294A), border2 = c(0xFF1B3A66),
        text = c(0xFFE4F5FF), textDim = c(0xFF87AACA), textMuted = c(0xFF537692),
        accent = c(0xFF18E0FF), accentDim = c(0xFF0BA9CC), onAccent = c(0xFF031018),
        accentGlow = c(0x2E18E0FF), danger = c(0xFFFF5C7A),
        gradients = listOf(
            listOf(c(0xFF0B3A5C), c(0xFF061320)),
            listOf(c(0xFF0E4A72), c(0xFF081A2B)),
            listOf(c(0xFF082E4A), c(0xFF040E18)),
        )
    )

    /** 18 · 落日熔金 */
    val SunsetBlaze = Skin(
        id = "sunset_blaze",
        name = "落日熔金",
        tagline = "高饱和 · 炽橙",
        isLight = false,
        bg = c(0xFF1A0803), surface = c(0xFF271009), surface2 = c(0xFF34170D), surface3 = c(0xFF461F12),
        border = c(0xFF421D11), border2 = c(0xFF5A281A),
        text = c(0xFFFFF1E4), textDim = c(0xFFDBA483), textMuted = c(0xFF91614A),
        accent = c(0xFFFF7A18), accentDim = c(0xFFD9530A), onAccent = c(0xFF1A0803),
        accentGlow = c(0x2EFF7A18), danger = c(0xFFFF4D6A),
        gradients = listOf(
            listOf(c(0xFF5C1D06), c(0xFF1C0A04)),
            listOf(c(0xFF451305), c(0xFF140703)),
            listOf(c(0xFF6E2608), c(0xFF210C05)),
        )
    )

    /** 19 · 热带果漾 */
    val Tropical = Skin(
        id = "tropical",
        name = "热带果漾",
        tagline = "鲜明 · 暖果",
        isLight = true,
        bg = c(0xFFFFFBF2), surface = c(0xFFFFFFFF), surface2 = c(0xFFFFF1DA), surface3 = c(0xFFFDE4C4),
        border = c(0xFFFAE8CE), border2 = c(0xFFF4D4A8),
        text = c(0xFF2A1A06), textDim = c(0xFF7C5C2C), textMuted = c(0xFFAB9165),
        accent = c(0xFFFF6B35), accentDim = c(0xFFE04E1F), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33FF6B35), danger = c(0xFFE0382F),
        gradients = listOf(
            listOf(c(0xFFFFE0A8), c(0xFFFFC178)),
            listOf(c(0xFFFFD9C0), c(0xFFFBB98E)),
            listOf(c(0xFFFFEBC8), c(0xFFFFCE96)),
        )
    )

    /** 20 · 晴空柠檬 */
    val SkyLemon = Skin(
        id = "sky_lemon",
        name = "晴空柠檬",
        tagline = "鲜明 · 天蓝柠檬",
        isLight = true,
        bg = c(0xFFF6FCFF), surface = c(0xFFFFFFFF), surface2 = c(0xFFE6F6FF), surface3 = c(0xFFCFEBFA),
        border = c(0xFFD8ECFA), border2 = c(0xFFB2D9F0),
        text = c(0xFF0C1E29), textDim = c(0xFF4F7285), textMuted = c(0xFF89A6B8),
        accent = c(0xFF00B8FF), accentDim = c(0xFF0089C4), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x3300B8FF), danger = c(0xFFE5392F),
        gradients = listOf(
            listOf(c(0xFFB8E8FF), c(0xFF8FD4F5)),
            listOf(c(0xFFCDEFFD), c(0xFFA2DCF2)),
            listOf(c(0xFFA9E0FA), c(0xFF7FCCEE)),
        )
    )

    /** 21 · 霜华玻璃 —— 自带毛玻璃（选中时三处玻璃背景一起切到「强」）*/
    val FrostedGlass = Skin(
        id = "frosted_glass",
        name = "霜华玻璃",
        tagline = "毛玻璃 · 冷白",
        isLight = true,
        bg = c(0xFFEDF1F7), surface = c(0xFFF8FAFD), surface2 = c(0xFFE5EBF4), surface3 = c(0xFFD7E0EE),
        border = c(0xFFDBE3EF), border2 = c(0xFFC4D1E2),
        text = c(0xFF17202B), textDim = c(0xFF5A6879), textMuted = c(0xFF92A0B2),
        accent = c(0xFF3A7BD5), accentDim = c(0xFF2A5FA8), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x333A7BD5), danger = c(0xFFD1453D),
        gradients = listOf(
            listOf(c(0xFFD9E6F5), c(0xFFBFD2E8)),
            listOf(c(0xFFCFDFF1), c(0xFFB4CAE4)),
            listOf(c(0xFFE2EDF8), c(0xFFC8DAEE)),
        ),
        glass = GlassStyle.STRONG
    )

    /** 22 · 液态玻璃 —— 自带液态玻璃（深色底 + 高光折射）*/
    val LiquidGlass = Skin(
        id = "liquid_glass",
        name = "液态玻璃",
        tagline = "液态玻璃 · 深蓝",
        isLight = false,
        bg = c(0xFF080D16), surface = c(0xFF111A27), surface2 = c(0xFF192533), surface3 = c(0xFF243141),
        border = c(0xFF22303F), border2 = c(0xFF2F4155),
        text = c(0xFFEAF3FF), textDim = c(0xFF9BB0C8), textMuted = c(0xFF647A93),
        accent = c(0xFF5AC8FA), accentDim = c(0xFF2E9BD8), onAccent = c(0xFF04121C),
        accentGlow = c(0x2E5AC8FA), danger = c(0xFFFF6B7A),
        gradients = listOf(
            listOf(c(0xFF1B3550), c(0xFF0A1420)),
            listOf(c(0xFF152C44), c(0xFF08111B)),
            listOf(c(0xFF22405E), c(0xFF0C1926)),
        ),
        glass = GlassStyle.LIQUID
    )

    /** 23 · 松石青（原「沉浸」，保留 id="immersive" 兼容旧偏好）—— 主界面即封面：液态玻璃铺底，字色随封面明暗逐歌自适应 */
    val Immersive = Skin(
        id = "immersive",
        name = "松石青",
        tagline = "封面铺底 · 随歌换妆",
        isLight = false,
        // 底色只是遮罩基调（中性深灰，压什么封面都不偏色）；surface 全部带透明度，
        // 叠在糊开的封面上才是「玻璃卡片」的观感
        bg = c(0xFF17181C), surface = c(0xCC22242A), surface2 = c(0xCC2A2C33), surface3 = c(0xB332343C),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFF2F2F3), textDim = c(0xFFB9B9C0), textMuted = c(0xFF8B8B93),
        accent = c(0xFF4ECDC4), accentDim = c(0xFF2FA69E), onAccent = c(0xFF0A0F0E),
        accentGlow = c(0x2E4ECDC4), danger = c(0xFFFF6B7A),
        gradients = listOf(listOf(c(0xFF2A2C34), c(0xFF17181C))),
        immersive = true
    )

    /**
     * 深色液态玻璃封面铺底系列（共 8 套：松石青 / 克莱因蓝 / 中国红 / 琥珀金 / 鸢尾紫 / 黑曜银 / 蔷薇粉 / 赤陶橘）
     * - 主界面铺当前播放封面的液态玻璃，scrimColor = bg（主题色深调遮罩），
     *   整页氛围 = 封面 × 主题色调；字色/图标色为该主题的协调浅色
     * - surface 家族全部半透明：叠在玻璃上是主题色调玻璃卡片
     * - glass = LIQUID：选中时歌词页 / 律动柱 / 迷你条三处一起切液态玻璃
     */

    /** 24 · 克莱因蓝 —— 希望 · 自由（Klein Blue #002FA7）*/
    val KleinBlue = Skin(
        id = "klein_blue",
        name = "克莱因蓝",
        tagline = "封面铺底 · 深蓝玻璃",
        isLight = false,
        bg = c(0xFF0A1128), surface = c(0xCC161F45), surface2 = c(0xCC1D2856), surface3 = c(0xB3253370),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFEDF1FF), textDim = c(0xFFC4CDEE), textMuted = c(0xFF8B97C4),
        accent = c(0xFF4A6EE8), accentDim = c(0xFF002FA7), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x2E4A6EE8), danger = c(0xFFFF5C7A),
        gradients = listOf(
            listOf(c(0xFF0E1E5C), c(0xFF050918)),
            listOf(c(0xFF0A1750), c(0xFF040713)),
            listOf(c(0xFF12267A), c(0xFF060B1E)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 25 · 中国红 —— 热情 · 福禄（Chinese Red #C8161D）*/
    val ChineseRed = Skin(
        id = "chinese_red",
        name = "中国红",
        tagline = "封面铺底 · 朱红玻璃",
        isLight = false,
        bg = c(0xFF1E0C0D), surface = c(0xCC2C1517), surface2 = c(0xCC371B1E), surface3 = c(0xB3442326),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFF9ECEA), textDim = c(0xFFDFC4C1), textMuted = c(0xFFA98D8A),
        accent = c(0xFFE0454B), accentDim = c(0xFFC8161D), onAccent = c(0xFFFFF5F3),
        accentGlow = c(0x2EE0454B), danger = c(0xFFFF7A5A),
        gradients = listOf(
            listOf(c(0xFF4A1013), c(0xFF140506)),
            listOf(c(0xFF3A0C0F), c(0xFF100405)),
            listOf(c(0xFF5C161A), c(0xFF170607)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 26 · 琥珀金 —— 暖金 · 黑胶（Amber Gold #E5B45B）*/
    val AmberGold = Skin(
        id = "amber_gold",
        name = "琥珀金",
        tagline = "封面铺底 · 鎏金玻璃",
        isLight = false,
        bg = c(0xFF1B150B), surface = c(0xCC281F12), surface2 = c(0xCC332717), surface3 = c(0xB340311D),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFFBF3E4), textDim = c(0xFFE0CEAE), textMuted = c(0xFFA89678),
        accent = c(0xFFE5B45B), accentDim = c(0xFFB8872F), onAccent = c(0xFF1A1205),
        accentGlow = c(0x2EE5B45B), danger = c(0xFFFF6E5C),
        gradients = listOf(
            listOf(c(0xFF463214), c(0xFF120D06)),
            listOf(c(0xFF382710), c(0xFF0E0A04)),
            listOf(c(0xFF543D18), c(0xFF151007)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 27 · 鸢尾紫 —— 静谧 · 星云（Iris Violet #A78BFA）*/
    val IrisViolet = Skin(
        id = "iris_violet",
        name = "鸢尾紫",
        tagline = "封面铺底 · 暮紫玻璃",
        isLight = false,
        bg = c(0xFF141020), surface = c(0xCC201A33), surface2 = c(0xCC292140), surface3 = c(0xB3342A50),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFF2EEFF), textDim = c(0xFFCEC3EE), textMuted = c(0xFF968AB8),
        accent = c(0xFFA78BFA), accentDim = c(0xFF7B5CD6), onAccent = c(0xFF120B24),
        accentGlow = c(0x2EA78BFA), danger = c(0xFFFF6B8B),
        gradients = listOf(
            listOf(c(0xFF332459), c(0xFF0D0A16)),
            listOf(c(0xFF281C47), c(0xFF0A0812)),
            listOf(c(0xFF402D6E), c(0xFF100C1C)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 28 · 黑曜银 —— 纯粹 · 高定（Obsidian Silver #D6DCE4）*/
    val ObsidianSilver = Skin(
        id = "obsidian_silver",
        name = "黑曜银",
        tagline = "封面铺底 · 曜银玻璃",
        isLight = false,
        bg = c(0xFF111214), surface = c(0xCC1C1E22), surface2 = c(0xCC25282D), surface3 = c(0xB32E3238),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFF4F6F9), textDim = c(0xFFC5CBD4), textMuted = c(0xFF8C949F),
        accent = c(0xFFD6DCE4), accentDim = c(0xFF9BA4B2), onAccent = c(0xFF0F1115),
        accentGlow = c(0x2ED6DCE4), danger = c(0xFFFF6B6B),
        gradients = listOf(
            listOf(c(0xFF2C3038), c(0xFF0C0D10)),
            listOf(c(0xFF22252C), c(0xFF090A0C)),
            listOf(c(0xFF353A44), c(0xFF0E1013)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 29 · 蔷薇粉 —— 柔雾 · 绯樱（Rose Pink #E887A9）*/
    val RosePink = Skin(
        id = "rose_pink",
        name = "蔷薇粉",
        tagline = "封面铺底 · 蔷薇玻璃",
        isLight = false,
        bg = c(0xFF1C1119), surface = c(0xCC2B1B26), surface2 = c(0xCC352230), surface3 = c(0xB3422A3B),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFFCEFF5), textDim = c(0xFFE0C2D0), textMuted = c(0xFFA98798),
        accent = c(0xFFE887A9), accentDim = c(0xFFC25C81), onAccent = c(0xFF210B14),
        accentGlow = c(0x2EE887A9), danger = c(0xFFFF6A6A),
        gradients = listOf(
            listOf(c(0xFF4A2136), c(0xFF130910)),
            listOf(c(0xFF3B1A2B), c(0xFF0F070C)),
            listOf(c(0xFF5A2942), c(0xFF170B13)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 30 · 赤陶橘 —— 胶片 · 暖霞（Terracotta Orange #E88C52）*/
    val TerracottaOrange = Skin(
        id = "terracotta_orange",
        name = "赤陶橘",
        tagline = "封面铺底 · 赤陶玻璃",
        isLight = false,
        bg = c(0xFF1D120C), surface = c(0xCC2B1C14), surface2 = c(0xCC362319), surface3 = c(0xB3432B1F),
        border = c(0x40FFFFFF), border2 = c(0x29FFFFFF),
        text = c(0xFFFCF1E8), textDim = c(0xFFE0C5B2), textMuted = c(0xFFAA8C78),
        accent = c(0xFFE88C52), accentDim = c(0xFFC2642C), onAccent = c(0xFF210E04),
        accentGlow = c(0x2EE88C52), danger = c(0xFFFF5E5E),
        gradients = listOf(
            listOf(c(0xFF4C2512), c(0xFF140A05)),
            listOf(c(0xFF3D1D0E), c(0xFF100804)),
            listOf(c(0xFF5E2F18), c(0xFF170C06)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /**
     * 29-31 · 宣纸玻璃系列 —— 浅色沉浸：与五色沉浸族同一条「封面铺底」管线，方向相反。
     * 均衡遮罩把合成亮度**抬**到浅色档（EQUALIZE_TARGET_LUM_LIGHT），封面越暗遮罩越浓、
     * 越亮越薄，只透出封面色相；文字深墨色按最暗色带校准（见 SonanceRoot.adaptedSkin）。
     * surface 家族半透明白：叠在玻璃上是白玻璃卡片；描边淡墨发丝边（白边在浅底上隐形）。
     */
    /** 29 · 宣纸白 —— 中性 · 素宣（暖米白 × 深赭）*/
    val XuanPaper = Skin(
        id = "xuan_paper",
        name = "宣纸白",
        tagline = "封面铺底 · 素宣白玻璃",
        isLight = true,
        bg = c(0xFFF4F0E8), surface = c(0xCCFFFFFF), surface2 = c(0xCCF7F3EB), surface3 = c(0xB3EFE9DD),
        border = c(0x26000000), border2 = c(0x17000000),
        text = c(0xFF221E18), textDim = c(0xFF6B6459), textMuted = c(0xFF8A8276),
        accent = c(0xFFA8551E), accentDim = c(0xFF8A4416), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33A8551E), danger = c(0xFFC0392B),
        gradients = listOf(
            listOf(c(0xFFF3DFC0), c(0xFFE8D3B0)),
            listOf(c(0xFFEDE0CC), c(0xFFDCCDB4)),
            listOf(c(0xFFF6E8D2), c(0xFFE3D2B8)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 30 · 青花瓷 —— 冷瓷 · 釉青（克莱因蓝的亮色对位）*/
    val PorcelainBlue = Skin(
        id = "porcelain_blue",
        name = "青花瓷",
        tagline = "封面铺底 · 青花白玻璃",
        isLight = true,
        bg = c(0xFFF0F4FA), surface = c(0xCCFFFFFF), surface2 = c(0xCCF2F5FA), surface3 = c(0xB3E6ECF6),
        border = c(0x26000000), border2 = c(0x17000000),
        text = c(0xFF17202B), textDim = c(0xFF5A6879), textMuted = c(0xFF7D8896),
        accent = c(0xFF1D4FB8), accentDim = c(0xFF163C8C), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x331D4FB8), danger = c(0xFFD1453D),
        gradients = listOf(
            listOf(c(0xFFDCE8F6), c(0xFFBCCFE8)),
            listOf(c(0xFFD2E0F0), c(0xFFB3C8E3)),
            listOf(c(0xFFE4EEF9), c(0xFFC6D8EC)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 31 · 釉里红 —— 暖绯 · 釉红（中国红的亮色对位）*/
    val GlazeRed = Skin(
        id = "glaze_red",
        name = "釉里红",
        tagline = "封面铺底 · 釉里红玻璃",
        isLight = true,
        bg = c(0xFFFAF0EE), surface = c(0xCCFFFFFF), surface2 = c(0xCCFAF1EF), surface3 = c(0xB3F3E2DE),
        border = c(0x26000000), border2 = c(0x17000000),
        text = c(0xFF2B1A18), textDim = c(0xFF77584A), textMuted = c(0xFF94807A),
        accent = c(0xFFC0392B), accentDim = c(0xFF9A2D22), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33C0392B), danger = c(0xFFC9403A),
        gradients = listOf(
            listOf(c(0xFFF8D5C4), c(0xFFEFB99D)),
            listOf(c(0xFFFBDCE6), c(0xFFF2C2D3)),
            listOf(c(0xFFFCE4D6), c(0xFFF5CDB6)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 32 · 秘色瓷 —— 温润 · 青瓷（松石青的亮色对位，补齐浅色东方四瓷家族）*/
    val CeladonJade = Skin(
        id = "celadon_jade",
        name = "秘色瓷",
        tagline = "封面铺底 · 青瓷白玻璃",
        isLight = true,
        bg = c(0xFFEEF4F1), surface = c(0xCCFFFFFF), surface2 = c(0xCCF1F6F3), surface3 = c(0xB3E2ECE7),
        border = c(0x26000000), border2 = c(0x17000000),
        text = c(0xFF16221E), textDim = c(0xFF4F665E), textMuted = c(0xFF748A82),
        accent = c(0xFF287D6A), accentDim = c(0xFF1C6152), onAccent = c(0xFFFFFFFF),
        accentGlow = c(0x33287D6A), danger = c(0xFFC9403A),
        gradients = listOf(
            listOf(c(0xFFD5E9E2), c(0xFFB4D3C8)),
            listOf(c(0xFFCCE3DB), c(0xFFA9CBBE)),
            listOf(c(0xFFDFEFE9), c(0xFFBEDBD0)),
        ),
        glass = GlassStyle.LIQUID,
        immersive = true
    )

    /** 32 · 生宣素笺 —— 全套宣纸国风（日间）*/
    val InkXuan = Skin(
        id = "ink_xuan",
        name = "生宣素笺",
        tagline = "宣纸国风全套 · 日间素纸",
        isLight = true,
        bg = c(0xFFF3EBDD), surface = c(0xEBFCF8F0), surface2 = c(0xFFEFE6D6), surface3 = c(0xFFE5DAC6),
        border = c(0x244A3A2A), border2 = c(0x384A3A2A),
        text = c(0xFF1A1511), textDim = c(0xFF5A4E42), textMuted = c(0xFF8C7E6E),
        accent = c(0xFF486E6A), accentDim = c(0xFF33524F), onAccent = c(0xFFFBF6EC),
        accentGlow = c(0x1F486E6A), danger = c(0xFFB53A30),
        gradients = listOf(
            listOf(c(0xFFE9DFCE), c(0xFFDCD0BC)),
            listOf(c(0xFFE2E6DE), c(0xFFD0D9D2)),
            listOf(c(0xFFEDE2D4), c(0xFFDECBB7)),
        ),
        inkTheme = true
    )

    /** 33 · 磁青洒金 —— 全套宣纸国风（夜间）*/
    val InkIndigo = Skin(
        id = "ink_indigo",
        name = "磁青洒金",
        tagline = "宣纸国风全套 · 夜间洒金",
        isLight = false,
        bg = c(0xFF0E1822), surface = c(0xE014212E), surface2 = c(0xFF182735), surface3 = c(0xFF203344),
        border = c(0x29E6C284), border2 = c(0x40E6C284),
        text = c(0xFFF7E9C7), textDim = c(0xFFBFA982), textMuted = c(0xFF7D725E),
        accent = c(0xFFDFB26B), accentDim = c(0xFFB88C49), onAccent = c(0xFF121A22),
        accentGlow = c(0x26DFB26B), danger = c(0xFFC94C42),
        gradients = listOf(
            listOf(c(0xFF1A2D3D), c(0xFF0D1721)),
            listOf(c(0xFF203340), c(0xFF101C26)),
            listOf(c(0xFF26303D), c(0xFF121822)),
        ),
        inkTheme = true
    )

    val all: List<Skin> = listOf(
        // ---- 深色 ----
        MidnightAmber, InkIndigo, Graphite, Ocean, NeonViolet, Forest, Crimson,
        NeonLime, CyberMagenta, ElectricCyan, SunsetBlaze, LiquidGlass,
        // ---- 深色沉浸（封面铺底 · 8 套）----
        Immersive, KleinBlue, ChineseRed, AmberGold, IrisViolet, ObsidianSilver, RosePink, TerracottaOrange,
        // ---- 浅色 ----
        Ivory, InkXuan, Sakura, Mint, Mist, Cloud, Lavender, Coral, Clay,
        Tropical, SkyLemon, FrostedGlass,
        // ---- 浅色沉浸（封面铺底 · 4 套）----
        XuanPaper, PorcelainBlue, GlazeRed, CeladonJade
    )

    fun byId(id: String?): Skin = when (id) {
        // 旧版已合并/替换的深色封面铺底皮肤平滑映射，防止老用户升级丢失偏好
        "titian_red" -> ChineseRed
        "marrs_green" -> Immersive
        "lime_green" -> ObsidianSilver
        else -> all.firstOrNull { it.id == id } ?: MidnightAmber
    }
}

val LocalSkin = staticCompositionLocalOf { Skins.MidnightAmber }

/**
 * 弹窗/浮层面板背景：沉浸皮肤的 surface 家族带透明度（叠在页面上是玻璃卡片），
 * 但用作**整块弹窗背景**时会透出后面的页面内容，干扰阅读。这里直接抬到完全不透明，
 * 弹窗背后不再透出列表/封面。页面内的玻璃卡片仍走原始半透明 surface，不受影响。
 */
fun Color.solidSurface(): Color = copy(alpha = 1f)

/** 统一轻玻璃卡片底色：沉浸皮肤采用柔和半透明雾，非沉浸皮肤沿用 surface 保持分层。
 *  深色沉浸用低透白雾（提亮）；浅色沉浸底本来就亮，白雾要浓到六成以上才显出卡片层次。 */
fun Skin.glassCardBg(highlighted: Boolean = false): Color = when {
    inkTheme && isLight -> Color(0xFFFCF8F0).copy(alpha = if (highlighted) 0.94f else 0.84f)
    inkTheme -> Color(0xFF14212E).copy(alpha = if (highlighted) 0.90f else 0.78f)
    immersive && isLight -> Color.White.copy(alpha = if (highlighted) 0.78f else 0.62f)
    immersive -> Color.White.copy(alpha = if (highlighted) 0.125f else 0.085f)
    else -> surface
}

/** 统一轻玻璃卡片描边：去掉高对比白框，常规态极淡发丝边，聚焦/选中态叠加主题柔光。
 *  浅色沉浸上白边隐形，发丝边改淡墨。 */
fun Skin.glassCardBorder(highlighted: Boolean = false): Color = when {
    highlighted -> accent.copy(alpha = if (immersive) 0.44f else 0.36f)
    inkTheme -> border
    immersive && isLight -> Color.Black.copy(alpha = 0.10f)
    immersive -> Color.White.copy(alpha = 0.085f)
    isLight -> border.copy(alpha = 0.45f)
    else -> border.copy(alpha = 0.25f)
}

/** 次级胶囊 / 图标底座底色：与主页、设置页、统计页共用。 */
fun Skin.softPillBg(): Color = when {
    inkTheme && isLight -> Color(0xFFFCF8F0).copy(alpha = 0.86f)
    inkTheme -> Color(0xFF182735).copy(alpha = 0.82f)
    immersive && isLight -> Color.White.copy(alpha = 0.66f)
    immersive -> Color.White.copy(alpha = 0.10f)
    else -> surface2
}
