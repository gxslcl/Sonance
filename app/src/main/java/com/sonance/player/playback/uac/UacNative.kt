package com.sonance.player.playback.uac

import android.util.Log
import java.nio.ByteBuffer

/**
 * 纯 C UAC 1.0 / 2.0 同步 USB 音频引擎的 JNI 桥接层。
 * 对应 `app/src/main/jni/sonance_uac.c`（无 libusb、无 C++ STL，约 20KB）。
 */
internal object UacNative {
    private const val TAG = "UacNative"

    const val SRC_ENC_PCM_16 = 1
    const val SRC_ENC_PCM_24 = 2
    const val SRC_ENC_PCM_32 = 3
    const val SRC_ENC_PCM_FLOAT = 4

    val isLoaded: Boolean = try {
        System.loadLibrary("sonance_uac")
        true
    } catch (t: Throwable) {
        Log.e(TAG, "Failed to load libsonance_uac.so", t)
        false
    }

    @JvmStatic external fun nativeCreate(): Long

    @JvmStatic external fun nativeSetInterface(fd: Int, ifaceNum: Int, altSetting: Int): Int

    @JvmStatic external fun nativeStart(
        handle: Long,
        fd: Int,
        epOut: Int,
        maxPacketSize: Int,
        packetsPerSec: Int,
        sampleRate: Int,
        channels: Int,
        slotBytes: Int,
        bitDepth: Int,
        epFeedback: Int,
        isHighSpeed: Boolean
    ): Int

    @JvmStatic external fun nativeWrite(
        handle: Long,
        directBuf: ByteBuffer,
        offset: Int,
        length: Int,
        srcEnc: Int
    ): Int

    @JvmStatic external fun nativePause(handle: Long, paused: Boolean)
    @JvmStatic external fun nativeFlush(handle: Long)
    @JvmStatic external fun nativeSetSoftwareGain(handle: Long, gain: Float)
    @JvmStatic external fun nativeGetFramesPlayed(handle: Long): Long
    @JvmStatic external fun nativeGetBufferedFrames(handle: Long): Int
    @JvmStatic external fun nativeIsRunning(handle: Long): Boolean
    @JvmStatic external fun nativeIsDeviceLost(handle: Long): Boolean
    @JvmStatic external fun nativeGetIoThreadId(handle: Long): Int
    @JvmStatic external fun nativeStop(handle: Long)
    @JvmStatic external fun nativeDestroy(handle: Long)
}
