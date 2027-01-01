package com.daaw.avee.editor;

import com.daaw.avee.Common.tlog;
import com.daaw.avee.comp.AppPreferences.AppPreferences;
import com.daaw.avee.comp.Visualizer.CustomScene;
import com.daaw.avee.comp.Visualizer.Graphic.RendererCore;
import com.daaw.avee.comp.Visualizer.Graphic.UnifiedFontManager;
import com.daaw.avee.comp.Visualizer.IDependencyResourceCounter;
import java.awt.Font;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

public class VizArchiveManager {
    private static final Pattern LOCAL_PATTERN = Pattern.compile("\"local:([^\"\\\\]+)\"");

    // Temp workspace of the previously loaded template. Extracted assets of
    // a big template (tens of MB of GIF/images) otherwise leak into the
    // system temp dir on every import/export until the disk fills and
    // loading fails with "No space left on device".
    private static File lastTempWorkspace;

    private static File newTempWorkspace(String prefix) throws IOException {
        File ws = Files.createTempDirectory(prefix).toFile();
        ws.deleteOnExit();
        File previous = lastTempWorkspace;
        lastTempWorkspace = ws;
        if (previous != null && !previous.equals(ws)) {
            deleteRecursively(previous);
        }
        return ws;
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) deleteRecursively(child);
        }
        file.delete();
    }

    /** True when the file starts with a ZIP local-file/empty-archive signature. */
    private static boolean isZipArchive(File file) {
        try (FileInputStream fis = new FileInputStream(file)) {
            byte[] magic = fis.readNBytes(4);
            return magic.length == 4
                    && magic[0] == 'P' && magic[1] == 'K'
                    && ((magic[2] == 3 && magic[3] == 4)
                        || (magic[2] == 5 && magic[3] == 6)
                        || (magic[2] == 7 && magic[3] == 8));
        } catch (IOException e) {
            return false;
        }
    }

    public static CustomScene loadPreset(int index) throws IOException {
        File ws = newTempWorkspace("avee_ws_preset_");
        AppPreferences.setActiveWorkspaceFolder(ws);
        String resPath = "/raw/visualizer_" + index + ".json";
        try (InputStream is = VizArchiveManager.class.getResourceAsStream(resPath)) {
            if (is == null) throw new IOException("Preset not found: " + resPath);
            String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            CustomScene scene = CustomScene.deserialize(json);
            if (scene == null) throw new IOException("Failed to parse preset JSON");
            return scene;
        }
    }

    public static CustomScene loadFile(File file) throws IOException {
        File ws = newTempWorkspace("avee_ws_");
        AppPreferences.setActiveWorkspaceFolder(ws);
        return loadFileIntoWorkspace(file, ws);
    }

    public static CustomScene loadFileIntoWorkspace(File file, File workspaceDir) throws IOException {
        if (file == null || !file.exists()) {
            throw new IOException("File does not exist");
        }
        if (workspaceDir != null) {
            workspaceDir.mkdirs();
        }

        String lower = file.getName().toLowerCase();
        // Decide by content, not extension: mod templates in the wild carry
        // names like "Rbg_Music.viz.vip" and uploads routinely mangle the
        // extension (a .viz archive arriving as ".json" used to crash the
        // plain-JSON path with MalformedInputException).
        if (!isZipArchive(file) && (lower.endsWith(".json") || lower.endsWith(".txt"))) {
            String json = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            CustomScene scene = CustomScene.deserialize(json);
            if (scene == null) throw new IOException("Invalid JSON template");
            return scene;
        }

        // .viz ZIP archive
        String sceneJson = null;
        String fallbackJson = null;
        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(file))) {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String base = new File(entry.getName()).getName();
                if (base.isEmpty()) continue;
                if ("scene.json".equalsIgnoreCase(base)) {
                    sceneJson = readUtf8(zis, buf);
                } else if (base.toLowerCase().endsWith(".json") && fallbackJson == null) {
                    fallbackJson = readUtf8(zis, buf);
                } else if (workspaceDir != null) {
                    writeOut(new File(workspaceDir, base), zis, buf);
                }
                zis.closeEntry();
            }
        }
        String chosen = sceneJson != null ? sceneJson : fallbackJson;
        if (chosen == null) {
            throw new IOException("No scene.json found inside .viz archive");
        }
        CustomScene scene = CustomScene.deserialize(repairEmptyRootTarget(chosen));
        if (scene == null) throw new IOException("Invalid scene.json in .viz");
        return scene;
    }


    /**
     * Some mod templates export the root effect with an empty TargetImage,
     * which renders black (empty = album art). Repair at load time without
     * touching the template file:
     *
     * 1. Build the real composition reference graph (customImage /
     *    TargetImage / MaskImage "composition:N" values plus BlurEffect
     *    sourceCompositionIndex). Compositions nothing references are the
     *    template's unassembled scene parts.
     * 2. The largest unreferenced composition is the main scene (card).
     *    If another unreferenced composition's subtree contains a
     *    DummyElement (custom-shader 3D background), stack it behind the
     *    main scene in a synthesized assembly composition at the authored
     *    fullscreen position/scale, and point the root at that assembly.
     *    Otherwise point the root at the main scene alone (old behaviour).
     * 3. Disable a BlurEffect that would paint an opaque fullscreen
     *    background over its siblings: mask "internalres:transparent"
     *    only zeroes the alpha channel, and with Add blending the RGB of
     *    the blurred + unblurred opaque source is added at full strength
     *    regardless of the mask. That pattern is only repaired when the
     *    blur source directly contains a fullscreen opaque image and
     *    showUnblurredContent is on; glow blurs over particles / mostly
     *    transparent sources (the common authored pattern) are untouched.
     */
    static String repairEmptyRootTarget(String json) {
        try {
            org.json.JSONObject root = new org.json.JSONObject(json);
            org.json.JSONArray comps = root.optJSONArray("compositions");
            if (comps == null || comps.length() < 2) return json;
            org.json.JSONArray rootEls = elementsOf(comps, 0);
            if (rootEls == null) return json;
            boolean rootEmpty = false;
            for (int i = 0; i < rootEls.length(); i++) {
                org.json.JSONObject el = rootEls.optJSONObject(i);
                if (el == null) continue;
                org.json.JSONObject target = el.optJSONObject("TargetImage");
                if (target != null && target.optString("v", "").isEmpty()) rootEmpty = true;
            }
            if (!rootEmpty) return json;

            java.util.Set<Integer> referenced = new java.util.HashSet<>();
            for (int i = 0; i < comps.length(); i++) referenced.addAll(refsOf(comps, i));
            java.util.List<Integer> orphans = new java.util.ArrayList<>();
            for (int i = 1; i < comps.length(); i++) {
                if (!referenced.contains(i)) orphans.add(i);
            }
            if (orphans.isEmpty()) return json;
            int main = -1, mainSize = -1;
            for (int i : orphans) {
                org.json.JSONArray els = elementsOf(comps, i);
                int size = els == null ? 0 : els.length();
                if (size > mainSize) { mainSize = size; main = i; }
            }
            if (main < 0) return json;

            repairOpaqueBlurCover(comps);

            int background = -1;
            for (int i : orphans) {
                if (i == main) continue;
                if (subtreeHasType(comps, i, "DummyElement")) { background = i; break; }
            }

            int targetComp = main;
            if (background >= 0) {
                org.json.JSONObject shell = new org.json.JSONObject(
                        comps.optJSONObject(background).toString());
                org.json.JSONArray els = new org.json.JSONArray();
                els.put(fullscreenImageElement(comps, main, background));
                els.put(fullscreenImageElement(comps, main, main));
                shell.put("elements", els);
                comps.put(shell);
                targetComp = comps.length() - 1;
                tlog.d("repairEmptyRootTarget: assembled background composition:"
                        + background + " + main composition:" + main
                        + " -> composition:" + targetComp);
            }

            boolean changed = false;
            for (int i = 0; i < rootEls.length(); i++) {
                org.json.JSONObject el = rootEls.optJSONObject(i);
                if (el == null) continue;
                org.json.JSONObject target = el.optJSONObject("TargetImage");
                if (target != null && target.optString("v", "").isEmpty()) {
                    target.put("v", "composition:" + targetComp);
                    changed = true;
                    tlog.d("repairEmptyRootTarget: root TargetImage -> composition:" + targetComp);
                }
            }
            return changed ? root.toString() : json;
        } catch (Exception e) {
            return json;
        }
    }

    private static org.json.JSONArray elementsOf(org.json.JSONArray comps, int idx) {
        org.json.JSONObject comp = comps.optJSONObject(idx);
        return comp == null ? null : comp.optJSONArray("elements");
    }

    private static String propString(org.json.JSONObject el, String key) {
        org.json.JSONObject p = el == null ? null : el.optJSONObject(key);
        return p == null ? null : p.optString("v", null);
    }

    private static java.util.Set<Integer> refsOf(org.json.JSONArray comps, int idx) {
        java.util.Set<Integer> refs = new java.util.HashSet<>();
        org.json.JSONArray els = elementsOf(comps, idx);
        if (els == null) return refs;
        String[] imageKeys = {"customImage", "TargetImage", "MaskImage"};
        for (int i = 0; i < els.length(); i++) {
            org.json.JSONObject el = els.optJSONObject(i);
            if (el == null) continue;
            for (String key : imageKeys) {
                String v = propString(el, key);
                if (v != null && v.startsWith("composition:")) {
                    try { refs.add(Integer.parseInt(v.substring("composition:".length()))); }
                    catch (NumberFormatException ignored) {}
                }
            }
            org.json.JSONObject src = el.optJSONObject("sourceCompositionIndex");
            if (src != null && src.has("v")) refs.add(src.optInt("v", -1));
        }
        refs.remove(-1);
        return refs;
    }

    private static boolean subtreeHasType(org.json.JSONArray comps, int start, String type) {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        java.util.ArrayDeque<Integer> queue = new java.util.ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            int idx = queue.poll();
            if (idx < 0 || idx >= comps.length() || !seen.add(idx)) continue;
            org.json.JSONArray els = elementsOf(comps, idx);
            if (els != null) {
                for (int i = 0; i < els.length(); i++) {
                    org.json.JSONObject el = els.optJSONObject(i);
                    if (el != null && type.equals(el.optString("v", ""))) return true;
                }
            }
            queue.addAll(refsOf(comps, idx));
        }
        return false;
    }

    private static void repairOpaqueBlurCover(org.json.JSONArray comps) {
        for (int c = 0; c < comps.length(); c++) {
            org.json.JSONArray els = elementsOf(comps, c);
            if (els == null) continue;
            for (int i = 0; i < els.length(); i++) {
                org.json.JSONObject el = els.optJSONObject(i);
                if (el == null || !"BlurEffect".equals(el.optString("v", ""))) continue;
                if (!"internalres:transparent".equals(propString(el, "MaskImage"))) continue;
                org.json.JSONObject top = el.optJSONObject("showUnblurredContent");
                if (top == null || top.optInt("v", 0) != 1) continue;
                org.json.JSONObject src = el.optJSONObject("sourceCompositionIndex");
                if (src == null) continue;
                int srcIdx = src.optInt("v", -1);
                if (!sourceHasFullscreenOpaqueImage(comps, srcIdx)) continue;
                org.json.JSONObject visible = el.optJSONObject("visible");
                if (visible != null && visible.optInt("v", 1) != 0) {
                    visible.put("v", 0);
                    tlog.d("repairOpaqueBlurCover: disabled BlurEffect comp" + c
                            + " element" + i + " (opaque source composition:" + srcIdx
                            + ", transparent mask, Add blend would cover siblings)");
                }
            }
        }
    }

    private static boolean sourceHasFullscreenOpaqueImage(org.json.JSONArray comps, int idx) {
        org.json.JSONArray els = elementsOf(comps, idx);
        if (els == null) return false;
        for (int i = 0; i < els.length(); i++) {
            org.json.JSONObject el = els.optJSONObject(i);
            if (el == null || !"Image".equals(el.optString("v", ""))) continue;
            org.json.JSONObject visible = el.optJSONObject("visible");
            if (visible != null && visible.optInt("v", 1) == 0) continue;
            String img = propString(el, "customImage");
            if (img == null || !(img.startsWith("local:") || img.isEmpty())) continue;
            String scale = propString(el, "scale");
            if (scale == null) continue;
            String[] parts = scale.trim().split("\\s+");
            if (parts.length < 2) continue;
            try {
                if (Float.parseFloat(parts[0]) >= 0.99f
                        && Float.parseFloat(parts[1]) >= 0.99f) return true;
            } catch (NumberFormatException ignored) {}
        }
        return false;
    }

    private static org.json.JSONObject fullscreenImageElement(
            org.json.JSONArray comps, int templateComp, int targetComp) throws Exception {
        org.json.JSONArray els = elementsOf(comps, templateComp);
        org.json.JSONObject clone = null;
        if (els != null) {
            for (int i = 0; i < els.length(); i++) {
                org.json.JSONObject el = els.optJSONObject(i);
                if (el != null && "Image".equals(el.optString("v", ""))
                        && el.optJSONObject("customImage") != null) {
                    clone = new org.json.JSONObject(el.toString());
                    break;
                }
            }
        }
        if (clone == null) throw new IllegalStateException("no Image element to clone");
        setProp(clone, "customImage", "composition:" + targetComp);
        setProp(clone, "MaskImage", "");
        setProp(clone, "position", "0.500000 0.500000");
        setProp(clone, "scale", "1.000000 1.000000");
        setProp(clone, "tag", "repair-assembly");
        org.json.JSONObject keep = clone.optJSONObject("keepAspectRatio");
        if (keep != null) keep.put("v", 0);
        org.json.JSONObject blend = clone.optJSONObject("blendMode");
        if (blend != null) blend.put("v", "Alpha");
        org.json.JSONObject visible = clone.optJSONObject("visible");
        if (visible != null) visible.put("v", 1);
        return clone;
    }

    private static void setProp(org.json.JSONObject el, String key, String value) {
        org.json.JSONObject p = el.optJSONObject(key);
        if (p != null) p.put("v", value);
    }

    public static void saveJson(File outFile, CustomScene scene, RendererCore rendererCore) throws IOException {
        CustomScene latest = readLiveScene(scene, rendererCore, null);
        Files.writeString(outFile.toPath(), latest.serializePretty(), StandardCharsets.UTF_8);
    }

    public static void saveViz(File outZip, CustomScene scene, RendererCore rendererCore) throws IOException {
        saveVizFromWorkspace(outZip, scene, rendererCore, AppPreferences.getActiveWorkspaceFolder());
    }

    public static void saveVizFromWorkspace(File outZip, CustomScene scene, RendererCore rendererCore, File workspaceDir) throws IOException {
        final Set<String> deps = new LinkedHashSet<>();
        CustomScene latest = readLiveScene(scene, rendererCore, new IDependencyResourceCounter() {
            @Override
            public void PutDependencyResourceName(String name) {
                if (name != null && !name.trim().isEmpty()) {
                    deps.add(name.trim());
                }
            }
        });

        Map<String, File> systemFontAssets = new LinkedHashMap<>();
        rewriteSystemFontsInScene(latest, systemFontAssets);

        String json = latest.serializePretty();
        Matcher m = LOCAL_PATTERN.matcher(json);
        while (m.find()) {
            deps.add("local:" + m.group(1));
        }

        File ws = workspaceDir != null ? workspaceDir : AppPreferences.getActiveWorkspaceFolder();
        Set<String> packedNames = new LinkedHashSet<>();
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(outZip))) {
            zos.putNextEntry(new ZipEntry("scene.json"));
            zos.write(json.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            byte[] buf = new byte[16384];
            for (String dep : deps) {
                String cleanDep = UnifiedFontManager.parseFontSpec(dep).basePath;
                File asset = resolveDepFile(ws, cleanDep);
                if (asset != null && asset.exists() && asset.isFile()) {
                    String entryName = cleanDep.startsWith("local:") ? cleanDep.substring("local:".length()) : asset.getName();
                    if (!packedNames.add(entryName)) continue;
                    zos.putNextEntry(new ZipEntry(entryName));
                    try (FileInputStream fis = new FileInputStream(asset)) {
                        int n;
                        while ((n = fis.read(buf)) > 0) {
                            zos.write(buf, 0, n);
                        }
                    }
                    zos.closeEntry();
                }
            }
            for (Map.Entry<String, File> sysEntry : systemFontAssets.entrySet()) {
                String entryName = sysEntry.getKey();
                File sysFile = sysEntry.getValue();
                if (sysFile == null || !sysFile.isFile() || !packedNames.add(entryName)) continue;
                zos.putNextEntry(new ZipEntry(entryName));
                try (FileInputStream fis = new FileInputStream(sysFile)) {
                    int n;
                    while ((n = fis.read(buf)) > 0) {
                        zos.write(buf, 0, n);
                    }
                }
                zos.closeEntry();
            }
        }
        tlog.d("Saved .viz with " + packedNames.size() + " bundled asset(s) to " + outZip.getAbsolutePath());
    }

    private static void rewriteSystemFontsInScene(CustomScene scene, Map<String, File> outSystemFontAssets) {
        if (scene == null) return;
        for (int ci = 0; ci < scene.getEntryCount(); ci++) {
            com.daaw.avee.comp.Visualizer.CustomComposition comp = scene.getEntry(ci);
            if (comp == null) continue;
            for (int ei = 0; ei < comp.getEntryCount(); ei++) {
                com.daaw.avee.comp.Visualizer.CustomPropertiesList props = comp.getEntry(ei);
                if (props == null) continue;
                String tfVal = props.getPropertyString("typeFace", "");
                if (tfVal == null || tfVal.isEmpty()) continue;
                UnifiedFontManager.ParsedSpec parsed = UnifiedFontManager.parseFontSpec(tfVal);
                if (parsed.basePath.startsWith("system:")) {
                    String family = parsed.basePath.substring("system:".length()).trim();
                    File sysFile = UnifiedFontManager.resolveSystemFontFile(family);
                    if (sysFile != null && sysFile.isFile()) {
                        String cleanName = sysFile.getName().replaceAll("[^A-Za-z0-9._-]", "_");
                        if (cleanName.isEmpty()) cleanName = "font.ttf";
                        outSystemFontAssets.put(cleanName, sysFile);
                        int ttcIdx = UnifiedFontManager.resolveSystemFontTtcIndex(family);
                        String newBase = "local:" + cleanName + (ttcIdx > 0 ? ("#" + ttcIdx) : "");
                        String rewritten = UnifiedFontManager.applyStyleModifier(newBase, parsed.style);
                        props.putPropertyStringValue("typeFace", rewritten);
                    }
                }
            }
        }
    }

    public static String importLocalAsset(File sourceFile) throws IOException {
        if (sourceFile == null || !sourceFile.exists() || !sourceFile.isFile()) {
            throw new IOException("Selected file does not exist");
        }
        File ws = AppPreferences.getActiveWorkspaceFolder();
        ws.mkdirs();
        String base = sourceFile.getName().replaceAll("[^A-Za-z0-9._-]", "_");
        if (base.isEmpty()) base = "asset.bin";
        File target = new File(ws, base);
        if (!sourceFile.getCanonicalFile().equals(target.getCanonicalFile())) {
            int counter = 1;
            String stem = base;
            String ext = "";
            int dot = base.lastIndexOf('.');
            if (dot > 0) {
                stem = base.substring(0, dot);
                ext = base.substring(dot);
            }
            while (target.exists() && target.length() != sourceFile.length()) {
                target = new File(ws, stem + "_" + (counter++) + ext);
            }
            if (!target.exists()) {
                Files.copy(sourceFile.toPath(), target.toPath());
            }
        }
        return "local:" + target.getName();
    }

    public static CustomScene readLiveScene(CustomScene fallback, RendererCore rendererCore, IDependencyResourceCounter counter) {
        if (rendererCore == null) return fallback;
        CustomScene out = CustomScene.Create();
        IDependencyResourceCounter c = counter != null ? counter : name -> {};
        rendererCore.readThemeCustomizationData(out, c);
        if (fallback != null) {
            out.setVersionId(fallback.getVersionId());
            out.setTypeId(fallback.getTypeId());
            out.setBasedOnTemplate(fallback.getBasedOnTemplate());
            // Metadata Bikin Template harus ikut, kalau tidak judul/rasio
            // kanvas hilang tiap scene dibaca ulang dari renderer (autosave,
            // save .viz) dan template baru kehilangan rasio pilihannya.
            if (!fallback.getTemplateTitle().isEmpty()) {
                out.setTemplateTitle(fallback.getTemplateTitle());
            }
            if (fallback.hasCanvasSize()) {
                out.setCanvasSize(fallback.getCanvasWidth(), fallback.getCanvasHeight());
            }
        }
        return out;
    }

    private static File resolveDepFile(File ws, String dep) {
        if (dep == null) return null;
        String cleanDep = UnifiedFontManager.parseFontSpec(dep).basePath;
        if (cleanDep.startsWith("internalres:") || cleanDep.startsWith("composition:")
                || cleanDep.startsWith("system:") || cleanDep.startsWith("internal_")) return null;
        if (cleanDep.startsWith("local:")) {
            return new File(ws, cleanDep.substring("local:".length()));
        }
        File direct = new File(cleanDep);
        if (direct.exists() && direct.isFile()) return direct;
        File inWs = new File(ws, new File(cleanDep).getName());
        return inWs.exists() ? inWs : null;
    }

    private static String readUtf8(InputStream is, byte[] buf) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int n;
        while ((n = is.read(buf)) > 0) {
            baos.write(buf, 0, n);
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    private static void writeOut(File dst, InputStream is, byte[] buf) throws IOException {
        if (lastTempWorkspace != null && lastTempWorkspace.equals(dst.getParentFile())) {
            dst.deleteOnExit();
        }
        try (FileOutputStream fos = new FileOutputStream(dst)) {
            int n;
            while ((n = is.read(buf)) > 0) {
                fos.write(buf, 0, n);
            }
        }
    }
}
