package com.itfb.dhwanitts;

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
                v -> AnnouncerDialogs.showTimeAnnouncerDialog(requireContext()));
        addExploreBtn(box, "Smart Battery & Power Announcer",
                "Custom %, Slow Charging, Full ETA, Overheating & Channel",
                v -> AnnouncerDialogs.showBatteryAnnouncerDialog(requireContext()));
        addExploreBtn(box, "Smart Call Announcer",
                "Caller Name/Number, Repeat Count & Volume Channel",
                v -> AnnouncerDialogs.showCallAnnouncerDialog(requireContext()));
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
}
