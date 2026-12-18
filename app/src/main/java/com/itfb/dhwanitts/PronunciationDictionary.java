package com.itfb.dhwanitts;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class PronunciationDictionary {
    private static final String PREF_KEY = "custom_pronunciation_dict_json";
    private static final Pattern ALL_CAPS = Pattern.compile("\\b[A-Z]{2,}\\b");
    private static final Set<String> ACRONYMS = new HashSet<>(Arrays.asList(
            "OTP", "SMS", "ATM", "PDF", "TTS", "ITFB", "UPI", "URL", "API", "CPU",
            "APK", "CVV", "GPS", "USB", "LED", "LCD", "VIP", "FAQ", "CEO", "OCR",
            "AI", "HD", "UI", "UX", "ID", "OK", "TV", "PC", "FM", "AC", "DC",
            "UK", "CG", "MP", "PM", "WAV", "PNG", "JPG", "DOCX", "HTML", "JSON", "HTTP", "HTTPS"
    ));

    public static boolean hasDevanagari(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0900 && c <= 0x097F) return true;
        }
        return false;
    }

    public static String fixCapsAndCamel(String text) {
        if (text == null || text.isEmpty()) return "";
        String s = text.replaceAll("([a-z])([A-Z])", "$1 $2")
                       .replaceAll("([A-Z]+)([A-Z][a-z])", "$1 $2")
                       .replace('_', ' ');
        Matcher m = ALL_CAPS.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String w = m.group();
            String rep = ACRONYMS.contains(w) ? w : w.toLowerCase(Locale.ROOT);
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String applyCustomDict(Context ctx, String text) {
        if (ctx == null || text.isEmpty()) return text;
        String out = text;
        Map<String, String> custom = getCustomEntries(ctx);
        for (Map.Entry<String, String> e : custom.entrySet()) {
            String k = e.getKey().trim(), v = e.getValue().trim();
            if (!k.isEmpty() && !v.isEmpty()) {
                out = out.replaceAll("(?i)(?<!\\w)" + Pattern.quote(k) + "(?!\\w)", Matcher.quoteReplacement(v));
            }
        }
        return out;
    }

    public static String normalizeForEloquence(Context ctx, String text) {
        if (text == null || text.trim().isEmpty()) return "";
        String out = text.replaceAll("[\u200B\u200E\u200F\uFEFF]", "");
        out = applyCustomDict(ctx, out);
        out = fixCapsAndCamel(out);
        out = out.replaceAll("(?i)\\bRs\\.?\\s*(\\d+)", "$1 rupees")
                 .replaceAll("\\.{2,}", ". ")
                 .replaceAll("!{2,}", "! ")
                 .replaceAll("\\?{2,}", "? ")
                 .replaceAll("[-–—]{2,}", ", ");
        return out.replaceAll("\\s+", " ").trim();
    }

    public static String apply(Context ctx, String text) {
        if (text == null || text.trim().isEmpty()) return "";
        boolean hi = hasDevanagari(text);
        String out = text.replaceAll("[\u200B\u200E\u200F\uFEFF]", "");
        out = applyCustomDict(ctx, out);
        out = EmojiDictionary.replaceEmojis(out, hi);
        out = fixCapsAndCamel(out);

        if (hi) {
            out = out.replace("डॉ.", "डॉक्टर ")
                     .replace("प्रो.", "प्रोफेसर ")
                     .replace("दि.", "दिनांक ")
                     .replace("रु.", "रुपये ")
                     .replace("कि.मी.", "किलोमीटर ")
                     .replace("नं.", "नंबर ")
                     .replace("पृ.", "पृष्ठ ")
                     .replaceAll("₹\\s*(\\d[\\d,\\.]*)", "$1 रुपये ")
                     .replace("₹", " रुपये ")
                     .replace("%", " प्रतिशत ");
        } else {
            out = out.replaceAll("₹\\s*(\\d[\\d,\\.]*)", "$1 rupees ")
                     .replace("₹", " rupees ")
                     .replace("%", " percent ");
        }

        out = out.replace("&", hi ? " और " : " and ")
                 .replace("@", " at ")
                 .replace("+", " plus ")
                 .replaceAll("(?i)\\bRs\\.?\\s*(\\d+)", hi ? "$1 रुपये" : "$1 rupees")
                 .replaceAll("(?i)\\bDr\\.", "Doctor")
                 .replaceAll("(?i)\\bMr\\.", "Mister")
                 .replaceAll("(?i)\\bMrs\\.", "Misses")
                 .replaceAll("(?i)\\bSt\\.", "Saint")
                 .replaceAll("(?i)\\bNo\\.", "Number")
                 .replaceAll("(?i)\\bvs\\.?", "versus")
                 .replaceAll("(?i)\\betc\\.?", "etcetera")
                 .replaceAll("(?i)\\bwhatsapp\\b", "Whats App")
                 .replaceAll("(?i)\\byoutube\\b", "You Tube")
                 .replaceAll("(?i)\\bgithub\\b", "Git Hub")
                 .replaceAll("(?i)\\btermux\\b", "Ter mux")
                 .replaceAll("(?i)\\bdhwani\\s*tts\\b", "Dhwani T T S")
                 .replaceAll("(?i)\\btalk\\s*back\\b", "Talk Back")
                 .replaceAll("(?i)\\bocr\\b", "O C R")
                 .replaceAll("(?i)\\bpdf\\b", "P D F")
                 .replaceAll("(?i)\\bupi\\b", "U P I")
                 .replaceAll("(?i)\\botp\\b", "O T P")
                 .replaceAll("(?i)\\bsms\\b", "S M S")
                 .replaceAll("(?i)\\burl\\b", "U R L")
                 .replaceAll("(?i)\\bapi\\b", "A P I")
                 .replaceAll("(?i)\\bcpu\\b", "C P U")
                 .replaceAll("(?i)\\b5g\\b", "5 G")
                 .replaceAll("(?i)\\b4g\\b", "4 G")
                 .replaceAll("(?i)\\bhd\\b", "H D")
                 .replaceAll("(?i)\\bai\\b", "A I")
                 .replaceAll("(?i)\\be\\.g\\.?", "for example")
                 .replaceAll("(?i)\\bi\\.e\\.?", "that is")
                 .replaceAll("(?i)\\bapprox\\.?", "approximately")
                 .replaceAll("(?i)\\bgovt\\.?", "government")
                 .replaceAll("(?i)\\bdept\\.?", "department")
                 .replaceAll("(?i)\\bkm\\b", "kilometers")
                 .replaceAll("(?i)\\bkg\\b", "kilograms")
                 .replaceAll("\\.{2,}", ". ")
                 .replaceAll("!{2,}", "! ")
                 .replaceAll("\\?{2,}", "? ")
                 .replaceAll("[-–—]{2,}", ", ")
                 .replaceAll("(?i)(O T P|code|pin|verification)\\s*(?:is|:|-)?\\s*(\\d)(\\d)(\\d)(\\d)(\\d)?(\\d)?", "$1 $2 $3 $4 $5 $6 $7");

        return out.replaceAll("\\s+", " ").trim();
    }

    public static Map<String, String> getCustomEntries(Context ctx) {
        Map<String, String> map = new LinkedHashMap<>();
        try {
            SharedPreferences sp = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
            JSONObject obj = new JSONObject(sp.getString(PREF_KEY, "{}"));
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                map.put(k, obj.optString(k, ""));
            }
        } catch (Exception ignored) {}
        return map;
    }

    public static void saveEntry(Context ctx, String word, String replacement) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
            JSONObject obj = new JSONObject(sp.getString(PREF_KEY, "{}"));
            obj.put(word.trim(), replacement.trim());
            sp.edit().putString(PREF_KEY, obj.toString()).apply();
        } catch (Exception ignored) {}
    }

    public static void removeEntry(Context ctx, String word) {
        try {
            SharedPreferences sp = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
            JSONObject obj = new JSONObject(sp.getString(PREF_KEY, "{}"));
            obj.remove(word);
            sp.edit().putString(PREF_KEY, obj.toString()).apply();
        } catch (Exception ignored) {}
    }
}
