package com.atelierreset.poubelles;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

/** Écran des réglages. Chaque modification est enregistrée et reprogrammée aussitôt. */
public class MainActivity extends Activity {

    private static final int[] INTERVALS = {15, 30, 45, 60};

    private SharedPreferences p;
    private TextView weekInfo, status;
    private Button timeBtn, stopBtn, soundBtn;
    private static final int REQ_SOUND = 7;
    private LinearLayout permBox;

    interface OnPick { void picked(int position); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Scheduler.prefs(this);
        setTitle("🗑️ Rappel Poubelles");

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(32));
        sv.addView(root);

        weekInfo = text(17, true);
        weekInfo.setPadding(0, 0, 0, dp(4));
        root.addView(weekInfo);

        root.addView(binSection("y", "🟡  Poubelle JAUNE (tri)",
                Scheduler.COLOR_YELLOW, 0xFF000000, 0xFFFFF8D0));
        root.addView(binSection("b", "🟣  Poubelle NOIRE (ordures ménagères)",
                Scheduler.COLOR_VIOLET, 0xFFFFFFFF, 0xFFF3E5F5));

        root.addView(header("⏰  Rappel"));
        timeBtn = new Button(this);
        timeBtn.setOnClickListener(v -> pickTime("r", 19));
        root.addView(timeBtn);

        root.addView(text(15, false, "Tant que tu n'as pas glissé vers la droite, ça resonne toutes les :"));
        Spinner interval = spinner(new String[]{"15 minutes", "30 minutes", "45 minutes", "1 heure"});
        int cur = p.getInt("interval", 30);
        for (int i = 0; i < INTERVALS.length; i++) if (INTERVALS[i] == cur) interval.setSelection(i);
        interval.setOnItemSelectedListener(listener(pos -> {
            if (INTERVALS[pos] != p.getInt("interval", 30)) {
                p.edit().putInt("interval", INTERVALS[pos]).apply();
                changed();
            }
        }));
        root.addView(interval);

        soundBtn = new Button(this);
        soundBtn.setOnClickListener(v -> pickSound());
        root.addView(soundBtn);

        stopBtn = new Button(this);
        stopBtn.setOnClickListener(v -> pickTime("s", 23));
        root.addView(stopBtn);

        status = text(16, true);
        status.setPadding(0, dp(16), 0, dp(8));
        root.addView(status);

        Button test = new Button(this);
        test.setText("🔔  Tester la sonnerie maintenant");
        test.setOnClickListener(v -> testRing());
        root.addView(test);

        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(permBox);

        setContentView(sv);

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Scheduler.ensureScheduled(this);
        refresh();
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        refresh();
    }

    // ------------------------------------------------------------ sections

    private View binSection(String k, String titleText, int strong, int strongText, int light) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(light);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(14), 0, 0);
        box.setLayoutParams(lp);

        TextView t = text(18, true, titleText);
        t.setBackgroundColor(strong);
        t.setTextColor(strongText);
        t.setPadding(dp(12), dp(10), dp(12), dp(10));
        box.addView(t);

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(12), dp(6), dp(12), dp(10));
        box.addView(inner);

        Switch sw = new Switch(this);
        sw.setText("Rappel activé");
        sw.setTextSize(16);
        sw.setChecked(p.getBoolean(k + "_on", false));
        sw.setOnCheckedChangeListener((v, checked) -> {
            p.edit().putBoolean(k + "_on", checked).apply();
            changed();
        });
        inner.addView(sw);

        inner.addView(text(15, false, "Jour de passage du camion :"));
        Spinner day = spinner(Scheduler.DAYS);
        day.setSelection(p.getInt(k + "_day", 0));
        day.setOnItemSelectedListener(listener(pos -> {
            if (pos != p.getInt(k + "_day", 0)) {
                p.edit().putInt(k + "_day", pos).apply();
                changed();
            }
        }));
        inner.addView(day);

        inner.addView(text(15, false, "Quelles semaines ?"));
        Spinner par = spinner(new String[]{"Toutes les semaines", "Semaines PAIRES", "Semaines IMPAIRES"});
        par.setSelection(p.getInt(k + "_par", 0));
        par.setOnItemSelectedListener(listener(pos -> {
            if (pos != p.getInt(k + "_par", 0)) {
                p.edit().putInt(k + "_par", pos).apply();
                changed();
            }
        }));
        inner.addView(par);
        return box;
    }

    private void changed() {
        Scheduler.scheduleNext(this);
        refresh();
    }

    private void refresh() {
        long now = System.currentTimeMillis();
        int w = Scheduler.isoWeek(now);
        weekInfo.setText("Cette semaine : semaine " + w + " (" + (w % 2 == 0 ? "PAIRE" : "IMPAIRE") + ")");
        timeBtn.setText("Heure du rappel, la veille du passage : " + hm("r", 19));
        stopBtn.setText("Ne plus resonner après : " + hm("s", 23));
        soundBtn.setText("🎵  Sonnerie : " + soundName());

        long t = p.getLong("next_time", 0);
        if (t > now) {
            status.setText("✅ Prochain rappel : " + Scheduler.formatDate(t)
                    + "\n     poubelle " + Scheduler.describe(p.getInt("next_mask", Scheduler.YELLOW))
                    + (p.getBoolean("next_repeat", false) ? " (relance)" : ""));
        } else {
            status.setText("Aucun rappel programmé : active au moins une poubelle.");
        }
        refreshPerms();
    }

    private void refreshPerms() {
        permBox.removeAllViews();
        boolean header = false;

        NotificationManager nm = getSystemService(NotificationManager.class);
        if (!nm.areNotificationsEnabled()) {
            header = addPermHeader(header);
            addPerm("Les notifications sont bloquées : sans elles, rien ne sonne.",
                    "Autoriser les notifications",
                    new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
        if (!Scheduler.canExact(this) && Build.VERSION.SDK_INT >= 31) {
            header = addPermHeader(header);
            addPerm("Les alarmes à l'heure exacte ne sont pas autorisées.",
                    "Autoriser les alarmes",
                    new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri()));
        }
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            header = addPermHeader(header);
            addPerm("L'écran clignotant ne peut pas s'afficher téléphone verrouillé.",
                    "Autoriser le plein écran",
                    new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri()));
        }
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            header = addPermHeader(header);
            addPerm("L'économie de batterie peut retarder ou bloquer le rappel.",
                    "Ne pas restreindre la batterie",
                    new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri()));
        }
        if (!header) {
            permBox.addView(text(14, false, "\n✅ Toutes les autorisations sont en place."));
        }
    }

    private boolean addPermHeader(boolean already) {
        if (!already) permBox.addView(header("⚠️  À régler une seule fois"));
        return true;
    }

    private void addPerm(String why, String btnText, Intent intent) {
        permBox.addView(text(15, false, why));
        Button bt = new Button(this);
        bt.setText(btnText);
        bt.setOnClickListener(v -> {
            try {
                startActivity(intent);
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()));
            }
        });
        permBox.addView(bt);
    }

    private void testRing() {
        int m = 0;
        if (p.getBoolean("y_on", false)) m |= Scheduler.YELLOW;
        if (p.getBoolean("b_on", false)) m |= Scheduler.BLACK;
        if (m == 0) m = Scheduler.YELLOW | Scheduler.BLACK;
        Scheduler.ring(this, m);
        startActivity(new Intent(this, AlarmActivity.class).putExtra("mask", m));
    }

    private void pickSound() {
        Uri cur = Scheduler.soundUri(this);
        if (cur == null) cur = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Sonnerie du rappel poubelles")
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI,
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, cur);
        try {
            startActivityForResult(i, REQ_SOUND);
        } catch (Exception e) {
            android.widget.Toast.makeText(this, "Pas de sélecteur de sonnerie sur ce téléphone",
                    android.widget.Toast.LENGTH_LONG).show();
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != REQ_SOUND || result != RESULT_OK || data == null) return;
        Uri u = data.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
        Uri def = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (u != null && u.equals(def)) u = null;
        Scheduler.setSound(this, u);
        refresh();
    }

    private String soundName() {
        Uri u = Scheduler.soundUri(this);
        if (u == null) return "alarme du téléphone";
        try {
            Ringtone r = RingtoneManager.getRingtone(this, u);
            if (r != null) return r.getTitle(this);
        } catch (Exception ignored) {
        }
        return "personnalisée";
    }

    private void pickTime(String k, int defHour) {
        new TimePickerDialog(this, (v, h, m) -> {
            p.edit().putInt(k + "_hour", h).putInt(k + "_min", m).apply();
            changed();
        }, p.getInt(k + "_hour", defHour), p.getInt(k + "_min", 0), true).show();
    }

    // ------------------------------------------------------------ petits outils

    private String hm(String k, int defHour) {
        return String.format(Locale.FRANCE, "%02d:%02d", p.getInt(k + "_hour", defHour), p.getInt(k + "_min", 0));
    }

    private Uri pkgUri() {
        return Uri.parse("package:" + getPackageName());
    }

    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(a);
        return s;
    }

    private AdapterView.OnItemSelectedListener listener(OnPick pick) {
        return new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                pick.picked(position);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        };
    }

    private TextView header(String s) {
        TextView t = text(19, true, s);
        t.setPadding(0, dp(20), 0, dp(4));
        return t;
    }

    private TextView text(int sp, boolean bold) {
        return text(sp, bold, "");
    }

    private TextView text(int sp, boolean bold, String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(0xFF222222);
        t.setPadding(0, dp(6), 0, 0);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
