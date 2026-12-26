package com.itfb.dhwanitts;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.view.Gravity;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.core.view.ViewCompat;

public class LegalDocHelper {
    public static final String BASE_URL = "https://parasyadav75963-eng.github.io/DhwaniTTS-Docs/";

    public static void openExternal(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(ctx, "Unable to open link", Toast.LENGTH_SHORT).show();
        }
    }

    public static void show(Context ctx, String title, String asset) {
        Dialog d = new Dialog(ctx, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.VERTICAL);
        r.setBackgroundColor(0xFF121212);

        LinearLayout b = new LinearLayout(ctx);
        b.setPadding(24, 16, 24, 12);
        b.setBackgroundColor(0xFF1F1F1F);
        b.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(ctx);
        t.setText(title);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(18f);
        t.setTypeface(null, Typeface.BOLD);
        ViewCompat.setAccessibilityHeading(t, true);
        b.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));

        Button c = new Button(ctx);
        c.setText("Close");
        c.setContentDescription("Close " + title);
        c.setOnClickListener(v -> d.dismiss());
        b.addView(c);
        r.addView(b);

        Button ob = new Button(ctx);
        ob.setText("Open in Browser");
        ob.setContentDescription("Open " + title + " in Browser");
        ob.setOnClickListener(v -> openExternal(ctx, BASE_URL + asset));
        r.addView(ob, new LinearLayout.LayoutParams(-1, -2));

        WebView w = new WebView(ctx);
        w.setBackgroundColor(0xFF121212);
        w.getSettings().setJavaScriptEnabled(false);
        w.getSettings().setAllowFileAccess(false);
        w.getSettings().setAllowContentAccess(false);
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
                String u = q.getUrl().toString();
                if (u.startsWith("http") || u.startsWith("mailto:")) { openExternal(ctx, u); return true; }
                return false;
            }
        });
        w.loadUrl("file:///android_asset/" + asset);
        r.addView(w, new LinearLayout.LayoutParams(-1, 0, 1f));
        d.setContentView(r);
        d.show();
    }
}
