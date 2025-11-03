package com.example.kaki;

import android.app.Application;
import android.util.Log;
import android.widget.Toast;

import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLException;
import com.yausername.aria2c.Aria2c;
import com.yausername.ffmpeg.FFmpeg;

public class App extends Application {

    @Override
    public void onCreate() {
        super.onCreate();

        try {
            YoutubeDL.getInstance().init(getApplicationContext());
            Aria2c.getInstance().init(getApplicationContext());
            FFmpeg.getInstance().init(getApplicationContext());

            Log.d("YouTubeDL", "✅ YouTubeDL initialized successfully");

            // Optional: update binaries *after* init completes
            new Thread(() -> {
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(getApplicationContext(), null);
                    Log.d("YouTubeDL", "✅ YouTubeDL binaries updated");
                } catch (Exception e) {
                    Log.w("YouTubeDL", "⚠️ Binary update failed", e);
                }
            }).start();

        } catch (YoutubeDLException e) {
            Log.e("YouTubeDL", "❌ YouTubeDL init failed", e);
            Toast.makeText(getApplicationContext(), "YouTubeDL init failed", Toast.LENGTH_LONG).show();
        }
    }
}
