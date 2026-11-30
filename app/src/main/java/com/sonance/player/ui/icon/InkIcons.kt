package com.sonance.player.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 「宣纸诗画」主题专属工笔细线图标集（24×24 视口）。
 *
 * 摒弃工业感齿轮、硬折线与生硬几何块，以统一 1.45~1.65 瘦金/工笔细线、圆润笔锋
 * 与东方卷轴 / 祥云 / 园林海棠花窗 / 团扇 / 玉璧 / 古琴音律意象重绘顶栏高频图标，
 * 确保列表页、播放页、全屏宣纸诗笺与水墨律动柱四处顶栏气质完全统一。
 */
object InkIcons {

    private fun buildInk(
        name: String,
        stroked: List<Pair<String, Float>> = emptyList(),
        filled: List<String> = emptyList()
    ): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        stroked.forEach { (d, w) ->
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(Color.White),
                strokeLineWidth = w,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        filled.forEach { d ->
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = SolidColor(Color.White)
            )
        }
        return builder.build()
    }

    /** 叠卷书笺（列表「视图切换」& 全屏歌词「外观设置」）：柔弧卷页叠落，笔触由浓渐淡。 */
    val ScrollLayers: ImageVector by lazy {
        buildInk(
            name = "InkScrollLayers",
            stroked = listOf(
                "M4.2,9.2 Q12,4.4 19.8,9.2 Q12,13.6 4.2,9.2 Z" to 1.55f,
                "M5.4,13.8 Q12,17.8 18.6,13.8" to 1.45f,
                "M7.4,17.6 Q12,20.4 16.6,17.6" to 1.35f
            )
        )
    }

    /** 祥云舒卷（列表「在线音乐」）：宋画流云廓线配底部一缕轻岚短韵。 */
    val CloudMist: ImageVector by lazy {
        buildInk(
            name = "InkCloudMist",
            stroked = listOf(
                "M6.6,15.4 H17.2 C19.3,15.4 20.6,14.1 20.6,12.5 C20.6,10.9 19.2,9.7 17.5,9.7 C16.9,7.1 14.6,5.5 11.9,5.5 C9.1,5.5 7.0,7.5 6.6,10.0 C4.9,10.2 3.6,11.5 3.6,13.0 C3.6,14.4 4.8,15.4 6.6,15.4 Z" to 1.55f,
                "M7.2,18.5 Q11.5,17.5 15.8,18.5" to 1.30f,
                "M17.8,18.3 Q19.2,18.1 20.0,17.5" to 1.25f
            )
        )
    }

    /** 润墨回旋（列表离线态「刷新曲库」）：双弧相抱流转，笔端轻收小锋。 */
    val RefreshFlow: ImageVector by lazy {
        buildInk(
            name = "InkRefreshFlow",
            stroked = listOf(
                "M5.6,10.8 A6.6,6.6 0 0,1 17.4,7.6" to 1.55f,
                "M15.4,8.2 L17.9,7.9 L17.6,5.4" to 1.45f,
                "M18.4,13.2 A6.6,6.6 0 0,1 6.6,16.4" to 1.55f,
                "M8.6,15.8 L6.1,16.1 L6.4,18.6" to 1.45f
            )
        )
    }

    /** 海棠花窗（列表「皮肤与设置」）：园林四瓣海棠窗棂绕心点，温润雅致且一眼识为设置。 */
    val LotusSettings: ImageVector by lazy {
        buildInk(
            name = "InkLotusSettings",
            stroked = listOf(
                "M8.2,8.2 Q12,3.4 15.8,8.2 Q20.6,12 15.8,15.8 Q12,20.6 8.2,15.8 Q3.4,12 8.2,8.2 Z" to 1.55f,
                "M9.4,12 A2.6,2.6 0 1,0 14.6,12 A2.6,2.6 0 1,0 9.4,12" to 1.45f
            ),
            filled = listOf(
                "M11.2,12 A0.8,0.8 0 1,0 12.8,12 A0.8,0.8 0 1,0 11.2,12"
            )
        )
    }

    /** 团扇寻诗（全屏歌词「搜索/管理歌词」）：工笔圆镜配内微弧光与轻收扇柄。 */
    val InkSearch: ImageVector by lazy {
        buildInk(
            name = "InkSearch",
            stroked = listOf(
                "M4.4,10.6 A6.2,6.2 0 1,0 16.8,10.6 A6.2,6.2 0 1,0 4.4,10.6" to 1.55f,
                "M7.4,8.3 A4.0,4.0 0 0,1 11.4,6.9" to 1.20f,
                "M15.2,15.2 Q17.6,17.5 19.6,19.8" to 1.70f
            )
        )
    }

    /** 轻撇交笔（关闭面板 / 退出设置）：微弧斜交、克制清瘦。 */
    val InkClose: ImageVector by lazy {
        buildInk(
            name = "InkClose",
            stroked = listOf(
                "M6.8,6.8 Q12,11.6 17.2,17.2" to 1.55f,
                "M17.2,6.8 Q12,12.4 6.8,17.2" to 1.55f
            )
        )
    }

    /** 归燕轻落（播放页左上角「收起播放页」）：一笔柔弧下弯，告别生硬折角。 */
    val InkCollapse: ImageVector by lazy {
        buildInk(
            name = "InkCollapse",
            stroked = listOf(
                "M5.8,9.4 Q12,16.0 18.2,9.4" to 1.65f
            )
        )
    }

    /** 素雅玉璧（播放页右上角「黑胶/唱盘切换」）：留白气口外环 + 细纹弧线 + 玉心。 */
    val InkDisc: ImageVector by lazy {
        buildInk(
            name = "InkDisc",
            stroked = listOf(
                "M16.2,5.6 A7.8,7.8 0 1,0 19.3,9.5" to 1.55f,
                "M8.2,12.2 A3.8,3.8 0 0,1 12.2,8.2" to 1.20f,
                "M10.1,12 A1.9,1.9 0 1,0 13.9,12 A1.9,1.9 0 1,0 10.1,12" to 1.45f
            )
        )
    }

    /** 三滴落墨（播放页右上角「更多」& 列表三点菜单）：中丰上下轻的竖排三墨滴。 */
    val InkMore: ImageVector by lazy {
        buildInk(
            name = "InkMore",
            filled = listOf(
                "M10.85,6.2 A1.15,1.15 0 1,0 13.15,6.2 A1.15,1.15 0 1,0 10.85,6.2",
                "M10.55,12.0 A1.45,1.45 0 1,0 13.45,12.0 A1.45,1.45 0 1,0 10.55,12.0",
                "M10.85,17.8 A1.15,1.15 0 1,0 13.15,17.8 A1.15,1.15 0 1,0 10.85,17.8"
            )
        )
    }

    /** 古琴音律柱（律动柱右上角「律动柱设置」）：高低错落水墨弦柱 + 调音玉徽。 */
    val InkVizTune: ImageVector by lazy {
        buildInk(
            name = "InkVizTune",
            stroked = listOf(
                "M6.8,10.0 L6.8,17.8" to 1.55f,
                "M12.0,5.2 L12.0,8.2" to 1.55f,
                "M12.0,12.2 L12.0,18.8" to 1.55f,
                "M10.0,10.2 A2.0,2.0 0 1,0 14.0,10.2 A2.0,2.0 0 1,0 10.0,10.2" to 1.45f,
                "M17.2,7.8 L17.2,16.4" to 1.55f
            )
        )
    }
}
