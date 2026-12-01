package com.sonance.player.playback

import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.sonance.player.data.Prefs
import com.sonance.player.widget.WidgetCommandReceiver

/**
 * 蓝牙自动播放（仅注册在安卓5版清单里）：连接蓝牙音频设备自动续播，断开自动暂停。
 *
 * 用清单级接收器而不是动态注册：老车机/老手机上服务经常被杀，动态接收器跟着进程
 * 一起死就收不到了；清单级能随时唤醒进程 —— 连接时复用小组件那条「冷恢复队列
 * 再执行命令」的链路，把上次的队列恢复出来接着播。断开时反过来：只在服务还活着
 * 时暂停（[PlaybackService.pausePlaybackForBluetooth]），绝不为了暂停把服务拉起来。
 *
 * ACL 事件是设备级的：任何蓝牙设备建链都会广播，所以先用 [BluetoothClass] 把
 * 明显不是音频的设备过滤掉；拿不到类别信息时不拦（宁多响应一次，也不放过
 * 上报不全的车机/耳机）。
 */
class BluetoothAutoPlayReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val prefs = Prefs(context)
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
                if (!prefs.bluetoothAutoPlay) return
                val device = intent.getParcelableExtraCompat<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
                if (device != null && !isAudioDevice(device)) return
                // 服务活着且有队列 → 直接播；否则拉起服务走冷恢复（恢复完自动执行 PLAY）
                if (!PlaybackService.executeWidgetCommand(PlaybackCommands.PLAY)) {
                    val cmd = Intent(context, PlaybackService::class.java)
                        .setAction(PlaybackService.ACTION_WIDGET_COMMAND)
                        .putExtra(WidgetCommandReceiver.EXTRA_COMMAND, PlaybackCommands.PLAY)
                    runCatching { ContextCompat.startForegroundService(context, cmd) }
                }
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                if (!prefs.bluetoothAutoPlay) return
                PlaybackService.pausePlaybackForBluetooth()
            }
        }
    }

    private fun isAudioDevice(device: BluetoothDevice): Boolean {
        val cls = runCatching { device.bluetoothClass }.getOrNull() ?: return true
        return cls.hasService(BluetoothClass.Service.AUDIO) ||
            cls.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO
    }
}

/** 老 API 的 getParcelableExtra 在新 SDK 上标记废弃，包一层消除告警。 */
private inline fun <reified T> Intent.getParcelableExtraCompat(name: String): T? =
    runCatching {
        @Suppress("DEPRECATION")
        getParcelableExtra(name) as? T
    }.getOrNull()
