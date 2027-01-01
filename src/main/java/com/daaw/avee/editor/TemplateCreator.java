package com.daaw.avee.editor;

import com.daaw.avee.comp.Visualizer.CustomComposition;
import com.daaw.avee.comp.Visualizer.CustomPropertiesList;
import com.daaw.avee.comp.Visualizer.CustomScene;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Bikin template baru dari nol: pilih nama, rasio kanvas, dan gaya starter,
 * lalu susun/edit elemennya di editor (Scene Hierarchy + Property Inspector)
 * dan simpan/export jadi .viz yang bisa di-import lagi.
 *
 * Gaya starter dirakit dari elemen preset bawaan yang skema propertinya
 * lengkap (AudioProvider, Image sampul, Bars, Text {Title}/{Artist},
 * Particles, efek), jadi template baru langsung tampil dan semua elemennya
 * bisa diedit, bukan scene kosong yang hitam. Template .viz lama milik
 * pengguna tidak disentuh sama sekali oleh kelas ini.
 */
public final class TemplateCreator {

    /** Pilihan rasio kanvas: {lebar, tinggi} + label. */
    public static final int[][] CANVAS_SIZES = {
            {720, 1280},
            {1280, 720},
            {1080, 1080},
            {1080, 1350},
    };
    public static final String[] CANVAS_LABELS = {
            "720x1280 (9:16 TikTok/Reels)",
            "1280x720 (16:9 Landscape)",
            "1080x1080 (1:1 Kotak)",
            "1080x1350 (4:5 Feed)",
    };

    /** Gaya starter: id CLI, label GUI, preset dasar elemennya. */
    public static final String[] STYLE_IDS = {"kartu", "waveform", "kartu-spectrum"};
    public static final String[] STYLE_LABELS = {
            "Kartu + Partikel + Teks",
            "Waveform + Judul/Artis",
            "Kartu + Spectrum Melingkar",
    };
    private static final int[] STYLE_BASE_PRESET = {2, 8, 5};

    private TemplateCreator() {
    }

    public static int styleIndex(String id) {
        if (id != null) {
            String s = id.trim().toLowerCase(java.util.Locale.ROOT);
            for (int i = 0; i < STYLE_IDS.length; i++) {
                if (STYLE_IDS[i].equals(s)) return i;
            }
            try {
                int n = Integer.parseInt(s);
                if (n >= 0 && n < STYLE_IDS.length) return n;
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    /** Parse "720x1280" -> {720,1280}; null bila tidak valid. */
    public static int[] parseSize(String text) {
        if (text == null) return null;
        String[] parts = text.trim().toLowerCase(java.util.Locale.ROOT).split("x");
        if (parts.length != 2) return null;
        try {
            int w = Integer.parseInt(parts[0].trim());
            int h = Integer.parseInt(parts[1].trim());
            if (w < 128 || h < 128 || w > 3840 || h > 3840) return null;
            return new int[]{w, h};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Buat scene template baru. Judul kosong diganti "Template Baru";
     * ukuran di luar batas dijepit ke rentang yang didukung preview/export.
     */
    public static CustomScene createStarterScene(String title, int width, int height, int styleIdx)
            throws IOException {
        int idx = Math.max(0, Math.min(STYLE_BASE_PRESET.length - 1, styleIdx));
        int preset = STYLE_BASE_PRESET[idx];
        String resPath = "/raw/visualizer_" + preset + ".json";
        String json;
        try (InputStream is = TemplateCreator.class.getResourceAsStream(resPath)) {
            if (is == null) throw new IOException("Starter preset not found: " + resPath);
            json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
        CustomScene scene = CustomScene.deserialize(json);
        if (scene == null || scene.getEntryCount() == 0) {
            throw new IOException("Failed to build starter template from preset " + preset);
        }

        String cleanTitle = (title == null || title.trim().isEmpty())
                ? "Template Baru" : title.trim();
        int w = Math.max(128, Math.min(3840, width));
        int h = Math.max(128, Math.min(3840, height));

        scene.setVersionId("10");
        scene.setBasedOnTemplate(-1);
        scene.setTemplateTitle(cleanTitle);
        scene.setCanvasSize(w, h);

        // Gaya waveform: teks judul/artis preset dasarnya tersembunyi,
        // template baru harus langsung kelihatan isinya.
        if (idx == 1) {
            for (int ci = 0; ci < scene.getEntryCount(); ci++) {
                CustomComposition comp = scene.getEntry(ci);
                if (comp == null) continue;
                for (int ei = 0; ei < comp.getEntryCount(); ei++) {
                    CustomPropertiesList el = comp.getData(ei);
                    if (el != null && "Text".equals(el.getTypeName(""))) {
                        el.putPropertyBoolValue("visible", true);
                    }
                }
            }
        }
        return scene;
    }

    /** Ringkasan satu baris buat log/status: judul, kanvas, gaya, elemen. */
    public static String describe(CustomScene scene, int styleIdx) {
        int elements = 0;
        for (int ci = 0; ci < scene.getEntryCount(); ci++) {
            CustomComposition comp = scene.getEntry(ci);
            if (comp != null) elements += comp.getEntryCount();
        }
        int idx = Math.max(0, Math.min(STYLE_IDS.length - 1, styleIdx));
        return scene.getTemplateTitle() + " | " + scene.getCanvasWidth() + "x" + scene.getCanvasHeight()
                + " | gaya " + STYLE_IDS[idx]
                + " | " + scene.getEntryCount() + " composition, " + elements + " elemen";
    }

    /**
     * CLI headless: --create-template &lt;out.viz&gt; [judul] [720x1280] [gaya]
     * Contoh: --create-template template-ku.viz "Kartu TikTok" 720x1280 kartu
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Usage: --create-template <out.viz> [title] [WxH] ["
                    + String.join("|", STYLE_IDS) + "]");
            System.exit(2);
        }
        File out = new File(args[0]);
        String title = args.length >= 2 ? args[1] : "Template Baru";
        int[] size = args.length >= 3 ? parseSize(args[2]) : CANVAS_SIZES[0];
        if (size == null) {
            System.err.println("Ukuran tidak valid: " + args[2] + " (contoh 720x1280)");
            System.exit(2);
        }
        int style = args.length >= 4 ? styleIndex(args[3]) : 0;
        CustomScene scene = createStarterScene(title, size[0], size[1], style);
        File parent = out.getAbsoluteFile().getParentFile();
        if (parent != null) parent.mkdirs();
        VizArchiveManager.saveViz(out, scene, null);
        System.out.println("CREATED " + out.getAbsolutePath());
        System.out.println(describe(scene, style));
    }
}
