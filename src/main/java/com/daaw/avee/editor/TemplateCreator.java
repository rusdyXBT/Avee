package com.daaw.avee.editor;

import com.daaw.avee.comp.Visualizer.CustomComposition;
import com.daaw.avee.comp.Visualizer.CustomPropertiesList;
import com.daaw.avee.Common.Vec2f;
import com.daaw.avee.comp.Visualizer.CustomScene;
import com.daaw.avee.comp.Visualizer.Elements.Base.MVariableFloat;
import java.util.ArrayList;
import java.util.List;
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
    public static final String[] STYLE_IDS = {"kartu", "waveform", "kartu-spectrum", "kartu-3d"};
    public static final String[] STYLE_LABELS = {
            "Kartu + Partikel + Teks",
            "Waveform + Judul/Artis",
            "Kartu + Spectrum Melingkar",
            "Kartu 3D Kalem Melayang",
    };
    private static final int[] STYLE_BASE_PRESET = {2, 8, 5, 2};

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
        if (idx == 3) applyKartu3d(scene);
        return scene;
    }

    // --- Gaya kartu-3d: kartu slab miring berlapis (bayangan + sisi tebal +
    // glow lantai) melayang lambat kontinu (ConstantShake kecil, bukan
    // beat/jedag-jedug), background + partikel diam, spectrum + judul/artis
    // tetap jalan. Dirakit dari elemen preset kartu yang sama.
    private static void setMeasure(CustomPropertiesList el, String key,
                                   String what, float a, float b) {
        CustomPropertiesList child = el.getChild(key);
        child.putEmptyChild("measureWhat", what, "misc", new String[]{what});
        child.putPropertyFloatAsRange("A", a, "misc", 0.0f, 2.0f);
        child.putPropertyFloatAsRange("B", b, "misc", 0.0f, 2.0f);
    }

    private static CustomPropertiesList cardClone(CustomComposition comp,
            CustomPropertiesList src, String name, float px, float py,
            float sx, float sy, float[] color, float rot, float opacity,
            boolean blur, String customImage, boolean desaturate, boolean floaty) {
        CustomPropertiesList e = comp.createDataEntryClonedFrom(src);
        e.setCustomizationName(name);
        e.putPropertyVec2fValue("position", new Vec2f(px, py));
        e.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        e.putPropertyVec2fValue("scale", new Vec2f(sx, sy));
        e.putPropertyBoolValue("scaleIsUniform", sx == sy);
        e.putPropertyFloatValue("rotation", rot);
        e.putPropertyArray4fValue("Color", color);
        e.putPropertyArray4fValue("ColorTo", color);
        e.putPropertyFloatValue("opacityStrength", opacity);
        e.putPropertyBoolValue("keepAspectRatio", false);
        e.putPropertyBoolValue("blurEnabled", blur);
        e.putPropertyIntValue("blurRadius", 14);
        if (customImage != null) e.putPropertyStringValue("customImage", customImage);
        if (desaturate) {
            e.putPropertyMVariableFloatValue("saturation",
                    MVariableFloat.CreateConstantFloat(0.0f));
        }
        if (floaty) {
            // Melayang kecil kontinu: posisi +-1% layar, rotasi halus,
            // kecepatan rendah; tidak mengikuti beat sama sekali.
            setMeasure(e, "MeasurePos", "ConstantShake", 0.35f, 0.25f);
            setMeasure(e, "measureRot", "ConstantShakeRotLess", 0.05f, 0.20f);
        }
        return e;
    }

    private static void applyKartu3d(CustomScene scene) {
        if (scene.getEntryCount() < 2) return;
        CustomComposition comp0 = scene.getEntry(0);
        CustomComposition comp1 = scene.getEntry(1);
        if (comp0 == null || comp0.getEntryCount() < 7) return;
        CustomPropertiesList audio = comp0.getData(0);
        CustomPropertiesList bgSrc = comp0.getData(1);
        CustomPropertiesList cardSrc = comp0.getData(2);
        CustomPropertiesList blur = comp0.getData(3);
        CustomPropertiesList particles = comp0.getData(5);
        CustomPropertiesList logo = comp0.getData(6);

        CustomPropertiesList bg = comp0.createDataEntryClonedFrom(bgSrc);
        bg.setCustomizationName("Background Diam");
        bg.putPropertyStringValue("customImage", "internalres:white");
        float[] bgColor = {0.58f, 0.65f, 0.16f, 1.0f};
        bg.putPropertyArray4fValue("Color", bgColor);
        bg.putPropertyArray4fValue("ColorTo", bgColor);
        bg.putPropertyVec2fValue("scale", new Vec2f(1.0f, 1.0f));
        bg.putPropertyBoolValue("scaleIsUniform", false);
        bg.putPropertyBoolValue("keepAspectRatio", false);

        CustomPropertiesList bgAlbum = comp0.createDataEntryClonedFrom(bgSrc);
        bgAlbum.setCustomizationName("Background Album Blur Diam");
        bgAlbum.putPropertyVec2fValue("scale", new Vec2f(1.0f, 1.0f));
        bgAlbum.putPropertyBoolValue("scaleIsUniform", false);
        bgAlbum.putPropertyBoolValue("keepAspectRatioAndCropToFit", true);
        bgAlbum.putPropertyFloatValue("opacityStrength", 0.22f);
        bgAlbum.putPropertyBoolValue("blurEnabled", true);
        bgAlbum.putPropertyIntValue("blurRadius", 20);
        float[] bgAlbumColor = {0.58f, 0.5f, 0.45f, 0.6f};
        bgAlbum.putPropertyArray4fValue("Color", bgAlbumColor);
        bgAlbum.putPropertyArray4fValue("ColorTo", bgAlbumColor);

        CustomPropertiesList glow = cardClone(comp0, cardSrc, "Glow Lantai",
                0.5f, 0.61f, 0.95f, 0.22f,
                new float[]{0.52f, 0.9f, 0.55f, 0.45f}, 0.0f, 0.5f, true,
                "internalres:particle_circle_blur4", false, false);
        CustomPropertiesList shadow = cardClone(comp0, cardSrc, "Bayangan Kartu",
                0.522f, 0.465f, 0.92f, 0.28f,
                new float[]{0.58f, 0.6f, 0.04f, 0.7f}, -3.0f, 1.0f, true,
                null, true, true);
        CustomPropertiesList edge = cardClone(comp0, cardSrc, "Sisi Kartu 3D",
                0.513f, 0.447f, 0.92f, 0.28f,
                new float[]{0.58f, 0.55f, 0.14f, 1.0f}, -3.0f, 1.0f, false,
                null, true, true);
        CustomPropertiesList card = cardClone(comp0, cardSrc, "Kartu 3D Kalem",
                0.5f, 0.435f, 0.92f, 0.28f,
                new float[]{0.0f, 0.0f, 1.0f, 1.0f}, -3.0f, 1.0f, false,
                null, false, true);

        blur.putPropertyBoolValue("showUnblurredContentUnder", true);
        blur.putPropertyFloatValue("blurRadius", 1.2f);
        blur.putPropertyIntValue("color", -16711681);

        // Partikel diam seperti bintang: kecepatan + gravitasi nol.
        particles.putPropertyFloatValue("Speed", 0.0f);
        particles.putPropertyFloatValue("speedRandom", 0.0f);
        particles.putPropertyVec2fValue("gravity", new Vec2f(0.0f, 0.0f));
        particles.putPropertyFloatValue("lifetime", 10.0f);
        particles.putPropertyFloatValue("spawnTime", 0.05f);
        particles.putPropertyIntValue("CountLimit", 120);
        particles.putEmptyChild("SpawnArea", "Rectangle", "0_general",
                new String[]{"HorizontalLine", "Rectangle"});
        particles.putPropertyFloatValue("particleScale", 1.2f);
        particles.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.3f));

        List<CustomPropertiesList> order = new ArrayList<>();
        order.add(audio); order.add(bg); order.add(bgAlbum); order.add(glow);
        order.add(shadow); order.add(edge); order.add(card); order.add(blur);
        order.add(particles); order.add(logo);
        for (int i = 0; i < order.size(); i++) comp0.setEntry(i, order.get(i));
        while (comp0.getEntryCount() > order.size()) {
            comp0.removeEntry(comp0.getEntryCount() - 1);
        }

        if (comp1 != null) {
            for (int i = 0; i < comp1.getEntryCount(); i++) {
                CustomPropertiesList el = comp1.getData(i);
                if (el == null) continue;
                if ("Bars".equals(el.getTypeName(""))) {
                    el.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.69f));
                    el.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
                    el.putPropertyVec2fValue("scale", new Vec2f(0.92f, 0.7f));
                    el.putPropertyFloatValue("heightScale", 1.8f);
                } else if ("Text".equals(el.getTypeName(""))) {
                    el.putPropertyIntValue("color", -1);
                }
            }
        }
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
