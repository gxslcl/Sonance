package com.sonance.player.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * 在线流透明分片缓存 + 动态请求头注册表。
 *
 * 解决三个核心痛点：
 * 1. **单曲循环 / 拖进度条 / 暂停超 25s 续播不再撞过期票**：首遍播放时边播边落盘 LRU 缓存，
 *    循环第二遍或原地 seek 直接读本地缓存，无需重新联网请求已过期的签名直链；
 * 2. **屏蔽中继不支持 Range 或弱网断连导致的抽风与进度回跳**：已缓存区间本地随机寻址，零抖动；
 * 3. **按曲目透传自定义 HTTP 头**（如洛雪脚本返回的 `Referer` / `User-Agent` / `Cookie`），
 *    并用稳定 `cacheKey`（`sonance_stream:<source>:<remoteId>`）解耦带动态签名的 URL，
 *    换新票续传时仍能命中已下载分片。
 */
@UnstableApi
object OnlineStreamCache {

    private const val TAG = "SonanceStreamCache"
    private const val CACHE_DIR_NAME = "sonance_stream_cache"
    private const val MAX_CACHE_BYTES = 180L * 1024L * 1024L

    private val lock = Any()
    private val cleanupExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var cache: SimpleCache? = null

    /** cacheKey -> 该曲目播放流所需自定义 HTTP 请求头（来自洛雪脚本或音源）。 */
    private val headersByKey = ConcurrentHashMap<String, Map<String, String>>()

    /** 构造稳定的在线流缓存键；仅对真正的在线曲目（非本地、非 DLNA）使用。 */
    fun cacheKeyFor(source: String?, remoteId: String?): String? {
        val s = source?.trim().orEmpty()
        val rid = remoteId?.trim().orEmpty()
        if (s.isEmpty() || rid.isEmpty() || s == "local" || s == "dlna") return null
        return "sonance_stream:$s:$rid"
    }

    fun registerHeaders(source: String?, remoteId: String?, headers: Map<String, String>) {
        val key = cacheKeyFor(source, remoteId) ?: return
        if (headers.isEmpty()) {
            headersByKey.remove(key)
        } else {
            headersByKey[key] = headers
        }
    }

    fun headersForKey(cacheKey: String?): Map<String, String> =
        if (cacheKey.isNullOrBlank()) emptyMap() else headersByKey[cacheKey].orEmpty()

    fun getOrCreate(context: Context): SimpleCache? {
        cache?.let { return it }
        return synchronized(lock) {
            cache?.let { return@synchronized it }
            runCatching {
                val dir = File(context.applicationContext.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val db = StandaloneDatabaseProvider(context.applicationContext)
                SimpleCache(dir, evictor, db).also { cache = it }
            }.onFailure { t ->
                Log.w(TAG, "初始化在线流分片缓存失败，回退直连模式: ${t.message}")
            }.getOrNull()
        }
    }

    /** 该曲目是否已经缓存了任意字节（供蓝牙路由刷新等判断安全原地 seek）。 */
    fun hasCachedBytes(cacheKey: String?): Boolean {
        if (cacheKey.isNullOrBlank()) return false
        val c = cache ?: return false
        return runCatching {
            c.getCachedSpans(cacheKey).any { it.isCached && it.length > 0L }
        }.getOrDefault(false)
    }

    /** 该曲目是否已完整落盘（已知 contentLength 且从 0 起全量已缓存）。 */
    fun isFullyCached(cacheKey: String?): Boolean {
        if (cacheKey.isNullOrBlank()) return false
        val c = cache ?: return false
        return runCatching {
            val contentLength = ContentMetadata.getContentLength(c.getContentMetadata(cacheKey))
            if (contentLength <= 0L) return@runCatching false
            c.isCached(cacheKey, 0L, contentLength)
        }.getOrDefault(false)
    }

    /** 作废单曲的磁盘缓存（例如遇到坏流 / HTML 错页 / Range 错乱时清理后再换新票）。 */
    fun evict(source: String?, remoteId: String?) {
        val key = cacheKeyFor(source, remoteId) ?: return
        val c = cache ?: return
        runCatching { c.removeResource(key) }
    }

    /** 切换音质 / 账号 / 洛雪脚本时异步清空全部流分片缓存，确保新音质立刻生效。 */
    fun clearAllAsync() {
        headersByKey.clear()
        val c = cache ?: return
        cleanupExecutor.execute {
            runCatching {
                val keys = c.keys.toList()
                for (k in keys) {
                    runCatching { c.removeResource(k) }
                }
            }.onFailure { t ->
                Log.w(TAG, "清空在线流分片缓存失败: ${t.message}")
            }
        }
    }

    /**
     * 仅对带有效 `cacheKey` 且非未解析外链的 HTTP(S) 在线流走 `CacheDataSource`，
     * 本地 `file://` / `content://` 与 DLNA 局域网流 100% 零开销直通 `directFactory`。
     */
    fun wrapDataSourceFactory(
        context: Context,
        directFactory: DataSource.Factory,
        httpFactory: DefaultHttpDataSource.Factory
    ): DataSource.Factory {
        val headerAwareHttpFactory = HeaderInjectingHttpDataSourceFactory(httpFactory)
        val simpleCache = getOrCreate(context)
        if (simpleCache == null) {
            return RoutingDataSourceFactory(
                directFactory = directFactory,
                cachedHttpFactory = headerAwareHttpFactory
            )
        }
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(headerAwareHttpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return RoutingDataSourceFactory(
            directFactory = directFactory,
            cachedHttpFactory = cacheDataSourceFactory
        )
    }

    private class HeaderInjectingHttpDataSourceFactory(
        private val baseHttpFactory: DefaultHttpDataSource.Factory
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = HeaderInjectingHttpDataSource(baseHttpFactory)
    }

    private class HeaderInjectingHttpDataSource(
        private val baseHttpFactory: DefaultHttpDataSource.Factory
    ) : DataSource {
        private val upstream = baseHttpFactory.createDataSource()

        override fun addTransferListener(transferListener: TransferListener) {
            upstream.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val extraHeaders = headersForKey(dataSpec.key)
            if (extraHeaders.isEmpty()) {
                return upstream.open(dataSpec)
            }
            val merged = LinkedHashMap<String, String>(dataSpec.httpRequestHeaders.size + extraHeaders.size)
            merged.putAll(dataSpec.httpRequestHeaders)
            for ((k, v) in extraHeaders) {
                if (k.isNotBlank() && v.isNotBlank()) {
                    merged[k] = v
                }
            }
            val updatedSpec = dataSpec.buildUpon()
                .setHttpRequestHeaders(merged)
                .build()
            return upstream.open(updatedSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            upstream.read(buffer, offset, length)

        override fun getUri(): Uri? = upstream.uri

        override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

        override fun close() = upstream.close()
    }

    private class RoutingDataSourceFactory(
        private val directFactory: DataSource.Factory,
        private val cachedHttpFactory: DataSource.Factory
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            RoutingDataSource(directFactory, cachedHttpFactory)
    }

    private class RoutingDataSource(
        private val directFactory: DataSource.Factory,
        private val cachedHttpFactory: DataSource.Factory
    ) : DataSource {
        private val listeners = ArrayList<TransferListener>(2)
        private var directDs: DataSource? = null
        private var cachedDs: DataSource? = null
        private var activeDs: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            listeners += transferListener
            directDs?.addTransferListener(transferListener)
            cachedDs?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val scheme = dataSpec.uri.scheme?.lowercase()
            val useCachedHttp = (scheme == "http" || scheme == "https") &&
                !dataSpec.key.isNullOrBlank() &&
                !PlayerController.isUnresolvedStreamUri(dataSpec.uri.toString())
            val ds = if (useCachedHttp) {
                cachedDs ?: cachedHttpFactory.createDataSource().also { created ->
                    listeners.forEach(created::addTransferListener)
                    cachedDs = created
                }
            } else {
                directDs ?: directFactory.createDataSource().also { created ->
                    listeners.forEach(created::addTransferListener)
                    directDs = created
                }
            }
            activeDs = ds
            return ds.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val ds = activeDs ?: return C.RESULT_END_OF_INPUT
            return ds.read(buffer, offset, length)
        }

        override fun getUri(): Uri? = activeDs?.uri

        override fun getResponseHeaders(): Map<String, List<String>> =
            activeDs?.responseHeaders ?: emptyMap()

        override fun close() {
            val ds = activeDs
            activeDs = null
            ds?.close()
        }
    }
}
