package com.sonance.player.playback.uac

import android.content.Context
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFormat as PlatformAudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.sonance.player.data.Prefs
import com.sonance.player.playback.PcmBus
import com.sonance.player.playback.PcmCodec
import com.sonance.player.playback.SonanceAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 透明代理型 [AudioSink]：
 * - 当 [UsbDacController.isAttached] 为 false 时，100% 零开销透传给 [DefaultAudioSink]；
 * - 当用户开启「USB 硬件独占」并授权接管 UAC1/UAC2 外置 DAC 后，截获解码后的 PCM，
 *   先经过清音自研 64-bit [SonanceAudioProcessor]（EQ / 蝰蛇 / 300B & KT88 胆机 / 频谱全部生效；
 *   选「原声」时则 100% 比特无损直通），再直接写入纯 C 同步传输引擎 [UsbDacController]，
 *   彻底绕过安卓系统混音器（AudioFlinger / ALSA）。
 */
@OptIn(UnstableApi::class)
class UsbDirectAudioSink(
    private val context: Context,
    private val delegate: DefaultAudioSink,
    private val audioProcessor: SonanceAudioProcessor
) : AudioSink by delegate {

    private companion object {
        const val TAG = "UsbDirectAudioSink"
    }

    @Volatile
    private var directActive = false

    private var sampleRate = 44_100
    private var channels = 2
    private var encoding = C.ENCODING_PCM_16BIT
    private var sinkInputSampleRate = 0
    private var sinkInputBytesPerFrame = 0
    private var lastHandlePtsUs = C.TIME_UNSET
    private var lastHandleStartPos = 0
    private var playing = false
    private var startPresentationTimeUs = C.TIME_UNSET
    private var startFramesPlayed = 0L
    private var inputEnded = false
    private var pendingOut: ByteBuffer? = null
    private var pendingScratch: ByteBuffer? = null
    private var directScratch: ByteBuffer? = null
    private var playerVolume = 1.0f
    private var systemVolumeScale = 1.0f
    private var playbackParams = PlaybackParameters.DEFAULT
    private val sonicProcessor = SonicAudioProcessor()
    private var sonicActive = false
    @Volatile
    private var callerThreadBoosted = false
    // 静音静态 AudioTrack 保活：UAC 硬件独占绕过 AudioFlinger 时，ColorOS/Android 后台冻结机制会误判
    // 应用“没有活跃音轨”而冻结进程。用 2KB 全零 MODE_STATIC 静音轨保活，0% CPU、0 声音、不抢焦点，
    // 让后台 USB DAC 独占与抖音等外放应用完全独立并行。
    private var silentKeepaliveTrack: AudioTrack? = null

    private fun startSilentKeepalive() {
        runCatching {
            var track = silentKeepaliveTrack
            if (track == null || track.state != AudioTrack.STATE_INITIALIZED) {
                track?.let { runCatching { it.release() } }
                val frameCount = 2048
                val ditherPcm = ByteArray(frameCount * 2) // 16-bit mono ~42ms loop @ 48kHz (4 KB)
                // 填入 1 LSB (±1，-96 dBFS) 极微弱交替抖动配合 0.001f 增益（叠加后 -156 dBFS，物理绝对无声）：
                // 绕过国产 ROM（ColorOS Hans / HyperOS Millet / OriginOS 墓碑）的全零静音轨检测，
                // 防止退后台或切换别的应用后进程被系统限频/冻结导致 USB 音频断流。
                for (i in 0 until frameCount) {
                    val sample: Short = if ((i and 1) == 0) 1 else -1
                    ditherPcm[i * 2] = (sample.toInt() and 0xFF).toByte()
                    ditherPcm[i * 2 + 1] = ((sample.toInt() ushr 8) and 0xFF).toByte()
                }
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        PlatformAudioAttributes.Builder()
                            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        PlatformAudioFormat.Builder()
                            .setEncoding(PlatformAudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(48_000)
                            .setChannelMask(PlatformAudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(ditherPcm.size)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                if (track.state == AudioTrack.STATE_INITIALIZED) {
                    track.write(ditherPcm, 0, ditherPcm.size)
                    track.setLoopPoints(0, frameCount, -1)
                    track.setVolume(0.001f)
                    silentKeepaliveTrack = track
                } else {
                    track.release()
                    silentKeepaliveTrack = null
                    return
                }
            }
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.setVolume(0.001f)
                track.play()
            }
        }
    }

    private fun pauseSilentKeepalive() {
        silentKeepaliveTrack?.let { track ->
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
            }
        }
    }

    private fun releaseSilentKeepalive() {
        val track = silentKeepaliveTrack ?: return
        silentKeepaliveTrack = null
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
            }
            track.release()
        }
    }

    fun syncSystemMediaVolume(force: Boolean = false) {
        val am = context.getSystemService(AudioManager::class.java) ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        val newScale = cur.toFloat() / max.toFloat()
        if (!force && kotlin.math.abs(newScale - systemVolumeScale) < 0.0001f) {
            return
        }
        systemVolumeScale = newScale
        if (directActive) {
            UsbDacController.setVolume((playerVolume * systemVolumeScale).coerceIn(0f, 1f))
        }
    }

    override fun supportsFormat(format: Format): Boolean {
        if (UsbDacController.isAttached && isDirectEligible(format)) {
            return true
        }
        return delegate.supportsFormat(format)
    }

    override fun getFormatSupport(format: Format): Int {
        if (UsbDacController.isAttached && isDirectEligible(format)) {
            return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }
        return delegate.getFormatSupport(format)
    }

    private fun isDirectEligible(format: Format): Boolean =
        format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            format.channelCount in 1..2 &&
            format.sampleRate > 0 &&
            PcmCodec.isTapSupportedEncoding(format.pcmEncoding)

    override fun configure(
        inputFormat: Format,
        specifiedBufferSize: Int,
        outputChannels: IntArray?
    ) {
        sinkInputSampleRate = inputFormat.sampleRate.coerceAtLeast(0)
        sinkInputBytesPerFrame = if (
            inputFormat.sampleMimeType == MimeTypes.AUDIO_RAW &&
            inputFormat.channelCount > 0 &&
            inputFormat.pcmEncoding != Format.NO_VALUE
        ) {
            runCatching { Util.getPcmFrameSize(inputFormat.pcmEncoding, inputFormat.channelCount) }
                .getOrDefault(0)
        } else {
            0
        }
        lastHandlePtsUs = C.TIME_UNSET
        lastHandleStartPos = 0
        PcmBus.resetTimeline()

        if (UsbDacController.isAttached && isDirectEligible(inputFormat)) {
            val desiredBits = when (inputFormat.pcmEncoding) {
                C.ENCODING_PCM_24BIT -> 24
                C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 32
                else -> 16
            }
            val followSource = Prefs(context).usbExclusiveRatePolicy == "source"
            val negotiatedRate = UsbDacController.configureAndStart(
                desiredSampleRate = inputFormat.sampleRate,
                desiredChannels = inputFormat.channelCount,
                desiredBitDepth = desiredBits,
                followSource = followSource
            )
            if (negotiatedRate == inputFormat.sampleRate) {
                audioProcessor.configure(
                    AudioProcessor.AudioFormat(
                        inputFormat.sampleRate,
                        inputFormat.channelCount,
                        inputFormat.pcmEncoding
                    )
                )
                audioProcessor.flush()
                configureSonic(inputFormat.sampleRate, inputFormat.channelCount, inputFormat.pcmEncoding)
                directActive = true
                sampleRate = inputFormat.sampleRate
                channels = inputFormat.channelCount
                encoding = inputFormat.pcmEncoding
                startPresentationTimeUs = C.TIME_UNSET
                inputEnded = false
                pendingOut = null
                callerThreadBoosted = false
                syncSystemMediaVolume(force = true)
                UsbDacController.setPaused(!playing)
                if (playing) startSilentKeepalive() else pauseSilentKeepalive()
                Log.i(TAG, "Direct UAC sink configured: ${sampleRate}Hz ${channels}ch enc=$encoding")
                return
            } else {
                Log.w(
                    TAG,
                    "UAC negotiated rate=$negotiatedRate != source=${inputFormat.sampleRate}, falling back to DefaultAudioSink"
                )
            }
        }
        directActive = false
        releaseSilentKeepalive()
        delegate.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val posBefore = buffer.position()
        if (presentationTimeUs != C.TIME_UNSET &&
            (presentationTimeUs != lastHandlePtsUs || posBefore < lastHandleStartPos)
        ) {
            lastHandlePtsUs = presentationTimeUs
            lastHandleStartPos = posBefore
        }
        val ringBefore = PcmBus.ring.writePos

        if (!directActive) {
            val handled = delegate.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            val ringAfter = PcmBus.ring.writePos
            if (ringAfter > ringBefore &&
                presentationTimeUs != C.TIME_UNSET &&
                sinkInputSampleRate > 0 &&
                sinkInputBytesPerFrame > 0
            ) {
                val consumedBytes = (buffer.position() - lastHandleStartPos).coerceAtLeast(0)
                val consumedFrames = consumedBytes / sinkInputBytesPerFrame
                val endMediaUs = presentationTimeUs + (consumedFrames.toLong() * 1_000_000L) / sinkInputSampleRate
                PcmBus.publishWriteAnchor(ringAfter, endMediaUs, playbackParams.speed)
            }
            return handled
        }
        if (!callerThreadBoosted) {
            callerThreadBoosted = true
            runCatching {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
                UsbDacController.registerCallerThread(android.os.Process.myTid())
            }
        }
        if (UsbDacController.isDeviceLost() || !UsbDacController.isStreamRunning()) {
            if (UsbDacController.recoverStreamIfPresent(context)) {
                if (playing) startSilentKeepalive()
            } else {
                pauseSilentKeepalive()
                if (UsbDacController.isAttached) {
                    UsbDacController.handleUnexpectedDisconnect(context)
                }
                return false
            }
        }
        if (startPresentationTimeUs == C.TIME_UNSET) {
            startPresentationTimeUs = presentationTimeUs
            // 记录当前新曲首帧对应的原生累计已播帧基准：避免复用同采样率 UAC 流切歌时把上一曲累计帧数算进新歌进度
            startFramesPlayed = UsbDacController.getFramesPlayed()
        }

        // 先排空上一帧尚未全部写入环形缓冲的数据
        val pending = pendingOut
        if (pending != null && pending.hasRemaining()) {
            val written = writeDirectBuffer(pending)
            if (written < 0) return false
            if (pending.hasRemaining()) return false
            pendingOut = null
        }

        if (!buffer.hasRemaining()) return true

        // 若开启倍速或卡拉OK升降调，先经 Sonic 实时变调/变速（原速原调时零开销旁路）
        val dspInput = if (sonicActive) {
            sonicProcessor.queueInput(buffer)
            sonicProcessor.getOutput()
        } else {
            buffer
        }
        if (!dspInput.hasRemaining()) return true

        // 经过清音 64-bit DSP 链路（原声时 1:1 零变换透传）
        audioProcessor.queueInput(dspInput)
        val processed = audioProcessor.getOutput()
        val ringAfterDirect = PcmBus.ring.writePos
        if (ringAfterDirect > ringBefore &&
            presentationTimeUs != C.TIME_UNSET &&
            sinkInputSampleRate > 0 &&
            sinkInputBytesPerFrame > 0
        ) {
            val consumedBytes = (buffer.position() - lastHandleStartPos).coerceAtLeast(0)
            val consumedFrames = consumedBytes / sinkInputBytesPerFrame
            val endMediaUs = presentationTimeUs + (consumedFrames.toLong() * 1_000_000L) / sinkInputSampleRate
            PcmBus.publishWriteAnchor(ringAfterDirect, endMediaUs, playbackParams.speed)
        }
        if (!processed.hasRemaining()) return true

        val directBuf = ensureDirect(processed)
        val written = writeDirectBuffer(directBuf)
        if (written < 0) return false
        if (directBuf.hasRemaining()) {
            // 复用预分配的堆外缓冲保存未消费尾部（音频线程 0 分配，杜绝 GC/Cleaner 停顿）
            val rem = directBuf.remaining()
            var hold = pendingScratch
            if (hold == null || hold.capacity() < rem) {
                hold = ByteBuffer.allocateDirect(rem.coerceAtLeast(32768)).order(ByteOrder.LITTLE_ENDIAN)
                pendingScratch = hold
            }
            hold.clear()
            hold.put(directBuf)
            hold.flip()
            pendingOut = hold
        }
        return true
    }

    private fun ensureDirect(buf: ByteBuffer): ByteBuffer {
        if (buf.isDirect) return buf
        val rem = buf.remaining()
        var scratch = directScratch
        if (scratch == null || scratch.capacity() < rem) {
            scratch = ByteBuffer.allocateDirect(rem.coerceAtLeast(16384)).order(ByteOrder.LITTLE_ENDIAN)
            directScratch = scratch
        }
        scratch.clear()
        scratch.put(buf)
        scratch.flip()
        return scratch
    }

    private fun writeDirectBuffer(buf: ByteBuffer): Int {
        val written = UsbDacController.write(buf, buf.position(), buf.remaining(), encoding)
        if (written > 0) {
            buf.position(buf.position() + written)
        }
        return written
    }

    override fun play() {
        playing = true
        if (directActive) {
            if ((UsbDacController.isDeviceLost() || !UsbDacController.isStreamRunning()) &&
                !UsbDacController.recoverStreamIfPresent(context)
            ) {
                pauseSilentKeepalive()
                if (UsbDacController.isAttached) {
                    UsbDacController.handleUnexpectedDisconnect(context)
                }
                return
            }
            if (!UsbDacController.isAttached) {
                pauseSilentKeepalive()
                return
            }
            UsbDacController.setPaused(false)
            startSilentKeepalive()
        } else {
            delegate.play()
        }
    }

    override fun pause() {
        playing = false
        if (directActive) {
            UsbDacController.setPaused(true)
            pauseSilentKeepalive()
        } else {
            delegate.pause()
        }
    }

    override fun handleDiscontinuity() {
        lastHandlePtsUs = C.TIME_UNSET
        lastHandleStartPos = 0
        PcmBus.resetTimeline()
        if (directActive) {
            // 无缝自动切下一曲时重新锚定新曲时间基准，确保进度条从 0:00 精准起步
            startPresentationTimeUs = C.TIME_UNSET
        } else {
            delegate.handleDiscontinuity()
        }
    }

    override fun flush() {
        lastHandlePtsUs = C.TIME_UNSET
        lastHandleStartPos = 0
        PcmBus.resetTimeline()
        if (directActive) {
            UsbDacController.flush()
            if (sonicActive) sonicProcessor.flush()
            audioProcessor.flush()
            pendingOut = null
            startPresentationTimeUs = C.TIME_UNSET
            startFramesPlayed = 0L
            inputEnded = false
        } else {
            delegate.flush()
        }
    }

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        playbackParams = playbackParameters
        if (directActive) {
            configureSonic(sampleRate, channels, encoding)
        }
        delegate.setPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters = playbackParams

    private fun configureSonic(sr: Int, ch: Int, enc: Int) {
        val needsSonic = kotlin.math.abs(playbackParams.speed - 1f) > 0.001f ||
            kotlin.math.abs(playbackParams.pitch - 1f) > 0.001f
        if (needsSonic && enc == C.ENCODING_PCM_16BIT) {
            sonicProcessor.setSpeed(playbackParams.speed)
            sonicProcessor.setPitch(playbackParams.pitch)
            sonicProcessor.configure(AudioProcessor.AudioFormat(sr, ch, enc))
            sonicProcessor.flush()
            sonicActive = true
        } else {
            sonicActive = false
        }
    }

    override fun reset() {
        playing = false
        pendingOut = null
        startPresentationTimeUs = C.TIME_UNSET
        startFramesPlayed = 0L
        lastHandlePtsUs = C.TIME_UNSET
        lastHandleStartPos = 0
        sinkInputSampleRate = 0
        sinkInputBytesPerFrame = 0
        inputEnded = false
        PcmBus.resetTimeline()
        if (directActive) {
            UsbDacController.flush()
            audioProcessor.reset()
            directActive = false
        }
        releaseSilentKeepalive()
        delegate.reset()
    }

    override fun playToEndOfStream() {
        if (directActive) {
            inputEnded = true
            pendingOut?.let { if (it.hasRemaining()) writeDirectBuffer(it) }
        } else {
            delegate.playToEndOfStream()
        }
    }

    override fun isEnded(): Boolean {
        if (!directActive) return delegate.isEnded()
        val hasPending = pendingOut?.hasRemaining() == true
        return inputEnded && !hasPending && UsbDacController.getBufferedFrames() <= 0
    }

    override fun hasPendingData(): Boolean {
        if (!directActive) return delegate.hasPendingData()
        val hasPending = pendingOut?.hasRemaining() == true
        return hasPending || UsbDacController.getBufferedFrames() > 0
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val posUs = if (!directActive) {
            delegate.getCurrentPositionUs(sourceEnded)
        } else if (startPresentationTimeUs == C.TIME_UNSET) {
            AudioSink.CURRENT_POSITION_NOT_SET
        } else {
            val deltaFrames = (UsbDacController.getFramesPlayed() - startFramesPlayed).coerceAtLeast(0L)
            startPresentationTimeUs + (deltaFrames * 1_000_000L) / sampleRate.coerceAtLeast(1)
        }
        if (posUs != AudioSink.CURRENT_POSITION_NOT_SET && posUs >= 0L) {
            PcmBus.publishPlayedPosition(posUs, SystemClock.elapsedRealtimeNanos(), playing)
        }
        return posUs
    }

    override fun setVolume(volume: Float) {
        playerVolume = volume.coerceIn(0f, 1f)
        if (directActive) {
            UsbDacController.setVolume((playerVolume * systemVolumeScale).coerceIn(0f, 1f))
        }
        delegate.setVolume(volume)
    }
}
