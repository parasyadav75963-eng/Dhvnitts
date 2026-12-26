package com.itfb.dhwanitts;

import java.util.Set;
import java.util.List;
import java.util.HashSet;
import java.util.ArrayList;
import java.io.File;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.annotation.*;
import androidx.core.view.ViewCompat;
import androidx.fragment.app.Fragment;

public class SettingsMoreFragment extends Fragment {
    private void addHeading(LinearLayout box, String text, float sp, int topPad) {
        TextView tv = new TextView(requireContext());
        tv.setText(text); tv.setTextSize(sp); tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(8, topPad, 8, 14);
        ViewCompat.setAccessibilityHeading(tv, true);
        box.addView(tv);
    }

    private void addExploreBtn(LinearLayout box, String title, String sub, View.OnClickListener click) {
        Button b = new Button(requireContext());
        b.setText(title + "\n" + sub); b.setAllCaps(false);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setContentDescription(title + ". " + sub);
        b.setPadding(36, 26, 36, 26);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, 20);
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        box.addView(b);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inf, @Nullable ViewGroup c, @Nullable Bundle b) {
        ScrollView sv = new ScrollView(requireContext());
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(40, 32, 40, 48);

        addHeading(box, "Explore DhwaniTTS", 22f, 4);
        addHeading(box, "Reading Tools", 16f, 16);
        addExploreBtn(box, "Dhwani Smart Reader",
                "Offline Hindi & English OCR, PDF/Docs/EPUB, Bookmarks, Sleep Timer & Multi-Format Export",
                v -> startActivity(new Intent(requireContext(), SmartReaderHomeActivity.class)));

        addHeading(box, "Smart Announcers", 16f, 20);
        addExploreBtn(box, "Smart Time Announcer",
                "Custom intervals, Volume Channel & Voice settings",
                v -> AnnouncerDialogs.showTimeAnnouncerDialog(requireContext(), loadInstalledVoices(requireContext())));
        addExploreBtn(box, "Smart Battery & Power Announcer",
                "Custom %, Slow Charging, Full ETA, Overheating & Channel",
                v -> AnnouncerDialogs.showBatteryAnnouncerDialog(requireContext(), loadInstalledVoices(requireContext())));
        addExploreBtn(box, "Smart Call Announcer",
                "Phone, WhatsApp, Telegram & other call apps, Repeat & Voice",
                v -> AnnouncerDialogs.showCallAnnouncerDialog(requireContext(), loadInstalledVoices(requireContext())));
        addExploreBtn(box, "Smart Message Announcer",
                "Announce sender & app name for WhatsApp, Telegram, SMS & more",
                v -> AnnouncerExtraDialogs.showMessageAnnouncerDialog(requireContext(), loadInstalledVoices(requireContext())));
        addExploreBtn(box, "Smart OTP Announcer",
                "Read incoming OTP digits slowly one by one with privacy control",
                v -> AnnouncerExtraDialogs.showOtpAnnouncerDialog(requireContext(), loadInstalledVoices(requireContext())));
        addExploreBtn(box, "Quiet Hours Settings",
                "Pause automatic announcements during sleep hours",
                v -> AnnouncerDialogs.showQuietHoursDialog(requireContext()));

        TextView tip = new TextView(requireContext());
        tip.setText("Tip: App Settings, Mix Language, Notifications Inbox & About are in the TTS Navigation Menu on Home.");
        tip.setTextSize(13f); tip.setPadding(8, 16, 8, 8);
        box.addView(tip);

        sv.addView(box);
        return sv;
    }

    private static List<VoiceModel> loadInstalledVoices(Context ctx) {
        List<VoiceModel> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        File voicesDir = new File(ctx.getFilesDir(), "voices");
        if (voicesDir.exists() && voicesDir.isDirectory()) {
            try {
                List<VoiceModel> extras = VoiceLangHelper.getExtraIndianVoices(voicesDir);
                if (extras != null) {
                    for (VoiceModel ex : extras) {
                        if (ex != null && ex.isDownloaded() && ex.getKey() != null && seen.add(ex.getKey())) {
                            out.add(ex);
                        }
                    }
                }
            } catch (Throwable ignored) {}
            File[] files = voicesDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (!f.isFile() || !f.getName().endsWith(".onnx")) continue;
                    String mPath = f.getAbsolutePath();
                    String cPath = mPath + ".json";
                    if (!new File(cPath).exists()) continue;
                    String rawKey = f.getName().substring(0, f.getName().length() - 5);
                    if (!seen.add(rawKey)) continue;
                    String[] parts = rawKey.split("-");
                    String c = parts.length > 0 ? parts[0].toLowerCase() : "";
                    String langName;
                    if (c.startsWith("hi")) langName = "Hindi";
                    else if (c.startsWith("en")) langName = "English";
                    else if (c.startsWith("bn")) langName = "Bengali";
                    else if (c.startsWith("mr")) langName = "Marathi";
                    else if (c.startsWith("gu")) langName = "Gujarati";
                    else if (c.startsWith("ta")) langName = "Tamil";
                    else if (c.startsWith("te")) langName = "Telugu";
                    else if (c.startsWith("kn")) langName = "Kannada";
                    else if (c.startsWith("ml")) langName = "Malayalam";
                    else if (c.startsWith("pa")) langName = "Punjabi";
                    else if (c.startsWith("or")) langName = "Odia";
                    else if (c.startsWith("ur")) langName = "Urdu";
                    else if (c.startsWith("ne")) langName = "Nepali";
                    else if (c.startsWith("as")) langName = "Assamese";
                    else if (c.startsWith("sa")) langName = "Sanskrit";
                    else langName = parts.length > 0 ? parts[0].toUpperCase() : "Voice";
                    String vName = parts.length > 1 ? parts[1] : rawKey;
                    String quality = parts.length > 2 ? parts[2] : "";
                    String display = quality.isEmpty() ? vName : (vName + " (" + quality + ")");
                    out.add(new VoiceModel(rawKey, langName, "", display, quality, mPath, cPath, "", true));
                }
            }
        }
        try {
            for (VoiceModel evv : EloquenceBridge.getBuiltInVoices()) {
                if (evv != null && evv.getKey() != null && !EloquenceBridge.isDeprecatedHindiEloquence(evv.getKey()) && seen.add(evv.getKey())) out.add(evv);
            }
        } catch (Throwable ignored) {}
        try { VoiceLangHelper.sortVoicesIndianFirst(out); } catch (Throwable ignored) {}
        return out;
    }
}
