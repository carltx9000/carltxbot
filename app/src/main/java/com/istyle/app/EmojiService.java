package com.istyle.app;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Parcelable;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Lê o texto visível na tela, acha os emojis, descobre onde cada um está desenhado
 * e cobre com o emoji estilo iPhone numa camada por cima de tudo (sem root).
 */
public class EmojiService extends AccessibilityService {
    private static final int MAX_NODES = 2500;
    private static final int MAX_ITEMS = 220;
    private static final long MIN_GAP_MS = 350;

    static volatile EmojiService running;
    static volatile String lastStats = "";
    static volatile long lastStatsAt;

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler bg;
    private WindowManager wm;
    private OverlayView overlay;
    private EmojiIndex index;
    private volatile boolean pending;
    private volatile int gen;
    private long lastScan;
    private int nodeCount;
    private int emojiNodes;
    private int noLoc;
    private int screenW;
    private int screenH;

    /** Chamado pelo app quando uma opção muda. */
    static void poke() {
        EmojiService s = running;
        if (s != null) s.main.post(() -> {
            if (!Prefs.emojiOn(s)) s.clearNow();
            s.schedule(50, true);
        });
    }

    /** Desenha um emoji grande no meio da tela por 3 s para provar que a camada funciona. */
    static boolean test(Context c) {
        final EmojiService s = running;
        if (s == null || s.overlay == null) return false;
        s.main.post(() -> {
            Bitmap b = s.index.bitmap("1f600");
            if (b == null || s.overlay == null) return;
            DisplayMetrics dm = s.getResources().getDisplayMetrics();
            float side = dm.widthPixels * 0.4f;
            Item it = new Item();
            it.bmp = b;
            float cx = dm.widthPixels / 2f;
            float cy = dm.heightPixels / 2f;
            it.dst = new RectF(cx - side / 2, cy - side / 2, cx + side / 2, cy + side / 2);
            final ArrayList<Item> one = new ArrayList<>();
            one.add(it);
            s.gen++;
            s.overlay.setItems(one);
            s.main.postDelayed(() -> {
                if (s.overlay != null) s.overlay.setItems(null);
                s.schedule(50, true);
            }, 3000);
        });
        return true;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        running = this;
        index = EmojiIndex.get(this);
        thread = new HandlerThread("istyle-scan");
        thread.start();
        bg = new Handler(thread.getLooper());
        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        overlay = new OverlayView(this);
        overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        if (Build.VERSION.SDK_INT >= 28) {
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        try {
            wm.addView(overlay, lp);
        } catch (Exception ignored) {
        }
        schedule(200, true);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || !Prefs.emojiOn(this)) return;
        switch (e.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_SCROLLED:
                clearNow();
                schedule(90, true);
                break;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
            case AccessibilityEvent.TYPE_WINDOWS_CHANGED:
                clearNow();
                schedule(150, true);
                break;
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
                CharSequence pkg = e.getPackageName();
                if (pkg != null && pkg.toString().equals(getPackageName())) break;
                schedule(120, false);
                break;
            default:
                break;
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        running = null;
        gen++;
        if (bg != null) bg.removeCallbacksAndMessages(null);
        if (thread != null) thread.quitSafely();
        try {
            if (overlay != null) wm.removeView(overlay);
        } catch (Exception ignored) {
        }
        overlay = null;
        return super.onUnbind(intent);
    }

    // ---------------------------------------------------------------- agendamento

    private void clearNow() {
        gen++;
        if (overlay != null) overlay.setItems(null);
    }

    /** extend=true reinicia a contagem (rolagem); false só agenda se ainda não houver uma. */
    private void schedule(long delay, boolean extend) {
        if (bg == null) return;
        if (extend) {
            bg.removeCallbacks(scan);
            pending = true;
            bg.postDelayed(scan, delay);
        } else if (!pending) {
            pending = true;
            bg.postDelayed(scan, delay);
        }
    }

    private final Runnable scan = new Runnable() {
        @Override
        public void run() {
            pending = false;
            try {
                scanNow();
            } catch (Throwable ignored) {
            }
        }
    };

    // ---------------------------------------------------------------- varredura

    private static final class Raw {
        RectF r;
        Bitmap bmp;
    }

    private void scanNow() throws InterruptedException {
        if (overlay == null) return;
        if (!Prefs.emojiOn(this)) {
            main.post(this::clearNow);
            return;
        }
        long wait = MIN_GAP_MS - (System.currentTimeMillis() - lastScan);
        if (wait > 0) Thread.sleep(wait);
        lastScan = System.currentTimeMillis();
        final int myGen = gen;

        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;

        final boolean cover = Prefs.cover(this);
        Shot sh = (cover && Build.VERSION.SDK_INT >= 30) ? startShot() : null;

        ArrayList<Raw> raws = new ArrayList<>();
        nodeCount = 0;
        emojiNodes = 0;
        noLoc = 0;
        List<AccessibilityWindowInfo> wins = getWindows();
        boolean any = false;
        int winCount = wins == null ? 0 : wins.size();
        if (wins != null) {
            for (AccessibilityWindowInfo w : wins) {
                if (w.getType() == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue;
                AccessibilityNodeInfo root = w.getRoot();
                if (root == null) continue;
                any = true;
                walk(root, raws, 0);
            }
        }
        if (!any) {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) walk(root, raws, 0);
        }

        if (myGen != gen) return;
        final String base = "janelas: " + winCount + " · textos lidos: " + nodeCount
                + " · textos com emoji: " + emojiNodes + " · emojis posicionados: " + raws.size()
                + " · sem posição (o app não informa): " + noLoc;
        if (raws.isEmpty()) {
            lastStats = base;
            lastStatsAt = System.currentTimeMillis();
            main.post(() -> {
                if (myGen == gen && overlay != null) overlay.setItems(null);
            });
            return;
        }

        Bitmap shot = null;
        if (sh != null) {
            shot = awaitShot(sh);
            if (shot == null && myGen == gen) {
                Thread.sleep(300);
                shot = awaitShot(startShot());
            }
        }
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;

        float scale = Prefs.scale(this) / 100f;
        ArrayList<Item> items = new ArrayList<>(raws.size());
        for (Raw rw : raws) {
            Item it = new Item();
            it.bmp = rw.bmp;
            float side = rw.r.width() * scale;
            float cx = rw.r.centerX();
            float cy = rw.r.centerY() + side * 0.02f;
            it.dst = new RectF(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);
            if (cover) {
                int top;
                int bot;
                if (shot != null) {
                    top = modeColor(shot, rw.r, Math.round(rw.r.top) + 1);
                    bot = modeColor(shot, rw.r, Math.round(rw.r.bottom) - 2);
                } else if (Build.VERSION.SDK_INT < 30) {
                    top = bot = night ? 0xFF121212 : 0xFFFFFFFF;
                } else {
                    top = 0;
                    bot = 0;
                }
                if (top != 0 || bot != 0) {
                    float padX = Math.max(2f, rw.r.width() * 0.10f);
                    float padY = Math.max(1f, rw.r.height() * 0.06f);
                    it.patch = new RectF(rw.r.left - padX, rw.r.top - padY, rw.r.right + padX, rw.r.bottom + padY);
                    it.paint = new Paint();
                    it.paint.setShader(new LinearGradient(0, it.patch.top, 0, it.patch.bottom, top, bot, Shader.TileMode.CLAMP));
                }
            }
            items.add(it);
        }
        lastStats = base + " · captura de tela: " + (shot != null ? "ok" : (cover ? "falhou/indisponível" : "desligada"));
        lastStatsAt = System.currentTimeMillis();
        if (shot != null) shot.recycle();

        main.post(() -> {
            if (myGen == gen && overlay != null) overlay.setItems(items);
        });
    }

    private void walk(AccessibilityNodeInfo n, List<Raw> out, int depth) {
        if (n == null || depth > 70 || nodeCount++ > MAX_NODES || out.size() >= MAX_ITEMS) return;
        if (!n.isVisibleToUser()) return;
        CharSequence t = n.getText();
        CharSequence pkg = n.getPackageName();
        boolean mine = pkg != null && pkg.toString().equals(getPackageName());
        if (!mine && t != null && t.length() > 0 && t.length() < 5000 && !n.isPassword()) {
            List<EmojiIndex.Match> ms = index.find(t);
            if (ms != null) {
                emojiNodes++;
                locate(n, t, ms, out);
            }
        }
        int c = n.getChildCount();
        for (int i = 0; i < c; i++) {
            AccessibilityNodeInfo ch = n.getChild(i);
            if (ch != null) {
                walk(ch, out, depth + 1);
                ch.recycle();
            }
        }
    }

    @SuppressWarnings("deprecation")
    private void locate(AccessibilityNodeInfo n, CharSequence text, List<EmojiIndex.Match> ms, List<Raw> out) {
        int minS = ms.get(0).start;
        int maxE = ms.get(ms.size() - 1).end;
        int len = maxE - minS;
        if (len <= 0 || len > AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_MAX_LENGTH) return;
        Bundle args = new Bundle();
        args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_START_INDEX, minS);
        args.putInt(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_ARG_LENGTH, len);
        if (!n.refreshWithExtraData(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY, args)) {
            noLoc++;
            return;
        }
        Parcelable[] arr = n.getExtras().getParcelableArray(AccessibilityNodeInfo.EXTRA_DATA_TEXT_CHARACTER_LOCATION_KEY);
        if (arr == null) {
            noLoc++;
            return;
        }
        for (EmojiIndex.Match m : ms) {
            RectF u = null;
            for (int k = m.start; k < m.end; k++) {
                int idx = k - minS;
                if (idx < 0 || idx >= arr.length || !(arr[idx] instanceof RectF)) continue;
                RectF r = (RectF) arr[idx];
                if (r.isEmpty()) continue;
                if (u == null) u = new RectF(r);
                else u.union(r);
            }
            if (u == null || u.width() < 6 || u.height() < 6) continue;
            if (u.right < 0 || u.bottom < 0 || u.left > screenW || u.top > screenH) continue;
            // o retângulo costuma vir mais estreito que o emoji de verdade: garante largura mínima
            if (u.width() < u.height() * 0.9f) u.right = u.left + u.height() * 0.9f;
            if (u.width() > u.height() * 3f) continue; // medida suspeita
            Bitmap b = index.bitmap(m.file);
            if (b == null) continue;
            Raw rw = new Raw();
            rw.r = u;
            rw.bmp = b;
            out.add(rw);
            if (out.size() >= MAX_ITEMS) return;
        }
    }

    // ---------------------------------------------------------------- captura (Android 11+)

    private final java.util.concurrent.Executor shotExec = java.util.concurrent.Executors.newSingleThreadExecutor();

    private static final class Shot {
        volatile Bitmap bmp;
        final CountDownLatch done = new CountDownLatch(1);
    }

    @android.annotation.TargetApi(30)
    private Shot startShot() {
        final Shot sh = new Shot();
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, shotExec, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult r) {
                    try {
                        Bitmap hw = Bitmap.wrapHardwareBuffer(r.getHardwareBuffer(), r.getColorSpace());
                        if (hw != null) {
                            sh.bmp = hw.copy(Bitmap.Config.ARGB_8888, false);
                            hw.recycle();
                        }
                        r.getHardwareBuffer().close();
                    } catch (Throwable ignored) {
                    }
                    sh.done.countDown();
                }

                @Override
                public void onFailure(int errorCode) {
                    sh.done.countDown();
                }
            });
        } catch (Throwable t) {
            sh.done.countDown();
        }
        return sh;
    }

    private Bitmap awaitShot(Shot sh) {
        try {
            sh.done.await(700, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        return sh.bmp;
    }

    private static boolean close(int a, int b) {
        return Math.abs(Color.red(a) - Color.red(b)) <= 12
                && Math.abs(Color.green(a) - Color.green(b)) <= 12
                && Math.abs(Color.blue(a) - Color.blue(b)) <= 12;
    }

    /** Cor mais comum numa linha horizontal do retângulo (o fundo atrás do emoji). */
    private static int modeColor(Bitmap s, RectF r, int y) {
        int w = s.getWidth();
        int h = s.getHeight();
        y = Math.max(0, Math.min(h - 1, y));
        final int n = 7;
        int[] cols = new int[n];
        for (int i = 0; i < n; i++) {
            int x = Math.round(r.left + 1 + (r.width() - 2) * i / (n - 1f));
            x = Math.max(0, Math.min(w - 1, x));
            cols[i] = s.getPixel(x, y);
        }
        int best = 0;
        int bi = 0;
        for (int i = 0; i < n; i++) {
            int cnt = 0;
            for (int j = 0; j < n; j++) if (close(cols[i], cols[j])) cnt++;
            if (cnt > best) {
                best = cnt;
                bi = i;
            }
        }
        return cols[bi] | 0xFF000000;
    }

    // ---------------------------------------------------------------- desenho

    static final class Item {
        Bitmap bmp;
        RectF dst;
        RectF patch;
        Paint paint;
    }

    static final class OverlayView extends View {
        private List<Item> items;
        private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final int[] loc = new int[2];

        OverlayView(Context c) {
            super(c);
        }

        void setItems(List<Item> list) {
            if (list == null && items == null) return;
            items = list;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            List<Item> list = items;
            if (list == null) return;
            getLocationOnScreen(loc);
            canvas.translate(-loc[0], -loc[1]);
            for (Item it : list) {
                if (it.patch != null && it.paint != null) canvas.drawRect(it.patch, it.paint);
                canvas.drawBitmap(it.bmp, null, it.dst, bmpPaint);
            }
        }
    }
}
