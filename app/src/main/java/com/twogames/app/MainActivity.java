package com.twogames.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {

    private static class Item {
        String pkg;
        String label;
        Drawable icon;
    }

    private final String[] pkg = new String[2];
    private final String[] label = new String[2];
    private final Button[] pick = new Button[2];
    private Button run, perm;
    private TextView status;
    private SharedPreferences sp;

    private final Shizuku.OnBinderReceivedListener onBinder = () -> runOnUiThread(this::refresh);
    private final Shizuku.OnBinderDeadListener onDead = () -> runOnUiThread(this::refresh);
    private final Shizuku.OnRequestPermissionResultListener onPerm =
            (code, result) -> runOnUiThread(this::refresh);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("tg", MODE_PRIVATE);
        PackageManager pm = getPackageManager();
        for (int i = 0; i < 2; i++) {
            String p = sp.getString("p" + i, null);
            if (p == null) continue;
            try {
                label[i] = pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString();
                pkg[i] = p;
            } catch (Exception ignored) {
            }
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24), dp(56), dp(24), dp(24));

        TextView title = new TextView(this);
        title.setText("Two Games");
        title.setTextColor(Color.WHITE);
        title.setTextSize(32);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title, lp(0));

        TextView sub = new TextView(this);
        sub.setText("Escolha dois aplicativos instalados e rode os dois aqui dentro.");
        sub.setTextColor(0xFFB9B2E0);
        sub.setTextSize(14);
        root.addView(sub, lp(4));

        for (int i = 0; i < 2; i++) {
            final int slot = i;
            pick[i] = mkBtn(0xFF2E2660);
            pick[i].setOnClickListener(v -> choose(slot));
            root.addView(pick[i], lp(i == 0 ? 32 : 12));
        }

        run = mkBtn(0xFF7C4DFF);
        run.setText("▶  Executar");
        run.setTypeface(Typeface.DEFAULT_BOLD);
        run.setOnClickListener(v -> start());
        root.addView(run, lp(20));

        status = new TextView(this);
        status.setTextColor(0xFFB9B2E0);
        status.setTextSize(13);
        root.addView(status, lp(20));

        perm = mkBtn(0xFF3A3380);
        perm.setText("Permitir no Shizuku");
        perm.setOnClickListener(v -> {
            try {
                Shizuku.requestPermission(1);
            } catch (Throwable t) {
                Toast.makeText(this, "Shizuku indisponível", Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(perm, lp(8));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(0xFF14102A);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);

        Shizuku.addBinderReceivedListenerSticky(onBinder);
        Shizuku.addBinderDeadListener(onDead);
        Shizuku.addRequestPermissionResultListener(onPerm);
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Shizuku.removeBinderReceivedListener(onBinder);
        Shizuku.removeBinderDeadListener(onDead);
        Shizuku.removeRequestPermissionResultListener(onPerm);
    }

    private void refresh() {
        for (int i = 0; i < 2; i++) {
            pick[i].setText(label[i] == null
                    ? (i == 0 ? "Selecionar primeiro aplicativo" : "Selecionar segundo aplicativo")
                    : (i + 1) + "º aplicativo: " + label[i]);
        }
        boolean running = Sh.running();
        boolean ready = Sh.ready();
        if (!running) {
            status.setText("⚠ O Shizuku não está ativo. Abra o Shizuku, inicie-o "
                    + "(depuração sem fio) e volte aqui.");
        } else if (!ready) {
            status.setText("Falta permitir o Two Games no Shizuku.");
        } else {
            status.setText("✓ Shizuku pronto.");
        }
        perm.setVisibility(running && !ready ? View.VISIBLE : View.GONE);
        boolean ok = ready && label[0] != null && label[1] != null;
        run.setEnabled(ok);
        run.setAlpha(ok ? 1f : 0.4f);
    }

    private void start() {
        if (pkg[0] == null || pkg[1] == null) return;
        if (pkg[0].equals(pkg[1])) {
            Toast.makeText(this, "Escolha dois aplicativos diferentes", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, DualActivity.class)
                .putExtra("p0", pkg[0]).putExtra("p1", pkg[1]));
    }

    private void choose(final int slot) {
        final PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        final List<Item> items = new ArrayList<>();
        for (ResolveInfo r : pm.queryIntentActivities(q, 0)) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            Item it = new Item();
            it.pkg = r.activityInfo.packageName;
            it.label = r.loadLabel(pm).toString();
            it.icon = r.loadIcon(pm);
            items.add(it);
        }
        Collections.sort(items, (a, c) -> a.label.compareToIgnoreCase(c.label));

        ListView lv = new ListView(this);
        lv.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int p) { return items.get(p); }
            @Override public long getItemId(int p) { return p; }

            @Override
            public View getView(int p, View convert, ViewGroup parent) {
                LinearLayout row;
                if (convert == null) {
                    row = new LinearLayout(MainActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(16), dp(8), dp(16), dp(8));
                    ImageView iv = new ImageView(MainActivity.this);
                    row.addView(iv, new LinearLayout.LayoutParams(dp(40), dp(40)));
                    TextView tv = new TextView(MainActivity.this);
                    tv.setTextSize(16);
                    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    l.leftMargin = dp(14);
                    row.addView(tv, l);
                } else {
                    row = (LinearLayout) convert;
                }
                Item it = items.get(p);
                ((ImageView) row.getChildAt(0)).setImageDrawable(it.icon);
                ((TextView) row.getChildAt(1)).setText(it.label);
                return row;
            }
        });

        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(slot == 0 ? "Primeiro aplicativo" : "Segundo aplicativo")
                .setView(lv)
                .create();
        lv.setOnItemClickListener((parent, v, pos, id) -> {
            Item it = items.get(pos);
            pkg[slot] = it.pkg;
            label[slot] = it.label;
            sp.edit().putString("p" + slot, it.pkg).apply();
            dlg.dismiss();
            refresh();
        });
        dlg.show();
    }

    private Button mkBtn(int color) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(16));
        b.setBackground(g);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        return b;
    }

    private LinearLayout.LayoutParams lp(int topDp) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l.topMargin = dp(topDp);
        return l;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
