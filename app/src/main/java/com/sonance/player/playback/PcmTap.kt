package com.sonance.player.playback

import android.util.Log
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.sqrt

/**
 * 无锁环形缓冲：单生产者（音频线程）/ 单消费者（UI 线程），存单声道 float 采样。
 *
 * [capacity] 必须是 2 的幂，这样取模可以用位与。
 * 读取时可能读到正在写入的那一帧（撕裂），对可视化来说无伤大雅，换来的是音频线程零锁。
 */
class PcmRing(val capacity: Int) {

    private val mask = capacity - 1
    private val buf = FloatArray(capacity)

    /** 单调递增的总写入采样数；读取方用它判断"有没有新数据" */
    @Volatile
    var writePos: Long = 0L
        private set

    fun write(src: FloatArray, count: Int) {
        if (count <= 0) return
        val pos = writePos
        var i = 0
        while (i < count) {
            buf[(pos.toInt() + i) and mask] = src[i]
            i++
        }
        writePos = pos + count
    }

    /**
     * 读取截止到 `(writePos - delaySamples)` 的最近 [count] 个采样按时间顺序（旧→新）拷进 [out]。
     *
     * 用途：音频线程比扬声器出声提前 ~150..300ms 经过 `AudioProcessor`，按估算延迟回退读取
     * 可以让律动柱与人耳听到的鼓点节奏对齐；可用样本不足 [count] 时清零并返回 0。
     */
    fun readDelayed(out: FloatArray, count: Int, delaySamples: Int): Int {
        if (count <= 0) return 0
        val pos = writePos
        val avail = pos.coerceAtMost(capacity.toLong()).toInt()
        if (avail < count) {
            var i = 0
            while (i < count) {
                out[i] = 0f
                i++
            }
            return 0
        }
        val effectiveDelay = delaySamples.coerceIn(0, avail - count)
        val start = pos - effectiveDelay - count
        var i = 0
        while (i < count) {
            out[i] = buf[((start + i) and mask.toLong()).toInt()]
            i++
        }
        return count
    }

    /**
     * 把最近 [count] 个采样按时间顺序（旧→新）拷进 [out]，不足部分补 0。
     * @return 实际可用的采样数
     */
    fun readLatest(out: FloatArray, count: Int): Int {
        if (count <= 0) return 0
        val pos = writePos
        val avail = pos.coerceAtMost(capacity.toLong()).toInt()
        if (avail >= count) return readDelayed(out, count, 0)
        val start = pos - avail
        var i = 0
        while (i < avail) {
            out[i] = buf[((start + i) and mask.toLong()).toInt()]
            i++
        }
        while (i < count) {
            out[i] = 0f
            i++
        }
        return avail
    }

    fun reset() {
        writePos = 0L
    }
}

/**
 * 音频线程 ↔ UI 线程之间的共享总线。
 *
 * 不再需要 audio session：我们直接取自己播放链路上的 PCM。
 */
object PcmBus {
    /** 512K 单声道 float（约 2MB）：即使在 192kHz Hi-Res 下也能覆盖 >2.7s，满足 0..2.0s 律动同步延迟补偿 */
    val ring = PcmRing(524288)

    @Volatile
    var sampleRate: Int = 0

    @Volatile
    var channels: Int = 0

    /** 已拿到格式并且正在收到数据 */
    @Volatile
    var ready: Boolean = false

    /** 已收到的数据块数，UI 用来判断"是否还在出新数据" */
    @Volatile
    var buffersSeen: Long = 0L

    /** 最近一次向环形缓冲写入 PCM 的 elapsedRealtime 毫秒时间戳。 */
    @Volatile
    var lastWriteAtMs: Long = 0L

    // ===== 音频时钟 ↔ 环形缓冲精准时间轴锚点（零锁 seqlock，音频线程零分配）=====
    @Volatile
    private var anchorSeq: Long = 0L
    @Volatile
    private var anchorRingPos: Long = 0L
    @Volatile
    private var anchorMediaTimeUs: Long = -1L
    @Volatile
    private var anchorSpeed: Float = 1f

    @Volatile
    private var playedSeq: Long = 0L
    @Volatile
    private var playedMediaTimeUs: Long = -1L
    @Volatile
    private var playedAtNanos: Long = 0L
    @Volatile
    private var playedActive: Boolean = false

    /** 每次 seek / flush / 切歌递增，通知频谱校准引擎清空旧片段历史，避免跨曲误匹配。 */
    @Volatile
    var timelineEpoch: Long = 0L
        private set

    fun publishWriteAnchor(ringPos: Long, mediaTimeUs: Long, speed: Float) {
        if (mediaTimeUs < 0L) return
        val s = anchorSeq + 1L
        anchorSeq = s
        anchorRingPos = ringPos
        anchorMediaTimeUs = mediaTimeUs
        anchorSpeed = speed.coerceIn(0.25f, 4f)
        anchorSeq = s + 1L
    }

    fun publishPlayedPosition(mediaTimeUs: Long, elapsedNanos: Long, playing: Boolean) {
        if (mediaTimeUs < 0L) return
        val s = playedSeq + 1L
        playedSeq = s
        playedMediaTimeUs = mediaTimeUs
        playedAtNanos = elapsedNanos
        playedActive = playing
        playedSeq = s + 1L
    }

    fun resetTimeline() {
        val s1 = anchorSeq + 1L
        anchorSeq = s1
        anchorRingPos = 0L
        anchorMediaTimeUs = -1L
        anchorSpeed = 1f
        anchorSeq = s1 + 1L

        val s2 = playedSeq + 1L
        playedSeq = s2
        playedMediaTimeUs = -1L
        playedAtNanos = 0L
        playedActive = false
        playedSeq = s2 + 1L

        timelineEpoch++
    }

    /**
     * 计算此刻环形缓冲尾端相对「歌曲当前实际出声位置」的精确提前采样数。
     * 返回 `-1` 表示当前无有效音频时钟锚点（如纯单测环境或起播首帧）。
     */
    fun computeClockDelaySamples(nowNanos: Long, sr: Int): Int {
        if (sr <= 0) return -1
        var aRing = 0L
        var aMediaUs = -1L
        var aSpeed = 1f
        var okA = false
        for (attempt in 0 until 3) {
            val s1 = anchorSeq
            if ((s1 and 1L) != 0L) continue
            aRing = anchorRingPos
            aMediaUs = anchorMediaTimeUs
            aSpeed = anchorSpeed
            if (anchorSeq == s1) {
                okA = true
                break
            }
        }
        if (!okA || aMediaUs < 0L) return -1

        var pMediaUs = -1L
        var pNanos = 0L
        var pActive = false
        var okP = false
        for (attempt in 0 until 3) {
            val s1 = playedSeq
            if ((s1 and 1L) != 0L) continue
            pMediaUs = playedMediaTimeUs
            pNanos = playedAtNanos
            pActive = playedActive
            if (playedSeq == s1) {
                okP = true
                break
            }
        }
        if (!okP || pMediaUs < 0L || pNanos <= 0L) return -1

        val ageNanos = nowNanos - pNanos
        if (ageNanos < -50_000_000L || ageNanos > 900_000_000L) return -1

        val interpUs = if (pActive && ageNanos > 0L) {
            ((ageNanos.coerceAtMost(250_000_000L) / 1000.0) * aSpeed).toLong()
        } else {
            0L
        }
        val nowPlayedUs = pMediaUs + interpUs
        val leadMediaUs = aMediaUs - nowPlayedUs
        // 合理管线提前量范围：允许轻微超前/滞后，防止极端异常值污染读指针
        if (leadMediaUs < -250_000L || leadMediaUs > 2_600_000L) return -1

        val leadRealSec = (leadMediaUs / 1_000_000.0) / aSpeed.toDouble()
        val extraWritten = (ring.writePos - aRing).coerceIn(0L, ring.capacity.toLong())
        val totalSamples = (leadRealSec * sr).toLong() + extraWritten
        return totalSamples.coerceIn(0L, ring.capacity.toLong()).toInt()
    }

    /**
     * 最近一个音频缓冲的原始 RMS（0..1）。
     *
     * 在 [PcmTapProcessor.tap] 转单声道的那一层顺手累加平方和算出，**不额外遍历、不做 FFT**。
     * 播放页的封面/晕染「呼吸」只需要一个整体能量，用不上频谱；这样比再实例化一套
     * [AudioVisualizer] 便宜得多（后者只在律动柱那一层才有）。UI 侧再按 attack/release 平滑。
     */
    @Volatile
    var rms: Float = 0f

    private val activeConsumers = AtomicInteger(0)

    /** 音频管线策略变更通知（消费者归零/恢复，或 EQ/音效/卡拉OK 开关变更），供 PlaybackService 同步硬件 AudioOffload。 */
    @Volatile
    var onPipelinePolicyChanged: ((Boolean) -> Unit)? = null

    fun notifyPolicyChanged(immediateDisableOffload: Boolean) {
        onPipelinePolicyChanged?.invoke(immediateDisableOffload)
    }

    /** 仅当封面呼吸页或律动柱真正可见时才开启逐缓冲 PCM 复制与 RMS 计算。 */
    val hasConsumers: Boolean
        get() = activeConsumers.get() > 0

    fun acquireConsumer() {
        if (activeConsumers.incrementAndGet() == 1) {
            onPipelinePolicyChanged?.invoke(true)
        }
    }

    fun releaseConsumer() {
        if (activeConsumers.decrementAndGet() <= 0) {
            activeConsumers.set(0)
            ready = false
            rms = 0f
            lastWriteAtMs = 0L
            onPipelinePolicyChanged?.invoke(false)
        }
    }
}

/**
 * 挂在 ExoPlayer 音频链路上的 PCM 取样器。
 *
 * 为什么不用 `android.media.audiofx.Visualizer`：它在 realme/ColorOS（Android 16）上
 * 连应用自己的会话都建不起来（`Cannot initialize Visualizer engine, error: -3`），
 * 而 Android 10+ 又禁止普通应用抓全局输出。直接取自家 PCM 不需要任何权限，且各机型一致。
 *
 * 实现上是一个纯透传的 [AudioProcessor]：把输入原样交给下游，同时复制一份转成单声道 float 写进 [PcmBus]。
 */
class PcmTapProcessor : BaseAudioProcessor() {

    /** 预分配的单声道转换区（在 onConfigure 里定尺寸，queueInput 里不再分配） */
    private var scratch = FloatArray(0)
    private var wasTapping = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val enc = inputAudioFormat.encoding
        if (!PcmCodec.isTapSupportedEncoding(enc)) {
            scratch = FloatArray(0)
            PcmBus.ready = false
            PcmBus.lastWriteAtMs = 0L
            Log.w(TAG, "PCM tap: 暂不支持的编码 $enc，可视化将没有数据")
            return inputAudioFormat
        }
        // 0.5 秒足够覆盖单次回调，超大缓冲会在 queueInput 里分块
        val frames = (inputAudioFormat.sampleRate / 2).coerceAtLeast(1024)
        scratch = FloatArray(frames)
        PcmBus.sampleRate = inputAudioFormat.sampleRate
        PcmBus.channels = inputAudioFormat.channelCount
        Log.i(
            TAG,
            "PCM tap 已配置: ${inputAudioFormat.sampleRate}Hz " +
                "${inputAudioFormat.channelCount}ch enc=$enc scratch=$frames"
        )
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        // 没有可见的律动柱或封面呼吸消费者时完全零拷贝透传，省去后台/列表页每帧浮点转换与 RMS 开方
        if (PcmBus.hasConsumers) {
            val start = inputBuffer.position()
            runCatching { tap(inputBuffer) }
            inputBuffer.position(start)
            wasTapping = true
        } else if (wasTapping) {
            PcmBus.ring.reset()
            PcmBus.ready = false
            PcmBus.buffersSeen = 0L
            PcmBus.rms = 0f
            PcmBus.lastWriteAtMs = 0L
            wasTapping = false
        }

        val out = replaceOutputBuffer(remaining)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onFlush() {
        // seek / 切歌期间只清空旧缓冲避免残留上一首声音，不把 ready 清成 false，以免短暂断流误报降级
        PcmBus.ring.reset()
        PcmBus.rms = 0f
        PcmBus.lastWriteAtMs = 0L
    }

    override fun onReset() {
        PcmBus.ring.reset()
        PcmBus.ready = false
        PcmBus.buffersSeen = 0L
        PcmBus.rms = 0f
        PcmBus.lastWriteAtMs = 0L
    }

    /** 从 [buffer] 当前 position 读到底，转单声道 float 写进环形缓冲 */
    private fun tap(buffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val ch = fmt.channelCount
        val frameBytes = fmt.bytesPerFrame
        if (ch <= 0 || frameBytes <= 0 || scratch.isEmpty()) return

        val frames = buffer.remaining() / frameBytes
        if (frames <= 0) return

        val enc = fmt.encoding
        var done = 0
        // 顺手统计能量：同一轮采样循环里累加平方和，不额外遍历
        var sumSq = 0f
        var counted = 0
        while (done < frames) {
            val n = minOf(scratch.size, frames - done)
            sumSq += PcmCodec.readChunkToMonoAndSumSq(buffer, scratch, n, ch, enc)
            PcmBus.ring.write(scratch, n)
            counted += n
            done += n
        }

        if (counted > 0) PcmBus.rms = sqrt(sumSq / counted)

        PcmBus.buffersSeen++
        if (!PcmBus.ready) {
            PcmBus.ready = true
            Log.i(TAG, "PCM tap 收到首个数据块: ${PcmBus.sampleRate}Hz ${PcmBus.channels}ch")
        }
    }

    companion object {
        private const val TAG = "SonanceViz"
    }
}
