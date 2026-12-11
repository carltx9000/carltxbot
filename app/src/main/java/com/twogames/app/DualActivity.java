package com.twogames.app;

import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * Roda dois apps instalados cada um em um display virtual próprio (desenhado dentro desta tela).
 * O botão do topo alterna qual dos dois aparece, sem fechar o outro.
 */
public class DualActivity extends Activity {

    private static final int VD_FLAGS = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
            | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
            | 64; // SUPPORTS_TOUCH (oculto)

    private final String[] pkg = new String[2];
    private final String[] name = new String[2];
    private final String[] comp = new String[2];
    private final TextureView[] tv = new TextureView[2];
    private final VirtualDisplay[] vd = new VirtualDisplay[2];
    private final Surface[] surf = new Surface[2];
    private int active = 0;
    private int dpi;
    private Button swap;
    private HandlerThread ht;
    private Handler bg;
    private volatile String prevResizable = "";
    private volatile String prevNonResizable = "";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        dpi = getResources().getDisplayMetrics().densityDpi;

        if (!Sh.ready()) {
            Toast.makeText(this, "Shizuku não está pronto", Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        PackageManager pm = getPackageManager();
        try {
            for (int i = 0; i < 2; i++) {
                pkg[i] = getIntent().getStringExtra("p" + i);
                Intent li = pm.getLaunchIntentForPackage(pkg[i]);
                comp[i] = li.getComponent().flattenToShortString();
                name[i] = pm.getApplicationLabel(pm.getApplicationInfo(pkg[i], 0)).toString();
            }
        } catch (Exception e) {
            Toast.makeText(this, "Aplicativo não encontrado", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        ht = new HandlerThread("tg-bg");
        ht.start();
        bg = new Handler(ht.getLooper());
        // Faz o Android aceitar apps que não são redimensionáveis em displays extras.
        bg.post(() -> {
            prevResizable = Sh.run("settings get global force_resizable_activities").trim();
            prevNonResizable = Sh.run("settings get global enable_non_resizable_multi_window").trim();
            Sh.run("settings put global force_resizable_activities 1; "
                    + "settings put global enable_non_resizable_multi_window 1");
        });

        buildUi();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF1F1A3D);
        bar.setPadding(dp(6), dp(4), dp(6), dp(4));

        Button back = barBtn("◀");
        swap = barBtn("");
        Button close = barBtn("✕");
        back.setOnClickListener(v -> sendBack());
        swap.setOnClickListener(v -> doSwap());
        close.setOnClickListener(v -> finish());

        bar.addView(back, new LinearLayout.LayoutParams(dp(52), dp(44)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, dp(44), 1f);
        sl.leftMargin = dp(6);
        sl.rightMargin = dp(6);
        bar.addView(swap, sl);
        bar.addView(close, new LinearLayout.LayoutParams(dp(52), dp(44)));

        FrameLayout area = new FrameLayout(this);
        for (int i = 0; i < 2; i++) {
            final int idx = i;
            tv[i] = new TextureView(this);
            tv[i].setSurfaceTextureListener(listener(idx));
            tv[i].setOnTouchListener((v, e) -> {
                if (vd[idx] == null) return true;
                final MotionEvent copy = MotionEvent.obtain(e);
                final int id = vd[idx].getDisplay().getDisplayId();
                bg.post(() -> {
                    Inj.touch(copy, id);
                    copy.recycle();
                });
                return true;
            });
        }
        // O que está por último fica por cima: começa mostrando o app 1.
        area.addView(tv[1], new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        area.addView(tv[0], new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(area, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        updateSwapLabel();
    }

    private TextureView.SurfaceTextureListener listener(final int i) {
        return new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                startDisplay(i, st, w, h);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                st.setDefaultBufferSize(w, h);
                if (vd[i] != null) vd[i].resize(w, h, dpi);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
            }
        };
    }

    private void startDisplay(final int i, SurfaceTexture st, int w, int h) {
        if (vd[i] != null || bg == null) return;
        st.setDefaultBufferSize(w, h);
        surf[i] = new Surface(st);
        try {
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            vd[i] = dm.createVirtualDisplay("TwoGames-" + i, w, h, dpi, surf[i], VD_FLAGS);
        } catch (Throwable t) {
            vd[i] = null;
        }
        if (vd[i] == null) {
            Toast.makeText(this, "Não foi possível criar o display do app " + (i + 1),
                    Toast.LENGTH_LONG).show();
            return;
        }
        final int id = vd[i].getDisplay().getDisplayId();
        bg.post(() -> Sh.run("am start --display " + id + " -n '" + comp[i] + "'"));
    }

    private void doSwap() {
        active = 1 - active;
        tv[active].bringToFront();
        updateSwapLabel();
    }

    private void updateSwapLabel() {
        swap.setText("⇄  Trocar para: " + name[1 - active]);
    }

    private void sendBack() {
        if (vd[active] == null || bg == null) return;
        final int id = vd[active].getDisplay().getDisplayId();
        bg.post(() -> Inj.key(KeyEvent.KEYCODE_BACK, id));
    }

    @Override
    public void onBackPressed() {
        // O "voltar" do sistema vai para o app que está aparecendo; para sair, use o ✕.
        sendBack();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (bg == null) return;
        final VirtualDisplay[] vds = vd.clone();
        final Surface[] ss = surf.clone();
        final String pr = prevResizable;
        final String pn = prevNonResizable;
        bg.post(() -> {
            // Encerra os dois apps antes de liberar os displays, para não irem parar na tela principal.
            Sh.run("am force-stop " + pkg[0] + "; am force-stop " + pkg[1]);
            String c1 = restore("force_resizable_activities", pr);
            String c2 = restore("enable_non_resizable_multi_window", pn);
            if (!c1.isEmpty() || !c2.isEmpty()) Sh.run(c1 + (c1.isEmpty() ? "" : "; ") + c2);
            for (VirtualDisplay v : vds) if (v != null) v.release();
            for (Surface s : ss) if (s != null) s.release();
        });
        bg.getLooper().quitSafely();
    }

    private static String restore(String key, String prev) {
        if (prev == null || prev.isEmpty() || prev.startsWith("ERR")) return "";
        if (prev.equals("null")) return "settings delete global " + key;
        return "settings put global " + key + " " + prev;
    }

    private Button barBtn(String text) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setPadding(dp(8), 0, dp(8), 0);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0xFF6C3CE0);
        g.setCornerRadius(dp(12));
        b.setBackground(g);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
