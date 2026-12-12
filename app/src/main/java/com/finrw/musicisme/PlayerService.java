package com.finrw.musicisme;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// Pemutar musik yang berjalan di latar belakang (layanan foreground + notifikasi + layar kunci).
public class PlayerService extends Service {

    interface Listener {
        void onPlayerChanged();
    }

    static final String ACTION_PLAY_QUEUE = "com.finrw.musicisme.PLAY_QUEUE";
    static final String ACTION_TOGGLE = "com.finrw.musicisme.TOGGLE";
    static final String ACTION_NEXT = "com.finrw.musicisme.NEXT";
    static final String ACTION_PREV = "com.finrw.musicisme.PREV";
    private static final String CHANNEL = "musicisme_player";
    private static final int NOTIF_ID = 1;

    static Listener listener;
    static PlayerService instance;
    static boolean shuffle = false;
    static int repeat = 1; // 0 mati, 1 semua, 2 satu lagu

    private static List<Song> pendingQueue;
    private static int pendingIndex;

    private final List<Song> original = new ArrayList<>();
    private final List<Song> order = new ArrayList<>();
    private int pos = -1;
    private MediaPlayer mp;
    private boolean prepared;
    private boolean wantPlay;
    private boolean resumeOnFocus;
    private int errors;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private NotificationManager notifications;

    private final AudioAttributes attrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();

    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        @Override
        public void onAudioFocusChange(int change) {
            if (mp == null) return;
            if (change == AudioManager.AUDIOFOCUS_LOSS) {
                if (wantPlay) pause();
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                if (wantPlay && prepared) {
                    mp.pause();
                    wantPlay = false;
                    resumeOnFocus = true;
                    updateAll();
                }
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                mp.setVolume(0.2f, 0.2f);
            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                mp.setVolume(1f, 1f);
                if (resumeOnFocus && prepared) {
                    resumeOnFocus = false;
                    wantPlay = true;
                    mp.start();
                    updateAll();
                }
            }
        }
    };

    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (wantPlay) pause();
        }
    };

    // ---------- dipanggil dari layar ----------

    static void play(Context c, List<Song> list, int index) {
        pendingQueue = new ArrayList<>(list);
        pendingIndex = index;
        Intent i = new Intent(c, PlayerService.class).setAction(ACTION_PLAY_QUEUE);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    static void setShuffle(boolean on) {
        shuffle = on;
        if (instance != null) instance.reshuffle();
    }

    static void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        if (instance != null) instance.updateAll();
    }

    Song current() {
        return (pos >= 0 && pos < order.size()) ? order.get(pos) : null;
    }

    boolean isPlaying() {
        return wantPlay;
    }

    int position() {
        try {
            return (prepared && mp != null) ? mp.getCurrentPosition() : 0;
        } catch (IllegalStateException e) {
            return 0;
        }
    }

    int duration() {
        try {
            if (prepared && mp != null) return mp.getDuration();
        } catch (IllegalStateException e) {
            // abaikan
        }
        Song s = current();
        return s == null ? 0 : (int) s.duration;
    }

    void seekTo(int ms) {
        if (prepared && mp != null) {
            mp.seekTo(ms);
            updateAll();
        }
    }

    void toggle() {
        if (order.isEmpty()) return;
        if (wantPlay) {
            pause();
        } else if (!prepared) {
            wantPlay = true;
            playCurrent();
        } else {
            requestFocus();
            wantPlay = true;
            mp.start();
            updateAll();
        }
    }

    void next(boolean byUser) {
        if (order.isEmpty()) return;
        int n = pos + 1;
        if (n >= order.size()) {
            if (repeat == 1 || byUser) {
                n = 0;
                if (shuffle) Collections.shuffle(order);
            } else {
                finishQueue();
                return;
            }
        }
        pos = n;
        wantPlay = true;
        playCurrent();
    }

    void prev() {
        if (order.isEmpty()) return;
        if (prepared && position() > 3000) {
            mp.seekTo(0);
            updateAll();
            return;
        }
        pos = pos > 0 ? pos - 1 : order.size() - 1;
        wantPlay = true;
        playCurrent();
    }

    // ---------- siklus hidup layanan ----------

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        notifications = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "Pemutar musik", NotificationManager.IMPORTANCE_LOW);
            notifications.createNotificationChannel(ch);
        }
        session = new MediaSession(this, "MusicIsMe");
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                if (!wantPlay) toggle();
            }

            @Override
            public void onPause() {
                if (wantPlay) toggle();
            }

            @Override
            public void onSkipToNext() {
                next(true);
            }

            @Override
            public void onSkipToPrevious() {
                prev();
            }

            @Override
            public void onSeekTo(long p) {
                seekTo((int) p);
            }
        });
        session.setActive(true);
        try {
            registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        } catch (Exception e) {
            // tanpa pemutusan otomatis saat headset dicabut
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PLAY_QUEUE.equals(action)) {
            if (pendingQueue == null || pendingQueue.isEmpty() || pendingIndex >= pendingQueue.size()) {
                startForegroundSafe(buildNotification());
                stopSelf();
                return START_NOT_STICKY;
            }
            original.clear();
            original.addAll(pendingQueue);
            Song first = original.get(pendingIndex);
            pendingQueue = null;
            rebuildOrder(first);
            wantPlay = true;
            startForegroundSafe(buildNotification());
            playCurrent();
        } else if (ACTION_TOGGLE.equals(action)) {
            toggle();
        } else if (ACTION_NEXT.equals(action)) {
            next(true);
        } else if (ACTION_PREV.equals(action)) {
            prev();
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        instance = null;
        try {
            unregisterReceiver(noisy);
        } catch (Exception e) {
            // abaikan
        }
        if (mp != null) mp.release();
        mp = null;
        session.setActive(false);
        session.release();
        abandonFocus();
        if (listener != null) listener.onPlayerChanged();
        super.onDestroy();
    }

    // ---------- pemutaran ----------

    private void rebuildOrder(Song current) {
        order.clear();
        order.addAll(original);
        if (shuffle) {
            Collections.shuffle(order);
            if (current != null) {
                order.remove(current);
                order.add(0, current);
            }
        }
        pos = current == null ? 0 : Math.max(0, order.indexOf(current));
    }

    private void reshuffle() {
        if (order.isEmpty()) return;
        rebuildOrder(current());
        updateAll();
    }

    private void createPlayer() {
        mp = new MediaPlayer();
        mp.setAudioAttributes(attrs);
        mp.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
            @Override
            public void onPrepared(MediaPlayer m) {
                prepared = true;
                errors = 0;
                if (wantPlay) m.start();
                updateAll();
            }
        });
        mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
            @Override
            public void onCompletion(MediaPlayer m) {
                if (repeat == 2) {
                    m.seekTo(0);
                    m.start();
                } else {
                    next(false);
                }
            }
        });
        mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
            @Override
            public boolean onError(MediaPlayer m, int what, int extra) {
                prepared = false;
                errors++;
                if (errors >= order.size()) {
                    wantPlay = false;
                    updateAll();
                } else {
                    next(false);
                }
                return true;
            }
        });
    }

    private void playCurrent() {
        Song s = current();
        if (s == null) return;
        requestFocus();
        try {
            if (mp == null) createPlayer();
            mp.reset();
            prepared = false;
            mp.setDataSource(this, s.uri());
            mp.prepareAsync();
        } catch (Exception e) {
            errors++;
            if (errors < order.size()) next(false);
            else wantPlay = false;
        }
        updateAll();
    }

    private void pause() {
        wantPlay = false;
        resumeOnFocus = false;
        try {
            if (prepared && mp != null && mp.isPlaying()) mp.pause();
        } catch (IllegalStateException e) {
            // abaikan
        }
        abandonFocus();
        updateAll();
    }

    private void finishQueue() {
        wantPlay = false;
        prepared = false;
        if (mp != null) mp.reset();
        pos = 0;
        updateAll();
    }

    // ---------- fokus audio ----------

    private void requestFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusRequest == null) {
                focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs)
                        .setOnAudioFocusChangeListener(focusListener)
                        .build();
            }
            audioManager.requestAudioFocus(focusRequest);
        } else {
            audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
    }

    private void abandonFocus() {
        if (audioManager == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusRequest != null) audioManager.abandonAudioFocusRequest(focusRequest);
        } else {
            audioManager.abandonAudioFocus(focusListener);
        }
    }

    // ---------- notifikasi dan layar kunci ----------

    private void updateAll() {
        updateSession();
        Notification n = buildNotification();
        if (wantPlay) {
            startForegroundSafe(n);
        } else {
            stopForeground(false);
            if (current() != null) notifications.notify(NOTIF_ID, n);
        }
        if (listener != null) listener.onPlayerChanged();
    }

    private void startForegroundSafe(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            // abaikan
        }
    }

    private void updateSession() {
        Song s = current();
        if (s != null) {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration())
                    .build());
        }
        int state = wantPlay ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(state, position(), wantPlay ? 1f : 0f)
                .build());
    }

    private Notification.Action action(int icon, String title, String act, int requestCode) {
        PendingIntent pi = PendingIntent.getService(this, requestCode,
                new Intent(this, PlayerService.class).setAction(act),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), title, pi).build();
    }

    private Notification buildNotification() {
        Song s = current();
        String title = s == null ? "Music Is Me" : s.title;
        String text = (s == null || s.artist.isEmpty()) ? "Music Is Me" : s.artist;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        b.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(open)
                .setOngoing(wantPlay)
                .setVisibility(Notification.VISIBILITY_PUBLIC);
        b.addAction(action(android.R.drawable.ic_media_previous, "Sebelumnya", ACTION_PREV, 1));
        b.addAction(action(wantPlay ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play,
                wantPlay ? "Jeda" : "Putar", ACTION_TOGGLE, 2));
        b.addAction(action(android.R.drawable.ic_media_next, "Berikutnya", ACTION_NEXT, 3));
        b.setStyle(new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }
}
