package com.itfb.dhwanitts;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.*;
import java.util.*;

public class AnnouncerExtraDialogs {
    public static void showMessageAnnouncerDialog(Context ctx, List<VoiceModel> voices) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL); box.setPadding(42, 24, 42, 24);
        Switch swEn = AnnouncerDialogs.addToggle(ctx, box, "Enable Smart Message Announcer", "Announce only sender name and app name (never reads message text).", p.getBoolean("msg_ann_enabled", false));
        Switch swSil = AnnouncerDialogs.addToggle(ctx, box, "Respect Silent & Vibrate Mode", "Pause message alerts on Silent or Vibrate.", p.getBoolean("msg_ann_silent", true));
        Spinner spCh = AnnouncerDialogs.addDropdown(ctx, box, "Volume Channel (Stream):", AnnouncerEngine.VOLUME_CHANNELS, p.getInt("msg_ann_channel", 0));
        Spinner[] spVH = new Spinner[1]; List<VoiceModel> fList = new ArrayList<>();
        AnnouncerDialogs.attachLangVoicePickers(ctx, box, voices, p.getString("msg_ann_voice", ""), spVH, fList);
        AnnouncerDialogs.addInfo(ctx, box, "Select Messaging Apps to Announce:");
        Map<String, Switch> swMap = new LinkedHashMap<>();
        for (AnnouncerAppRegistry.AppSpec app : AnnouncerAppRegistry.MSG_APPS) {
            swMap.put(app.id, AnnouncerDialogs.addToggle(ctx, box, app.label, "Announce sender name for " + app.label, AnnouncerAppRegistry.isMsgAppEnabled(p, app)));
        }
        Button btnPerm = new Button(ctx); btnPerm.setText("Enable Notification Access");
        btnPerm.setOnClickListener(v -> DisclosureHelper.openNotificationAccess(ctx)); box.addView(btnPerm);
        Button btnTest = new Button(ctx); btnTest.setText("Test Message Announcement");
        btnTest.setOnClickListener(v -> {
            int pos = spVH[0].getSelectedItemPosition();
            String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
            String eff = !vKey.isEmpty() ? vKey : p.getString("saved_voice_key", "");
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatMessageAlert(eff, "WhatsApp", "Dushyant"), vKey, 0, spCh.getSelectedItemPosition());
        });
        box.addView(btnTest); sv.addView(box);
        new AlertDialog.Builder(ctx).setTitle("Smart Message Announcer").setView(sv)
            .setPositiveButton("Save Settings", (d, w) -> {
                int pos = spVH[0].getSelectedItemPosition();
                String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
                SharedPreferences.Editor ed = p.edit().putBoolean("msg_ann_enabled", swEn.isChecked()).putBoolean("msg_ann_silent", swSil.isChecked())
                    .putInt("msg_ann_channel", spCh.getSelectedItemPosition()).putString("msg_ann_voice", vKey);
                for (Map.Entry<String, Switch> e : swMap.entrySet()) ed.putBoolean(AnnouncerAppRegistry.msgPrefKey(e.getKey()), e.getValue().isChecked());
                ed.apply();
                if (swEn.isChecked() && !CallNotificationListener.isEnabled(ctx)) DisclosureHelper.openNotificationAccess(ctx);
                Toast.makeText(ctx, "Smart Message Announcer Saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }

    public static void showOtpAnnouncerDialog(Context ctx, List<VoiceModel> voices) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL); box.setPadding(42, 24, 42, 24);
        Switch swEn = AnnouncerDialogs.addToggle(ctx, box, "Enable Smart OTP Announcer", "Speak incoming OTP digits slowly one by one for accessibility.", p.getBoolean("otp_ann_enabled", false));
        Switch swSil = AnnouncerDialogs.addToggle(ctx, box, "Respect Silent & Vibrate Mode", "Pause OTP alerts on Silent or Vibrate.", p.getBoolean("otp_ann_silent", true));
        Switch swEar = AnnouncerDialogs.addToggle(ctx, box, "Only on Earphones / Bluetooth", "Privacy option: read OTP only when headphones are connected.", p.getBoolean("otp_ann_earphones_only", false));
        Spinner spCh = AnnouncerDialogs.addDropdown(ctx, box, "Volume Channel (Stream):", AnnouncerEngine.VOLUME_CHANNELS, p.getInt("otp_ann_channel", 0));
        Spinner[] spVH = new Spinner[1]; List<VoiceModel> fList = new ArrayList<>();
        AnnouncerDialogs.attachLangVoicePickers(ctx, box, voices, p.getString("otp_ann_voice", ""), spVH, fList);
        Button btnPerm = new Button(ctx); btnPerm.setText("Enable Notification Access");
        btnPerm.setOnClickListener(v -> DisclosureHelper.openNotificationAccess(ctx)); box.addView(btnPerm);
        Button btnTest = new Button(ctx); btnTest.setText("Test OTP Announcement");
        btnTest.setOnClickListener(v -> {
            int pos = spVH[0].getSelectedItemPosition();
            String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
            String eff = !vKey.isEmpty() ? vKey : p.getString("saved_voice_key", "");
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatOtpAlert(eff, "482916"), vKey, 0, spCh.getSelectedItemPosition());
        });
        box.addView(btnTest); sv.addView(box);
        new AlertDialog.Builder(ctx).setTitle("Smart OTP Announcer").setView(sv)
            .setPositiveButton("Save Settings", (d, w) -> {
                int pos = spVH[0].getSelectedItemPosition();
                String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
                p.edit().putBoolean("otp_ann_enabled", swEn.isChecked()).putBoolean("otp_ann_silent", swSil.isChecked())
                    .putBoolean("otp_ann_earphones_only", swEar.isChecked()).putInt("otp_ann_channel", spCh.getSelectedItemPosition())
                    .putString("otp_ann_voice", vKey).apply();
                if (swEn.isChecked() && !CallNotificationListener.isEnabled(ctx)) DisclosureHelper.openNotificationAccess(ctx);
                Toast.makeText(ctx, "Smart OTP Announcer Saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }
}
