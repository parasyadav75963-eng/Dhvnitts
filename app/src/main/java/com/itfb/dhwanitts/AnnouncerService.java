package com.itfb.dhwanitts;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.os.*;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import java.util.Calendar;

public class AnnouncerService extends Service {
    private static final String CH_ID = "dhwani_announcer_fg";
    private int lastBatteryPct = -1, lastAnnouncedBatPct = -1, chargeStartPct = -1, lastAnnouncedTimeMin = -1;
    private long chargeStartMs = 0L, lastOverheatMs = 0L, lastSlowChgMs = 0L;
    private boolean registered = false;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable chargeCheckRunnable;

    public static void sync(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences("DhwaniTTS_Prefs", Context.MODE_PRIVATE);
        boolean need = p.getBoolean("time_ann_enabled", false)
                || p.getBoolean("bat_ann_enabled", false);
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
    private int estimateChargeEtaMins(Context ctx, int pct) {
        int rem = 100 - pct;
        if (rem <= 0) return 0;
        int minOk = Math.max(1, rem / 5);
        int maxOk = Math.min(240, Math.max(15, (int) Math.ceil(rem * 3.0)));
        if (chargeStartPct >= 0 && (pct - chargeStartPct) >= 2 && chargeStartMs > 0) {
            long elapsedMin = (System.currentTimeMillis() - chargeStartMs) / 60000L;
            if (elapsedMin >= 2) {
                int obs = (int) Math.round((elapsedMin * (double) rem) / (pct - chargeStartPct));
                if (obs >= minOk && obs <= maxOk) return obs;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                BatteryManager bm = (BatteryManager) ctx.getSystemService(Context.BATTERY_SERVICE);
                if (bm != null) {
                    long ms = bm.computeChargeTimeRemaining();
                    if (ms > 60000L && ms <= maxOk * 60000L) {
                        int m = (int) Math.round(ms / 60000.0);
                        if (m >= minOk && m <= maxOk) return m;
                    }
                }
            } catch (Exception ignored) {}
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
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatBatteryFull(vk), vk, tn, ch);
        } else if (pct <= 20 && !chg && p.getBoolean("bat_ann_low", true) && (lastAnnouncedBatPct < 0 || Math.abs(pct - lastAnnouncedBatPct) >= 5)) {
            lastAnnouncedBatPct = pct;
            AnnouncerEngine.announce(ctx, AnnouncerLocale.formatBatteryLow(vk, pct), vk, tn, ch);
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
                if (conn && curPct >= 0) { chargeStartPct = curPct; chargeStartMs = System.currentTimeMillis(); }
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
                    handler.postDelayed(chargeCheckRunnable, 12000);
                }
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
        Notification n = new NotificationCompat.Builder(this, CH_ID).setContentTitle("DhwaniTTS Smart Announcer").setContentText("Active for Time & Battery announcements").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off).setOngoing(true).build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(404, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(404, n);
        } catch (Exception e) { startForeground(404, n); }
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK); f.addAction(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED); f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        ContextCompat.registerReceiver(this, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED); registered = true;
    }
    @Override public int onStartCommand(Intent i, int fl, int id) { return START_STICKY; }
    @Override public void onDestroy() {
        if (registered) { try { unregisterReceiver(receiver); } catch (Exception ignored) {} registered = false; }
        if (chargeCheckRunnable != null) handler.removeCallbacks(chargeCheckRunnable);
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
}
