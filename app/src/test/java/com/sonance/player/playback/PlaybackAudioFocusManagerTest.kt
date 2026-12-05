package com.sonance.player.playback

import android.media.AudioManager
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy
import java.util.PriorityQueue
import java.util.concurrent.CopyOnWriteArrayList

class PlaybackAudioFocusManagerTest {

    @Test
    fun `play acquires focus and denied focus pauses player`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, gateway.requestCalls)
        assertEquals(0, gateway.abandonCalls)
        assertTrue(harness.playWhenReady)

        // 新实例遇到拒绝焦点：必须立刻回落为暂停
        val denyGateway = FakeAudioFocusGateway(grantNext = false)
        val denyHarness = FakeFocusHost()
        val denyMgr = PlaybackAudioFocusManager(denyHarness, denyGateway, scheduler, initialAllowMixWithOthers = false)
        denyHarness.playWhenReady = true
        denyHarness.playbackState = Player.STATE_READY
        denyMgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, denyGateway.requestCalls)
        assertFalse(denyHarness.playWhenReady)
    }

    @Test
    fun `explicit pause abandons focus immediately and stops idle pipeline after delay`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, gateway.requestCalls)

        // 暂停：焦点立即归还，25s 前不释放管线；25s 内恢复播则取消释放
        harness.playWhenReady = false
        mgr.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, gateway.abandonCalls)
        assertEquals(0, harness.stopIdleCalls)

        scheduler.advanceBy(10_000L)
        assertEquals(0, harness.stopIdleCalls)

        // 10s 时恢复播放应取消空闲清理
        harness.playWhenReady = true
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        scheduler.advanceBy(20_000L)
        assertEquals(0, harness.stopIdleCalls)

        // 再次真正暂停并满 25s -> 触发 stopPlayerForIdle()
        harness.playWhenReady = false
        mgr.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(2, gateway.abandonCalls)
        scheduler.advanceBy(24_999L)
        assertEquals(0, harness.stopIdleCalls)
        scheduler.advanceBy(1L)
        assertEquals(1, harness.stopIdleCalls)
        assertEquals(Player.STATE_IDLE, harness.playbackState)
    }

    @Test
    fun `transient focus loss pauses without abandoning focus and resumes on gain`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, gateway.requestCalls)

        // 来电/导航等瞬时失焦：暂停但不 abandon，且不启动 25s idle stop
        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(harness.playWhenReady)
        assertEquals(0, gateway.abandonCalls)
        scheduler.advanceBy(60_000L)
        assertEquals(0, harness.stopIdleCalls)

        // 焦点回归：自动恢复播放
        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(harness.playWhenReady)
        assertEquals(1, harness.playPlayerCalls)
    }

    @Test
    fun `explicit pause during transient loss cancels auto resume and abandons focus`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(harness.playWhenReady)
        assertEquals(0, gateway.abandonCalls)

        // 用户在挂起期间明确点暂停 -> 取消自动续播并立刻放弃焦点
        mgr.onExplicitPauseOrStop()
        assertEquals(1, gateway.abandonCalls)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(harness.playWhenReady)
        assertEquals(0, harness.playPlayerCalls)

        scheduler.advanceBy(25_000L)
        assertEquals(1, harness.stopIdleCalls)
    }

    @Test
    fun `transient duck lowers multiplier and restores on gain`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(listOf(PlaybackAudioFocusManager.DUCK_VOLUME_MULTIPLIER), harness.duckMultipliers)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(
            listOf(PlaybackAudioFocusManager.DUCK_VOLUME_MULTIPLIER, 1f),
            harness.duckMultipliers
        )
    }

    @Test
    fun `permanent focus loss abandons focus pauses does not auto resume and releases after idle delay`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(harness.playWhenReady)
        assertEquals(1, gateway.abandonCalls)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
        assertFalse(harness.playWhenReady)

        scheduler.advanceBy(25_000L)
        assertEquals(1, harness.stopIdleCalls)
    }

    @Test
    fun `allowMixWithOthers never acquires focus and immediately abandons held focus`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = true)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(0, gateway.requestCalls)

        // 播着歌时关掉「允许混音」-> 立刻申请焦点
        mgr.setAllowMixWithOthers(false)
        assertEquals(1, gateway.requestCalls)

        // 再打开「允许混音」-> 立刻释放焦点
        mgr.setAllowMixWithOthers(true)
        assertEquals(1, gateway.abandonCalls)
    }

    @Test
    fun `gap holding skips focus abandonment and idle release`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        harness.isGapHolding = true
        harness.playWhenReady = false
        mgr.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(0, gateway.abandonCalls)

        scheduler.advanceBy(30_000L)
        assertEquals(0, harness.stopIdleCalls)
    }

    @Test
    fun `ended and idle states abandon focus and cancel pending idle stop`() {
        val scheduler = FakeScheduler()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val harness = FakeFocusHost()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        harness.playbackState = Player.STATE_ENDED
        mgr.onPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(1, gateway.abandonCalls)

        // STATE_ENDED 不再等待 25s 后再次调 stopPlayerForIdle
        scheduler.advanceBy(30_000L)
        assertEquals(0, harness.stopIdleCalls)
    }

    @Test
    fun `usb exclusive mode is independent from system audio focus and ignores focus loss`() {
        val harness = FakeFocusHost()
        val gateway = FakeAudioFocusGateway(grantNext = true)
        val scheduler = FakeScheduler()
        val mgr = PlaybackAudioFocusManager(harness, gateway, scheduler, initialAllowMixWithOthers = false)

        // 普通播放先拿到系统焦点
        harness.playWhenReady = true
        harness.playbackState = Player.STATE_READY
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, gateway.requestCalls)

        // 开启 USB 独占：立刻归还系统焦点，且后续播放不再申请系统焦点（与抖音等外放应用完全独立）
        mgr.setUsbExclusiveActive(true)
        assertEquals(1, gateway.abandonCalls)
        mgr.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        assertEquals(1, gateway.requestCalls)

        // 外部应用（视频/短视频/浏览器）抢占焦点：既不暂停也不压低音量
        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertTrue(harness.playWhenReady)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(harness.playWhenReady)

        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertTrue(harness.duckMultipliers.isEmpty())

        // 关闭 USB 独占后恢复正常焦点申请与响应
        mgr.setUsbExclusiveActive(false)
        assertEquals(2, gateway.requestCalls)
        mgr.handleAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(harness.playWhenReady)
    }

    @Test
    fun `session wrapper prepares idle player on play and masks gap pause from listeners`() {
        var gapHolding = false
        var explicitPauseCalls = 0
        var playWhenReady = false
        var playbackState = Player.STATE_IDLE
        val listeners = CopyOnWriteArrayList<Player.Listener>()
        val rawCalls = mutableListOf<String>()

        val delegate = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getMediaItemCount" -> 2
                "getPlaybackState" -> playbackState
                "getPlayWhenReady" -> playWhenReady
                "isPlaying" -> playWhenReady && playbackState == Player.STATE_READY
                "prepare" -> {
                    rawCalls += "prepare"
                    playbackState = Player.STATE_READY
                    Unit
                }
                "play" -> {
                    rawCalls += "play"
                    playWhenReady = true
                    listeners.forEach { it.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) }
                    listeners.forEach { it.onIsPlayingChanged(true) }
                    Unit
                }
                "pause" -> {
                    rawCalls += "pause"
                    playWhenReady = false
                    listeners.forEach { it.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) }
                    listeners.forEach { it.onIsPlayingChanged(false) }
                    Unit
                }
                "addListener" -> {
                    listeners.add(args[0] as Player.Listener)
                    Unit
                }
                "removeListener" -> {
                    listeners.remove(args[0] as Player.Listener)
                    Unit
                }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    java.lang.Double.TYPE -> 0.0
                    else -> null
                }
            }
        } as Player

        val wrapper = SonanceSessionPlayer(
            delegate = delegate,
            isGapHolding = { gapHolding },
            onExplicitPause = { explicitPauseCalls++ }
        )

        val seenPlayWhenReady = mutableListOf<Boolean>()
        val seenIsPlaying = mutableListOf<Boolean>()
        wrapper.addListener(object : Player.Listener {
            override fun onPlayWhenReadyChanged(pwr: Boolean, reason: Int) {
                seenPlayWhenReady += pwr
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                seenIsPlaying += isPlaying
            }
        })

        // Idle 状态点 play()：先自动 prepare 再 play
        wrapper.play()
        assertEquals(listOf("prepare", "play"), rawCalls)

        // 500ms 停顿期：即使底层 pause()，对外 playWhenReady 仍为 true 且吞掉假暂停回调
        gapHolding = true
        delegate.pause()
        assertTrue(wrapper.playWhenReady)
        assertEquals(listOf(true), seenPlayWhenReady)
        assertEquals(listOf(true), seenIsPlaying)

        // 停顿结束恢复后若用户显式 pause()：回调 onExplicitPause 且透传 false
        gapHolding = false
        delegate.play()
        wrapper.pause()
        assertEquals(1, explicitPauseCalls)
        assertFalse(wrapper.playWhenReady)
        assertEquals(listOf(true, true, false), seenPlayWhenReady)
    }

    private class FakeAudioFocusGateway(var grantNext: Boolean) : AudioFocusGateway {
        var requestCalls = 0
        var abandonCalls = 0
        var lastListener: ((Int) -> Unit)? = null

        override fun requestGain(listener: (Int) -> Unit): Boolean {
            requestCalls++
            lastListener = listener
            return grantNext
        }

        override fun abandon() {
            abandonCalls++
        }
    }

    private class FakeFocusHost : AudioFocusPlayerHost {
        override var playWhenReady: Boolean = false
        override var playbackState: Int = Player.STATE_READY
        override val isPlaying: Boolean get() = playWhenReady && playbackState == Player.STATE_READY
        override var mediaItemCount: Int = 3
        override var isGapHolding: Boolean = false

        var playPlayerCalls = 0
        var stopIdleCalls = 0
        val duckMultipliers = mutableListOf<Float>()

        override fun pausePlayer() {
            playWhenReady = false
        }

        override fun playPlayer() {
            playPlayerCalls++
            if (playbackState == Player.STATE_IDLE) {
                playbackState = Player.STATE_READY
            }
            playWhenReady = true
        }

        override fun stopPlayerForIdle() {
            stopIdleCalls++
            playbackState = Player.STATE_IDLE
        }

        override fun setDuckMultiplier(multiplier: Float) {
            duckMultipliers += multiplier
        }
    }

    private class FakeScheduler : TransitionScheduler {
        private data class Task(
            val runAt: Long,
            val seq: Long,
            val runnable: Runnable
        ) : Comparable<Task> {
            override fun compareTo(other: Task): Int =
                compareValuesBy(this, other, { it.runAt }, { it.seq })
        }

        private var nowMs = 1_000L
        private var nextSeq = 0L
        private val queue = PriorityQueue<Task>()

        override fun uptimeMillis(): Long = nowMs

        override fun postDelayed(runnable: Runnable, delayMs: Long) {
            queue.add(Task(nowMs + delayMs.coerceAtLeast(0L), nextSeq++, runnable))
        }

        override fun removeCallbacks(runnable: Runnable) {
            queue.removeIf { it.runnable === runnable }
        }

        fun advanceBy(ms: Long) {
            val target = nowMs + ms.coerceAtLeast(0L)
            while (true) {
                val head = queue.peek() ?: break
                if (head.runAt > target) break
                queue.poll()
                nowMs = head.runAt
                head.runnable.run()
            }
            nowMs = target
        }
    }
}
