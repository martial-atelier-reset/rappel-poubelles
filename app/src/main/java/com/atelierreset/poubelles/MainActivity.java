package com.atelierreset.poubelles;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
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

import android.graphics.Bitmap;
import android.widget.ImageView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Écran des réglages. Chaque modification est enregistrée et reprogrammée aussitôt. */
public class MainActivity extends Activity {

    private static final int[] INTERVALS = {15, 30, 45, 60};

    private SharedPreferences p;
    private TextView weekInfo, status;
    private Button timeBtn, stopBtn, soundBtn;
    private static final int REQ_SOUND = 7;
    private static final int REQ_PDF = 8;
    private static final int REQ_IMPORT = 9;
    private static final int REQ_EXPORT = 10;
    private static final String[] PAR_JSON = {"toutes", "paires", "impaires", "1sur2"};
    private static final String[] DAYS_JSON = {"lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"};
    private TextView calInfo;
    private LinearLayout updateBox;
    private Switch holSwitch;
    private LinearLayout permBox, exBox;
    private final Map<String, Button> refBtns = new HashMap<>();

    interface OnPick { void picked(int position); }

    interface OnDate { void picked(long epochDay); }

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

        updateBox = new LinearLayout(this);
        updateBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(updateBox);

        weekInfo = text(17, true);
        weekInfo.setPadding(0, 0, 0, dp(4));
        root.addView(weekInfo);

        Button wizard = new Button(this);
        wizard.setText("🪄  Assistant de réglage rapide");
        wizard.setOnClickListener(v -> startWizard());
        root.addView(wizard);

        root.addView(header("📄  Calendrier de la mairie"));
        calInfo = text(14, false);
        root.addView(calInfo);
        Button openCal = new Button(this);
        openCal.setText("📄  Ouvrir mon calendrier de collecte");
        openCal.setOnClickListener(v -> openCalendar());
        root.addView(openCal);
        Button pickCal = new Button(this);
        pickCal.setText("Choisir / changer le PDF du calendrier");
        pickCal.setOnClickListener(v -> pickCalendar());
        root.addView(pickCal);
        Button imp = new Button(this);
        imp.setText("📥  Importer des réglages (fichier préparé par Claude)");
        imp.setOnClickListener(v -> startImport());
        root.addView(imp);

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

        root.addView(header("📅  Collectes décalées (jours fériés)"));
        root.addView(text(14, false,
                "Note ici les jours de rattrapage indiqués sur ton calendrier de collecte."));
        holSwitch = new Switch(this);
        holSwitch.setText("Jours fériés : décaler automatiquement les collectes de la semaine au lendemain");
        holSwitch.setTextSize(15);
        holSwitch.setChecked(p.getBoolean("hol_auto", false));
        holSwitch.setOnCheckedChangeListener((v, c) -> {
            p.edit().putBoolean("hol_auto", c).apply();
            changed();
        });
        root.addView(holSwitch);
        root.addView(text(13, false, "Autres décalages (si ton calendrier en indique) :"));
        exBox = new LinearLayout(this);
        exBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(exBox);
        Button addEx = new Button(this);
        addEx.setText("➕  Ajouter une collecte décalée");
        addEx.setOnClickListener(v -> addEx());
        root.addView(addEx);

        status = text(16, true);
        status.setPadding(0, dp(16), 0, dp(8));
        root.addView(status);

        Button test = new Button(this);
        test.setText("🔔  Tester la sonnerie maintenant");
        test.setOnClickListener(v -> testRing());
        root.addView(test);

        Button exp = new Button(this);
        exp.setText("📤  Sauvegarder mes réglages dans un fichier");
        exp.setOnClickListener(v -> startExport());
        root.addView(exp);

        root.addView(header("📲  Partager l'appli"));
        Button share = new Button(this);
        share.setText("Afficher le QR code de téléchargement");
        share.setOnClickListener(v -> showShare());
        root.addView(share);
        Button checkUp = new Button(this);
        checkUp.setText("🔄  Rechercher une mise à jour");
        checkUp.setOnClickListener(v -> checkUpdate(true));
        root.addView(checkUp);
        root.addView(text(13, false, "Version installée : " + Updater.installedName(this)));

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
        checkUpdate(false);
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
        Spinner par = spinner(new String[]{"Toutes les semaines", "Semaines PAIRES",
                "Semaines IMPAIRES", "Une semaine sur deux, à partir d'une date"});
        par.setSelection(p.getInt(k + "_par", 0));
        Button refBtn = new Button(this);
        refBtn.setOnClickListener(v -> pickDate("Un jour de passage du camion", epoch -> {
            p.edit().putLong(k + "_ref", epoch).apply();
            changed();
        }));
        refBtns.put(k, refBtn);
        par.setOnItemSelectedListener(listener(pos -> {
            refBtn.setVisibility(pos == Scheduler.PAR_EVERY_2_FROM_DATE ? View.VISIBLE : View.GONE);
            if (pos != p.getInt(k + "_par", 0)) {
                p.edit().putInt(k + "_par", pos).apply();
                changed();
            }
        }));
        inner.addView(par);
        refBtn.setVisibility(p.getInt(k + "_par", 0) == Scheduler.PAR_EVERY_2_FROM_DATE
                ? View.VISIBLE : View.GONE);
        inner.addView(refBtn);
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
        for (Map.Entry<String, Button> e : refBtns.entrySet()) {
            long ref = p.getLong(e.getKey() + "_ref", -1);
            e.getValue().setText(ref < 0
                    ? "⚠️ Choisis un jour de passage connu"
                    : "Un jour de passage connu : " + Scheduler.fmtDay(ref));
        }
        refreshEx();
        holSwitch.setChecked(p.getBoolean("hol_auto", false));
        String adr = p.getString("adresse", "");
        String pdf = p.getString("pdf_uri", null);
        calInfo.setText((adr.isEmpty() ? "" : "Adresse : " + adr + "\n")
                + (pdf == null ? "Aucun calendrier choisi pour l'instant." : "Calendrier enregistré ✅"));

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

    // ------------------------------------------------------------ collectes décalées

    private void refreshEx() {
        exBox.removeAllViews();
        List<long[]> ex = Scheduler.loadEx(p);
        if (ex.isEmpty()) {
            exBox.addView(text(14, false, "Aucune pour l'instant."));
            return;
        }
        for (int i = 0; i < ex.size(); i++) {
            long[] x = ex.get(i);
            final int index = i;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            String bin = x[0] == Scheduler.YELLOW ? "🟡 Jaune" : "🟣 Noire";
            String to = x[2] < 0 ? "annulée" : Scheduler.fmtDay(x[2]);
            TextView t = text(15, false, bin + " : " + Scheduler.fmtDay(x[1]) + "\n      → " + to);
            row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button del = new Button(this);
            del.setText("✕");
            del.setOnClickListener(v -> {
                List<long[]> l = Scheduler.loadEx(p);
                if (index < l.size()) l.remove(index);
                Scheduler.saveEx(p, l);
                changed();
            });
            row.addView(del, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.WRAP_CONTENT));
            exBox.addView(row);
        }
    }

    private void addEx() {
        new AlertDialog.Builder(this)
                .setTitle("Quelle poubelle ?")
                .setItems(new String[]{"🟡 Poubelle JAUNE", "🟣 Poubelle NOIRE"}, (d, w) -> {
                    int mask = w == 0 ? Scheduler.YELLOW : Scheduler.BLACK;
                    pickDate("Date NORMALE de passage", orig -> new AlertDialog.Builder(this)
                            .setTitle("Cette collecte est…")
                            .setItems(new String[]{"Reportée à un autre jour", "Annulée"}, (d2, w2) -> {
                                if (w2 == 1) {
                                    saveNewEx(mask, orig, -1);
                                } else {
                                    pickDate("NOUVELLE date de passage", nw -> saveNewEx(mask, orig, nw));
                                }
                            })
                            .show());
                })
                .show();
    }

    private void saveNewEx(int mask, long orig, long nw) {
        List<long[]> l = Scheduler.loadEx(p);
        l.add(new long[]{mask, orig, nw});
        Scheduler.saveEx(p, l);
        changed();
    }

    private void pickDate(String title, OnDate cb) {
        LocalDate t = LocalDate.now();
        DatePickerDialog dp = new DatePickerDialog(this,
                (v, y, m, d) -> cb.picked(LocalDate.of(y, m + 1, d).toEpochDay()),
                t.getYear(), t.getMonthValue() - 1, t.getDayOfMonth());
        dp.setTitle(title);
        dp.show();
    }

    // ------------------------------------------------------------ mise à jour

    private void checkUpdate(boolean manual) {
        Updater.check(this, r -> {
            if (isFinishing()) return;
            updateBox.removeAllViews();
            if (r == null) {
                if (manual) toast("L'appli est à jour ✅ (ou pas de connexion Internet)");
                return;
            }
            TextView t = text(16, true, "🆕  Nouvelle version " + r.name + " disponible");
            t.setBackgroundColor(0xFFE8F5E9);
            t.setPadding(dp(12), dp(10), dp(12), dp(4));
            updateBox.addView(t);
            Button b = new Button(this);
            b.setText("Mettre à jour maintenant");
            b.setOnClickListener(v -> Updater.downloadAndInstall(this, r));
            updateBox.addView(b);
        });
    }

    // ------------------------------------------------------------ partage (QR code)

    private void showShare() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), 0);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        ImageView img = new ImageView(this);
        Bitmap qr = qrCode(Updater.DOWNLOAD_URL, dp(260));
        if (qr != null) img.setImageBitmap(qr);
        box.addView(img, new LinearLayout.LayoutParams(dp(260), dp(260)));
        box.addView(text(14, false,
                "Scanne ce code avec l'appareil photo de l'autre téléphone : l'appli se télécharge, "
                        + "il n'y a plus qu'à l'ouvrir pour l'installer.\nElle se mettra ensuite à jour toute seule."));
        new AlertDialog.Builder(this)
                .setTitle("Partager Rappel Poubelles")
                .setView(box)
                .setPositiveButton("Envoyer le lien", (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "🗑️ Rappel Poubelles, l'appli qui rappelle de sortir "
                                    + "les poubelles : " + Updater.DOWNLOAD_URL);
                    startActivity(Intent.createChooser(send, "Envoyer le lien"));
                })
                .setNegativeButton("Fermer", null)
                .show();
    }

    private static Bitmap qrCode(String text, int size) {
        try {
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints);
            int w = m.getWidth(), h = m.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) px[y * w + x] = m.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
            }
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888);
        } catch (Exception e) {
            return null;
        }
    }

    // ------------------------------------------------------------ assistant de réglage

    private void startWizard() {
        new AlertDialog.Builder(this)
                .setTitle("Assistant de réglage")
                .setMessage("Prends le calendrier de collecte de ta commune (papier ou PDF). "
                        + "Pour chaque poubelle, je te demande à quel rythme elle passe et UNE date de passage. "
                        + "L'appli en déduit le jour et les semaines, pour toute l'année.")
                .setPositiveButton("C'est parti", (d, w) -> wizardBin("y", "🟡 Poubelle JAUNE (tri)",
                        () -> wizardBin("b", "🟣 Poubelle NOIRE (ordures ménagères)", this::wizardEnd)))
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void wizardBin(String k, String label, Runnable next) {
        new AlertDialog.Builder(this)
                .setTitle(label + " : elle passe…")
                .setItems(new String[]{"Toutes les semaines", "Une semaine sur deux", "Je n'ai pas cette poubelle"},
                        (d, w) -> {
                            if (w == 2) {
                                p.edit().putBoolean(k + "_on", false).apply();
                                next.run();
                                return;
                            }
                            pickDate("Une date de passage (" + label + ")", epoch -> {
                                LocalDate day = LocalDate.ofEpochDay(epoch);
                                p.edit()
                                        .putBoolean(k + "_on", true)
                                        .putInt(k + "_day", day.getDayOfWeek().getValue() - 1)
                                        .putInt(k + "_par", w == 0 ? 0 : Scheduler.PAR_EVERY_2_FROM_DATE)
                                        .putLong(k + "_ref", epoch)
                                        .apply();
                                next.run();
                            });
                        })
                .setCancelable(false)
                .show();
    }

    private void wizardEnd() {
        new AlertDialog.Builder(this)
                .setTitle("Jours fériés")
                .setMessage("Quand un jour férié tombe en semaine, ta commune décale-t-elle les collectes "
                        + "au lendemain ? (C'est le cas le plus courant ; vérifie sur ton calendrier.)")
                .setPositiveButton("Oui, décaler", (d, w) -> finishWizard(true))
                .setNegativeButton("Non / je ne sais pas", (d, w) -> finishWizard(false))
                .setCancelable(false)
                .show();
    }

    private void finishWizard(boolean hol) {
        p.edit().putBoolean("hol_auto", hol).apply();
        Scheduler.scheduleNext(this);
        String next = p.getLong("next_time", 0) > System.currentTimeMillis()
                ? "Prochain rappel : " + Scheduler.formatDate(p.getLong("next_time", 0))
                : "Aucun rappel programmé.";
        new AlertDialog.Builder(this)
                .setTitle("C'est réglé ✅")
                .setMessage(next + "\n\nVérifie l'heure du rappel et la sonnerie plus bas.")
                .setPositiveButton("OK", (d, w) -> recreate())
                .setCancelable(false)
                .show();
    }

    // ------------------------------------------------------------ calendrier PDF

    private void pickCalendar() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf");
        startActivityForResult(i, REQ_PDF);
    }

    private void openCalendar() {
        String s = p.getString("pdf_uri", null);
        if (s == null) {
            pickCalendar();
            return;
        }
        Intent i = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(s), "application/pdf")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
        } catch (Exception e) {
            toast("Aucune appli pour lire les PDF, ou fichier introuvable : choisis-le à nouveau.");
        }
    }

    // ------------------------------------------------------------ import / export

    private void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }

    private void startExport() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TITLE, "reglages-rappel-poubelles.txt");
        startActivityForResult(i, REQ_EXPORT);
    }

    private void importFrom(Uri u) {
        try {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    getContentResolver().openInputStream(u), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
            }
            JSONObject j = new JSONObject(sb.toString());
            if (!"rappel-poubelles".equals(j.optString("app"))) {
                toast("Ce fichier n'est pas un fichier de réglages Rappel Poubelles.");
                return;
            }
            SharedPreferences.Editor e = p.edit();
            List<String> resume = new ArrayList<>();
            String adr = j.optString("adresse", "");
            e.putString("adresse", adr);
            if (!adr.isEmpty()) resume.add("Adresse : " + adr);
            resume.add(importBin(e, j.optJSONObject("jaune"), "y", "🟡 Jaune"));
            resume.add(importBin(e, j.optJSONObject("noire"), "b", "🟣 Noire"));
            boolean hol = j.optBoolean("feries_auto", false);
            e.putBoolean("hol_auto", hol);
            resume.add("Jours fériés automatiques : " + (hol ? "oui" : "non"));
            if (j.has("rappel")) {
                String[] hm = j.getString("rappel").split(":");
                e.putInt("r_hour", Integer.parseInt(hm[0])).putInt("r_min", Integer.parseInt(hm[1]));
            }
            if (j.has("limite")) {
                String[] hm = j.getString("limite").split(":");
                e.putInt("s_hour", Integer.parseInt(hm[0])).putInt("s_min", Integer.parseInt(hm[1]));
            }
            if (j.has("relance_min")) e.putInt("interval", j.getInt("relance_min"));
            e.apply();

            List<long[]> ex = new ArrayList<>();
            JSONArray arr = j.optJSONArray("decalages");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject d = arr.getJSONObject(i);
                    int mask = "jaune".equals(d.getString("poubelle")) ? Scheduler.YELLOW : Scheduler.BLACK;
                    long from = LocalDate.parse(d.getString("date")).toEpochDay();
                    long to = d.isNull("nouvelle") ? -1 : LocalDate.parse(d.getString("nouvelle")).toEpochDay();
                    ex.add(new long[]{mask, from, to});
                }
            }
            Scheduler.saveEx(p, ex);
            resume.add("Collectes décalées : " + ex.size());

            // Rafraîchit tout l'écran avec les nouveaux réglages.
            new AlertDialog.Builder(this)
                    .setTitle("Réglages importés ✅")
                    .setMessage(String.join("\n", resume))
                    .setPositiveButton("OK", (d, w) -> recreate())
                    .setCancelable(false)
                    .show();
            Scheduler.scheduleNext(this);
        } catch (Exception ex) {
            toast("Fichier illisible : " + ex.getMessage());
        }
    }

    private String importBin(SharedPreferences.Editor e, JSONObject b, String k, String label) throws Exception {
        if (b == null) return label + " : inchangée";
        boolean on = b.optBoolean("actif", true);
        int day = indexOf(DAYS_JSON, b.getString("jour").toLowerCase(Locale.FRANCE));
        int par = indexOf(PAR_JSON, b.optString("semaines", "toutes"));
        if (day < 0 || par < 0) throw new Exception("jour ou semaines inconnus pour " + label);
        e.putBoolean(k + "_on", on).putInt(k + "_day", day).putInt(k + "_par", par);
        String txt = label + " : " + Scheduler.DAYS[day].toLowerCase(Locale.FRANCE);
        if (par == Scheduler.PAR_EVERY_2_FROM_DATE) {
            long ref = LocalDate.parse(b.getString("reference")).toEpochDay();
            e.putLong(k + "_ref", ref);
            txt += ", une semaine sur deux (dont le " + Scheduler.fmtDay(ref) + ")";
        } else {
            txt += ", " + new String[]{"toutes les semaines", "semaines paires", "semaines impaires"}[par];
        }
        return txt + (on ? "" : " (désactivée)");
    }

    private void exportTo(Uri u) {
        try {
            JSONObject j = new JSONObject();
            j.put("app", "rappel-poubelles");
            j.put("version", 1);
            j.put("adresse", p.getString("adresse", ""));
            j.put("jaune", exportBin("y"));
            j.put("noire", exportBin("b"));
            j.put("feries_auto", p.getBoolean("hol_auto", false));
            j.put("rappel", hm("r", 19));
            j.put("limite", hm("s", 23));
            j.put("relance_min", p.getInt("interval", 30));
            JSONArray arr = new JSONArray();
            for (long[] x : Scheduler.loadEx(p)) {
                JSONObject d = new JSONObject();
                d.put("poubelle", x[0] == Scheduler.YELLOW ? "jaune" : "noire");
                d.put("date", LocalDate.ofEpochDay(x[1]).toString());
                d.put("nouvelle", x[2] < 0 ? JSONObject.NULL : LocalDate.ofEpochDay(x[2]).toString());
                arr.put(d);
            }
            j.put("decalages", arr);
            try (OutputStream os = getContentResolver().openOutputStream(u)) {
                os.write(j.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            toast("Réglages sauvegardés ✅");
        } catch (Exception ex) {
            toast("Sauvegarde impossible : " + ex.getMessage());
        }
    }

    private JSONObject exportBin(String k) throws Exception {
        JSONObject b = new JSONObject();
        b.put("actif", p.getBoolean(k + "_on", false));
        b.put("jour", DAYS_JSON[p.getInt(k + "_day", 0)]);
        int par = p.getInt(k + "_par", 0);
        b.put("semaines", PAR_JSON[par]);
        long ref = p.getLong(k + "_ref", -1);
        if (ref >= 0) b.put("reference", LocalDate.ofEpochDay(ref).toString());
        return b;
    }

    private static int indexOf(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return i;
        return -1;
    }

    private void toast(String s) {
        android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show();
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
        if (result != RESULT_OK || data == null) return;
        if (code == REQ_PDF && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            p.edit().putString("pdf_uri", u.toString()).apply();
            refresh();
            return;
        }
        if (code == REQ_IMPORT && data.getData() != null) {
            importFrom(data.getData());
            return;
        }
        if (code == REQ_EXPORT && data.getData() != null) {
            exportTo(data.getData());
            return;
        }
        if (code != REQ_SOUND) return;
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
