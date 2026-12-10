package uz.player.media;

import android.net.Uri;

class Track {
    final Uri uri;
    final String title;
    final String info;

    Track(Uri uri, String title, String info) {
        this.uri = uri;
        this.title = title;
        this.info = info;
    }
}
