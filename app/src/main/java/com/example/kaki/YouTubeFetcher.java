package com.example.kaki;

import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class YouTubeFetcher {

    private static final String TAG = "YouTubeFetcher";

    private static final String[] BASE_URLS = {
            "https://pipedapi.mha.fi/",
            "https://pipedapi.esmailelbob.xyz/",
            "https://pipedapi.r4fo.com/",
            "https://pipedapi.adminforge.de/",
            "https://piped.lunar.icu/"
    };

    private final OkHttpClient client = new OkHttpClient();

    public interface YouTubeCallback {
        void onResult(List<MusicModel> results);
        void onError(String message);
    }

    public void search(String query, YouTubeCallback callback) {
        fetchFromIndex(query, callback, 0);
    }

    private void fetchFromIndex(String query, YouTubeCallback callback, int index) {
        if (index >= BASE_URLS.length) {
            Log.w(TAG, "All mirrors failed. Falling back to HTML scraping.");
            scrapeYouTubeHtml(query, callback);
            return;
        }

        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
        String url = BASE_URLS[index] + "search?q=" + encoded + "&filter=videos&page=1";

        Log.d(TAG, "Fetching YouTube results from: " + url);

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/117.0.0.0 Mobile Safari/537.36")
                .header("Accept", "application/json")
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                Log.w(TAG, "Mirror failed: " + BASE_URLS[index] + " → " + e.getMessage());
                fetchFromIndex(query, callback, index + 1);
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    Log.w(TAG, "HTTP " + response.code() + " from " + BASE_URLS[index]);
                    fetchFromIndex(query, callback, index + 1);
                    return;
                }

                String body = response.body().string();
                List<MusicModel> list = new ArrayList<>();

                try {
                    JSONArray items = null;
                    JSONObject root = null;

                    try {
                        root = new JSONObject(body);
                        items = root.optJSONArray("items");
                        if (items == null) {
                            JSONObject data = root.optJSONObject("data");
                            if (data != null) items = data.optJSONArray("items");
                        }
                    } catch (Exception ignored) {}

                    if (items == null) {
                        items = new JSONArray(body); // some mirrors just return a plain array
                    }

                    for (int i = 0; i < items.length(); i++) {
                        JSONObject obj = items.getJSONObject(i);
                        String type = obj.optString("type", "").toLowerCase();
                        if (!type.equals("video") && !type.equals("stream") && !type.equals("short"))
                            continue;

                        String title = obj.optString("title", "Unknown Title");
                        if (TextUtils.isEmpty(title)) continue;

                        String videoUrl = obj.optString("url", "");
                        if (!videoUrl.startsWith("http")) {
                            if (videoUrl.startsWith("/watch?v="))
                                videoUrl = "https://www.youtube.com" + videoUrl;
                            else
                                videoUrl = "https://www.youtube.com/watch?v=" + videoUrl.replace("/watch?v=", "");
                        }

                        String artist = obj.optString("uploaderName", "YouTube");

                        // Try thumbnailUrl first, fallback to array
                        String thumbnail = obj.optString("thumbnailUrl", null);
                        if (thumbnail == null) {
                            JSONArray thumbs = obj.optJSONArray("thumbnail");
                            if (thumbs != null && thumbs.length() > 0) {
                                thumbnail = thumbs.getJSONObject(0).optString("url", null);
                            }
                        }

                        MusicModel model = new MusicModel(title, artist, videoUrl);
                        model.setYoutubeThumbnailUrl(thumbnail);
                        model.setThumbnailPath(thumbnail);
                        list.add(model);
                    }

                    Log.d(TAG, "Fetched " + list.size() + " videos from " + BASE_URLS[index]);
                    if (list.isEmpty()) {
                        fetchFromIndex(query, callback, index + 1);
                        return;
                    }

                    postMain(() -> callback.onResult(list));

                } catch (Exception e) {
                    Log.e(TAG, "JSON parse error: " + e.getMessage());
                    fetchFromIndex(query, callback, index + 1);
                }
            }
        });
    }

    private void scrapeYouTubeHtml(String query, YouTubeCallback callback) {
        String encoded = URLEncoder.encode(query, StandardCharsets.UTF_8);
        String url = "https://www.youtube.com/results?search_query=" + encoded;

        Log.d(TAG, "Fallback: scraping YouTube HTML for query: " + query);

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .build();

        client.newCall(request).enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException e) {
                postMain(() -> callback.onError("Network error: " + e.getMessage()));
            }

            @Override
            public void onResponse(Call call, Response response) throws IOException {
                if (!response.isSuccessful()) {
                    postMain(() -> callback.onError("HTTP " + response.code()));
                    return;
                }

                String html = response.body().string();
                List<MusicModel> list = new ArrayList<>();
                Set<String> seenIds = new HashSet<>();

                try {
                    String[] parts = html.split("\"videoId\":\"");
                    for (int i = 1; i < parts.length; i++) {
                        String id = parts[i].split("\"")[0];
                        if (id.length() < 8 || id.length() > 15 || seenIds.contains(id)) continue;
                        seenIds.add(id);

                        String snippet = parts[i];
                        String title = null;

                        String[] markers = {
                                "\"title\":{\"runs\":[{\"text\":\"",
                                "\"title\": {\"runs\":[{\"text\":\"",
                                "\"text\":\""
                        };

                        for (String marker : markers) {
                            int idx = snippet.indexOf(marker);
                            if (idx != -1) {
                                int start = idx + marker.length();
                                int end = snippet.indexOf("\"", start);
                                if (end > start) {
                                    title = snippet.substring(start, end);
                                    break;
                                }
                            }
                        }

                        if (title == null || title.isEmpty()) continue;
                        title = title.replace("\\u0026", "&")
                                .replace("\\\"", "\"")
                                .replace("\\n", " ")
                                .replaceAll("\\s+", " ")
                                .trim();

                        if (title.toLowerCase().contains("playlist")
                                || title.toLowerCase().contains("channel")
                                || title.equalsIgnoreCase("Shorts"))
                            continue;

                        String thumbUrl = "https://i.ytimg.com/vi/" + id + "/hqdefault.jpg";
                        MusicModel model = new MusicModel(title, "YouTube", "https://www.youtube.com/watch?v=" + id);
                        model.setYoutubeThumbnailUrl(thumbUrl);
                        model.setThumbnailPath(thumbUrl);
                        list.add(model);
                    }

                    if (list.isEmpty())
                        throw new Exception("No valid videos found in HTML scrape");

                    postMain(() -> callback.onResult(list));

                } catch (Exception e) {
                    postMain(() -> callback.onError("Fallback parse error: " + e.getMessage()));
                }
            }
        });
    }

    private void postMain(Runnable r) {
        new Handler(Looper.getMainLooper()).post(r);
    }
}
