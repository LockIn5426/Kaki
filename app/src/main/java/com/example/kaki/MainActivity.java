package com.example.kaki;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.Manifest;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.MediaMetadataRetriever;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.util.Pair;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.recyclerview.widget.ItemTouchHelper;
import android.app.AlertDialog;


import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.yausername.aria2c.Aria2c;
import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.YoutubeDLResponse;
import com.yausername.youtubedl_android.YoutubeDLException;
//import com.yausername.youtubedl_android.FFmpeg;

import io.reactivex.Completable;
import io.reactivex.Observable;
import io.reactivex.android.schedulers.AndroidSchedulers;
import io.reactivex.disposables.CompositeDisposable;
import io.reactivex.disposables.Disposable;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;


import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

import android.os.Handler;
import android.os.Looper;
import androidx.recyclerview.widget.DiffUtil;

import kotlin.jvm.functions.Function3;

import io.reactivex.exceptions.UndeliverableException;

import io.reactivex.observers.DisposableCompletableObserver;
import io.reactivex.plugins.RxJavaPlugins;
import io.reactivex.schedulers.Schedulers;
import kotlin.Unit;


public class MainActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private ArrayList<MusicModel> musicList = new ArrayList<>();
    private ArrayList<MusicModel> filteredList = new ArrayList<>();
    private MusicAdapter adapter;
    private final int REQUEST_PERMISSION = 123;

    private EditText searchEditText;
    private Button toggleButton;
    private boolean isLocalMode = true;

    private YouTubeFetcher youTubeFetcher;
    private android.text.TextWatcher currentTextWatcher = null;

    private boolean downloading = false;
    private final String processId = "MyDlProcess";
    private final CompositeDisposable compositeDisposable = new CompositeDisposable();

    private static final String CHANNEL_ID = "youtube_download_channel";
    private static final int NOTIFICATION_ID = 1001;
    private NotificationManager notificationManager;

    String videoTitle = "YouTube Song"; // fallback

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable filterRunnable;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);


        recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));

        searchEditText = findViewById(R.id.searchEditText);
        toggleButton = findViewById(R.id.toggleButton);

        adapter = new MusicAdapter(this, filteredList, music -> {
            if (isLocalMode) {
                if (MusicService.currentSongPath != null && MusicService.currentSongPath.equals(music.getPath())) {
                    Intent lyricsIntent = new Intent(MainActivity.this, LyricsActivity.class);
                    lyricsIntent.putExtra("title", music.getTitle());
                    lyricsIntent.putExtra("artist", music.getArtist());
                    startActivity(lyricsIntent);
                } else {
                    playSongExternally(music.getPath());
                    Intent lyricsIntent = new Intent(MainActivity.this, LyricsActivity.class);
                    lyricsIntent.putExtra("title", music.getTitle());
                    lyricsIntent.putExtra("artist", music.getArtist());
                    startActivity(lyricsIntent);
                }
            } else {
                downloadYouTubeAudio(music.getPath());
            }
        });

        // Swipe actions
        ItemTouchHelper.SimpleCallback simpleCallback = new ItemTouchHelper.SimpleCallback(0,
                ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                return false; // We don't support moving
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                int position = viewHolder.getAbsoluteAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;

                MusicModel music = filteredList.get(position);
                final String path = music.getPath();

                if (direction == ItemTouchHelper.LEFT) {
                    new AlertDialog.Builder(MainActivity.this)
                            .setTitle("Delete Song")
                            .setMessage("Are you sure you want to delete \"" + music.getTitle() + "\"?")
                            .setPositiveButton("Yes", (dialog, which) -> {
                                boolean deleted = false;
                                Uri mediaUri = null;

                                // Try to locate file in MediaStore
                                try (Cursor cursor = getContentResolver().query(
                                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                                        new String[]{MediaStore.Audio.Media._ID},
                                        MediaStore.Audio.Media.DATA + "=?",
                                        new String[]{path},
                                        null
                                )) {
                                    if (cursor != null && cursor.moveToFirst()) {
                                        long id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID));
                                        mediaUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
                                    }
                                } catch (Exception e) {
                                    Log.e("DeleteSong", "Error querying MediaStore", e);
                                }

                                try {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && mediaUri != null) {
                                        // Scoped storage delete with SAF fallback
                                        try {
                                            int rows = getContentResolver().delete(mediaUri, null, null);
                                            deleted = rows > 0;
                                            Log.d("DeleteSong", "MediaStore delete rows: " + rows);
                                        } catch (SecurityException se) {
                                            Log.w("DeleteSong", "Scoped delete requires user approval", se);
                                            PendingIntent pi = MediaStore.createDeleteRequest(
                                                    getContentResolver(),
                                                    java.util.Collections.singletonList(mediaUri)
                                            );
                                            try {
                                                startIntentSenderForResult(
                                                        pi.getIntentSender(), 2001,
                                                        null, 0, 0, 0
                                                );
                                                adapter.notifyItemChanged(position); // restore until user confirms
                                                return;
                                            } catch (Exception e) {
                                                Log.e("DeleteSong", "SAF launch failed", e);
                                            }
                                        }
                                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && mediaUri != null) {
                                        // Android 10 MediaStore delete
                                        int rows = getContentResolver().delete(mediaUri, null, null);
                                        deleted = rows > 0;
                                        Log.d("DeleteSong", "MediaStore delete rows: " + rows);
                                    } else {
                                        // Legacy delete (Android 9 and below)
                                        File file = new File(path);
                                        if (file.exists()) {
                                            deleted = file.delete();
                                            Log.d("DeleteSong", "File.delete() result: " + deleted);
                                        } else {
                                            Log.d("DeleteSong", "File not found, marking as deleted");
                                            deleted = true;
                                        }
                                    }
                                } catch (Exception e) {
                                    Log.e("DeleteSong", "Deletion error", e);
                                }

                                if (deleted) {
                                    musicList.removeIf(m -> m.getPath().equals(path));
                                    filteredList.removeIf(m -> m.getPath().equals(path));
                                    adapter.notifyDataSetChanged();
                                    Toast.makeText(MainActivity.this,
                                            "Deleted " + music.getTitle(),
                                            Toast.LENGTH_SHORT).show();
                                } else {
                                    adapter.notifyItemChanged(position);
                                    Toast.makeText(MainActivity.this,
                                            "Could not delete file (may be protected by Android)",
                                            Toast.LENGTH_LONG).show();
                                }
                            })
                            .setNegativeButton("No", (dialog, which) ->
                                    adapter.notifyItemChanged(position))
                            .setCancelable(false)
                            .show();

                } else if (direction == ItemTouchHelper.RIGHT) {
                    // Right swipe → clear cached lyrics
                    String safeName = (music.getTitle() + "_" + music.getArtist())
                            .replaceAll("[^a-zA-Z0-9]", "_");
                    File offlineFile = new File(getExternalFilesDir("lyrics_cache"), safeName + ".html");
                    if (offlineFile.exists()) {
                        offlineFile.delete();
                        Toast.makeText(MainActivity.this,
                                "Cleared stored lyrics for " + music.getTitle(),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(MainActivity.this,
                                "No stored lyrics found for " + music.getTitle(),
                                Toast.LENGTH_SHORT).show();
                    }
                    adapter.notifyItemChanged(position);
                }
            }


        };

        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(simpleCallback);
        itemTouchHelper.attachToRecyclerView(recyclerView);

        //Download notification
        notificationManager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "YouTube Downloads",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Shows download progress for YouTube songs");
            notificationManager.createNotificationChannel(channel);
        }


        recyclerView.setAdapter(adapter);
        youTubeFetcher = new YouTubeFetcher();

        toggleButton.setOnClickListener(v -> {
            isLocalMode = !isLocalMode;
            toggleButton.setText(isLocalMode ? "Local" : "YouTube");

            searchEditText.setText(""); // clear search bar
            setupSearchBehavior();      // set proper listeners

            filteredList.clear();
            if (isLocalMode) {
                // Local mode: show all local songs by default
                filteredList.addAll(musicList);
            }
            // else YouTube mode: leave filteredList empty until user searches

            adapter.notifyDataSetChanged();
        });



        setupSearchBehavior();
        checkPermissionsAndLoadMusic();

    }

    private void setupSearchBehavior() {
        if (currentTextWatcher != null) {
            searchEditText.removeTextChangedListener(currentTextWatcher);
            currentTextWatcher = null;
        }
        searchEditText.setOnEditorActionListener(null);

        if (isLocalMode) {
            currentTextWatcher = new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filterSongs(s.toString()); }
                @Override public void afterTextChanged(android.text.Editable s) {}
            };
            searchEditText.addTextChangedListener(currentTextWatcher);
        } else {
            searchEditText.setOnEditorActionListener((v, actionId, event) -> {
                boolean enterPressed = (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN);
                if (actionId == EditorInfo.IME_ACTION_SEARCH || enterPressed) {
                    String query = searchEditText.getText().toString().trim();
                    if (!query.isEmpty()) {
                        Log.d("Search", "Triggered YouTube search for: " + query);
                        filterSongs(query);
                    } else {
                        filteredList.clear();
                        adapter.notifyDataSetChanged();
                    }
                    return true;
                }
                return false;
            });
        }
    }

    private void updateFilteredList(List<MusicModel> newList) {
        // Preload thumbnails to memory cache to avoid lag when scrolling/searching
        for (MusicModel music : newList) {
            String thumbPath = music.getThumbnailPath();
            if (thumbPath != null && !thumbPath.isEmpty()) {
                File file = new File(thumbPath);
                if (file.exists()) {
                    Glide.with(getApplicationContext())
                            .load(file)
                            .diskCacheStrategy(DiskCacheStrategy.ALL)
                            .preload();
                }
            }
        }

        DiffUtil.DiffResult diffResult = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() { return filteredList.size(); }

            @Override
            public int getNewListSize() { return newList.size(); }

            @Override
            public boolean areItemsTheSame(int oldItemPosition, int newItemPosition) {
                return filteredList.get(oldItemPosition).getPath()
                        .equals(newList.get(newItemPosition).getPath());
            }

            @Override
            public boolean areContentsTheSame(int oldItemPosition, int newItemPosition) {
                MusicModel oldItem = filteredList.get(oldItemPosition);
                MusicModel newItem = newList.get(newItemPosition);
                return TextUtils.equals(oldItem.getTitle(), newItem.getTitle()) &&
                        TextUtils.equals(oldItem.getArtist(), newItem.getArtist()) &&
                        TextUtils.equals(oldItem.getThumbnailPath(), newItem.getThumbnailPath());
            }
        });

        filteredList.clear();
        filteredList.addAll(newList);
        diffResult.dispatchUpdatesTo(adapter);
    }


    private void filterSongs(String query) {
        handler.removeCallbacks(filterRunnable);

        filterRunnable = () -> {
            if (isLocalMode) {
                String lowerQuery = query.toLowerCase().trim();
                List<MusicModel> newList = new ArrayList<>();

                if (lowerQuery.isEmpty()) {
                    newList.addAll(musicList);
                } else {
                    for (MusicModel music : musicList) {
                        String title = music.getTitle() != null ? music.getTitle().toLowerCase() : "";
                        String artist = music.getArtist() != null ? music.getArtist().toLowerCase() : "";
                        if (title.contains(lowerQuery) || artist.contains(lowerQuery)) {
                            newList.add(music);
                        }
                    }
                }

                // Only update if the result actually changed
                if (!newList.equals(filteredList)) {
                    updateFilteredList(newList);
                }

            } else {
                // YouTube search
                if (query.trim().isEmpty()) {
                    filteredList.clear();
                    adapter.notifyDataSetChanged();
                    return;
                }

                youTubeFetcher.search(query, new YouTubeFetcher.YouTubeCallback() {
                    @Override
                    public void onResult(List<MusicModel> results) {
                        runOnUiThread(() -> updateFilteredList(results));
                    }

                    @Override
                    public void onError(String message) {
                        Log.e("YouTubeSearch", "Error: " + message);
                    }
                });
            }
        };

        handler.postDelayed(filterRunnable, 200); // debounce typing slightly
    }



    private void playSongExternally(String path) {
        ArrayList<String> list = new ArrayList<>();
        for (MusicModel m : filteredList) list.add(m.getPath());
        int index = 0;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equals(path)) { index = i; break; }
        }

        Intent serviceIntent = new Intent(this, MusicService.class);
        serviceIntent.putStringArrayListExtra("trackList", list);
        serviceIntent.putExtra("currentIndex", index);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            startForegroundService(serviceIntent);
        else
            startService(serviceIntent);
    }

    private File getDownloadLocation() {
        File downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        File youtubeDLDir = new File(downloadsDir, "youtubedl-android");
        if (!youtubeDLDir.exists()) youtubeDLDir.mkdir();
        return youtubeDLDir;
    }



    private void downloadYouTubeAudio(String url) {
        if (downloading) {
            Toast.makeText(MainActivity.this, "Cannot start download. A download is already in progress", Toast.LENGTH_LONG).show();
            return;
        }

        downloading = true;

        // Show notification immediately when the user clicks
        showDownloadNotification("Preparing download...", 0);

        Disposable disposable = Observable.fromCallable(() -> {
                    // Step 1: Get title (this was blocking before)
                    String title;
                    try {
                        YoutubeDLRequest infoRequest = new YoutubeDLRequest(url);
                        infoRequest.addOption("--get-title");
                        title = YoutubeDL.getInstance().execute(infoRequest).getOut().trim();
                    } catch (Exception e) {
                        e.printStackTrace();
                        title = "Unknown Title";
                    }

                    final String finalTitle = title;

                    // ✅ Update notification with actual title right away
                    runOnUiThread(() -> showDownloadNotification("Downloading: " + finalTitle, 0));
                    videoTitle = title;

                    File youtubeDLDir = getDownloadLocation();

                    // Step 2: Create download request
                    YoutubeDLRequest request = new YoutubeDLRequest(url);
                    request.addOption("-x"); // extract audio
                    request.addOption("--audio-format", "mp3");
                    request.addOption("--audio-quality", "0");
                    request.addOption("--embed-thumbnail");
                    request.addOption("--add-metadata");
                    request.addOption("--ffmpeg-location", getApplicationContext().getFilesDir().getAbsolutePath());
                    request.addOption("-o", youtubeDLDir + "/%(title)s.%(ext)s");
                    request.addOption("--downloader", "native");
                    request.addOption("--add-header", "User-Agent: Mozilla/5.0");
                    request.addOption("--add-header", "Referer: https://www.youtube.com");
                    request.addOption("-f", "bestaudio[ext=m4a]/best");
                    request.addOption("--extractor-args", "youtube:player_client=android");
                    request.addOption("--newline");

                    // Step 3: Execute yt-dlp with callback
                    YoutubeDLResponse response = YoutubeDL.getInstance().execute(request, processId, callback);
                    return new Pair<>(response, title);
                })
                .subscribeOn(Schedulers.io())
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(result -> {
                    YoutubeDLResponse response = result.first;
                    String title = result.second;

                    // (this call now happens much earlier)
                    // showDownloadNotification(title, 0);

                    File youtubeDLDir = getDownloadLocation();
                    File[] files = youtubeDLDir.listFiles((dir, name) -> name.toLowerCase().endsWith(".mp3"));
                    if (files != null && files.length > 0) {
                        File newestFile = files[0];
                        for (File f : files) {
                            if (f.lastModified() > newestFile.lastModified()) {
                                newestFile = f;
                            }
                        }

                        String finalTitle = newestFile.getName().replaceFirst("[.][^.]+$", "");
                        File finalFile = newestFile;

                        MediaScannerConnection.scanFile(
                                MainActivity.this,
                                new String[]{ finalFile.getAbsolutePath() },
                                null,
                                (path1, uri) -> runOnUiThread(() -> {
                                    try {
                                        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                                        mmr.setDataSource(finalFile.getAbsolutePath());
                                        byte[] art = mmr.getEmbeddedPicture();
                                        mmr.release();

                                        String thumbPath = null;
                                        if (art != null) {
                                            File cacheFile = new File(getCacheDir(), finalTitle + "_thumb.jpg");
                                            try (FileOutputStream fos = new FileOutputStream(cacheFile)) {
                                                fos.write(art);
                                                thumbPath = cacheFile.getAbsolutePath();
                                            }
                                        }

                                        MusicModel newMusic = new MusicModel(finalTitle, "YouTube", finalFile.getAbsolutePath(), thumbPath);
                                        musicList.add(newMusic);
                                        filteredList.add(newMusic);
                                        adapter.notifyItemInserted(filteredList.size() - 1);

                                        Toast.makeText(MainActivity.this, "Download complete and added to library!", Toast.LENGTH_SHORT).show();
                                    } catch (Exception e2) {
                                        e2.printStackTrace();
                                        Toast.makeText(MainActivity.this, "Download added (no thumbnail)", Toast.LENGTH_SHORT).show();
                                    } finally {
                                        downloading = false;
                                        notificationManager.cancel(NOTIFICATION_ID);
                                    }
                                })
                        );

                    } else {
                        Toast.makeText(MainActivity.this, "Download complete but file not found.", Toast.LENGTH_LONG).show();
                        downloading = false;
                        notificationManager.cancel(NOTIFICATION_ID);
                    }

                }, e -> {
                    downloading = false;
                    notificationManager.cancel(NOTIFICATION_ID);
                    String message = e.getMessage();
                    if (message != null && message.contains("403")) {
                        message = "YouTube blocked this request. Try updating extractors or another video.";
                    }
                    Log.e("yt-dlp", "Download failed", e);
                    Toast.makeText(MainActivity.this, "Download failed: " + message, Toast.LENGTH_LONG).show();
                });

        compositeDisposable.add(disposable);
    }




    private void showDownloadNotification(String title, int progress) {
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Downloading: " + title)
                .setSmallIcon(R.drawable.ic_music_placeholder)
                .setProgress(100, progress, false)
                .setOngoing(progress < 100)
                .setOnlyAlertOnce(true);

        notificationManager.notify(NOTIFICATION_ID, builder.build());
    }


    Function3<Float, Long, String, Unit> callback = new Function3<Float, Long, String, Unit>() {
        private long lastUpdateTime = 0;

        @Override
        public Unit invoke(Float progress, Long o2, String line) {
            long now = System.currentTimeMillis();

            // Update UI only once per second to avoid UI lag
            if (now - lastUpdateTime > 1000 && progress != null && progress >= 0) {
                lastUpdateTime = now;
                int percent = Math.round(progress);

                // Offload UI work safely
                runOnUiThread(() -> showDownloadNotification(videoTitle, percent));
            }

            return Unit.INSTANCE;
        }
    };








    private void checkPermissionsAndLoadMusic() {
        List<String> permissionsNeeded = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_AUDIO)
                    != PackageManager.PERMISSION_GRANTED)
                permissionsNeeded.add(Manifest.permission.READ_MEDIA_AUDIO);

            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED)
                permissionsNeeded.add(Manifest.permission.POST_NOTIFICATIONS);

            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK)
                    != PackageManager.PERMISSION_GRANTED)
                permissionsNeeded.add(Manifest.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK);

        } else {
            // Android 12 and below
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED)
                permissionsNeeded.add(Manifest.permission.READ_EXTERNAL_STORAGE);

            // Add WRITE permission for Android 9 and below (needed for delete)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ActivityCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            != PackageManager.PERMISSION_GRANTED) {
                permissionsNeeded.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
        }

        if (!permissionsNeeded.isEmpty()) {
            ActivityCompat.requestPermissions(this,
                    permissionsNeeded.toArray(new String[0]),
                    REQUEST_PERMISSION);
        } else {
            loadMusic();
        }
    }


    private void loadMusic() {
        String[] projection = {
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM_ID
        };

        String selection = MediaStore.Audio.Media.IS_MUSIC + "!= 0";
        Cursor cursor = getContentResolver().query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                MediaStore.Audio.Media.TITLE + " ASC"
        );

        if (cursor != null) {
            musicList.clear();

            while (cursor.moveToNext()) {
                String title = cursor.getString(0);
                String path = cursor.getString(1);
                String artist = cursor.getString(2);

                // ✅ Stable cache file name (based on path, not title only)
                String safeName = String.valueOf(path.hashCode());
                File cacheFile = new File(getCacheDir(), safeName + "_thumb.jpg");
                String thumbnailPath = cacheFile.getAbsolutePath();

                // ✅ Only generate thumbnail once (if cache doesn’t exist)
                if (!cacheFile.exists()) {
                    Completable.fromRunnable(() -> {
                                try {
                                    MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                                    mmr.setDataSource(path);
                                    byte[] art = mmr.getEmbeddedPicture();
                                    mmr.release();

                                    if (art != null) {
                                        try (FileOutputStream fos = new FileOutputStream(cacheFile)) {
                                            fos.write(art);
                                        }
                                    }
                                } catch (Exception e) {
                                    e.printStackTrace();
                                }
                            }).subscribeOn(Schedulers.io())
                            .subscribe();
                }

                // ✅ Always point to the cached thumbnail path
                musicList.add(new MusicModel(title, artist, path, cacheFile.exists() ? thumbnailPath : null));
            }

            cursor.close();
        }

        // ✅ Keep filtered list synced but don’t regenerate thumbnails anymore
        filteredList.clear();
        filteredList.addAll(musicList);
        adapter.notifyDataSetChanged();
    }




    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_PERMISSION) {
            boolean allGranted = true;
            for (int result : grantResults) {
                if (result != PackageManager.PERMISSION_GRANTED) {
                    allGranted = false;
                    break;
                }
            }

            if (allGranted) {
                loadMusic();
            } else {
                runOnUiThread(() ->
                        Toast.makeText(MainActivity.this, "All permissions are required for playback.", Toast.LENGTH_LONG).show());
            }
        }
    }
}
