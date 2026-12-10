package uz.player.media;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private final List<Track> all = new ArrayList<>();
    private final List<Track> shown = new ArrayList<>();
    private ArrayAdapter<Track> adapter;
    private boolean videoTab = false;
    private Button musicBtn, videoBtn, playBtn;
    private EditText search;
    private TextView empty, now, time;
    private SeekBar seek;
    private LinearLayout panel;
    private MusicService service;
    private boolean dragging;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            service = ((MusicService.LocalBinder) b).get();
        }
        @Override public void onServiceDisconnected(ComponentName n) { service = null; }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            Track t = service == null ? null : service.current();
            panel.setVisibility(t == null ? View.GONE : View.VISIBLE);
            if (t != null) {
                now.setText(t.title);
                seek.setMax(service.duration());
                if (!dragging) seek.setProgress(service.position());
                time.setText(clock(service.position()) + " / " + clock(service.duration()));
                playBtn.setText(service.isPlaying() ? "❚❚" : "▶");
            }
            handler.postDelayed(this, 500);
        }
    };

    private static String clock(long ms) { return DateUtils.formatElapsedTime(ms / 1000); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = column();
        root.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout tabs = new LinearLayout(this);
        musicBtn = button(tabs, "Musiqa", v -> switchTab(false));
        videoBtn = button(tabs, "Video", v -> switchTab(true));
        root.addView(tabs);

        search = new EditText(this);
        search.setHint("Qidirish...");
        search.setSingleLine(true);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable e) {}
        });
        root.addView(search);

        empty = new TextView(this);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(16), dp(24), dp(16), dp(24));
        empty.setOnClickListener(v -> askPermission());
        root.addView(empty);

        ListView list = new ListView(this);
        adapter = new ArrayAdapter<Track>(this, android.R.layout.simple_list_item_2, android.R.id.text1, shown) {
            @Override public View getView(int pos, View view, ViewGroup parent) {
                View row = super.getView(pos, view, parent);
                TextView title = row.findViewById(android.R.id.text1);
                title.setText(shown.get(pos).title);
                title.setSingleLine(true);
                ((TextView) row.findViewById(android.R.id.text2)).setText(shown.get(pos).info);
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> open(pos));
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));

        panel = column();
        now = new TextView(this);
        now.setSingleLine(true);
        panel.addView(now);
        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {}
            public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (service != null) service.seek(s.getProgress());
            }
        });
        panel.addView(seek);
        time = new TextView(this);
        time.setGravity(Gravity.CENTER);
        panel.addView(time);
        LinearLayout controls = new LinearLayout(this);
        button(controls, "⏮", v -> { if (service != null) service.previous(); });
        playBtn = button(controls, "▶", v -> { if (service != null) service.toggle(); });
        button(controls, "⏭", v -> { if (service != null) service.next(); });
        panel.addView(controls);
        panel.setVisibility(View.GONE);
        root.addView(panel);

        setContentView(root);
        bindService(new Intent(this, MusicService.class), connection, BIND_AUTO_CREATE);
        switchTab(false);
        askPermission();
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private Button button(LinearLayout parent, String text, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(click);
        parent.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }

    private String mediaPermission() {
        if (Build.VERSION.SDK_INT < 33) return Manifest.permission.READ_EXTERNAL_STORAGE;
        return videoTab ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_MEDIA_AUDIO;
    }

    private boolean allowed() {
        if (Build.VERSION.SDK_INT >= 34 && videoTab
                && checkSelfPermission("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
                == PackageManager.PERMISSION_GRANTED) return true;
        return checkSelfPermission(mediaPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private void askPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.READ_MEDIA_AUDIO,
                    Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else if (!allowed()) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { load(); }

    @Override protected void onResume() {
        super.onResume();
        load();
        handler.post(tick);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    @Override protected void onDestroy() {
        unbindService(connection);
        super.onDestroy();
    }

    private void switchTab(boolean video) {
        videoTab = video;
        musicBtn.setAlpha(video ? 0.5f : 1f);
        videoBtn.setAlpha(video ? 1f : 0.5f);
        load();
    }

    private void load() {
        all.clear();
        if (allowed()) {
            Uri base = videoTab ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] columns = {"_id", "_display_name", "duration"};
            try (Cursor c = getContentResolver().query(base, columns, null, null,
                    "_display_name COLLATE NOCASE")) {
                while (c != null && c.moveToNext()) {
                    String name = c.getString(1);
                    all.add(new Track(ContentUris.withAppendedId(base, c.getLong(0)),
                            name == null ? "Nomsiz" : name, clock(c.getLong(2))));
                }
            }
        }
        filter();
    }

    private void filter() {
        if (adapter == null) return;
        String q = search.getText().toString().toLowerCase(Locale.ROOT);
        shown.clear();
        for (Track t : all) if (t.title.toLowerCase(Locale.ROOT).contains(q)) shown.add(t);
        adapter.notifyDataSetChanged();
        empty.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(allowed() ? "Fayl topilmadi" : "Fayllarga ruxsat bering (shu yerni bosing)");
    }

    private void open(int position) {
        if (videoTab) {
            if (service != null) service.pause();
            startActivity(new Intent(this, VideoActivity.class).setData(shown.get(position).uri));
        } else if (service != null) {
            Intent i = new Intent(this, MusicService.class);
            startService(i);
            service.play(shown, position);
        }
    }
}
