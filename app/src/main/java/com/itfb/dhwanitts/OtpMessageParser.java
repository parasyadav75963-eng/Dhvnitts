package com.itfb.dhwanitts;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class OtpMessageParser {
    private static final Pattern OTP_KW = Pattern.compile(
        "(?i)(\\botp\\b|one[\\s-]?time|verification\\s+code|verify|passcode|security\\s+code|login\\s+code|auth\\s+code|secret\\s+code|\\bcode\\s*(?:is|:|-)|ओटीपी|ओ\\s*टी\\s*पी|सत्यापन\\s*कोड)");
    private static final Pattern DIGITS = Pattern.compile("(?<!\\d)(\\d{4,8})(?!\\d)");

    public static String extractOtp(String text) {
        if (text == null || text.trim().isEmpty()) return "";
        if (!OTP_KW.matcher(text).find()) return "";
        String s = text.replaceAll("(?i)(?:rs\\.?|inr|₹|\\$)\\s*\\d[\\d,\\.]*", " ")
                       .replaceAll("\\b\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}\\b", " ")
                       .replaceAll("\\b\\d{1,2}:\\d{2}\\b", " ");
        Matcher m = DIGITS.matcher(s);
        String best = "";
        while (m.find()) {
            String g = m.group(1);
            boolean yr = g.length() == 4 && g.compareTo("2020") >= 0 && g.compareTo("2035") <= 0;
            if (best.isEmpty()) best = g;
            else if (yr) continue;
            else {
                boolean bYr = best.length() == 4 && best.compareTo("2020") >= 0 && best.compareTo("2035") <= 0;
                if (bYr || (g.length() == 6 && best.length() != 6)) best = g;
            }
        }
        return best;
    }

    public static String cleanSenderName(String title, String appName) {
        if (title == null) return "";
        String t = title.replaceAll("\\s*\\(\\d+\\s+[^)]*\\)\\s*$", "").trim();
        String l = t.toLowerCase(Locale.ROOT);
        if (t.isEmpty() || l.equals(appName.toLowerCase(Locale.ROOT))) return "";
        if (l.contains("new message") || l.contains("checking for") || l.contains("backup")
                || l.contains("downloading") || l.contains("uploading") || l.contains("messages from")
                || l.equals("messages") || l.equals("whatsapp") || l.equals("telegram") || l.equals("gmail"))
            return "";
        return t;
    }

    @SuppressWarnings("deprecation")
    public static boolean isHeadsetConnected(Context ctx) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                int tp = d.getType();
                if (tp == AudioDeviceInfo.TYPE_WIRED_HEADSET || tp == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || tp == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || tp == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || tp == AudioDeviceInfo.TYPE_USB_HEADSET || tp == 26) return true;
            }
            return false;
        }
        return am.isWiredHeadsetOn() || am.isBluetoothA2dpOn();
    }
}
