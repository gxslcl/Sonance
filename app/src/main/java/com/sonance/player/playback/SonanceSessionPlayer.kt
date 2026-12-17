package com.sonance.player.playback

import androidx.media3.common.AudioAttributes
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi

/**
 * 面向 MediaSession / MediaController 的播放器包装层：
 *
 * 1. 当底层 ExoPlayer 因「暂停超时释放管线」回到 `STATE_IDLE` 时，点播放自动先 `prepare()`
 *    再 `play()`，确保通知栏、锁屏、蓝牙耳机按键一键恢复；
 * 2. 关闭无缝播放并在曲间插入 500ms 停顿（`isGapHolding() == true`）期间，对外继续呈现
 *    `playWhenReady == true` 并过滤瞬时假暂停事件，避免 MediaSession 向系统上报 `STATE_PAUSED`；
 * 3. 用户显式触发 `pause()` / `setPlayWhenReady(false)` / `stop()` 时先通知焦点与衔接控制器收尾。
 */
@UnstableApi
internal class SonanceSessionPlayer(
    delegate: Player,
    private val isGapHolding: () -> Boolean,
    private val onExplicitPause: () -> Unit,
    private val onBeforeIdleResume: (() -> Unit)? = null
) : ForwardingPlayer(delegate) {

    private val listenerProxies = HashMap<Player.Listener, Player.Listener>()

    override fun play() {
        if (playbackState == STATE_IDLE && mediaItemCount > 0) {
            onBeforeIdleResume?.invoke()
            prepare()
        }
        super.play()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (playWhenReady) {
            if (playbackState == STATE_IDLE && mediaItemCount > 0) {
                onBeforeIdleResume?.invoke()
                prepare()
            }
        } else {
            onExplicitPause()
        }
        super.setPlayWhenReady(playWhenReady)
    }

    override fun pause() {
        onExplicitPause()
        super.pause()
    }

    override fun stop() {
        onExplicitPause()
        super.stop()
    }

    override fun getPlayWhenReady(): Boolean =
        if (isGapHolding()) true else super.getPlayWhenReady()

    override fun addListener(listener: Player.Listener) {
        val wrapped = listenerProxies.getOrPut(listener) { SessionListenerProxy(listener) }
        super.addListener(wrapped)
    }

    override fun removeListener(listener: Player.Listener) {
        val wrapped = listenerProxies.remove(listener) ?: listener
        super.removeListener(wrapped)
    }

    private inner class SessionListenerProxy(
        private val target: Player.Listener
    ) : Player.Listener {

        override fun onEvents(player: Player, events: Player.Events) {
            target.onEvents(this@SonanceSessionPlayer, events)
        }

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            target.onTimelineChanged(timeline, reason)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            target.onMediaItemTransition(mediaItem, reason)
        }

        override fun onTracksChanged(tracks: Tracks) {
            target.onTracksChanged(tracks)
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            target.onMediaMetadataChanged(mediaMetadata)
        }

        override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) {
            target.onPlaylistMetadataChanged(mediaMetadata)
        }

        override fun onIsLoadingChanged(isLoading: Boolean) {
            target.onIsLoadingChanged(isLoading)
        }

        @Deprecated("Deprecated in Player.Listener")
        override fun onLoadingChanged(isLoading: Boolean) {
            @Suppress("DEPRECATION")
            target.onLoadingChanged(isLoading)
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            target.onAvailableCommandsChanged(availableCommands)
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            target.onTrackSelectionParametersChanged(parameters)
        }

        @Deprecated("Deprecated in Player.Listener")
        override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) {
            val effective = if (isGapHolding() && !playWhenReady) true else playWhenReady
            @Suppress("DEPRECATION")
            target.onPlayerStateChanged(effective, playbackState)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            target.onPlaybackStateChanged(playbackState)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && isGapHolding()) return
            target.onPlayWhenReadyChanged(playWhenReady, reason)
        }

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
            target.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying && isGapHolding()) return
            target.onIsPlayingChanged(isPlaying)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            target.onRepeatModeChanged(repeatMode)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            target.onShuffleModeEnabledChanged(shuffleModeEnabled)
        }

        override fun onPlayerError(error: PlaybackException) {
            target.onPlayerError(error)
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            target.onPlayerErrorChanged(error)
        }

        @Deprecated("Deprecated in Player.Listener")
        override fun onPositionDiscontinuity(reason: Int) {
            @Suppress("DEPRECATION")
            target.onPositionDiscontinuity(reason)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            target.onPositionDiscontinuity(oldPosition, newPosition, reason)
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            target.onPlaybackParametersChanged(playbackParameters)
        }

        override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) {
            target.onSeekBackIncrementChanged(seekBackIncrementMs)
        }

        override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) {
            target.onSeekForwardIncrementChanged(seekForwardIncrementMs)
        }

        override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) {
            target.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            target.onAudioSessionIdChanged(audioSessionId)
        }

        override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) {
            target.onAudioAttributesChanged(audioAttributes)
        }

        override fun onVolumeChanged(volume: Float) {
            target.onVolumeChanged(volume)
        }

        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) {
            target.onSkipSilenceEnabledChanged(skipSilenceEnabled)
        }

        override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) {
            target.onDeviceInfoChanged(deviceInfo)
        }

        override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) {
            target.onDeviceVolumeChanged(volume, muted)
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            target.onVideoSizeChanged(videoSize)
        }

        override fun onSurfaceSizeChanged(width: Int, height: Int) {
            target.onSurfaceSizeChanged(width, height)
        }

        override fun onRenderedFirstFrame() {
            target.onRenderedFirstFrame()
        }

        @Deprecated("Deprecated in Player.Listener")
        override fun onCues(cues: MutableList<Cue>) {
            @Suppress("DEPRECATION")
            target.onCues(cues)
        }

        override fun onCues(cueGroup: CueGroup) {
            target.onCues(cueGroup)
        }

        override fun onMetadata(metadata: Metadata) {
            target.onMetadata(metadata)
        }
    }
}
