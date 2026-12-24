package com.itfb.dhwanitts

import android.content.Context
import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import com.blindtechnexus.freeeloquencetts.Eci
import com.blindtechnexus.freeeloquencetts.EvvEngine
import com.blindtechnexus.freeeloquencetts.pronunciation.DevanagariPronunciation
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt
import kotlin.math.tanh

object EloquenceBridge {
    const val MODE_ELOQUENCE = "Built-in ITFB Eloquence"
    const val KEY_PREFIX = "evv__"

    @JvmField
    val SUPPORTED_RATES_HZ = intArrayOf(8000, 11025, 16000, 22050, 32000, 44100, 48000)

    @JvmField
    val SUPPORTED_RATE_LABELS = arrayOf(
        "8 kHz (8000 Hz - Classic Phone)",
        "11.025 kHz (11025 Hz - Original Eloquence)",
        "16 kHz (16000 Hz - Wideband)",
        "22.05 kHz (22050 Hz - Crisp Default)",
        "32 kHz (32000 Hz - Super Wideband)",
        "44.1 kHz (44100 Hz - CD Quality)",
        "48 kHz (48000 Hz - Studio HD)"
    )

    private val lock = Any()
    @Volatile private var activeEngine: EvvEngine? = null
    @Volatile private var activeLangCode: Int = -1
    @Volatile private var activePreset: Int = -1
    @Volatile private var preferredSampleRateHz: Int = 22050

    @JvmStatic
    fun isEloquenceKey(key: String?): Boolean =
        !key.isNullOrEmpty() && key.startsWith(KEY_PREFIX)

    @JvmStatic
    fun loadPrefs(ctx: Context?) {
        if (ctx == null) return
        val prefs = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE)
        val savedHz = prefs.getInt("evv_sample_rate_hz", 22050)
        setPreferredSampleRate(savedHz)
    }

    @JvmStatic
    fun setPreferredSampleRate(hz: Int) {
        val validHz = Eci.nearestSampleRate(hz)
        if (validHz == preferredSampleRateHz && activeEngine?.sampleRateHz == validHz) return
        preferredSampleRateHz = validHz
        synchronized(lock) {
            activeEngine?.let { eng ->
                if (eng.sampleRateHz != validHz) {
                    eng.setSampleRate(validHz)
                    eng.setUpsampleMethod(Eci.UPSAMPLE_SINC)
                    eng.setAbbreviations(true)
                }
            }
        }
    }

    @JvmStatic
    fun getActiveSampleRate(): Int = activeEngine?.sampleRateHz ?: preferredSampleRateHz

    @JvmStatic
    fun getBuiltInVoices(): ArrayList<VoiceModel> {
        val list = ArrayList<VoiceModel>()
        val presets = Eci.PRESET_NAMES



        for (lang in Eci.LANGUAGES) {
            val langName = when (lang.iso2Language) {
                "en" -> "English"
                "es" -> "Spanish"
                "fr" -> "French"
                "de" -> "German"
                "it" -> "Italian"
                else -> lang.label
            }
            val country = when (lang.iso2Country) {
                "US" -> "United States"
                "GB" -> "United Kingdom"
                "ES" -> "Spain"
                "MX" -> "Mexico"
                "FR" -> "France"
                "CA" -> "Canada"
                "DE" -> "Germany"
                "IT" -> "Italy"
                else -> lang.iso2Country
            }
            val tag = "${lang.iso2Language}_${lang.iso2Country}"
            for (i in presets.indices) {
                list.add(
                    VoiceModel(
                        "${KEY_PREFIX}${tag}__$i",
                        langName,
                        country,
                        "${presets[i]} ($country) [ITFB Eloquence]",
                        "built-in",
                        "builtin://evv/$tag/$i",
                        "builtin://evv/$tag/$i",
                        "Built-in",
                        true,
                        MODE_ELOQUENCE
                    )
                )
            }
        }
        return list
    }

    private fun parseLangCode(key: String): Int {
        val parts = key.removePrefix(KEY_PREFIX).split("__")
        val tag = parts.getOrNull(0)?.lowercase() ?: "en_us"
        return when {
            tag.startsWith("en_gb") -> Eci.ENGLISH_UK
            tag.startsWith("es_es") -> Eci.SPANISH_SPAIN
            tag.startsWith("es_mx") -> Eci.SPANISH_MEXICO
            tag.startsWith("fr_fr") -> Eci.FRENCH_FRANCE
            tag.startsWith("fr_ca") -> Eci.FRENCH_CANADA
            tag.startsWith("de_") -> Eci.GERMAN
            tag.startsWith("it_") -> Eci.ITALIAN
            else -> Eci.ENGLISH_US
        }
    }

    private fun parsePresetIndex(key: String): Int {
        val parts = key.removePrefix(KEY_PREFIX).split("__")
        val idx = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return idx.coerceIn(0, Eci.PRESET_NAMES.size - 1)
    }

    private fun ensureEngineLocked(langCode: Int, presetIdx: Int): EvvEngine? {
        if (activeEngine != null && activeLangCode != langCode) {
            try { activeEngine?.close() } catch (_: Throwable) {}
            activeEngine = null
            activeLangCode = -1
            activePreset = -1
        }
        if (activeEngine == null) {
            val eng = EvvEngine.open(langCode) ?: return null
            eng.setSampleRate(preferredSampleRateHz)
            eng.setUpsampleMethod(Eci.UPSAMPLE_SINC)
            eng.setAbbreviations(true)
            activeEngine = eng
            activeLangCode = langCode
            activePreset = -1
        }
        val eng = activeEngine ?: return null
        if (eng.sampleRateHz != preferredSampleRateHz) {
            eng.setSampleRate(preferredSampleRateHz)
            eng.setUpsampleMethod(Eci.UPSAMPLE_SINC)
            eng.setAbbreviations(true)
        }
        if (activePreset != presetIdx) {
            eng.applyVoice(presetIdx)
            eng.setVolume(100)
            activePreset = presetIdx
        }
        return eng
    }

    private fun prepareText(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return if (DevanagariPronunciation.hasDevanagari(trimmed)) {
            DevanagariPronunciation.apply(trimmed, null)
        } else {
            trimmed
        }
    }

    // Clean full loudness boost with smooth soft-knee limiter (zero distortion)
    private fun enhanceCleanLoudness(buf: ByteArray, length: Int) {
        var i = 0
        while (i + 1 < length) {
            val sample = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
            var v = sample * 1.18f
            if (v > 24000f) v = 24000f + (tanh(((v - 24000f) / 9000f).toDouble()).toFloat() * 7500f)
            else if (v < -24000f) v = -24000f - (tanh(((-v - 24000f) / 9000f).toDouble()).toFloat() * 7500f)
            val clamped = v.roundToInt().coerceIn(-32760, 32760)
            buf[i] = (clamped and 0xFF).toByte()
            buf[i + 1] = ((clamped shr 8) and 0xFF).toByte()
            i += 2
        }
    }


    @JvmStatic
    fun isVoiceEnabled(ctx: Context?, key: String?): Boolean {
        if (ctx == null || key.isNullOrEmpty()) return true
        return ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE).getBoolean("voice_enabled_$key", true)
    }

    @JvmStatic
    fun setVoiceEnabled(ctx: Context?, key: String?, enabled: Boolean) {
        if (ctx == null || key.isNullOrEmpty()) return
        ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE).edit().putBoolean("voice_enabled_$key", enabled).apply()
    }

    @JvmStatic
    fun isDeprecatedHindiEloquence(key: String?): Boolean =
        !key.isNullOrEmpty() && key.startsWith("${KEY_PREFIX}hi_")

    @JvmStatic
    fun isLangMixEnabled(ctx: Context?, iso2: String?): Boolean {
        if (ctx == null || iso2.isNullOrEmpty()) return true
        return ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE).getBoolean("mix_lang_enabled_${iso2.lowercase()}", true)
    }

    @JvmStatic
    fun setLangMixEnabled(ctx: Context?, iso2: String?, enabled: Boolean) {
        if (ctx == null || iso2.isNullOrEmpty()) return
        ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE).edit().putBoolean("mix_lang_enabled_${iso2.lowercase()}", enabled).apply()
    }

    @JvmStatic
    fun getDefaultVoiceForLang(ctx: Context?, iso2: String?): String {
        if (ctx == null || iso2.isNullOrEmpty()) return ""
        return ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE).getString("lang_default_voice_${iso2.lowercase()}", "") ?: ""
    }

    @JvmStatic
    fun setDefaultVoiceForLang(ctx: Context?, iso2: String?, voiceKey: String?) {
        if (ctx == null || iso2.isNullOrEmpty()) return
        ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE).edit().putString("lang_default_voice_${iso2.lowercase()}", voiceKey ?: "").apply()
    }

    @JvmStatic
    fun streamSegmentToCallback(
        voiceKey: String, text: String, ratePercent: Int, pitchPercent: Int,
        cb: SynthesisCallback, isStopped: () -> Boolean
    ): Boolean {
        val processed = prepareText(text)
        if (processed.isEmpty()) return false
        synchronized(lock) {
            val eng = ensureEngineLocked(parseLangCode(voiceKey), parsePresetIndex(voiceKey)) ?: return false
            eng.setRatePercent(ratePercent.coerceIn(20, 400))
            eng.setPitchPercent(pitchPercent.coerceIn(25, 200))
            eng.setVolume(100)
            if (!eng.speak(processed, isStopped)) return false
            val maxB = cb.maxBufferSize.let { if (it > 0) it.coerceAtMost(2048) else 1024 }
            val buf = ByteArray(maxB)
            var wroteAny = false
            while (!isStopped()) {
                val n = eng.read(buf, EvvEngine.READ_TIMEOUT_MS)
                if (n <= 0) break
                enhanceCleanLoudness(buf, n)
                cb.audioAvailable(buf, 0, n)
                wroteAny = true
            }
            if (isStopped()) eng.stop()
            return wroteAny
        }
    }

    @JvmStatic
    fun expandEmojisAndPunctuation(input: String, puncMode: Int): String {
        if (input.isEmpty()) return ""
        val hi = PronunciationDictionary.hasDevanagari(input)
        val sb = StringBuilder(input.length + 32)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val cc = Character.charCount(cp)
            i += cc
            if (cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || (cp in 0x1F3FB..0x1F3FF)) continue
            if (EmojiDictionary.isEmojiCodePoint(cp)) {
                val nm = EmojiDictionary.getNaturalName(cp, hi)
                if (!nm.isNullOrEmpty()) sb.append(' ').append(nm).append(' ')
                continue
            }
            if (cc == 1) {
                val c = cp.toChar()
                val sp = when {
                    puncMode >= 1 && c == '₹' -> " rupees "
                    puncMode >= 1 && c == '%' -> " percent "
                    puncMode >= 1 && c == '&' -> " and "
                    puncMode >= 1 && c == '@' -> " at "
                    puncMode >= 1 && c == '#' -> " hash "
                    puncMode >= 1 && c == '$' -> " dollar "
                    puncMode >= 1 && c == '+' -> " plus "
                    puncMode >= 1 && c == '=' -> " equals "
                    puncMode >= 2 && c == ':' -> " colon "
                    puncMode >= 2 && c == ';' -> " semicolon "
                    puncMode >= 2 && c == '(' -> " open paren "
                    puncMode >= 2 && c == ')' -> " close paren "
                    puncMode >= 2 && c == '/' -> " slash "
                    puncMode >= 2 && c == '*' -> " star "
                    puncMode >= 3 && c == '.' -> " dot "
                    puncMode >= 3 && c == ',' -> " comma "
                    puncMode >= 3 && c == '?' -> " question mark "
                    puncMode >= 3 && c == '!' -> " exclamation mark "
                    puncMode >= 3 && c == '-' -> " dash "
                    else -> null
                }
                if (sp != null) sb.append(sp) else sb.append(c)
            } else sb.appendCodePoint(cp)
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    @JvmStatic
    fun stop() {
        try { activeEngine?.stop() } catch (_: Throwable) {}
    }

    @JvmStatic
    fun release() {
        synchronized(lock) {
            try { activeEngine?.close() } catch (_: Throwable) {}
            activeEngine = null
            activeLangCode = -1
            activePreset = -1
        }
    }

    @JvmStatic
    fun streamToCallback(
        voiceKey: String,
        text: String,
        ratePercent: Int,
        pitchPercent: Int,
        cb: SynthesisCallback,
        isStopped: () -> Boolean
    ): Boolean {
        val processed = prepareText(text)
        if (processed.isEmpty()) return false
        synchronized(lock) {
            val eng = ensureEngineLocked(parseLangCode(voiceKey), parsePresetIndex(voiceKey)) ?: return false
            eng.setRatePercent(ratePercent.coerceIn(20, 400))
            eng.setPitchPercent(pitchPercent.coerceIn(25, 200))
            eng.setVolume(100)

            val sr = eng.sampleRateHz
            cb.start(sr, AudioFormat.ENCODING_PCM_16BIT, 1)
            if (!eng.speak(processed, isStopped)) return false

            val maxB = cb.maxBufferSize.let { if (it > 0) it.coerceAtMost(4096) else 2048 }
            val buf = ByteArray(maxB)
            var wroteAny = false
            while (!isStopped()) {
                val n = eng.read(buf, EvvEngine.READ_TIMEOUT_MS)
                if (n <= 0) break
                enhanceCleanLoudness(buf, n)
                cb.audioAvailable(buf, 0, n)
                wroteAny = true
            }
            if (isStopped()) eng.stop()
            return wroteAny
        }
    }

    @JvmStatic
    fun synthesizePcm(
        voiceKey: String,
        text: String,
        ratePercent: Int,
        pitchPercent: Int
    ): ByteArray {
        val processed = prepareText(text)
        if (processed.isEmpty()) return ByteArray(0)
        synchronized(lock) {
            val eng = ensureEngineLocked(parseLangCode(voiceKey), parsePresetIndex(voiceKey)) ?: return ByteArray(0)
            eng.setRatePercent(ratePercent.coerceIn(20, 400))
            eng.setPitchPercent(pitchPercent.coerceIn(25, 200))
            eng.setVolume(100)
            if (!eng.speak(processed) { false }) return ByteArray(0)

            val out = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (true) {
                val n = eng.read(buf, EvvEngine.READ_TIMEOUT_MS)
                if (n <= 0) break
                enhanceCleanLoudness(buf, n)
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        }
    }
}
