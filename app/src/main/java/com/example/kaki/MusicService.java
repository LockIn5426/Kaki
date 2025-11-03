package com.example.kaki;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.PowerManager;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.media.session.MediaButtonReceiver;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class MusicService extends Service {

    private static final String CHANNEL_ID = "MUSIC_CHANNEL";
    private static final int NOTIFICATION_ID = 1;

    private MediaPlayer mediaPlayer;
    private MediaSessionCompat mediaSession;
    private Handler progressHandler = new Handler();
    private final List<String> playlist = new ArrayList<>();
    private int currentTrackIndex = 0;

    public static String currentSongPath = null;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        initMediaSession();

        // Start foreground immediately to satisfy Android 12+ timing requirements
        Notification initialNotification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Kaki Player")
                .setContentText("Service starting...")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setOnlyAlertOnce(true)
                .build();

        // Must call startForeground quickly after startForegroundService() — do it here.
        startForeground(NOTIFICATION_ID, initialNotification);
    }

    private void initMediaSession() {
        mediaSession = new MediaSessionCompat(this, "KakiPlayerSession");
        mediaSession.setCallback(new MediaSessionCompat.Callback() {
            @Override
            public void onPlay() {
                if (mediaPlayer != null && !mediaPlayer.isPlaying()) {
                    mediaPlayer.start();
                    updatePlaybackState(PlaybackStateCompat.STATE_PLAYING);
                    showNotification(true);
                }
            }

            @Override
            public void onPause() {
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    mediaPlayer.pause();
                    updatePlaybackState(PlaybackStateCompat.STATE_PAUSED);
                    showNotification(false);
                }
            }

            @Override
            public void onStop() {
                stopPlayback();
                stopSelf();
            }

            @Override
            public void onSkipToNext() {
                playNext();
            }

            @Override
            public void onSkipToPrevious() {
                playPrevious();
            }

            @Override
            public void onSeekTo(long pos) {
                if (mediaPlayer != null) {
                    mediaPlayer.seekTo((int) pos);
                    updatePlaybackState(mediaPlayer.isPlaying()
                            ? PlaybackStateCompat.STATE_PLAYING
                            : PlaybackStateCompat.STATE_PAUSED);
                }
            }
        });
        mediaSession.setActive(true);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // We already created the notification/channel and started foreground in onCreate()
        if (intent == null) return START_NOT_STICKY;

        ArrayList<String> allTracks = intent.getStringArrayListExtra("trackList");
        int index = intent.getIntExtra("currentIndex", -1);
        String singlePath = intent.getStringExtra("musicPath");

        if (allTracks != null && !allTracks.isEmpty()) {
            playlist.clear();
            playlist.addAll(allTracks);

            if (index >= 0 && index < playlist.size()) {
                currentTrackIndex = index;
                playMusic(new File(playlist.get(currentTrackIndex)));
            }
        } else if (singlePath != null) {
            playlist.clear();
            playlist.add(singlePath);
            currentTrackIndex = 0;
            playMusic(new File(singlePath));
        }

        return START_STICKY;
    }

    private void playMusic(File file) {
        try {
            if (currentSongPath != null &&
                    currentSongPath.equals(file.getAbsolutePath()) &&
                    mediaPlayer != null &&
                    mediaPlayer.isPlaying()) {
                return; // same song already playing
            }

            currentSongPath = file.getAbsolutePath();
            stopPlayback(); // releases any existing player

            mediaPlayer = new MediaPlayer();
            // keep CPU awake while playing so next track can start with screen off
            mediaPlayer.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            mediaPlayer.setDataSource(file.getAbsolutePath());

            mediaPlayer.setOnPreparedListener(mp -> {
                mp.start();
                updateMetadata(file.getName(), mp.getDuration());
                updatePlaybackState(PlaybackStateCompat.STATE_PLAYING);
                showNotification(true); // update existing foreground notification
                startProgressUpdates();
            });

            // Play next automatically (called by MediaPlayer internal thread)
            mediaPlayer.setOnCompletionListener(mp -> playNext());

            mediaPlayer.prepareAsync();

        } catch (IOException e) {
            e.printStackTrace();
            // Skip faulty track instead of stopping service
            playNext();
        }
    }

    private void playNext() {
        if (playlist.isEmpty()) return;
        currentTrackIndex = (currentTrackIndex + 1) % playlist.size();
        playMusic(new File(playlist.get(currentTrackIndex)));
    }

    private void playPrevious() {
        if (playlist.isEmpty()) return;
        currentTrackIndex = (currentTrackIndex - 1 + playlist.size()) % playlist.size();
        playMusic(new File(playlist.get(currentTrackIndex)));
    }

    private void updateMetadata(String title, int durationMs) {
        MediaMetadataCompat metadata = new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
                .build();
        mediaSession.setMetadata(metadata);
    }

    private void updatePlaybackState(int state) {
        long position = mediaPlayer != null ? mediaPlayer.getCurrentPosition() : 0;
        PlaybackStateCompat playbackState = new PlaybackStateCompat.Builder()
                .setActions(
                        PlaybackStateCompat.ACTION_PLAY |
                                PlaybackStateCompat.ACTION_PAUSE |
                                PlaybackStateCompat.ACTION_STOP |
                                PlaybackStateCompat.ACTION_PLAY_PAUSE |
                                PlaybackStateCompat.ACTION_SKIP_TO_NEXT |
                                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS |
                                PlaybackStateCompat.ACTION_SEEK_TO)
                .setState(state, position, 1.0f)
                .build();
        mediaSession.setPlaybackState(playbackState);
    }

    /**
     * Update the notification contents WITHOUT calling startForeground() again.
     * Calling startForeground multiple times after the OS disallows it leads to ForegroundServiceStartNotAllowedException.
     */
    private void showNotification(boolean isPlaying) {
        int icon = isPlaying ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play;
        String actionTitle = isPlaying ? "Pause" : "Play";

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Kaki Player")
                .setContentText(isPlaying ? "Playing..." : "Paused")
                .setSmallIcon(icon)
                .setStyle(new androidx.media.app.NotificationCompat.MediaStyle()
                        .setMediaSession(mediaSession.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .addAction(android.R.drawable.ic_media_previous, "Previous",
                        MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                                PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS))
                .addAction(icon, actionTitle,
                        MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                                isPlaying ? PlaybackStateCompat.ACTION_PAUSE : PlaybackStateCompat.ACTION_PLAY))
                .addAction(android.R.drawable.ic_media_next, "Next",
                        MediaButtonReceiver.buildMediaButtonPendingIntent(this,
                                PlaybackStateCompat.ACTION_SKIP_TO_NEXT))
                .setOngoing(isPlaying)
                .setOnlyAlertOnce(true)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC);

        // Update the already-started foreground service's notification (do NOT call startForeground again)
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NOTIFICATION_ID, builder.build());
        }
    }

    private void startProgressUpdates() {
        progressHandler.removeCallbacksAndMessages(null);
        progressHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (mediaPlayer != null && mediaPlayer.isPlaying()) {
                    updatePlaybackState(PlaybackStateCompat.STATE_PLAYING);
                    progressHandler.postDelayed(this, 1000);
                }
            }
        }, 1000);
    }

    private void stopPlayback() {
        if (mediaPlayer != null) {
            try {
                mediaPlayer.stop();
            } catch (Exception ignored) {}
            mediaPlayer.release();
            mediaPlayer = null;
        }
        // Keep service foreground state until you explicitly stop service, but remove notification if you want:
        // stopForeground(true); // only call this when stopping the service for good
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Music Playback",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        // fully stop and remove notification when service destroyed
        stopPlayback();
        stopForeground(true);
        if (mediaSession != null) mediaSession.release();
        progressHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
