package de.stegmann.kameravorleser;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Entpackt die gebündelten NeuTTS-Mini-1-Assets (GGUF-Gewichte, deutsche Stimmen und neutts-data)
 * einmalig und atomar in den App-Speicher, damit die native C-Engine direkt per Dateipfad laden kann.
 */
final class NeuTtsModelStore {
    static final String BACKBONE_FILE = "neutts-backbone-q8_0.gguf";
    static final String DECODER_FILE = "neutts-decoder-q8_0.gguf";
    static final String DATA_DIR_NAME = "neutts-data";

    private static final String ASSET_ROOT = "neutts";
    private static final String DIR_NAME = "neutts-mini-1-r1";
    private static final String READY_MARKER = ".ready";
    private static final String READY_TOKEN = "neutts-mini-1-r1";

    private static final String[] MODEL_FILES = {
            BACKBONE_FILE,
            DECODER_FILE
    };

    private NeuTtsModelStore() {}

    static synchronized File ensureExtracted(Context context) throws IOException {
        File targetDir = new File(context.getFilesDir(), DIR_NAME);
        File marker = new File(targetDir, READY_MARKER);
        if (isReady(targetDir, marker)) {
            return targetDir;
        }
        if (marker.exists()) marker.delete();
        if (!targetDir.isDirectory() && !targetDir.mkdirs()) {
            throw new IOException("NeuTTS-Modellordner konnte nicht erstellt werden");
        }
        AssetManager assets = context.getAssets();
        byte[] buffer = new byte[65536];

        // 1. GGUF-Gewichte aus assets/neutts/ (oder optional aus files/neutts/ als Fallback)
        for (String modelFile : MODEL_FILES) {
            File outFile = new File(targetDir, modelFile);
            if (!extractSingleAssetIfPresent(assets, ASSET_ROOT + "/" + modelFile, outFile, buffer)) {
                File externalFallback = new File(new File(context.getFilesDir(), ASSET_ROOT), modelFile);
                if (externalFallback.isFile() && externalFallback.length() > 0L) {
                    copyFileAtomically(externalFallback, outFile, buffer);
                } else {
                    throw new IOException("NeuTTS-Modelldatei fehlt in der APK: " + modelFile);
                }
            }
        }

        // 2. Deutsche Stock-Stimmen (.mtv)
        for (NeuTtsVoiceCatalog.VoiceSpec spec : NeuTtsVoiceCatalog.specs()) {
            File outFile = new File(targetDir, spec.assetFile);
            if (!extractSingleAssetIfPresent(assets, ASSET_ROOT + "/" + spec.assetFile, outFile, buffer)) {
                throw new IOException("NeuTTS-Stimme fehlt in der APK: " + spec.assetFile);
            }
        }

        // 3. Text-Frontend-Daten (neutts-data/ aus neutts.aar)
        File dataDir = new File(targetDir, DATA_DIR_NAME);
        int extractedDataFiles = extractAssetTree(assets, DATA_DIR_NAME, dataDir, buffer);
        if (extractedDataFiles <= 0) {
            throw new IOException("NeuTTS-Frontend-Daten (neutts-data) fehlen in der APK");
        }

        File tmpMarker = new File(targetDir, READY_MARKER + ".part");
        try (FileOutputStream out = new FileOutputStream(tmpMarker)) {
            out.write(READY_TOKEN.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmpMarker.renameTo(marker)) {
            tmpMarker.delete();
            throw new IOException("NeuTTS-Bereitschaftsmarker konnte nicht geschrieben werden");
        }
        return targetDir;
    }

    private static boolean isReady(File targetDir, File marker) {
        if (!marker.isFile()) return false;
        for (String modelFile : MODEL_FILES) {
            File f = new File(targetDir, modelFile);
            if (!f.isFile() || f.length() == 0L) return false;
        }
        for (NeuTtsVoiceCatalog.VoiceSpec spec : NeuTtsVoiceCatalog.specs()) {
            File f = new File(targetDir, spec.assetFile);
            if (!f.isFile() || f.length() == 0L) return false;
        }
        File dataDir = new File(targetDir, DATA_DIR_NAME);
        String[] dataEntries = dataDir.list();
        return dataDir.isDirectory() && dataEntries != null && dataEntries.length > 0;
    }

    private static boolean extractSingleAssetIfPresent(
            AssetManager assets, String assetPath, File outFile, byte[] buffer) throws IOException {
        InputStream opened;
        try {
            opened = assets.open(assetPath);
        } catch (java.io.FileNotFoundException missing) {
            return false;
        }
        File parent = outFile.getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            try { opened.close(); } catch (IOException ignored) { /* Aufräumen */ }
            throw new IOException("Unterordner konnte nicht erstellt werden: " + parent.getName());
        }
        File tmp = new File(parent, outFile.getName() + ".part");
        try (InputStream in = opened;
             FileOutputStream out = new FileOutputStream(tmp)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        } catch (IOException copyFailed) {
            tmp.delete();
            throw new IOException("NeuTTS-Asset konnte nicht entpackt werden: " + assetPath, copyFailed);
        }
        if (outFile.exists() && !outFile.delete()) {
            tmp.delete();
            throw new IOException("Vorhandene NeuTTS-Datei konnte nicht ersetzt werden: " + outFile.getName());
        }
        if (!tmp.renameTo(outFile)) {
            tmp.delete();
            throw new IOException("NeuTTS-Datei konnte nicht aktiviert werden: " + outFile.getName());
        }
        return true;
    }

    private static void copyFileAtomically(File src, File dst, byte[] buffer) throws IOException {
        File tmp = new File(dst.getParentFile(), dst.getName() + ".part");
        try (InputStream in = new java.io.FileInputStream(src);
             FileOutputStream out = new FileOutputStream(tmp)) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        } catch (IOException error) {
            tmp.delete();
            throw error;
        }
        if (dst.exists() && !dst.delete()) {
            tmp.delete();
            throw new IOException("Vorhandene NeuTTS-Datei konnte nicht ersetzt werden: " + dst.getName());
        }
        if (!tmp.renameTo(dst)) {
            tmp.delete();
            throw new IOException("NeuTTS-Datei konnte nicht aktiviert werden: " + dst.getName());
        }
    }

    private static int extractAssetTree(
            AssetManager assets, String assetPath, File targetDir, byte[] buffer) throws IOException {
        String[] children = assets.list(assetPath);
        if (children == null || children.length == 0) {
            return extractSingleAssetIfPresent(assets, assetPath, targetDir, buffer) ? 1 : 0;
        }
        if (!targetDir.isDirectory() && !targetDir.mkdirs()) {
            throw new IOException("Ordner konnte nicht erstellt werden: " + targetDir.getName());
        }
        int count = 0;
        for (String child : children) {
            count += extractAssetTree(assets, assetPath + "/" + child, new File(targetDir, child), buffer);
        }
        return count;
    }
}
