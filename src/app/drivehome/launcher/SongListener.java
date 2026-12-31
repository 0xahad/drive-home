package app.drivehome.launcher;

import android.content.*;
import android.media.AudioManager;
import android.media.session.*;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.view.KeyEvent;
import java.util.List;

/** Android only shares the current song with an app that holds notification access. Notifications themselves are never read. */
public class SongListener extends NotificationListenerService {
    static boolean allowed(Context c) {
        String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(c.getPackageName() + "/");
    }
    static MediaController current(Context c) {
        if (!allowed(c)) return null;
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(MEDIA_SESSION_SERVICE);
            List<MediaController> l = m.getActiveSessions(new ComponentName(c, SongListener.class));
            for (MediaController x : l) if (playing(x)) return x;
            for (MediaController x : l) if (x.getMetadata() != null) return x;
            return l.isEmpty() ? null : l.get(0);
        } catch (Exception e) { return null; }
    }
    static boolean playing(MediaController m) {
        return m != null && m.getPlaybackState() != null && m.getPlaybackState().getState() == PlaybackState.STATE_PLAYING;
    }
    static void key(Context c, int code) {
        AudioManager a = (AudioManager) c.getSystemService(AUDIO_SERVICE);
        long t = SystemClock.uptimeMillis();
        a.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0));
    }
}
