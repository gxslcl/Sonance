package com.sonance.player

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.sonance.player.data.AppIconSwitcher
import com.sonance.player.data.ArtworkLoader
import com.sonance.player.data.OnlineCover
import com.sonance.player.data.Prefs
import com.sonance.player.data.bili.BiliCoverLoader
import com.sonance.player.data.lx.LxRepository
import com.sonance.player.data.recognition.AudioFingerprinter
import com.sonance.player.ui.components.BlurBitmapCache
import com.sonance.player.ui.components.clearGlowFrameCache
import com.sonance.player.ui.components.clearInkPaperBitmapCache
import com.sonance.player.ui.components.clearProceduralWallArtCache
import com.sonance.player.ui.icon.IconSetState
import com.sonance.player.widget.WidgetCover
import com.sonance.player.widget.WidgetRenderer
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SonanceApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        installCrashRecorder()
        // 全局图标套系：冷启动时从 Prefs 恢复（设置页切换时会实时改这个 state）
        IconSetState.init(Prefs(this).iconSet)
        // 对齐实际启用的 activity-alias 与用户选择（覆盖清数据 / 覆盖安装等情况）
        AppIconSwitcher.reconcile(this)
        // 默认值改了之后，把老用户已存的旧值也搬过去（只做一次）
        Prefs(this).migrateOnce()
        // 已导入的洛雪音源按平台注册进 OnlineSources 解析映射（仅用于播/下/恢复，不混入内置源列表）
        runCatching { LxRepository.get(this).refreshOnlineSources() }
        runCatching { com.sonance.player.data.script.ScriptRepository.get(this).refreshOnlineSources() }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        dispatchMemoryTrim(level)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        dispatchMemoryTrim(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    private fun installCrashRecorder() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val versionLine = runCatching {
                    val info = packageManager.getPackageInfo(packageName, 0)
                    val code = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                        info.longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        info.versionCode.toLong()
                    }
                    "${info.versionName.orEmpty()} ($code)"
                }.getOrDefault("unknown")
                val report = buildString {
                    append("time=").append(stamp).append('\n')
                    append("version=").append(versionLine).append('\n')
                    append("thread=").append(thread.name).append('\n')
                    append(sw.toString().take(16_384))
                }
                File(filesDir, LAST_CRASH_FILE).writeText(report, Charsets.UTF_8)
                Log.e(TAG, "Uncaught exception on ${thread.name}", throwable)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val TAG = "SonanceApp"
        const val LAST_CRASH_FILE = "last_crash.txt"

        lateinit var instance: SonanceApplication
            private set

        @Suppress("DEPRECATION")
        internal fun dispatchMemoryTrim(level: Int) {
            runCatching { ArtworkLoader.trimMemory(level) }
            runCatching { OnlineCover.trimMemory(level) }
            runCatching { BiliCoverLoader.trimMemory(level) }

            if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ||
                level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
            ) {
                runCatching { BlurBitmapCache.clear() }
                runCatching { clearGlowFrameCache() }
                runCatching { clearProceduralWallArtCache() }
                runCatching { clearInkPaperBitmapCache() }
            }

            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL
            ) {
                runCatching { WidgetCover.clear() }
                runCatching { WidgetRenderer.clearDecorCache() }
                runCatching { LxRepository.trimMemoryIfInitialized() }
                runCatching { com.sonance.player.data.script.ScriptRepository.trimMemoryIfInitialized() }
                runCatching { AudioFingerprinter.trimMemoryIfIdle() }
            }
        }
    }
}
