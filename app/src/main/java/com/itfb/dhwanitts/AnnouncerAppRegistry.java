package com.itfb.dhwanitts;

import android.content.SharedPreferences;
import java.util.Locale;

public class AnnouncerAppRegistry {
    public static class AppSpec {
        public final String id, label;
        public final String[] pkgs;
        public final boolean defOn;
        public AppSpec(String id, String label, boolean defOn, String... pkgs) {
            this.id = id; this.label = label; this.defOn = defOn; this.pkgs = pkgs;
        }
    }

    public static final AppSpec[] CALL_APPS = {
        new AppSpec("phone", "Phone / System Dialer", true,
            "com.android.dialer", "com.google.android.dialer", "com.samsung.android.incallui",
            "com.android.incallui", "com.samsung.android.dialer", "com.android.server.telecom", "com.miui.phone"),
        new AppSpec("whatsapp", "WhatsApp Voice/Video Call", true, "com.whatsapp"),
        new AppSpec("wa_biz", "WhatsApp Business Call", true, "com.whatsapp.w4b"),
        new AppSpec("telegram", "Telegram Call", true,
            "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
        new AppSpec("truecaller", "Truecaller Call", true, "com.truecaller"),
        new AppSpec("instagram", "Instagram Call", false, "com.instagram.android"),
        new AppSpec("messenger", "Messenger Call", false, "com.facebook.orca"),
        new AppSpec("meet", "Google Meet Call", false,
            "com.google.android.apps.tachyon", "com.google.android.apps.meetings"),
        new AppSpec("signal", "Signal Call", false, "org.thoughtcrime.securesms"),
        new AppSpec("other_call", "Other Calling Apps", false)
    };

    public static final AppSpec[] MSG_APPS = {
        new AppSpec("whatsapp", "WhatsApp", true, "com.whatsapp"),
        new AppSpec("wa_biz", "WhatsApp Business", true, "com.whatsapp.w4b"),
        new AppSpec("telegram", "Telegram", true,
            "org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram"),
        new AppSpec("sms", "SMS / Messages", true,
            "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"),
        new AppSpec("instagram", "Instagram", false, "com.instagram.android"),
        new AppSpec("messenger", "Messenger", false, "com.facebook.orca"),
        new AppSpec("signal", "Signal", false, "org.thoughtcrime.securesms"),
        new AppSpec("snapchat", "Snapchat", false, "com.snapchat.android"),
        new AppSpec("truecaller", "Truecaller", false, "com.truecaller"),
        new AppSpec("gmail", "Gmail", false, "com.google.android.gm")
    };

    public static String callPrefKey(String id) { return "call_app_" + id; }
    public static String msgPrefKey(String id) { return "msg_app_" + id; }

    public static boolean isCallAppEnabled(SharedPreferences p, AppSpec a) {
        return p.getBoolean(callPrefKey(a.id), a.defOn);
    }

    public static boolean isMsgAppEnabled(SharedPreferences p, AppSpec a) {
        return p.getBoolean(msgPrefKey(a.id), a.defOn);
    }

    public static AppSpec matchCallApp(String pkg) {
        String lp = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        for (AppSpec a : CALL_APPS) {
            for (String k : a.pkgs) if (lp.equals(k) || lp.startsWith(k + ".")) return a;
        }
        if (lp.contains("dialer") || lp.contains("incallui") || lp.contains("telecom") || lp.contains("phone"))
            return CALL_APPS[0];
        return CALL_APPS[CALL_APPS.length - 1];
    }

    public static AppSpec matchMsgApp(String pkg) {
        String lp = pkg == null ? "" : pkg.toLowerCase(Locale.ROOT);
        for (AppSpec a : MSG_APPS) {
            for (String k : a.pkgs) if (lp.equals(k) || lp.startsWith(k + ".")) return a;
        }
        return null;
    }
}
