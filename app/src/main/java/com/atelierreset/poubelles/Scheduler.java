package com.atelierreset.poubelles;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.GregorianCalendar;
import java.util.Locale;

/** Calcul des jours de collecte, programmation des alarmes et sonnerie. */
public final class Scheduler {

    public static final int YELLOW = 1;
    public static final int BLACK = 2;

    public static final int COLOR_YELLOW = 0xFFFFD600;
    public static final int COLOR_VIOLET = 0xFF8E24AA;

    /** Durée d'une sonnerie avant de se taire jusqu'à la relance suivante. */
    public static final long RING_MS = 60_000L;

    /** Au maximum, les relances s'arrêtent 8 h après le premier rappel. */
    private static final long MAX_REPEAT_WINDOW_MS = 8L * 60 * 60 * 1000;

    static final String CHANNEL = "rappel_poubelles_v1";
    static final int NOTIF_ID = 42;

    public static final String[] DAYS =
            {"Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche"};

    private Scheduler() {}

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("reglages", Context.MODE_PRIVATE);
    }

    /** Calendrier à la française : semaine du lundi, numérotation ISO (comme les calendriers de collecte). */
    public static Calendar cal() {
        Calendar c = new GregorianCalendar(Locale.FRANCE);
        c.setFirstDayOfWeek(Calendar.MONDAY);
        c.setMinimalDaysInFirstWeek(4);
        return c;
    }

    public static int isoWeek(long t) {
        Calendar c = cal();
        c.setTimeInMillis(t);
        return c.get(Calendar.WEEK_OF_YEAR);
    }

    /** 0 = lundi ... 6 = dimanche */
    static int dayIndex(Calendar c) {
        return (c.get(Calendar.DAY_OF_WEEK) + 5) % 7;
    }

    /** Choix "Quelles semaines ?" : 0 toutes, 1 paires, 2 impaires, 3 une sur deux à partir d'une date. */
    public static final int PAR_EVERY_2_FROM_DATE = 3;

    static LocalDate toDate(Calendar c) {
        return LocalDate.of(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static long mondayEpoch(LocalDate d) {
        return d.minusDays(d.getDayOfWeek().getValue() - 1).toEpochDay();
    }

    /** k = "y" (jaune) ou "b" (noire). */
    static boolean matches(SharedPreferences p, String k, Calendar day) {
        if (!p.getBoolean(k + "_on", false)) return false;
        if (p.getInt(k + "_day", 0) != dayIndex(day)) return false;
        int par = p.getInt(k + "_par", 0);
        if (par == PAR_EVERY_2_FROM_DATE) {
            // Une semaine sur deux, comptée à partir d'un vrai jour de passage :
            // la semaine 53 ne pose plus de problème.
            long ref = p.getLong(k + "_ref", -1);
            if (ref < 0) return false;
            long weeks = (mondayEpoch(toDate(day)) - mondayEpoch(LocalDate.ofEpochDay(ref))) / 7;
            return Math.floorMod(weeks, 2) == 0;
        }
        int w = day.get(Calendar.WEEK_OF_YEAR);
        return par == 0 || (par == 1 && w % 2 == 0) || (par == 2 && w % 2 == 1);
    }

    static int binsFor(SharedPreferences p, Calendar day) {
        int m = 0;
        if (matches(p, "y", day)) m |= YELLOW;
        if (matches(p, "b", day)) m |= BLACK;
        // Collectes décalées (jours fériés) : on retire la date normale, on ajoute la nouvelle.
        long e = toDate(day).toEpochDay();
        List<long[]> ex = loadEx(p);
        for (long[] x : ex) if (x[1] == e) m &= ~(int) x[0];
        for (long[] x : ex) {
            if (x[2] != e) continue;
            int bits = (int) x[0];
            if ((bits & YELLOW) != 0 && p.getBoolean("y_on", false)) m |= YELLOW;
            if ((bits & BLACK) != 0 && p.getBoolean("b_on", false)) m |= BLACK;
        }
        return m;
    }

    // ------------------------------------------------ collectes décalées

    /** Chaque entrée : {poubelles, date normale (epochDay), nouvelle date (epochDay, ou -1 si annulée)}. */
    public static List<long[]> loadEx(SharedPreferences p) {
        List<long[]> l = new ArrayList<>();
        String s = p.getString("ex", "");
        for (String it : s.split(";")) {
            if (it.isEmpty()) continue;
            String[] a = it.split(",");
            if (a.length != 3) continue;
            try {
                l.add(new long[]{Long.parseLong(a[0]), Long.parseLong(a[1]), Long.parseLong(a[2])});
            } catch (NumberFormatException ignored) {
            }
        }
        l.sort((x, y) -> Long.compare(x[1], y[1]));
        return l;
    }

    public static void saveEx(SharedPreferences p, List<long[]> l) {
        StringBuilder b = new StringBuilder();
        for (long[] x : l) {
            if (b.length() > 0) b.append(';');
            b.append(x[0]).append(',').append(x[1]).append(',').append(x[2]);
        }
        p.edit().putString("ex", b.toString()).apply();
    }

    public static String fmtDay(long epochDay) {
        return DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.FRANCE)
                .format(LocalDate.ofEpochDay(epochDay));
    }

    /** Prochain rappel strictement après 'after' : {heure, poubelles}, ou null s'il n'y en a pas. */
    public static long[] findNext(Context ctx, long after) {
        SharedPreferences p = prefs(ctx);
        int hh = p.getInt("r_hour", 19);
        int mm = p.getInt("r_min", 0);
        for (int off = 0; off <= 22; off++) {
            Calendar day = cal();
            day.setTimeInMillis(after);
            day.add(Calendar.DAY_OF_YEAR, off);
            int mask = binsFor(p, day);
            if (mask == 0) continue;
            Calendar r = (Calendar) day.clone();
            r.add(Calendar.DAY_OF_YEAR, -1); // la veille du passage
            r.set(Calendar.HOUR_OF_DAY, hh);
            r.set(Calendar.MINUTE, mm);
            r.set(Calendar.SECOND, 0);
            r.set(Calendar.MILLISECOND, 0);
            if (r.getTimeInMillis() > after) return new long[]{r.getTimeInMillis(), mask};
        }
        return null;
    }

    static long deadlineFor(Context ctx, long ringTime) {
        SharedPreferences p = prefs(ctx);
        Calendar d = cal();
        d.setTimeInMillis(ringTime);
        d.set(Calendar.HOUR_OF_DAY, p.getInt("s_hour", 23));
        d.set(Calendar.MINUTE, p.getInt("s_min", 0));
        d.set(Calendar.SECOND, 0);
        d.set(Calendar.MILLISECOND, 0);
        if (d.getTimeInMillis() <= ringTime) d.add(Calendar.DAY_OF_YEAR, 1);
        return Math.min(d.getTimeInMillis(), ringTime + MAX_REPEAT_WINDOW_MS);
    }

    // ---------------------------------------------------------------- alarmes

    private static PendingIntent alarmPi(Context c, int mask, boolean repeat) {
        Intent i = new Intent(c, AlarmReceiver.class)
                .putExtra("mask", mask)
                .putExtra("repeat", repeat);
        return PendingIntent.getBroadcast(c, 1, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    public static boolean canExact(Context c) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        return am.canScheduleExactAlarms();
    }

    static void setAlarm(Context c, long when, int mask, boolean repeat) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent op = alarmPi(c, mask, repeat);
        if (canExact(c)) {
            PendingIntent show = PendingIntent.getActivity(c, 3, new Intent(c, MainActivity.class),
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
            am.setAlarmClock(new AlarmManager.AlarmClockInfo(when, show), op);
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, op);
        }
        prefs(c).edit()
                .putLong("next_time", when)
                .putInt("next_mask", mask)
                .putBoolean("next_repeat", repeat)
                .apply();
    }

    static void cancelAlarm(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        am.cancel(alarmPi(c, 0, false));
        prefs(c).edit().remove("next_time").apply();
    }

    /** Programme le prochain rappel normal (annule les relances en cours). */
    public static void scheduleNext(Context c) {
        prefs(c).edit().putBoolean("cur_active", false).apply();
        long[] n = findNext(c, System.currentTimeMillis());
        if (n == null) cancelAlarm(c);
        else setAlarm(c, n[0], (int) n[1], false);
    }

    /** À l'ouverture de l'appli : ne touche pas à une série de relances en cours. */
    public static void ensureScheduled(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        boolean repeating = p.getBoolean("cur_active", false) && now < p.getLong("cur_deadline", 0);
        if (!repeating) scheduleNext(c);
    }

    /** Après un redémarrage du téléphone ou un changement d'heure. */
    public static void restore(Context c) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (p.getBoolean("cur_active", false) && now + 60_000L < p.getLong("cur_deadline", 0)) {
            setAlarm(c, now + 60_000L, p.getInt("cur_mask", YELLOW), true);
        } else {
            scheduleNext(c);
        }
    }

    /** Appelé quand l'alarme se déclenche. */
    public static void onAlarm(Context c, int mask, boolean repeat) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis();
        if (!repeat) {
            p.edit()
                    .putBoolean("cur_active", true)
                    .putInt("cur_mask", mask)
                    .putLong("cur_deadline", deadlineFor(c, now))
                    .apply();
        } else if (!p.getBoolean("cur_active", false)) {
            // Déjà confirmé entre-temps.
            scheduleNext(c);
            return;
        }
        ring(c, mask);
        long next = now + p.getInt("interval", 30) * 60_000L;
        if (next < p.getLong("cur_deadline", 0)) {
            setAlarm(c, next, mask, true);
        } else {
            scheduleNext(c);
        }
    }

    /** Bouton OFF : coupe la sonnerie en cours, mais la relance programmée reste prévue. */
    public static void silence(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(NOTIF_ID);
    }

    /** L'utilisateur a glissé vers la droite : poubelle sortie. */
    public static void dismiss(Context c) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.cancel(NOTIF_ID);
        scheduleNext(c);
    }

    // ---------------------------------------------------------------- sonnerie

    /** Le son d'un canal Android ne peut plus changer : chaque nouvelle sonnerie = nouveau canal. */
    static String channelId(Context c) {
        return prefs(c).getString("channel_id", CHANNEL);
    }

    /** Sonnerie choisie, ou null pour l'alarme par défaut du téléphone. */
    public static Uri soundUri(Context c) {
        String s = prefs(c).getString("sound_uri", null);
        return s == null ? null : Uri.parse(s);
    }

    public static void setSound(Context c, Uri u) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.deleteNotificationChannel(channelId(c));
        prefs(c).edit()
                .putString("sound_uri", u == null ? null : u.toString())
                .putString("channel_id", "rappel_poubelles_" + System.currentTimeMillis())
                .apply();
        ensureChannel(c, nm);
    }

    static void ensureChannel(Context c, NotificationManager nm) {
        String id = channelId(c);
        if (nm.getNotificationChannel(id) != null) return;
        NotificationChannel ch = new NotificationChannel(id, "Rappels poubelles",
                NotificationManager.IMPORTANCE_HIGH);
        Uri u = soundUri(c);
        if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        if (u == null) u = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
        ch.setSound(u, new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build());
        ch.enableVibration(true);
        ch.setVibrationPattern(new long[]{0, 800, 400, 800, 400});
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        ch.setBypassDnd(true);
        nm.createNotificationChannel(ch);
    }

    public static void ring(Context c, int mask) {
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        ensureChannel(c, nm);
        Intent i = new Intent(c, AlarmActivity.class)
                .putExtra("mask", mask)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
        PendingIntent fs = PendingIntent.getActivity(c, 2, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(c, channelId(c))
                .setSmallIcon(R.drawable.ic_stat_bin)
                .setContentTitle(title(mask))
                .setContentText("Ouvre et glisse vers la droite quand c'est fait (bouton OFF = silence jusqu'à la relance)")
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setAutoCancel(false)
                .setColor(mask == YELLOW ? COLOR_YELLOW : COLOR_VIOLET)
                .setContentIntent(fs)
                .setFullScreenIntent(fs, true)
                .setTimeoutAfter(RING_MS);
        Notification n = b.build();
        n.flags |= Notification.FLAG_INSISTENT; // le son tourne en boucle
        nm.cancel(NOTIF_ID);
        nm.notify(NOTIF_ID, n);
    }

    // ---------------------------------------------------------------- textes

    public static String title(int mask) {
        if (mask == (YELLOW | BLACK)) return "Sors les poubelles JAUNE et NOIRE !";
        if (mask == YELLOW) return "Sors la poubelle JAUNE !";
        return "Sors la poubelle NOIRE !";
    }

    public static String describe(int mask) {
        if (mask == (YELLOW | BLACK)) return "jaune + noire";
        if (mask == YELLOW) return "jaune";
        return "noire";
    }

    public static String formatDate(long t) {
        return new SimpleDateFormat("EEEE d MMMM 'à' HH:mm", Locale.FRANCE).format(t);
    }
}
