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

    public static String detectCharLang(char c) { return detectCharLang(c, "hi"); }

    public static String detectCharLang(char c, String defLang) {
        if (c >= 0x0900 && c <= 0x097F) return ("mr".equals(defLang) || "ne".equals(defLang) || "sa".equals(defLang)) ? defLang : "hi";
        if (c >= 0x0980 && c <= 0x09FF) return "as".equals(defLang) ? "as" : "bn";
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
            String det = detectCharLang(c, defaultLang);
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
            while (!t.isEmpty()) {
                int lim = out.isEmpty() ? 48 : 105;
                if (t.length() <= lim) { out.add(t); break; }
                int cut = t.lastIndexOf(' ', lim);
                if (cut < (out.isEmpty() ? 18 : 36)) cut = lim;
                out.add(t.substring(0, cut).trim());
                t = t.substring(cut).trim();
            }
        }
        if (out.isEmpty() && !text.trim().isEmpty()) out.add(text.trim());
        return out;
    }

    public static int getNaturalPauseMs(String chunk) {
        if (TextUtils.isEmpty(chunk)) return 0;
        char last = chunk.charAt(chunk.length() - 1);
        if (last == '.' || last == '।' || last == '?' || last == '!') return 135;
        if (last == ',' || last == ';' || last == ':') return 65;
        return 0;
    }

    public static String cleanForPiper(Context ctx, String in, int numMode, int puncMode) {
        if (TextUtils.isEmpty(in)) return "";
        String o = PronunciationDictionary.apply(ctx, in);
        o = o.replaceAll("(?i)\\bwifi\\b", "Wi-Fi").replaceAll("(?i)\\bbtn\\b", "button");
        if (numMode == 1) o = o.replaceAll("(\\d)", " $1 ");
        if (puncMode == 0) o = o.replaceAll("[*#~^`|<>{}\\[\\]\\\\]", " ");
        else if (puncMode >= 2) {
            o = o.replace(":", " colon ").replace(";", " semicolon ").replace("/", " slash ").replace("*", " star ");
            if (puncMode >= 3) o = o.replace("?", " question mark ").replace("!", " exclamation mark ");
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
        double sumSq = 0;
        for (int i = 0; i < n; i++) {
            s[i] = (short) (((rawPcm[i * 2 + 1]) << 8) | (rawPcm[i * 2] & 0xFF));
            sumSq += (double) s[i] * s[i];
        }
        float rms = (float) Math.sqrt(sumSq / Math.max(1, n));
        float target = 6400.0f * Math.max(1.0f, Math.min(1.25f, boost / 100.0f));
        float gain = Math.max(1.0f, Math.min(1.75f, (rms > 180f) ? (target / rms) : 1.15f));
        byte[] out = new byte[n * 2];
        for (int i = 0; i < n; i++) {
            float v = s[i] * gain;
            if (v > 25000f) v = 25000f + (float) Math.tanh((v - 25000f) / 8500f) * 7400f;
            else if (v < -25000f) v = -25000f - (float) Math.tanh((-v - 25000f) / 8500f) * 7400f;
            int pcm = Math.max(-32760, Math.min(32760, Math.round(v)));
            out[i * 2] = (byte) (pcm & 0xFF);
            out[i * 2 + 1] = (byte) ((pcm >> 8) & 0xFF);
        }
        return out;
    }

    public static byte[] resampleLinear(byte[] pcm, int inSr, int outSr, float pitch) {
        if (pcm == null || pcm.length < 8) return pcm;
        double step = ((double) inSr / (double) outSr) * pitch;
        if (Math.abs(step - 1.0) < 0.015) return pcm;
        int inS = pcm.length / 2, outS = Math.max(1, (int) (inS / step));
        short[] s = new short[inS];
        for (int i = 0; i < inS; i++) s[i] = (short) (((pcm[i * 2 + 1]) << 8) | (pcm[i * 2] & 0xFF));
        byte[] out = new byte[outS * 2];
        for (int i = 0; i < outS; i++) {
            double src = i * step;
            int i1 = Math.min((int) src, inS - 1), i0 = Math.max(0, i1 - 1);
            int i2 = Math.min(inS - 1, i1 + 1), i3 = Math.min(inS - 1, i1 + 2);
            double f = src - i1, y0 = s[i0], y1 = s[i1], y2 = s[i2], y3 = s[i3];
            double c1 = 0.5 * (y2 - y0), c2 = y0 - 2.5 * y1 + 2.0 * y2 - 0.5 * y3;
            double c3 = 0.5 * (y3 - y0) + 1.5 * (y1 - y2);
            int val = Math.max(-32767, Math.min(32767, (int) Math.round(((c3 * f + c2) * f + c1) * f + y1)));
            out[i * 2] = (byte) (val & 0xFF);
            out[i * 2 + 1] = (byte) ((val >> 8) & 0xFF);
        }
        return out;
    }
}
