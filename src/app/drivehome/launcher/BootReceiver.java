package app.drivehome.launcher;

import android.content.*;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        HomeActivity.seed(c);
        String a = String.valueOf(i.getAction());
        DriveService.start(c, a.equals(Intent.ACTION_MY_PACKAGE_REPLACED) ? null : a.contains("BOOT_COMPLETED") ? "boot" : "acc");
    }
}
