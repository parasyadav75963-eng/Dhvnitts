package com.itfb.dhwanitts;

import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VoiceLangHelper {

    public static String getSampleTextForVoice(String key) {
        if (key == null) return "Welcome to Dhwani Text to Speech.";
        String k = key.toLowerCase();
        if (k.startsWith("en_in") || k.contains("en-in")) return "Namaste, welcome to Dhwani Text to Speech. This Indian English voice is clear, fast, and natural.";
        if (k.startsWith("hi_") || k.contains("hindi"))
            return "नमस्ते, ध्वनि टीटीएस में आपका स्वागत है। यह आवाज़ बिल्कुल स्पष्ट और प्राकृतिक है।";
        if (k.startsWith("mr_") || k.contains("marathi"))
            return "नमस्कार, ध्वनी टीटीएस मध्ये आपले स्वागत आहे. हा आवाज अत्यंत स्पष्ट आणि नैसर्गिक आहे.";
        if (k.startsWith("te_") || k.contains("telugu"))
            return "నమస్కారం, ధ్వని టిటిఎస్ కు స్వాగతం. ఈ స్వరం చాలా స్పష్టంగా మరియు సహజంగా ఉంటుంది.";
        if (k.startsWith("ta_") || k.contains("tamil"))
            return "வணக்கம், த்வனி டிடிஎஸ்-க்கு வரவேற்கிறோம். இந்த குரல் மிகவும் தெளிவாகவும் இயற்கையாகவும் உள்ளது.";
        if (k.startsWith("ml_") || k.contains("malayalam"))
            return "നമസ്കാരം, ധ്വനി ടിടിഎസിലേക്ക് സ്വാഗതം. ഈ ശബ്ദം വളരെ വ്യക്തവും സ്വാഭാവികവുമാണ്.";
        if (k.startsWith("bn_") || k.contains("bengali"))
            return "নমস্কার, ধ্বনি টিটিএস-এ আপনাকে স্বাগতম। এই কণ্ঠস্বরটি অত্যন্ত স্পষ্ট এবং স্বাভাবিক।";
        if (k.startsWith("gu_") || k.contains("gujarati"))
            return "નમસ્તે, ધ્વનિ ટીટીએસમાં આપનું સ્વાગત છે. આ અવાજ એકદમ સ્પષ્ટ અને કુદરતી છે.";
        if (k.startsWith("kn_") || k.contains("kannada"))
            return "ನಮಸ್ಕಾರ, ಧ್ವನಿ ಟಿಟಿಎಸ್ ಗೆ ಸ್ವಾಗತ. ಈ ಧ್ವನಿ ತುಂಬಾ ಸ್ಪಷ್ಟವಾಗಿದೆ ಮತ್ತು ಸಹಜವಾಗಿದೆ.";
        if (k.startsWith("pa_") || k.contains("punjabi"))
            return "ਸਤ ਸ੍ਰੀ ਅਕਾਲ, ਧੁਨੀ ਟੀਟੀਐਸ ਵਿੱਚ ਤੁਹਾਡਾ ਸੁਆਗਤ ਹੈ। ਇਹ ਆਵਾਜ਼ ਬਿਲਕੁਲ ਸਪੱਸ਼ਟ ਅਤੇ ਕੁਦਰਤੀ ਹੈ।";
        if (k.startsWith("or_") || k.contains("odia"))
            return "ନମସ୍କାର, ଧ୍ୱନି ଟିଟିଏସ୍ କୁ ସ୍ୱାଗତ। ଏହି ସ୍ୱର ଅତ୍ୟନ୍ତ ସ୍ପଷ୍ଟ ଏବଂ ପ୍ରାକୃତିକ ଅଟେ।";
        if (k.startsWith("as_") || k.contains("assamese"))
            return "নমস্কাৰ, ধ্বনি টিটিএছলৈ আপোনাক স্বাগতম। এই মাতটো অতি স্পষ্ট আৰু স্বাভাৱিক।";
        if (k.startsWith("sa_") || k.contains("sanskrit"))
            return "नमस्ते, ध्वनि टीटीएस मध्ये भवतः स्वागतम् अस्ति। एषः स्वरः अतीव स्पष्टः वर्तते।";
        if (k.startsWith("ne_") || k.contains("nepali"))
            return "नमस्ते, ध्वनि टीटीएसमा तपाईंलाई स्वागत छ। यो आवाज एकदम स्पष्ट र प्राकृतिक छ।";
        if (k.startsWith("ur_") || k.contains("urdu")) return "سلام، دھونی ٹی ٹی ایس میں خوش آمدید۔ یہ آواز بالکل واضح اور قدرتی ہے۔";
        return "Hello, welcome to Dhwani TTS. This voice is crystal clear, fast, and natural.";
    }
    public static void tuneConfigForZeroStutter(File configFile, String voiceKey) {
        if (configFile == null || !configFile.exists()) return;
        try {
            FileInputStream fis = new FileInputStream(configFile);
            byte[] data = new byte[(int) configFile.length()];
            fis.read(data);
            fis.close();
            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));

            JSONObject inf = root.optJSONObject("inference");
            if (inf == null) {
                inf = new JSONObject();
                root.put("inference", inf);
            }
            if (!inf.has("noise_scale")) inf.put("noise_scale", 0.667);
            if (!inf.has("length_scale")) inf.put("length_scale", 1.0);
            if (!inf.has("noise_w")) inf.put("noise_w", 0.8);

            JSONObject espeak = root.optJSONObject("espeak");
            if (espeak == null) {
                espeak = new JSONObject();
                root.put("espeak", espeak);
            }
            String curV = espeak.optString("voice", "").trim();
            String k = (curV.isEmpty() && voiceKey != null) ? voiceKey.toLowerCase() : "";
            if (k.startsWith("hi_")) espeak.put("voice", "hi");
            else if (k.startsWith("mr_")) espeak.put("voice", "mr");
            else if (k.startsWith("te_")) espeak.put("voice", "te");
            else if (k.startsWith("ta_")) espeak.put("voice", "ta");
            else if (k.startsWith("ml_")) espeak.put("voice", "ml");
            else if (k.startsWith("bn_")) espeak.put("voice", "bn");
            else if (k.startsWith("gu_")) espeak.put("voice", "gu");
            else if (k.startsWith("kn_")) espeak.put("voice", "kn");
            else if (k.startsWith("pa_")) espeak.put("voice", "pa");
            else if (k.startsWith("or_")) espeak.put("voice", "or");
            else if (k.startsWith("as_")) espeak.put("voice", "as");
            else if (k.startsWith("sa_")) espeak.put("voice", "sa");
            else if (k.startsWith("ne_")) espeak.put("voice", "ne");

            FileOutputStream fos = new FileOutputStream(configFile);
            fos.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            fos.flush();
            fos.close();
        } catch (Exception e) { e.printStackTrace(); }
    }

    public static int readSampleRate(File configFile) {
        if (configFile == null || !configFile.exists()) return 22050;
        try {
            FileInputStream fis = new FileInputStream(configFile);
            byte[] data = new byte[(int) configFile.length()];
            fis.read(data);
            fis.close();
            JSONObject root = new JSONObject(new String(data, StandardCharsets.UTF_8));
            JSONObject audio = root.optJSONObject("audio");
            if (audio != null && audio.has("sample_rate")) {
                return audio.optInt("sample_rate", 22050);
            }
        } catch (Exception ignored) {}
        return 22050;
    }

    public static void sortVoicesIndianFirst(List<VoiceModel> list) {
        Collections.sort(list, (a, b) -> {
            boolean aInd = isPriorityIndian(a.getLanguageName(), a.getCountry());
            boolean bInd = isPriorityIndian(b.getLanguageName(), b.getCountry());
            if (aInd && !bInd) return -1;
            if (!aInd && bInd) return 1;
            return a.getName().compareToIgnoreCase(b.getName());
        });
    }

    private static boolean isPriorityIndian(String lang, String country) {
        String s = ((lang != null ? lang : "") + " " + (country != null ? country : "")).toLowerCase();
        return s.contains("india") || s.contains("hindi") || s.contains("marathi") || s.contains("telugu")
            || s.contains("tamil") || s.contains("malayalam") || s.contains("bengali") || s.contains("gujarati")
            || s.contains("kannada") || s.contains("punjabi") || s.contains("odia") || s.contains("assamese")
            || s.contains("sanskrit") || s.contains("nepali") || s.contains("urdu");
    }

    public static List<VoiceModel> getExtraIndianVoices(File voicesDir) {
        List<VoiceModel> extras = new ArrayList<>();
        String[][] items = new String[][]{
            {"en_IN-spicor-medium", "English", "India", "Spicor (Indian English)", "medium",
             "https://huggingface.co/navgurukul-ai-labs/text-to-speech-en-IN-piper/resolve/main/en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx",
             "https://huggingface.co/navgurukul-ai-labs/text-to-speech-en-IN-piper/resolve/main/en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx.json", "63.5 MB"},
            {"ta_IN-rasa_female-medium", "Tamil", "India", "Rasa Female", "medium",
             "https://huggingface.co/tinisoft/piper-ta_IN-rasa_female-medium/resolve/main/ta_IN-rasa_female-medium.onnx",
             "https://huggingface.co/tinisoft/piper-ta_IN-rasa_female-medium/resolve/main/ta_IN-rasa_female-medium.onnx.json", "63.2 MB"},
            {"ta_IN-rasa_male-medium", "Tamil", "India", "Rasa Male", "medium",
             "https://huggingface.co/tinisoft/piper-ta_IN-rasa_male-medium/resolve/main/ta_IN-rasa_male-medium.onnx",
             "https://huggingface.co/tinisoft/piper-ta_IN-rasa_male-medium/resolve/main/ta_IN-rasa_male-medium.onnx.json", "63.2 MB"}
        };
        for (String[] it : items) {
            File m = new File(voicesDir, it[0] + ".onnx");
            File c = new File(voicesDir, it[0] + ".onnx.json");
            boolean dl = m.exists() && c.exists() && m.length() > 50000;
            extras.add(new VoiceModel(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7], dl, VoiceLibraryFragment.MODE_NATURAL));
        }
        return extras;
    }

    public static String getCustomPreviewUrl(String key) { return ""; }
}
