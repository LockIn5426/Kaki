package com.example.kaki;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;

import java.io.File;
import java.util.ArrayList;

public class MusicAdapter extends RecyclerView.Adapter<MusicAdapter.MusicViewHolder> {

    private final Context context;
    private final ArrayList<MusicModel> musicList;
    private final OnItemClickListener listener;

    private final RequestManager glide;

    public interface OnItemClickListener {
        void onItemClick(MusicModel music);
    }

    public MusicAdapter(Context context, ArrayList<MusicModel> musicList, OnItemClickListener listener) {
        this.context = context.getApplicationContext();
        this.musicList = musicList;
        this.listener = listener;
        this.glide = Glide.with(this.context);

        setHasStableIds(true); // ensures RecyclerView reuses views
    }

    @Override
    public long getItemId(int position) {
        return musicList.get(position).getPath().hashCode(); // unique ID per song
    }


    @NonNull
    @Override
    public MusicViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_music, parent, false);
        return new MusicViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull MusicViewHolder holder, int position) {
        MusicModel music = musicList.get(position);
        holder.title.setText(music.getTitle());
        holder.artist.setText(music.getArtist());

        String thumbPath = music.getThumbnailPath();
        Object source = null;

        if (thumbPath != null && !thumbPath.isEmpty()) {
            File file = new File(thumbPath);
            if (file.exists()) {
                source = file;
            } else if (thumbPath.startsWith("http")) {
                source = thumbPath;
            }
        }

        if (source != null) {
            Glide.with(context)
                    .load(source)
                    .placeholder(R.drawable.ic_music_placeholder)
                    .error(R.drawable.ic_music_placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .into(holder.thumbnailImageView);
        } else {
            try {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                mmr.setDataSource(music.getPath());
                byte[] artBytes = mmr.getEmbeddedPicture();
                mmr.release();

                if (artBytes != null) {
                    Glide.with(context)
                            .asBitmap()
                            .load(artBytes)
                            .placeholder(R.drawable.ic_music_placeholder)
                            .into(holder.thumbnailImageView);
                } else {
                    holder.thumbnailImageView.setImageResource(R.drawable.ic_music_placeholder);
                }
            } catch (Exception e) {
                e.printStackTrace();
                holder.thumbnailImageView.setImageResource(R.drawable.ic_music_placeholder);
            }
        }

        holder.itemView.setOnClickListener(v -> {
            if (listener != null) listener.onItemClick(music);
        });
    }




    @Override
    public int getItemCount() {
        return musicList.size();
    }

    static class MusicViewHolder extends RecyclerView.ViewHolder {
        TextView title;
        TextView artist;
        ImageView thumbnailImageView;

        public MusicViewHolder(@NonNull View itemView) {
            super(itemView);
            title = itemView.findViewById(R.id.titleTextView);
            artist = itemView.findViewById(R.id.artistTextView);
            thumbnailImageView = itemView.findViewById(R.id.thumbnailImageView);
        }
    }
}
