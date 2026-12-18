package de.stegmann.kameravorleser;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.rule.GrantPermissionRule;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Prüft das Entpacken, die Offline-Synthese und den Activity-Lifecycle von Kartoffel-TinyVoca-v0.4 auf Android. */
@RunWith(AndroidJUnit4.class)
public class TinyVocaOfflineTest {

    @Rule public GrantPermissionRule camera = GrantPermissionRule.grant(Manifest.permission.CAMERA);

    @Test(timeout = 60000)
    public void extractsAssetsAndSynthesizesGermanSpeechOffline() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        long t0 = SystemClock.elapsedRealtime();
        File modelDir = TinyVocaModelStore.ensureExtracted(target);
        assertTrue("Modellordner muss existieren", modelDir.isDirectory());
        assertTrue("encoder.onnx fehlt", new File(modelDir, "encoder.onnx").isFile());
        assertTrue("decoder.onnx fehlt", new File(modelDir, "decoder.onnx").isFile());
        assertTrue("vocoder.onnx fehlt", new File(modelDir, "vocoder.onnx").isFile());
        assertTrue("g2p.onnx fehlt", new File(modelDir, "g2p.onnx").isFile());
        assertTrue("lexicon.dlex fehlt", new File(modelDir, "lexicon.dlex").isFile());
        Log.i("PokopiaTts", "TinyVoca Assets bereit nach " + (SystemClock.elapsedRealtime() - t0) + " ms");

        CountDownLatch readyLatch = new CountDownLatch(1);
        CountDownLatch doneLatch = new CountDownLatch(1);
        AtomicBoolean readyOk = new AtomicBoolean();
        AtomicReference<String> readyError = new AtomicReference<>();
        AtomicBoolean failed = new AtomicBoolean();
        AtomicBoolean partial = new AtomicBoolean();
        AtomicReference<TinyVocaSpeechPlayer> playerRef = new AtomicReference<>();

        try {
            InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                TinyVocaSpeechPlayer player = new TinyVocaSpeechPlayer(target, new TinyVocaSpeechPlayer.Listener() {
                    @Override public void status(String id, String status) {
                        Log.d("PokopiaTts", "TinyVocaTest Status: " + status);
                    }
                    @Override public void finished(String id, boolean isFailed, boolean isPartial) {
                        failed.set(isFailed);
                        partial.set(isPartial);
                        doneLatch.countDown();
                    }
                });
                playerRef.set(player);
                player.warmup((ready, err) -> {
                    readyOk.set(ready);
                    readyError.set(err);
                    readyLatch.countDown();
                });
            });

            assertTrue("Warmup-Timeout", readyLatch.await(30, TimeUnit.SECONDS));
            assertTrue("Warmup fehlgeschlagen: " + readyError.get(), readyOk.get());

            InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                    assertTrue(playerRef.get().speak("tv-test-1",
                            "Hallo Welt! Piekatschu wartet.", "m10", 1.0f, 0f)));

            assertTrue("Offline-Wiedergabe Timeout", doneLatch.await(25, TimeUnit.SECONDS));
            assertFalse("Offline-Wiedergabe fehlgeschlagen", failed.get());
            assertFalse("Offline-Wiedergabe nur teilgespielt", partial.get());
        } finally {
            TinyVocaSpeechPlayer player = playerRef.get();
            if (player != null) {
                InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
                    player.close();
                    player.close(); // Idempotenz-Check: zweiter Aufruf darf nicht werfen
                });
            }
        }
    }

    @Test(timeout = 60000)
    public void mainActivityWithTinyVocaSurvivesPauseAndRecreate() {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        PowerManager power = (PowerManager) target.getSystemService(Context.POWER_SERVICE);
        KeyguardManager keyguard = (KeyguardManager) target.getSystemService(Context.KEYGUARD_SERVICE);
        Assume.assumeTrue("Gerät muss wach und entsperrt sein", power.isInteractive() && !keyguard.isKeyguardLocked());

        SharedPreferences prefs = target.getSharedPreferences("KameraVorleserPrefs", Context.MODE_PRIVATE);
        Map<String, ?> before = new HashMap<>(prefs.getAll());
        prefs.edit()
                .putBoolean("cloudSpeechConfiguredV1", true)
                .putBoolean("cloudSpeechEnabled", false)
                .putBoolean("tinyVocaConfiguredV1", true)
                .putString("speechEngine", "de.stegmann.kameravorleser.tinyvoca")
                .commit();
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            for (int i = 0; i < 2; i++) {
                scenario.onActivity(activity -> {
                    activity.findViewById(R.id.pauseButton).performClick();
                    activity.findViewById(R.id.pauseButton).performClick();
                });
                scenario.moveToState(Lifecycle.State.CREATED);
                scenario.moveToState(Lifecycle.State.RESUMED);
                scenario.recreate();
            }
            scenario.onActivity(activity -> assertFalse(activity.isFinishing()));
        } finally {
            SharedPreferences.Editor edit = prefs.edit().clear();
            for (Map.Entry<String, ?> e : before.entrySet()) {
                Object v = e.getValue();
                if (v instanceof String) edit.putString(e.getKey(), (String) v);
                else if (v instanceof Boolean) edit.putBoolean(e.getKey(), (Boolean) v);
                else if (v instanceof Float) edit.putFloat(e.getKey(), (Float) v);
                else if (v instanceof Integer) edit.putInt(e.getKey(), (Integer) v);
                else if (v instanceof Long) edit.putLong(e.getKey(), (Long) v);
            }
            edit.commit();
        }
    }
}
