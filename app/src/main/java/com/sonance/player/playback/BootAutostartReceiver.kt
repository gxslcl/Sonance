package com.sonance.player.playback

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.sonance.player.data.Prefs

/**
 * 开机自启动（仅注册在安卓5版清单里）：开机完成后自动打开应用。
 *
 * 只负责把界面拉起来，不直接起播 —— 要不要接着上次继续听，交给「启动自动播放」
 * 开关：两个开关独立组合（都开 = 开机直接接着播；只开自启动 = 打开应用停在暂停态）。
 */
class BootAutostartReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        if (!Prefs(context).bootAutoStart) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launch) }
    }
}
