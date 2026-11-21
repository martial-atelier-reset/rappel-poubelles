package com.atelierreset.poubelles;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Écran de sonnerie : clignote jaune / violet, s'arrête en glissant vers la droite. */
public class AlarmActivity extends Activity {

    private final Handler h = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private FrameLayout track;
    private TextView emoji, title, sub, thumb;
    private int mask;
    private boolean phase;
    private boolean done;
    private float startX;

    private final Runnable blink = new Runnable() {
        @Override
        public void run() {
            phase = !phase;
            applyColors();
            h.postDelayed(this, 450);
        }
    };

    /** Bouton OFF (écran qui s'éteint) : silence jusqu'à la prochaine relance. */
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            if (done) return;
            done = true;
            h.removeCallbacksAndMessages(null);
            Scheduler.silence(AlarmActivity.this);
            finish();
        }
    };

    private final Runnable autoClose = new Runnable() {
        @Override
        public void run() {
            finish();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        mask = getIntent().getIntExtra("mask", Scheduler.YELLOW);

        root = new FrameLayout(this);

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        center.setPadding(dp(24), dp(24), dp(24), dp(160));

        emoji = label("🗑️", 96, false);
        title = label(Scheduler.title(mask), 34, true);
        sub = label("Poubelle dehors ? Glisse le bouton du bas vers la droite.\n\nBouton OFF du téléphone = silence\njusqu'à la prochaine relance.", 18, false);
        sub.setPadding(0, dp(16), 0, 0);
        center.addView(emoji);
        center.addView(title);
        center.addView(sub);
        root.addView(center, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Glissière en bas de l'écran
        track = new FrameLayout(this);
        GradientDrawable tb = new GradientDrawable();
        tb.setColor(0x66000000);
        tb.setCornerRadius(dp(40));
        track.setBackground(tb);

        TextView hint = new TextView(this);
        hint.setText("glisse vers la droite  ›››");
        hint.setTextColor(0xFFFFFFFF);
        hint.setTextSize(18);
        hint.setGravity(Gravity.CENTER);
        track.addView(hint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        thumb = new TextView(this);
        thumb.setText("➜");
        thumb.setTextSize(34);
        thumb.setTypeface(Typeface.DEFAULT_BOLD);
        thumb.setTextColor(0xFF000000);
        thumb.setGravity(Gravity.CENTER);
        GradientDrawable thb = new GradientDrawable();
        thb.setColor(0xFFFFFFFF);
        thb.setCornerRadius(dp(36));
        thumb.setBackground(thb);
        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(dp(72), dp(72),
                Gravity.START | Gravity.CENTER_VERTICAL);
        tlp.setMargins(dp(4), 0, dp(4), 0);
        track.addView(thumb, tlp);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(80), Gravity.BOTTOM);
        lp.setMargins(dp(24), 0, dp(24), dp(56));
        root.addView(track, lp);

        track.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                return onTrackTouch(e);
            }
        });

        setContentView(root);

        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenOff, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(screenOff, f);
        }

        applyColors();
        h.post(blink);
        h.postDelayed(autoClose, Scheduler.RING_MS);
    }

    private boolean onTrackTouch(MotionEvent e) {
        float max = track.getWidth() - thumb.getWidth() - dp(8);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = e.getRawX();
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - startX;
                thumb.setTranslationX(Math.max(0, Math.min(dx, max)));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!done && max > 0 && thumb.getTranslationX() >= max * 0.85f) {
                    done = true;
                    confirm();
                } else {
                    thumb.animate().translationX(0).setDuration(200).start();
                }
                return true;
            default:
                return false;
        }
    }

    private void confirm() {
        h.removeCallbacksAndMessages(null);
        Scheduler.dismiss(this);
        Toast.makeText(this, "Bravo ! 👍 Poubelle sortie, rappel arrêté.", Toast.LENGTH_LONG).show();
        finish();
    }

    private void applyColors() {
        int bg;
        int txt;
        if (mask == (Scheduler.YELLOW | Scheduler.BLACK)) {
            bg = phase ? Scheduler.COLOR_YELLOW : Scheduler.COLOR_VIOLET;
            txt = phase ? 0xFF000000 : 0xFFFFFFFF;
        } else if (mask == Scheduler.YELLOW) {
            bg = phase ? Scheduler.COLOR_YELLOW : 0xFF3A3000;
            txt = phase ? 0xFF000000 : Scheduler.COLOR_YELLOW;
        } else {
            bg = phase ? Scheduler.COLOR_VIOLET : 0xFF1A0620;
            txt = 0xFFFFFFFF;
        }
        root.setBackgroundColor(bg);
        emoji.setTextColor(txt);
        title.setTextColor(txt);
        sub.setTextColor(txt);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        mask = i.getIntExtra("mask", mask);
        title.setText(Scheduler.title(mask));
        h.removeCallbacks(autoClose);
        h.postDelayed(autoClose, Scheduler.RING_MS);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        // Volontairement rien : il faut glisser vers la droite.
        Toast.makeText(this, "Glisse le bouton vers la droite 👉", Toast.LENGTH_SHORT).show();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try {
            unregisterReceiver(screenOff);
        } catch (IllegalArgumentException ignored) {
        }
        super.onDestroy();
    }

    private TextView label(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
