package de.stegmann.kameravorleser;

import org.junit.Test;
import java.io.File;
import static org.junit.Assert.*;

public class TinyVocaSynthesizerTest {

    @Test
    public void lengthRegulateRepeatsHiddenStatesAndComputesPositionalFeatures() {
        float[] h = new float[2 * 320];
        h[0] = 1.5f;
        h[320] = -2.0f;
        long[] dur = {2L, 3L};

        TinyVocaSynthesizer.LengthRegulated lr = TinyVocaSynthesizer.lengthRegulate(h, 2, dur);
        assertEquals(5, lr.frameCount);
        assertEquals(5 * 320, lr.fr.length);
        assertEquals(5 * 4, lr.posFeats.length);

        assertEquals(1.5f, lr.fr[0], 1e-6f);
        assertEquals(1.5f, lr.fr[320], 1e-6f);
        assertEquals(-2.0f, lr.fr[2 * 320], 1e-6f);
        assertEquals(-2.0f, lr.fr[4 * 320], 1e-6f);

        // Frame 1 of token 0 (k=1, d=2): rel=0.5, 1-rel=0.5, sin(pi*0.5)=1.0
        assertEquals(0.5f, lr.posFeats[4], 1e-5f);
        assertEquals(0.5f, lr.posFeats[5], 1e-5f);
        assertEquals(1.0f, lr.posFeats[6], 1e-5f);
        assertEquals((float) (Math.log1p(2.0) / 4.0), lr.posFeats[7], 1e-5f);
    }

    @Test
    public void floatWaveToPcm16NormalizesAndAppliesAntiClickFade() {
        float[] wave = new float[200];
        for (int i = 0; i < wave.length; i++) wave[i] = 0.5f;
        short[] pcm = TinyVocaSynthesizer.floatWaveToPcm16(wave);
        assertEquals(200, pcm.length);
        assertEquals(0, pcm[0]);
        assertEquals(0, pcm[pcm.length - 1]);
        // Mitte erreicht Zielpegel ~0.92 * 32767 = 30146
        assertTrue("Mittenpegel zu leise: " + pcm[100], pcm[100] > 29500 && pcm[100] <= 30500);
    }

    @Test
    public void endToEndOnnxSynthesisProducesValidGermanAudio() throws Exception {
        File modelDir = new File("src/main/assets/tinyvoca");
        if (!modelDir.isDirectory()) {
            modelDir = new File("app/src/main/assets/tinyvoca");
        }
        assertTrue("TinyVoca-Asset-Ordner fehlt: " + modelDir.getAbsolutePath(), modelDir.isDirectory());

        try (TinyVocaSynthesizer synth = new TinyVocaSynthesizer(modelDir)) {
            long startMs = System.currentTimeMillis();
            short[] pcm = synth.synthesizeToPcm(
                    "Schön, dass du zurück bist! Piekatschu und Biesasam warten am Waldrand.",
                    "m10",
                    1.0f);
            long elapsedMs = System.currentTimeMillis() - startMs;

            // Mindestens 2 Sekunden 24-kHz-Audio erwartet, nicht still und nicht geclippt
            assertTrue("Zu kurzes Audio: " + pcm.length, pcm.length > TinyVocaSynthesizer.SAMPLE_RATE * 2);
            double sumSq = 0.0;
            int maxAbs = 0;
            for (short s : pcm) {
                int a = Math.abs((int) s);
                if (a > maxAbs) maxAbs = a;
                sumSq += (double) s * s;
            }
            double rms = Math.sqrt(sumSq / pcm.length);
            assertTrue("Audio ist still (maxAbs=" + maxAbs + ")", maxAbs > 20000);
            assertTrue("RMS zu niedrig (" + rms + ")", rms > 500.0);
            System.out.printf("TinyVoca E2E JVM: %.2fs Audio in %d ms (%.1fx RT, rms=%.0f)%n",
                    pcm.length / (double) TinyVocaSynthesizer.SAMPLE_RATE,
                    elapsedMs,
                    (pcm.length / (double) TinyVocaSynthesizer.SAMPLE_RATE) / Math.max(0.001, elapsedMs / 1000.0),
                    rms);

            // Zweite Stimme (weiblich) & andere Satzlänge verifizieren dynamische ONNX-Shapes
            short[] pcmFemale = synth.synthesizeToPcm("Hallo Welt! Alles bereit?", "f01", 1.15f);
            assertTrue("Weibliche Stimme zu kurz: " + pcmFemale.length,
                    pcmFemale.length > TinyVocaSynthesizer.SAMPLE_RATE);

            // Lange OCR-Ziffernfolge darf keinen NumberFormatException-Abbruch auslösen
            short[] pcmDigits = synth.synthesizeToPcm("Code 123456789012345 bestätigt.", "m10", 1.0f);
            assertTrue("Lange Ziffernfolge muss synthetisiert werden",
                    pcmDigits.length > TinyVocaSynthesizer.SAMPLE_RATE);
        }
    }
}
