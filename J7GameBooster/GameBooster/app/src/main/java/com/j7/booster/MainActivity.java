package com.j7.booster;

import android.app.*;
import android.app.ActivityManager.MemoryInfo;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    private TextView status;
    private SharedPreferences prefs;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("p", MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 60, 40, 40);
        status = new TextView(this);
        status.setTextSize(20);
        root.addView(status);
        button(root, "BOOST & PLAY", this::pickGame);
        button(root, "BOOST A GAME WEBSITE", this::pickSite);
        button(root, "Allow Do Not Disturb", () -> {
            if (Build.VERSION.SDK_INT >= 23)
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
        });
        button(root, "Allow brightness control", () -> {
            if (Build.VERSION.SDK_INT >= 23)
                startActivity(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        android.net.Uri.parse("package:" + getPackageName())));
        });
        setContentView(root);
    }

    private void button(LinearLayout root, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        root.addView(btn);
    }

    @Override protected void onResume() {
        super.onResume();
        restore();
        refresh();
    }

    private long freeMb() {
        MemoryInfo m = new MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(m);
        return m.availMem / 1048576;
    }

    private void refresh() {
        Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        float temp = bat == null ? 0 : bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
        status.setText("Free RAM: " + freeMb() + " MB\nBattery temp: " + temp + " °C"
                + (temp >= 40 ? "\nPhone is hot. Let it cool first." : ""));
    }

    private void pickGame() {
        PackageManager pm = getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> apps = pm.queryIntentActivities(main, 0);
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).loadLabel(pm).toString();
        new AlertDialog.Builder(this).setTitle("Choose a game")
                .setItems(names, (d, i) -> boost(apps.get(i).activityInfo.packageName))
                .show();
    }

    private void pickSite() {
        String[] items = {"bloxd.io", "deadshot.io", "Other website..."};
        new AlertDialog.Builder(this).setTitle("Choose a website")
                .setItems(items, (d, i) -> {
                    if (i < 2) playSite(items[i]);
                    else askSite();
                })
                .show();
    }

    private void askSite() {
        SharedPreferences web = getSharedPreferences("web", MODE_PRIVATE);
        EditText box = new EditText(this);
        box.setSingleLine(true);
        box.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        box.setHint("example.io");
        box.setText(web.getString("last", ""));
        new AlertDialog.Builder(this).setTitle("Game website").setView(box)
                .setPositiveButton("Boost & play", (d, i) -> {
                    String site = box.getText().toString().trim();
                    if (site.isEmpty()) return;
                    web.edit().putString("last", site).apply();
                    playSite(site);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void playSite(String site) {
        String url = "https://" + site.replaceFirst("(?i)^https?://", "");
        applyBoost(getPackageName());
        startActivity(new Intent(this, GameActivity.class).putExtra("url", url));
    }

    private void boost(String game) {
        applyBoost(game);
        Intent launch = getPackageManager().getLaunchIntentForPackage(game);
        if (launch != null) startActivity(launch);
    }

    private void applyBoost(String game) {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        long before = freeMb();
        for (ApplicationInfo a : getPackageManager().getInstalledApplications(0))
            if (!a.packageName.equals(game) && !a.packageName.equals(getPackageName()))
                am.killBackgroundProcesses(a.packageName);
        Toast.makeText(this, "Freed about " + Math.max(0, freeMb() - before) + " MB",
                Toast.LENGTH_SHORT).show();

        if (Build.VERSION.SDK_INT >= 23) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm.isNotificationPolicyAccessGranted()) {
                prefs.edit().putInt("dnd", nm.getCurrentInterruptionFilter()).apply();
                nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
            }
        }
        if (canWrite()) {
            ContentResolver cr = getContentResolver();
            prefs.edit()
                .putInt("mode", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 1))
                .putInt("bright", Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128))
                .apply();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, 200);
        }
    }

    private boolean canWrite() {
        return Build.VERSION.SDK_INT < 23 || Settings.System.canWrite(this);
    }

    private void restore() {
        if (Build.VERSION.SDK_INT >= 23 && prefs.contains("dnd")) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm.isNotificationPolicyAccessGranted())
                nm.setInterruptionFilter(prefs.getInt("dnd", 1));
        }
        if (prefs.contains("bright") && canWrite()) {
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, prefs.getInt("bright", 128));
            Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, prefs.getInt("mode", 1));
        }
        prefs.edit().clear().apply();
    }
}
