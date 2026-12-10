package uz.player.media;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.*;

public class VideoActivity extends Activity {
    private VideoView video;
    private int position;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (state != null) position = state.getInt("position");

        FrameLayout root = new FrameLayout(this);
        video = new VideoView(this);
        root.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        setContentView(root);

        MediaController controller = new MediaController(this);
        controller.setAnchorView(video);
        video.setMediaController(controller);
        video.setOnPreparedListener(p -> { video.seekTo(position); video.start(); });
        video.setOnCompletionListener(p -> finish());
        video.setVideoURI(getIntent().getData());
    }

    @Override protected void onPause() {
        position = video.getCurrentPosition();
        video.pause();
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("position", position);
    }
}
