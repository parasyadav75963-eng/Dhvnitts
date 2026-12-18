package com.itfb.dhwanitts;

import android.content.Context;
import android.text.TextUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class TtsAudioHelper {
    private static final ConcurrentHashMap<String, Integer> SR_CACHE = new ConcurrentHashMap<>();

    public static int getCachedSampleRate(String configPath) {
        if (TextUtils.isEmpty(configPath)) return 22050;
        Integer v = SR_CACHE.get(configPath);
        if (v != null) return v;
        int sr = VoiceLangHelper.readSampleRate(new File(configPath));
        SR_CACHE.put(configPath, sr);
        return sr;
    }

    public static String detectCharLang(char c) {
        if (c >= 0x0900 && c <= 0x097F) return "hi";
        if (c >= 0x0980 && c <= 0x09FF) return "bn";
        if (c >= 0x0A00 && c <= 0x0A7F) return "pa";
        if (c >= 0x0A80 && c <= 0x0AFF) return "gu";
        if (c >= 0x0B00 && c <= 0x0B7F) return "or";
        if (c >= 0x0B80 && c <= 0x0BFF) return "ta";
        if (c >= 0x0C00 && c <= 0x0C7F) return "te";
        if (c >= 0x0C80 && c <= 0x0CFF) return "kn";
        if (c >= 0x0D00 && c <= 0x0D7F) return "ml";
        if (c >= 0x0600 && c <= 0x06FF) return "ur";
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) return "en";
        return "";
    }

    public static List<String[]> segmentByScript(String text, String defaultLang) {
        List<String[]> segs = new ArrayList<>();
        if (TextUtils.isEmpty(text)) return segs;
        StringBuilder sb = new StringBuilder();
        String cur = "";
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            String det = detectCharLang(c);
            if (det.isEmpty()) sb.append(c);
            else if (cur.isEmpty() || cur.equals(det)) { cur = det; sb.append(c); }
            else {
                String s = sb.toString().trim();
                if (!s.isEmpty()) segs.add(new String[]{s, cur});
                sb.setLength(0); sb.append(c); cur = det;
            }
        }
        String rem = sb.toString().trim();
        if (!rem.isEmpty()) segs.add(new String[]{rem, cur.isEmpty() ? defaultLang : cur});
        return segs;
    }

    public static List<String> splitIntoFastChunks(String text) {
        List<String> out = new ArrayList<>();
        if (TextUtils.isEmpty(text)) return out;
        for (String p : text.split("(?<=[.!?।\\n,;:])\\s+")) {
            String t = p.trim();
            while (t.length() > 140) {
                int cut = t.lastIndexOf(' ', 140);
                if (cut < 40) cut = 140;
                out.add(t.substring(0, cut).trim());
                t = t.substring(cut).trim();
            }
            if (!t.isEmpty()) out.add(t);
        }
        if (out.isEmpty() && !text.trim().isEmpty()) out.add(text.trim());
        return out;
    }

    public static int getNaturalPauseMs(String chunk) {
        if (TextUtils.isEmpty(chunk)) return 0;
        char last = chunk.charAt(chunk.length() - 1);
        if (last == '.' || last == '।' || last == '?' || last == '!') return 180;
        if (last == ',' || last == ';' || last == ':') return 85;
        return 0;
    }

    public static String cleanForPiper(Context ctx, String in, int numMode, int puncMode) {
        if (TextUtils.isEmpty(in)) return "";
        String o = PronunciationDictionary.apply(ctx, in);
        o = o.replaceAll("(?i)\\btts\\b", "T T S").replaceAll("(?i)\\bapk\\b", "A P K")
             .replaceAll("(?i)\\bui\\b", "U I").replaceAll("(?i)\\bwifi\\b", "Wi-Fi")
             .replaceAll("(?i)\\bbtn\\b", "button").replaceAll("(?i)\\bmb\\b", "megabytes")
             .replaceAll("(?i)\\bgb\\b", "gigabytes").replaceAll("(?i)\\bkb\\b", "kilobytes")
             .replaceAll("(?i)\\bitfb\\b", "I T F B");
        if (numMode == 1) o = o.replaceAll("(\\d)", " $1 ");
        if (puncMode == 0) o = o.replaceAll("[*#~^`|<>{}\\[\\]\\\\]", " ");
        else if (puncMode >= 2) {
            o = o.replace(":", " colon ").replace(";", " semicolon ")
                 .replace("/", " slash ").replace("*", " star ");
            if (puncMode >= 3) {
                o = o.replace("?", " question mark ").replace("!", " exclamation mark ");
            }
        }
        return o.replaceAll("\\s+", " ").trim();
    }

    public static String cleanForEloquence(Context ctx, String in, int numMode, int puncMode) {
        if (TextUtils.isEmpty(in)) return "";
        String o = PronunciationDictionary.normalizeForEloquence(ctx, in);
        if (numMode == 1) o = o.replaceAll("(\\d)", " $1 ");
        return EloquenceBridge.expandEmojisAndPunctuation(o, puncMode);
    }

    public static byte[] enhanceCleanAudio(byte[] rawPcm, int boost) {
        if (rawPcm == null || rawPcm.length < 4) return rawPcm;
        int n = rawPcm.length / 2;
        short[] s = new short[n];
        for (int i = 0; i < n; i++) s[i] = (short) (((rawPcm[i * 2 + 1]) << 8) | (rawPcm[i * 2] & 0xFF));
        int st = 0, en = n - 1, thr = 140;
        while (st < n - 96 && Math.abs(s[st]) < thr) st++;
        st = Math.max(0, st - 32);
        while (en > st + 160 && Math.abs(s[en]) < thr) en--;
        en = Math.min(n - 1, en + 64);
        int len = en - st + 1;
        if (len <= 0) return new byte[0];

        double sumSq = 0;
        for (int i = 0; i < len; i++) { float x = s[st + i]; sumSq += x * x; }
        float rms = (float) Math.sqrt(sumSq / Math.max(1, len));
        float target = 6800.0f * Math.max(1.0f, Math.min(1.25f, boost / 100.0f));
        float gain = Math.max(1.0f, Math.min(2.1f, (rms > 120f) ? (target / rms) : 1.35f));

        byte[] out = new byte[len * 2];
        for (int i = 0; i < len; i++) {
            float v = s[st + i] * gain;
            if (i < 24) v *= (i / 24.0f);
            else if (len - 1 - i < 24) v *= ((len - 1 - i) / 24.0f);
            if (v > 24000f) v = 24000f + (float) Math.tanh((v - 24000f) / 9000f) * 7800f;
            else if (v < -24000f) v = -24000f - (float) Math.tanh((-v - 24000f) / 9000f) * 7800f;
            int pcm = Math.max(-32760, Math.min(32760, Math.round(v)));
            out[i * 2] = (byte) (pcm & 0xFF);
            out[i * 2 + 1] = (byte) ((pcm >> 8) & 0xFF);
        }
        return out;
    }

    public static byte[] resampleLinear(byte[] pcm, int inSr, int outSr, float pitch) {
        if (pcm == null || pcm.length < 4) return pcm;
        double step = ((double) inSr / (double) outSr) * pitch;
        if (Math.abs(step - 1.0) < 0.015) return pcm;
        int inS = pcm.length / 2, outS = Math.max(1, (int) (inS / step));
        byte[] out = new byte[outS * 2];
        for (int i = 0; i < outS; i++) {
            double src = i * step;
            int i0 = (int) src, i1 = Math.min(i0 + 1, inS - 1);
            double f = src - i0;
            short s0 = (short) (((pcm[i0 * 2 + 1]) << 8) | (pcm[i0 * 2] & 0xFF));
            short s1 = (short) (((pcm[i1 * 2 + 1]) << 8) | (pcm[i1 * 2] & 0xFF));
            int val = (int) (s0 + f * (s1 - s0));
            out[i * 2] = (byte) (val & 0xFF);
            out[i * 2 + 1] = (byte) ((val >> 8) & 0xFF);
        }
        return out;
    }
}
