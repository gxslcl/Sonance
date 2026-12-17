package com.sonance.player.data.webdav

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.coroutineContext

/**
 * 标准 WebDAV（RFC 4918）轻量协议客户端：
 * - 纯 HttpURLConnection + XmlPullParser，零第三方网络依赖；
 * - 默认强制 HTTPS，仅当服务器显式勾选「允许局域网 HTTP」时放行明文 http://；
 * - 支持 Basic 认证、PROPFIND 目录浏览、连接测试、同目录 LRC/封面匹配、以及完整缓存后播放下载器。
 */
class WebDavClient {

    suspend fun testConnection(server: WebDavServer): WebDavTestResult = withContext(Dispatchers.IO) {
        val start = SystemClock.elapsedRealtime()
        validateServerUrl(server)?.let { err ->
            return@withContext WebDavTestResult(ok = false, latencyMs = 0L, message = err)
        }
        val res = browse(server, server.normalizedRootPath)
        val latency = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
        res.fold(
            onSuccess = { data ->
                WebDavTestResult(
                    ok = true,
                    latencyMs = latency,
                    folderCount = data.folders.size,
                    audioCount = data.audios.size,
                    message = "连接成功（${latency}ms · 发现 ${data.folders.size} 个目录、${data.audios.size} 首音频）"
                )
            },
            onFailure = { err ->
                WebDavTestResult(
                    ok = false,
                    latencyMs = latency,
                    message = err.message ?: "连接失败，请检查地址或账号密码"
                )
            }
        )
    }

    suspend fun browse(server: WebDavServer, directoryPath: String): Result<WebDavBrowseResult> =
        withContext(Dispatchers.IO) {
            validateServerUrl(server)?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
            val normalizedDir = normalizeWebDavPath(directoryPath)
            val targetUrl = buildTargetUrl(server.serverUrl, normalizedDir, ensureTrailingSlash = true)
            var conn: HttpURLConnection? = null
            try {
                conn = openAuthorizedConnection(
                    urlStr = targetUrl,
                    server = server,
                    method = "PROPFIND",
                    connectTimeoutMs = CONNECT_TIMEOUT_MS,
                    readTimeoutMs = READ_TIMEOUT_MS
                ).apply {
                    setRequestProperty("Depth", "1")
                    setRequestProperty("Content-Type", "application/xml; charset=utf-8")
                    doOutput = true
                }
                conn.outputStream.use { it.write(PROPFIND_BODY) }

                val code = conn.responseCode
                if (code == 401 || code == 403) {
                    return@withContext Result.failure(IllegalStateException("账号或密码验证失败（HTTP $code），坚果云请使用应用密码"))
                }
                if (code == 404) {
                    return@withContext Result.failure(IllegalStateException("起始目录不存在（HTTP 404）：$normalizedDir"))
                }
                if (code == 405) {
                    return@withContext Result.failure(IllegalStateException("该地址不支持 WebDAV PROPFIND（HTTP 405），请确认路径是否包含 /dav"))
                }
                if (code !in 200..299 && code != 207) {
                    return@withContext Result.failure(IllegalStateException("WebDAV 服务返回异常状态码：HTTP $code"))
                }
                val xml = BufferedInputStream(conn.inputStream).bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parsed = parsePropfindXml(
                    xml = xml,
                    serverUrl = server.serverUrl,
                    requestedDirPath = normalizedDir
                )
                Result.success(parsed)
            } catch (t: Throwable) {
                val msg = when {
                    t is javax.net.ssl.SSLException -> "HTTPS 证书校验失败：${t.message.orEmpty()}"
                    t is java.net.UnknownHostException -> "无法解析服务器域名，请检查服务地址与网络"
                    t is java.net.SocketTimeoutException -> "连接超时，请检查服务器是否在线"
                    else -> t.message ?: "读取 WebDAV 目录失败"
                }
                Result.failure(IllegalStateException(msg, t))
            } finally {
                runCatching { conn?.disconnect() }
            }
        }

    /**
     * 完整下载单曲到本地 WebDAV 缓存目录（支持取消与进度回调，原子替换避免坏文件）。
     */
    suspend fun downloadToLocalCache(
        context: Context,
        server: WebDavServer,
        file: WebDavAudioFile,
        onProgress: ((Float) -> Unit)? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        validateServerUrl(server)?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
        val targetFile = cachedAudioFile(context, server.id, file.path, file.ext)
        if (targetFile.isFile && targetFile.length() > 0L && (file.sizeBytes <= 0L || targetFile.length() == file.sizeBytes)) {
            targetFile.setLastModified(System.currentTimeMillis())
            onProgress?.invoke(1f)
            return@withContext Result.success(targetFile)
        }
        val cacheDir = cacheDirOf(context).apply { mkdirs() }
        val tmpFile = File(cacheDir, "${targetFile.name}.part")
        var conn: HttpURLConnection? = null
        try {
            conn = openAuthorizedConnection(
                urlStr = file.resourceUrl,
                server = server,
                method = "GET",
                connectTimeoutMs = CONNECT_TIMEOUT_MS,
                readTimeoutMs = DOWNLOAD_READ_TIMEOUT_MS
            )
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("下载音频失败（HTTP $code）"))
            }
            val total = conn.contentLengthLong.takeIf { it > 0L } ?: file.sizeBytes
            var downloaded = 0L
            var lastReportAt = 0L
            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tmpFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        if (total > 0L && onProgress != null) {
                            val now = SystemClock.uptimeMillis()
                            if (now - lastReportAt >= 80L || downloaded >= total) {
                                lastReportAt = now
                                onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 0.99f))
                            }
                        }
                    }
                    out.flush()
                }
            }
            if (downloaded <= 0L) {
                tmpFile.delete()
                return@withContext Result.failure(IllegalStateException("云端音频文件为空"))
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            targetFile.setLastModified(System.currentTimeMillis())
            trimCacheIfNeeded(cacheDir)
            onProgress?.invoke(1f)
            Result.success(targetFile)
        } catch (e: kotlinx.coroutines.CancellationException) {
            runCatching { tmpFile.delete() }
            throw e
        } catch (t: Throwable) {
            runCatching { tmpFile.delete() }
            Result.failure(IllegalStateException(t.message ?: "缓存云端音频失败", t))
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    /** 拉取同目录 `.lrc` 歌词文本（静默返回 null 表示不存在或失败）。 */
    suspend fun fetchTextFile(server: WebDavServer, resourceUrl: String): String? =
        withContext(Dispatchers.IO) {
            if (validateServerUrl(server) != null) return@withContext null
            var conn: HttpURLConnection? = null
            try {
                conn = openAuthorizedConnection(
                    urlStr = resourceUrl,
                    server = server,
                    method = "GET",
                    connectTimeoutMs = 4_000,
                    readTimeoutMs = 6_000
                )
                if (conn.responseCode !in 200..299) return@withContext null
                BufferedInputStream(conn.inputStream).bufferedReader(Charsets.UTF_8).use { reader ->
                    val sb = StringBuilder()
                    val buf = CharArray(2048)
                    var total = 0
                    while (true) {
                        val n = reader.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > 256_000) break
                        sb.append(buf, 0, n)
                    }
                    sb.toString()
                }
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { conn?.disconnect() }
            }
        }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val DOWNLOAD_READ_TIMEOUT_MS = 30_000
        private const val CACHE_DIR_NAME = "webdav_audio_cache"
        private const val MAX_CACHE_BYTES = 512L * 1024L * 1024L // 512 MB 完整缓存上限
        private const val USER_AGENT = "Sonance-WebDAV/1.0 (Android)"

        private val PROPFIND_BODY = """
            <?xml version="1.0" encoding="utf-8"?>
            <d:propfind xmlns:d="DAV:">
              <d:prop>
                <d:displayname/>
                <d:resourcetype/>
                <d:getcontentlength/>
                <d:getcontenttype/>
                <d:getlastmodified/>
              </d:prop>
            </d:propfind>
        """.trimIndent().toByteArray(Charsets.UTF_8)

        private val SUPPORTED_AUDIO_EXTS = setOf(
            "mp3", "flac", "wav", "m4a", "aac", "ogg", "oga", "opus",
            "alac", "aiff", "aif", "ape", "wma", "wv", "mka", "dsf", "dff", "webm", "amr"
        )

        private val COVER_FILENAMES = setOf(
            "cover.jpg", "cover.jpeg", "cover.png", "cover.webp",
            "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.png", "album.jpg"
        )

        fun validateServerUrl(server: WebDavServer): String? {
            val raw = server.serverUrl.trim()
            if (raw.isEmpty()) return "请填写 WebDAV 服务地址"
            val lower = raw.lowercase(Locale.ROOT)
            if (lower.startsWith("http://")) {
                if (!server.allowInsecureHttp) {
                    return "当前仅允许 HTTPS 连接；如需访问局域网 HTTP 服务，请打开「允许局域网 HTTP」开关"
                }
            } else if (!lower.startsWith("https://")) {
                return "服务地址必须以 https:// 或 http:// 开头"
            }
            val parsed = runCatching { URL(raw) }.getOrNull() ?: return "服务地址格式不正确"
            if (parsed.host.isNullOrBlank()) return "服务地址缺少有效主机名"
            return null
        }

        fun buildAuthHeaders(server: WebDavServer): Map<String, String> {
            val headers = LinkedHashMap<String, String>(2)
            headers["User-Agent"] = USER_AGENT
            if (server.username.isNotEmpty() || server.password.isNotEmpty()) {
                val raw = "${server.username}:${server.password}".toByteArray(Charsets.UTF_8)
                val b64 = Base64.encodeToString(raw, Base64.NO_WRAP)
                headers["Authorization"] = "Basic $b64"
            }
            return headers
        }

        fun cacheDirOf(context: Context): File =
            File(context.applicationContext.cacheDir, CACHE_DIR_NAME)

        fun cachedAudioFile(context: Context, serverId: String, remotePath: String, ext: String): File {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("$serverId|$remotePath".toByteArray(Charsets.UTF_8))
                .take(10)
                .joinToString("") { "%02x".format(it) }
            val safeExt = ext.lowercase(Locale.ROOT).filter { it in 'a'..'z' || it in '0'..'9' }.ifEmpty { "audio" }
            return File(cacheDirOf(context), "$digest.$safeExt")
        }

        fun isAudioCachedLocally(context: Context, serverId: String, remotePath: String, ext: String): Boolean {
            val f = cachedAudioFile(context, serverId, remotePath, ext)
            return f.isFile && f.length() > 0L
        }

        fun getCacheSizeBytes(context: Context): Long {
            val dir = cacheDirOf(context)
            if (!dir.isDirectory) return 0L
            return dir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        }

        fun clearCache(context: Context): Int {
            val dir = cacheDirOf(context)
            if (!dir.isDirectory) return 0
            var removed = 0
            dir.listFiles()?.forEach { f ->
                if (f.isFile && f.delete()) removed++
            }
            return removed
        }

        private fun trimCacheIfNeeded(dir: File) {
            val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_CACHE_BYTES) return
            for (f in files.sortedBy { it.lastModified() }) {
                if (total <= MAX_CACHE_BYTES * 8 / 10) break
                val len = f.length()
                if (f.delete()) total -= len
            }
        }

        private fun openAuthorizedConnection(
            urlStr: String,
            server: WebDavServer,
            method: String,
            connectTimeoutMs: Int,
            readTimeoutMs: Int
        ): HttpURLConnection {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                useCaches = false
                instanceFollowRedirects = true
                applyHttpMethod(this, method)
                for ((k, v) in buildAuthHeaders(server)) {
                    setRequestProperty(k, v)
                }
            }
            return conn
        }

        private fun applyHttpMethod(conn: HttpURLConnection, method: String) {
            try {
                conn.requestMethod = method
            } catch (_: ProtocolException) {
                // 部分旧版 Android HttpURLConnection 限制非标准 HTTP 方法，反射写入 method 字段兼容 PROPFIND
                var cls: Class<*>? = conn.javaClass
                while (cls != null) {
                    val field = runCatching { cls.getDeclaredField("method") }.getOrNull()
                    if (field != null) {
                        field.isAccessible = true
                        field.set(conn, method)
                        return
                    }
                    cls = cls.superclass
                }
                throw ProtocolException("Unsupported HTTP method: $method")
            }
        }

        /**
         * 将 `serverUrl`（如 `https://dav.jianguoyun.com/dav/`）与目录路径（如 `/无损音乐/周杰伦`）
         * 规范拼接成合法 URL，逐段 RFC-3986 编码中文与空格。
         */
        internal fun buildTargetUrl(
            serverUrl: String,
            relativeOrFullPath: String,
            ensureTrailingSlash: Boolean = false
        ): String {
            val base = URL(serverUrl.trim().trimEnd('/'))
            val basePath = normalizeWebDavPath(base.path)
            val targetPath = normalizeWebDavPath(relativeOrFullPath)
            val combinedPath = when {
                basePath == "/" -> targetPath
                targetPath == "/" -> basePath
                targetPath == basePath || targetPath.startsWith("$basePath/") -> targetPath
                else -> "$basePath$targetPath"
            }
            val encodedPath = encodePathSegments(combinedPath) + if (ensureTrailingSlash) "/" else ""
            val portPart = if (base.port != -1) ":${base.port}" else ""
            return "${base.protocol}://${base.host}$portPart$encodedPath"
        }

        private fun encodePathSegments(path: String): String {
            val norm = normalizeWebDavPath(path)
            if (norm == "/") return ""
            return norm.split('/')
                .filter { it.isNotEmpty() }
                .joinToString(prefix = "/", separator = "/") { seg ->
                    URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
                }
        }

        private fun decodeHrefPath(href: String): String {
            val rawPath = runCatching {
                if (href.startsWith("http://", ignoreCase = true) || href.startsWith("https://", ignoreCase = true)) {
                    URL(href).path
                } else {
                    href.substringBefore('?').substringBefore('#')
                }
            }.getOrDefault(href)
            val decoded = runCatching {
                URLDecoder.decode(rawPath.replace("+", "%2B"), "UTF-8")
            }.getOrDefault(rawPath)
            return normalizeWebDavPath(decoded)
        }

        internal fun parsePropfindXml(
            xml: String,
            serverUrl: String,
            requestedDirPath: String
        ): WebDavBrowseResult {
            val cleanXml = xml.trimStart('\uFEFF', ' ', '\t', '\r', '\n')
            if (cleanXml.isEmpty()) {
                return WebDavBrowseResult(
                    currentPath = normalizeWebDavPath(requestedDirPath),
                    folders = emptyList(),
                    audios = emptyList()
                )
            }
            val base = URL(serverUrl.trim().trimEnd('/'))
            val basePath = normalizeWebDavPath(base.path)
            val requestedFullPath = when {
                basePath == "/" -> normalizeWebDavPath(requestedDirPath)
                requestedDirPath == "/" -> basePath
                requestedDirPath == basePath || requestedDirPath.startsWith("$basePath/") -> normalizeWebDavPath(requestedDirPath)
                else -> normalizeWebDavPath("$basePath$requestedDirPath")
            }

            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(cleanXml)))

            val folders = ArrayList<WebDavFolder>()
            val audios = ArrayList<WebDavAudioFile>()
            val lrcMap = LinkedHashMap<String, String>()
            var folderCoverUrl: String? = null

            val allElements = doc.getElementsByTagName("*")
            for (i in 0 until allElements.length) {
                val respEl = allElements.item(i) as? Element ?: continue
                if (localTagName(respEl) != "response") continue

                val href = firstDirectChildText(respEl, "href").trim()
                if (href.isEmpty()) continue
                val fullDecodedPath = decodeHrefPath(href)
                if (fullDecodedPath == requestedFullPath) continue

                var respDisplayName = ""
                var respIsCollection = false
                var respSize = 0L
                var respContentType = ""
                var respLastMod = 0L

                val children = respEl.childNodes
                for (c in 0 until children.length) {
                    val ps = children.item(c) as? Element ?: continue
                    if (localTagName(ps) != "propstat") continue
                    val statusText = firstDirectChildText(ps, "status")
                    val statusOk = statusText.isEmpty() || statusText.contains(" 200 ") || statusText.contains(" 207 ")
                    if (!statusOk) continue

                    val propEl = firstDirectChild(ps, "prop") ?: continue
                    val propChildren = propEl.childNodes
                    for (p in 0 until propChildren.length) {
                        val node = propChildren.item(p) as? Element ?: continue
                        when (localTagName(node)) {
                            "displayname" -> {
                                val v = node.textContent?.trim().orEmpty()
                                if (v.isNotEmpty() && respDisplayName.isEmpty()) respDisplayName = v
                            }
                            "resourcetype" -> {
                                if (hasDescendantTag(node, "collection")) respIsCollection = true
                            }
                            "getcontentlength" -> {
                                val len = node.textContent?.trim()?.toLongOrNull() ?: 0L
                                if (len > 0L) respSize = len
                            }
                            "getcontenttype" -> {
                                val ct = node.textContent?.trim().orEmpty()
                                if (ct.isNotEmpty()) respContentType = ct
                            }
                            "getlastmodified" -> {
                                val ts = parseHttpDate(node.textContent?.trim().orEmpty())
                                if (ts > 0L) respLastMod = ts
                            }
                        }
                    }
                }

                val relativePath = if (basePath != "/" && fullDecodedPath.startsWith("$basePath/")) {
                    normalizeWebDavPath(fullDecodedPath.removePrefix(basePath))
                } else {
                    fullDecodedPath
                }
                val fallbackName = fullDecodedPath.substringAfterLast('/').ifBlank { relativePath }
                val fileName = respDisplayName.trim().ifEmpty { fallbackName }
                if (fileName.isEmpty() || fileName.startsWith(".")) continue

                val resourceUrl = buildTargetUrl(serverUrl, fullDecodedPath, ensureTrailingSlash = respIsCollection)
                if (respIsCollection) {
                    folders += WebDavFolder(
                        href = href,
                        path = relativePath,
                        name = fileName,
                        lastModifiedMs = respLastMod
                    )
                    continue
                }

                val lowerName = fileName.lowercase(Locale.ROOT)
                if (lowerName.endsWith(".lrc")) {
                    val stem = fileName.substringBeforeLast('.').trim().lowercase(Locale.ROOT)
                    if (stem.isNotEmpty()) lrcMap[stem] = resourceUrl
                    continue
                }
                if (folderCoverUrl == null && lowerName in COVER_FILENAMES) {
                    folderCoverUrl = resourceUrl
                    continue
                }

                val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                val looksAudio = ext in SUPPORTED_AUDIO_EXTS || respContentType.startsWith("audio/", ignoreCase = true)
                if (!looksAudio) continue

                val (artist, title) = splitArtistAndTitle(fileName)
                audios += WebDavAudioFile(
                    href = href,
                    path = relativePath,
                    name = fileName,
                    title = title,
                    artist = artist,
                    ext = ext.uppercase(Locale.ROOT).ifEmpty { "AUDIO" },
                    sizeBytes = respSize.coerceAtLeast(0L),
                    lastModifiedMs = respLastMod,
                    resourceUrl = resourceUrl,
                    mimeType = respContentType.ifBlank { mimeTypeForExt(ext) }
                )
            }

            return WebDavBrowseResult(
                currentPath = normalizeWebDavPath(requestedDirPath),
                folders = folders.distinctBy { it.path }.sortedBy { it.name.lowercase(Locale.ROOT) },
                audios = audios.distinctBy { it.path }.sortedBy { it.name.lowercase(Locale.ROOT) },
                siblingLrcByStem = lrcMap,
                folderCoverUrl = folderCoverUrl
            )
        }

        private fun localTagName(node: Node): String {
            val local = node.localName
            if (!local.isNullOrEmpty()) return local.lowercase(Locale.ROOT)
            val name = node.nodeName.orEmpty()
            val idx = name.indexOf(':')
            return (if (idx >= 0) name.substring(idx + 1) else name).lowercase(Locale.ROOT)
        }

        private fun firstDirectChild(parent: Element, localName: String): Element? {
            val nodes = parent.childNodes
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                if (localTagName(el) == localName) return el
            }
            return null
        }

        private fun firstDirectChildText(parent: Element, localName: String): String =
            firstDirectChild(parent, localName)?.textContent.orEmpty()

        private fun hasDescendantTag(parent: Element, localName: String): Boolean {
            val nodes = parent.childNodes
            for (i in 0 until nodes.length) {
                val el = nodes.item(i) as? Element ?: continue
                if (localTagName(el) == localName || hasDescendantTag(el, localName)) return true
            }
            return false
        }

        internal fun splitArtistAndTitle(fileName: String): Pair<String, String> {
            val stem = fileName.substringBeforeLast('.').trim().ifEmpty { fileName }
            // 去掉常见前缀曲目号，如 "01. 周杰伦 - 晴天" 或 "01 - 晴天"
            val cleaned = stem.replace(Regex("^\\d{1,3}\\s*[.\\-_、]\\s*"), "").trim().ifEmpty { stem }
            val sepIdx = cleaned.indexOf(" - ")
            return if (sepIdx > 0 && sepIdx < cleaned.length - 3) {
                cleaned.substring(0, sepIdx).trim() to cleaned.substring(sepIdx + 3).trim()
            } else {
                "WebDAV 云盘" to cleaned
            }
        }

        private fun mimeTypeForExt(ext: String): String = when (ext) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "wav" -> "audio/wav"
            "m4a", "aac", "alac" -> "audio/mp4"
            "ogg", "oga", "opus" -> "audio/ogg"
            "aiff", "aif" -> "audio/aiff"
            "dsf", "dff" -> "audio/dsd"
            else -> "audio/*"
        }

        private fun parseHttpDate(raw: String): Long {
            if (raw.isEmpty()) return 0L
            val patterns = arrayOf(
                "EEE, dd MMM yyyy HH:mm:ss zzz",
                "yyyy-MM-dd'T'HH:mm:ss'Z'",
                "yyyy-MM-dd'T'HH:mm:ssXXX"
            )
            for (p in patterns) {
                runCatching {
                    val fmt = SimpleDateFormat(p, Locale.US).apply { timeZone = TimeZone.getTimeZone("GMT") }
                    fmt.parse(raw)?.time
                }.getOrNull()?.let { return it }
            }
            return 0L
        }
    }
}
