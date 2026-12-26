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
  private String activeKey = "", lastSig = "", lastOtpSig = "", lastMsgSig = "";
  private long lastMs = 0L, lastOtpMs = 0L, lastMsgMs = 0L;

  public static boolean isEnabled(Context ctx) {
    try {
      String flat = Settings.Secure.getString(ctx.getContentResolver(), "enabled_notification_listeners");
      return flat != null && flat.contains(ctx.getPackageName());
    } catch (Exception e) { return false; }
  }

  private static String low(Object o) { return o == null ? "" : o.toString().trim().toLowerCase(Locale.ROOT); }

  private String resolveVoice(SharedPreferences p, String prefKey) {
    String v = p.getString(prefKey, "");
    if (v == null || v.isEmpty() || EloquenceBridge.isDeprecatedHindiEloquence(v)) v = p.getString("saved_voice_key", "");
    return (v == null || EloquenceBridge.isDeprecatedHindiEloquence(v)) ? "" : v;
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

  private boolean isIncomingCall(Notification n, Bundle ex, String lowText) {
    if (ex.containsKey("android.answerIntent")) return true;
    if (n.actions != null) {
      for (Notification.Action a : n.actions) {
        if (a == null) continue;
        String t = low(a.title);
        if (t.contains("answer") || t.contains("accept") || t.contains("decline") || t.contains("उत्तर")) return true;
      }
    }
    return lowText.contains("incoming call") || lowText.contains("incoming voice") || lowText.contains("incoming video") || lowText.contains("इनकमिंग कॉल");
  }

  @Override public void onNotificationPosted(StatusBarNotification sbn) {
    if (sbn == null || sbn.getNotification() == null) return;
    String pkg = sbn.getPackageName() == null ? "" : sbn.getPackageName();
    if (pkg.equals(getPackageName())) return;
    Notification n = sbn.getNotification();
    String key = sbn.getKey() == null ? "" : sbn.getKey();
    Bundle ex = n.extras != null ? n.extras : Bundle.EMPTY;
    CharSequence ct = ex.getCharSequence(Notification.EXTRA_TITLE), cx = ex.getCharSequence(Notification.EXTRA_TEXT);
    CharSequence cbt = ex.getCharSequence(Notification.EXTRA_BIG_TEXT);
    String ti = ct == null ? "" : ct.toString().trim(), tx = cx == null ? "" : cx.toString().trim();
    String fullTxt = ti + " " + tx + (cbt != null ? " " + cbt : "");
    SharedPreferences p = getSharedPreferences("DhwaniTTS_Prefs", MODE_PRIVATE);

    if (Notification.CATEGORY_CALL.equals(n.category) || isIncomingCall(n, ex, low(ti + " " + tx))) {
      handleCall(p, pkg, key, n, ex, ti, tx); return;
    }
    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
    if (handleOtp(p, fullTxt)) return;
    handleMessage(p, pkg, ti);
  }

  private void handleCall(SharedPreferences p, String pkg, String key, Notification n, Bundle ex, String ti, String tx) {
    if (ex.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) || isInCallAudio()) { if (key.equals(activeKey)) stopRinging(); return; }
    if (!p.getBoolean("call_ann_enabled", false) || AnnouncerEngine.isInQuietHours(p) || AnnouncerEngine.isSilentBlocked(this, p.getBoolean("call_ann_silent", true))) return;
    AnnouncerAppRegistry.AppSpec app = AnnouncerAppRegistry.matchCallApp(pkg);
    if (!AnnouncerAppRegistry.isCallAppEnabled(p, app)) return;
    if (n.fullScreenIntent == null && !isIncomingCall(n, ex, low(ti + " " + tx)) && !low(ti + " " + tx).contains("calling")) return;
    Matcher m1 = NUM_PAT.matcher(ti), m2 = NUM_PAT.matcher(tx);
    String num = m1.find() ? m1.group(1) : (m2.find() ? m2.group(1) : "");
    String nm = ti.replace(num, "").trim();
    if (low(nm).contains("incoming")) nm = tx.replace(num, "").trim();
    if (low(nm).contains("incoming")) nm = "";
    String sig = key + "|" + nm + "|" + num;
    long now = System.currentTimeMillis();
    if (ringing && sig.equals(lastSig) && now - lastMs < 8000L) return;
    stopRinging(); ringing = true; activeKey = key; lastSig = sig; lastMs = now;
    final String vk = resolveVoice(p, "call_ann_voice");
    final String msg = AnnouncerLocale.formatCallAlert(vk, app.label, nm, num, p.getInt("call_ann_format", 0));
    final int ch = p.getInt("call_ann_channel", 2), rp = p.getInt("call_ann_repeat", 1);
    final int mx = rp == 0 ? 1 : rp == 1 ? 2 : rp == 2 ? 3 : 10;
    final int[] cnt = {0};
    repeatRun = () -> { if (!ringing || isInCallAudio() || cnt[0] >= mx) { stopRinging(); return; } cnt[0]++; AnnouncerEngine.announceCall(this, msg, vk, ch); if (cnt[0] < mx) handler.postDelayed(repeatRun, 4500L); };
    handler.postDelayed(repeatRun, 500L);
  }

  private boolean handleOtp(SharedPreferences p, String fullTxt) {
    if (!p.getBoolean("otp_ann_enabled", false) || AnnouncerEngine.isInQuietHours(p) || AnnouncerEngine.isSilentBlocked(this, p.getBoolean("otp_ann_silent", true))) return false;
    if (p.getBoolean("otp_ann_earphones_only", false) && !OtpMessageParser.isHeadsetConnected(this)) return false;
    String otp = OtpMessageParser.extractOtp(fullTxt);
    if (otp.isEmpty()) return false;
    long now = System.currentTimeMillis();
    if (otp.equals(lastOtpSig) && now - lastOtpMs < 15000L) return true;
    lastOtpSig = otp; lastOtpMs = now;
    String vk = resolveVoice(p, "otp_ann_voice");
    AnnouncerEngine.announce(this, AnnouncerLocale.formatOtpAlert(vk, otp), vk, 0, p.getInt("otp_ann_channel", 0));
    return true;
  }

  private void handleMessage(SharedPreferences p, String pkg, String title) {
    if (!p.getBoolean("msg_ann_enabled", false) || AnnouncerEngine.isInQuietHours(p) || AnnouncerEngine.isSilentBlocked(this, p.getBoolean("msg_ann_silent", true))) return;
    AnnouncerAppRegistry.AppSpec app = AnnouncerAppRegistry.matchMsgApp(pkg);
    if (app == null || !AnnouncerAppRegistry.isMsgAppEnabled(p, app)) return;
    String sender = OtpMessageParser.cleanSenderName(title, app.label);
    if (sender.isEmpty()) return;
    String sig = pkg + "|" + sender;
    long now = System.currentTimeMillis();
    if (sig.equals(lastMsgSig) && now - lastMsgMs < 4000L) return;
    lastMsgSig = sig; lastMsgMs = now;
    String vk = resolveVoice(p, "msg_ann_voice");
    AnnouncerEngine.announce(this, AnnouncerLocale.formatMessageAlert(vk, app.label, sender), vk, 0, p.getInt("msg_ann_channel", 0));
  }

  @Override public void onNotificationRemoved(StatusBarNotification sbn) {
    if (sbn != null && activeKey.equals(sbn.getKey())) stopRinging();
  }

  @Override public void onDestroy() { stopRinging(); super.onDestroy(); }
}
