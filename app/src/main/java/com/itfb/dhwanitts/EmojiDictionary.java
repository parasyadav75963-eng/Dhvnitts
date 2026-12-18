package com.itfb.dhwanitts;

import java.util.HashMap;
import java.util.Map;

public class EmojiDictionary {
    private static final Map<Integer, String[]> MAP = new HashMap<>();

    static {
        add(0x2764, "red heart", "लाल दिल");
        add(0x1F496, "sparkling heart", "चमकता दिल");
        add(0x1F494, "broken heart", "टूटा दिल");
        add(0x1F499, "blue heart", "नीला दिल");
        add(0x1F49A, "green heart", "हरा दिल");
        add(0x1F49B, "yellow heart", "पीला दिल");
        add(0x1F525, "fire", "आग");
        add(0x270A, "raised fist", "उठी हुई मुट्ठी");
        add(0x1F44A, "oncoming fist", "मुक्का");
        add(0x1F44D, "thumbs up", "थम्स अप");
        add(0x1F44E, "thumbs down", "थम्स डाउन");
        add(0x1F64F, "folded hands", "नमस्ते");
        add(0x1F44F, "clapping hands", "तालियाँ");
        add(0x1F44B, "waving hand", "हाथ हिलाना");
        add(0x1F44C, "ok hand", "बहुत बढ़िया");
        add(0x270C, "victory hand", "जीत का निशान");
        add(0x1F91D, "handshake", "हाथ मिलाना");
        add(0x1F4AA, "flexed biceps", "मज़बूत बाज़ू");
        add(0x1F600, "grinning face", "मुस्कुराता चेहरा");
        add(0x1F602, "laughing with tears", "हँसी के आँसू");
        add(0x1F923, "laughing out loud", "ज़ोर से हँसना");
        add(0x1F60A, "smiling face", "प्यारी मुस्कान");
        add(0x1F642, "slightly smiling face", "हल्की मुस्कान");
        add(0x1F609, "winking face", "आँख मारता चेहरा");
        add(0x1F60D, "heart eyes", "प्यार भरी आँखें");
        add(0x1F970, "smiling face with hearts", "प्यार भरा चेहरा");
        add(0x1F618, "blowing a kiss", "फ्लाइंग किस");
        add(0x1F622, "crying face", "रोता चेहरा");
        add(0x1F62D, "loudly crying", "ज़ोर से रोना");
        add(0x1F621, "angry face", "गुस्से वाला चेहरा");
        add(0x1F60E, "cool face", "कूल चेहरा");
        add(0x1F914, "thinking face", "सोचता चेहरा");
        add(0x1F631, "shocked face", "हैरान चेहरा");
        add(0x1F97A, "pleading face", "मासूम चेहरा");
        add(0x1F4AF, "hundred points", "सौ प्रतिशत");
        add(0x2705, "check mark", "सही का निशान");
        add(0x2714, "check mark", "सही का निशान");
        add(0x274C, "cross mark", "गलत का निशान");
        add(0x2716, "cross mark", "क्रॉस");
        add(0x26A0, "warning", "चेतावनी");
        add(0x2B50, "star", "तारा");
        add(0x2728, "sparkles", "चमक");
        add(0x1F389, "party popper", "जश्न");
        add(0x1F382, "birthday cake", "जन्मदिन का केक");
        add(0x1F381, "gift", "उपहार");
        add(0x1F339, "rose", "गुलाब");
        add(0x1F490, "bouquet", "गुलदस्ता");
        add(0x1F514, "bell", "घंटी");
        add(0x1F4E2, "announcement", "घोषणा");
        add(0x1F4F1, "mobile phone", "मोबाइल फ़ोन");
        add(0x1F4DE, "telephone", "फ़ोन कॉल");
        add(0x1F50A, "high volume", "तेज़ आवाज़");
        add(0x1F507, "muted", "आवाज़ बंद");
        add(0x1F3B5, "music note", "संगीत");
        add(0x1F3A7, "headphones", "हेडफ़ोन");
        add(0x1F50B, "battery", "बैटरी");
        add(0x26A1, "lightning", "बिजली");
        add(0x23F0, "alarm clock", "अलार्म घड़ी");
        add(0x1F4C4, "document", "दस्तावेज़");
        add(0x1F4D6, "open book", "खुली किताब");
        add(0x1F517, "link", "लिंक");
        add(0x27A1, "right arrow", "दायाँ तीर");
        add(0x2B05, "left arrow", "बायाँ तीर");
        add(0x1F449, "pointing right", "दाईं ओर इशारा");
        add(0x1F447, "pointing down", "नीचे इशारा");
    }

    private static void add(int cp, String en, String hi) {
        MAP.put(cp, new String[]{en, hi});
    }

    public static boolean isEmojiCodePoint(int cp) {
        return cp >= 0x1F000 || (cp >= 0x2600 && cp <= 0x27BF)
                || (cp >= 0x2300 && cp <= 0x23FF) || (cp >= 0x2B00 && cp <= 0x2BFF);
    }

    public static String getNaturalName(int cp, boolean preferHindi) {
        String[] pair = MAP.get(cp);
        if (pair != null) return preferHindi ? pair[1] : pair[0];
        String raw = null;
        try { raw = Character.getName(cp); } catch (Throwable ignored) {}
        if (raw == null || raw.isEmpty()) return "";
        String s = raw.toLowerCase().replace('_', ' ');
        s = s.replace("fisted hand sign", "oncoming fist")
             .replace("heavy black heart", "red heart")
             .replace("heavy ", "")
             .replace("black ", "")
             .replace("white ", "")
             .replace("negative squared ", "")
             .replace("squared ", "")
             .replace(" sign", "")
             .replace(" symbol", "")
             .replace(" emoji", "")
             .trim();
        return s;
    }

    public static String replaceEmojis(String input, boolean preferHindi) {
        if (input == null || input.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(input.length() + 24);
        int i = 0;
        while (i < input.length()) {
            int cp = input.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || (cp >= 0x1F3FB && cp <= 0x1F3FF)) continue;
            if (isEmojiCodePoint(cp)) {
                String name = getNaturalName(cp, preferHindi);
                if (!name.isEmpty()) sb.append(' ').append(name).append(' ');
            } else {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString();
    }
}
