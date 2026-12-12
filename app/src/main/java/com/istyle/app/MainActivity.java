package com.istyle.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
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

import java.util.List;

public class MainActivity extends Activity {
    private static final int BG = 0xFF0F0A1F;
    private static final int CARD = 0xFF1B1530;
    private static final int ACCENT = 0xFF8B5CF6;
    private static final int MUTED = 0xFFB8AEDB;

    private LinearLayout root;
    private TextView status;
    private TextView diag;
    private TextView previewOut;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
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

    private void build() {
        root.addView(text("iStyle", 34, true, Color.WHITE));
        root.addView(text("Emojis estilo iPhone em qualquer lugar do celular", 14, false, MUTED));

        LinearLayout c1 = card();
        c1.addView(text("😀 Emojis iPhone", 20, true, Color.WHITE));
        status = text("", 14, false, MUTED);
        status.setPadding(0, dp(6), 0, dp(4));
        c1.addView(status);
        c1.addView(btn("1) Ativar em Acessibilidade", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))));
        if (Build.VERSION.SDK_INT >= 33) {
            c1.addView(btn("Opção bloqueada? Liberar configurações restritas", v -> {
                Toast.makeText(this, "Na tela que abrir: toque nos 3 pontinhos (⋮) e em \"Permitir configurações restritas\"", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
            }));
        }
        c1.addView(btn("2) Testar: mostrar emoji grande na tela", v -> {
            if (!EmojiService.test(this)) {
                Toast.makeText(this, "O serviço ainda não está ativo.", Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, "Saia do app: o emoji aparece por 3 segundos.", Toast.LENGTH_LONG).show();
                moveTaskToBack(true);
            }
        }));
        c1.addView(sw("Trocar emojis por emojis iPhone", Prefs.emojiOn(this), (v, on) -> {
            Prefs.sp(this).edit().putBoolean("emoji_on", on).apply();
            EmojiService.poke();
        }));
        c1.addView(sw("Esconder o emoji original (usa captura de tela, Android 11+)", Prefs.cover(this), (v, on) -> {
            Prefs.sp(this).edit().putBoolean("cover", on).apply();
            EmojiService.poke();
        }));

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

        LinearLayout c2 = card();
        c2.addView(text("🔎 Diagnóstico", 18, true, Color.WHITE));
        c2.addView(text("Abra outro app com emojis (ex.: WhatsApp), volte aqui e toque em atualizar. Se algo não trocar, me mande este texto.", 12, false, MUTED));
        diag = text("", 13, false, Color.WHITE);
        diag.setPadding(0, dp(8), 0, 0);
        c2.addView(diag);
        c2.addView(btn("Atualizar diagnóstico", v -> updateStatus()));

        LinearLayout c3 = card();
        c3.addView(text("Teste de digitação", 16, true, Color.WHITE));
        EditText in = new EditText(this);
        in.setText("Oi 😀😂🥰 👍🏽 👨‍👩‍👧‍👦 🇧🇷 ❤️🔥✨ 🎮🍕");
        in.setTextColor(Color.WHITE);
        in.setTextSize(16);
        c3.addView(in);
        previewOut = text("", 26, false, Color.WHITE);
        previewOut.setPadding(0, dp(6), 0, 0);
        c3.addView(previewOut);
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
        c3.addView(text("Aqui o próprio app desenha os emojis. Nos outros apps (tela inicial, campos de texto, conversas) quem desenha é o serviço de Acessibilidade.\n\nObs.: o painel de emojis do teclado continua com os desenhos originais; o emoji só vira iPhone depois de aparecer como texto na tela.", 12, false, MUTED));
    }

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
        boolean running = EmojiService.running != null;
        boolean listed = false;
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (s != null) listed = s.contains(getPackageName() + "/");
        if (running) status.setText("✅ Serviço ativo — os emojis da tela estão sendo trocados.");
        else if (listed) status.setText("⚠️ Ligado nas configurações, mas o Android ainda não iniciou o serviço. Desligue e ligue de novo, ou reinicie o celular.");
        else status.setText("⚠️ Serviço desligado. Toque em ativar, escolha \"iStyle\" e ligue.");

        String d = "Serviço rodando: " + (running ? "sim" : "não");
        if (EmojiService.lastStatsAt == 0) {
            d += "\nNenhuma varredura ainda.";
        } else {
            long age = (System.currentTimeMillis() - EmojiService.lastStatsAt) / 1000;
            d += "\nÚltima varredura há " + age + " s:\n" + EmojiService.lastStats.replace(" · ", "\n");
        }
        d += "\nAndroid " + Build.VERSION.SDK_INT;
        diag.setText(d);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView text(String s, int sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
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
        s.setTextSize(14);
        s.setChecked(on);
        s.setOnCheckedChangeListener(l);
        s.setPadding(0, dp(10), 0, dp(4));
        return s;
    }
}
