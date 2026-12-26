package com.itfb.dhwanitts;

import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageInfo;
import android.graphics.Typeface;
import android.os.Build;
import android.widget.*;
import androidx.core.view.ViewCompat;

public class WhatsNewDialog {
    private static final String PREF = "DhwaniTTS_Prefs";
    private static final String KEY_SEEN = "whats_new_seen_version";

    private static String getVersionKey(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            long vc = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
            return (pi.versionName != null ? pi.versionName : "27.0") + "_" + vc;
        } catch (Exception e) { return "v27_0"; }
    }

    private static void addHeading(Context ctx, LinearLayout box, String title) {
        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTextSize(17.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, 26, 0, 8);
        ViewCompat.setAccessibilityHeading(tv, true);
        box.addView(tv);
    }

    private static void addItem(Context ctx, LinearLayout box, String text) {
        TextView tv = new TextView(ctx);
        tv.setText("• " + text);
        tv.setTextSize(14.5f);
        tv.setLineSpacing(4f, 1.12f);
        tv.setPadding(6, 6, 6, 8);
        box.addView(tv);
    }

    public static void showIfNeeded(Context ctx) {
        if (ctx == null) return;
        SharedPreferences sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
        String verKey = getVersionKey(ctx);
        if (verKey.equals(sp.getString(KEY_SEEN, ""))) return;

        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(44, 24, 44, 28);

        TextView intro = new TextView(ctx);
        intro.setText("Merry Christmas 2026 & Happy New Year 2027!\n\nWelcome to DhwaniTTS v27.0 — The Biggest Update! This special Christmas and New Year gift from Interested Technology for Blind (ITFB) is dedicated to our amazing community. Wishing you a joyful, accessible, and successful year ahead!");
        intro.setTextSize(15f);
        intro.setLineSpacing(4f, 1.15f);
        intro.setPadding(0, 0, 0, 12);
        box.addView(intro);

        addHeading(ctx, box, "1. HD Audio, Ultra-Fast Speed & Pronunciation Upgrade");
        addItem(ctx, box, "Faster first-word TalkBack response with optimized ONNX threading and low-latency chunking.");
        addItem(ctx, box, "All-new permanent Text Normalizer for accurate reading of dates, times, rupees, phone numbers, units, and acronyms.");
        addItem(ctx, box, "Cleaner HD audio with cubic resampling, native sample rate playback, and fixed Devanagari & IPA pronunciation.");

        addHeading(ctx, box, "2. Indian English (en_IN) & Verified Indian Voices");
        addItem(ctx, box, "Added native Indian English (Spicor) plus verified Tamil Rasa voices across all 4 engine modes.");
        addItem(ctx, box, "Cleaned up Indian voice catalog with 10+ authentic regional Indian languages ready to download.");

        addHeading(ctx, box, "3. New Smart OTP & Message Announcers");
        addItem(ctx, box, "Smart OTP Announcer reads incoming OTP digits slowly one by one, with an optional Earphones-Only privacy toggle.");
        addItem(ctx, box, "Smart Message Announcer speaks only the sender name and app name for WhatsApp, Telegram, SMS, and more — never reading private message text.");

        addHeading(ctx, box, "4. Multi-App Call Announcer & Accurate Battery ETA");
        addItem(ctx, box, "Choose exactly which calling apps to announce (Phone, WhatsApp, Telegram, Truecaller, Meet, and more) with Quiet Hours support.");
        addItem(ctx, box, "Fixed unrealistic charging time estimates on Redmi and other Android devices.");

        addHeading(ctx, box, "5. Smart Voice Preview & Legal Menu");
        addItem(ctx, box, "Single-instance Preview with instant Play/Stop Preview toggle and automatic stop when leaving the app.");
        addItem(ctx, box, "Privacy Policy, Terms of Use, and Open-Source Licenses are now directly in the TTS Navigation Menu with an Open in Browser button.");

        sv.addView(box);
        new AlertDialog.Builder(ctx)
            .setTitle("DhwaniTTS v27.0 — Biggest Update")
            .setView(sv)
            .setCancelable(false)
            .setPositiveButton("Continue", (d, w) -> sp.edit().putString(KEY_SEEN, verKey).apply())
            .show();
    }
}
