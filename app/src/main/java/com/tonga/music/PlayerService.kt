package com.tonga.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import org.json.JSONArray

class PlayerService : Service() {

    companion object {
        const val ACTION_SET_QUEUE = "com.tonga.music.action.SET_QUEUE"
        const val ACTION_PLAY = "com.tonga.music.action.PLAY"
        const val ACTION_PAUSE = "com.tonga.music.action.PAUSE"
        const val ACTION_NEXT = "com.tonga.music.action.NEXT"
        const val ACTION_PREV = "com.tonga.music.action.PREV"
        const val ACTION_STOP = "com.tonga.music.action.STOP"

        const val EXTRA_QUEUE = "extra_queue"
        const val EXTRA_INDEX = "extra_index"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ARTIST = "extra_artist"

        private const val CHANNEL_ID = "tonga_music_channel"
        private const val NOTIF_ID = 1001

        var isRunning = false
        var player: ExoPlayer? = null
        var mediaSession: MediaSession? = null
        var webCallback: ((String) -> Unit)? = null
    }

    private val queueItems = mutableListOf<MediaItem>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannel()
        ensurePlayer()
    }

    private fun ensurePlayer() {
        if (player != null) return

        val exo = ExoPlayer.Builder(this).build()

        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updateNotification()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateNotification()
                if (playbackState == Player.STATE_READY) {
                    val idx = exo.currentMediaItemIndex
                    webCallback?.invoke("onNativeTrackChanged($idx)")
                    startProgressUpdates()
                }
                if (playbackState == Player.STATE_ENDED) {
                    webCallback?.invoke("onNativeQueueEnded()")
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val idx = exo.currentMediaItemIndex
                webCallback?.invoke("onNativeTrackChanged($idx)")
            }

            override fun onPlayerError(error: PlaybackException) {
                webCallback?.invoke("onNativeTrackError()")
            }
        })

        player = exo

        mediaSession = MediaSession.Builder(this, exo).build()
    }

    private var progressThread: Thread? = null
    @Volatile private var progressRunning = false

    private fun startProgressUpdates() {
        if (progressRunning) return
        progressRunning = true
        progressThread = Thread {
            while (progressRunning) {
                try {
                    val exo = player ?: break
                    if (exo.isPlaying) {
                        val pos = exo.currentPosition
                        val dur = exo.duration.coerceAtLeast(0)
                        webCallback?.invoke("onNativeProgress($pos, $dur)")
                    }
                    Thread.sleep(500)
                } catch (_: Exception) { }
            }
        }.apply { start() }
    }

    private fun stopProgressUpdates() {
        progressRunning = false
        progressThread?.interrupt()
        progressThread = null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_SET_QUEUE -> {
                val queueJson = intent.getStringExtra(EXTRA_QUEUE)
                val index = intent.getIntExtra(EXTRA_INDEX, 0)
                if (!queueJson.isNullOrBlank()) {
                    loadQueueFromJson(queueJson, index)
                }
            }
            ACTION_PLAY -> {
                val url = intent.getStringExtra(EXTRA_URL)
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "TONGA MUSIC"
                val artist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
                startForeground(NOTIF_ID, buildNotification(title, artist, false))
                if (!url.isNullOrBlank()) {
                    ensurePlayer()
                    player?.setMediaItem(MediaItem.fromUri(url))
                    player?.prepare()
                    player?.play()
                }
                startProgressUpdates()
            }
            ACTION_PAUSE -> {
                player?.pause()
                updateNotification()
            }
            ACTION_NEXT -> {
                player?.seekToNextMediaItem()
            }
            ACTION_PREV -> {
                player?.seekToPreviousMediaItem()
            }
            ACTION_STOP -> {
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun loadQueueFromJson(json: String, startIndex: Int) {
        try {
            val arr = JSONArray(json)
            queueItems.clear()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val url = o.optString("url")
                val title = o.optString("title")
                val artist = o.optString("artist")
                if (url.isNotBlank()) {
                    val mi = MediaItem.Builder()
                        .setUri(url)
                        .setMediaMetadata(
                            androidx.media3.common.MediaMetadata.Builder()
                                .setTitle(title)
                                .setArtist(artist)
                                .build()
                        )
                        .build()
                    queueItems.add(mi)
                }
            }
            ensurePlayer()
            val exo = player ?: return
            exo.setMediaItems(queueItems, startIndex.coerceIn(0, (queueItems.size - 1).coerceAtLeast(0)), 0)
            exo.prepare()
            exo.play()
            val title = queueItems.getOrNull(startIndex)?.mediaMetadata?.title?.toString() ?: "TONGA MUSIC"
            val artist = queueItems.getOrNull(startIndex)?.mediaMetadata?.artist?.toString() ?: ""
            startForeground(NOTIF_ID, buildNotification(title, artist, true))
            startProgressUpdates()
        } catch (_: Exception) { }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "TONGA MUSIC",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Reproducción de música"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(title: String, artist: String, playing: Boolean): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(artist)
            .setSmallIcon(R.drawable.tonga_icon)
            .setContentIntent(pi)
            .setOngoing(true)

        mediaSession?.let {
            builder.setStyle(MediaStyleNotificationHelper.MediaStyle(it).setShowActionsInCompactView(0, 1, 2))
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setChannelId(CHANNEL_ID)
        }

        return builder.build()
    }

    private fun updateNotification() {
        val exo = player ?: return
        val idx = exo.currentMediaItemIndex
        val item = queueItems.getOrNull(idx)
        val title = item?.mediaMetadata?.title?.toString() ?: "TONGA MUSIC"
        val artist = item?.mediaMetadata?.artist?.toString() ?: ""
        val playing = exo.isPlaying
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(title, artist, playing))
    }

    override fun onDestroy() {
        super.onDestroy()
        stopProgressUpdates()
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        isRunning = false
        webCallback = null
    }
}
