package com.istyle.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.ImageSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int BG = 0xFF0F0A1F;
    private static final int CARD = 0xFF1B1530;
    private static final int ACCENT = 0xFF8B5CF6;
    private static final int MUTED = 0xFFB8AEDB;

    private Typeface tf;
    private Typeface tfBold;
    private LinearLayout root;
    private TextView status;
    private TextView previewOut;
    private TextView fontPreview;
    private LinearLayout fontRows;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String slug = Prefs.font(this);
        tf = slug.isEmpty() ? Typeface.DEFAULT : Fonts.regular(this, slug);
        tfBold = slug.isEmpty() ? Typeface.DEFAULT_BOLD : Fonts.bold(this, slug);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        sv.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        sv.addView(root, new ViewGroup.LayoutParams(-1, -2));
        setContentView(sv);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    // ------------------------------------------------------------------ UI

    private void build() {
        root.addView(text("iStyle", 34, true, Color.WHITE));
        root.addView(text("Emojis estilo iPhone em qualquer app + fontes bonitas", 14, false, MUTED));

        // ---- Emojis
        LinearLayout c1 = card();
        c1.addView(text("😀 Emojis iPhone", 20, true, Color.WHITE));
        status = text("", 14, false, MUTED);
        status.setPadding(0, dp(6), 0, dp(4));
        c1.addView(status);
        c1.addView(btn("1) Ativar nas configurações de Acessibilidade", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        if (Build.VERSION.SDK_INT >= 33) {
            c1.addView(btn("Se estiver bloqueado: liberar configurações restritas", v -> {
                Toast.makeText(this, "Toque nos 3 pontinhos (⋮) no canto e escolha \"Permitir configurações restritas\"", Toast.LENGTH_LONG).show();
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()));
                startActivity(i);
            }));
        }
        c1.addView(sw("Trocar emojis por emojis iPhone", Prefs.emojiOn(this), (v, on) -> {
            Prefs.sp(this).edit().putBoolean("emoji_on", on).apply();
            EmojiService.poke();
        }));
        Switch cover = sw("Esconder o emoji original (usa captura de tela, Android 11+)", Prefs.cover(this), (v, on) -> {
            Prefs.sp(this).edit().putBoolean("cover", on).apply();
            EmojiService.poke();
        });
        c1.addView(cover);

        final TextView sizeLbl = text("Tamanho do emoji: " + Prefs.scale(this) + "%", 14, false, MUTED);
        sizeLbl.setPadding(0, dp(10), 0, 0);
        c1.addView(sizeLbl);
        SeekBar sb = new SeekBar(this);
        sb.setMax(50);
        sb.setProgress(Prefs.scale(this) - 80);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                sizeLbl.setText("Tamanho do emoji: " + (p + 80) + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                Prefs.sp(MainActivity.this).edit().putInt("scale", s.getProgress() + 80).apply();
                EmojiService.poke();
            }
        });
        c1.addView(sb);

        c1.addView(text("Teste (digite emojis aqui):", 13, false, MUTED));
        EditText in = new EditText(this);
        in.setText("Oi 😀😂🥰 👍🏽 👨‍👩‍👧‍👦 🇧🇷 ❤️🔥✨ 🎮🍕");
        in.setTextColor(Color.WHITE);
        in.setTypeface(tf);
        in.setTextSize(16);
        c1.addView(in);
        previewOut = text("", 26, false, Color.WHITE);
        previewOut.setPadding(0, dp(6), 0, 0);
        c1.addView(previewOut);
        in.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b2, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b2, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                renderPreview(e);
            }
        });
        renderPreview(in.getText());
        c1.addView(text("Nesse teste os emojis são desenhados pelo próprio app. Nos outros apps, quem desenha é o serviço de acessibilidade depois que você ativar.", 12, false, MUTED));

        // ---- Fontes
        LinearLayout c2 = card();
        c2.addView(text("🔤 Fontes", 20, true, Color.WHITE));
        fontPreview = text("", 22, false, Color.WHITE);
        fontPreview.setPadding(0, dp(8), 0, dp(8));
        c2.addView(fontPreview);
        fontRows = new LinearLayout(this);
        fontRows.setOrientation(LinearLayout.VERTICAL);
        c2.addView(fontRows);
        refreshFonts();
        c2.addView(btn("Aplicar no sistema inteiro (precisa de root)", v -> confirmApply()));
        c2.addView(btn("Remover fonte do sistema (root)", v -> runRoot(false)));
        c2.addView(btn("Exportar arquivos .ttf da fonte escolhida", v -> exportFont()));
        c2.addView(text("Sem root, o Android não deixa nenhum app trocar a fonte do sistema. A fonte escolhida vale para este app; para o resto do celular use o root (módulo Magisk/KernelSU criado pelo botão acima) ou exporte o .ttf e importe no app de temas/fontes do seu aparelho, se ele tiver essa opção.", 12, false, MUTED));
    }

    private void refreshFonts() {
        fontRows.removeAllViews();
        String cur = Prefs.font(this);
        fontRows.addView(fontRow("", "Padrão do sistema", cur.isEmpty()));
        for (Fonts.Fam f : Fonts.list(this)) fontRows.addView(fontRow(f.slug, f.name, f.slug.equals(cur)));
        String name = "Padrão do sistema";
        for (Fonts.Fam f : Fonts.list(this)) if (f.slug.equals(cur)) name = f.name;
        fontPreview.setTypeface(cur.isEmpty() ? Typeface.DEFAULT : Fonts.regular(this, cur));
        fontPreview.setText(name + "\nAa Bb Cc 0123456789\nO rato roeu a roupa do rei de Roma ✨");
    }

    private View fontRow(final String slug, String name, boolean selected) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(12));
        g.setColor(selected ? 0xFF2D2352 : 0x00000000);
        g.setStroke(dp(selected ? 2 : 1), selected ? ACCENT : 0xFF3A2F66);
        row.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
        row.setLayoutParams(lp);
        TextView n = text(name + (selected ? "  ✓" : ""), 12, false, MUTED);
        row.addView(n);
        TextView s = new TextView(this);
        s.setText("Aa Bonito 123 — Olá, mundo!");
        s.setTextSize(20);
        s.setTextColor(Color.WHITE);
        s.setTypeface(slug.isEmpty() ? Typeface.DEFAULT : Fonts.regular(this, slug));
        row.addView(s);
        row.setOnClickListener(v -> {
            Prefs.sp(this).edit().putString("font", slug).apply();
            refreshFonts();
            Toast.makeText(this, "Fonte escolhida. O app usa ela na próxima abertura.", Toast.LENGTH_SHORT).show();
        });
        return row;
    }

    // ------------------------------------------------------------------ ações

    private void renderPreview(CharSequence in) {
        EmojiIndex ix = EmojiIndex.get(this);
        SpannableStringBuilder sb = new SpannableStringBuilder(in);
        List<EmojiIndex.Match> ms = ix.find(in);
        int size = Math.round(previewOut.getTextSize() * 1.15f);
        if (ms != null) {
            for (EmojiIndex.Match m : ms) {
                Bitmap bm = ix.bitmap(m.file);
                if (bm == null) continue;
                BitmapDrawable d = new BitmapDrawable(getResources(), bm);
                d.setBounds(0, 0, size, size);
                sb.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BASELINE), m.start, m.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        previewOut.setText(sb);
    }

    private void updateStatus() {
        boolean on = EmojiService.running != null;
        if (!on) {
            String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            on = s != null && s.contains(getPackageName() + "/");
        }
        status.setText(on ? "✅ Serviço ativo — os emojis da tela estão sendo trocados."
                : "⚠️ Serviço desligado. Toque em ativar, escolha \"iStyle\" e ligue.");
    }

    private void confirmApply() {
        final String slug = Prefs.font(this);
        if (slug.isEmpty()) {
            Toast.makeText(this, "Escolha uma fonte primeiro.", Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Trocar fonte do sistema")
                .setMessage("Vai criar um módulo Magisk/KernelSU que substitui as fontes do sistema (precisa de root). Dá para remover depois pelo botão \"Remover\". Continuar?")
                .setPositiveButton("Aplicar", (d, w) -> runRoot(true))
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void runRoot(final boolean apply) {
        final String slug = Prefs.font(this);
        Toast.makeText(this, "Executando… aceite o pedido de root se aparecer.", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            final String res = apply ? RootFonts.apply(this, slug) : RootFonts.remove();
            runOnUiThread(() -> new AlertDialog.Builder(this).setMessage(res).setPositiveButton("OK", null).show());
        }).start();
    }

    private void exportFont() {
        String slug = Prefs.font(this);
        if (slug.isEmpty()) {
            Toast.makeText(this, "Escolha uma fonte primeiro.", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            File dir = new File(getCacheDir(), "fonts");
            dir.mkdirs();
            ArrayList<Uri> uris = new ArrayList<>();
            String[] kinds = Fonts.hasBold(this, slug) ? new String[]{"regular", "bold"} : new String[]{"regular"};
            for (String k : kinds) {
                File out = new File(dir, slug + "_" + k + ".ttf");
                try (InputStream in = getAssets().open("fonts/" + slug + "_" + k + ".ttf");
                     OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[16384];
                    int r;
                    while ((r = in.read(buf)) > 0) os.write(buf, 0, r);
                }
                uris.add(FileProvider.getUriForFile(this, getPackageName() + ".files", out));
            }
            Intent it = new Intent(Intent.ACTION_SEND_MULTIPLE);
            it.setType("*/*");
            it.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(it, "Exportar fonte"));
        } catch (Exception e) {
            Toast.makeText(this, "Falha ao exportar: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------------ helpers de UI

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(bold ? tfBold : tf);
        return t;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(16), dp(16), dp(16), dp(16));
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(20));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        root.addView(c, lp);
        return c;
    }

    private Button btn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(14);
        b.setTypeface(tfBold);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{ACCENT, 0xFFEC4899});
        g.setCornerRadius(dp(14));
        b.setBackground(g);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private Switch sw(String label, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(Color.WHITE);
        s.setTypeface(tf);
        s.setTextSize(14);
        s.setChecked(on);
        s.setOnCheckedChangeListener(l);
        s.setPadding(0, dp(10), 0, dp(4));
        return s;
    }
}
