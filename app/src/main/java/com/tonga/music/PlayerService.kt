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

class PlayerService : Service() {

    companion object {
        const val ACTION_PLAY = "com.tonga.music.action.PLAY"
        const val ACTION_PAUSE = "com.tonga.music.action.PAUSE"
        const val ACTION_STOP = "com.tonga.music.action.STOP"
        const val EXTRA_URL = "extra_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_ARTIST = "extra_artist"
        const val EXTRA_THUMB = "extra_thumb"

        private const val CHANNEL_ID = "tonga_music_channel"
        private const val NOTIF_ID = 1001

        var isRunning = false
        var player: ExoPlayer? = null
        var webCallback: ((String) -> Unit)? = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        when (action) {
            ACTION_PLAY -> {
                val url = intent.getStringExtra(EXTRA_URL) ?: return START_NOT_STICKY
                val title = intent.getStringExtra(EXTRA_TITLE) ?: "TONGA MUSIC"
                val artist = intent.getStringExtra(EXTRA_ARTIST) ?: ""
                startForeground(NOTIF_ID, buildNotification(title, artist, false))
                playUrl(url, title, artist)
            }
            ACTION_PAUSE -> {
                player?.pause()
                updateNotification()
            }
            ACTION_STOP -> {
                stopSelf()
            }
        }
        return START_STICKY
    }

    private fun playUrl(url: String, title: String, artist: String) {
        if (player == null) {
            player = ExoPlayer.Builder(this).build().apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        updateNotification()
                    }
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        updateNotification()
                        if (playbackState == Player.STATE_ENDED) {
                            webCallback?.invoke("onNativeTrackEnded()")
                        }
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        webCallback?.invoke("onNativeTrackError()")
                    }
                })
            }
        }
        player?.let { exo ->
            exo.setMediaItem(MediaItem.fromUri(url))
            exo.prepare()
            exo.play()
        }
        updateNotification(title, artist, true)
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

        val playPauseIntent = Intent(this, PlayerService::class.java).apply {
            action = if (playing) ACTION_PAUSE else ACTION_PLAY
        }
        val playPausePi = PendingIntent.getService(
            this, 1, playPauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(artist)
            .setSmallIcon(R.drawable.tonga_icon)
            .setContentIntent(pi)
            .setOngoing(true)
            .addAction(0, if (playing) "Pausa" else "Play", playPausePi)
            .build()
    }

    private fun updateNotification() {
        val title = "TONGA MUSIC"
        val artist = ""
        val playing = player?.isPlaying == true
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(title, artist, playing))
    }

    private fun updateNotification(title: String, artist: String, playing: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_ID, buildNotification(title, artist, playing))
    }

    override fun onDestroy() {
        super.onDestroy()
        player?.release()
        player = null
        isRunning = false
        webCallback = null
    }
}
