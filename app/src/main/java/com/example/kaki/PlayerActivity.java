package com.example.kaki;

import androidx.appcompat.app.AppCompatActivity;

import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageButton;
import android.widget.TextView;

import java.io.IOException;

public class PlayerActivity extends AppCompatActivity {

    TextView songTitle;
    ImageButton playPause;
    MediaPlayer mediaPlayer;
    boolean isPlaying = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_player);

        songTitle = findViewById(R.id.songTitle);
        playPause = findViewById(R.id.playPause);

        String title = getIntent().getStringExtra("title");
        String path = getIntent().getStringExtra("path");

        songTitle.setText(title);

        mediaPlayer = new MediaPlayer();
        try {
            mediaPlayer.setDataSource(this, Uri.parse(path));
            mediaPlayer.prepare();
        } catch (IOException e) {
            e.printStackTrace();
        }

        playPause.setOnClickListener(v -> {
            if (isPlaying) {
                mediaPlayer.pause();
                playPause.setImageResource(android.R.drawable.ic_media_play);
            } else {
                mediaPlayer.start();
                playPause.setImageResource(android.R.drawable.ic_media_pause);
            }
            isPlaying = !isPlaying;
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (mediaPlayer != null) {
            mediaPlayer.stop();
            mediaPlayer.release();
        }
    }
}
