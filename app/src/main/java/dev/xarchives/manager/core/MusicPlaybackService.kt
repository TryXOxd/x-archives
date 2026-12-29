package dev.xarchives.manager.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import dev.xarchives.manager.MainActivity
import dev.xarchives.manager.R

/**
 * Bridge connecting the active AudioPlayerController to the foreground MediaStyle notification service.
 */
object MusicServiceBridge {
    data class NowPlayingSnapshot(
        val title: String,
        val artist: String,
        val album: String,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val artwork: Bitmap?
    )

    var onPrev: (() -> Unit)? = null
    var onTogglePlay: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onStop: (() -> Unit)? = null
    var onSeekTo: ((Long) -> Unit)? = null
    var snapshotProvider: (() -> NowPlayingSnapshot?)? = null

    const val ACTION_UPDATE = "dev.xarchives.manager.music.UPDATE"
    const val ACTION_PREV = "dev.xarchives.manager.music.PREV"
    const val ACTION_TOGGLE = "dev.xarchives.manager.music.TOGGLE"
    const val ACTION_NEXT = "dev.xarchives.manager.music.NEXT"
    const val ACTION_STOP = "dev.xarchives.manager.music.STOP"
    const val EXTRA_OPEN_MUSIC = "open_music_player"

    fun syncNotification(context: Context) {
        val snap = snapshotProvider?.invoke()
        val intent = Intent(context.applicationContext, MusicPlaybackService::class.java).apply {
            action = if (snap == null) ACTION_STOP else ACTION_UPDATE
        }
        runCatching {
            if (snap == null) {
                context.applicationContext.stopService(intent)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.applicationContext.startForegroundService(intent)
            } else {
                context.applicationContext.startService(intent)
            }
        }
    }
}

/**
 * Foreground MediaStyle notification + MediaSession service so music playback is
 * visible and controllable from the Notification Shade, Lockscreen, and Bluetooth headsets.
 */
class MusicPlaybackService : Service() {

    private var mediaSession: MediaSession? = null

    companion object {
        private const val CHANNEL_ID = "xarchives_music_playback"
        private const val NOTIF_ID = 4201
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        mediaSession = MediaSession(this, "XArchivesMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { MusicServiceBridge.onTogglePlay?.invoke() }
                override fun onPause() { MusicServiceBridge.onTogglePlay?.invoke() }
                override fun onSkipToNext() { MusicServiceBridge.onNext?.invoke() }
                override fun onSkipToPrevious() { MusicServiceBridge.onPrev?.invoke() }
                override fun onStop() { MusicServiceBridge.onStop?.invoke() }
                override fun onSeekTo(pos: Long) { MusicServiceBridge.onSeekTo?.invoke(pos) }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            MusicServiceBridge.ACTION_PREV -> MusicServiceBridge.onPrev?.invoke()
            MusicServiceBridge.ACTION_TOGGLE -> MusicServiceBridge.onTogglePlay?.invoke()
            MusicServiceBridge.ACTION_NEXT -> MusicServiceBridge.onNext?.invoke()
            MusicServiceBridge.ACTION_STOP -> {
                MusicServiceBridge.onStop?.invoke()
                stopPlaybackForeground()
                return START_NOT_STICKY
            }
        }

        val snap = MusicServiceBridge.snapshotProvider?.invoke()
        if (snap == null) {
            stopPlaybackForeground()
            return START_NOT_STICKY
        }

        updateMediaSession(snap)
        val notif = buildNotification(snap)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIF_ID, notif)
        }
        return START_STICKY
    }

    private fun stopPlaybackForeground() {
        runCatching {
            stopForeground(STOP_FOREGROUND_REMOVE)
            val nm = getSystemService(NotificationManager::class.java)
            nm?.cancel(NOTIF_ID)
        }
        stopSelf()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Music Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows currently playing song with lockscreen & shade controls"
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(ch)
        }
    }

    private fun updateMediaSession(snap: MusicServiceBridge.NowPlayingSnapshot) {
        val session = mediaSession ?: return
        val metaBuilder = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, snap.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, snap.artist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, snap.album)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, snap.durationMs.coerceAtLeast(1L))
        if (snap.artwork != null) {
            metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, snap.artwork)
        }
        session.setMetadata(metaBuilder.build())

        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        val state = if (snap.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, snap.positionMs.coerceAtLeast(0L), if (snap.isPlaying) 1f else 0f)
                .build()
        )
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val i = Intent(this, MusicPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildNotification(snap: MusicServiceBridge.NowPlayingSnapshot): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MusicServiceBridge.EXTRA_OPEN_MUSIC, true)
        }
        val contentPi = PendingIntent.getActivity(
            this,
            100,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevAction = Notification.Action.Builder(
            android.R.drawable.ic_media_previous,
            "Previous",
            actionPendingIntent(MusicServiceBridge.ACTION_PREV, 1)
        ).build()
        val playPauseAction = Notification.Action.Builder(
            if (snap.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
            if (snap.isPlaying) "Pause" else "Play",
            actionPendingIntent(MusicServiceBridge.ACTION_TOGGLE, 2)
        ).build()
        val nextAction = Notification.Action.Builder(
            android.R.drawable.ic_media_next,
            "Next",
            actionPendingIntent(MusicServiceBridge.ACTION_NEXT, 3)
        ).build()
        val closeAction = Notification.Action.Builder(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Close",
            actionPendingIntent(MusicServiceBridge.ACTION_STOP, 4)
        ).build()

        val style = Notification.MediaStyle()
            .setMediaSession(mediaSession?.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(snap.title)
            .setContentText(snap.artist)
            .setSubText(snap.album)
            .setLargeIcon(snap.artwork)
            .setContentIntent(contentPi)
            .setOngoing(snap.isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .addAction(closeAction)
            .setStyle(style)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}
