package com.itfb.dhwanitts;

import android.content.Intent;
import android.net.Uri;
import android.app.Dialog;
import android.graphics.Typeface;
import android.os.Bundle;
import android.webkit.*;
import android.widget.LinearLayout;
import androidx.core.view.ViewCompat;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;

public class AboutActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_about);

        TextView tvDesc = findViewById(R.id.tv_about_description);
        String description = "Welcome to DhwaniTTS by Interested Technology for Blind (ITFB) – The Real Game-Changer for Visually Impaired Users!\n\n"
                + "DhwaniTTS is a high-performance, offline neural Text-to-Speech engine designed for crystal-clear multi-language synthesis, ultra-fast response with TalkBack, and smart Single, Dual, and Mix language switching.\n\n"
                + "At Interested Technology for Blind, we don't just talk tech — we make tech feelable. From screen reader tricks to mind-blowing Android hacks, from accessible gaming to smart tutorials and accessible software — this is the ultimate zone for blind users who want to explore their phones beyond limits.\n\n"
                + "Our community is not just content — it's confidence, clarity, and coolness rolled into one. Whether you're a beginner or a tech ninja with no sight, here you'll find tips, apps, reviews, and tools that truly speak your language — audio!\n\n"
                + "⚡ Real tricks. 💡 Real talk. 🎧 100% Voice-Accessible.\n"
                + "No confusion. No complications. Just pure usable tech — because here, blindness meets brilliance!";
        tvDesc.setText(description);

        findViewById(R.id.btn_join_groups).setOnClickListener(v -> {
            String message = "Hello Admin, I agree with all the rules created by you, and I would like to join your WhatsApp or Telegram group. Please add me.";
            openUrl("https://api.whatsapp.com/send?phone=916260503286&text=" + Uri.encode(message));
        });

        android.view.View ytBtn = findViewById(R.id.btn_youtube);
        if (ytBtn != null && ytBtn.getParent() instanceof android.view.ViewGroup) {
            android.view.ViewGroup vp = (android.view.ViewGroup) ytBtn.getParent();
            Button btnTut = new Button(this);
            btnTut.setText("Watch Official Tutorial");
            btnTut.setContentDescription("Watch Official DhwaniTTS Tutorial");
            btnTut.setOnClickListener(v -> openUrl("https://youtu.be/pt9vaF64-EY?si=fxSYcQs0OgGwDSHW"));
            vp.addView(btnTut, vp.indexOfChild(ytBtn));
        }
        findViewById(R.id.btn_youtube).setOnClickListener(v -> openUrl("https://www.youtube.com/@INTERESTEDTECHNOLOGYFORBLIND"));
        findViewById(R.id.btn_whatsapp_channel).setOnClickListener(v -> openUrl("https://whatsapp.com/channel/0029Va4fpB4GJP8PZEI26y1C"));
        findViewById(R.id.btn_telegram_channel).setOnClickListener(v -> openUrl("https://t.me/interestedtechnologyforblind"));
        findViewById(R.id.btn_facebook).setOnClickListener(v -> openUrl("https://facebook.com/Interestedtechnologyforblind"));
        findViewById(R.id.btn_instagram).setOnClickListener(v -> openUrl("https://instagram.com/interestedtechnologyforblind"));
        findViewById(R.id.btn_x_twitter).setOnClickListener(v -> openUrl("https://x.com/Interested131"));

        findViewById(R.id.btn_help_feedback).setOnClickListener(v -> {
            Intent emailIntent = new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:contact.i.t.f.b@gmail.com"));
            emailIntent.putExtra(Intent.EXTRA_SUBJECT, "DhwaniTTS Help & Feedback");
            try {
                startActivity(Intent.createChooser(emailIntent, "Send Email"));
            } catch (Exception e) {
                Toast.makeText(this, "No email app found", Toast.LENGTH_SHORT).show();
            }
        });
        ViewCompat.setAccessibilityHeading(findViewById(R.id.tv_legal_heading), true);
        findViewById(R.id.btn_privacy_policy).setOnClickListener(v -> showLegalDoc("Privacy Policy", "privacy-policy.html"));
        findViewById(R.id.btn_terms_of_use).setOnClickListener(v -> showLegalDoc("Terms of Use", "terms-of-use.html"));
        findViewById(R.id.btn_open_source_licenses).setOnClickListener(v -> showLegalDoc("Open-Source Licenses", "licenses.html"));
    }

    private void showLegalDoc(String title, String asset) {
        Dialog d = new Dialog(this, android.R.style.Theme_DeviceDefault_NoActionBar);
        LinearLayout r = new LinearLayout(this); r.setOrientation(1); r.setBackgroundColor(0xFF121212);
        LinearLayout b = new LinearLayout(this); b.setPadding(24, 16, 24, 16);
        b.setBackgroundColor(0xFF1F1F1F); b.setGravity(16);
        TextView t = new TextView(this); t.setText(title); t.setTextColor(-1); t.setTextSize(18f);
        t.setTypeface(null, Typeface.BOLD); ViewCompat.setAccessibilityHeading(t, true);
        b.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        Button c = new Button(this); c.setText("Close"); c.setContentDescription("Close " + title);
        c.setOnClickListener(v -> d.dismiss()); b.addView(c);
        WebView w = new WebView(this); w.setBackgroundColor(0xFF121212);
        w.getSettings().setJavaScriptEnabled(false);
        w.getSettings().setAllowFileAccess(false); w.getSettings().setAllowContentAccess(false);
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) {
                String u = q.getUrl().toString();
                if (u.startsWith("http") || u.startsWith("mailto:")) { openUrl(u); return true; }
                return false;
            }
        });
        w.loadUrl("file:///android_asset/" + asset);
        r.addView(b); r.addView(w, new LinearLayout.LayoutParams(-1, 0, 1f));
        d.setContentView(r); d.show();
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "Unable to open link", Toast.LENGTH_SHORT).show();
        }
    }
}
