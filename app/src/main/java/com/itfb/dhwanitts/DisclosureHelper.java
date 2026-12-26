package com.itfb.dhwanitts;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.widget.*;
import androidx.core.view.ViewCompat;

public class DisclosureHelper {
  public static void show(Context ctx, String title, String msg, String yesTxt, Runnable onYes) {
    ScrollView sv = new ScrollView(ctx);
    LinearLayout b = new LinearLayout(ctx);
    b.setOrientation(LinearLayout.VERTICAL); b.setPadding(48, 32, 48, 16);
    TextView t = new TextView(ctx);
    t.setText(title); t.setTextSize(18f); t.setTypeface(null, Typeface.BOLD);
    t.setPadding(0, 0, 0, 16); ViewCompat.setAccessibilityHeading(t, true);
    TextView m = new TextView(ctx);
    m.setText(msg); m.setTextSize(15f); m.setLineSpacing(4f, 1.15f);
    b.addView(t); b.addView(m); sv.addView(b);
    new AlertDialog.Builder(ctx).setView(sv)
      .setPositiveButton(yesTxt, (d, w) -> { if (onYes != null) onYes.run(); })
      .setNegativeButton("No", null).show();
  }

  public static void openBatterySettings(Context ctx) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
    PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
    if (pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName())) {
      Toast.makeText(ctx, "Background running is already allowed!", Toast.LENGTH_SHORT).show(); return;
    }
    show(ctx, "Background Battery Setting",
      "Allow DhwaniTTS to stay active so Time and Battery Announcers work on time. No personal data is collected.\n\nOpen Battery Optimization settings?",
      "Yes, Open Settings", () -> {
        try { ctx.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
        catch (Exception e) { ctx.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.getPackageName()))); }
      });
  }

  public static void openNotificationAccess(Context ctx) { openCallNotificationAccess(ctx); }

  public static void openCallNotificationAccess(Context ctx) {
    if (CallNotificationListener.isEnabled(ctx)) {
      Toast.makeText(ctx, "Notification Access is already enabled!", Toast.LENGTH_SHORT).show(); return;
    }
    show(ctx, "Notification Access for Smart Announcers",
      "DhwaniTTS uses Notification Access strictly offline on your device for accessibility:\n"
      + "• Call Announcer: speaks incoming caller name or number for your selected apps.\n"
      + "• Message Announcer: speaks only the sender name and app name (never reads private message text).\n"
      + "• OTP Announcer: reads incoming OTP digits slowly so visually impaired users can enter them easily.\n\n"
      + "No OTPs, calls, or messages are saved, logged, or shared.\n\n"
      + "Android 13+: If blocked, open App Info, tap the 3-dots menu, and tap Allow restricted settings.\n\n"
      + "Open Notification Access settings?",
      "Yes, Open Settings", () -> {
        try { ctx.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); }
        catch (Exception e) { Toast.makeText(ctx, "Cannot open Notification Access settings", Toast.LENGTH_SHORT).show(); }
      });
  }
}
