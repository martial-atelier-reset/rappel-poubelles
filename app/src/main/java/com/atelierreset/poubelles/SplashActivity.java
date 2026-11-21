package com.atelierreset.poubelles;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** Écran d'ouverture : l'image de la poubelle pendant 1,5 s (une touche pour passer). */
public class SplashActivity extends Activity {

    private static final long DUREE_MS = 1500;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean parti;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFFC3E2F7);

        ImageView img = new ImageView(this);
        img.setImageResource(R.drawable.splash);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        root.addView(img, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView nom = new TextView(this);
        nom.setText("Rappel Poubelles");
        nom.setTextSize(30);
        nom.setTypeface(Typeface.DEFAULT_BOLD);
        nom.setTextColor(0xFF1E4FA8);
        nom.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        lp.bottomMargin = Math.round(80 * getResources().getDisplayMetrics().density);
        root.addView(nom, lp);

        root.setOnClickListener(v -> ouvrir());
        setContentView(root);
        h.postDelayed(this::ouvrir, DUREE_MS);
    }

    private void ouvrir() {
        if (parti) return;
        parti = true;
        h.removeCallbacksAndMessages(null);
        startActivity(new Intent(this, MainActivity.class));
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        finish();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
