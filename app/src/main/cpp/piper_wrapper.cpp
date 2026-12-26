#include <jni.h>
#include <string>
#include <vector>
#include <map>
#include <fstream>
#include <sstream>
#include <mutex>
#include <cmath>
#include <sys/stat.h>
#include <android/log.h>
#include <onnxruntime_cxx_api.h>
#include <espeak-ng/speak_lib.h>

extern "C" const char* espeak_TextToPhonemesWithTerminator(const void** textptr, int textmode, int phonememode, int* terminator);

#define CLAUSE_PERIOD 0x00000028
#define CLAUSE_COMMA  0x00000010
#define CLAUSE_QUESTION 0x00000030
#define CLAUSE_EXCLAMATION 0x00000038
#define CLAUSE_COLON  0x00000018
#define CLAUSE_SEMICOLON 0x00000020
#define CLAUSE_TYPE_MASK 0x00000038

struct VoiceInstance {
    Ort::Session* session = nullptr;
    std::string modelPath = "";
    std::string voiceLang = "en-us";
    float noiseScale = 0.667f, lengthScale = 1.0f, noiseW = 0.8f;
    std::map<std::string, std::vector<int64_t>> phonemeMap;
};
static std::map<std::string, VoiceInstance*> voiceCache;
static VoiceInstance* activeVoice = nullptr;
static std::map<std::string, std::vector<int64_t>>* curPMap = nullptr;

static int engineSynthMode = 0; // 0=Natural, 1=Sonic, 2=Crisp, 3=Turbo
Ort::Env* ortEnv = nullptr;
Ort::Session* ortSession = nullptr;
std::string currentModelPath = "";
std::string currentVoiceLang = "en-us";
float modelNoiseScale = 0.667f, modelLengthScale = 1.0f, modelNoiseW = 0.8f;
std::map<std::string, std::vector<int64_t>> phonemeIdMap;
bool isEspeakInitialized = false;
std::mutex engineMutex;

bool dirExists(const std::string& p) {
    struct stat st; return (stat(p.c_str(), &st) == 0 && S_ISDIR(st.st_mode));
}

std::vector<uint32_t> toCps(const std::string& s) {
    std::vector<uint32_t> cps;
    for (size_t i = 0; i < s.size();) {
        uint32_t cp = 0; unsigned char c = s[i];
        if ((c & 0x80) == 0) { cp = c; i += 1; }
        else if ((c & 0xE0) == 0xC0 && i + 1 < s.size()) { cp = ((c & 0x1F) << 6) | (s[i+1] & 0x3F); i += 2; }
        else if ((c & 0xF0) == 0xE0 && i + 2 < s.size()) { cp = ((c & 0x0F) << 12) | ((s[i+1] & 0x3F) << 6) | (s[i+2] & 0x3F); i += 3; }
        else if ((c & 0xF8) == 0xF0 && i + 3 < s.size()) { cp = ((c & 0x07) << 18) | ((s[i+1] & 0x3F) << 12) | ((s[i+2] & 0x3F) << 6) | (s[i+3] & 0x3F); i += 4; }
        else { i += 1; continue; }
        cps.push_back(cp);
    }
    return cps;
}

std::string fromCp(uint32_t cp) {
    std::string o;
    if (cp <= 0x7F) o += (char)cp;
    else if (cp <= 0x7FF) { o += (char)(0xC0 | ((cp >> 6) & 0x1F)); o += (char)(0x80 | (cp & 0x3F)); }
    else if (cp <= 0xFFFF) { o += (char)(0xE0 | ((cp >> 12) & 0x0F)); o += (char)(0x80 | ((cp >> 6) & 0x3F)); o += (char)(0x80 | (cp & 0x3F)); }
    else { o += (char)(0xF0 | ((cp >> 18) & 0x07)); o += (char)(0x80 | ((cp >> 12) & 0x3F)); o += (char)(0x80 | ((cp >> 6) & 0x3F)); o += (char)(0x80 | (cp & 0x3F)); }
    return o;
}

std::string unescapeJson(const std::string& r) {
    std::string o;
    for (size_t i = 0; i < r.size(); ++i) {
        if (r[i] == '\\' && i + 1 < r.size()) {
            char n = r[i + 1];
            if (n == '"' || n == '\\' || n == '/') { o += n; i++; }
            else if (n == 'n') { o += '\n'; i++; }
            else if (n == 't') { o += '\t'; i++; }
            else if (n == 'u' && i + 5 < r.size()) {
                try { o += fromCp(std::stoul(r.substr(i + 2, 4), nullptr, 16)); i += 5; }
                catch (...) { o += r[i]; }
            } else o += r[i];
        } else o += r[i];
    }
    return o;
}

float extractFloatConfig(const std::string& j, const std::string& key, float defVal) {
    size_t pos = j.find("\"" + key + "\"");
    if (pos == std::string::npos) return defVal;
    size_t col = j.find(":", pos);
    if (col == std::string::npos) return defVal;
    size_t start = col + 1;
    while (start < j.size() && (j[start] == ' ' || j[start] == '\t' || j[start] == '\n')) start++;
    size_t end = start;
    while (end < j.size() && ((j[end] >= '0' && j[end] <= '9') || j[end] == '.' || j[end] == '-')) end++;
    try { return std::stof(j.substr(start, end - start)); } catch (...) { return defVal; }
}

void parseModelConfig(const char* configPath) {
    phonemeIdMap.clear();
    currentVoiceLang = "en-us";
    std::ifstream f(configPath);
    if (!f.is_open()) return;
    std::stringstream b; b << f.rdbuf();
    std::string j = b.str();

    size_t espPos = j.find("\"espeak\"");
    if (espPos != std::string::npos) {
        size_t vPos = j.find("\"voice\"", espPos);
        if (vPos != std::string::npos) {
            size_t q1 = j.find("\"", vPos + 7);
            size_t q2 = j.find("\"", q1 + 1);
            if (q1 != std::string::npos && q2 != std::string::npos)
                currentVoiceLang = j.substr(q1 + 1, q2 - q1 - 1);
        }
    }

    modelNoiseScale = extractFloatConfig(j, "noise_scale", 0.667f);
    modelLengthScale = extractFloatConfig(j, "length_scale", 1.0f);
    modelNoiseW = extractFloatConfig(j, "noise_w", 0.8f);

    size_t mp = j.find("\"phoneme_id_map\"");
    if (mp == std::string::npos) return;
    size_t sb = j.find("{", mp);
    if (sb == std::string::npos) return;
    int bc = 1; size_t p = sb + 1;
    while (p < j.size() && bc > 0) {
        if (j[p] == '"') {
            size_t eq = p + 1;
            while (eq < j.size() && !(j[eq] == '"' && j[eq - 1] != '\\')) eq++;
            std::string key = unescapeJson(j.substr(p + 1, eq - p - 1));
            size_t bs = j.find("[", eq), be = j.find("]", bs);
            if (bs != std::string::npos && be != std::string::npos) {
                std::string arr = j.substr(bs + 1, be - bs - 1);
                std::stringstream ss(arr);
                std::string item;
                std::vector<int64_t> ids;
                while (std::getline(ss, item, ',')) {
                    try { ids.push_back(std::stoll(item)); } catch (...) {}
                }
                if (!ids.empty()) phonemeIdMap[key] = ids;
                p = be + 1; continue;
            }
        } else if (j[p] == '{') bc++;
        else if (j[p] == '}') bc--;
        p++;
    }
}

std::string cleanEspeakFlags(const std::string& rawIpa) {
    std::string out; bool inP = false;
    for (char c : rawIpa) {
        if (c == '(') { inP = true; continue; }
        if (c == ')') { inP = false; continue; }
        if (!inP) out += c;
    }
    return out;
}

std::string detectCharLang(uint32_t cp, const std::string& defaultLang) {
    if (cp >= 0x0900 && cp <= 0x097F) return (defaultLang.find("mr") == 0 || defaultLang.find("ne") == 0 || defaultLang.find("sa") == 0) ? defaultLang : "hi";
    if (cp >= 0x0980 && cp <= 0x09FF) return (defaultLang.find("as") == 0) ? defaultLang : "bn";
    if (cp >= 0x0A00 && cp <= 0x0A7F) return "pa";
    if (cp >= 0x0A80 && cp <= 0x0AFF) return "gu";
    if (cp >= 0x0B00 && cp <= 0x0B7F) return "or";
    if (cp >= 0x0B80 && cp <= 0x0BFF) return "ta";
    if (cp >= 0x0C00 && cp <= 0x0C7F) return "te";
    if (cp >= 0x0C80 && cp <= 0x0CFF) return "kn";
    if (cp >= 0x0D00 && cp <= 0x0D7F) return "ml";
    if (cp >= 0x0600 && cp <= 0x06FF) return "ur";
    if (cp >= 0x0400 && cp <= 0x04FF) return "ru";
    if ((cp >= 'A' && cp <= 'Z') || (cp >= 'a' && cp <= 'z')) {
        if (defaultLang.find("hi") == 0 || defaultLang.find("bn") == 0 || defaultLang.find("ta") == 0 || defaultLang.find("te") == 0 || defaultLang.find("kn") == 0 || defaultLang.find("ml") == 0 || defaultLang.find("gu") == 0 || defaultLang.find("mr") == 0) {
            return "en-us";
        }
        return defaultLang;
    }
    return "";
}

std::vector<std::pair<std::string, std::string>> splitByLanguage(const std::string& text, const std::string& baseLang) {
    std::vector<std::pair<std::string, std::string>> segments;
    std::vector<uint32_t> cps = toCps(text);
    std::string curLang = baseLang;
    for (uint32_t cp : cps) {
        std::string l = detectCharLang(cp, baseLang);
        if (!l.empty()) { curLang = l; break; }
    }
    std::string curText = "";
    for (uint32_t cp : cps) {
        if (cp == 0x0964 || cp == 0x0965) {
            curText += ". ";
            continue;
        }
        std::string l = detectCharLang(cp, baseLang);
        if (!l.empty() && l != curLang) {
            if (!curText.empty()) segments.push_back({curLang, curText});
            curLang = l;
            curText = fromCp(cp);
        } else {
            curText += fromCp(cp);
        }
    }
    if (!curText.empty()) segments.push_back({curLang, curText});
    return segments;
}

std::vector<std::string> getFallbackPhonemes(const std::string& sym) {
    static const std::map<std::string, std::vector<std::string>> fb = {
        {"ʈ", {"t"}}, {"ɖ", {"d"}}, {"ɳ", {"n"}}, {"ɽ", {"r", "ɾ", "d"}}, {"ɭ", {"l"}}, {"ʂ", {"ʃ", "s"}}, {"ʐ", {"ʒ", "z"}},
        {"ɾ", {"r", "d"}}, {"r", {"ɾ", "ɹ"}}, {"ɹ", {"r", "ɾ"}},
        {"ʰ", {"h"}}, {"ɦ", {"h"}}, {"ʱ", {"h"}},
        {"ʋ", {"v", "w"}}, {"v", {"ʋ", "w"}}, {"w", {"ʋ", "v"}},
        {"θ", {"t", "h"}}, {"ð", {"d"}}, {"ʃ", {"s"}}, {"ʒ", {"z", "dʒ"}},
        {"ɐ", {"ə", "a", "ʌ"}}, {"ʌ", {"ə", "a", "ɐ"}}, {"ə", {"ɐ", "ʌ", "a"}},
        {"ɑ", {"a", "ɔ"}}, {"æ", {"ɛ", "e", "a"}}, {"ɛ", {"e", "æ"}}, {"ɪ", {"i", "e"}}, {"ʊ", {"u", "o"}},
        {"ɡ", {"g"}}, {"g", {"ɡ"}}, {"t", {"ʈ", "t̪"}}, {"d", {"ɖ", "d̪"}}, {"ŋ", {"n"}}, {"ɲ", {"n"}},
        {"c", {"tʃ", "k"}}, {"ɟ", {"dʒ", "ɡ", "g"}}, {"ɔ", {"o", "a"}}, {"ɒ", {"ɔ", "o", "a"}},
        {"i", {"iː", "ɪ"}}, {"u", {"uː", "ʊ"}}, {"e", {"eː", "ɛ"}}, {"o", {"oː", "ɔ"}}, {"a", {"aː", "ə"}},
        {"x", {"k"}}, {"ɣ", {"ɡ", "g"}}, {"q", {"k"}}, {"ç", {"ʃ", "s"}}, {"ʔ", {}},
        {"ː", {}}, {"ˈ", {}}, {"ˌ", {}}
    };
    if (fb.count(sym)) return fb.at(sym);
    return {};
}

std::string normalizeCrossLangIpa(const std::string& ipa) {
    std::string s = ipa;
    const std::vector<std::pair<std::string, std::string>> rep = {
        {"eɪ", "eː"}, {"oʊ", "oː"}, {"əʊ", "oː"},
        {"aɪ", "aːɪ"}, {"aʊ", "aːʊ"}, {"ɔɪ", "ɔɪ"},
        {"ɜː", "əɾ"}, {"ɚ", "əɾ"}, {"ɝ", "əɾ"},
        {"ɪə", "iːə"}, {"ɛə", "eːə"}, {"ʊə", "uːə"},
        {"tʃ", "tʃ"}, {"dʒ", "dʒ"}
    };
    for (const auto& p : rep) {
        if (!(*(curPMap ? curPMap : &phonemeIdMap)).count(p.first)) {
            size_t pos = 0;
            while ((pos = s.find(p.first, pos)) != std::string::npos) {
                s.replace(pos, p.first.length(), p.second);
                pos += p.second.length();
            }
        }
    }
    return s;
}

void appendPhonemeIds(const std::string& rawClause, std::vector<int64_t>& ids, int64_t pad) {
    std::string ipaClause = normalizeCrossLangIpa(rawClause);
    std::vector<uint32_t> cps = toCps(ipaClause);
    auto& pm = *(curPMap ? curPMap : &phonemeIdMap);
    for (size_t i = 0; i < cps.size(); ++i) {
        if (i + 1 < cps.size()) {
            std::string s2 = fromCp(cps[i]) + fromCp(cps[i + 1]);
            if (pm.count(s2)) { for (int64_t id : pm[s2]) { ids.push_back(id); ids.push_back(pad); } ++i; continue; }
        }
        std::string sym = fromCp(cps[i]);
        if (pm.count(sym)) {
            for (int64_t id : pm[sym]) { ids.push_back(id); ids.push_back(pad); }
        } else {
            for (const std::string& alt : getFallbackPhonemes(sym)) {
                if (pm.count(alt)) { for (int64_t id : pm[alt]) { ids.push_back(id); ids.push_back(pad); } break; }
            }
        }
    }
}

std::vector<std::string> phonemizeToClauses(const std::string& rawText) {
    std::vector<std::string> clauses;
    if (!isEspeakInitialized) return clauses;
    auto segments = splitByLanguage(rawText, currentVoiceLang);
    int mode = espeakCHARS_UTF8 | (1 << 1);

    for (const auto& seg : segments) {
        if (espeak_SetVoiceByName(seg.first.c_str()) != EE_OK) {
            espeak_SetVoiceByName("en-us");
        }
        const char* inputPtr = seg.second.c_str();
        while (inputPtr != nullptr && *inputPtr != '\0') {
            int term = 0;
            const char* ph = espeak_TextToPhonemesWithTerminator((const void**)&inputPtr, espeakCHARS_UTF8, mode, &term);
            std::string ipa = (ph && *ph) ? cleanEspeakFlags(std::string(ph)) : "";
            int pt = term & CLAUSE_TYPE_MASK;
            if (pt == CLAUSE_PERIOD) ipa += ".";
            else if (pt == CLAUSE_QUESTION) ipa += "?";
            else if (pt == CLAUSE_EXCLAMATION) ipa += "!";
            else if (pt == CLAUSE_COMMA) ipa += ", ";
            else if (pt == CLAUSE_COLON) ipa += ": ";
            else if (pt == CLAUSE_SEMICOLON) ipa += "; ";
            if (!ipa.empty()) clauses.push_back(ipa);
        }
    }
    espeak_SetVoiceByName(currentVoiceLang.c_str());
    return clauses;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_itfb_dhwanitts_PiperEngine_nativeInit(JNIEnv* env, jclass, jstring mPath, jstring cPath, jstring dPath) {
    std::lock_guard<std::mutex> lk(engineMutex);
    const char* m = env->GetStringUTFChars(mPath, nullptr);
    const char* c = env->GetStringUTFChars(cPath, nullptr);
    const char* d = env->GetStringUTFChars(dPath, nullptr);

    if (!isEspeakInitialized && d != nullptr && strlen(d) > 0) {
        std::string root(d);
        if (!dirExists(root + "/espeak-ng-data") && dirExists(root + "/phontab")) {
            size_t sl = root.find_last_of('/');
            if (sl != std::string::npos) root = root.substr(0, sl);
        }
        if (espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, root.c_str(), 0) > 0) isEspeakInitialized = true;
    }

    std::string reqModel(m);
    if (activeVoice && activeVoice->modelPath == reqModel && activeVoice->session) {
        env->ReleaseStringUTFChars(mPath, m); env->ReleaseStringUTFChars(cPath, c); env->ReleaseStringUTFChars(dPath, d);
        return JNI_TRUE;
    }
    if (voiceCache.count(reqModel) && voiceCache[reqModel]->session != nullptr) {
        VoiceInstance* vi = voiceCache[reqModel];
        activeVoice = vi; ortSession = vi->session;
        currentModelPath = vi->modelPath; currentVoiceLang = vi->voiceLang;
        modelNoiseScale = vi->noiseScale; modelLengthScale = vi->lengthScale; modelNoiseW = vi->noiseW;
        curPMap = &vi->phonemeMap;
        if (isEspeakInitialized) espeak_SetVoiceByName(currentVoiceLang.c_str());
        env->ReleaseStringUTFChars(mPath, m); env->ReleaseStringUTFChars(cPath, c); env->ReleaseStringUTFChars(dPath, d);
        return JNI_TRUE;
    }

    try {
        if (!ortEnv) ortEnv = new Ort::Env(ORT_LOGGING_LEVEL_WARNING, "DhwaniTTS");
        Ort::SessionOptions opts; opts.SetIntraOpNumThreads(3); opts.SetInterOpNumThreads(1);
        opts.SetExecutionMode(ExecutionMode::ORT_SEQUENTIAL); opts.EnableCpuMemArena(); opts.EnableMemPattern();
        opts.SetGraphOptimizationLevel(GraphOptimizationLevel::ORT_ENABLE_ALL);
        Ort::Session* newSession = new Ort::Session(*ortEnv, m, opts);
        ortSession = newSession;
        currentModelPath = reqModel;
        parseModelConfig(c);
        VoiceInstance* vi = new VoiceInstance();
        vi->session = newSession;
        vi->modelPath = currentModelPath;
        vi->voiceLang = currentVoiceLang;
        vi->noiseScale = modelNoiseScale;
        vi->lengthScale = modelLengthScale;
        vi->noiseW = modelNoiseW;
        vi->phonemeMap = std::move(phonemeIdMap);
        voiceCache[reqModel] = vi;
        activeVoice = vi;
        curPMap = &vi->phonemeMap;
        if (isEspeakInitialized) espeak_SetVoiceByName(currentVoiceLang.c_str());
    } catch (...) {
        env->ReleaseStringUTFChars(mPath, m); env->ReleaseStringUTFChars(cPath, c); env->ReleaseStringUTFChars(dPath, d);
        return JNI_FALSE;
    }
    env->ReleaseStringUTFChars(mPath, m); env->ReleaseStringUTFChars(cPath, c); env->ReleaseStringUTFChars(dPath, d);
    return JNI_TRUE;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_itfb_dhwanitts_PiperEngine_nativeSynthesize(JNIEnv* env, jclass, jstring text, jfloat speed) {
    std::lock_guard<std::mutex> lk(engineMutex);
    const char* nt = env->GetStringUTFChars(text, nullptr);
    std::string inStr(nt ? nt : "");
    env->ReleaseStringUTFChars(text, nt);
    if (!ortSession || inStr.empty()) return env->NewByteArray(0);

    try {
        std::vector<std::string> clauses = phonemizeToClauses(inStr);
        if (clauses.empty()) return env->NewByteArray(0);
        int64_t bos = (*(curPMap ? curPMap : &phonemeIdMap)).count("^") ? (*(curPMap ? curPMap : &phonemeIdMap))["^"][0] : 1;
        int64_t eos = (*(curPMap ? curPMap : &phonemeIdMap)).count("$") ? (*(curPMap ? curPMap : &phonemeIdMap))["$"][0] : 2;
        int64_t pad = (*(curPMap ? curPMap : &phonemeIdMap)).count("_") ? (*(curPMap ? curPMap : &phonemeIdMap))["_"][0] : 0;

        std::vector<int64_t> ids = {bos, pad};
        for (size_t cIdx = 0; cIdx < clauses.size(); ++cIdx) {
            appendPhonemeIds(clauses[cIdx], ids, pad);
            if (cIdx + 1 < clauses.size() && (*(curPMap ? curPMap : &phonemeIdMap)).count(" ")) {
                ids.push_back((*(curPMap ? curPMap : &phonemeIdMap))[" "][0]); ids.push_back(pad);
            }
        }
        ids.push_back(eos);
        if (ids.size() <= 3) return env->NewByteArray(0);

        auto mem = Ort::MemoryInfo::CreateCpu(OrtDeviceAllocator, OrtMemTypeCPU);
        int64_t inShape[] = {1, (int64_t)ids.size()}, lenData[] = {(int64_t)ids.size()}, lenShape[] = {1}, scShape[] = {3};
        float effNoise = (ids.size() < 28) ? 0.35f : (modelNoiseScale > 0.58f ? 0.58f : modelNoiseScale);
        float effNoiseW = (ids.size() < 28) ? 0.42f : (modelNoiseW > 0.68f ? 0.68f : modelNoiseW);
        float modeBoost = (engineSynthMode == 3) ? 1.42f : ((engineSynthMode == 2) ? 1.25f : ((engineSynthMode == 1) ? 1.15f : 1.0f));
        float effLen = modelLengthScale / ((speed > 0.1f ? speed : 1.0f) * modeBoost);
        if (ids.size() < 20 && effLen > 0.85f) effLen *= 0.90f;
        float scData[] = {effNoise, effLen, effNoiseW};
        std::vector<const char*> inNames = {"input", "input_lengths", "scales"};
        std::vector<Ort::Value> inTensors;
        inTensors.push_back(Ort::Value::CreateTensor<int64_t>(mem, ids.data(), ids.size(), inShape, 2));
        inTensors.push_back(Ort::Value::CreateTensor<int64_t>(mem, lenData, 1, lenShape, 1));
        inTensors.push_back(Ort::Value::CreateTensor<float>(mem, scData, 3, scShape, 1));
        int64_t sid[] = {0}, sidShape[] = {1};
        if (ortSession->GetInputCount() >= 4) {
            inNames.push_back("sid");
            inTensors.push_back(Ort::Value::CreateTensor<int64_t>(mem, sid, 1, sidShape, 1));
        }
        const char* outNames[] = {"output"};
        auto out = ortSession->Run(Ort::RunOptions{nullptr}, inNames.data(), inTensors.data(), inTensors.size(), outNames, 1);
        float* fa = out.front().GetTensorMutableData<float>();
        size_t cnt = out.front().GetTensorTypeAndShapeInfo().GetElementCount();
        if (cnt == 0) return env->NewByteArray(0);
        size_t st = 0;
        while (st + 160 < cnt && std::fabs(fa[st]) < 0.0035f) st++;
        st = (st > 110) ? (st - 110) : 0;
        size_t en = cnt;
        while (en > st + 160 && std::fabs(fa[en - 1]) < 0.0035f) en--;
        en = (en + 192 < cnt) ? (en + 192) : cnt;
        size_t outCnt = (en > st) ? (en - st) : cnt;
        jbyteArray res = env->NewByteArray((jsize)(outCnt * 2));
        jbyte* buf = env->GetByteArrayElements(res, nullptr);
        int16_t* pcm = reinterpret_cast<int16_t*>(buf);
        float hpX = 0.0f, hpY = 0.0f, prevC = 0.0f;
        for (size_t k = 0; k < outCnt; k++) {
            float raw = fa[st + k];
            float y = raw - hpX + 0.992f * hpY;
            hpX = raw; hpY = y;
            float d = (k > 0) ? (y - prevC) : 0.0f;
            prevC = y;
            float v = (engineSynthMode == 1) ? (y + 0.12f * d)
                    : (engineSynthMode == 2) ? (y * 0.92f + 0.22f * d)
                    : (engineSynthMode == 3) ? (y * 0.88f + 0.30f * d) : y;
            if (k < 32) v *= (k / 32.0f);
            else if (outCnt - 1 - k < 32) v *= ((outCnt - 1 - k) / 32.0f);
            if (v > 0.85f) v = 0.85f + 0.14f * std::tanh((v - 0.85f) / 0.25f);
            else if (v < -0.85f) v = -0.85f - 0.14f * std::tanh((-v - 0.85f) / 0.25f);
            v = v > 0.995f ? 0.995f : (v < -0.995f ? -0.995f : v);
            pcm[k] = (int16_t)(v * 32767.0f);
        }
        env->ReleaseByteArrayElements(res, buf, 0);
        return res;
    } catch (...) { return env->NewByteArray(0); }
}

extern "C" JNIEXPORT void JNICALL
Java_com_itfb_dhwanitts_PiperEngine_nativeDestroy(JNIEnv*, jclass) {}

extern "C" JNIEXPORT void JNICALL
Java_com_itfb_dhwanitts_PiperEngine_nativeSetSynthMode(JNIEnv*, jclass, jint mode) {
    if (mode >= 0 && mode <= 3) engineSynthMode = (int)mode;
}
