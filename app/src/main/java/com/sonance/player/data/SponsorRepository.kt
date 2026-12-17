package com.sonance.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 赞赏支持者条目（不暴露具体金额，以星等/次数体面致谢）。
 */
data class SponsorEntry(
    val name: String,
    val vip: Boolean = false,
    val times: Int = 1,
    val date: String = "",
    val msg: String = ""
)

/**
 * 赞赏名单数据仓库：
 * - 首开秒显本地缓存或安装包内置兜底名单；
 * - 后台静默从 GitHub 公开仓库（via jsDelivr 多节点 CDN + Raw + 官网兜底）拉取最新 sponsors.json；
 * - 任意网络异常/格式异常均静默回退，不影响离线与弱网体验。
 */
object SponsorRepository {

    private const val PREF_NAME = "sonance_sponsors_cache"
    private const val KEY_JSON = "sponsors_json_v1"
    private const val KEY_FETCHED_AT = "sponsors_fetched_at_v1"
    private const val CACHE_TTL_MS = 6L * 60L * 60L * 1000L // 6 小时自动静默同步一次
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 4_000
    private const val MAX_BYTES = 256 * 1024 // 256 KB 上限防护

    /**
     * 远程静态 JSON 镜像列表（按国内连通率由高到低依次尝试）。
     * 如需换仓库或加国内 OSS/COS 链接，只需修改此处即可。
     */
    val REMOTE_URLS: List<String> = listOf(
        "https://cdn.jsdelivr.net/gh/gxslcl/Sonance@main/sponsors.json",
        "https://fastly.jsdelivr.net/gh/gxslcl/Sonance@main/sponsors.json",
        "https://raw.githubusercontent.com/gxslcl/Sonance/main/sponsors.json",
        "https://ssyinyue.netlify.app/sponsors.json"
    )

    /**
     * 安装包内置兜底名单（与根目录 sponsors.json 保持一致，离线首开即可展示真实赞赏者）。
     */
    val BUILTIN_SPONSORS: List<SponsorEntry> = listOf(
        SponsorEntry("甲壳虫0101", vip = true, times = 4, date = "2026.11"),
        SponsorEntry("Jesskimer", vip = true, date = "2026.11"),
        SponsorEntry("幼稚的事", vip = true, times = 2, date = "2026.11"),
        SponsorEntry("猛独侵袭", date = "2026.12"),
        SponsorEntry("落叶随风", date = "2026.12"),
        SponsorEntry("Feng", date = "2026.12"),
        SponsorEntry("Fzdd丶", date = "2026.12"),
        SponsorEntry("🎶", date = "2026.12"),
        SponsorEntry("丶", date = "2026.12"),
        SponsorEntry("浮生", date = "2026.12"),
        SponsorEntry("不值得", date = "2026.12"),
        SponsorEntry("bouillon", date = "2026.11"),
        SponsorEntry("一种感觉", date = "2026.11"),
        SponsorEntry("风生水起", date = "2026.11"),
        SponsorEntry("匿名朋友", times = 2, date = "2026.11"),
        SponsorEntry("仔", date = "2026.11"),
        SponsorEntry("Augenstern", date = "2026.11"),
        SponsorEntry("༺農༻", date = "2026.11"),
        SponsorEntry("合金齿轮", date = "2026.11"),
        SponsorEntry("柠萌", date = "2026.11"),
        SponsorEntry("今夕是何年", date = "2026.11"),
        SponsorEntry("白色风车", date = "2026.11"),
        SponsorEntry("跑快点", date = "2026.11"),
        SponsorEntry("体重有点陈", date = "2026.11"),
        SponsorEntry("雲淡峰青", date = "2026.11"),
        SponsorEntry("知有", date = "2026.11"),
        SponsorEntry("云雾", date = "2026.11"),
        SponsorEntry("。", date = "2026.10"),
        SponsorEntry("阿桐木没铁臂", date = "2026.10"),
        SponsorEntry("远方!", date = "2026.10"),
        SponsorEntry("渐渐", date = "2026.10"),
        SponsorEntry("Mr.何", date = "2026.12"),
        SponsorEntry("Quiet", date = "2026.11")
    )

    /**
     * 同步读取本地缓存；若未拉取过或缓存损坏，立即返回内置兜底名单。
     */
    fun loadCachedOrBuiltin(context: Context): List<SponsorEntry> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val cached = prefs.getString(KEY_JSON, null)
        if (!cached.isNullOrBlank()) {
            val parsed = parseSponsorsJson(cached)
            if (parsed.isNotEmpty()) return parsed
        }
        return BUILTIN_SPONSORS
    }

    /**
     * 后台静默同步远程 sponsors.json。
     * @return 若成功拿到有效非空远程名单则返回新列表，否则返回 null（调用方保持当前展示不变）。
     */
    suspend fun refreshIfNeeded(
        context: Context,
        force: Boolean = false
    ): List<SponsorEntry>? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val lastAt = prefs.getLong(KEY_FETCHED_AT, 0L)
        val now = System.currentTimeMillis()
        if (!force && lastAt > 0L && (now - lastAt) < CACHE_TTL_MS) {
            return@withContext null
        }

        for (url in REMOTE_URLS) {
            val raw = fetchUrlText(url) ?: continue
            val parsed = parseSponsorsJson(raw)
            if (parsed.isNotEmpty()) {
                prefs.edit()
                    .putString(KEY_JSON, raw)
                    .putLong(KEY_FETCHED_AT, now)
                    .apply()
                return@withContext parsed
            }
        }
        null
    }

    /**
     * 宽容解析 JSON：
     * - 支持顶层数组 `[ { "name": "..." }, ... ]` 或对象 `{ "sponsors": [ ... ] }`；
     * - 也支持数组里直接写纯字符串昵称 `[ "小明", "小红" ]`；
     * - 自动忽略空白项与格式错误项，避免手机编辑手误导致整体失效。
     */
    fun parseSponsorsJson(raw: String): List<SponsorEntry> {
        val trimmed = raw.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val array = when {
                trimmed.startsWith("[") -> JSONArray(trimmed)
                trimmed.startsWith("{") -> {
                    val obj = JSONObject(trimmed)
                    obj.optJSONArray("sponsors")
                        ?: obj.optJSONArray("list")
                        ?: obj.optJSONArray("items")
                        ?: return emptyList()
                }
                else -> return emptyList()
            }
            val out = ArrayList<SponsorEntry>(array.length())
            for (i in 0 until array.length()) {
                val item = array.opt(i) ?: continue
                when (item) {
                    is String -> {
                        val name = item.trim()
                        if (name.isNotEmpty()) out.add(SponsorEntry(name = name))
                    }
                    is JSONObject -> {
                        val name = item.optString("name", "").trim()
                        if (name.isEmpty()) continue
                        val vip = item.optBoolean("vip", false)
                        val times = item.optInt("times", 1).coerceAtLeast(1)
                        val date = item.optString("date", "").trim()
                        val msg = item.optString("msg", "").trim()
                        out.add(
                            SponsorEntry(
                                name = name,
                                vip = vip,
                                times = times,
                                date = date,
                                msg = msg
                            )
                        )
                    }
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /**
     * 为任意昵称生成稳定的 21 柱专属声纹高度（0.25f..1.0f），用于感谢卡视觉指纹。
     */
    fun soundwaveForName(name: String, barCount: Int = 21): List<Float> {
        var h = -2128831035 // FNV-1a 32-bit offset basis (0x811C9DC5)
        for (ch in name) {
            h = (h xor ch.code) * 16777619
        }
        val center = (barCount - 1) / 2f
        return List(barCount) { i ->
            h = (h xor (i * 37 + 13)) * 16777619
            val edge = (1f - kotlin.math.abs(i - center) / (center + 2f)).coerceIn(0f, 1f)
            val raw = ((h ushr 1) % 100) / 100f
            (0.24f + (raw * 0.62f + edge * 0.38f) * 0.76f).coerceIn(0.24f, 1f)
        }
    }

    private fun fetchUrlText(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/json, text/plain, */*")
                setRequestProperty("User-Agent", "Sonance-Android")
            }
            if (conn.responseCode !in 200..299) return null
            BufferedInputStream(conn.inputStream).use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(4096)
                var total = 0
                while (true) {
                    val n = input.read(chunk)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_BYTES) return null
                    buffer.write(chunk, 0, n)
                }
                buffer.toString("UTF-8")
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
