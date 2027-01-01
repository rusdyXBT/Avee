package com.daaw.avee.editor;

import com.daaw.avee.comp.Visualizer.CustomComposition;
import com.daaw.avee.comp.Visualizer.CustomPropertiesList;
import com.daaw.avee.Common.Vec2f;
import com.daaw.avee.comp.Visualizer.CustomScene;
import com.daaw.avee.comp.Visualizer.Elements.Base.MVariableFloat;
import com.daaw.avee.comp.Visualizer.Elements.Base.MeasuredVar;
import com.daaw.avee.comp.Common.MeasureDefs;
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
            "Kartu 3D Beat (gerak ikut lagu)",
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

    // --- Gaya kartu-3d: kartu BENERAN 3D (elemen Card3D: rounded-box slab
    // berketebalan/sisi + perspektif kamera) yang gerak-gerak mengikuti
    // beat lagu seperti template visualizer umumnya: rotY goyang tiap beat,
    // rotX/rotZ shake organik beat, bounce posY, pulse zoom. Muka kartu =
    // composition 1 (panel + sampul album + judul/artis + spectrum bars).
    private static MVariableFloat mvar(Object... parts) {
        MVariableFloat result = null;
        for (int i = 0; i + 2 < parts.length; i += 3) {
            MeasuredVar mv = new MeasuredVar((String) parts[i],
                    ((Number) parts[i + 1]).floatValue(),
                    ((Number) parts[i + 2]).floatValue());
            result = result == null ? new MVariableFloat(mv)
                    : new MVariableFloat(result, mv);
        }
        return result;
    }

    private static void putMvar(CustomPropertiesList el, String key,
                                float min, float max, Object... parts) {
        el.putPropertyMVariableFloat(key, mvar(parts), "0_general", min, max);
    }

    private static void applyKartu3d(CustomScene scene) {
        if (scene.getEntryCount() < 2) return;
        CustomComposition comp0 = scene.getEntry(0);
        CustomComposition comp1 = scene.getEntry(1);
        if (comp0 == null || comp1 == null || comp0.getEntryCount() < 7
                || comp1.getEntryCount() < 3) return;
        CustomPropertiesList audio = comp0.getData(0);
        CustomPropertiesList bgSrc = comp0.getData(1);
        CustomPropertiesList coverSrc = comp0.getData(2);
        CustomPropertiesList blurSrc = comp0.getData(3);
        CustomPropertiesList particles = comp0.getData(5);
        CustomPropertiesList logo = comp0.getData(6);
        CustomPropertiesList artistSrc = comp1.getData(0);
        CustomPropertiesList titleSrc = comp1.getData(1);
        CustomPropertiesList bars = comp1.getData(2);

        // --- Composition 0: background album blur gelap + partikel + Card3D.
        CustomPropertiesList bgSolid = comp0.createDataEntryClonedFrom(bgSrc);
        bgSolid.setCustomizationName("Background Warna");
        bgSolid.putPropertyStringValue("customImage", "internalres:white");
        bgSolid.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.5f));
        bgSolid.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        bgSolid.putPropertyVec2fValue("scale", new Vec2f(1.0f, 1.0f));
        bgSolid.putPropertyBoolValue("scaleIsUniform", false);
        bgSolid.putPropertyBoolValue("keepAspectRatio", false);
        bgSolid.putPropertyBoolValue("blurEnabled", false);
        float[] bgSolidColor = {0.60f, 0.72f, 0.30f, 1.0f};
        bgSolid.putPropertyArray4fValue("Color", bgSolidColor);
        float[] bgSolidColorTo = {0.60f, 0.72f, 0.30f, 1.0f};
        bgSolid.putPropertyArray4fValue("ColorTo", bgSolidColorTo);
        bgSolid.putPropertyFloatValue("opacityStrength", 1.0f);

        CustomPropertiesList bg = comp0.createDataEntryClonedFrom(bgSrc);
        bg.setCustomizationName("Background Album Blur");
        bg.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.5f));
        bg.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        bg.putPropertyVec2fValue("scale", new Vec2f(1.15f, 1.15f));
        bg.putPropertyBoolValue("scaleIsUniform", false);
        bg.putPropertyBoolValue("keepAspectRatioAndCropToFit", true);
        bg.putPropertyBoolValue("blurEnabled", true);
        bg.putPropertyIntValue("blurRadius", 22);
        float[] bgColor = {0.0f, 0.0f, 1.0f, 0.55f};
        bg.putPropertyArray4fValue("Color", bgColor);
        bg.putPropertyArray4fValue("ColorTo", bgColor);
        bg.putPropertyFloatValue("opacityStrength", 0.50f);

        // Partikel naik pelan, kecepatan overall ikut beat.
        particles.putPropertyIntValue("CountLimit", 260);
        particles.putPropertyFloatValue("Speed", 26.0f);
        particles.putPropertyFloatValue("speedRandom", 18.0f);
        particles.putPropertyVec2fValue("gravity", new Vec2f(0.0f, 34.0f));
        particles.putPropertyFloatValue("particleScale", 1.5f);

        // Elemen Card3D fullscreen; kartunya sendiri digambar shader.
        CustomPropertiesList card = comp0.createDataEntryClonedFrom(blurSrc);
        card.putChildTypeValue("Card3D");
        card.setCustomizationName("Kartu 3D Beat");
        card.putPropertyStringValue("TargetImage", "composition:1");
        card.putPropertyStringValue("blendMode", "Alpha");
        card.putPropertyBoolValue("visible", true);
        card.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.5f));
        card.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        card.putPropertyVec2fValue("scale", new Vec2f(1.0f, 1.0f));
        card.putPropertyBoolValue("scaleIsUniform", false);
        card.putPropertyFloatValue("rotation", 0.0f);
        // Ukuran kartu: lebar 74% layar, tinggi 74% layar (aspek muka sama
        // dengan kanvas 9:16 jadi tekstur tidak melar), tebal jelas.
        putMvar(card, "cardW", 0.05f, 1.0f, MeasureDefs.Constant, 0.415f, 0.415f);
        putMvar(card, "cardH", 0.05f, 1.0f, MeasureDefs.Constant, 0.735f, 0.735f);
        putMvar(card, "cardT", 0.005f, 0.4f, MeasureDefs.Constant, 0.062f, 0.062f);
        putMvar(card, "corner", 0.0f, 0.2f, MeasureDefs.Constant, 0.055f, 0.055f);
        // Gerak beat: goyang Y tiap beat + shake organik, bounce, pulse.
        putMvar(card, "rotY", -1.6f, 1.6f,
                MeasureDefs.Constant, -0.48f, -0.48f,
                MeasureDefs.beat, 1.10f, 1.10f,
                MeasureDefs.beatCamShakeRotLess, 0.85f, 0.65f);
        putMvar(card, "rotX", -1.2f, 1.2f,
                MeasureDefs.Constant, 0.13f, 0.13f,
                MeasureDefs.beat, -0.38f, -0.38f,
                MeasureDefs.beatCamShakeRotLess, 0.55f, 0.85f);
        putMvar(card, "rotZ", -1.2f, 1.2f,
                MeasureDefs.Constant, -0.035f, -0.035f,
                MeasureDefs.beatCamShakeRotLess, 0.65f, 0.5f);
        putMvar(card, "posX", -1.0f, 1.0f,
                MeasureDefs.Constant, 0.0f, 0.0f,
                MeasureDefs.beatCamShakeLess, 0.55f, 0.7f);
        putMvar(card, "posY", -1.0f, 1.0f,
                MeasureDefs.Constant, 0.0f, 0.0f,
                MeasureDefs.beat, 0.30f, 0.30f);
        putMvar(card, "zoom", 0.3f, 2.5f,
                MeasureDefs.Constant, 1.55f, 1.55f,
                MeasureDefs.beat, 0.55f, 0.55f);
        putMvar(card, "sideR", 0.0f, 1.0f, MeasureDefs.Constant, 0.04f, 0.04f);
        putMvar(card, "sideG", 0.0f, 1.0f, MeasureDefs.Constant, 0.38f, 0.38f);
        putMvar(card, "sideB", 0.0f, 1.0f, MeasureDefs.Constant, 0.62f, 0.62f);
        putMvar(card, "rim", 0.0f, 2.0f,
                MeasureDefs.Constant, 0.30f, 0.30f,
                MeasureDefs.beat, 0.65f, 0.65f);

        List<CustomPropertiesList> order0 = new ArrayList<>();
        order0.add(audio); order0.add(bgSolid); order0.add(bg); order0.add(particles);
        order0.add(card); order0.add(logo);
        for (int i = 0; i < order0.size(); i++) comp0.setEntry(i, order0.get(i));
        while (comp0.getEntryCount() > order0.size()) {
            comp0.removeEntry(comp0.getEntryCount() - 1);
        }

        // --- Composition 1: desain muka kartu (tekstur muka depan).
        CustomPropertiesList panel = comp1.createDataEntryClonedFrom(bgSrc);
        panel.setCustomizationName("Panel Muka Kartu");
        panel.putPropertyStringValue("customImage", "internalres:white");
        panel.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.5f));
        panel.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        panel.putPropertyVec2fValue("scale", new Vec2f(1.0f, 1.0f));
        panel.putPropertyBoolValue("scaleIsUniform", false);
        panel.putPropertyBoolValue("keepAspectRatio", false);
        panel.putPropertyBoolValue("blurEnabled", false);
        float[] panelColor = {0.63f, 0.60f, 0.23f, 1.0f};
        panel.putPropertyArray4fValue("Color", panelColor);
        panel.putPropertyArray4fValue("ColorTo", panelColor);
        panel.putPropertyFloatValue("opacityStrength", 1.0f);

        CustomPropertiesList coverGlow = comp1.createDataEntryClonedFrom(coverSrc);
        coverGlow.setCustomizationName("Glow Sampul");
        coverGlow.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.36f));
        coverGlow.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        coverGlow.putPropertyVec2fValue("scale", new Vec2f(0.62f, 0.53f));
        coverGlow.putPropertyBoolValue("scaleIsUniform", false);
        coverGlow.putPropertyBoolValue("keepAspectRatio", false);
        coverGlow.putPropertyBoolValue("blurEnabled", true);
        coverGlow.putPropertyIntValue("blurRadius", 18);
        coverGlow.putPropertyFloatValue("opacityStrength", 0.75f);

        CustomPropertiesList cover = comp1.createDataEntryClonedFrom(coverSrc);
        cover.setCustomizationName("Sampul Album");
        cover.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.36f));
        cover.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        cover.putPropertyVec2fValue("scale", new Vec2f(0.58f, 0.49f));
        cover.putPropertyBoolValue("scaleIsUniform", false);
        cover.putPropertyBoolValue("keepAspectRatio", false);
        cover.putPropertyBoolValue("keepAspectRatioAndCropToFit", true);
        cover.putPropertyBoolValue("blurEnabled", false);
        float[] coverColor = {0.0f, 0.0f, 1.0f, 1.0f};
        cover.putPropertyArray4fValue("Color", coverColor);
        cover.putPropertyArray4fValue("ColorTo", coverColor);
        cover.putPropertyFloatValue("opacityStrength", 1.0f);

        CustomPropertiesList title = comp1.createDataEntryClonedFrom(titleSrc);
        title.setCustomizationName("Judul Lagu");
        title.putPropertyStringValue("text", "{Title}");
        title.putPropertyIntValue("fontSize", 62);
        title.putPropertyIntValue("color", -1);
        title.putPropertyVec2fValue("position", new Vec2f(0.5f, 1.21f));
        title.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        title.putPropertyVec2fValue("scale", new Vec2f(0.62f, 0.62f));

        CustomPropertiesList artist = comp1.createDataEntryClonedFrom(artistSrc);
        artist.setCustomizationName("Artis");
        artist.putPropertyStringValue("text", "{Artist}");
        artist.putPropertyIntValue("fontSize", 34);
        artist.putPropertyIntValue("color", -5647617);
        artist.putPropertyVec2fValue("position", new Vec2f(0.5f, 1.33f));
        artist.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        artist.putPropertyVec2fValue("scale", new Vec2f(0.62f, 0.62f));

        CustomPropertiesList time = comp1.createDataEntryClonedFrom(artistSrc);
        time.setCustomizationName("Waktu Lagu");
        time.putPropertyStringValue("text", "{TimeCurrent} / {TimeLength}");
        time.putPropertyIntValue("fontSize", 26);
        time.putPropertyIntValue("color", -8882056);
        time.putPropertyVec2fValue("position", new Vec2f(0.5f, 1.47f));
        time.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        time.putPropertyVec2fValue("scale", new Vec2f(0.62f, 0.62f));

        bars.setCustomizationName("Spectrum Muka Kartu");
        bars.putPropertyVec2fValue("position", new Vec2f(0.5f, 0.86f));
        bars.putPropertyVec2fValue("alignmentPosition", new Vec2f(0.5f, 0.5f));
        bars.putPropertyVec2fValue("scale", new Vec2f(0.84f, 0.55f));
        bars.putPropertyBoolValue("scaleIsUniform", false);
        bars.putPropertyFloatValue("heightScale", 3.2f);

        List<CustomPropertiesList> order1 = new ArrayList<>();
        order1.add(panel); order1.add(coverGlow); order1.add(cover);
        order1.add(title); order1.add(artist); order1.add(time); order1.add(bars);
        for (int i = 0; i < order1.size(); i++) comp1.setEntry(i, order1.get(i));
        while (comp1.getEntryCount() > order1.size()) {
            comp1.removeEntry(comp1.getEntryCount() - 1);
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
