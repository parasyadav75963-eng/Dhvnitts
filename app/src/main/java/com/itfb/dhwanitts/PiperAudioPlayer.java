package com.itfb.dhwanitts;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;
import java.util.concurrent.atomic.AtomicInteger;

public class PiperAudioPlayer {
    private static final String TAG = "PiperAudioPlayer";
    private static AudioTrack currentTrack = null;
    private static final AtomicInteger PLAY_GEN = new AtomicInteger(0);

    public static void playAudio(final byte[] pcmData, final int sampleRate) {
        playAudio(pcmData, sampleRate, null);
    }

    public static void playAudio(final byte[] pcmData, final int sampleRate, final Runnable onDone) {
        if (pcmData == null || pcmData.length == 0) { if (onDone != null) onDone.run(); return; }
        stopAudio();
        final int myGen = PLAY_GEN.get();
        new Thread(() -> {
            AudioTrack tr = null;
            try {
                if (myGen != PLAY_GEN.get()) return;
                int minB = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                tr = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(sampleRate)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(Math.max(minB * 2, 8192))
                        .setTransferMode(AudioTrack.MODE_STREAM).build();
                synchronized (PiperAudioPlayer.class) {
                    if (myGen != PLAY_GEN.get()) { tr.release(); tr = null; return; }
                    currentTrack = tr;
                }
                tr.play();
                int off = 0;
                while (off < pcmData.length && myGen == PLAY_GEN.get() && tr.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    int w = tr.write(pcmData, off, Math.min(4096, pcmData.length - off));
                    if (w <= 0) break;
                    off += w;
                }
                if (myGen == PLAY_GEN.get()) Thread.sleep(150);
            } catch (Exception e) { Log.e(TAG, "Preview error: " + e.getMessage()); }
            finally {
                synchronized (PiperAudioPlayer.class) {
                    if (tr != null) {
                        if (currentTrack == tr) currentTrack = null;
                        try { if (tr.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) tr.stop(); } catch (Exception ignored) {}
                        try { tr.release(); } catch (Exception ignored) {}
                    }
                }
                if (onDone != null && myGen == PLAY_GEN.get()) onDone.run();
            }
        }).start();
    }

    public static synchronized void stopAudio() {
        PLAY_GEN.incrementAndGet();
        if (currentTrack != null) {
            try { currentTrack.pause(); currentTrack.flush(); currentTrack.stop(); } catch (Exception ignored) {}
            try { currentTrack.release(); } catch (Exception ignored) {}
            currentTrack = null;
        }
    }
}
