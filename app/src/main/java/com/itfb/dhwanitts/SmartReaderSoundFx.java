package com.itfb.dhwanitts;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class SmartReaderSoundFx {
    private static final int SR = 22050;
    private static final String PREF = "DhwaniTTS_Prefs";
    private static final String KEY_PAGE_SFX = "reader_page_turn_sfx";

    private static final AtomicBoolean scanning = new AtomicBoolean(false);
    private static final Object LOOP_LOCK = new Object();
    private static final ExecutorService fxPool = Executors.newSingleThreadExecutor();
    private static AudioTrack activeLoopTrack = null;

    private static short[] cachedScanLoop = null;
    private static short[] cachedComplete = null;
    private static short[] cachedPageTurn = null;

    public static boolean isPageSoundEnabled(Context ctx) {
        if (ctx == null) return true;
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getBoolean(KEY_PAGE_SFX, true);
    }

    public static void setPageSoundEnabled(Context ctx, boolean enabled) {
        if (ctx == null) return;
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putBoolean(KEY_PAGE_SFX, enabled).apply();
    }

    private static AudioTrack buildTrack(int minBytes) {
        int minBuf = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int buf = Math.max(minBuf * 2, minBytes);
        return new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SR)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(buf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build();
    }

    private static short[] getScanLoopPcm() {
        if (cachedScanLoop != null) return cachedScanLoop;
        double[] notes = {261.63, 329.63, 392.00, 493.88, 392.00, 329.63};
        int noteLen = (int) (SR * 0.48);
        short[] pcm = new short[notes.length * noteLen];
        for (int n = 0; n < notes.length; n++) {
            double f = notes[n];
            int off = n * noteLen;
            for (int i = 0; i < noteLen; i++) {
                double t = (double) i / SR;
                double p = (double) i / noteLen;
                double env = Math.sin(Math.PI * p);
                env = Math.pow(env, 1.35);
                double sig = 0.75 * Math.sin(2.0 * Math.PI * f * t)
                        + 0.25 * Math.sin(2.0 * Math.PI * (f * 2.0) * t);
                pcm[off + i] = (short) (sig * env * 4200.0);
            }
        }
        cachedScanLoop = pcm;
        return pcm;
    }

    private static short[] getScanCompletePcm() {
        if (cachedComplete != null) return cachedComplete;
        double[] notes = {523.25, 659.25, 783.99, 1046.50};
        int step = (int) (SR * 0.11);
        int tail = (int) (SR * 0.45);
        int total = step * (notes.length - 1) + tail;
        double[] mix = new double[total];
        for (int n = 0; n < notes.length; n++) {
            double f = notes[n];
            int start = n * step;
            int dur = (n == notes.length - 1) ? tail : (int) (SR * 0.28);
            for (int i = 0; i < dur && (start + i) < total; i++) {
                double t = (double) i / SR;
                double atk = Math.min(1.0, i / (SR * 0.012));
                double dec = Math.exp(-6.5 * t);
                double s = 0.8 * Math.sin(2.0 * Math.PI * f * t)
                        + 0.2 * Math.sin(2.0 * Math.PI * f * 2.0 * t);
                mix[start + i] += s * atk * dec * 9500.0;
            }
        }
        short[] pcm = new short[total + (SR / 8)];
        for (int i = 0; i < total; i++) {
            pcm[i] = (short) Math.max(-30000, Math.min(30000, mix[i]));
        }
        cachedComplete = pcm;
        return pcm;
    }

    private static short[] getPageTurnPcm() {
        if (cachedPageTurn != null) return cachedPageTurn;
        int len = (int) (SR * 0.34);
        short[] pcm = new short[len + (SR / 10)];
        Random rnd = new Random(4207);
        double lp = 0.0, hp = 0.0, prevIn = 0.0;
        for (int i = 0; i < len; i++) {
            double u = (double) i / len;
            double white = rnd.nextDouble() * 2.0 - 1.0;
            double cut = (u < 0.48) ? (0.18 + 0.32 * (u / 0.48)) : (0.50 - 0.36 * ((u - 0.48) / 0.52));
            lp += cut * (white - lp);
            hp = 0.86 * (hp + lp - prevIn);
            prevIn = lp;

            double env;
            if (u < 0.14) env = u / 0.14;
            else if (u < 0.46) env = 1.0 - 0.25 * ((u - 0.14) / 0.32);
            else if (u < 0.62) env = 0.75 + 0.25 * Math.sin(Math.PI * ((u - 0.46) / 0.16));
            else env = Math.pow(1.0 - ((u - 0.62) / 0.38), 1.8);

            double flutter = 0.85 + 0.15 * Math.sin(2.0 * Math.PI * 24.0 * ((double) i / SR));
            double val = (hp * 0.82 + lp * 0.18) * env * flutter * 14500.0;
            pcm[i] = (short) Math.max(-30000, Math.min(30000, val));
        }
        cachedPageTurn = pcm;
        return pcm;
    }

    public static void startScanningLoop() {
        if (scanning.getAndSet(true)) return;
        new Thread(() -> {
            AudioTrack tr = null;
            try {
                short[] loop = getScanLoopPcm();
                tr = buildTrack(4096);
                synchronized (LOOP_LOCK) { activeLoopTrack = tr; }
                tr.play();
                int pos = 0;
                int chunk = 1024;
                while (scanning.get()) {
                    int n = Math.min(chunk, loop.length - pos);
                    int written = tr.write(loop, pos, n);
                    if (written <= 0) break;
                    pos += n;
                    if (pos >= loop.length) pos = 0;
                }
            } catch (Exception ignored) {
            } finally {
                synchronized (LOOP_LOCK) {
                    if (activeLoopTrack == tr) activeLoopTrack = null;
                }
                if (tr != null) {
                    try { tr.stop(); } catch (Exception ignored) {}
                    try { tr.release(); } catch (Exception ignored) {}
                }
            }
        }, "SmartReaderScanSfx").start();
    }

    public static void stopScanningLoop() {
        scanning.set(false);
        synchronized (LOOP_LOCK) {
            if (activeLoopTrack != null) {
                try { activeLoopTrack.pause(); activeLoopTrack.flush(); } catch (Exception ignored) {}
            }
        }
    }

    private static void playOneShot(final short[] pcm) {
        fxPool.execute(() -> {
            AudioTrack tr = null;
            try {
                tr = buildTrack(pcm.length * 2);
                tr.play();
                tr.write(pcm, 0, pcm.length);
                Thread.sleep(120);
            } catch (Exception ignored) {
            } finally {
                if (tr != null) {
                    try { tr.stop(); } catch (Exception ignored) {}
                    try { tr.release(); } catch (Exception ignored) {}
                }
            }
        });
    }

    public static void playScanComplete() {
        stopScanningLoop();
        playOneShot(getScanCompletePcm());
    }

    public static void playPageTurn(Context ctx) {
        if (!isPageSoundEnabled(ctx)) return;
        playOneShot(getPageTurnPcm());
    }
}
