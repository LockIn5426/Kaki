package com.example.kaki;

import androidx.appcompat.app.AppCompatActivity;
import android.annotation.SuppressLint;
import android.os.Bundle;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class LyricsActivity extends AppCompatActivity {

    private WebView webView;
    private ProgressBar progressBar;
    private ImageButton closeButton, targetButton;

    private String title, artist, queryUrl;
    private File offlineFile;

    private boolean selectionMode = false;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.lyrics_activity);

        webView = findViewById(R.id.webView);
        progressBar = findViewById(R.id.progressBar);
        closeButton = findViewById(R.id.closeButton);
        targetButton = findViewById(R.id.downloadButton);

        targetButton.setImageResource(R.drawable.ic_target);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowFileAccessFromFileURLs(true);
        settings.setAllowUniversalAccessFromFileURLs(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                progressBar.setVisibility(ProgressBar.GONE);
                queryUrl = url;
            }
        });

        closeButton.setOnClickListener(v -> finish());

        targetButton.setOnClickListener(v -> {
            if (!selectionMode) {
                enableMultiSelection();
            } else {
                saveCurrentSelection();
            }
        });

        title = getIntent().getStringExtra("title");
        artist = getIntent().getStringExtra("artist");
        if (title == null) title = "";
        if (artist == null) artist = "";

        String safeName = (title + "_" + artist).replaceAll("[^a-zA-Z0-9]", "_");
        offlineFile = new File(getExternalFilesDir("lyrics_cache"), safeName + ".html");

        if (offlineFile.exists()) {
            Toast.makeText(this, "Loaded offline lyrics", Toast.LENGTH_SHORT).show();
            webView.loadUrl("file://" + offlineFile.getAbsolutePath());

            // Add bottom padding only for offline lyrics
            webView.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    progressBar.setVisibility(ProgressBar.GONE);
                    queryUrl = url;

                    // Add extra whitespace at the bottom
                    webView.evaluateJavascript(
                            "var spacer = document.getElementById('bottom-spacer');" +
                                    "if(!spacer) {" +
                                    "  spacer = document.createElement('div');" +
                                    "  spacer.id = 'bottom-spacer';" +
                                    "  spacer.style.height = '150px';" + // adjust as needed
                                    "  document.body.appendChild(spacer);" +
                                    "}",
                            null
                    );
                }
            });

        } else {
            String query = (title + " " + artist + " lyrics").trim();
            new FetchLyricsTask().execute(query);
        }

    }

    @SuppressLint("SetJavaScriptEnabled")
    private void enableMultiSelection() {
        progressBar.setVisibility(ProgressBar.VISIBLE);

        String js = "(function() {" +
                "window.__selectedElements = window.__selectedElements || [];" +
                "var prevOutline = null;" +
                "function mouseOverHandler(e) {" +
                " e.stopPropagation();" +
                " if(prevOutline && !window.__selectedElements.includes(prevOutline)) prevOutline.style.outline='';" +
                " e.target.style.outline='2px solid red';" +
                " prevOutline=e.target;" +
                "}" +
                "function clickHandler(e) {" +
                " e.preventDefault(); e.stopPropagation();" +
                " if(!window.__selectedElements.includes(e.target)) {" +
                "    window.__selectedElements.push(e.target);" +
                "    e.target.style.outline='3px solid yellow';" +
                " }" +
                " return false;" +
                "}" +
                "document.body.addEventListener('mouseover', mouseOverHandler, true);" +
                "document.body.addEventListener('click', clickHandler, true);" +
                "return 'multi-selection enabled';" +
                "})();";

        webView.evaluateJavascript(js, result -> {
            progressBar.setVisibility(ProgressBar.GONE);
            selectionMode = true;
            Toast.makeText(LyricsActivity.this, "Tap lyrics to select multiple portions", Toast.LENGTH_SHORT).show();
            targetButton.setImageResource(R.drawable.ic_download);
        });
    }

    private void saveCurrentSelection() {
        progressBar.setVisibility(ProgressBar.VISIBLE);

        String js = "(function() {" +
                "var html='';" +
                "if(window.__selectedElements && window.__selectedElements.length>0) {" +
                "   window.__selectedElements.forEach(function(el){" +
                "       var clone = el.cloneNode(true);" + // clone element
                "       clone.style.outline='';" +       // remove yellow box only
                "       html += clone.outerHTML;" +
                "   });" +
                "} return html;" +
                "})();";

        webView.evaluateJavascript(js, html -> {
            try {
                if (html == null || html.equals("null") || html.trim().isEmpty()) {
                    Toast.makeText(LyricsActivity.this, "No elements selected", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (!offlineFile.getParentFile().exists())
                    offlineFile.getParentFile().mkdirs();

                try (FileOutputStream fos = new FileOutputStream(offlineFile, true)) {
                    String cleanHtml = html.replaceAll("^\"|\"$", "")
                            .replace("\\u003C", "<")
                            .replace("\\n", "\n")
                            .replace("\\\"", "\"");
                    fos.write(cleanHtml.getBytes());
                }

                Toast.makeText(LyricsActivity.this, "Selection saved offline", Toast.LENGTH_SHORT).show();
            } catch (IOException e) {
                e.printStackTrace();
                Toast.makeText(LyricsActivity.this, "Failed to save selection", Toast.LENGTH_SHORT).show();
            } finally {
                progressBar.setVisibility(ProgressBar.GONE);
            }
        });
    }


    private class FetchLyricsTask extends android.os.AsyncTask<String, Void, String> {
        @Override
        protected String doInBackground(String... queries) {
            String query = queries[0];
            return "https://www.google.com/search?q=" + query.replace(" ", "+");
        }

        @Override
        protected void onPostExecute(String url) {
            queryUrl = url;
            progressBar.setVisibility(ProgressBar.VISIBLE);
            webView.loadUrl(url);
        }
    }
}
