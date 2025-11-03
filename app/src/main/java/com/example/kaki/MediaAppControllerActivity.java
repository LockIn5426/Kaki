package com.example.kaki;

import android.os.Bundle;
import android.support.v4.media.session.MediaControllerCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;
import androidx.appcompat.app.AppCompatActivity;
import android.widget.Button;

public class MediaAppControllerActivity extends AppCompatActivity {

    private MediaControllerCompat mediaController;
    private Button playPauseButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_media_controller);

        playPauseButton = findViewById(R.id.playPauseButton);

        MediaSessionCompat.Token token = MediaControllerCompat.getMediaController(this).getSessionToken();
        try {
            mediaController = new MediaControllerCompat(this, token);
            MediaControllerCompat.setMediaController(this, mediaController);

            playPauseButton.setOnClickListener(v -> togglePlayPause());
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void togglePlayPause() {
        if (mediaController == null) return;
        PlaybackStateCompat state = mediaController.getPlaybackState();
        if (state == null) return;

        int currentState = state.getState();
        if (currentState == PlaybackStateCompat.STATE_PLAYING) {
            mediaController.getTransportControls().pause();
        } else {
            mediaController.getTransportControls().play();
        }
    }
}
