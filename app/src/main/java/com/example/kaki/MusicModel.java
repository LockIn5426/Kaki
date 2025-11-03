package com.example.kaki;

public class MusicModel {
    private String title;
    private String artist;
    private String path;
    private String thumbnailPath; // Local path or MediaStore URI
    private String youtubeThumbnailUrl; // Optional YouTube thumbnail

    public String getYoutubeThumbnailUrl() { return youtubeThumbnailUrl; }
    public void setYoutubeThumbnailUrl(String url) { this.youtubeThumbnailUrl = url; }

    // Local music constructor
    public MusicModel(String title, String artist, String path) {
        this.title = title;
        this.artist = artist;
        this.path = path;
        this.thumbnailPath = path; // <-- use mp3 file to read embedded cover
    }

    // MediaStore constructor
    public MusicModel(String title, String artist, String path, String thumbnailPath) {
        this.title = title;
        this.artist = artist;
        this.path = path;
        this.thumbnailPath = thumbnailPath;
    }

    public String getTitle() { return title; }
    public String getArtist() { return artist; }
    public String getPath() { return path; }
    public String getThumbnailPath() { return thumbnailPath; }
    public void setThumbnailPath(String thumbnailPath) { this.thumbnailPath = thumbnailPath; }
}
