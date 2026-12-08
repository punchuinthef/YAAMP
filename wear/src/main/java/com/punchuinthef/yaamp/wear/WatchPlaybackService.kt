package com.punchuinthef.yaamp.wear

import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.Player
import androidx.media3.common.MediaItem
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(UnstableApi::class)
class WatchPlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build()
        player.setPreloadConfiguration(ExoPlayer.PreloadConfiguration(1_000_000L))
        Log.d("YAAMPPlayback", "W003B.7 next-item preload target=1000ms; default buffering")
        player.addAnalyticsListener(object : AnalyticsListener {
            private fun trace(event: AnalyticsListener.EventTime, message: String) {
                Log.d("YAAMPPlayback", "pipeline $message window=${event.windowIndex} eventT=${event.realtimeMs} callbackT=${SystemClock.elapsedRealtime()}")
            }

            override fun onLoadStarted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                trace(eventTime, "load start id=${loadEventInfo.loadTaskId} type=${mediaLoadData.dataType}")
            }

            override fun onLoadCompleted(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                trace(eventTime, "load complete id=${loadEventInfo.loadTaskId} duration=${loadEventInfo.loadDurationMs}ms bytes=${loadEventInfo.bytesLoaded}")
            }

            override fun onLoadCanceled(eventTime: AnalyticsListener.EventTime, loadEventInfo: LoadEventInfo, mediaLoadData: MediaLoadData) {
                trace(eventTime, "load cancelled id=${loadEventInfo.loadTaskId} duration=${loadEventInfo.loadDurationMs}ms bytes=${loadEventInfo.bytesLoaded}")
            }

            override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
                trace(eventTime, "decoder initialized name=$decoderName initializedT=$initializedTimestampMs duration=${initializationDurationMs}ms")
            }

            override fun onAudioInputFormatChanged(eventTime: AnalyticsListener.EventTime, format: Format, decoderReuseEvaluation: DecoderReuseEvaluation?) {
                trace(eventTime, "audio format mime=${format.sampleMimeType} rate=${format.sampleRate} channels=${format.channelCount} decoderReuse=${decoderReuseEvaluation?.result}")
            }

            override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
                trace(eventTime, "audio position advancing playoutWallT=$playoutStartSystemTimeMs")
            }

            override fun onAudioUnderrun(eventTime: AnalyticsListener.EventTime, bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
                trace(eventTime, "audio underrun bufferBytes=$bufferSize bufferMs=$bufferSizeMs sinceFeedMs=$elapsedSinceLastFeedMs")
            }
        })
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val state = when (playbackState) {
                    Player.STATE_IDLE -> "IDLE"
                    Player.STATE_BUFFERING -> "BUFFERING"
                    Player.STATE_READY -> "READY"
                    Player.STATE_ENDED -> "ENDED"
                    else -> playbackState.toString()
                }
                Log.d("YAAMPPlayback", "service state=$state t=${SystemClock.elapsedRealtime()}")
            }
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                Log.d("YAAMPPlayback", "service transition reason=$reason t=${SystemClock.elapsedRealtime()}")
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                Log.d("YAAMPPlayback", "service playing=$isPlaying t=${SystemClock.elapsedRealtime()}")
            }
        })
        player.setAudioAttributes(AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
        player.setHandleAudioBecomingNoisy(true)
        val intent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player).setSessionActivity(intent).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onDestroy() {
        session?.let { it.player.release(); it.release() }
        session = null
        super.onDestroy()
    }
}
