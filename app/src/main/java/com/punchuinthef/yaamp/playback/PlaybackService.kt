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
        var lastPlaylist: List<androidx.media3.common.MediaItem> = emptyList()
        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled) reshuffle()
            }

            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && player.shuffleModeEnabled) {
                    // Changing the shuffle order also changes the timeline. Compare the
                    // actual playlist identity before generating another permutation.
                    val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                    if (ids != lastPlaylist) {
                        lastPlaylist = ids
                        reshuffle()
                    }
                }
            }
        })
        val activity = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaLibrarySession.Builder(this, player,
            object : MediaLibrarySession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
                    val result = super.onConnect(session, controller)
                    if (!result.isAccepted || controller.packageName != packageName) return result
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(result.availableSessionCommands.buildUpon()
                            .add(androidx.media3.session.SessionCommand("yaamp.queue", android.os.Bundle.EMPTY)).build())
                        .setAvailablePlayerCommands(result.availablePlayerCommands).build()
                }

                override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo,
                    customCommand: androidx.media3.session.SessionCommand, args: android.os.Bundle):
                    com.google.common.util.concurrent.ListenableFuture<androidx.media3.session.SessionResult> {
                    if (customCommand.customAction != "yaamp.queue" || controller.packageName != packageName)
                        return super.onCustomCommand(session, controller, customCommand, args)
                    val ids = args.getLongArray("ids") ?: longArrayOf()
                    val titles = args.getStringArrayList("titles").orEmpty()
                    val artists = args.getStringArrayList("artists").orEmpty()
                    val albums = args.getStringArrayList("albums").orEmpty()
                    val items = ids.mapIndexed { i, id ->
                        androidx.media3.common.MediaItem.Builder().setMediaId(id.toString())
                            .setUri(android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id))
                            .setMediaMetadata(androidx.media3.common.MediaMetadata.Builder()
                                .setTitle(titles.getOrNull(i)).setArtist(artists.getOrNull(i))
                                .setAlbumTitle(albums.getOrNull(i)).build()).build()
                    }
                    if (items.isNotEmpty()) {
                        val count = player.mediaItemCount
                        val next = args.getBoolean("next")
                        val current = player.currentMediaItemIndex
                        val timeline = player.currentTimeline
                        val order = mutableListOf<Int>()
                        if (count > 0 && player.shuffleModeEnabled) {
                            var i = timeline.getFirstWindowIndex(true)
                            while (i != C.INDEX_UNSET && order.size < count) {
                                order.add(i)
                                i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
                            }
                        }
                        val insertion = if (next && count > 0 && !player.shuffleModeEnabled) current + 1 else count
                        player.addMediaItems(insertion, items)
                        lastPlaylist = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
                        if (player.shuffleModeEnabled && order.size == count) {
                            val at = if (next && count > 0) order.indexOf(current) + 1 else order.size
                            order.addAll(at, (count until count + items.size).toList())
                            player.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(order.toIntArray(), Random.nextLong()))
                        }
                        if (count == 0) { player.prepare(); player.play() }
                    }
                    return com.google.common.util.concurrent.Futures.immediateFuture(
                        androidx.media3.session.SessionResult(androidx.media3.session.SessionResult.RESULT_SUCCESS))
                }
            }).setSessionActivity(activity).build()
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
