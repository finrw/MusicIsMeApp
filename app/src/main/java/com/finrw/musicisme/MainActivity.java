package com.finrw.musicisme;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

public class MainActivity extends Activity {

    private static final int BG = Color.parseColor("#0c1424");
    private static final int CARD = Color.parseColor("#151d30");
    private static final int ACCENT = Color.parseColor("#7c5cff");
    private static final int ACCENT_LIGHT = Color.parseColor("#b9a8ff");
    private static final int MUTED = Color.parseColor("#9aa6bd");
    private static final int REQ_PERMISSION = 7;

    private Db db;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int tab = 0; // 0 lagu, 1 disukai, 2 playlist
    private long openPlaylist = -1;
    private String openPlaylistName = "";
    private List<Song> shown = new ArrayList<>();
    private List<Db.Playlist> playlists = new ArrayList<>();
    private final Set<Long> selected = new LinkedHashSet<>();

    private boolean scanning;
    private long lastScan;
    private long lyricsSongId = -2;
    private long lastCurrentId = -2;
    private boolean dragging;

    private TextView statusText, tvTitle, tvArtist, tvTime, shuffleBtn, repeatBtn;
    private TextView lyricsInfo, lyricsDelete, lyricsText;
    private ScrollView lyricsScroll;
    private ImageButton playBtn;
    private SeekBar seek;
    private final TextView[] tabViews = new TextView[3];
    private LinearLayout subBar;
    private TextView backBtn, subTitle, newPlaylistBtn;
    private HorizontalScrollView actionScroll;
    private TextView countText, likeBtn, removeBtn;
    private ListView list;
    private SongAdapter songAdapter;
    private PlaylistAdapter playlistAdapter;

    // ---------- membangun tampilan ----------

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private TextView chip(String text, View.OnClickListener l) {
        TextView t = label(text, 14, Color.WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.parseColor("#30275a"));
        g.setCornerRadius(dp(10));
        t.setBackground(g);
        t.setOnClickListener(l);
        return t;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    private ImageButton iconButton(int res, String description, int size, View.OnClickListener l) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(res);
        b.setContentDescription(description);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setOnClickListener(l);
        b.setLayoutParams(lp(dp(size), dp(size), 0));
        return b;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(16));
        c.setBackground(g);
        return c;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        db = Db.get(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(12), dp(8), dp(12), 0);

        // judul + tombol pindai
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(label("Music Is Me", 20, Color.WHITE, true), lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        header.addView(chip("Pindai ulang", v -> startScan(true)));
        root.addView(header);
        statusText = label("", 12, MUTED, false);
        statusText.setPadding(0, dp(4), 0, dp(6));
        root.addView(statusText);

        // pemutar
        LinearLayout player = card();
        tvTitle = label("Belum ada lagu diputar", 16, Color.WHITE, true);
        tvTitle.setSingleLine(true);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvArtist = label("", 13, MUTED, false);
        tvArtist.setSingleLine(true);
        tvArtist.setEllipsize(TextUtils.TruncateAt.END);
        seek = new SeekBar(this);
        seek.getProgressDrawable().setTint(ACCENT);
        seek.getThumb().setTint(ACCENT);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) tvTime.setText(fmt(progress) + " / " + fmt(bar.getMax()));
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                if (PlayerService.instance != null) PlayerService.instance.seekTo(bar.getProgress());
            }
        });
        tvTime = label("0:00 / 0:00", 12, MUTED, false);
        tvTime.setGravity(Gravity.END);

        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        shuffleBtn = label("🔀", 22, Color.WHITE, false);
        shuffleBtn.setGravity(Gravity.CENTER);
        shuffleBtn.setOnClickListener(v -> {
            PlayerService.setShuffle(!PlayerService.shuffle);
            refreshPlayer();
        });
        repeatBtn = label("🔁", 22, Color.WHITE, false);
        repeatBtn.setGravity(Gravity.CENTER);
        repeatBtn.setOnClickListener(v -> {
            PlayerService.cycleRepeat();
            refreshPlayer();
        });
        playBtn = iconButton(android.R.drawable.ic_media_play, "Putar", 64, v -> {
            if (PlayerService.instance != null) PlayerService.instance.toggle();
            else if (!shown.isEmpty() && list.getAdapter() == songAdapter) PlayerService.play(this, shown, 0);
        });
        controls.addView(shuffleBtn, lp(0, dp(48), 1));
        controls.addView(iconButton(android.R.drawable.ic_media_previous, "Sebelumnya", 48, v -> {
            if (PlayerService.instance != null) PlayerService.instance.prev();
        }), lp(0, dp(48), 1));
        controls.addView(playBtn, lp(0, dp(64), 1));
        controls.addView(iconButton(android.R.drawable.ic_media_next, "Berikutnya", 48, v -> {
            if (PlayerService.instance != null) PlayerService.instance.next(true);
        }), lp(0, dp(48), 1));
        controls.addView(repeatBtn, lp(0, dp(48), 1));

        player.addView(tvTitle);
        player.addView(tvArtist);
        player.addView(seek);
        player.addView(tvTime);
        player.addView(controls);
        root.addView(player);

        // lirik otomatis di bawah pemutar
        LinearLayout lyricsCard = card();
        LinearLayout lyricsHead = new LinearLayout(this);
        lyricsHead.setGravity(Gravity.CENTER_VERTICAL);
        lyricsInfo = label("Lirik", 12, ACCENT_LIGHT, false);
        lyricsDelete = label("Lirik salah? Hapus", 12, MUTED, false);
        lyricsDelete.setVisibility(View.GONE);
        lyricsDelete.setOnClickListener(v -> {
            if (lyricsSongId >= 0) {
                db.deleteLyrics(lyricsSongId);
                showLyrics("Lirik dihapus.", "", false);
            }
        });
        lyricsHead.addView(lyricsInfo, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        lyricsHead.addView(lyricsDelete);
        lyricsText = label("", 15, Color.WHITE, false);
        lyricsText.setLineSpacing(0, 1.3f);
        lyricsScroll = new ScrollView(this);
        lyricsScroll.addView(lyricsText);
        lyricsCard.addView(lyricsHead);
        lyricsCard.addView(lyricsScroll, lp(ViewGroup.LayoutParams.MATCH_PARENT, dp(110), 0));
        LinearLayout.LayoutParams lyricsParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        lyricsParams.topMargin = dp(8);
        root.addView(lyricsCard, lyricsParams);

        // tab
        LinearLayout tabs = new LinearLayout(this);
        String[] names = {"Lagu", "Disukai", "Playlist"};
        for (int i = 0; i < 3; i++) {
            final int index = i;
            TextView t = label(names[i], 14, Color.WHITE, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(10), 0, dp(10));
            t.setOnClickListener(v -> {
                tab = index;
                openPlaylist = -1;
                refreshTabs();
            });
            tabViews[i] = t;
            tabs.addView(t, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        LinearLayout.LayoutParams tabParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        tabParams.topMargin = dp(8);
        root.addView(tabs, tabParams);

        // baris tambahan untuk tab playlist
        subBar = new LinearLayout(this);
        subBar.setGravity(Gravity.CENTER_VERTICAL);
        subBar.setPadding(0, dp(6), 0, dp(2));
        backBtn = chip("←", v -> {
            openPlaylist = -1;
            refreshTabs();
        });
        subTitle = label("", 15, Color.WHITE, true);
        subTitle.setPadding(dp(10), 0, 0, 0);
        newPlaylistBtn = chip("＋ Playlist baru", v -> askName("Playlist baru", name -> {
            db.createPlaylist(name);
            reload();
        }));
        subBar.addView(backBtn);
        subBar.addView(subTitle, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        subBar.addView(newPlaylistBtn);
        root.addView(subBar);

        // bilah aksi untuk lagu yang dicentang
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(6), 0, dp(2));
        countText = label("", 13, ACCENT_LIGHT, true);
        countText.setPadding(0, 0, dp(10), 0);
        likeBtn = chip("♥ Suka", v -> likeSelected());
        TextView addBtn = chip("＋ Playlist", v -> addSelectedToPlaylist());
        removeBtn = chip("Keluarkan", v -> {
            db.removeFromPlaylist(openPlaylist, selected);
            reload();
        });
        TextView allBtn = chip("Semua", v -> {
            for (Song s : shown) selected.add(s.id);
            songAdapter.notifyDataSetChanged();
            updateActionBar();
        });
        TextView clearBtn = chip("✕", v -> {
            selected.clear();
            songAdapter.notifyDataSetChanged();
            updateActionBar();
        });
        actions.addView(countText);
        actions.addView(likeBtn);
        actions.addView(spacer());
        actions.addView(addBtn);
        actions.addView(spacer());
        actions.addView(removeBtn);
        actions.addView(spacer());
        actions.addView(allBtn);
        actions.addView(spacer());
        actions.addView(clearBtn);
        actionScroll = new HorizontalScrollView(this);
        actionScroll.setHorizontalScrollBarEnabled(false);
        actionScroll.addView(actions);
        actionScroll.setVisibility(View.GONE);
        root.addView(actionScroll);

        // daftar
        list = new ListView(this);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        songAdapter = new SongAdapter();
        playlistAdapter = new PlaylistAdapter();
        list.setOnItemClickListener((parent, view, position, id) -> {
            if (list.getAdapter() == playlistAdapter) {
                Db.Playlist p = playlists.get(position);
                openPlaylist = p.id;
                openPlaylistName = p.name;
                refreshTabs();
            } else {
                PlayerService.play(this, shown, position);
            }
        });
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            if (list.getAdapter() != playlistAdapter) return false;
            final Db.Playlist p = playlists.get(position);
            new AlertDialog.Builder(this)
                    .setTitle(p.name)
                    .setItems(new CharSequence[]{"Hapus playlist ini"}, (d, which) -> new AlertDialog.Builder(this)
                            .setMessage("Hapus playlist \"" + p.name + "\"? Lagunya tidak ikut terhapus.")
                            .setPositiveButton("Hapus", (d2, w2) -> {
                                db.deletePlaylist(p.id);
                                reload();
                            })
                            .setNegativeButton("Batal", null)
                            .show())
                    .show();
            return true;
        });
        LinearLayout.LayoutParams listParams = lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        listParams.topMargin = dp(4);
        root.addView(list, listParams);

        setContentView(root);
        refreshTabs();

        if (hasAudioPermission()) startScan(false);
        else askPermissions();
    }

    private View spacer() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(6), 1));
        return v;
    }

    // ---------- izin dan pemindaian ----------

    private String audioPermission() {
        return Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPermission() {
        return checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermissions() {
        List<String> perms = new ArrayList<>();
        perms.add(audioPermission());
        if (Build.VERSION.SDK_INT >= 33) perms.add("android.permission.POST_NOTIFICATIONS");
        requestPermissions(perms.toArray(new String[0]), REQ_PERMISSION);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (hasAudioPermission()) startScan(false);
        else statusText.setText("Izin ditolak. Buka Pengaturan HP → Aplikasi → Music Is Me → Izin, lalu izinkan Musik dan audio.");
    }

    private void startScan(boolean byUser) {
        if (!hasAudioPermission()) {
            askPermissions();
            return;
        }
        if (scanning) return;
        scanning = true;
        statusText.setText("Memindai lagu…");
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            int n = db.scan(app);
            runOnUiThread(() -> {
                scanning = false;
                lastScan = System.currentTimeMillis();
                statusText.setText(n < 0 ? "Gagal membaca penyimpanan." : n + " lagu ditemukan (memori HP dan kartu memori).");
                reload();
            });
        }).start();
    }

    // ---------- tab dan daftar ----------

    private void refreshTabs() {
        for (int i = 0; i < 3; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(i == tab ? ACCENT : Color.TRANSPARENT);
            tabViews[i].setBackground(g);
            tabViews[i].setTextColor(i == tab ? Color.WHITE : MUTED);
        }
        boolean inPlaylistTab = tab == 2;
        boolean opened = inPlaylistTab && openPlaylist >= 0;
        subBar.setVisibility(inPlaylistTab ? View.VISIBLE : View.GONE);
        backBtn.setVisibility(opened ? View.VISIBLE : View.GONE);
        subTitle.setText(opened ? openPlaylistName : "");
        newPlaylistBtn.setVisibility(opened ? View.GONE : View.VISIBLE);
        reload();
    }

    private void reload() {
        selected.clear();
        if (tab == 2 && openPlaylist < 0) {
            playlists = db.playlists();
            if (list.getAdapter() != playlistAdapter) list.setAdapter(playlistAdapter);
            else playlistAdapter.notifyDataSetChanged();
        } else {
            if (tab == 0) shown = db.allSongs();
            else if (tab == 1) shown = db.likedSongs();
            else shown = db.playlistSongs(openPlaylist);
            if (list.getAdapter() != songAdapter) list.setAdapter(songAdapter);
            else songAdapter.notifyDataSetChanged();
        }
        updateActionBar();
    }

    private void updateActionBar() {
        boolean any = !selected.isEmpty() && list.getAdapter() == songAdapter;
        actionScroll.setVisibility(any ? View.VISIBLE : View.GONE);
        if (!any) return;
        countText.setText(selected.size() + " dipilih");
        likeBtn.setText(allSelectedLiked() ? "♡ Batal suka" : "♥ Suka");
        removeBtn.setVisibility(tab == 2 && openPlaylist >= 0 ? View.VISIBLE : View.GONE);
    }

    private boolean allSelectedLiked() {
        for (Song s : shown) {
            if (selected.contains(s.id) && !s.liked) return false;
        }
        return true;
    }

    private void likeSelected() {
        boolean like = !allSelectedLiked();
        db.setLiked(selected, like);
        Toast.makeText(this, like ? "Ditandai suka" : "Batal suka", Toast.LENGTH_SHORT).show();
        reload();
    }

    private void addSelectedToPlaylist() {
        final List<Db.Playlist> pls = db.playlists();
        CharSequence[] items = new CharSequence[pls.size() + 1];
        items[0] = "＋ Playlist baru…";
        for (int i = 0; i < pls.size(); i++) items[i + 1] = pls.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("Masukkan " + selected.size() + " lagu ke…")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        askName("Playlist baru", name -> addToPlaylist(db.createPlaylist(name), name));
                    } else {
                        addToPlaylist(pls.get(which - 1).id, pls.get(which - 1).name);
                    }
                })
                .show();
    }

    private void addToPlaylist(long playlistId, String name) {
        if (playlistId < 0) return;
        db.addToPlaylist(playlistId, selected);
        Toast.makeText(this, "Masuk ke " + name, Toast.LENGTH_SHORT).show();
        reload();
    }

    private void askName(String title, Consumer<String> onName) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setHint("Nama playlist");
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(input)
                .setPositiveButton("Simpan", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) onName.accept(name);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (tab == 2 && openPlaylist >= 0) {
            openPlaylist = -1;
            refreshTabs();
        } else {
            super.onBackPressed();
        }
    }

    // ---------- pemutar dan lirik ----------

    private static String fmt(long ms) {
        long total = ms / 1000;
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60);
    }

    private void refreshPlayer() {
        PlayerService s = PlayerService.instance;
        Song cur = s == null ? null : s.current();
        if (cur == null) {
            tvTitle.setText("Belum ada lagu diputar");
            tvArtist.setText("");
            playBtn.setImageResource(android.R.drawable.ic_media_play);
            seek.setMax(1);
            seek.setProgress(0);
            tvTime.setText("0:00 / 0:00");
        } else {
            tvTitle.setText(cur.title);
            tvArtist.setText(cur.artist.isEmpty() ? "Artis tidak diketahui" : cur.artist);
            playBtn.setImageResource(s.isPlaying() ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play);
            updateProgress();
            if (cur.id != lyricsSongId) loadLyrics(cur);
        }
        long curId = cur == null ? -1 : cur.id;
        if (curId != lastCurrentId) {
            lastCurrentId = curId;
            songAdapter.notifyDataSetChanged();
        }
        shuffleBtn.setAlpha(PlayerService.shuffle ? 1f : 0.35f);
        repeatBtn.setText(PlayerService.repeat == 2 ? "🔂" : "🔁");
        repeatBtn.setAlpha(PlayerService.repeat == 0 ? 0.35f : 1f);
    }

    private void updateProgress() {
        PlayerService s = PlayerService.instance;
        if (s == null || s.current() == null || dragging) return;
        int duration = Math.max(1, s.duration());
        int position = s.position();
        seek.setMax(duration);
        seek.setProgress(position);
        tvTime.setText(fmt(position) + " / " + fmt(duration));
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            updateProgress();
            handler.postDelayed(this, 500);
        }
    };

    private void showLyrics(String info, String text, boolean canDelete) {
        lyricsInfo.setText(info);
        lyricsText.setText(text);
        lyricsScroll.scrollTo(0, 0);
        lyricsDelete.setVisibility(canDelete ? View.VISIBLE : View.GONE);
    }

    private void loadLyrics(final Song song) {
        lyricsSongId = song.id;
        String saved = db.getLyrics(song.id);
        if (saved != null) {
            showLyrics("Lirik", saved, true);
            return;
        }
        showLyrics("Mencari lirik…", "", false);
        new Thread(() -> {
            String found = null;
            try {
                found = Lyrics.fetch(song);
            } catch (Exception e) {
                // tanpa internet atau gagal, dianggap belum ada
            }
            final String result = found;
            runOnUiThread(() -> {
                if (lyricsSongId != song.id) return;
                if (result != null) {
                    db.saveLyrics(song.id, result);
                    showLyrics("Lirik", result, true);
                } else {
                    showLyrics("Lirik tidak ditemukan (atau tidak ada internet).", "", false);
                }
            });
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        PlayerService.listener = this::refreshPlayer;
        refreshPlayer();
        handler.post(ticker);
        if (hasAudioPermission() && System.currentTimeMillis() - lastScan > 60000) startScan(false);
    }

    @Override
    protected void onPause() {
        super.onPause();
        PlayerService.listener = null;
        handler.removeCallbacks(ticker);
    }

    // ---------- adapter ----------

    private boolean isCurrent(Song s) {
        PlayerService p = PlayerService.instance;
        Song cur = p == null ? null : p.current();
        return cur != null && cur.id == s.id;
    }

    private static class Row {
        CheckBox box;
        TextView title;
        TextView sub;
        TextView heart;
    }

    private class SongAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shown.size();
        }

        @Override
        public Object getItem(int position) {
            return shown.get(position);
        }

        @Override
        public long getItemId(int position) {
            return shown.get(position).id;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            Row r;
            if (convert == null) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(0, dp(4), 0, dp(4));
                r = new Row();
                r.box = new CheckBox(MainActivity.this);
                r.box.setFocusable(false);
                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                r.title = label("", 15, Color.WHITE, false);
                r.title.setSingleLine(true);
                r.title.setEllipsize(TextUtils.TruncateAt.END);
                r.sub = label("", 12, MUTED, false);
                r.sub.setSingleLine(true);
                r.sub.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(r.title);
                col.addView(r.sub);
                r.heart = label("♥", 16, ACCENT, false);
                r.heart.setPadding(dp(8), 0, dp(8), 0);
                row.addView(r.box);
                row.addView(col, lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                row.addView(r.heart);
                row.setTag(r);
                convert = row;
            } else {
                r = (Row) convert.getTag();
            }
            final Song s = shown.get(position);
            r.title.setText(s.title);
            r.title.setTextColor(isCurrent(s) ? ACCENT_LIGHT : Color.WHITE);
            r.sub.setText((s.artist.isEmpty() ? "Artis tidak diketahui" : s.artist) + " · " + fmt(s.duration));
            r.heart.setVisibility(s.liked ? View.VISIBLE : View.GONE);
            r.box.setChecked(selected.contains(s.id));
            r.box.setOnClickListener(v -> {
                if (((CheckBox) v).isChecked()) selected.add(s.id);
                else selected.remove(s.id);
                updateActionBar();
            });
            return convert;
        }
    }

    private class PlaylistAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return playlists.size();
        }

        @Override
        public Object getItem(int position) {
            return playlists.get(position);
        }

        @Override
        public long getItemId(int position) {
            return playlists.get(position).id;
        }

        @Override
        public View getView(int position, View convert, ViewGroup parent) {
            LinearLayout col;
            if (convert == null) {
                col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(dp(4), dp(10), dp(4), dp(10));
                col.addView(label("", 16, Color.WHITE, true));
                col.addView(label("", 12, MUTED, false));
            } else {
                col = (LinearLayout) convert;
            }
            Db.Playlist p = playlists.get(position);
            ((TextView) col.getChildAt(0)).setText(p.name);
            ((TextView) col.getChildAt(1)).setText(p.count + " lagu · tahan lama untuk menghapus");
            return col;
        }
    }
}
