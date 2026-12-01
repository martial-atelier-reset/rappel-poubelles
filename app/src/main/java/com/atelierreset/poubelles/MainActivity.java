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

import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.provider.MediaStore;
import android.util.Base64;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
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
    private static final int REQ_SCAN_PHOTO = 11;
    private static final int REQ_SCAN_IMAGE = 12;
    private static final String QR_PREFIX = "rappelpoubelles://import?d=";
    private Uri scanPhotoUri;
    private static final String[] PAR_JSON = {"toutes", "paires", "impaires", "1sur2"};
    private static final String[] DAYS_JSON = {"lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi", "dimanche"};
    private TextView calInfo;
    private LinearLayout updateBox;
    private View tabMain, tabSet;
    private Button tabMainBtn, tabSetBtn;
    private TextView permWarn;
    private int currentTab;
    private Switch holSwitch;
    private LinearLayout permBox, exBox;
    private final Map<String, Button> refBtns = new HashMap<>();

    interface OnPick { void picked(int position); }

    interface OnDate { void picked(long epochDay); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        p = Scheduler.prefs(this);
        migrateParity();
        setTitle("🗑️ Rappel Poubelles");

        // ---------- barre des deux onglets
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabMainBtn = tabButton("🗑️  Mes poubelles");
        tabSetBtn = tabButton("⚙️  Paramètres");
        tabs.addView(tabMainBtn, new LinearLayout.LayoutParams(0, dp(56), 1f));
        tabs.addView(tabSetBtn, new LinearLayout.LayoutParams(0, dp(56), 1f));
        page.addView(tabs);

        ScrollView svMain = new ScrollView(this);
        ScrollView svSet = new ScrollView(this);
        LinearLayout root = column();   // onglet « Mes poubelles »
        LinearLayout set = column();    // onglet « Paramètres »
        svMain.addView(root);
        svSet.addView(set);
        page.addView(svMain, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        page.addView(svSet, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        tabMain = svMain;
        tabSet = svSet;
        tabMainBtn.setOnClickListener(v -> showTab(0));
        tabSetBtn.setOnClickListener(v -> showTab(1));

        // =====================================================================
        // ONGLET 1 : MES POUBELLES (l'essentiel)
        // =====================================================================
        updateBox = new LinearLayout(this);
        updateBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(updateBox);

        weekInfo = text(18, true);
        weekInfo.setPadding(0, 0, 0, dp(4));
        root.addView(weekInfo);

        status = text(16, true);
        status.setPadding(0, dp(8), 0, dp(4));
        root.addView(status);

        permWarn = text(15, true, "⚠️  Il manque des autorisations : touche ici pour les régler.");
        permWarn.setTextColor(0xFFB71C1C);
        permWarn.setOnClickListener(v -> {
            showTab(1);
            tabSet.post(() -> ((ScrollView) tabSet).smoothScrollTo(0, 0));
        });
        root.addView(permWarn);

        root.addView(binSection("y", "🟡  Poubelle JAUNE (tri)",
                Scheduler.COLOR_YELLOW, 0xFF000000, 0xFFFFF8D0));
        root.addView(binSection("b", "🟣  Poubelle NOIRE (ordures ménagères)",
                Scheduler.COLOR_VIOLET, 0xFFFFFFFF, 0xFFF3E5F5));

        Button test = new Button(this);
        test.setText("🔔  Tester la sonnerie maintenant");
        test.setOnClickListener(v -> testRing());
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(16);
        root.addView(test, tlp);

        Button toSettings = new Button(this);
        toSettings.setText("⚙️  Heure du rappel, sonnerie, jours fériés… → Paramètres");
        toSettings.setOnClickListener(v -> showTab(1));
        root.addView(toSettings);

        // =====================================================================
        // ONGLET 2 : PARAMÈTRES
        // =====================================================================
        permBox = new LinearLayout(this);
        permBox.setOrientation(LinearLayout.VERTICAL);
        set.addView(permBox);

        set.addView(header("⏰  Rappel"));
        timeBtn = new Button(this);
        timeBtn.setOnClickListener(v -> pickTime("r", 19));
        set.addView(timeBtn);

        set.addView(text(15, false, "Tant que tu n'as pas glissé vers la droite, ça resonne toutes les :"));
        Spinner interval = spinner(new String[]{"15 minutes", "30 minutes", "45 minutes", "1 heure"});
        int cur = p.getInt("interval", 30);
        for (int i = 0; i < INTERVALS.length; i++) if (INTERVALS[i] == cur) interval.setSelection(i);
        interval.setOnItemSelectedListener(listener(pos -> {
            if (INTERVALS[pos] != p.getInt("interval", 30)) {
                p.edit().putInt("interval", INTERVALS[pos]).apply();
                changed();
            }
        }));
        set.addView(interval);

        stopBtn = new Button(this);
        stopBtn.setOnClickListener(v -> pickTime("s", 23));
        set.addView(stopBtn);

        soundBtn = new Button(this);
        soundBtn.setOnClickListener(v -> pickSound());
        set.addView(soundBtn);

        set.addView(header("📅  Jours fériés et collectes décalées"));
        holSwitch = new Switch(this);
        holSwitch.setText("Jours fériés : décaler automatiquement les collectes de la semaine au lendemain");
        holSwitch.setTextSize(15);
        holSwitch.setChecked(p.getBoolean("hol_auto", false));
        holSwitch.setOnCheckedChangeListener((v, c) -> {
            p.edit().putBoolean("hol_auto", c).apply();
            changed();
        });
        set.addView(holSwitch);
        set.addView(text(13, false, "Autres décalages (si ton calendrier en indique) :"));
        exBox = new LinearLayout(this);
        exBox.setOrientation(LinearLayout.VERTICAL);
        set.addView(exBox);
        Button addEx = new Button(this);
        addEx.setText("➕  Ajouter une collecte décalée");
        addEx.setOnClickListener(v -> addEx());
        set.addView(addEx);

        set.addView(header("🗺️  Réglages de collecte"));
        Button wizard = new Button(this);
        wizard.setText("🪄  Assistant de réglage rapide");
        wizard.setOnClickListener(v -> startWizard());
        set.addView(wizard);
        Button lib = new Button(this);
        lib.setText("📚  Réglages par commune (partager ou appliquer)");
        lib.setOnClickListener(v -> showLibrary());
        set.addView(lib);
        Button shareCfg = new Button(this);
        shareCfg.setText("🔳  Partager mes réglages de collecte (QR code)");
        shareCfg.setOnClickListener(v -> showSettingsQr());
        set.addView(shareCfg);
        Button scan = new Button(this);
        scan.setText("📷  Scanner un QR code de réglages");
        scan.setOnClickListener(v -> startScan());
        set.addView(scan);
        Button imp = new Button(this);
        imp.setText("📥  Importer des réglages (fichier)");
        imp.setOnClickListener(v -> startImport());
        set.addView(imp);
        Button exp = new Button(this);
        exp.setText("📤  Sauvegarder mes réglages dans un fichier");
        exp.setOnClickListener(v -> startExport());
        set.addView(exp);

        set.addView(header("📄  Calendrier de la mairie"));
        calInfo = text(14, false);
        set.addView(calInfo);
        Button openCal = new Button(this);
        openCal.setText("📄  Ouvrir mon calendrier de collecte");
        openCal.setOnClickListener(v -> openCalendar());
        set.addView(openCal);
        Button pickCal = new Button(this);
        pickCal.setText("Choisir / changer le PDF du calendrier");
        pickCal.setOnClickListener(v -> pickCalendar());
        set.addView(pickCal);

        set.addView(header("📲  Partager l'appli et mises à jour"));
        Button share = new Button(this);
        share.setText("Afficher le QR code de téléchargement");
        share.setOnClickListener(v -> showShare());
        set.addView(share);
        Button checkUp = new Button(this);
        checkUp.setText("🔄  Rechercher une mise à jour");
        checkUp.setOnClickListener(v -> checkUpdate(true));
        set.addView(checkUp);
        set.addView(text(13, false, "Version installée : " + Updater.installedName(this)));

        setContentView(page);
        showTab(b != null ? b.getInt("tab", 0) : 0);

        handleLink(getIntent());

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
        Presets.refresh(this, null);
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
        // Paires / impaires : l'appli en déduit une date de départ, puis compte toujours 14 jours
        // (la semaine 53 ne décale donc rien ; l'affichage suit la parité du prochain passage).
        Spinner par = spinner(new String[]{"Toutes les semaines", "Semaines PAIRES", "Semaines IMPAIRES"});
        par.setSelection(parityIndex(k));
        Button refBtn = new Button(this);
        refBtn.setOnClickListener(v -> pickDate("Un jour de passage du camion", epoch -> {
            p.edit().putInt(k + "_par", Scheduler.PAR_EVERY_2_FROM_DATE).putLong(k + "_ref", epoch).apply();
            changed();
            recreate();
        }));
        refBtns.put(k, refBtn);
        par.setOnItemSelectedListener(listener(pos -> {
            if (pos == parityIndex(k)) return;
            setParity(k, pos);
            refBtn.setVisibility(pos == 0 ? View.GONE : View.VISIBLE);
            changed();
        }));
        inner.addView(par);
        refBtn.setVisibility(parityIndex(k) == 0 ? View.GONE : View.VISIBLE);
        inner.addView(refBtn);
        return box;
    }

    /** 0 = toutes les semaines, 1 = paires, 2 = impaires (parité de la semaine du prochain passage). */
    private int parityIndex(String k) {
        int par = p.getInt(k + "_par", 0);
        if (par == 0) return 0;
        if (par == 1 || par == 2) return par;
        long nx = Scheduler.nextCollection(p, "y".equals(k) ? Scheduler.YELLOW : Scheduler.BLACK);
        long base = nx >= 0 ? nx : p.getLong(k + "_ref", LocalDate.now().toEpochDay());
        return Scheduler.isoWeek(LocalDate.ofEpochDay(base)) % 2 == 0 ? 1 : 2;
    }

    /** Choix paires/impaires : date de départ = le jour de collecte de cette semaine ou de la suivante
     *  qui a la bonne parité ; ensuite l'appli compte tous les 14 jours. */
    private void setParity(String k, int pos) {
        if (pos == 0) {
            p.edit().putInt(k + "_par", 0).apply();
            return;
        }
        LocalDate today = LocalDate.now();
        LocalDate d = today.minusDays(today.getDayOfWeek().getValue() - 1).plusDays(p.getInt(k + "_day", 0));
        boolean wantEven = pos == 1;
        if ((Scheduler.isoWeek(d) % 2 == 0) != wantEven) d = d.plusDays(7);
        p.edit().putInt(k + "_par", Scheduler.PAR_EVERY_2_FROM_DATE).putLong(k + "_ref", d.toEpochDay()).apply();
    }

    /** Anciens réglages « paires/impaires » : convertis une fois en comptage tous les 14 jours. */
    private void migrateParity() {
        for (String k : new String[]{"y", "b"}) {
            int par = p.getInt(k + "_par", 0);
            if (par == 1 || par == 2) setParity(k, par);
        }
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
            long nx = Scheduler.nextCollection(p, "y".equals(e.getKey()) ? Scheduler.YELLOW : Scheduler.BLACK);
            e.getValue().setText(ref < 0
                    ? "⚠️ Choisis un jour de passage connu"
                    : nx >= 0 ? "📅  Prochain passage : " + Scheduler.fmtDay(nx) + "\n(toucher pour changer)"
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

    /** Liste à cocher des autorisations : ✅ réglé, ❌ à régler (en rouge, avec son bouton). */
    private void refreshPerms() {
        permBox.removeAllViews();
        List<String> missing = new ArrayList<>();
        NotificationManager nm = getSystemService(NotificationManager.class);
        PowerManager pm = getSystemService(PowerManager.class);

        TextView title = header("🔐  Autorisations du téléphone");
        permBox.addView(title);

        permRow(missing, nm.areNotificationsEnabled(), "Notifications",
                "Sans elles, rien ne sonne.",
                new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        if (Build.VERSION.SDK_INT >= 31) {
            permRow(missing, Scheduler.canExact(this), "Alarmes à l'heure exacte",
                    "Sinon le rappel peut arriver en retard.",
                    new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri()));
        }
        if (Build.VERSION.SDK_INT >= 34) {
            permRow(missing, nm.canUseFullScreenIntent(), "Plein écran",
                    "Pour l'écran clignotant quand le téléphone est verrouillé.",
                    new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri()));
        }
        boolean overlay = Settings.canDrawOverlays(this);
        permRow(missing, overlay, "Affichage par-dessus les autres applis",
                "Pour l'écran clignotant quand tu utilises le téléphone.",
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkgUri()));
        if (!overlay && Build.VERSION.SDK_INT >= 33) {
            // Android 13+ verrouille ce réglage pour les applis installées hors Play Store.
            TextView h = text(14, false, "Interrupteur grisé, « Contrôlé par un paramètre restreint » ? "
                    + "Touche « Infos de l'appli », puis le menu ⋮ en haut à droite → "
                    + "« Autoriser les paramètres restreints ». Reviens ensuite sur « Régler ».");
            h.setTextColor(0xFFB71C1C);
            h.setPadding(dp(28), 0, 0, 0);
            permBox.addView(h);
            Button info = new Button(this);
            info.setText("Infos de l'appli");
            info.setOnClickListener(v -> startActivity(
                    new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri())));
            permBox.addView(info);
        }
        permRow(missing, pm.isIgnoringBatteryOptimizations(getPackageName()), "Batterie sans restriction",
                "Sinon le téléphone peut retarder ou bloquer le rappel.",
                new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri()));

        if (missing.isEmpty()) {
            permBox.addView(text(15, true, "✅ Tout est réglé."));
            permWarn.setVisibility(View.GONE);
        } else {
            title.setTextColor(0xFFB71C1C);
            permWarn.setText("⚠️  À régler : " + String.join(", ", missing)
                    + "\nTouche ici pour y aller.");
            permWarn.setVisibility(View.VISIBLE);
        }
        addBrandSettings();
    }

    private void permRow(List<String> missing, boolean ok, String name, String why, Intent intent) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView t = text(15, !ok, (ok ? "✅  " : "❌  ") + name + (ok ? "" : "\n      " + why));
        t.setTextColor(ok ? 0xFF2E7D32 : 0xFFB71C1C);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (!ok) {
            missing.add(name);
            Button bt = new Button(this);
            bt.setText("Régler");
            bt.setOnClickListener(v -> {
                try {
                    startActivity(intent);
                } catch (Exception e) {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()));
                }
            });
            row.addView(bt);
        }
        permBox.addView(row);
    }

    /** Réglages cachés propres à certaines marques (Honor, Huawei, Xiaomi). */
    private void addBrandSettings() {
        String brand = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT);
        if (brand.contains("honor") || brand.contains("huawei")) {
            TextView bh = header("📱  À vérifier aussi sur ton " + (brand.contains("honor") ? "Honor" : "Huawei"));
            bh.setTextColor(0xFFE65100);
            permBox.addView(bh);
            permBox.addView(text(15, false,
                    "Ton téléphone a un réglage en plus pour laisser l'appli ouvrir l'écran clignotant :\n"
                            + "1. Touche le bouton ci-dessous (page « Lancement d'applications »).\n"
                            + "2. Sur « Rappel Poubelles », désactive la gestion automatique.\n"
                            + "3. Active les trois interrupteurs : Lancement auto, Lancement secondaire, "
                            + "Exécution en arrière-plan, puis OK."));
            Button b = new Button(this);
            b.setText("Ouvrir « Lancement d'applications »");
            b.setOnClickListener(v -> openFirst(
                    component("com.hihonor.systemmanager",
                            "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    component("com.huawei.systemmanager",
                            "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                    component("com.huawei.systemmanager",
                            "com.huawei.systemmanager.optimize.process.ProtectActivity")));
            permBox.addView(b);
            permBox.addView(text(13, false, "Si le bouton ouvre une autre page : Paramètres → Batterie → "
                    + "Lancement d'applications → Rappel Poubelles."));
        } else if (brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")) {
            TextView bh = header("📱  À vérifier aussi sur ton Xiaomi");
            bh.setTextColor(0xFFE65100);
            permBox.addView(bh);
            permBox.addView(text(15, false, "Active « Démarrage automatique » et, dans « Autres autorisations », "
                    + "« Afficher les fenêtres pop-up lors de l'exécution en arrière-plan »."));
            Button b = new Button(this);
            b.setText("Ouvrir les autorisations Xiaomi");
            b.setOnClickListener(v -> openFirst(
                    new Intent("miui.intent.action.APP_PERM_EDITOR")
                            .putExtra("extra_pkgname", getPackageName()),
                    component("com.miui.securitycenter",
                            "com.miui.permcenter.autostart.AutoStartManagementActivity")));
            permBox.addView(b);
        }
    }

    private static Intent component(String pkg, String cls) {
        return new Intent().setComponent(new android.content.ComponentName(pkg, cls));
    }

    /** Ouvre la première page qui existe sur ce téléphone, sinon la fiche de l'appli. */
    private void openFirst(Intent... intents) {
        for (Intent i : intents) {
            try {
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()));
        toast("Page introuvable : je t'ouvre la fiche de l'appli dans les paramètres.");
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

    // ------------------------------------------------------------ onglets

    private void showTab(int t) {
        currentTab = t;
        tabMain.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        tabSet.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        styleTab(tabMainBtn, t == 0);
        styleTab(tabSetBtn, t == 1);
    }

    private void styleTab(Button bt, boolean on) {
        bt.setBackgroundColor(on ? 0xFF6A1B9A : 0xFFE0E0E0);
        bt.setTextColor(on ? 0xFFFFFFFF : 0xFF333333);
        bt.setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private Button tabButton(String label) {
        Button bt = new Button(this);
        bt.setText(label);
        bt.setTextSize(16);
        bt.setAllCaps(false);
        return bt;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(12), dp(16), dp(32));
        return l;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", currentTab);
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

    // ------------------------------------------------------------ réglages par QR code

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        handleLink(i);
    }

    private void handleLink(Intent i) {
        if (i == null || i.getData() == null) return;
        String s = i.getData().toString();
        i.setData(null);
        if (s.startsWith(QR_PREFIX)) confirmQrSettings(s);
    }

    private void showSettingsQr() {
        try {
            showQrFor(settingsJson(false), "Mes réglages de collecte");
        } catch (Exception e) {
            toast("Impossible de créer le QR code : " + e.getMessage());
        }
    }

    /** Affiche le QR code d'un réglage, sans rien changer sur ce téléphone. */
    private void showQrFor(JSONObject settings, String title) {
        try {
            byte[] json = settings.toString().getBytes(StandardCharsets.UTF_8);
            String link = QR_PREFIX + Base64.encodeToString(json,
                    Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(dp(16), dp(8), dp(16), 0);
            box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
            ImageView img = new ImageView(this);
            Bitmap qr = qrCode(link, dp(280));
            if (qr != null) img.setImageBitmap(qr);
            box.addView(img, new LinearLayout.LayoutParams(dp(280), dp(280)));
            String adr = settings.optString("adresse", "");
            box.addView(text(14, false, (adr.isEmpty() ? "" : "Réglages pour : " + adr + "\n")
                    + "Sur l'autre téléphone : Rappel Poubelles → « 📷 Scanner un QR code de réglages ».\n"
                    + "L'heure du rappel et la sonnerie ne sont pas partagées."));
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(box)
                    .setPositiveButton("Fermer", null)
                    .show();
        } catch (Exception e) {
            toast("Impossible de créer le QR code : " + e.getMessage());
        }
    }

    private void startScan() {
        new AlertDialog.Builder(this)
                .setTitle("Scanner un QR code de réglages")
                .setItems(new String[]{"📷  Prendre le QR code en photo",
                        "🖼️  Choisir une image (capture reçue par message)"}, (d, w) -> {
                    if (w == 0) {
                        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                        scanPhotoUri = null;
                        if (Build.VERSION.SDK_INT >= 29) {
                            ContentValues cv = new ContentValues();
                            cv.put(MediaStore.Images.Media.DISPLAY_NAME, "rappel-poubelles-scan.jpg");
                            cv.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                            try {
                                scanPhotoUri = getContentResolver().insert(
                                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                            } catch (Exception ignored) {
                            }
                            if (scanPhotoUri != null) {
                                cam.putExtra(MediaStore.EXTRA_OUTPUT, scanPhotoUri);
                                cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                            }
                        }
                        try {
                            startActivityForResult(cam, REQ_SCAN_PHOTO);
                        } catch (Exception e) {
                            toast("Pas d'appareil photo disponible.");
                        }
                    } else {
                        Intent pick = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")
                                .addCategory(Intent.CATEGORY_OPENABLE);
                        startActivityForResult(pick, REQ_SCAN_IMAGE);
                    }
                })
                .show();
    }

    private void decodeQr(Uri u, boolean deleteAfter) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                BitmapFactory.decodeStream(in, null, o);
            }
            int sample = 1;
            while (Math.max(o.outWidth, o.outHeight) / sample > 1600) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap bm;
            try (java.io.InputStream in = getContentResolver().openInputStream(u)) {
                bm = BitmapFactory.decodeStream(in, null, o2);
            }
            if (bm == null) throw new Exception("image illisible");
            decodeBitmap(bm);
        } catch (Exception e) {
            toast("Impossible de lire l'image : " + e.getMessage());
        } finally {
            if (deleteAfter) {
                try {
                    getContentResolver().delete(u, null, null);
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void decodeBitmap(Bitmap bm) {
        try {
            int w = bm.getWidth(), h = bm.getHeight();
            int[] px = new int[w * h];
            bm.getPixels(px, 0, w, 0, 0, w, h);
            Map<DecodeHintType, Object> hints = new HashMap<>();
            hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
            hints.put(DecodeHintType.POSSIBLE_FORMATS,
                    java.util.Collections.singletonList(BarcodeFormat.QR_CODE));
            String txt = new MultiFormatReader().decode(
                    new BinaryBitmap(new HybridBinarizer(new RGBLuminanceSource(w, h, px))), hints).getText();
            if (txt.startsWith(QR_PREFIX)) {
                confirmQrSettings(txt);
            } else {
                toast("Ce QR code ne contient pas de réglages Rappel Poubelles.");
            }
        } catch (Exception e) {
            toast("Aucun QR code trouvé : recommence en cadrant bien le code, sans reflet.");
        }
    }

    private void confirmQrSettings(String link) {
        try {
            String d = link.substring(QR_PREFIX.length());
            JSONObject j = new JSONObject(new String(Base64.decode(d, Base64.URL_SAFE), StandardCharsets.UTF_8));
            String adr = j.optString("adresse", "");
            new AlertDialog.Builder(this)
                    .setTitle("Importer ces réglages de collecte ?")
                    .setMessage((adr.isEmpty() ? "" : "Adresse : " + adr + "\n\n")
                            + "Les jours et semaines de tes poubelles seront remplacés. "
                            + "Ton heure de rappel et ta sonnerie ne changent pas.")
                    .setPositiveButton("Appliquer ici", (x, y) -> applySettings(j))
                    .setNeutralButton("Garder dans ma liste", (x, y) -> keepInList(j))
                    .setNegativeButton("Annuler", null)
                    .show();
        } catch (Exception e) {
            toast("QR code de réglages illisible.");
        }
    }

    // ------------------------------------------------------------ bibliothèque de réglages

    /** Étape 1 : mes réglages, ou un secteur (communauté de communes / agglo). */
    private void showLibrary() {
        List<Presets.Item> items = Presets.all(this);
        List<String> sectors = new ArrayList<>();
        boolean hasMine = false;
        for (Presets.Item it : items) {
            if (it.mine) {
                hasMine = true;
                continue;
            }
            String sec = it.json.optString("secteur", "Autres");
            if (!sectors.contains(sec)) sectors.add(sec);
        }
        java.util.Collections.sort(sectors);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add("➕  Ranger mes réglages actuels dans la liste…");
        actions.add(this::saveCurrentToList);
        if (hasMine) {
            labels.add("⭐  Mes réglages rangés");
            actions.add(() -> showMine(items));
        }
        for (String sec : sectors) {
            labels.add("🗺️  " + sec);
            actions.add(() -> showSector(items, sec));
        }
        new AlertDialog.Builder(this)
                .setTitle("Choisis ton secteur")
                .setItems(labels.toArray(new String[0]), (d, w) -> actions.get(w).run())
                .setNegativeButton("Fermer", null)
                .show();
    }

    /** Étape 2 : les communes du secteur, par ordre alphabétique. */
    private void showSector(List<Presets.Item> items, String sector) {
        List<String[]> rows = new ArrayList<>(); // {libellé, index}
        for (int i = 0; i < items.size(); i++) {
            Presets.Item it = items.get(i);
            if (it.mine || !sector.equals(it.json.optString("secteur", "Autres"))) continue;
            JSONArray com = it.json.optJSONArray("communes");
            if (com == null || com.length() == 0) {
                rows.add(new String[]{it.name(), String.valueOf(i)});
            } else {
                for (int c = 0; c < com.length(); c++) rows.add(new String[]{com.optString(c), String.valueOf(i)});
            }
        }
        java.text.Collator col = java.text.Collator.getInstance(Locale.FRANCE);
        rows.sort((x, y) -> col.compare(x[0], y[0]));
        String[] labels = new String[rows.size()];
        for (int i = 0; i < rows.size(); i++) labels[i] = "📍 " + rows.get(i)[0];
        new AlertDialog.Builder(this)
                .setTitle(sector + " : ta commune")
                .setItems(labels, (d, w) -> showPreset(items.get(Integer.parseInt(rows.get(w)[1])), rows.get(w)[0]))
                .setNegativeButton("Retour", (d, w) -> showLibrary())
                .show();
    }

    private void showMine(List<Presets.Item> items) {
        List<Presets.Item> mine = new ArrayList<>();
        for (Presets.Item it : items) if (it.mine) mine.add(it);
        String[] labels = new String[mine.size()];
        for (int i = 0; i < mine.size(); i++) labels[i] = "⭐ " + mine.get(i).name();
        new AlertDialog.Builder(this)
                .setTitle("Mes réglages rangés")
                .setItems(labels, (d, w) -> showPreset(mine.get(w), mine.get(w).name()))
                .setNegativeButton("Retour", (d, w) -> showLibrary())
                .show();
    }

    private void showPreset(Presets.Item it, String title) {
        String adr = it.json.optString("adresse", "");
        String rem = it.json.optString("remarque", "");
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage((adr.isEmpty() ? "" : adr + "\n\n") + describeSettings(it.json)
                        + (rem.isEmpty() ? "" : "\n\nℹ️ " + rem)
                        + (it.mine ? "\n\n⭐ Rangé par toi" : "\n\n📍 Préparé et vérifié avec Claude"))
                .setPositiveButton("🔳 QR code", (d, w) -> showQrFor(compactFor(it.json, title), title))
                .setNeutralButton("Appliquer ici", (d, w) -> new AlertDialog.Builder(this)
                        .setTitle("Appliquer sur CE téléphone ?")
                        .setMessage("Les jours de collecte de ce téléphone seront remplacés par ceux de « "
                                + title + " ». Ton heure de rappel et ta sonnerie ne changent pas.")
                        .setPositiveButton("Appliquer", (x, y) -> applySettings(it.json))
                        .setNegativeButton("Annuler", null)
                        .show());
        if (it.mine) {
            b.setNegativeButton("Supprimer", (d, w) -> {
                Presets.removeMine(this, it.name());
                toast("Réglage retiré de ta liste.");
            });
        } else {
            b.setNegativeButton("Fermer", null);
        }
        b.show();
    }

    /** Version allégée pour le QR code : sans la liste des communes, nommée d'après la commune choisie. */
    private JSONObject compactFor(JSONObject src, String title) {
        try {
            JSONObject j = new JSONObject(src.toString());
            j.remove("communes");
            j.remove("remarque");
            String sec = j.optString("secteur", "");
            j.put("nom", title);
            j.put("adresse", sec.isEmpty() ? title : title + " (" + sec + ")");
            return j;
        } catch (Exception e) {
            return src;
        }
    }

    private String describeSettings(JSONObject j) {
        StringBuilder sb = new StringBuilder();
        String[][] bins = {{"jaune", "🟡 Jaune"}, {"noire", "🟣 Noire"}};
        for (String[] bin : bins) {
            JSONObject o = j.optJSONObject(bin[0]);
            if (o == null || !o.optBoolean("actif", true)) continue;
            String sem = o.optString("semaines", "toutes");
            sb.append(bin[1]).append(" : le ").append(o.optString("jour", "?")).append(", ")
                    .append("1sur2".equals(sem) ? "une semaine sur deux"
                            : "paires".equals(sem) ? "semaines paires"
                            : "impaires".equals(sem) ? "semaines impaires" : "toutes les semaines")
                    .append('\n');
        }
        sb.append("Jours fériés automatiques : ").append(j.optBoolean("feries_auto", false) ? "oui" : "non");
        return sb.toString();
    }

    private void saveCurrentToList() {
        android.widget.EditText name = new android.widget.EditText(this);
        name.setHint("Nom (ex. : Mazé, chez moi)");
        name.setText(p.getString("adresse", ""));
        new AlertDialog.Builder(this)
                .setTitle("Ranger mes réglages actuels")
                .setView(name)
                .setPositiveButton("Ranger", (d, w) -> {
                    try {
                        JSONObject j = settingsJson(false);
                        String n = name.getText().toString().trim();
                        j.put("nom", n.isEmpty() ? "Mes réglages" : n);
                        Presets.addMine(this, j);
                        toast("Rangé dans ta liste ⭐");
                    } catch (Exception e) {
                        toast("Impossible : " + e.getMessage());
                    }
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    private void keepInList(JSONObject j) {
        try {
            if (j.optString("nom", "").isEmpty()) {
                String adr = j.optString("adresse", "");
                j.put("nom", adr.isEmpty() ? "Réglage reçu" : adr);
            }
            Presets.addMine(this, j);
            toast("Rangé dans ta liste ⭐ (rien n'a changé sur ce téléphone)");
        } catch (Exception e) {
            toast("Impossible : " + e.getMessage());
        }
    }

    /** Fichier de réglages : l'appliquer ou seulement le ranger dans la liste. */
    private void chooseImport(JSONObject j) {
        if (!"rappel-poubelles".equals(j.optString("app"))) {
            toast("Ce fichier n'est pas un fichier de réglages Rappel Poubelles.");
            return;
        }
        String adr = j.optString("adresse", "");
        new AlertDialog.Builder(this)
                .setTitle("Réglages : " + new Presets.Item(j, true).name())
                .setMessage((adr.isEmpty() ? "" : adr + "\n\n") + describeSettings(j))
                .setPositiveButton("Appliquer ici", (d, w) -> applySettings(j))
                .setNeutralButton("Garder dans ma liste", (d, w) -> keepInList(j))
                .setNegativeButton("Annuler", null)
                .show();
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
            chooseImport(new JSONObject(sb.toString()));
        } catch (Exception ex) {
            toast("Fichier illisible : " + ex.getMessage());
        }
    }

    /** Applique des réglages (fichier ou QR code) et affiche le résumé. */
    private void applySettings(JSONObject j) {
        try {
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
            toast("Réglages illisibles : " + ex.getMessage());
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

    /** Réglages au format fichier/QR. personal = avec l'heure du rappel et les relances. */
    private JSONObject settingsJson(boolean personal) throws Exception {
        JSONObject j = new JSONObject();
        j.put("app", "rappel-poubelles");
        j.put("version", 1);
        j.put("adresse", p.getString("adresse", ""));
        j.put("jaune", exportBin("y"));
        j.put("noire", exportBin("b"));
        j.put("feries_auto", p.getBoolean("hol_auto", false));
        if (personal) {
            j.put("rappel", hm("r", 19));
            j.put("limite", hm("s", 23));
            j.put("relance_min", p.getInt("interval", 30));
        }
        JSONArray arr = new JSONArray();
        for (long[] x : Scheduler.loadEx(p)) {
            JSONObject d = new JSONObject();
            d.put("poubelle", x[0] == Scheduler.YELLOW ? "jaune" : "noire");
            d.put("date", LocalDate.ofEpochDay(x[1]).toString());
            d.put("nouvelle", x[2] < 0 ? JSONObject.NULL : LocalDate.ofEpochDay(x[2]).toString());
            arr.put(d);
        }
        j.put("decalages", arr);
        return j;
    }

    private void exportTo(Uri u) {
        try {
            JSONObject j = settingsJson(true);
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
        if (code == REQ_SCAN_PHOTO) {
            if (result == RESULT_OK) {
                if (scanPhotoUri != null) {
                    decodeQr(scanPhotoUri, true);
                } else if (data != null && data.getExtras() != null) {
                    Object o = data.getExtras().get("data");
                    if (o instanceof Bitmap) decodeBitmap((Bitmap) o);
                }
            } else if (scanPhotoUri != null) {
                try {
                    getContentResolver().delete(scanPhotoUri, null, null);
                } catch (Exception ignored) {
                }
            }
            scanPhotoUri = null;
            return;
        }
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
        if (code == REQ_SCAN_IMAGE && data.getData() != null) {
            decodeQr(data.getData(), false);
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

    /** Choix de l'heure en chiffres (heures : minutes), sans horloge à aiguilles. */
    private void pickTime(String k, int defHour) {
        android.widget.NumberPicker hp = new android.widget.NumberPicker(this);
        hp.setMinValue(0);
        hp.setMaxValue(23);
        hp.setValue(p.getInt(k + "_hour", defHour));
        hp.setFormatter(v -> String.format(Locale.FRANCE, "%02d", v));
        android.widget.NumberPicker mp = new android.widget.NumberPicker(this);
        mp.setMinValue(0);
        mp.setMaxValue(59);
        mp.setValue(p.getInt(k + "_min", 0));
        mp.setFormatter(v -> String.format(Locale.FRANCE, "%02d", v));

        TextView sep = text(30, true, " : ");
        sep.setGravity(android.view.Gravity.CENTER);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(android.view.Gravity.CENTER);
        box.setPadding(0, dp(8), 0, dp(8));
        box.addView(hp);
        box.addView(sep);
        box.addView(mp);

        new AlertDialog.Builder(this)
                .setTitle("r".equals(k) ? "Heure du rappel" : "Ne plus resonner après")
                .setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    hp.clearFocus();
                    mp.clearFocus();
                    p.edit().putInt(k + "_hour", hp.getValue()).putInt(k + "_min", mp.getValue()).apply();
                    changed();
                })
                .setNegativeButton("Annuler", null)
                .show();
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
