package com.istyle.app;

import android.content.Context;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;

/**
 * Troca a fonte do sistema criando um módulo Magisk/KernelSU (precisa de root).
 * Sem root o Android não permite que nenhum app troque a fonte do sistema.
 */
final class RootFonts {
    private RootFonts() {}

    private static final String APPLY =
            "MOD=/data/adb/modules/istyle_fonts\n"
            + "REG='%REG%'\n"
            + "BLD='%BLD%'\n"
            + "if [ ! -d /data/adb/modules ]; then echo 'ERRO: Magisk/KernelSU nao encontrado'; exit 3; fi\n"
            + "rm -rf \"$MOD\"\n"
            + "mkdir -p \"$MOD/system/fonts\"\n"
            + "printf 'id=istyle_fonts\\nname=iStyle Fontes\\nversion=1.0\\nversionCode=1\\nauthor=iStyle\\n"
            + "description=Fonte personalizada do iStyle\\n' > \"$MOD/module.prop\"\n"
            + "N=0\n"
            + "for f in /system/fonts/*; do\n"
            + "  b=$(basename \"$f\")\n"
            + "  case \"$b\" in\n"
            + "    *Mono*|*Num*|*Emoji*|*Symbol*|*Icon*|*Clock*) continue;;\n"
            + "    Roboto*|GoogleSans*|MiSans*|MiLan*|SysSans*|OplusSans*|OnePlusSans*|SamsungOne*|SECRoboto*|HarmonyOS_Sans*) ;;\n"
            + "    *) continue;;\n"
            + "  esac\n"
            + "  case \"$b\" in\n"
            + "    *Bold*|*Black*|*Heavy*) SRC=\"$BLD\";;\n"
            + "    *) SRC=\"$REG\";;\n"
            + "  esac\n"
            + "  cp \"$SRC\" \"$MOD/system/fonts/$b\" && N=$((N+1))\n"
            + "done\n"
            + "chown -R 0:0 \"$MOD\"\n"
            + "chmod -R 755 \"$MOD\"\n"
            + "chmod 644 \"$MOD\"/system/fonts/* \"$MOD/module.prop\" 2>/dev/null\n"
            + "chcon -R u:object_r:system_file:s0 \"$MOD/system\" 2>/dev/null\n"
            + "if [ \"$N\" = 0 ]; then echo 'Nenhuma fonte compativel encontrada em /system/fonts'; exit 4; fi\n"
            + "echo \"OK: $N arquivos de fonte substituidos. Reinicie o celular.\"\n";

    private static final String REMOVE =
            "if [ -d /data/adb/modules/istyle_fonts ]; then rm -rf /data/adb/modules/istyle_fonts; "
            + "echo 'Modulo removido. Reinicie o celular.'; else echo 'Nenhum modulo instalado.'; fi\n";

    static String apply(Context c, String slug) {
        try {
            File dir = new File(c.getCacheDir(), "fontmod");
            dir.mkdirs();
            File reg = new File(dir, "regular.ttf");
            File bld = new File(dir, "bold.ttf");
            copyAsset(c, "fonts/" + slug + "_regular.ttf", reg);
            if (Fonts.hasBold(c, slug)) copyAsset(c, "fonts/" + slug + "_bold.ttf", bld);
            else copyAsset(c, "fonts/" + slug + "_regular.ttf", bld);
            reg.setReadable(true, false);
            bld.setReadable(true, false);
            dir.setExecutable(true, false);
            String script = APPLY.replace("%REG%", reg.getAbsolutePath()).replace("%BLD%", bld.getAbsolutePath());
            return runSu(script);
        } catch (Exception e) {
            return "Falha: " + e.getMessage();
        }
    }

    static String remove() {
        try {
            return runSu(REMOVE);
        } catch (Exception e) {
            return "Falha: " + e.getMessage();
        }
    }

    private static void copyAsset(Context c, String asset, File dst) throws Exception {
        try (InputStream in = c.getAssets().open(asset); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        }
    }

    private static String runSu(String script) throws Exception {
        Process p;
        try {
            p = new ProcessBuilder("su").redirectErrorStream(true).start();
        } catch (Exception e) {
            return "Sem root: este celular não tem acesso root (su). A troca de fonte do sistema só funciona com root.";
        }
        try (OutputStream os = p.getOutputStream()) {
            os.write((script + "\nexit\n").getBytes("UTF-8"));
            os.flush();
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"))) {
            String line;
            while ((line = br.readLine()) != null) sb.append(line).append('\n');
        }
        int code = p.waitFor();
        String res = sb.toString().trim();
        if (res.isEmpty()) res = code == 0 ? "Concluído." : "Root negado ou falhou (código " + code + ").";
        return res;
    }
}
