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
            return (pi.versionName != null ? pi.versionName : "1.0") + "_" + vc;
        } catch (Exception e) { return "v_current"; }
    }

    private static String getVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "";
        } catch (Exception e) { return ""; }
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

        String vn = getVersionName(ctx);
        TextView intro = new TextView(ctx);
        intro.setText("Welcome to DhwaniTTS" + (vn.isEmpty() ? "" : " v" + vn) + "! Here is everything new and improved in this update:");
        intro.setTextSize(15f);
        intro.setPadding(0, 0, 0, 10);
        box.addView(intro);

        addHeading(ctx, box, "1. All-New Dhwani Smart Reader");
        addItem(ctx, box, "Dedicated Smart Reader Home Screen with Bookmarks category, Recent History, and individual More Options (Share, Export, Delete) for every file.");
        addItem(ctx, box, "Offline Hindi (Devanagari) and English (Latin) OCR powered by ML Kit for Camera photos, Gallery images, and multi-page scanned PDFs.");
        addItem(ctx, box, "Full document support for PDF, DOCX, EPUB, HTML, TXT, Clipboard paste, and direct Share-to-Dhwani from other apps.");
        addItem(ctx, box, "Immersive audio cues: soothing background music while scanning, scan completion chime, and realistic page-turn sound effects.");
        addItem(ctx, box, "Media-style Previous, Play/Pause, and Next controls with Line, Paragraph, and Page navigation plus live highlighted text display.");
        addItem(ctx, box, "Top-right More Options menu featuring Line, Paragraph, and Page Bookmarking, Playback Speed (0.5x to 3.0x), Sleep Timer up to 90 minutes, Search in Text, Go to Page, and Cancel Reading.");
        addItem(ctx, box, "Multi-format Share and Export directly to Downloads: Plain Text, TXT, PDF, PNG Image, DOCX, HTML, and WAV Audio.");

        addHeading(ctx, box, "2. New Explore Tab & Cleaner Navigation");
        addItem(ctx, box, "The Settings tab has been upgraded to the Explore tab, bringing Dhwani Smart Reader and all Smart Announcers together.");
        addItem(ctx, box, "App Settings, System TTS Settings, Notifications Inbox, Mix Language & Default Voices, and Eloquence Audio Quality are now neatly placed inside the TTS Navigation Menu on Home.");
        addItem(ctx, box, "Watch Official Tutorial is now directly available inside the About DhwaniTTS screen.");

        addHeading(ctx, box, "3. Upgraded Smart Announcers");
        addItem(ctx, box, "Added Volume Channel dropdown (Accessibility, Media, Notification, Ring, Alarm) in Time, Battery, and Call Announcers.");
        addItem(ctx, box, "Added custom minute interval and custom battery percentage input fields for personalized announcements.");
        addItem(ctx, box, "Added Smart Charging Alerts with independent toggles for Slow Charging, Full Charge ETA, and Overheating warnings.");
        addItem(ctx, box, "Improved background service stability with zero memory leaks and automatic fallback voice protection.");

        addHeading(ctx, box, "4. Voice Engine & Mix-Language Fixes");
        addItem(ctx, box, "Permanently removed the deprecated Eloquence Hindi voice for cleaner and crash-free speech.");
        addItem(ctx, box, "Fixed mixed-language switching latency and resolved audio cracking and distortion issues.");
        addItem(ctx, box, "Upgraded Manage Active Voices to support per-language Auto-Mix and Default Voice selection.");

        addHeading(ctx, box, "5. Natural Emoji & Pronunciation Fixes");
        addItem(ctx, box, "Fixed character and word spelling issues across Hindi and English text.");
        addItem(ctx, box, "Added CLDR-based natural emoji pronunciation for smoother screen-reader playback.");

        sv.addView(box);
        new AlertDialog.Builder(ctx)
            .setTitle("What's New in DhwaniTTS")
            .setView(sv)
            .setCancelable(false)
            .setPositiveButton("Continue", (d, w) -> sp.edit().putString(KEY_SEEN, verKey).apply())
            .show();
    }
}
