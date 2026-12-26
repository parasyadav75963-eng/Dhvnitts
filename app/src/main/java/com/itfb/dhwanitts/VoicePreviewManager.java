package com.itfb.dhwanitts;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class VoicePreviewManager {
    private static final ExecutorService EXEC = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicInteger GEN = new AtomicInteger(0);
    private static final Object LOCK = new Object();
    private static MediaPlayer onlinePlayer = null;
    private static volatile String activeKey = null;
    private static WeakReference<Runnable> uiRef = null;

    public static boolean isPlaying(String key) {
        return key != null && key.equals(activeKey);
    }

    private static void notifyUi(Runnable extra) {
        MAIN.post(() -> {
            if (extra != null) extra.run();
            Runnable cb = uiRef != null ? uiRef.get() : null;
            if (cb != null && cb != extra) cb.run();
        });
    }

    private static void releaseMp(MediaPlayer mp) {
        if (mp == null) return;
        try { if (mp.isPlaying()) mp.stop(); } catch (Exception ignored) {}
        try { mp.release(); } catch (Exception ignored) {}
    }

    public static void stopAll() {
        GEN.incrementAndGet();
        PiperAudioPlayer.stopAudio();
        MediaPlayer old;
        synchronized (LOCK) { old = onlinePlayer; onlinePlayer = null; }
        releaseMp(old);
        boolean had = activeKey != null;
        activeKey = null;
        if (had) notifyUi(null);
    }

    public static void togglePreview(Context ctx, VoiceModel v, File mFile, File cFile, Runnable onChanged) {
        String key = v.getKey();
        if (key != null && key.equals(activeKey)) { stopAll(); notifyUi(onChanged); return; }
        stopAll();
        final int myGen = GEN.get();
        activeKey = key;
        uiRef = new WeakReference<>(onChanged);
        notifyUi(onChanged);
        final Context app = ctx.getApplicationContext();
        final Runnable done = () -> MAIN.post(() -> {
            if (myGen == GEN.get()) { activeKey = null; notifyUi(null); }
        });
        EXEC.execute(() -> {
            try {
                if (myGen != GEN.get()) return;
                if (EloquenceBridge.isEloquenceKey(key)) {
                    String txt = VoiceLangHelper.getSampleTextForVoice(key.replace(EloquenceBridge.KEY_PREFIX, ""));
                    EloquenceBridge.loadPrefs(app);
                    byte[] pcm = EloquenceBridge.synthesizePcm(key, txt, 100, 100);
                    if (myGen == GEN.get() && pcm != null && pcm.length > 0)
                        PiperAudioPlayer.playAudio(pcm, EloquenceBridge.getActiveSampleRate(), done);
                    else done.run();
                } else if (mFile.exists() && mFile.length() > 1024 && cFile.exists()) {
                    String ck = key.replace("__turbo", "").replace("__crisp", "").replace("__sonic", "");
                    String txt = PronunciationDictionary.apply(app, VoiceLangHelper.getSampleTextForVoice(ck));
                    VoiceLangHelper.tuneConfigForZeroStutter(cFile, ck);
                    byte[] raw = null;
                    synchronized (PiperEngine.class) {
                        if (myGen != GEN.get()) return;
                        PiperEngine eng = new PiperEngine();
                        PiperEngine.applyModeForPath(mFile.getAbsolutePath());
                        if (eng.initEngine(mFile.getAbsolutePath(), cFile.getAbsolutePath(), PiperEngine.setupEspeakData(app))) {
                            raw = eng.synthesizeText(txt, 1.0f);
                            eng.destroyEngine();
                        }
                    }
                    if (myGen == GEN.get() && raw != null && raw.length > 0)
                        PiperAudioPlayer.playAudio(TtsAudioHelper.enhanceCleanAudio(raw, 100), VoiceLangHelper.readSampleRate(cFile), done);
                    else done.run();
                } else {
                    String url = VoiceLangHelper.getCustomPreviewUrl(key);
                    if (url.isEmpty()) {
                        String mp = v.getModelPath() != null ? v.getModelPath() : "";
                        if (!mp.startsWith("http") || mp.startsWith("https://huggingface.co/rhasspy/piper-voices/resolve/main/")) {
                            String rel = mp.replace("https://huggingface.co/rhasspy/piper-voices/resolve/main/", "");
                            int idx = rel.lastIndexOf('/');
                            if (idx > 0) url = "https://rhasspy.github.io/piper-samples/samples/" + rel.substring(0, idx) + "/speaker_0.mp3";
                        }
                    }
                    if (url.isEmpty()) {
                        MAIN.post(() -> Toast.makeText(app, "Download voice to play preview", Toast.LENGTH_SHORT).show());
                        done.run(); return;
                    }
                    MediaPlayer p = new MediaPlayer();
                    p.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                    p.setDataSource(url);
                    p.setOnCompletionListener(mp1 -> { releaseMp(mp1); done.run(); });
                    p.setOnErrorListener((mp1, w, e) -> {
                        releaseMp(mp1);
                        MAIN.post(() -> Toast.makeText(app, "Online preview unavailable.", Toast.LENGTH_SHORT).show());
                        done.run(); return true;
                    });
                    p.prepare();
                    synchronized (LOCK) {
                        if (myGen != GEN.get()) { releaseMp(p); return; }
                        onlinePlayer = p;
                    }
                    p.start();
                }
            } catch (Exception e) {
                if (myGen == GEN.get()) MAIN.post(() -> Toast.makeText(app, "Preview failed. Check internet.", Toast.LENGTH_SHORT).show());
                done.run();
            }
        });
    }
}
