package com.sonance.player.data.script

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream

private const val TAG = "ScriptRuntime"

/** 脚本音源初始化结果 */
data class ScriptInitResult(
    val ok: Boolean,
    val manifest: ScriptManifest? = null,
    val error: String? = null
)

/**
 * `sonance-script` 音源脚本运行时（独立离线 WebView，与洛雪运行时隔离）。
 *
 * 脚本握手协议（兼容宿主 `sonance` 全局对象）：
 * - `sonance.register(meta, handlers)` 注册清单与处理器
 * - `sonance.get/post/http(url, opts)` **同步**返回 `{status, headers, body, json()}`
 * - `sonance.log(msg)` 输出日志
 *
 * 网络全部经由 [SonanceScriptBridge.httpSync] 走原生 `HttpURLConnection`，
 * 并按域名白名单（网易云 / QQ / 酷我 / 脚本自带中转）放行，WebView 自身禁止任何外连。
 */
class ScriptRuntime(private val context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lifecycleMutex = Mutex()
    private val callMutex = Mutex()
    private val activeCalls = AtomicInteger(0)

    @Volatile
    private var webView: WebView? = null
    private var webViewPaused: Boolean = false

    @Volatile
    private var loadedKey: String? = null

    @Volatile
    private var loadedHash: Int = 0

    @Volatile
    private var loadedManifest: ScriptManifest? = null

    private val idlePauseRunnable = Runnable {
        if (activeCalls.get() == 0 && !webViewPaused) {
            runCatching { webView?.onPause() }
            webViewPaused = true
        }
    }

    private fun resumeWebViewOnMainLocked(wv: WebView) {
        mainHandler.removeCallbacks(idlePauseRunnable)
        if (webViewPaused) {
            runCatching { wv.onResume() }
            webViewPaused = false
        }
    }

    private fun scheduleIdlePause() {
        mainHandler.removeCallbacks(idlePauseRunnable)
        if (activeCalls.get() == 0) {
            mainHandler.postDelayed(idlePauseRunnable, IDLE_PAUSE_DELAY_MS)
        }
    }

    /**
     * 初始化并握手一份脚本明文。同一脚本（key + 内容哈希一致）热复用已加载的 WebView。
     */
    suspend fun ensureInitialized(
        scriptKey: String,
        plaintextJs: String,
        forceReload: Boolean = false
    ): ScriptInitResult = lifecycleMutex.withLock {
        val hash = plaintextJs.hashCode()
        val cachedManifest = loadedManifest
        if (!forceReload &&
            loadedKey == scriptKey &&
            loadedHash == hash &&
            cachedManifest != null &&
            webView != null
        ) {
            return@withLock ScriptInitResult(ok = true, manifest = cachedManifest)
        }

        loadedKey = null
        loadedHash = 0
        loadedManifest = null

        val pageReady = CompletableDeferred<Unit>()
        mainHandler.post {
            try {
                val wv = getOrCreateWebViewLocked()
                resumeWebViewOnMainLocked(wv)
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (!pageReady.isCompleted) pageReady.complete(Unit)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !pageReady.isCompleted) {
                            pageReady.completeExceptionally(
                                IllegalStateException("脚本页面加载失败: ${error?.description}")
                            )
                        }
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?
                    ): Boolean {
                        Log.w(TAG, "ScriptRuntime WebView render process gone, resetting")
                        resetCrashedWebViewOnMain(view)
                        if (!pageReady.isCompleted) {
                            pageReady.completeExceptionally(IllegalStateException("脚本渲染进程已重置"))
                        }
                        return true
                    }
                }
                wv.loadDataWithBaseURL(
                    "https://sonance.script.local/",
                    "<!doctype html><html><head><meta charset='utf-8'></head><body></body></html>",
                    "text/html",
                    "utf-8",
                    null
                )
            } catch (t: Throwable) {
                if (!pageReady.isCompleted) pageReady.completeExceptionally(t)
            }
        }

        try {
            withTimeout(5_000L) { pageReady.await() }
            val bootErr = decodeEvalString(evalOnMainAwait(BOOTSTRAP_JS, 5_000L))
            if (bootErr.isNotBlank()) {
                return@withLock ScriptInitResult(ok = false, error = "注入音源运行时失败: $bootErr")
            }

            val cleanJs = plaintextJs.removePrefix("\uFEFF")
            val wrapped = """
                (function () {
                    try {
                        (0, eval)(${jsString(cleanJs)});
                        window.__sonanceInitError = '';
                    } catch (__sonanceScriptErr) {
                        window.__sonanceInitError = String(
                            __sonanceScriptErr && __sonanceScriptErr.stack
                                ? __sonanceScriptErr.stack
                                : (__sonanceScriptErr && __sonanceScriptErr.message
                                    ? __sonanceScriptErr.message
                                    : __sonanceScriptErr)
                        );
                    }
                })();
            """.trimIndent()
            evalOnMainAwait(wrapped, SCRIPT_EXEC_TIMEOUT_MS)

            val errText = decodeEvalString(
                evalOnMainAwait("window.__sonanceInitError || ''", 4_000L)
            )
            if (errText.isNotBlank()) {
                return@withLock ScriptInitResult(
                    ok = false,
                    error = "脚本执行出错：${errText.lineSequence().firstOrNull()?.take(200).orEmpty()}"
                )
            }

            val manifestText = decodeEvalString(
                evalOnMainAwait(
                    "(function(){try{return window.__sonanceManifest();}catch(e){return '';}})()",
                    4_000L
                )
            )
            val manifest = parseManifest(manifestText)
                ?: return@withLock ScriptInitResult(
                    ok = false,
                    error = "脚本未调用 sonance.register 注册音源，或注册信息无效"
                )
            if (manifest.actions.isEmpty()) {
                return@withLock ScriptInitResult(ok = false, error = "脚本没有注册任何可用的处理器")
            }

            loadedKey = scriptKey
            loadedHash = hash
            loadedManifest = manifest
            ScriptInitResult(ok = true, manifest = manifest)
        } catch (e: CancellationException) {
            if (e is TimeoutCancellationException) {
                ScriptInitResult(ok = false, error = "音源脚本初始化超时")
            } else {
                throw e
            }
        } catch (t: Throwable) {
            Log.w(TAG, "init script failed", t)
            ScriptInitResult(ok = false, error = t.message?.takeIf { it.isNotBlank() } ?: "音源脚本初始化失败")
        }
    }

    /**
     * 同步调用脚本处理器（脚本内部是同步网络调用，单次最长约 15 秒）。
     *
     * @return 处理器返回值序列化后的 JSON 文本；处理器不存在 / 返回 undefined 时为 `"null"`
     * @throws IllegalStateException 初始化失败
     */
    suspend fun invoke(
        scriptKey: String,
        plaintextJs: String,
        action: String,
        argsJson: String
    ): String {
        val init = ensureInitialized(scriptKey, plaintextJs)
        if (!init.ok) throw IllegalStateException(init.error ?: "音源脚本初始化失败")
        return callMutex.withLock {
            if (webView == null) throw IllegalStateException("音源运行环境未就绪")
            activeCalls.incrementAndGet()
            try {
                val js = """
                    (function () {
                        try {
                            var __r = window.__sonanceDispatch(${jsString(action)}, $argsJson);
                            if (__r === undefined || __r === null) return 'null';
                            var __s = JSON.stringify(__r);
                            return (__s === undefined) ? 'null' : __s;
                        } catch (__e) {
                            return JSON.stringify({
                                error: String(__e && __e.message ? __e.message : __e)
                            });
                        }
                    })();
                """.trimIndent()
                val raw = evalOnMainAwait(js, CALL_TIMEOUT_MS)
                decodeEvalString(raw)
            } finally {
                activeCalls.decrementAndGet()
                scheduleIdlePause()
            }
        }
    }

    /** 丢弃已加载脚本的上下文（删除 / 重新导入脚本时调用） */
    fun invalidateScript(scriptKey: String) {
        if (loadedKey == scriptKey) {
            loadedKey = null
            loadedHash = 0
            loadedManifest = null
        }
    }

    fun resetAll() {
        loadedKey = null
        loadedHash = 0
        loadedManifest = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun getOrCreateWebViewLocked(): WebView {
        webView?.let { return it }
        return WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = false
            settings.databaseEnabled = false
            settings.blockNetworkLoads = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            addJavascriptInterface(SonanceScriptBridge(), "SonanceScriptBridge")
            webView = this
        }
    }

    private suspend fun evalOnMainAwait(js: String, timeoutMs: Long): String {
        val done = CompletableDeferred<String>()
        mainHandler.post {
            val wv = webView
            if (wv == null) {
                if (!done.isCompleted) done.complete("")
                return@post
            }
            runCatching {
                resumeWebViewOnMainLocked(wv)
                wv.evaluateJavascript(js) { raw ->
                    if (!done.isCompleted) done.complete(raw ?: "null")
                }
            }.onFailure { err ->
                if (!done.isCompleted) done.complete("")
                Log.w(TAG, "evaluateJavascript failed: ${err.message}")
            }
        }
        return withTimeout(timeoutMs) { done.await() }
    }

    private fun resetCrashedWebViewOnMain(crashed: WebView?) {
        mainHandler.removeCallbacks(idlePauseRunnable)
        val current = webView
        if (crashed == null || current == crashed) {
            webView = null
            webViewPaused = false
            loadedKey = null
            loadedHash = 0
            loadedManifest = null
        }
        runCatching { (crashed ?: current)?.destroy() }
    }

    /** 低内存 / 后台空闲时释放常驻 WebView；下次调用时自动重建并重新握手 */
    fun trimMemoryIfIdle() {
        mainHandler.post {
            if (activeCalls.get() > 0) return@post
            val current = webView ?: return@post
            mainHandler.removeCallbacks(idlePauseRunnable)
            webView = null
            webViewPaused = false
            loadedKey = null
            loadedHash = 0
            loadedManifest = null
            runCatching {
                current.stopLoading()
                current.removeJavascriptInterface("SonanceScriptBridge")
                current.destroy()
            }
        }
    }

    private inner class SonanceScriptBridge {

        /**
         * JS 侧同步 HTTP 桥。运行在 WebView 的 JavaBridge 线程上，
         * 阻塞等待网络结果后把 `{statusCode, body, headers}` JSON 直接返回给脚本。
         */
        @JavascriptInterface
        fun httpSync(reqJson: String): String {
            return runCatching { executeHttpSync(reqJson) }.getOrElse { e ->
                Log.w(TAG, "httpSync failed: ${e.message}")
                errorJson(e.message ?: "http error")
            }
        }

        @JavascriptInterface
        fun log(message: String) {
            runCatching { Log.d(TAG, message.take(1000)) }
        }
    }

    private fun executeHttpSync(reqJson: String): String {
        val req = runCatching { JSONObject(reqJson) }.getOrNull() ?: return errorJson("bad request")
        val rawUrl = req.optString("url", "").trim()
        if (rawUrl.isEmpty()) return errorJson("empty url")
        var method = req.optString("method", "GET").trim().uppercase(Locale.ROOT).ifBlank { "GET" }
        if (method !in setOf("GET", "POST", "HEAD")) method = "GET"
        var bodyText: String? = if (req.isNull("body")) null else req.optString("body", "")
        val headerObj = req.optJSONObject("headers")
        val timeoutMs = req.optInt("timeout", 8_000).coerceIn(800, 15_000)

        var currentUrl = runCatching { URL(rawUrl) }.getOrNull() ?: return errorJson("invalid url")
        if (currentUrl.protocol.lowercase(Locale.ROOT) !in setOf("http", "https")) {
            return errorJson("unsupported protocol")
        }

        for (hop in 0..MAX_REDIRECTS) {
            if (!isAllowedScriptHost(currentUrl.host)) {
                return errorJson("域名不在音源允许列表: ${currentUrl.host}")
            }
            var conn: HttpURLConnection? = null
            try {
                conn = (currentUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    instanceFollowRedirects = false
                    useCaches = false
                    setRequestProperty("Accept-Encoding", "gzip, identity")
                }
                var hasUserAgent = false
                if (headerObj != null) {
                    val keys = headerObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (k.isBlank()) continue
                        val lower = k.lowercase(Locale.ROOT)
                        if (lower in BLOCKED_REQUEST_HEADERS) continue
                        val v = headerObj.optString(k, "")
                        if (lower == "user-agent") hasUserAgent = true
                        conn.setRequestProperty(k, v)
                    }
                }
                if (!hasUserAgent) {
                    conn.setRequestProperty("User-Agent", DEFAULT_UA)
                }
                if (method == "POST" && bodyText != null) {
                    val bytes = bodyText.toByteArray(Charsets.UTF_8)
                    conn.doOutput = true
                    conn.setFixedLengthStreamingMode(bytes.size)
                    if (conn.getRequestProperty("Content-Type").isNullOrBlank()) {
                        conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                    }
                    conn.outputStream.use { it.write(bytes) }
                }

                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                if (code in 300..399 && !location.isNullOrBlank()) {
                    val next = runCatching { URL(currentUrl, location) }.getOrNull()
                        ?: return errorJson("invalid redirect")
                    if (next.protocol.lowercase(Locale.ROOT) !in setOf("http", "https")) {
                        return errorJson("invalid redirect protocol")
                    }
                    if (code == 303 || ((code == 301 || code == 302) && method == "POST")) {
                        method = "GET"
                        bodyText = null
                    }
                    currentUrl = next
                    continue
                }

                val rawStream = if (code in 200..299) conn.inputStream else conn.errorStream
                if (rawStream == null) {
                    return JSONObject().apply {
                        put("statusCode", code)
                        put("body", "")
                        put("headers", collectHeaders(conn))
                    }.toString()
                }
                val encoding = conn.contentEncoding.orEmpty().lowercase(Locale.ROOT)
                val decoded = if ("gzip" in encoding) {
                    runCatching { GZIPInputStream(rawStream).use { readBytesCapped(it, MAX_BODY_BYTES) } }
                        .getOrElse { rawStream.use { readBytesCapped(it, MAX_BODY_BYTES) } }
                } else {
                    rawStream.use { readBytesCapped(it, MAX_BODY_BYTES) }
                } ?: return errorJson("响应内容过大")
                val charset = resolveCharset(conn.contentType)
                val body = String(decoded, charset)
                return JSONObject().apply {
                    put("statusCode", code)
                    put("body", body)
                    put("headers", collectHeaders(conn))
                }.toString()
            } catch (e: Exception) {
                if (hop == MAX_REDIRECTS) return errorJson(e.message ?: "http error")
                if (e is java.net.MalformedURLException) return errorJson(e.message ?: "invalid url")
                // 网络错误直接返回 status 0，不再重试
                return errorJson(e.message ?: e.javaClass.simpleName)
            } finally {
                runCatching { conn?.disconnect() }
            }
        }
        return errorJson("too many redirects")
    }

    private fun collectHeaders(conn: HttpURLConnection): JSONObject {
        val out = JSONObject()
        runCatching {
            val fields = conn.headerFields ?: return out
            for ((key, values) in fields) {
                if (key.isNullOrBlank() || values.isNullOrEmpty()) continue
                out.put(key, values.joinToString(", "))
            }
        }
        return out
    }

    private fun readBytesCapped(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun resolveCharset(contentType: String?): java.nio.charset.Charset {
        if (contentType != null) {
            val m = CHARSET_RE.find(contentType)
            val name = m?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
            if (!name.isNullOrBlank()) {
                runCatching { return java.nio.charset.Charset.forName(name) }
            }
        }
        return Charsets.UTF_8
    }

    private fun errorJson(message: String): String = JSONObject().apply {
        put("statusCode", 0)
        put("body", "")
        put("headers", JSONObject())
        put("error", message)
    }.toString()

    private fun parseManifest(raw: String): ScriptManifest? {
        if (raw.isBlank()) return null
        return runCatching {
            val o = JSONObject(raw)
            val id = o.optString("id", "").trim()
            val name = o.optString("name", "").trim()
            val actions = o.optJSONArray("actions")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val a = arr.optString(i, "").trim()
                        if (a.isNotEmpty()) add(a)
                    }
                }
            }.orEmpty()
            if (id.isEmpty() && name.isEmpty()) return null
            ScriptManifest(id = id.ifEmpty { name }, name = name.ifEmpty { id }, actions = actions)
        }.getOrNull()
    }

    companion object {
        private const val MAX_REDIRECTS = 4
        private const val MAX_BODY_BYTES = 8 * 1024 * 1024
        private const val IDLE_PAUSE_DELAY_MS = 20_000L
        private const val SCRIPT_EXEC_TIMEOUT_MS = 25_000L
        private const val CALL_TIMEOUT_MS = 25_000L
        private const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        private val CHARSET_RE = Regex("""(?i)charset\s*=\s*([^\s;]+)""")

        private val BLOCKED_REQUEST_HEADERS = setOf(
            "host", "content-length", "connection", "accept-encoding", "transfer-encoding", "keep-alive"
        )

        /** 允许脚本访问的域名（精确或子域名后缀匹配） */
        private val ALLOWED_HOST_SUFFIXES = listOf(
            "music.163.com",
            "music.126.net",
            "y.qq.com",
            "gtimg.cn",
            "kuwo.cn",
            "haitangw.net",
            "haitangw.cc"
        )

        internal fun isAllowedScriptHost(host: String?): Boolean {
            val h = host?.trim()?.lowercase(Locale.ROOT) ?: return false
            if (h.isEmpty()) return false
            return ALLOWED_HOST_SUFFIXES.any { h == it || h.endsWith(".$it") }
        }

        internal fun decodeEvalString(raw: String?): String {
            if (raw == null || raw == "null") return ""
            return runCatching { JSONArray("[$raw]").optString(0, "") }.getOrDefault("")
        }

        private fun jsString(s: String): String =
            JSONObject.quote(s).replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")

        /**
         * 宿主侧 `sonance` 兼容层。在用户脚本之前注入，提供：
         * `register / http / get / post / qs / log`，以及按
         * 「handlers 优先、globalThis 兜底」规则派发的 `__sonanceDispatch`。
         */
        private val BOOTSTRAP_JS = """
            (function () {
                if (window.__sonanceShimInstalled) return '';
                window.__sonanceShimInstalled = true;
                window.__sonanceInitError = '';
                var __impl = null;
                var __manifest = { id: '', name: '', actions: [] };

                function __mkResult(raw) {
                    var res;
                    try { res = JSON.parse(String(raw == null ? '' : raw)); }
                    catch (e) { res = { statusCode: 0, body: '', headers: {}, error: 'bridge error' }; }
                    return {
                        status: (res && typeof res.statusCode === 'number') ? res.statusCode : 0,
                        headers: (res && res.headers) || {},
                        body: String(res && res.body != null ? res.body : ''),
                        json: function () { try { return JSON.parse(this.body); } catch (e) { return null; } }
                    };
                }

                function __http(url, opts) {
                    opts = opts || {};
                    var method = String(opts.method || 'GET').toUpperCase();
                    var headers = {};
                    var hasContentType = false;
                    if (opts.headers) {
                        for (var k in opts.headers) {
                            if (Object.prototype.hasOwnProperty.call(opts.headers, k) && opts.headers[k] != null) {
                                headers[k] = String(opts.headers[k]);
                                if (String(k).toLowerCase() === 'content-type') hasContentType = true;
                            }
                        }
                    }
                    var body = null;
                    if (opts.body !== undefined && opts.body !== null) {
                        if (typeof opts.body === 'string') {
                            body = opts.body;
                        } else if (typeof opts.body === 'object') {
                            body = JSON.stringify(opts.body);
                            if (!hasContentType) headers['Content-Type'] = 'application/json';
                        } else {
                            body = String(opts.body);
                        }
                    }
                    var timeout = Number(opts.timeout);
                    if (!isFinite(timeout) || timeout <= 0) timeout = 8000;
                    var req = JSON.stringify({
                        url: String(url),
                        method: method,
                        headers: headers,
                        body: body,
                        timeout: timeout
                    });
                    var raw;
                    try {
                        raw = SonanceScriptBridge.httpSync(req);
                    } catch (e) {
                        raw = JSON.stringify({ statusCode: 0, body: '', headers: {}, error: String(e && e.message ? e.message : e) });
                    }
                    return __mkResult(raw);
                }

                globalThis.sonance = {
                    register: function (meta, handlers) {
                        meta = meta || {};
                        __impl = handlers || {};
                        var actions = [];
                        for (var k in __impl) {
                            if (typeof __impl[k] === 'function') actions.push(String(k));
                        }
                        __manifest = {
                            id: String(meta.id == null ? '' : meta.id),
                            name: String(meta.name == null ? meta.id : meta.name),
                            actions: actions
                        };
                    },
                    http: __http,
                    get: function (url, opts) {
                        var merged = {};
                        if (opts) { for (var k in opts) if (Object.prototype.hasOwnProperty.call(opts, k)) merged[k] = opts[k]; }
                        merged.method = 'GET';
                        return __http(url, merged);
                    },
                    post: function (url, opts) {
                        var merged = {};
                        if (opts) { for (var k in opts) if (Object.prototype.hasOwnProperty.call(opts, k)) merged[k] = opts[k]; }
                        merged.method = 'POST';
                        return __http(url, merged);
                    },
                    qs: function (obj) {
                        if (!obj) return '';
                        var parts = [];
                        for (var k in obj) {
                            if (Object.prototype.hasOwnProperty.call(obj, k) && obj[k] != null) {
                                parts.push(encodeURIComponent(k) + '=' + encodeURIComponent(String(obj[k])));
                            }
                        }
                        return parts.join('&');
                    },
                    log: function (msg) {
                        try { SonanceScriptBridge.log(String(msg)); } catch (e) {}
                    }
                };

                globalThis.__sonanceDispatch = function (action, args) {
                    var fn = null;
                    if (__impl && typeof __impl[action] === 'function') fn = __impl[action];
                    else if (typeof globalThis[action] === 'function') fn = globalThis[action];
                    if (typeof fn !== 'function') return undefined;
                    return fn(args || {});
                };

                globalThis.__sonanceManifest = function () {
                    return JSON.stringify(__manifest);
                };
                return '';
            })();
        """.trimIndent()
    }
}
