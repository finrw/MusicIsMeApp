package com.finrw.musicisme;

import android.content.ContentUris;
import android.net.Uri;
import android.provider.MediaStore;

class Song {
    long id;
    String title = "";
    String artist = "";
    long duration;
    boolean liked;

    Uri uri() {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
    }
}
