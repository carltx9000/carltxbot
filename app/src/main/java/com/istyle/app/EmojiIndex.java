package com.istyle.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Índice dos ~3.800 emojis (estilo Apple, 64px, WebP) e detector de emojis em textos.
 * Reconhece sequências completas: bandeiras, tons de pele, famílias (ZWJ), teclas etc.
 */
public final class EmojiIndex {
    private static final int MAX_SEQ = 12;
    private static EmojiIndex inst;

    public static final class Match {
        /** Índices UTF-16 [start, end) no texto original. */
        public final int start;
        public final int end;
        public final String file;

        Match(int start, int end, String file) {
            this.start = start;
            this.end = end;
            this.file = file;
        }
    }

    private final HashMap<String, String> map = new HashMap<>(12000);
    private final AssetManager assets;
    private final LruCache<String, Bitmap> cache = new LruCache<>(400);
    private int maxLen = 1;

    public static synchronized EmojiIndex get(Context c) {
        if (inst == null) inst = new EmojiIndex(c.getApplicationContext());
        return inst;
    }

    private EmojiIndex(Context c) {
        assets = c.getAssets();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(assets.open("emoji_index.txt"), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) {
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String key = line.substring(0, t);
                map.put(key, line.substring(t + 1).trim());
                int parts = 1;
                for (int i = 0; i < key.length(); i++) if (key.charAt(i) == '-') parts++;
                if (parts > maxLen) maxLen = parts;
            }
        } catch (Exception ignored) {
        }
        if (maxLen > MAX_SEQ) maxLen = MAX_SEQ;
    }

    private static boolean candidate(CharSequence s, int i, int cp, int n) {
        if ((cp >= 0x203C && cp <= 0x3299) || (cp >= 0x1F000 && cp <= 0x1FAFF)) return true;
        if (cp == 0xA9 || cp == 0xAE) return true;
        if (cp == '#' || cp == '*' || (cp >= '0' && cp <= '9')) {
            if (i + 1 >= n) return false;
            char nx = s.charAt(i + 1);
            return nx == 0xFE0F || nx == 0x20E3;
        }
        return false;
    }

    /** Devolve os emojis encontrados (ou null se não há nenhum). */
    public List<Match> find(CharSequence s) {
        if (s == null) return null;
        int n = s.length();
        ArrayList<Match> out = null;
        int[] cps = new int[MAX_SEQ];
        int[] ends = new int[MAX_SEQ];
        int i = 0;
        while (i < n) {
            int cp = Character.codePointAt(s, i);
            int cl = Character.charCount(cp);
            if (!candidate(s, i, cp, n)) {
                i += cl;
                continue;
            }
            int cnt = 0;
            int j = i;
            while (j < n && cnt < maxLen) {
                int c2 = Character.codePointAt(s, j);
                j += Character.charCount(c2);
                cps[cnt] = c2;
                ends[cnt] = j;
                cnt++;
            }
            String file = null;
            int used = 0;
            for (int len = cnt; len >= 1; len--) {
                String f = map.get(key(cps, len));
                if (f != null) {
                    file = f;
                    used = len;
                    break;
                }
            }
            if (file != null) {
                if (out == null) out = new ArrayList<>();
                out.add(new Match(i, ends[used - 1], file));
                i = ends[used - 1];
            } else {
                i += cl;
            }
        }
        return out;
    }

    private static String key(int[] cps, int len) {
        StringBuilder sb = new StringBuilder(len * 6);
        for (int k = 0; k < len; k++) {
            if (k > 0) sb.append('-');
            String h = Integer.toHexString(cps[k]);
            for (int p = h.length(); p < 4; p++) sb.append('0');
            sb.append(h);
        }
        return sb.toString();
    }

    public Bitmap bitmap(String file) {
        Bitmap b = cache.get(file);
        if (b != null) return b;
        try (InputStream in = assets.open("emoji/" + file + ".webp")) {
            b = BitmapFactory.decodeStream(in);
        } catch (Exception e) {
            return null;
        }
        if (b != null) cache.put(file, b);
        return b;
    }
}
