package com.atelierreset.poubelles;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/** Vérifie la dernière version publiée sur GitHub et l'installe. */
public final class Updater {

    public static final String REPO = "martial-atelier-reset/rappel-poubelles";
    /** Lien direct, toujours vers la dernière version (sert aussi au QR code de partage). */
    public static final String DOWNLOAD_URL =
            "https://github.com/" + REPO + "/releases/latest/download/RappelPoubelles.apk";
    private static final String API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";

    /** Résultat d'une vérification : null si l'appli est à jour ou si GitHub n'a pas répondu. */
    public static final class Release {
        public final long code;
        public final String name;
        public final String apkUrl;

        Release(long code, String name, String apkUrl) {
            this.code = code;
            this.name = name;
            this.apkUrl = apkUrl;
        }
    }

    public interface Callback { void done(Release r); }

    private Updater() {}

    @SuppressWarnings("deprecation")
    public static long installedCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    public static String installedName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    /** Vérifie en arrière-plan ; le résultat revient sur le fil principal. */
    public static void check(Context c, Callback cb) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            Release r = null;
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(API_URL).openConnection();
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                con.setRequestProperty("Accept", "application/vnd.github+json");
                if (con.getResponseCode() == 200) {
                    StringBuilder sb = new StringBuilder();
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(con.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                    JSONObject j = new JSONObject(sb.toString());
                    // Étiquette du type « v1.5-12 » : le numéro après le tiret + 100 = versionCode.
                    String tag = j.optString("tag_name", "");
                    int dash = tag.lastIndexOf('-');
                    long code = Long.parseLong(tag.substring(dash + 1)) + 100;
                    String name = tag.substring(1, dash);
                    String apk = null;
                    JSONArray assets = j.optJSONArray("assets");
                    if (assets != null) {
                        for (int i = 0; i < assets.length(); i++) {
                            JSONObject a = assets.getJSONObject(i);
                            if (a.optString("name").endsWith(".apk")) {
                                apk = a.optString("browser_download_url");
                            }
                        }
                    }
                    if (apk != null && code > installedCode(app)) r = new Release(code, name, apk);
                }
                con.disconnect();
            } catch (Exception ignored) {
                // Pas de réseau, dépôt privé, limite GitHub... on réessaiera plus tard.
            }
            final Release res = r;
            main.post(() -> cb.done(res));
        }).start();
    }

    /** Télécharge l'APK puis ouvre l'installeur d'Android. */
    public static void downloadAndInstall(Activity a, Release r) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(a, "Autorise « Rappel Poubelles » à installer des mises à jour, puis reviens.",
                    Toast.LENGTH_LONG).show();
            a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + a.getPackageName())));
            return;
        }
        DownloadManager dm = a.getSystemService(DownloadManager.class);
        String file = "RappelPoubelles-" + r.name + "-" + r.code + ".apk";
        DownloadManager.Request req = new DownloadManager.Request(Uri.parse(r.apkUrl))
                .setTitle("Rappel Poubelles " + r.name)
                .setDescription("Mise à jour")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(a, Environment.DIRECTORY_DOWNLOADS, file);
        final long id = dm.enqueue(req);
        Toast.makeText(a, "Téléchargement de la mise à jour…", Toast.LENGTH_SHORT).show();

        final Context app = a.getApplicationContext();
        BroadcastReceiver done = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return;
                try {
                    app.unregisterReceiver(this);
                } catch (Exception ignored) {
                }
                Uri uri = dm.getUriForDownloadedFile(id);
                if (uri == null) {
                    Toast.makeText(app, "Échec du téléchargement de la mise à jour.", Toast.LENGTH_LONG).show();
                    return;
                }
                Intent install = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                try {
                    app.startActivity(install);
                } catch (Exception e) {
                    Toast.makeText(app, "Ouvre la notification de téléchargement pour installer.",
                            Toast.LENGTH_LONG).show();
                }
            }
        };
        IntentFilter f = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(done, f, Context.RECEIVER_EXPORTED);
        } else {
            app.registerReceiver(done, f);
        }
    }
}
