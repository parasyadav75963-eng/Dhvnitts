package com.itfb.dhwanitts;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.*;
import android.provider.ContactsContract;
import android.telephony.TelephonyManager;
import androidx.core.app.NotificationCompat;
import java.util.Calendar;

public class AnnouncerService extends Service {
    private static final String CH_ID = "dhwani_announcer_fg";
    private int lastBatteryPct = -1, lastAnnouncedBatPct = -1, chargeStartPct = -1, lastAnnouncedTimeMin = -1;
    private long chargeStartMs = 0L, lastOverheatMs = 0L, lastSlowChgMs = 0L;
    private boolean registered = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable callRepeatRunnable, chargeCheckRunnable;
    private volatile boolean isRinging = false;
    private String lastRingingNumber = "";

    public static void sync(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        boolean need = p.getBoolean("time_ann_enabled", false)
                || p.getBoolean("bat_ann_enabled", false)
                || p.getBoolean("call_ann_enabled", true);
        Intent i = new Intent(ctx, AnnouncerService.class);
        try {
            if (need) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i);
                else ctx.startService(i);
            } else ctx.stopService(i);
        } catch (Exception ignored) {}
    }

    private String resolveVoiceKey(Context ctx, SharedPreferences p, String prefKey) {
        String k = p.getString(prefKey, "");
        if (EloquenceBridge.isDeprecatedHindiEloquence(k)) k = "";
        if (k == null || k.isEmpty()) k = p.getString("saved_voice_key", "");
        if (EloquenceBridge.isDeprecatedHindiEloquence(k)) k = "";
        if (k == null || k.isEmpty()) {
            java.io.File[] all = new java.io.File(ctx.getFilesDir(), "voices").listFiles((d, n) -> n.endsWith(".onnx"));
            if (all != null && all.length > 0) k = all[0].getName().replace(".onnx", "");
        }
        return k == null ? "" : k;
    }
    private boolean isQuietHours(SharedPreferences p) {
        if (!p.getBoolean("quiet_hours_enabled", false)) return false;
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int st = p.getInt("quiet_start_24h", 23), en = p.getInt("quiet_end_24h", 6);
        return (st <= en) ? (h >= st && h < en) : (h >= st || h < en);
    }
    private boolean isBlockedBySilent(SharedPreferences p, String key) {
        if (!p.getBoolean(key, true)) return false;
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.getRingerMode() != AudioManager.RINGER_MODE_NORMAL;
    }
    private String lookupContactName(String num) {
        if (num == null || num.trim().isEmpty()) return "";
        try (Cursor c = getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num)), new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (Exception ignored) {}
        return "";
    }
    private String buildCallMsg(String vk, String name, String num, int fmt) {
        boolean hi = vk != null && vk.toLowerCase().startsWith("hi");
        String sp = num == null ? "" : num.replaceAll("[^0-9+]", "").replaceAll("(\\d)", "$1 ").trim();
        boolean hN = name != null && !name.trim().isEmpty(), hP = !sp.isEmpty();
        String unk = hi ? "अज्ञात नंबर" : "Unknown number";
        String t = (fmt == 1) ? (hN ? name : (hP ? sp : unk)) : (fmt == 2) ? (hP ? sp : unk) : (hN && hP ? name + ", " + sp : (hN ? name : (hP ? sp : unk)));
        return hi ? ("इनकमिंग कॉल, " + t) : ("Incoming call from " + t);
    }
    private void handleIncomingCall(Context ctx, String state, String num) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        if (TelephonyManager.EXTRA_STATE_RINGING.equals(state)) {
            if (!p.getBoolean("call_ann_enabled", true) || isBlockedBySilent(p, "call_ann_silent") || num == null) return;
            if (isRinging && num.equals(lastRingingNumber)) return;
            isRinging = true; lastRingingNumber = num;
            String vk = resolveVoiceKey(ctx, p, "call_ann_voice");
            int ch = p.getInt("call_ann_channel", 2);
            int rep = p.getInt("call_ann_repeat", 1);
            int maxR = (rep == 0) ? 1 : (rep == 1) ? 2 : (rep == 2) ? 3 : 10;
            String msg = buildCallMsg(vk, lookupContactName(num), num, p.getInt("call_ann_format", 0));
            if (callRepeatRunnable != null) handler.removeCallbacks(callRepeatRunnable);
            final int[] cnt = {0};
            callRepeatRunnable = new Runnable() {
                @Override public void run() {
                    if (!isRinging || cnt[0] >= maxR) return;
                    cnt[0]++; AnnouncerEngine.announceCall(ctx, msg, vk, ch);
                    if (cnt[0] < maxR) handler.postDelayed(this, 4500);
                }
            };
            handler.postDelayed(callRepeatRunnable, 600);
        } else if (TelephonyManager.EXTRA_STATE_OFFHOOK.equals(state) || TelephonyManager.EXTRA_STATE_IDLE.equals(state)) {
            isRinging = false; lastRingingNumber = "";
            if (callRepeatRunnable != null) handler.removeCallbacks(callRepeatRunnable);
            AnnouncerEngine.stopCurrent();
        }
    }
    private int estimateChargeEtaMins(Context ctx, int pct) {
        if (pct >= 100) return 0;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
                if (bm != null) {
                    long ms = bm.computeChargeTimeRemaining();
                    if (ms > 60000L && ms < 43200000L) return (int) Math.round(ms / 60000.0);
                }
            } catch (Exception ignored) {}
        }
        if (chargeStartPct >= 0 && pct > chargeStartPct && chargeStartMs > 0) {
            long elapsedMin = (System.currentTimeMillis() - chargeStartMs) / 60000L;
            if (elapsedMin >= 1) return Math.max(1, (int) ((elapsedMin * (100 - pct)) / (pct - chargeStartPct)));
        }
        return -1;
    }
    private boolean isSlowCharging(Context ctx, Intent bat) {
        int plugged = bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (plugged == BatteryManager.BATTERY_PLUGGED_USB) return true;
        try {
            BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
            if (bm != null) {
                long cur = Math.abs(bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW));
                if (cur > 0) {
                    long ma = (cur > 10000) ? (cur / 1000) : cur;
                    if (ma > 10 && ma < 500) return true;
                }
            }
        } catch (Exception ignored) {}
        return false;
    }
    private String addChargeExtras(Context ctx, SharedPreferences p, Intent bat, String vk, int pct, boolean chg) {
        if (!chg || pct >= 100) return "";
        StringBuilder sb = new StringBuilder();
        if (pct < 85 && p.getBoolean("bat_ann_slow_chg", false) && isSlowCharging(ctx, bat)) {
            long now = System.currentTimeMillis();
            if (now - lastSlowChgMs > 300000L) {
                lastSlowChgMs = now;
                sb.append(" ").append(AnnouncerLocale.formatSlowCharging(vk));
            }
        }
        if (p.getBoolean("bat_ann_eta", false)) {
            int mins = estimateChargeEtaMins(ctx, pct);
            if (mins > 0) sb.append(" ").append(AnnouncerLocale.formatChargeEta(vk, mins));
        }
        return sb.toString();
    }
    private void handleBattery(Context ctx, Intent intent) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        if (!p.getBoolean("bat_ann_enabled", false) || isQuietHours(p) || isBlockedBySilent(p, "bat_ann_silent")) return;
        int lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int sc = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (lvl < 0 || sc <= 0) return;
        int pct = (lvl * 100) / sc;
        int st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        String vk = resolveVoiceKey(ctx, p, "bat_ann_voice");
        int ch = p.getInt("bat_ann_channel", 0), tn = p.getInt("bat_ann_tone", 1);
        if (p.getBoolean("bat_ann_overheat", false)) {
            int hlth = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD);
            int tempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10;
            if ((hlth == BatteryManager.BATTERY_HEALTH_OVERHEAT || tempC >= 45) && System.currentTimeMillis() - lastOverheatMs > 600000L) {
                lastOverheatMs = System.currentTimeMillis();
                AnnouncerEngine.announce(ctx, AnnouncerLocale.formatOverheating(vk, tempC), vk, tn, ch);
            }
        }
        if (pct == lastBatteryPct) return;
        lastBatteryPct = pct;
        if (chg && chargeStartPct < 0) { chargeStartPct = pct; chargeStartMs = System.currentTimeMillis(); }
        else if (!chg) { chargeStartPct = -1; chargeStartMs = 0L; }
        int idx = p.getInt("bat_ann_interval", 1);
        int step = (idx == 0) ? 5 : (idx == 1) ? 10 : (idx == 2) ? 15 : (idx == 3) ? 20 : Math.max(1, p.getInt("bat_ann_custom_pct", 10));
        if (pct == 100 && chg && p.getBoolean("bat_ann_full", true) && lastAnnouncedBatPct != 100) {
            lastAnnouncedBatPct = 100;
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatBattery(vk, 100, true), vk, tn, ch);
        } else if (pct <= 20 && !chg && p.getBoolean("bat_ann_low", true) && (lastAnnouncedBatPct < 0 || Math.abs(pct - lastAnnouncedBatPct) >= 5)) {
            lastAnnouncedBatPct = pct;
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatBattery(vk, pct, false), vk, tn, ch);
        } else if (pct % step == 0 && pct != lastAnnouncedBatPct) {
            lastAnnouncedBatPct = pct;
            String msg = AnnouncerLocale.formatBattery(vk, pct, chg) + addChargeExtras(ctx, p, intent, vk, pct, chg);
            AnnouncerEngine.announce(ctx, msg, vk, tn, ch);
        }
    }
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context ctx, Intent in) {
            if (in == null || in.getAction() == null) return;
            String act = in.getAction();
            SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
            if (Intent.ACTION_TIME_TICK.equals(act)) {
                if (!p.getBoolean("time_ann_enabled", false) || isQuietHours(p) || isBlockedBySilent(p, "time_ann_silent")) return;
                Calendar c = Calendar.getInstance();
                int tot = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
                int idx = p.getInt("time_ann_interval", 1);
                int step = (idx == 0) ? 15 : (idx == 1) ? 30 : (idx == 2) ? 45 : (idx == 3) ? 60 : Math.max(1, p.getInt("time_ann_custom_min", 20));
                if (tot % step == 0 && tot != lastAnnouncedTimeMin) { lastAnnouncedTimeMin = tot;
                    String vk = resolveVoiceKey(ctx, p, "time_ann_voice");
                    AnnouncerEngine.announce(ctx, AnnouncerLocale.formatTime(vk, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)), vk, p.getInt("time_ann_tone", 1), p.getInt("time_ann_channel", 0));
                }
            } else if (Intent.ACTION_BATTERY_CHANGED.equals(act)) {
                handleBattery(ctx, in);
            } else if (Intent.ACTION_POWER_CONNECTED.equals(act) || Intent.ACTION_POWER_DISCONNECTED.equals(act)) {
                boolean conn = Intent.ACTION_POWER_CONNECTED.equals(act);
                if (!conn) { chargeStartPct = -1; chargeStartMs = 0L; if (chargeCheckRunnable != null) handler.removeCallbacks(chargeCheckRunnable); }
                if (!p.getBoolean("bat_ann_enabled", false) || !p.getBoolean("bat_ann_charger", true) || isQuietHours(p) || isBlockedBySilent(p, "bat_ann_silent")) return;
                String vk = resolveVoiceKey(ctx, p, "bat_ann_voice");
                int tn = p.getInt("bat_ann_tone", 1), ch = p.getInt("bat_ann_channel", 0);
                int curPct = -1;
                Intent bs = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bs != null) {
                    int lv = bs.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1);
                    int sc = bs.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100);
                    if (lv >= 0 && sc > 0) curPct = (lv * 100) / sc;
                }
                AnnouncerEngine.announce(ctx, AnnouncerLocale.formatCharger(vk, conn, curPct), vk, tn, ch);
                if (conn && (p.getBoolean("bat_ann_slow_chg", false) || p.getBoolean("bat_ann_eta", false))) {
                    if (chargeCheckRunnable != null) handler.removeCallbacks(chargeCheckRunnable);
                    chargeCheckRunnable = () -> {
                        Intent b = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                        if (b == null) return;
                        int pct = AnnouncerReceiver.getBatteryPercent(ctx);
                        String ext = addChargeExtras(ctx, p, b, vk, pct, true).trim();
                        if (!ext.isEmpty()) AnnouncerEngine.announce(ctx, ext, vk, 0, ch);
                    };
                    handler.postDelayed(chargeCheckRunnable, 4000);
                }
            } else if (TelephonyManager.ACTION_PHONE_STATE_CHANGED.equals(act)) {
                handleIncomingCall(ctx, in.getStringExtra(TelephonyManager.EXTRA_STATE), in.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER));
            }
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CH_ID, "DhwaniTTS Smart Announcer", NotificationManager.IMPORTANCE_LOW);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(ch);
        }
        Notification n = new NotificationCompat.Builder(this, CH_ID).setContentTitle("DhwaniTTS Smart Announcer").setContentText("Active for Time, Battery & Call announcements").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setOngoing(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(404, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else startForeground(404, n);
        } catch (Exception e) { startForeground(404, n); }
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK); f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED); f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        f.addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
        registerReceiver(receiver, f); registered = true;
    }
    @Override public int onStartCommand(Intent i, int fl, int id) { return START_STICKY; }
    @Override public void onDestroy() {
        if (registered) { try { unregisterReceiver(receiver); } catch (Exception ignored) {} registered = false; }
        if (callRepeatRunnable != null) handler.removeCallbacks(callRepeatRunnable);
        if (chargeCheckRunnable != null) handler.removeCallbacks(chargeCheckRunnable);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
