package app.drivehome.launcher;

import android.app.Activity;
import android.content.*;
import android.content.pm.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

/** All installed apps. With a "slot" extra it chooses the app for a dock button instead of opening it. */
public class AppsActivity extends Activity {
    static final class App { String name, pkg, cls; Drawable icon; }
    private final List<App> apps = new ArrayList<>();
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String slot = getIntent().getStringExtra("slot");
        LinearLayout root = Ui.page(this, slot == null ? "Apps" : "nav".equals(slot) ? "Choose your maps app" : "music".equals(slot) ? "Choose your music app" : "Choose your phone app");
        GridView g = new GridView(this);
        g.setNumColumns(Ui.portrait(this) ? 4 : 6);
        g.setVerticalSpacing(Ui.px(this, 8));
        g.setSelector(Ui.round(this, 0x22FFFFFF, 18));
        g.setVerticalScrollBarEnabled(false);
        adapter = new BaseAdapter() {
            @Override public int getCount() { return apps.size(); }
            @Override public Object getItem(int i) { return apps.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup p) {
                LinearLayout l = (LinearLayout) v;
                if (l == null) {
                    l = Ui.box(AppsActivity.this, true);
                    l.setGravity(Gravity.CENTER);
                    Ui.pad(l, 6, 14, 6, 14);
                    l.addView(new ImageView(AppsActivity.this), Ui.lp(AppsActivity.this, 66, 66, 0, 0, 0, 0, 10));
                    TextView t = Ui.line(AppsActivity.this, "", 15, Ui.TEXT, false);
                    t.setGravity(Gravity.CENTER);
                    l.addView(t, Ui.lp(AppsActivity.this, -1, -2, 0, 0, 0, 0, 0));
                }
                ((ImageView) l.getChildAt(0)).setImageDrawable(apps.get(i).icon);
                ((TextView) l.getChildAt(1)).setText(apps.get(i).name);
                return l;
            }
        };
        g.setAdapter(adapter);
        g.setOnItemClickListener((p, v, i, id) -> {
            App a = apps.get(i);
            if (slot != null) {
                Ui.prefs(this).edit().putString("app_" + slot, a.pkg).apply();
                Ui.say(this, a.name + " is set. Hold the button to change it");
                finish();
            } else if (!Ui.open(this, new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(a.pkg, a.cls))) Ui.say(this, a.name + " didn't open");
        });
        g.setOnItemLongClickListener((p, v, i, id) -> Ui.open(this, new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + apps.get(i).pkg))));
        root.addView(g, Ui.lp(this, -1, 0, 1, 0, 0, 0, 0));
        final Handler h = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            final List<App> found = load();
            h.post(() -> { apps.addAll(found); adapter.notifyDataSetChanged(); });
        }, "apps").start();
    }

    private List<App> load() {
        PackageManager pm = getPackageManager();
        List<App> out = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            App a = new App();
            a.name = String.valueOf(r.loadLabel(pm));
            a.pkg = r.activityInfo.packageName;
            a.cls = r.activityInfo.name;
            try { a.icon = r.loadIcon(pm); } catch (Throwable e) { a.icon = pm.getDefaultActivityIcon(); }
            out.add(a);
        }
        Collections.sort(out, (x, y) -> x.name.compareToIgnoreCase(y.name));
        return out;
    }
}
