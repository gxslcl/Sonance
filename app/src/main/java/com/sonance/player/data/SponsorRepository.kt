package com.sonance.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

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
    /** 前后台快速切回防抖间隔（20 秒）；冷启动与手动刷新始终立即拉取，不再有 6 小时冷却阻断 */
    private const val FOREGROUND_DEBOUNCE_MS = 20_000L
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 4_000
    private const val SHA_TIMEOUT_MS = 2_500
    private const val MAX_BYTES = 256 * 1024 // 256 KB 上限防护

    private const val GITHUB_REPO = "gxslcl/Sonance"
    private const val GITHUB_BRANCH = "main"
    private const val COMMIT_API_URL =
        "https://api.github.com/repos/$GITHUB_REPO/commits/$GITHUB_BRANCH"

    /**
     * 远程静态 JSON 镜像兜底列表。
     * 注意：jsDelivr 的 `@main` 分支链接会被边缘节点缓存 12~24 小时，
     * 因此实际拉取时会优先通过 GitHub 最新 commit SHA 拼接 `@<sha>`（0 秒缓存延迟且走国内 CDN），
     * 其次直连 GitHub Raw 与官网，最后回退 `@main` 镜像。
     */
    val REMOTE_URLS: List<String> = listOf(
        "https://raw.githubusercontent.com/$GITHUB_REPO/$GITHUB_BRANCH/sponsors.json",
        "https://ssyinyue.netlify.app/sponsors.json",
        "https://fastly.jsdelivr.net/gh/$GITHUB_REPO@$GITHUB_BRANCH/sponsors.json",
        "https://cdn.jsdelivr.net/gh/$GITHUB_REPO@$GITHUB_BRANCH/sponsors.json"
    )

    private val _sponsorsFlow = MutableStateFlow<List<SponsorEntry>>(emptyList())
    private val initializedFromDisk = AtomicBoolean(false)
    private val refreshInFlight = AtomicBoolean(false)
    private val lastAttemptElapsedMs = AtomicLong(0L)

    /**
     * 安装包内置兜底名单（与根目录 sponsors.json 保持一致，离线首开即可展示真实赞赏者）。
     */
    val BUILTIN_SPONSORS: List<SponsorEntry> = listOf(
        SponsorEntry("甲壳虫0101", vip = true, times = 4, date = "2026.11"),
        SponsorEntry("弓矢斯张", vip = true, date = "2026.12"),
        SponsorEntry("Jesskimer", vip = true, date = "2026.11"),
        SponsorEntry("幼稚的事", vip = true, times = 2, date = "2026.11"),
        SponsorEntry("云凡", date = "2026.12"),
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
     * 订阅赞赏名单响应式流：冷启动后台拉取完成后，设置页无需重进即可自动刷新。
     */
    fun observe(context: Context): StateFlow<List<SponsorEntry>> {
        if (initializedFromDisk.compareAndSet(false, true) || _sponsorsFlow.value.isEmpty()) {
            _sponsorsFlow.value = loadCachedOrBuiltin(context.applicationContext)
        }
        return _sponsorsFlow.asStateFlow()
    }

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
     * 每次打开软件（冷启动或切回前台）时自动后台静默同步最新 sponsors.json。
     * 带 20 秒防抖避免短时间切后台重复请求，但不受本地长冷却阻断。
     */
    suspend fun refreshOnAppOpen(context: Context): List<SponsorEntry>? =
        refreshIfNeeded(context, force = false)

    /**
     * 后台静默同步远程 sponsors.json。
     * @return 若成功拿到有效非空远程名单则返回新列表，否则返回 null（调用方保持当前展示不变）。
     */
    suspend fun refreshIfNeeded(
        context: Context,
        force: Boolean = false
    ): List<SponsorEntry>? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        if (initializedFromDisk.compareAndSet(false, true) || _sponsorsFlow.value.isEmpty()) {
            _sponsorsFlow.value = loadCachedOrBuiltin(appCtx)
        }
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        val prevAttempt = lastAttemptElapsedMs.get()
        if (!force && prevAttempt > 0L && (nowElapsed - prevAttempt) < FOREGROUND_DEBOUNCE_MS) {
            return@withContext null
        }
        if (!refreshInFlight.compareAndSet(false, true)) {
            return@withContext null
        }
        try {
            lastAttemptElapsedMs.set(nowElapsed)
            val nowWall = System.currentTimeMillis()
            val candidates = buildFreshCandidateUrls(nowWall)
            val prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

            for (url in candidates) {
                val raw = fetchUrlText(url) ?: continue
                val parsed = parseSponsorsJson(raw)
                if (parsed.isNotEmpty()) {
                    prefs.edit()
                        .putString(KEY_JSON, raw)
                        .putLong(KEY_FETCHED_AT, nowWall)
                        .apply()
                    _sponsorsFlow.value = parsed
                    return@withContext parsed
                }
            }
            null
        } finally {
            refreshInFlight.set(false)
        }
    }

    private fun buildFreshCandidateUrls(cacheBustTs: Long): List<String> {
        val urls = ArrayList<String>(6)
        // 1) 先查最新 commit SHA → 拼 jsDelivr @<sha>：国内 CDN 极速 + 0 秒分支缓存延迟
        val latestSha = fetchLatestMainCommitSha()
        if (!latestSha.isNullOrBlank()) {
            urls += "https://cdn.jsdelivr.net/gh/$GITHUB_REPO@$latestSha/sponsors.json"
            urls += "https://fastly.jsdelivr.net/gh/$GITHUB_REPO@$latestSha/sponsors.json"
        }
        // 2) 回退直连 GitHub Raw、官网与 jsDelivr @main（附加时间戳绕过中间代理缓存）
        for (base in REMOTE_URLS) {
            val sep = if ('?' in base) '&' else '?'
            urls += "$base${sep}_t=$cacheBustTs"
        }
        return urls
    }

    private fun fetchLatestMainCommitSha(): String? {
        val raw = fetchUrlText(
            urlStr = COMMIT_API_URL,
            connectTimeoutMs = SHA_TIMEOUT_MS,
            readTimeoutMs = SHA_TIMEOUT_MS,
            acceptHeader = "application/vnd.github+json"
        ) ?: return null
        return runCatching {
            val sha = JSONObject(raw).optString("sha", "").trim()
            if (sha.length in 7..40 && sha.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                sha
            } else {
                null
            }
        }.getOrNull()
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

    private fun fetchUrlText(
        urlStr: String,
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS,
        acceptHeader: String = "application/json, text/plain, */*"
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                useCaches = false
                instanceFollowRedirects = true
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("Cache-Control", "no-cache, no-store, max-age=0")
                setRequestProperty("Pragma", "no-cache")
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
