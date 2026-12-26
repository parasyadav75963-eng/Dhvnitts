package com.itfb.dhwanitts;

import android.content.SharedPreferences;
import android.media.AudioFormat;
import android.os.Build;
import android.speech.tts.SynthesisCallback;
import android.speech.tts.SynthesisRequest;
import android.speech.tts.TextToSpeech;
import android.speech.tts.TextToSpeechService;
import android.speech.tts.Voice;
import android.text.TextUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class TtsService extends TextToSpeechService {
    private PiperEngine priEng, secEng;
    private String priMod = "", secMod = "";
    private final Set<String> tunedMods = new HashSet<>();
    private volatile boolean isStopped = false;
    private SharedPreferences prefs;

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences("DhwaniTTS_Prefs", MODE_PRIVATE);
        priEng = new PiperEngine();
        secEng = new PiperEngine();
        try { AnnouncerService.sync(this); } catch (Exception ignored) {}
    }

    @Override protected void onStop() { isStopped = true; EloquenceBridge.stop(); }

    private Locale getCleanLocaleForKey(String k) {
        String l = k.replace(EloquenceBridge.KEY_PREFIX, "").toLowerCase(Locale.ROOT);
        if (l.startsWith("en_in") || l.contains("-en_in")) return new Locale("en", "IN");
        if (l.startsWith("en_gb") || l.contains("-en_gb")) return new Locale("en", "GB");
        if (l.startsWith("en_") || l.startsWith("en-")) return new Locale("en", "US");
        String[] codes = {"hi","mr","te","ta","ml","bn","gu","kn","pa","or","as","sa","ur"};
        for (String c : codes) if (l.startsWith(c + "_") || l.startsWith(c + "-")) return new Locale(c, "IN");
        if (l.startsWith("ne_") || l.startsWith("ne-")) return new Locale("ne", "NP");
        String[] p = l.split("[-_]");
        if (p.length >= 2 && p[0].length() == 2 && p[1].length() == 2) return new Locale(p[0], p[1].toUpperCase(Locale.ROOT));
        return new Locale("en", "US");
    }

    private List<File> getInstalledModelFiles() {
        List<File> m = new ArrayList<>();
        File[] fs = new File(getFilesDir(), "voices").listFiles();
        if (fs != null) for (File f : fs) if (f.isFile() && f.getName().endsWith(".onnx") && f.length() > 100000) m.add(f);
        Collections.sort(m, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return m;
    }

    private String normalizeLangToIso2(String l) {
        if (l == null || l.isEmpty()) return "en";
        String s = l.toLowerCase(Locale.ROOT).trim();
        String[][] map = {{"eng","en"},{"hin","hi"},{"mar","mr"},{"tel","te"},{"tam","ta"},{"mal","ml"},
                {"ben","bn"},{"guj","gu"},{"kan","kn"},{"pan","pa"},{"ori","or"},{"ory","or"},
                {"asm","as"},{"san","sa"},{"nep","ne"},{"urd","ur"},{"spa","es"},{"fra","fr"},{"deu","de"},{"ita","it"}};
        for (String[] m : map) if (s.startsWith(m[0]) || s.equals(m[1])) return m[1];
        return s.length() >= 2 ? s.substring(0, 2) : "en";
    }

    private String resolveModelPath(String k) {
        if (TextUtils.isEmpty(k) || EloquenceBridge.isEloquenceKey(k)) return "";
        File d = new File(k);
        if (d.exists() && d.isFile()) return d.getAbsolutePath();
        File f = new File(new File(getFilesDir(), "voices"), k.endsWith(".onnx") ? k : k + ".onnx");
        return f.exists() ? f.getAbsolutePath() : "";
    }

    private String findFirstPiperForIso(String iso, String prefSuffix) {
        if (!TextUtils.isEmpty(prefSuffix)) {
            for (File f : getInstalledModelFiles()) {
                String fn = f.getName(), fk = fn.replace(".onnx", "");
                if (EloquenceBridge.isVoiceEnabled(this, fk) && getCleanLocaleForKey(fk).getLanguage().equalsIgnoreCase(iso) && fn.endsWith(prefSuffix))
                    return f.getAbsolutePath();
            }
        }
        for (File f : getInstalledModelFiles()) {
            String fk = f.getName().replace(".onnx", "");
            if (EloquenceBridge.isVoiceEnabled(this, fk) && getCleanLocaleForKey(fk).getLanguage().equalsIgnoreCase(iso))
                return f.getAbsolutePath();
        }
        return "";
    }

    private String resolvePrimaryKey() {
        String sv = prefs != null ? prefs.getString("saved_voice_key", "") : "";
        if (EloquenceBridge.isDeprecatedHindiEloquence(sv)) {
            String hi = findFirstPiperForIso("hi", "");
            sv = !hi.isEmpty() ? new File(hi).getName().replace(".onnx", "") : "evv__en_US__0";
            if (prefs != null) prefs.edit().putString("saved_voice_key", sv).apply();
        }
        if (EloquenceBridge.isEloquenceKey(sv)) return sv;
        if (!sv.isEmpty() && !resolveModelPath(sv).isEmpty()) return sv;
        String mp = prefs != null ? resolveModelPath(prefs.getString("saved_model_path", "")) : "";
        if (!mp.isEmpty()) return new File(mp).getName().replace(".onnx", "");
        List<File> all = getInstalledModelFiles();
        if (!all.isEmpty()) return all.get(0).getName().replace(".onnx", "");
        return "evv__en_US__0";
    }

    private String resolveTargetKeyForIso(String iso, String primaryKey) {
        if (TextUtils.isEmpty(iso)) return primaryKey;
        String normIso = normalizeLangToIso2(iso);
        String priIso = getCleanLocaleForKey(primaryKey).getLanguage();
        if (priIso.equalsIgnoreCase(normIso)) return primaryKey;
        if (!EloquenceBridge.isLangMixEnabled(this, normIso)) return primaryKey;

        String chosen = EloquenceBridge.getDefaultVoiceForLang(this, normIso);
        if (!TextUtils.isEmpty(chosen) && !EloquenceBridge.isDeprecatedHindiEloquence(chosen)) {
            if (EloquenceBridge.isEloquenceKey(chosen)) return chosen;
            if (!resolveModelPath(chosen).isEmpty()) return chosen;
        }
        String suf = primaryKey.contains("__turbo") ? "__turbo.onnx" : (primaryKey.contains("__crisp") ? "__crisp.onnx" : (primaryKey.contains("__sonic") ? "__sonic.onnx" : ".onnx"));
        String piperPath = findFirstPiperForIso(normIso, suf);
        if (!piperPath.isEmpty()) return new File(piperPath).getName().replace(".onnx", "");
        if ("en".equals(normIso)) return "evv__en_US__0";
        return primaryKey;
    }

    @Override public List<Voice> onGetVoices() {
        List<Voice> list = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 21) {
            Set<String> feat = new HashSet<>();
            for (File f : getInstalledModelFiles()) {
                String k = f.getName().replace(".onnx", "");
                list.add(new Voice(k, getCleanLocaleForKey(k), 500, 100, false, feat));
            }
            for (VoiceModel evv : EloquenceBridge.getBuiltInVoices()) {
                list.add(new Voice(evv.getKey(), getCleanLocaleForKey(evv.getKey()), 500, 100, false, feat));
            }
        }
        return list;
    }

    @Override public int onIsValidVoiceName(String n) {
        if (TextUtils.isEmpty(n) || EloquenceBridge.isDeprecatedHindiEloquence(n)) return TextToSpeech.ERROR;
        if (EloquenceBridge.isEloquenceKey(n)) return TextToSpeech.SUCCESS;
        return !resolveModelPath(n).isEmpty() ? TextToSpeech.SUCCESS : TextToSpeech.ERROR;
    }

    @Override public int onLoadVoice(String n) { return onIsValidVoiceName(n); }

    @Override public String onGetDefaultVoiceNameFor(String l, String c, String v) {
        return resolvePrimaryKey();
    }

    @Override protected String[] onGetLanguage() {
        Locale loc = getCleanLocaleForKey(resolvePrimaryKey());
        return new String[]{loc.getISO3Language(), loc.getISO3Country(), loc.getVariant()};
    }

    @Override protected int onIsLanguageAvailable(String l, String c, String v) {
        String iso = normalizeLangToIso2(l);
        for (File f : getInstalledModelFiles())
            if (getCleanLocaleForKey(f.getName()).getLanguage().equalsIgnoreCase(iso)) return TextToSpeech.LANG_COUNTRY_AVAILABLE;
        if ("en".equals(iso) || "es".equals(iso) || "fr".equals(iso) || "de".equals(iso) || "it".equals(iso))
            return TextToSpeech.LANG_COUNTRY_AVAILABLE;
        return TextToSpeech.LANG_AVAILABLE;
    }

    @Override protected int onLoadLanguage(String l, String c, String v) { return onIsLanguageAvailable(l, c, v); }

    private void writeSilenceMs(SynthesisCallback cb, int sr, int ms, int maxB) {
        if (ms <= 0 || isStopped) return;
        int totalBytes = ((sr * ms) / 1000) * 2;
        if (totalBytes % 2 != 0) totalBytes++;
        byte[] sil = new byte[Math.min(maxB, 4096)];
        int rem = totalBytes;
        while (rem > 0 && !isStopped) {
            int len = Math.min(rem, sil.length);
            cb.audioAvailable(sil, 0, len);
            rem -= len;
        }
    }

    private byte[] synthDual(String chunk, String mod, String esp, float spd) {
        PiperEngine.applyModeForPath(mod);
        if (mod.equals(priMod)) return priEng.synthesizeText(chunk, spd);
        if (mod.equals(secMod)) return secEng.synthesizeText(chunk, spd);
        if (!tunedMods.contains(mod)) {
            String ck = new File(mod).getName().replace(".onnx", "").replace("__turbo","").replace("__crisp","").replace("__sonic","");
            VoiceLangHelper.tuneConfigForZeroStutter(new File(mod + ".json"), ck);
            tunedMods.add(mod);
        }
        if (priMod.isEmpty()) {
            if (priEng.initEngine(mod, mod + ".json", esp)) { priMod = mod; return priEng.synthesizeText(chunk, spd); }
        } else {
            if (secEng.initEngine(mod, mod + ".json", esp)) { secMod = mod; return secEng.synthesizeText(chunk, spd); }
        }
        return null;
    }

    @Override protected void onSynthesizeText(SynthesisRequest req, SynthesisCallback cb) {
        isStopped = false;
        CharSequence cs = req.getCharSequenceText();
        if (TextUtils.isEmpty(cs)) { cb.start(22050, AudioFormat.ENCODING_PCM_16BIT, 1); cb.done(); return; }

        String rawStr = cs.toString();
        String primaryKey = resolvePrimaryKey();
        String baseIso = getCleanLocaleForKey(primaryKey).getLanguage();

        int ratePref = prefs != null ? prefs.getInt("speech_rate", 50) : 50;
        int pitchPref = prefs != null ? prefs.getInt("pitch_rate", 50) : 50;
        int boost = prefs != null ? prefs.getInt("volume_boost", 100) : 100;
        int sysRate = req.getSpeechRate();
        int sysPitch = req.getPitch();
        boolean forceSpd = prefs != null && prefs.getBoolean("force_speech", false);
        boolean forcePitch = prefs != null && prefs.getBoolean("force_pitch", false);
        int numM = prefs != null ? prefs.getInt("num_pos", 0) : 0;
        int puncM = prefs != null ? prefs.getInt("punc_pos", 0) : 0;

        int evvRate = forceSpd ? Math.max(20, ratePref * 2) : (sysRate > 0 ? Math.max(20, Math.min(400, (sysRate * ratePref) / 50)) : Math.max(20, ratePref * 2));
        int evvPitch = forcePitch ? Math.max(25, Math.min(200, pitchPref * 2)) : (sysPitch > 0 ? Math.max(25, Math.min(200, (sysPitch * pitchPref) / 50)) : Math.max(25, Math.min(200, pitchPref * 2)));
        float homeSpd = Math.max(0.5f, Math.min(2.0f, ratePref / 50f));
        float tbSpd = (sysRate > 0) ? Math.max(0.5f, Math.min(2.5f, sysRate / 100f)) : 1.0f;
        float piperSpd = forceSpd ? homeSpd : Math.max(0.45f, Math.min(2.5f, tbSpd * homeSpd));
        float homePitch = 0.5f + (pitchPref / 100.0f);
        float piperPitch = (!forcePitch && sysPitch > 0) ? Math.max(0.5f, Math.min(2.0f, homePitch * (sysPitch / 100f))) : homePitch;

        List<String[]> segs = TtsAudioHelper.segmentByScript(rawStr, baseIso);
        if (segs.isEmpty()) { cb.start(22050, AudioFormat.ENCODING_PCM_16BIT, 1); cb.done(); return; }

        boolean anyEvv = false, anyPiper = false;
        List<String> targetKeys = new ArrayList<>(segs.size());
        for (String[] seg : segs) {
            String tk = resolveTargetKeyForIso(seg[1], primaryKey);
            targetKeys.add(tk);
            if (EloquenceBridge.isEloquenceKey(tk)) anyEvv = true; else anyPiper = true;
        }

        // Ultra-fast zero-overhead path for pure Eloquence utterances
        if (anyEvv && !anyPiper && segs.size() == 1) {
            EloquenceBridge.loadPrefs(this);
            String clean = TtsAudioHelper.cleanForEloquence(this, segs.get(0)[0], numM, puncM);
            EloquenceBridge.streamToCallback(targetKeys.get(0), clean, evvRate, evvPitch, cb, () -> isStopped);
            cb.done();
            return;
        }

        if (anyEvv) EloquenceBridge.loadPrefs(this);
        int outSr = anyEvv ? EloquenceBridge.getActiveSampleRate() : 22050;
        if (!anyEvv) {
            for (String tk : targetKeys) {
                String mp = resolveModelPath(tk);
                if (!mp.isEmpty()) { outSr = TtsAudioHelper.getCachedSampleRate(mp + ".json"); break; }
            }
        }
        cb.start(outSr, AudioFormat.ENCODING_PCM_16BIT, 1);
        int maxB = cb.getMaxBufferSize() > 0 ? cb.getMaxBufferSize() : 4096;
        String esp = anyPiper ? PiperEngine.setupEspeakData(this) : "";
        boolean wrote = false;

        for (int si = 0; si < segs.size() && !isStopped; si++) {
            String segText = segs.get(si)[0];
            String tk = targetKeys.get(si);
            if (EloquenceBridge.isEloquenceKey(tk)) {
                String clean = TtsAudioHelper.cleanForEloquence(this, segText, numM, puncM);
                if (!clean.isEmpty() && EloquenceBridge.streamSegmentToCallback(tk, clean, evvRate, evvPitch, cb, () -> isStopped)) {
                    wrote = true;
                }
            } else {
                String modPath = resolveModelPath(tk);
                if (modPath.isEmpty()) continue;
                String clean = TtsAudioHelper.cleanForPiper(this, segText, numM, puncM);
                List<String> chunks = TtsAudioHelper.splitIntoFastChunks(clean);
                int modSr = TtsAudioHelper.getCachedSampleRate(modPath + ".json");
                for (int ci = 0; ci < chunks.size() && !isStopped; ci++) {
                    String ch = chunks.get(ci);
                    byte[] raw;
                    synchronized (PiperEngine.class) { raw = synthDual(ch, modPath, esp, piperSpd); }
                    if (raw != null && raw.length > 0 && !isStopped) {
                        byte[] enh = TtsAudioHelper.enhanceCleanAudio(raw, boost);
                        byte[] pcm = TtsAudioHelper.resampleLinear(enh, modSr, outSr, piperPitch);
                        if (pcm != null && pcm.length > 0) {
                            wrote = true;
                            for (int off = 0; off < pcm.length && !isStopped; ) {
                                int len = Math.min(maxB, pcm.length - off);
                                cb.audioAvailable(pcm, off, len);
                                off += len;
                            }
                            boolean hasMore = (ci < chunks.size() - 1) || (si < segs.size() - 1);
                            if (hasMore && !isStopped) {
                                int pauseMs = TtsAudioHelper.getNaturalPauseMs(ch);
                                if (pauseMs > 0) writeSilenceMs(cb, outSr, pauseMs, maxB);
                            }
                        }
                    }
                }
            }
        }
        if (!wrote && !isStopped) { byte[] sil = new byte[320]; cb.audioAvailable(sil, 0, sil.length); }
        cb.done();
    }

    @Override public void onDestroy() {
        isStopped = true;
        if (priEng != null) { priEng.destroyEngine(); priMod = ""; }
        if (secEng != null) { secEng.destroyEngine(); secMod = ""; }
        EloquenceBridge.release();
        super.onDestroy();
    }
}
