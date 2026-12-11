package uz.player.media;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {
    // Ranglar: qora, yashil, oq
    private static final int BG = 0xFF050806;
    private static final int GREEN = 0xFF22C55E;
    private static final int MINT = 0xFF86EFAC;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int MUTED = 0xFFA7C4B5;
    private static final int ON_GREEN = 0xFF03140A;

    private static class Row {
        LinearLayout root;
        TextView icon, title, info;
    }

    private final List<Track> all = new ArrayList<>();
    private final List<Track> shown = new ArrayList<>();
    private ArrayAdapter<Track> adapter;
    private boolean videoTab = false;
    private TextView musicBtn, videoBtn, playBtn, empty, now, time;
    private EditText search;
    private SeekBar seek;
    private LinearLayout panel;
    private MusicService service;
    private boolean dragging;
    private Uri lastShown;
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
                if (!t.uri.equals(lastShown)) {
                    lastShown = t.uri;
                    adapter.notifyDataSetChanged();
                }
            }
            handler.postDelayed(this, 500);
        }
    };

    private static String clock(long ms) { return DateUtils.formatElapsedTime(ms / 1000); }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    // ---------- Glassmorphism yordamchilari ----------

    /** Shishasimon yarim shaffof sirt: yengil gradient + yupqa yorqin chegara. */
    private GradientDrawable glass(int radiusDp, boolean tinted) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                tinted ? new int[]{0x5522C55E, 0x1A22C55E} : new int[]{0x2BFFFFFF, 0x0DFFFFFF});
        g.setCornerRadius(dp(radiusDp));
        g.setStroke(dp(1), tinted ? 0x8086EFAC : 0x40FFFFFF);
        return g;
    }

    private GradientDrawable solid(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private GradientDrawable circleBg(int fill, boolean glassy) {
        GradientDrawable g = glassy
                ? new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x33FFFFFF, 0x0FFFFFFF})
                : new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (!glassy) g.setColor(fill);
        else g.setStroke(dp(1), 0x40FFFFFF);
        return g;
    }

    /** Orqa fondagi yumshoq yashil yorug'lik dog'i. */
    private View blob(int sizeDp, int gravity, int marginLeftDp, int marginTopDp, int marginRightDp, int marginBottomDp) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setGradientRadius(dp(sizeDp) / 2f);
        g.setColors(new int[]{0x8022C55E, 0x0022C55E});
        View v = new View(this);
        v.setBackground(g);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(sizeDp), dp(sizeDp), gravity);
        lp.setMargins(dp(marginLeftDp), dp(marginTopDp), dp(marginRightDp), dp(marginBottomDp));
        v.setLayoutParams(lp);
        return v;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.DEFAULT_BOLD);
        return tv;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private TextView pill(LinearLayout parent, String label, View.OnClickListener click) {
        TextView t = text(label, 16, WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        parent.addView(t, lp);
        return t;
    }

    private void styleTab(TextView t, boolean on) {
        t.setBackground(on ? solid(GREEN, 24) : glass(24, false));
        t.setTextColor(on ? ON_GREEN : WHITE);
    }

    private TextView circle(LinearLayout parent, String label, int sizeDp, boolean filled, View.OnClickListener click) {
        TextView t = text(label, filled ? 26 : 20, filled ? ON_GREEN : WHITE, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(circleBg(GREEN, !filled));
        t.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.setMargins(dp(12), 0, dp(12), 0);
        parent.addView(t, lp);
        return t;
    }

    // ---------- Ekran ----------

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        FrameLayout root = new FrameLayout(this);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{BG, 0xFF0A2A1B, BG}));
        root.addView(blob(420, Gravity.TOP | Gravity.RIGHT, 0, -100, -140, 0));
        root.addView(blob(360, Gravity.BOTTOM | Gravity.LEFT, -140, 0, 0, 80));

        LinearLayout col = column();
        col.setPadding(dp(16), dp(20), dp(16), dp(16));
        root.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        col.addView(text("Media Player", 28, WHITE, true));
        TextView sub = text("Musiqa va videolar", 14, MINT, false);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(sub);

        LinearLayout tabs = new LinearLayout(this);
        musicBtn = pill(tabs, "Musiqa", v -> switchTab(false));
        videoBtn = pill(tabs, "Video", v -> switchTab(true));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.setMargins(0, dp(16), 0, 0);
        col.addView(tabs, tp);

        search = new EditText(this);
        search.setHint("Qidirish...");
        search.setHintTextColor(0x99A7C4B5);
        search.setTextColor(WHITE);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setSingleLine(true);
        search.setBackground(glass(16, false));
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) { filter(); }
            public void afterTextChanged(Editable e) {}
        });
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.setMargins(0, dp(12), 0, dp(10));
        col.addView(search, sp);

        empty = text("", 16, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(16), dp(24), dp(16), dp(24));
        empty.setOnClickListener(v -> askPermission());
        col.addView(empty);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(dp(8));
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        adapter = new ArrayAdapter<Track>(this, 0, shown) {
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                Row r;
                if (convert == null) {
                    r = buildRow();
                    convert = r.root;
                    convert.setTag(r);
                } else {
                    r = (Row) convert.getTag();
                }
                Track t = shown.get(pos);
                boolean on = isCurrent(t);
                r.title.setText(t.title);
                r.info.setText(t.info);
                r.icon.setText(videoTab ? "▶" : "♪");
                r.icon.setTextColor(on ? ON_GREEN : MINT);
                r.icon.setBackground(circleBg(on ? GREEN : 0x3322C55E, false));
                r.root.setBackground(glass(18, on));
                return convert;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, pos, id) -> open(pos));
        col.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        panel = column();
        panel.setBackground(glass(28, false));
        panel.setPadding(dp(18), dp(16), dp(18), dp(14));
        now = text("", 17, WHITE, true);
        now.setSingleLine(true);
        now.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(now);
        seek = new SeekBar(this);
        seek.setProgressTintList(ColorStateList.valueOf(GREEN));
        seek.setThumbTintList(ColorStateList.valueOf(WHITE));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x40FFFFFF));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean user) {}
            public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (service != null) service.seek(s.getProgress());
            }
        });
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        kp.setMargins(0, dp(8), 0, 0);
        panel.addView(seek, kp);
        time = text("", 13, MUTED, false);
        time.setGravity(Gravity.CENTER);
        panel.addView(time);
        LinearLayout controls = new LinearLayout(this);
        controls.setGravity(Gravity.CENTER);
        circle(controls, "⏮", 52, false, v -> { if (service != null) service.previous(); });
        playBtn = circle(controls, "▶", 68, true, v -> { if (service != null) service.toggle(); });
        circle(controls, "⏭", 52, false, v -> { if (service != null) service.next(); });
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMargins(0, dp(10), 0, 0);
        panel.addView(controls, cp);
        panel.setVisibility(View.GONE);
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pp.setMargins(0, dp(10), 0, 0);
        col.addView(panel, pp);

        setContentView(root);
        bindService(new Intent(this, MusicService.class), connection, BIND_AUTO_CREATE);
        switchTab(false);
        askPermission();
    }

    private Row buildRow() {
        Row r = new Row();
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(14), dp(10));
        r.icon = text("♪", 20, MINT, true);
        r.icon.setGravity(Gravity.CENTER);
        row.addView(r.icon, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout texts = column();
        r.title = text("", 16, WHITE, true);
        r.title.setSingleLine(true);
        r.title.setEllipsize(TextUtils.TruncateAt.END);
        r.info = text("", 13, MUTED, false);
        texts.addView(r.title);
        texts.addView(r.info);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(14), 0, 0, 0);
        row.addView(texts, lp);
        r.root = row;
        return r;
    }

    private boolean isCurrent(Track t) {
        if (service == null || videoTab) return false;
        Track c = service.current();
        return c != null && c.uri.equals(t.uri);
    }

    // ---------- Ruxsatlar va ma'lumot ----------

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
        styleTab(musicBtn, !video);
        styleTab(videoBtn, video);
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
            startService(new Intent(this, MusicService.class));
            service.play(shown, position);
        }
    }
}
