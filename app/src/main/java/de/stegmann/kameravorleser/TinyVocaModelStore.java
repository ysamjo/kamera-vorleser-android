package de.stegmann.kameravorleser;

import android.content.Context;
import android.content.res.AssetManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Entpackt die gebündelten Kartoffel-TinyVoca-v0.4-Assets einmalig und atomar in den App-Speicher,
 * damit ONNX Runtime die Modelle direkt per Dateipfad (geringer RAM-Bedarf) laden kann.
 */
final class TinyVocaModelStore {
    private static final String ASSET_ROOT = "tinyvoca";
    private static final String DIR_NAME = "tinyvoca-v04-r1";
    private static final String READY_MARKER = ".ready";
    private static final String READY_TOKEN = "kartoffel-tinyvoca-v04-r1";

    private static final String[] REQUIRED_FILES = {
            "encoder.onnx",
            "decoder.onnx",
            "vocoder.onnx",
            "g2p.onnx",
            "lexicon.dlex",
            "meta.json",
            "dizione/abbreviations.txt",
            "dizione/case_lexicon.tsv",
            "dizione/chat.txt",
            "dizione/endings.txt",
            "dizione/exceptions.txt",
            "dizione/function_words.txt",
            "dizione/g2p.json",
            "dizione/letters.txt",
            "dizione/units.txt"
    };

    private TinyVocaModelStore() {}

    static synchronized File ensureExtracted(Context context) throws IOException {
        File targetDir = new File(context.getFilesDir(), DIR_NAME);
        File marker = new File(targetDir, READY_MARKER);
        if (isReady(targetDir, marker)) {
            return targetDir;
        }
        if (marker.exists()) marker.delete();
        if (!targetDir.isDirectory() && !targetDir.mkdirs()) {
            throw new IOException("TinyVoca-Modellordner konnte nicht erstellt werden");
        }
        AssetManager assets = context.getAssets();
        byte[] buffer = new byte[65536];
        for (String relative : REQUIRED_FILES) {
            File outFile = new File(targetDir, relative);
            File parent = outFile.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                throw new IOException("Unterordner konnte nicht erstellt werden: " + parent.getName());
            }
            File tmp = new File(parent, outFile.getName() + ".part");
            try (InputStream in = assets.open(ASSET_ROOT + "/" + relative);
                 FileOutputStream out = new FileOutputStream(tmp)) {
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            } catch (IOException error) {
                tmp.delete();
                throw new IOException("TinyVoca-Asset konnte nicht entpackt werden: " + relative, error);
            }
            if (outFile.exists() && !outFile.delete()) {
                tmp.delete();
                throw new IOException("Vorhandene Modelldatei konnte nicht ersetzt werden: " + relative);
            }
            if (!tmp.renameTo(outFile)) {
                tmp.delete();
                throw new IOException("Modelldatei konnte nicht aktiviert werden: " + relative);
            }
        }
        File tmpMarker = new File(targetDir, READY_MARKER + ".part");
        try (FileOutputStream out = new FileOutputStream(tmpMarker)) {
            out.write(READY_TOKEN.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmpMarker.renameTo(marker)) {
            tmpMarker.delete();
            throw new IOException("TinyVoca-Bereitschaftsmarker konnte nicht geschrieben werden");
        }
        return targetDir;
    }

    private static boolean isReady(File targetDir, File marker) {
        if (!marker.isFile()) return false;
        for (String relative : REQUIRED_FILES) {
            File f = new File(targetDir, relative);
            if (!f.isFile() || f.length() == 0L) return false;
        }
        return true;
    }
}
