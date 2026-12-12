package com.istyle.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Lista e carrega as fontes empacotadas em assets/fonts. */
final class Fonts {
    private Fonts() {}

    static final class Fam {
        final String slug;
        final String name;
        final boolean hasBold;

        Fam(String slug, String name, boolean hasBold) {
            this.slug = slug;
            this.name = name;
            this.hasBold = hasBold;
        }
    }

    private static final HashMap<String, Typeface> CACHE = new HashMap<>();
    private static List<Fam> LIST;

    static synchronized List<Fam> list(Context c) {
        if (LIST != null) return LIST;
        ArrayList<Fam> out = new ArrayList<>();
        AssetManager am = c.getApplicationContext().getAssets();
        try {
            String[] files = am.list("fonts");
            Set<String> set = new HashSet<>(Arrays.asList(files == null ? new String[0] : files));
            try (BufferedReader br = new BufferedReader(new InputStreamReader(am.open("fonts_index.txt"), "UTF-8"))) {
                String line;
                while ((line = br.readLine()) != null) {
                    int t = line.indexOf('\t');
                    if (t <= 0) continue;
                    String slug = line.substring(0, t).trim();
                    String name = line.substring(t + 1).trim();
                    if (!set.contains(slug + "_regular.ttf")) continue;
                    out.add(new Fam(slug, name, set.contains(slug + "_bold.ttf")));
                }
            }
        } catch (Exception ignored) {
        }
        LIST = out;
        return out;
    }

    static boolean hasBold(Context c, String slug) {
        for (Fam f : list(c)) if (f.slug.equals(slug)) return f.hasBold;
        return false;
    }

    static synchronized Typeface regular(Context c, String slug) {
        return load(c, slug, "regular", Typeface.DEFAULT);
    }

    static synchronized Typeface bold(Context c, String slug) {
        if (!hasBold(c, slug)) {
            Typeface r = regular(c, slug);
            return Typeface.create(r, Typeface.BOLD);
        }
        return load(c, slug, "bold", Typeface.DEFAULT_BOLD);
    }

    private static Typeface load(Context c, String slug, String kind, Typeface fallback) {
        if (slug == null || slug.isEmpty()) return fallback;
        String key = slug + "_" + kind;
        Typeface t = CACHE.get(key);
        if (t != null) return t;
        try {
            t = Typeface.createFromAsset(c.getApplicationContext().getAssets(), "fonts/" + key + ".ttf");
            CACHE.put(key, t);
            return t;
        } catch (Exception e) {
            return fallback;
        }
    }
}
