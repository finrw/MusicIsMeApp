package com.finrw.musicisme;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

// Penyimpanan di dalam aplikasi: daftar lagu, Like, playlist, dan lirik.
// Data ini tidak ikut hilang saat data Chrome dibersihkan.
class Db extends SQLiteOpenHelper {

    static class Playlist {
        long id;
        String name;
        int count;
    }

    private static Db instance;

    static synchronized Db get(Context c) {
        if (instance == null) instance = new Db(c.getApplicationContext());
        return instance;
    }

    private Db(Context c) {
        super(c, "musicisme.db", null, 1);
    }

    @Override
    public void onCreate(SQLiteDatabase d) {
        d.execSQL("CREATE TABLE songs (id INTEGER PRIMARY KEY, title TEXT, artist TEXT, duration INTEGER, liked INTEGER DEFAULT 0, present INTEGER DEFAULT 1)");
        d.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT UNIQUE)");
        d.execSQL("CREATE TABLE playlist_songs (playlist_id INTEGER, song_id INTEGER, added INTEGER, PRIMARY KEY (playlist_id, song_id))");
        d.execSQL("CREATE TABLE lyrics (song_id INTEGER PRIMARY KEY, text TEXT)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase d, int oldVersion, int newVersion) {
    }

    // Memindai semua lagu di memori HP dan kartu memori lewat MediaStore.
    // Lagu yang hilang (misalnya kartu memori dicabut) hanya ditandai, Like dan playlistnya tetap aman.
    int scan(Context ctx) {
        String[] projection = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION};
        String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0 AND " + MediaStore.Audio.Media.DURATION + " >= 30000";
        Cursor c = ctx.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projection, selection, null, null);
        if (c == null) return -1;
        SQLiteDatabase d = getWritableDatabase();
        int count = 0;
        d.beginTransaction();
        try {
            d.execSQL("UPDATE songs SET present = 0");
            while (c.moveToNext()) {
                long id = c.getLong(0);
                String title = c.getString(1);
                String artist = c.getString(2);
                long duration = c.getLong(3);
                if (title == null || title.isEmpty()) title = "(tanpa judul)";
                if (artist == null || artist.equals("<unknown>")) artist = "";
                d.execSQL("INSERT OR IGNORE INTO songs (id, title, artist, duration) VALUES (?, ?, ?, ?)",
                        new Object[]{id, title, artist, duration});
                d.execSQL("UPDATE songs SET title = ?, artist = ?, duration = ?, present = 1 WHERE id = ?",
                        new Object[]{title, artist, duration, id});
                count++;
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
            c.close();
        }
        return count;
    }

    private List<Song> querySongs(String sql, String... args) {
        List<Song> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(sql, args);
        while (c.moveToNext()) {
            Song s = new Song();
            s.id = c.getLong(0);
            s.title = c.getString(1);
            s.artist = c.getString(2) == null ? "" : c.getString(2);
            s.duration = c.getLong(3);
            s.liked = c.getInt(4) == 1;
            out.add(s);
        }
        c.close();
        return out;
    }

    private static final String COLS = "SELECT id, title, artist, duration, liked FROM songs";

    List<Song> allSongs() {
        return querySongs(COLS + " WHERE present = 1 ORDER BY title COLLATE NOCASE");
    }

    List<Song> likedSongs() {
        return querySongs(COLS + " WHERE present = 1 AND liked = 1 ORDER BY title COLLATE NOCASE");
    }

    List<Song> playlistSongs(long playlistId) {
        return querySongs("SELECT s.id, s.title, s.artist, s.duration, s.liked FROM songs s "
                + "JOIN playlist_songs p ON p.song_id = s.id "
                + "WHERE s.present = 1 AND p.playlist_id = ? ORDER BY p.added", String.valueOf(playlistId));
    }

    void setLiked(Collection<Long> ids, boolean liked) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransaction();
        try {
            for (long id : ids) {
                d.execSQL("UPDATE songs SET liked = ? WHERE id = ?", new Object[]{liked ? 1 : 0, id});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    List<Playlist> playlists() {
        List<Playlist> out = new ArrayList<>();
        Cursor c = getReadableDatabase().rawQuery(
                "SELECT p.id, p.name, (SELECT COUNT(*) FROM playlist_songs ps JOIN songs s ON s.id = ps.song_id "
                        + "WHERE ps.playlist_id = p.id AND s.present = 1) FROM playlists p ORDER BY p.name COLLATE NOCASE", null);
        while (c.moveToNext()) {
            Playlist p = new Playlist();
            p.id = c.getLong(0);
            p.name = c.getString(1);
            p.count = c.getInt(2);
            out.add(p);
        }
        c.close();
        return out;
    }

    long createPlaylist(String name) {
        SQLiteDatabase d = getWritableDatabase();
        d.execSQL("INSERT OR IGNORE INTO playlists (name) VALUES (?)", new Object[]{name});
        long id = -1;
        Cursor c = d.rawQuery("SELECT id FROM playlists WHERE name = ?", new String[]{name});
        if (c.moveToFirst()) id = c.getLong(0);
        c.close();
        return id;
    }

    void addToPlaylist(long playlistId, Collection<Long> ids) {
        SQLiteDatabase d = getWritableDatabase();
        long t = System.currentTimeMillis();
        d.beginTransaction();
        try {
            for (long id : ids) {
                d.execSQL("INSERT OR IGNORE INTO playlist_songs (playlist_id, song_id, added) VALUES (?, ?, ?)",
                        new Object[]{playlistId, id, t++});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    void removeFromPlaylist(long playlistId, Collection<Long> ids) {
        SQLiteDatabase d = getWritableDatabase();
        d.beginTransaction();
        try {
            for (long id : ids) {
                d.execSQL("DELETE FROM playlist_songs WHERE playlist_id = ? AND song_id = ?", new Object[]{playlistId, id});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    void deletePlaylist(long playlistId) {
        SQLiteDatabase d = getWritableDatabase();
        d.execSQL("DELETE FROM playlist_songs WHERE playlist_id = ?", new Object[]{playlistId});
        d.execSQL("DELETE FROM playlists WHERE id = ?", new Object[]{playlistId});
    }

    String getLyrics(long songId) {
        Cursor c = getReadableDatabase().rawQuery("SELECT text FROM lyrics WHERE song_id = ?", new String[]{String.valueOf(songId)});
        String text = c.moveToFirst() ? c.getString(0) : null;
        c.close();
        return text;
    }

    void saveLyrics(long songId, String text) {
        getWritableDatabase().execSQL("INSERT OR REPLACE INTO lyrics (song_id, text) VALUES (?, ?)", new Object[]{songId, text});
    }

    void deleteLyrics(long songId) {
        getWritableDatabase().execSQL("DELETE FROM lyrics WHERE song_id = ?", new Object[]{songId});
    }
}
