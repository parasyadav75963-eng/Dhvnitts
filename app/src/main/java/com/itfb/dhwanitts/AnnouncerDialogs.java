package com.itfb.dhwanitts;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import java.util.*;

public class AnnouncerDialogs {
    private static ArrayAdapter<String> makeAdapter(Context ctx, List<String> items) {
        ArrayAdapter<String> ad = new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_item, items);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        return ad;
    }
    private static ArrayAdapter<String> makeAdapter(Context ctx, String[] items) {
        return makeAdapter(ctx, Arrays.asList(items));
    }
    private static TextView addInfo(Context ctx, LinearLayout box, String text) {
        TextView tv = new TextView(ctx); tv.setText(text); tv.setTextSize(14f); tv.setPadding(0, 16, 0, 6);
        box.addView(tv); return tv;
    }
    private static Switch addToggle(Context ctx, LinearLayout box, String title, String desc, boolean checked) {
        addInfo(ctx, box, desc);
        Switch sw = new Switch(ctx); sw.setText(title); sw.setContentDescription(title + ". " + desc);
        sw.setChecked(checked); sw.setPadding(0, 8, 0, 12); box.addView(sw); return sw;
    }
    private static Spinner addDropdown(Context ctx, LinearLayout box, String desc, String[] items, int sel) {
        addInfo(ctx, box, desc);
        Spinner sp = new Spinner(ctx); sp.setContentDescription(desc); sp.setAdapter(makeAdapter(ctx, items));
        if (sel >= 0 && sel < items.length) sp.setSelection(sel);
        box.addView(sp); return sp;
    }
    private static EditText addCustomField(Context ctx, LinearLayout p, LinearLayout[] out, String lbl, String hint, int val, boolean show) {
        LinearLayout w = new LinearLayout(ctx); w.setOrientation(LinearLayout.VERTICAL);
        w.setVisibility(show ? View.VISIBLE : View.GONE); addInfo(ctx, w, lbl);
        EditText et = new EditText(ctx); et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setHint(hint); et.setContentDescription(lbl + ". " + hint);
        if (val > 0) et.setText(String.valueOf(val));
        w.addView(et); p.addView(w); out[0] = w; return et;
    }
    private static int parseClamped(EditText et, int min, int max, int fb) {
        try { int v = Integer.parseInt(et.getText().toString().trim()); if (v >= min && v <= max) return v; } catch (Exception ignored) {}
        return fb;
    }
    private static void addBatteryPermBtn(Context ctx, LinearLayout box) {
        addInfo(ctx, box, "Background Permission: Allow DhwaniTTS to ignore battery restrictions so announcements work reliably.");
        Button btn = new Button(ctx);
        btn.setText("Allow Background Running (Battery Permission)");
        btn.setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
                if (pm != null && !pm.isIgnoringBatteryOptimizations(ctx.getPackageName())) {
                    try { ctx.startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.getPackageName()))); }
                    catch (Exception e) { ctx.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                } else {
                    Toast.makeText(ctx, "Background running permission is already granted!", Toast.LENGTH_SHORT).show();
                }
            }
        });
        box.addView(btn);
    }
    public static void requestCallPermissions(Context ctx) {
        if (!(ctx instanceof Activity)) return;
        String[] perms = {Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS};
        List<String> needed = new ArrayList<>();
        for (String p : perms) if (ContextCompat.checkSelfPermission(ctx, p) != PackageManager.PERMISSION_GRANTED) needed.add(p);
        if (!needed.isEmpty()) ActivityCompat.requestPermissions((Activity) ctx, needed.toArray(new String[0]), 202);
        else Toast.makeText(ctx, "Phone & Contacts permissions already granted!", Toast.LENGTH_SHORT).show();
    }
    private static void attachLangVoicePickers(Context ctx, LinearLayout box, List<VoiceModel> allVoices, String savedKey, Spinner[] outSp, List<VoiceModel> outList) {
        LinkedHashSet<String> langSet = new LinkedHashSet<>();
        String savedLang = "";
        for (VoiceModel vm : allVoices) {
            if (EloquenceBridge.isDeprecatedHindiEloquence(vm.getKey())) continue;
            langSet.add(vm.getLanguageName());
            if (vm.getKey().equals(savedKey)) savedLang = vm.getLanguageName();
        }
        List<String> langs = new ArrayList<>(langSet);
        if (langs.isEmpty()) langs.add("No Downloaded Voices");
        addInfo(ctx, box, "Select Announcement Language:");
        Spinner spLang = new Spinner(ctx); spLang.setContentDescription("Select Announcement Language");
        spLang.setAdapter(makeAdapter(ctx, langs)); box.addView(spLang);
        addInfo(ctx, box, "Select Announcement Voice:");
        Spinner spVoice = new Spinner(ctx); spVoice.setContentDescription("Select Announcement Voice");
        box.addView(spVoice); outSp[0] = spVoice;
        Runnable refresh = () -> {
            outList.clear(); List<String> names = new ArrayList<>(); int sel = 0;
            String curL = spLang.getSelectedItem() != null ? spLang.getSelectedItem().toString() : "";
            for (VoiceModel vm : allVoices) {
                if (!EloquenceBridge.isDeprecatedHindiEloquence(vm.getKey()) && vm.getLanguageName().equals(curL)) {
                    outList.add(vm); names.add(vm.getVoiceName());
                    if (vm.getKey().equals(savedKey)) sel = names.size() - 1;
                }
            }
            if (names.isEmpty()) names.add("No Voice Available");
            spVoice.setAdapter(makeAdapter(ctx, names));
            if (sel < names.size()) spVoice.setSelection(sel, false);
        };
        int li = !savedLang.isEmpty() ? langs.indexOf(savedLang) : 0;
        if (li >= 0) spLang.setSelection(li, false);
        refresh.run();
        spLang.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { refresh.run(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
    }
    public static void showTimeAnnouncerDialog(Context ctx, List<VoiceModel> voices) {
        SharedPreferences prefs = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(42, 24, 42, 24);
        Switch swEnable = addToggle(ctx, box, "Enable Smart Time Announcer", "Automatically speak the current time at your chosen interval.", prefs.getBoolean("time_ann_enabled", false));
        Switch swSilent = addToggle(ctx, box, "Respect Silent & Vibrate Mode", "Pause time alerts on Silent or Vibrate.", prefs.getBoolean("time_ann_silent", true));
        String[] intervals = {"Every 15 Minutes", "Every 30 Minutes", "Every 45 Minutes", "Every 1 Hour", "Custom"};
        int savedInt = prefs.getInt("time_ann_interval", 1);
        Spinner spInt = addDropdown(ctx, box, "Announcement Interval:", intervals, savedInt);
        LinearLayout[] customWrap = new LinearLayout[1];
        EditText etMin = addCustomField(ctx, box, customWrap, "Type custom minutes (1 to 1440):", "Example: 10, 20, 45", prefs.getInt("time_ann_custom_min", 20), savedInt == 4);
        spInt.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { customWrap[0].setVisibility(pos == 4 ? View.VISIBLE : View.GONE); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        Spinner spCh = addDropdown(ctx, box, "Volume Channel (Stream):", AnnouncerEngine.VOLUME_CHANNELS, prefs.getInt("time_ann_channel", 0));
        Spinner spTone = addDropdown(ctx, box, "Alert Tone:", AnnouncerEngine.TONE_NAMES, prefs.getInt("time_ann_tone", 1));
        Spinner[] spVH = new Spinner[1]; List<VoiceModel> fList = new ArrayList<>();
        attachLangVoicePickers(ctx, box, voices, prefs.getString("time_ann_voice", ""), spVH, fList);
        addBatteryPermBtn(ctx, box);
        Button btnTest = new Button(ctx); btnTest.setText("Test Time Announcement");
        btnTest.setOnClickListener(v -> {
            int pos = spVH[0].getSelectedItemPosition();
            String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
            String eff = !vKey.isEmpty() ? vKey : prefs.getString("saved_voice_key", "");
            Calendar c = Calendar.getInstance();
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatTime(eff, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)), vKey, spTone.getSelectedItemPosition(), spCh.getSelectedItemPosition());
        });
        box.addView(btnTest); sv.addView(box);
        new AlertDialog.Builder(ctx).setTitle("Smart Time Announcer").setView(sv)
            .setPositiveButton("Save Settings", (d, w) -> {
                int pos = spVH[0].getSelectedItemPosition();
                String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
                prefs.edit().putBoolean("time_ann_enabled", swEnable.isChecked()).putBoolean("time_ann_silent", swSilent.isChecked())
                    .putInt("time_ann_interval", spInt.getSelectedItemPosition()).putInt("time_ann_custom_min", parseClamped(etMin, 1, 1440, 20))
                    .putInt("time_ann_channel", spCh.getSelectedItemPosition()).putInt("time_ann_tone", spTone.getSelectedItemPosition())
                    .putString("time_ann_voice", vKey).apply();
                AnnouncerService.sync(ctx);
                Toast.makeText(ctx, "Smart Time Announcer Saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }
    public static void showBatteryAnnouncerDialog(Context ctx, List<VoiceModel> voices) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(42, 24, 42, 24);
        Switch swEn = addToggle(ctx, box, "Enable Smart Battery & Power Announcer", "Speak battery updates and power alerts.", p.getBoolean("bat_ann_enabled", false));
        Switch swSil = addToggle(ctx, box, "Respect Silent & Vibrate Mode", "Pause battery alerts on Silent or Vibrate.", p.getBoolean("bat_ann_silent", true));
        Switch swFull = addToggle(ctx, box, "Announce Charging Complete (100%)", "Speaks when battery reaches 100%.", p.getBoolean("bat_ann_full", true));
        Switch swLow = addToggle(ctx, box, "Announce Battery Low (20% or below)", "Speaks warning when battery is low.", p.getBoolean("bat_ann_low", true));
        Switch swChg = addToggle(ctx, box, "Announce Charger Connect / Disconnect", "Speaks when charger is plugged/unplugged.", p.getBoolean("bat_ann_charger", true));
        Switch swSlow = addToggle(ctx, box, "Slow Charging / Charger Issue Alert", "Warn if charging speed is unusually slow.", p.getBoolean("bat_ann_slow_chg", false));
        Switch swEta = addToggle(ctx, box, "Estimated Time to Full Charge", "Speak approximate time remaining until 100%.", p.getBoolean("bat_ann_eta", false));
        Switch swHot = addToggle(ctx, box, "Battery Overheating Alert", "Warn immediately if battery gets too hot.", p.getBoolean("bat_ann_overheat", false));
        String[] pcts = {"Every 5%", "Every 10%", "Every 15%", "Every 20%", "Custom"};
        int sInt = p.getInt("bat_ann_interval", 1);
        Spinner spInt = addDropdown(ctx, box, "Battery Percentage Interval:", pcts, sInt);
        LinearLayout[] cw = new LinearLayout[1];
        EditText etP = addCustomField(ctx, box, cw, "Type custom percentage (1 to 99):", "Example: 2, 12, 25", p.getInt("bat_ann_custom_pct", 10), sInt == 4);
        spInt.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> a, View v, int i, long l) { cw[0].setVisibility(i == 4 ? View.VISIBLE : View.GONE); }
            @Override public void onNothingSelected(AdapterView<?> a) {}
        });
        Spinner spCh = addDropdown(ctx, box, "Volume Channel (Stream):", AnnouncerEngine.VOLUME_CHANNELS, p.getInt("bat_ann_channel", 0));
        Spinner spTone = addDropdown(ctx, box, "Alert Tone:", AnnouncerEngine.TONE_NAMES, p.getInt("bat_ann_tone", 1));
        Spinner[] spVH = new Spinner[1]; List<VoiceModel> fList = new ArrayList<>();
        attachLangVoicePickers(ctx, box, voices, p.getString("bat_ann_voice", ""), spVH, fList);
        addBatteryPermBtn(ctx, box);
        Button btnTest = new Button(ctx); btnTest.setText("Test Battery Announcement");
        btnTest.setOnClickListener(v -> {
            int pos = spVH[0].getSelectedItemPosition();
            String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
            String eff = !vKey.isEmpty() ? vKey : p.getString("saved_voice_key", "");
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatBattery(eff, AnnouncerReceiver.getBatteryPercent(ctx), AnnouncerReceiver.isCharging(ctx)), vKey, spTone.getSelectedItemPosition(), spCh.getSelectedItemPosition());
        });
        box.addView(btnTest); sv.addView(box);
        new AlertDialog.Builder(ctx).setTitle("Smart Battery & Power Announcer").setView(sv)
            .setPositiveButton("Save Settings", (d, w) -> {
                int pos = spVH[0].getSelectedItemPosition();
                String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
                p.edit().putBoolean("bat_ann_enabled", swEn.isChecked()).putBoolean("bat_ann_silent", swSil.isChecked())
                    .putBoolean("bat_ann_full", swFull.isChecked()).putBoolean("bat_ann_low", swLow.isChecked())
                    .putBoolean("bat_ann_charger", swChg.isChecked()).putBoolean("bat_ann_slow_chg", swSlow.isChecked()).putBoolean("bat_ann_eta", swEta.isChecked()).putBoolean("bat_ann_overheat", swHot.isChecked()).putInt("bat_ann_interval", spInt.getSelectedItemPosition())
                    .putInt("bat_ann_custom_pct", parseClamped(etP, 1, 99, 10)).putInt("bat_ann_channel", spCh.getSelectedItemPosition())
                    .putInt("bat_ann_tone", spTone.getSelectedItemPosition()).putString("bat_ann_voice", vKey).apply();
                AnnouncerService.sync(ctx);
                Toast.makeText(ctx, "Smart Battery Announcer Saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }
    public static void showCallAnnouncerDialog(Context ctx, List<VoiceModel> voices) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(42, 24, 42, 24);
        Switch swEn = addToggle(ctx, box, "Enable Smart Call Announcer", "Detect incoming calls and announce caller name/number.", p.getBoolean("call_ann_enabled", true));
        Switch swSil = addToggle(ctx, box, "Respect Silent & Vibrate Mode", "Do not announce calls on Silent or Vibrate.", p.getBoolean("call_ann_silent", true));
        String[] fmts = {"Name & Number", "Name Only", "Number Only"};
        Spinner spFmt = addDropdown(ctx, box, "Call Announce Style:", fmts, p.getInt("call_ann_format", 0));
        String[] reps = {"Once (1 Time)", "Twice (2 Times)", "3 Times", "Continuous (Until Answered)"};
        Spinner spRep = addDropdown(ctx, box, "Repeat Count:", reps, p.getInt("call_ann_repeat", 1));
        Spinner spCh = addDropdown(ctx, box, "Volume Channel (Stream):", AnnouncerEngine.VOLUME_CHANNELS, p.getInt("call_ann_channel", 2));
        Spinner[] spVH = new Spinner[1]; List<VoiceModel> fList = new ArrayList<>();
        attachLangVoicePickers(ctx, box, voices, p.getString("call_ann_voice", ""), spVH, fList);
        Button btnPerm = new Button(ctx); btnPerm.setText("Grant Phone & Contacts Permissions");
        btnPerm.setOnClickListener(v -> requestCallPermissions(ctx)); box.addView(btnPerm);
        Button btnTest = new Button(ctx); btnTest.setText("Test Call Announcement");
        btnTest.setOnClickListener(v -> {
            int pos = spVH[0].getSelectedItemPosition();
            String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
            String eff = !vKey.isEmpty() ? vKey : p.getString("saved_voice_key", "");
            String sample = eff.toLowerCase().startsWith("hi") ? "इनकमिंग कॉल, राहुल शर्मा, 9 8 7 6 5" : "Incoming call from Rahul Sharma, 9 8 7 6 5";
            AnnouncerEngine.announceCall(ctx, sample, vKey, spCh.getSelectedItemPosition());
        });
        box.addView(btnTest); sv.addView(box);
        new AlertDialog.Builder(ctx).setTitle("Smart Call Announcer").setView(sv)
            .setPositiveButton("Save Settings", (d, w) -> {
                int pos = spVH[0].getSelectedItemPosition();
                String vKey = (pos >= 0 && pos < fList.size()) ? fList.get(pos).getKey() : "";
                p.edit().putBoolean("call_ann_enabled", swEn.isChecked()).putBoolean("call_ann_silent", swSil.isChecked())
                    .putInt("call_ann_format", spFmt.getSelectedItemPosition()).putInt("call_ann_repeat", spRep.getSelectedItemPosition())
                    .putInt("call_ann_channel", spCh.getSelectedItemPosition()).putString("call_ann_voice", vKey).apply();
                if (swEn.isChecked()) requestCallPermissions(ctx);
                AnnouncerService.sync(ctx);
                Toast.makeText(ctx, "Smart Call Announcer Saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }
    public static void showQuietHoursDialog(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(42, 24, 42, 24);
        Switch swQuiet = addToggle(ctx, box, "Enable Quiet Hours (Do Not Disturb)", "Pause Time & Battery alerts during sleep hours.", prefs.getBoolean("quiet_hours_enabled", false));
        String[] hours = {"12:00", "1:00", "2:00", "3:00", "4:00", "5:00", "6:00", "7:00", "8:00", "9:00", "10:00", "11:00"};
        int s24 = prefs.getInt("quiet_start_24h", 23), e24 = prefs.getInt("quiet_end_24h", 6);
        Spinner spStart = addDropdown(ctx, box, "Quiet Hours Start Time:", hours, s24 % 12);
        Switch swStartPm = addToggle(ctx, box, "Start Time PM", "Toggle AM or PM.", s24 >= 12);
        Spinner spEnd = addDropdown(ctx, box, "Quiet Hours End Time:", hours, e24 % 12);
        Switch swEndPm = addToggle(ctx, box, "End Time PM", "Toggle AM or PM.", e24 >= 12);
        sv.addView(box);
        new AlertDialog.Builder(ctx).setTitle("Quiet Hours Settings").setView(sv)
            .setPositiveButton("Save Quiet Hours", (d, w) -> {
                int startH = (spStart.getSelectedItemPosition() % 12) + (swStartPm.isChecked() ? 12 : 0);
                int endH = (spEnd.getSelectedItemPosition() % 12) + (swEndPm.isChecked() ? 12 : 0);
                prefs.edit().putBoolean("quiet_hours_enabled", swQuiet.isChecked()).putInt("quiet_start_24h", startH).putInt("quiet_end_24h", endH).apply();
                Toast.makeText(ctx, "Quiet Hours Saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }
}
