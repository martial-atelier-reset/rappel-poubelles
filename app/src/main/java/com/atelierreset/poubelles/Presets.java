package com.atelierreset.poubelles;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Bibliothèque de réglages par commune :
 * - ceux publiés sur GitHub (mis à jour sans nouvelle version de l'appli),
 * - ceux que l'utilisateur a rangés lui-même (fichier ou QR reçu).
 */
public final class Presets {

    private static final String ONLINE_URL = "https://raw.githubusercontent.com/"
            + Updater.REPO + "/main/app/src/main/assets/presets.json";

    /** Un réglage de la liste : le JSON complet + s'il vient de l'utilisateur. */
    public static final class Item {
        public final JSONObject json;
        public final boolean mine;

        Item(JSONObject json, boolean mine) {
            this.json = json;
            this.mine = mine;
        }

        public String name() {
            String n = json.optString("nom", "");
            if (!n.isEmpty()) return n;
            String a = json.optString("adresse", "");
            return a.isEmpty() ? "Réglage sans nom" : a;
        }
    }

    private Presets() {}

    /** Réglages publiés : la dernière version téléchargée, sinon celle livrée avec l'appli. */
    static JSONArray published(Context c) {
        SharedPreferences p = Scheduler.prefs(c);
        String cache = p.getString("presets_cache", null);
        try {
            if (cache != null) return new JSONObject(cache).getJSONArray("presets");
        } catch (Exception ignored) {
        }
        try (InputStream in = c.getAssets().open("presets.json")) {
            return new JSONObject(readAll(in)).getJSONArray("presets");
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    static JSONArray mine(Context c) {
        try {
            return new JSONArray(Scheduler.prefs(c).getString("my_presets", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static List<Item> all(Context c) {
        List<Item> l = new ArrayList<>();
        JSONArray m = mine(c);
        for (int i = 0; i < m.length(); i++) {
            JSONObject o = m.optJSONObject(i);
            if (o != null) l.add(new Item(o, true));
        }
        JSONArray pub = published(c);
        for (int i = 0; i < pub.length(); i++) {
            JSONObject o = pub.optJSONObject(i);
            if (o != null) l.add(new Item(o, false));
        }
        return l;
    }

    /** Range un réglage dans « mes réglages » (remplace celui qui porte le même nom). */
    public static void addMine(Context c, JSONObject j) {
        JSONArray m = mine(c);
        JSONArray out = new JSONArray();
        String name = new Item(j, true).name();
        for (int i = 0; i < m.length(); i++) {
            JSONObject o = m.optJSONObject(i);
            if (o != null && !new Item(o, true).name().equals(name)) out.put(o);
        }
        out.put(j);
        Scheduler.prefs(c).edit().putString("my_presets", out.toString()).apply();
    }

    public static void removeMine(Context c, String name) {
        JSONArray m = mine(c);
        JSONArray out = new JSONArray();
        for (int i = 0; i < m.length(); i++) {
            JSONObject o = m.optJSONObject(i);
            if (o != null && !new Item(o, true).name().equals(name)) out.put(o);
        }
        Scheduler.prefs(c).edit().putString("my_presets", out.toString()).apply();
    }

    /** Télécharge la liste publiée en arrière-plan (silencieux en cas d'échec). */
    public static void refresh(Context c, Runnable done) {
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(ONLINE_URL).openConnection();
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                con.setUseCaches(false);
                if (con.getResponseCode() == 200) {
                    String s;
                    try (InputStream in = con.getInputStream()) {
                        s = readAll(in);
                    }
                    new JSONObject(s).getJSONArray("presets"); // vérifie que c'est valide
                    Scheduler.prefs(app).edit().putString("presets_cache", s).apply();
                }
                con.disconnect();
            } catch (Exception ignored) {
            }
            if (done != null) main.post(done);
        }).start();
    }

    private static String readAll(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append('\n');
        }
        return sb.toString();
    }
}
