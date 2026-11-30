package com.punchuinthef.yaamp.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.common.Player
import kotlin.random.Random
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.punchuinthef.yaamp.MainActivity

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private var session: MediaLibrarySession? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this).build().apply {
            setAudioAttributes(AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
        }
        var previousOrder: List<Int> = emptyList()
        fun reshuffle() {
            val count = player.mediaItemCount
            if (count == 0) return
            val current = player.currentMediaItemIndex.coerceIn(0, count - 1)
            val remaining = (0 until count).filter { it != current }
            var order = listOf(current) + remaining.shuffled()
            if (order == previousOrder && remaining.size > 1) {
                order = listOf(current) + order.drop(1).let { it.drop(1) + it.first() }
            }
            previousOrder = order
            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
        }
        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled) reshuffle()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && player.shuffleModeEnabled) {
                    // Changing the shuffle order also changes the timeline. Compare the
                    // actual playlist identity before generating another permutation.
                    val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
                    if (ids != lastPlaylist) {
                        lastPlaylist = ids
                        reshuffle()
                    }
                }
            }
            private var lastPlaylist: List<String> = emptyList()
        })
        val activity = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaLibrarySession.Builder(this, player,
            object : MediaLibrarySession.Callback {}).setSessionActivity(activity).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        session?.let {
            it.player.release()
            it.release()
        }
        session = null
        super.onDestroy()
    }
}
