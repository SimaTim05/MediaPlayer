package uz.player.media;

import android.app.*;
import android.content.*;
import android.media.*;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.*;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

public class MusicService extends Service {
    static final String PREV = "prev", TOGGLE = "toggle", NEXT = "next";

    class LocalBinder extends Binder { MusicService get() { return MusicService.this; } }

    private final IBinder binder = new LocalBinder();
    private final List<Track> queue = new ArrayList<>();
    private int index = -1;
    private int errors = 0;
    private MediaPlayer player;
    private boolean prepared;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focus;

    // Quloqchin uzilganda pauza
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    @Override public void onCreate() {
        super.onCreate();
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        if (Build.VERSION.SDK_INT >= 26) {
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setOnAudioFocusChangeListener(change -> { if (change < 0) pause(); })
                    .build();
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel("music", "Musiqa", NotificationManager.IMPORTANCE_LOW));
        }
        session = new MediaSession(this, "player");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onSkipToPrevious() { previous(); }
            @Override public void onSeekTo(long pos) { seek((int) pos); }
        });
        session.setActive(true);
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (PREV.equals(a)) previous();
        else if (NEXT.equals(a)) next();
        else if (TOGGLE.equals(a)) toggle();
        if (current() != null) show();
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    void play(List<Track> list, int position) {
        queue.clear();
        queue.addAll(list);
        errors = 0;
        start(position);
    }

    private void start(int position) {
        if (queue.isEmpty()) return;
        index = (position + queue.size()) % queue.size();
        release();
        player = new MediaPlayer();
        player.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
        player.setOnPreparedListener(p -> { prepared = true; errors = 0; resume(); });
        player.setOnCompletionListener(p -> next());
        player.setOnErrorListener((p, what, extra) -> { fail(); return true; });
        try {
            player.setDataSource(this, current().uri);
            player.prepareAsync();
            show();
        } catch (Exception e) {
            fail();
        }
    }

    private void fail() {
        Toast.makeText(this, "Faylni o'qib bo'lmadi", Toast.LENGTH_SHORT).show();
        prepared = false;
        // Hamma fayl buzuq bo'lsa, cheksiz aylanmasin
        if (++errors < queue.size()) new Handler(Looper.getMainLooper()).post(() -> start(index + 1));
    }

    Track current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }
    boolean isPlaying() { return prepared && player.isPlaying(); }
    int position() { return prepared ? player.getCurrentPosition() : 0; }
    int duration() { return prepared ? player.getDuration() : 0; }
    void seek(int ms) { if (prepared) { player.seekTo(ms); show(); } }
    void next() { start(index + 1); }
    void previous() { start(index - 1); }
    void toggle() { if (isPlaying()) pause(); else resume(); }

    void resume() {
        if (!prepared) return;
        int result = Build.VERSION.SDK_INT >= 26 ? audio.requestAudioFocus(focus)
                : audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        player.start();
        show();
    }

    void pause() {
        if (isPlaying()) { player.pause(); show(); }
    }

    private Notification.Action action(int icon, String name, int code) {
        PendingIntent pi = PendingIntent.getService(this, code,
                new Intent(this, MusicService.class).setAction(name), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(icon, name, pi).build();
    }

    private void show() {
        Track t = current();
        if (t == null) return;
        boolean playing = isPlaying();
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, t.info)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration()).build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        position(), 1f).build());

        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, "music") : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(t.title)
                .setContentText(t.info)
                .setContentIntent(PendingIntent.getActivity(this, 0,
                        new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                .addAction(action(android.R.drawable.ic_media_previous, PREV, 1))
                .addAction(action(playing ? android.R.drawable.ic_media_pause
                        : android.R.drawable.ic_media_play, TOGGLE, 2))
                .addAction(action(android.R.drawable.ic_media_next, NEXT, 3))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        try {
            startForeground(1, b.build());
        } catch (Exception ignored) {
            // Android 12+ fonda qayta ishga tushirishni cheklashi mumkin
        }
    }

    private void release() {
        prepared = false;
        if (player != null) { player.release(); player = null; }
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (!isPlaying()) stopSelf();
    }

    @Override public void onDestroy() {
        unregisterReceiver(noisy);
        release();
        session.release();
        super.onDestroy();
    }
}
