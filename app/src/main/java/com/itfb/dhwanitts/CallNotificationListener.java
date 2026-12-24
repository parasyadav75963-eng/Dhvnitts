package com.itfb.dhwanitts;

import android.app.Notification;
import android.content.*;
import android.media.AudioManager;
import android.os.*;
import android.provider.Settings;
import android.service.notification.*;
import java.util.Locale;
import java.util.regex.*;

public class CallNotificationListener extends NotificationListenerService {
  private static final Pattern NUM_PAT = Pattern.compile("(\\+?\\d[\\d\\s-]{4,}\\d)");
  private final Handler handler = new Handler(Looper.getMainLooper());
  private Runnable repeatRun;
  private volatile boolean ringing = false;
  private String activeKey = "", lastSig = "";
  private long lastMs = 0L;

  public static boolean isEnabled(Context ctx) {
    try {
      String flat = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
      return flat != null && flat.contains(ctx.getPackageName());
    } catch (Exception e) { return false; }
  }

  private static String low(Object o) {
    return o == null ? "" : o.toString().trim().toLowerCase(Locale.ROOT);
  }

  private void stopRinging() {
    ringing = false; activeKey = "";
    if (repeatRun != null) handler.removeCallbacks(repeatRun);
    AnnouncerEngine.stopCurrent();
  }

  private boolean isInCallAudio() {
    AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
    if (am == null) return false;
    int m = am.getMode();
    return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION;
  }

  private boolean isIncoming(Notification n, Bundle ex, String lowText) {
    if (n.fullScreenIntent != null || ex.containsKey("android.answerIntent")) return true;
    if (n.actions != null) {
      for (Notification.Action a : n.actions) {
        if (a == null) continue;
        String t = low(a.title);
        if (t.contains("answer") || t.contains("accept") || t.contains("decline") || t.contains("उत्तर")) return true;
      }
    }
    return lowText.contains("incoming") || lowText.contains("calling") || lowText.contains("इनकमिंग");
  }

  private static String buildMsg(String vk, String nm, String num, int f) {
    boolean hi = low(vk).startsWith("hi");
    String sp = num.replaceAll("[^0-9+]", "").replaceAll("(\\d)", "$1 ").trim();
    boolean hN = !nm.isEmpty(), hP = !sp.isEmpty();
    String u = hi ? "अज्ञात नंबर" : "Unknown number";
    String w = f == 1 ? (hN ? nm : (hP ? sp : u)) : f == 2 ? (hP ? sp : u) : (hN && hP ? nm + ", " + sp : (hN ? nm : (hP ? sp : u)));
    return hi ? ("इनकमिंग कॉल, " + w) : ("Incoming call from " + w);
  }

  @Override public void onNotificationPosted(StatusBarNotification sbn) {
    if (sbn == null || sbn.getNotification() == null) return;
    Notification n = sbn.getNotification();
    if (!Notification.CATEGORY_CALL.equals(n.category)) return;
    String key = sbn.getKey() == null ? "" : sbn.getKey();
    Bundle ex = n.extras != null ? n.extras : Bundle.EMPTY;
    if (ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || isInCallAudio()) { if (key.equals(activeKey)) stopRinging(); return; }
    SharedPreferences p = getSharedPreferences("DhwaniTTS_Prefs", MODE_PRIVATE);
    if (!p.getBoolean("call_ann_enabled", false) || AnnouncerEngine.isSilentBlocked(this, p.getBoolean("call_ann_silent", true))) return;
    CharSequence ct = ex.getCharSequence(Notification.EXTRA_TITLE), cx = ex.getCharSequence(Notification.EXTRA_TEXT);
    String ti = ct == null ? "" : ct.toString().trim(), tx = cx == null ? "" : cx.toString().trim();
    if (!isIncoming(n, ex, low(ti + " " + tx))) return;
    Matcher m1 = NUM_PAT.matcher(ti), m2 = NUM_PAT.matcher(tx);
    String num = m1.find() ? m1.group(1) : (m2.find() ? m2.group(1) : "");
    String nm = ti.replace(num, "").trim();
    if (low(nm).contains("incoming")) nm = tx.replace(num, "").trim();
    if (low(nm).contains("incoming")) nm = "";
    String sig = key + "|" + nm + "|" + num;
    long now = System.currentTimeMillis();
    if (ringing && sig.equals(lastSig) && now - lastMs < 8000L) return;
    stopRinging(); ringing = true; activeKey = key; lastSig = sig; lastMs = now;
    String v = p.getString("call_ann_voice", "");
    if (v == null || v.isEmpty() || EloquenceBridge.isDeprecatedHindiEloquence(v)) v = p.getString("saved_voice_key", "");
    final String vk = (v == null || EloquenceBridge.isDeprecatedHindiEloquence(v)) ? "" : v;
    final String msg = buildMsg(vk, nm, num, p.getInt("call_ann_format", 0));
    final int ch = p.getInt("call_ann_channel", 2), rp = p.getInt("call_ann_repeat", 1);
    final int mx = rp == 0 ? 1 : rp == 1 ? 2 : rp == 2 ? 3 : 10;
    final int[] cnt = {0};
    repeatRun = () -> { if (!ringing || isInCallAudio() || cnt[0] >= mx) { stopRinging(); return; } cnt[0]++; AnnouncerEngine.announceCall(this, msg, vk, ch); if (cnt[0] < mx) handler.postDelayed(repeatRun, 4500L); };
    handler.postDelayed(repeatRun, 500L);
  }

  @Override public void onNotificationRemoved(StatusBarNotification sbn) {
    if (sbn != null && activeKey.equals(sbn.getKey())) stopRinging();
  }

  @Override public void onDestroy() { stopRinging(); super.onDestroy(); }
}
