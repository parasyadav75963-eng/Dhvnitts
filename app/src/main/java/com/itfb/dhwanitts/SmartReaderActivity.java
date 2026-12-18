package com.itfb.dhwanitts;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.media.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.speech.tts.*;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import java.io.File;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

public class SmartReaderActivity extends AppCompatActivity {
    private static final int REQ_FILE = 8101, REQ_IMG = 8102, REQ_CAM = 8103;
    private static final String[] NAV_LABELS = {"Line", "Paragraph", "Page"};

    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ttsReady = false, isPlaying = false;
    private AudioManager audioManager;
    private AudioFocusRequest focusReq;

    private String docId = null, docTitle = "Dhwani Smart Reader";
    private List<String> pages = new ArrayList<>();
    private List<String> lines = new ArrayList<>();
    private List<Integer> linePara = new ArrayList<>();
    private int curPage = 0, curLine = 0, navMode = 0;
    private float speed = 1.0f;
    private long sleepEndMs = 0L;
    private Uri camPhotoUri = null;

    private TextView tvTitle, tvMeta, tvLiveLine, tvPageText;
    private Button btnPlayPause, btnPrev, btnNext, btnNavMode;
    private LinearLayout quickLoadRow;
    private ScrollView textScroll;

    private final Runnable sleepTick = new Runnable() {
        @Override public void run() {
            if (sleepEndMs <= 0L) return;
            long rem = sleepEndMs - System.currentTimeMillis();
            if (rem <= 0L) {
                sleepEndMs = 0L;
                pauseReading("Sleep timer finished");
                Toast.makeText(SmartReaderActivity.this, "Sleep timer ended — Reading paused", Toast.LENGTH_LONG).show();
            } else {
                updateMeta();
                ui.postDelayed(this, 15000L);
            }
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            ui.post(() -> { if (isPlaying) pauseReading("Paused (Audio interrupted)"); });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getSupportActionBar() != null) getSupportActionBar().hide();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        speed = SmartReaderStore.getPlaybackSpeed(this);
        navMode = SmartReaderStore.getNavMode(this);

        buildUi();
        initTts();
        handleIncomingIntent(getIntent());
    }

    private Button makeBtn(String txt, String desc, float weight) {
        Button b = new Button(this);
        b.setText(txt); b.setAllCaps(false); b.setContentDescription(desc);
        b.setPadding(18, 22, 18, 22);
        LinearLayout.LayoutParams lp = weight > 0
            ? new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)
            : new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(6, 0, 6, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 20);

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        Button btnBack = makeBtn("Back", "Go back to Smart Reader Home", 0f);
        btnBack.setOnClickListener(v -> finish());
        tvTitle = new TextView(this);
        tvTitle.setText(docTitle); tvTitle.setTextSize(17.5f); tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setSingleLine(true); tvTitle.setEllipsize(TextUtils.TruncateAt.END);
        tvTitle.setPadding(14, 0, 14, 0);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ViewCompat.setAccessibilityHeading(tvTitle, true);
        Button btnMore = makeBtn("More", "More options", 0f);
        btnMore.setOnClickListener(v -> showMoreOptions());
        topBar.addView(btnBack); topBar.addView(tvTitle); topBar.addView(btnMore);
        root.addView(topBar);

        tvMeta = new TextView(this);
        tvMeta.setText("Ready • Open a file, scan OCR, or paste text");
        tvMeta.setTextSize(13.5f); tvMeta.setPadding(10, 10, 10, 10);
        root.addView(tvMeta);

        quickLoadRow = new LinearLayout(this);
        quickLoadRow.setOrientation(LinearLayout.HORIZONTAL);
        quickLoadRow.setPadding(0, 4, 0, 10);
        Button bFile = makeBtn("Open File", "Open PDF, TXT, DOCX, EPUB or Image", 1f);
        Button bCam = makeBtn("Camera OCR", "Scan page with camera", 1f);
        Button bPaste = makeBtn("Paste Text", "Paste or type text to read", 1f);
        bFile.setOnClickListener(v -> pickFile());
        bCam.setOnClickListener(v -> openCameraOcr());
        bPaste.setOnClickListener(v -> showPasteDialog());
        quickLoadRow.addView(bFile); quickLoadRow.addView(bCam); quickLoadRow.addView(bPaste);
        root.addView(quickLoadRow);

        LinearLayout ctrlRow = new LinearLayout(this);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setPadding(0, 8, 0, 8);
        btnPrev = makeBtn("Previous", "Previous item", 1f);
        btnPlayPause = makeBtn("Play", "Play or Pause reading", 1.3f);
        btnNext = makeBtn("Next", "Next item", 1f);
        btnPrev.setOnClickListener(v -> movePrev());
        btnPlayPause.setOnClickListener(v -> togglePlayPause());
        btnNext.setOnClickListener(v -> moveNext());
        ctrlRow.addView(btnPrev); ctrlRow.addView(btnPlayPause); ctrlRow.addView(btnNext);
        root.addView(ctrlRow);

        btnNavMode = makeBtn("Navigate By: " + NAV_LABELS[navMode], "Change previous and next navigation mode", 0f);
        btnNavMode.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        btnNavMode.setOnClickListener(v -> {
            navMode = (navMode + 1) % 3;
            SmartReaderStore.setNavMode(this, navMode);
            btnNavMode.setText("Navigate By: " + NAV_LABELS[navMode]);
            btnPrev.setContentDescription("Previous " + NAV_LABELS[navMode]);
            btnNext.setContentDescription("Next " + NAV_LABELS[navMode]);
        });
        root.addView(btnNavMode);

        TextView lblLive = new TextView(this);
        lblLive.setText("Now Reading"); lblLive.setTextSize(13f); lblLive.setTypeface(null, Typeface.BOLD);
        lblLive.setPadding(10, 14, 10, 4);
        ViewCompat.setAccessibilityHeading(lblLive, true);
        root.addView(lblLive);

        tvLiveLine = new TextView(this);
        tvLiveLine.setText("No document loaded yet.");
        tvLiveLine.setTextSize(16.5f); tvLiveLine.setTypeface(null, Typeface.BOLD);
        tvLiveLine.setPadding(18, 14, 18, 14);
        tvLiveLine.setBackgroundColor(Color.parseColor("#1A2196F3"));
        root.addView(tvLiveLine);

        textScroll = new ScrollView(this);
        textScroll.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        textScroll.setPadding(8, 12, 8, 8);
        tvPageText = new TextView(this);
        tvPageText.setTextSize(15.5f); tvPageText.setLineSpacing(6f, 1.15f);
        tvPageText.setPadding(10, 8, 10, 24);
        tvPageText.setTextIsSelectable(true);
        textScroll.addView(tvPageText);
        root.addView(textScroll);

        setContentView(root);
    }

    private void initTts() {
        tts = new TextToSpeech(getApplicationContext(), st -> ui.post(() -> {
            ttsReady = (st == TextToSpeech.SUCCESS);
            if (ttsReady) {
                tts.setSpeechRate(speed);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) {
                        ui.post(() -> { if (isPlaying) advanceAfterLine(); });
                    }
                    @Override public void onError(String id) {
                        ui.post(() -> pauseReading("Playback error"));
                    }
                });
            } else tvMeta.setText("DhwaniTTS engine unavailable");
        }), getPackageName());
    }

    private void requestFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setOnAudioFocusChangeListener(focusListener).build();
                audioManager.requestAudioFocus(focusReq);
            } else {
                audioManager.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Exception ignored) {}
    }

    private void abandonFocus() {
        if (audioManager == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && focusReq != null) audioManager.abandonAudioFocusRequest(focusReq);
            else audioManager.abandonAudioFocus(focusListener);
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("deprecation")
    private void handleIncomingIntent(Intent in) {
        if (in == null) return;
        String act = in.getAction();
        if (Intent.ACTION_SEND.equals(act)) {
            String mime = in.getType();
            Uri stream = in.getParcelableExtra(Intent.EXTRA_STREAM);
            if (stream != null) { startExtract(stream, mime); return; }
            String shared = in.getStringExtra(Intent.EXTRA_TEXT);
            if (shared != null && !shared.trim().isEmpty()) {
                List<String> pgs = SmartReaderExtractor.splitIntoPages(shared.trim(), 2400);
                SmartReaderStore.DocMeta m = SmartReaderStore.saveDocument(this, "Shared Text", "TEXT", pgs);
                loadDocument(m.id, m.title, pgs, 0, 0);
                return;
            }
        }
        String id = in.getStringExtra("doc_id");
        if (id != null && !id.isEmpty()) {
            SmartReaderStore.DocMeta m = SmartReaderStore.getDocMeta(this, id);
            List<String> pgs = SmartReaderStore.loadPages(this, id);
            if (!pgs.isEmpty()) {
                int p = in.getIntExtra("page_idx", m != null ? m.lastPage : 0);
                int l = in.getIntExtra("line_idx", m != null ? m.lastLine : 0);
                loadDocument(id, m != null ? m.title : "Document", pgs, p, l);
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (docId != null) SmartReaderStore.updateProgress(this, docId, curPage, curLine);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacks(sleepTick);
        SmartReaderSoundFx.stopScanningLoop();
        abandonFocus();
        isPlaying = false;
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) {} }
    }

    private void loadDocument(String id, String title, List<String> pgs, int pIdx, int lIdx) {
        pauseReading(null);
        docId = id;
        docTitle = (title == null || title.isEmpty()) ? "Document" : title;
        pages = new ArrayList<>(pgs);
        tvTitle.setText(docTitle);
        curPage = Math.max(0, Math.min(pIdx, Math.max(0, pages.size() - 1)));
        parseCurrentPage();
        curLine = Math.max(0, Math.min(lIdx, Math.max(0, lines.size() - 1)));
        renderCurrentState();
        if (docId != null) SmartReaderStore.updateProgress(this, docId, curPage, curLine);
    }

    private void parseCurrentPage() {
        lines.clear();
        linePara.clear();
        if (pages.isEmpty() || curPage < 0 || curPage >= pages.size()) return;
        String text = pages.get(curPage);
        String[] paras = text.replace("\r\n", "\n").split("\n+");
        int pIdx = 0;
        for (String p : paras) {
            String trimmed = p.trim();
            if (trimmed.isEmpty()) continue;
            for (String s : trimmed.split("(?<=[.!?।])\\s+")) {
                String st = s.trim();
                if (!st.isEmpty()) { lines.add(st); linePara.add(pIdx); }
            }
            pIdx++;
        }
        if (lines.isEmpty()) { lines.add(text.trim()); linePara.add(0); }
    }

    private void renderCurrentState() {
        updateMeta();
        if (lines.isEmpty()) {
            tvLiveLine.setText("No document loaded yet.");
            tvPageText.setText("");
            return;
        }
        curLine = Math.max(0, Math.min(curLine, lines.size() - 1));
        tvLiveLine.setText(lines.get(curLine));

        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int prevPara = -1;
        for (int i = 0; i < lines.size(); i++) {
            int p = linePara.get(i);
            if (i > 0) ssb.append(p != prevPara ? "\n\n" : " ");
            int start = ssb.length();
            ssb.append(lines.get(i));
            int end = ssb.length();
            if (i == curLine) {
                ssb.setSpan(new BackgroundColorSpan(Color.parseColor("#55FFEB3B")), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            prevPara = p;
        }
        tvPageText.setText(ssb);
    }

    private void updateMeta() {
        if (pages.isEmpty()) {
            tvMeta.setText("Ready • Open a file, scan OCR, or paste text");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Page ").append(curPage + 1).append("/").append(pages.size())
          .append(" • Line ").append(curLine + 1).append("/").append(Math.max(1, lines.size()))
          .append(" • ").append(String.format(Locale.US, "%.2gx", speed));
        if (sleepEndMs > System.currentTimeMillis()) {
            long min = Math.max(1, (sleepEndMs - System.currentTimeMillis() + 59999L) / 60000L);
            sb.append(" • Sleep: ").append(min).append("m");
        }
        tvMeta.setText(sb.toString());
    }

    private void togglePlayPause() {
        if (pages.isEmpty() || lines.isEmpty()) {
            Toast.makeText(this, "Open a file, scan OCR, or paste text first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ttsReady || tts == null) {
            Toast.makeText(this, "Initializing DhwaniTTS...", Toast.LENGTH_SHORT).show();
            return;
        }
        if (isPlaying) pauseReading("Paused");
        else {
            isPlaying = true;
            btnPlayPause.setText("Pause");
            btnPlayPause.setContentDescription("Pause reading");
            requestFocus();
            speakCurrentLine();
        }
    }

    private void pauseReading(String statusMsg) {
        isPlaying = false;
        if (tts != null) try { tts.stop(); } catch (Exception ignored) {}
        abandonFocus();
        if (btnPlayPause != null) {
            btnPlayPause.setText("Play");
            btnPlayPause.setContentDescription("Play reading");
        }
        if (docId != null) SmartReaderStore.updateProgress(this, docId, curPage, curLine);
        if (statusMsg != null && tvMeta != null) tvMeta.setText(statusMsg);
    }

    private void speakCurrentLine() {
        if (!isPlaying || !ttsReady || tts == null || lines.isEmpty()) return;
        curLine = Math.max(0, Math.min(curLine, lines.size() - 1));
        renderCurrentState();
        if (docId != null) SmartReaderStore.updateProgress(this, docId, curPage, curLine);
        tts.setSpeechRate(speed);
        tts.speak(lines.get(curLine), TextToSpeech.QUEUE_FLUSH, null, "sr_" + curPage + "_" + curLine);
    }

    private void advanceAfterLine() {
        if (curLine + 1 < lines.size()) {
            curLine++;
            speakCurrentLine();
        } else if (curPage + 1 < pages.size()) {
            goToPage(curPage + 1, 0, true, true);
        } else {
            pauseReading("Finished reading document");
            Toast.makeText(this, "Finished reading", Toast.LENGTH_SHORT).show();
        }
    }

    private void goToPage(int newPage, int newLine, boolean playSound, boolean autoPlay) {
        if (pages.isEmpty()) return;
        int clamped = Math.max(0, Math.min(newPage, pages.size() - 1));
        boolean changed = (clamped != curPage);
        curPage = clamped;
        parseCurrentPage();
        curLine = (newLine < 0) ? Math.max(0, lines.size() - 1) : Math.max(0, Math.min(newLine, Math.max(0, lines.size() - 1)));
        if (changed && playSound) SmartReaderSoundFx.playPageTurn(this);
        renderCurrentState();
        textScroll.scrollTo(0, 0);
        if (docId != null) SmartReaderStore.updateProgress(this, docId, curPage, curLine);
        if (autoPlay && isPlaying) speakCurrentLine();
    }

    private void movePrev() {
        if (pages.isEmpty() || lines.isEmpty()) return;
        boolean was = isPlaying;
        if (navMode == 2) {
            if (curPage > 0) goToPage(curPage - 1, 0, true, was);
            else { curLine = 0; renderCurrentState(); if (was) speakCurrentLine(); }
        } else if (navMode == 1) {
            int cp = linePara.get(curLine);
            int first = curLine;
            while (first > 0 && linePara.get(first - 1) == cp) first--;
            if (curLine > first) curLine = first;
            else if (first > 0) {
                int pp = linePara.get(first - 1);
                int f2 = first - 1;
                while (f2 > 0 && linePara.get(f2 - 1) == pp) f2--;
                curLine = f2;
            } else if (curPage > 0) { goToPage(curPage - 1, -1, true, was); return; }
            renderCurrentState(); if (was) speakCurrentLine();
        } else {
            if (curLine > 0) { curLine--; renderCurrentState(); if (was) speakCurrentLine(); }
            else if (curPage > 0) goToPage(curPage - 1, -1, true, was);
        }
    }

    private void moveNext() {
        if (pages.isEmpty() || lines.isEmpty()) return;
        boolean was = isPlaying;
        if (navMode == 2) {
            if (curPage + 1 < pages.size()) goToPage(curPage + 1, 0, true, was);
        } else if (navMode == 1) {
            int cp = linePara.get(curLine), nxt = curLine + 1;
            while (nxt < lines.size() && linePara.get(nxt) == cp) nxt++;
            if (nxt < lines.size()) { curLine = nxt; renderCurrentState(); if (was) speakCurrentLine(); }
            else if (curPage + 1 < pages.size()) goToPage(curPage + 1, 0, true, was);
        } else {
            if (curLine + 1 < lines.size()) { curLine++; renderCurrentState(); if (was) speakCurrentLine(); }
            else if (curPage + 1 < pages.size()) goToPage(curPage + 1, 0, true, was);
        }
    }

    @SuppressWarnings("deprecation")
    private void pickFile() {
        try {
            Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            in.addCategory(Intent.CATEGORY_OPENABLE);
            in.setType("*/*");
            in.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/pdf", "image/*", "text/plain", "text/html",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/epub+zip"
            });
            startActivityForResult(in, REQ_FILE);
        } catch (Exception e) { Toast.makeText(this, "File picker unavailable", Toast.LENGTH_SHORT).show(); }
    }

    @SuppressWarnings("deprecation")
    private void pickImage() {
        try {
            Intent in = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            in.addCategory(Intent.CATEGORY_OPENABLE);
            in.setType("image/*");
            startActivityForResult(in, REQ_IMG);
        } catch (Exception e) { Toast.makeText(this, "Gallery unavailable", Toast.LENGTH_SHORT).show(); }
    }

    @SuppressWarnings("deprecation")
    private void openCameraOcr() {
        try {
            File f = new File(getCacheDir(), "ocr_cam_" + System.currentTimeMillis() + ".jpg");
            camPhotoUri = ReaderFileProvider.getUriForFile(this, getPackageName() + ".readerprovider", f);
            Intent in = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            in.putExtra(MediaStore.EXTRA_OUTPUT, camPhotoUri);
            in.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(in, REQ_CAM);
        } catch (Exception e) { Toast.makeText(this, "Camera unavailable", Toast.LENGTH_SHORT).show(); }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int req, int res, @Nullable Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) return;
        if (req == REQ_CAM && camPhotoUri != null) {
            startExtract(camPhotoUri, "image/jpeg");
        } else if ((req == REQ_FILE || req == REQ_IMG) && data != null && data.getData() != null) {
            startExtract(data.getData(), req == REQ_IMG ? "image/*" : null);
        }
    }

    private void startExtract(Uri uri, String mimeHint) {
        pauseReading("Scanning...");
        AtomicBoolean cancel = new AtomicBoolean(false);
        TextView tv = new TextView(this);
        tv.setText("Preparing file...");
        tv.setPadding(48, 32, 48, 24);
        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle("Dhwani Smart Reader")
            .setView(tv)
            .setCancelable(false)
            .setNegativeButton("Cancel", (d, w) -> { cancel.set(true); SmartReaderSoundFx.stopScanningLoop(); })
            .create();
        dlg.show();

        SmartReaderExtractor.extractUri(this, uri, mimeHint, cancel, new SmartReaderExtractor.Callback() {
            @Override public void onProgress(String status) { tv.setText(status); }
            @Override public void onSuccess(String title, String sourceType, List<String> extracted) {
                try { dlg.dismiss(); } catch (Exception ignored) {}
                SmartReaderStore.DocMeta m = SmartReaderStore.saveDocument(SmartReaderActivity.this, title, sourceType, extracted);
                loadDocument(m.id, m.title, extracted, 0, 0);
                Toast.makeText(SmartReaderActivity.this, "Ready: " + extracted.size() + " page(s)", Toast.LENGTH_SHORT).show();
            }
            @Override public void onError(String message) {
                try { dlg.dismiss(); } catch (Exception ignored) {}
                Toast.makeText(SmartReaderActivity.this, message, Toast.LENGTH_LONG).show();
                updateMeta();
            }
        });
    }

    private String getFullDocText() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            if (i > 0) sb.append("\n\n");
            sb.append(pages.get(i));
        }
        return sb.toString().trim();
    }

    private String getCurrentParagraphText() {
        if (lines.isEmpty() || curLine < 0 || curLine >= lines.size()) return "";
        int p = linePara.get(curLine);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (linePara.get(i) == p) {
                if (sb.length() > 0) sb.append(" ");
                sb.append(lines.get(i));
            }
        }
        return sb.toString();
    }

    private void showPasteDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(36, 20, 36, 12);
        EditText etTitle = new EditText(this);
        etTitle.setHint("Title (Optional)");
        etTitle.setSingleLine(true);
        EditText etBody = new EditText(this);
        etBody.setHint("Paste or type text here...");
        etBody.setMinLines(5); etBody.setMaxLines(8);
        etBody.setGravity(Gravity.TOP | Gravity.START);
        Button bClip = new Button(this);
        bClip.setText("Paste from Clipboard"); bClip.setAllCaps(false);
        bClip.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip().getItemCount() > 0) {
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
                if (cs != null) etBody.setText(cs.toString());
            }
        });
        box.addView(etTitle); box.addView(bClip); box.addView(etBody);
        new AlertDialog.Builder(this).setTitle("Paste or Type Text").setView(box)
            .setPositiveButton("Load", (d, w) -> {
                String body = etBody.getText().toString().trim();
                if (body.isEmpty()) { Toast.makeText(this, "Text is empty", Toast.LENGTH_SHORT).show(); return; }
                String t = etTitle.getText().toString().trim();
                if (t.isEmpty()) t = body.length() > 28 ? body.substring(0, 28) + "..." : body;
                List<String> pgs = SmartReaderExtractor.splitIntoPages(body, 2400);
                SmartReaderStore.DocMeta m = SmartReaderStore.saveDocument(this, t, "TEXT", pgs);
                loadDocument(m.id, m.title, pgs, 0, 0);
            }).setNegativeButton("Cancel", null).show();
    }

    private void showMoreOptions() {
        String[] ocrNames = {"Auto (Hindi + English)", "English Only", "Hindi Only"};
        int om = Math.max(0, Math.min(2, SmartReaderStore.getOcrMode(this)));
        boolean sfx = SmartReaderSoundFx.isPageSoundEnabled(this);
        String[] opts = {
            "Add Bookmark (Line / Paragraph / Page)",
            "Saved Bookmarks",
            "Playback Speed (" + String.format(Locale.US, "%.2gx", speed) + ")",
            "Sleep Timer (Up to 90 min)",
            "Share (Text, TXT, PDF, PNG, DOCX, HTML, WAV)",
            "Export to Downloads",
            "Search in Text",
            "Go to Page",
            "Scan Image from Gallery (OCR)",
            "OCR Language: " + ocrNames[om],
            "Page Turn Sound: " + (sfx ? "ON" : "OFF"),
            "Cancel Reading"
        };
        new AlertDialog.Builder(this).setTitle("More Options")
            .setItems(opts, (d, w) -> {
                if (w == 0) showAddBookmarkDialog();
                else if (w == 1) showDocBookmarksDialog();
                else if (w == 2) showSpeedDialog();
                else if (w == 3) showSleepTimerDialog();
                else if (w == 4) SmartReaderExporter.showShareDialog(this, docTitle, getFullDocText());
                else if (w == 5) SmartReaderExporter.showExportDialog(this, docTitle, getFullDocText());
                else if (w == 6) showSearchDialog();
                else if (w == 7) showGoToPageDialog();
                else if (w == 8) pickImage();
                else if (w == 9) showOcrModeDialog();
                else if (w == 10) {
                    SmartReaderSoundFx.setPageSoundEnabled(this, !sfx);
                    Toast.makeText(this, "Page Turn Sound " + (!sfx ? "ON" : "OFF"), Toast.LENGTH_SHORT).show();
                } else if (w == 11) cancelReading();
            }).setNegativeButton("Close", null).show();
    }

    private void showAddBookmarkDialog() {
        if (docId == null || pages.isEmpty() || lines.isEmpty()) {
            Toast.makeText(this, "Load a document first", Toast.LENGTH_SHORT).show(); return;
        }
        String[] types = {"Bookmark Current Line", "Bookmark Current Paragraph", "Bookmark Current Page"};
        new AlertDialog.Builder(this).setTitle("Add Bookmark")
            .setItems(types, (d, w) -> {
                if (w == 0) SmartReaderStore.addBookmark(this, docId, docTitle, "LINE", curPage, curLine, lines.get(curLine));
                else if (w == 1) SmartReaderStore.addBookmark(this, docId, docTitle, "PARAGRAPH", curPage, curLine, getCurrentParagraphText());
                else SmartReaderStore.addBookmark(this, docId, docTitle, "PAGE", curPage, 0, pages.get(curPage));
                Toast.makeText(this, "Bookmark saved!", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }

    private void showDocBookmarksDialog() {
        List<SmartReaderStore.Bookmark> list = SmartReaderStore.getBookmarksForDoc(this, docId);
        if (list.isEmpty()) { Toast.makeText(this, "No bookmarks for this document", Toast.LENGTH_SHORT).show(); return; }
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            SmartReaderStore.Bookmark b = list.get(i);
            labels[i] = "[" + b.type + " • Page " + (b.pageIdx + 1) + "] " + b.snippet;
        }
        new AlertDialog.Builder(this).setTitle("Saved Bookmarks")
            .setItems(labels, (d, w) -> {
                SmartReaderStore.Bookmark b = list.get(w);
                goToPage(b.pageIdx, b.lineIdx, false, isPlaying);
            }).setNegativeButton("Close", null).show();
    }

    private void showSpeedDialog() {
        final float[] vals = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f, 2.5f, 3.0f};
        String[] lbls = {"0.5x", "0.75x", "1.0x (Normal)", "1.25x", "1.5x", "1.75x", "2.0x", "2.5x", "3.0x"};
        int sel = 2;
        for (int i = 0; i < vals.length; i++) if (Math.abs(vals[i] - speed) < 0.08f) sel = i;
        new AlertDialog.Builder(this).setTitle("Playback Speed")
            .setSingleChoiceItems(lbls, sel, (d, w) -> {
                speed = vals[w];
                SmartReaderStore.setPlaybackSpeed(this, speed);
                if (tts != null) tts.setSpeechRate(speed);
                updateMeta();
                d.dismiss();
                if (isPlaying) speakCurrentLine();
            }).setNegativeButton("Cancel", null).show();
    }

    private void showSleepTimerDialog() {
        final int[] mins = {0, 5, 10, 15, 30, 45, 60, 75, 90};
        String[] lbls = {"Off", "5 minutes", "10 minutes", "15 minutes", "30 minutes", "45 minutes", "60 minutes", "75 minutes", "90 minutes"};
        new AlertDialog.Builder(this).setTitle("Sleep Timer")
            .setItems(lbls, (d, w) -> {
                ui.removeCallbacks(sleepTick);
                if (mins[w] == 0) {
                    sleepEndMs = 0L;
                    Toast.makeText(this, "Sleep timer turned off", Toast.LENGTH_SHORT).show();
                } else {
                    sleepEndMs = System.currentTimeMillis() + mins[w] * 60000L;
                    ui.postDelayed(sleepTick, 15000L);
                    Toast.makeText(this, "Sleep timer set for " + mins[w] + " min", Toast.LENGTH_SHORT).show();
                }
                updateMeta();
            }).setNegativeButton("Cancel", null).show();
    }

    private void showSearchDialog() {
        if (pages.isEmpty()) { Toast.makeText(this, "Load a document first", Toast.LENGTH_SHORT).show(); return; }
        EditText et = new EditText(this);
        et.setHint("Enter word or phrase..."); et.setSingleLine(true);
        new AlertDialog.Builder(this).setTitle("Search in Text").setView(et)
            .setPositiveButton("Find", (d, w) -> {
                String q = et.getText().toString().trim().toLowerCase(Locale.ROOT);
                if (q.isEmpty()) return;
                for (int p = curPage; p < pages.size() + curPage; p++) {
                    int pi = p % pages.size();
                    if (pages.get(pi).toLowerCase(Locale.ROOT).contains(q)) {
                        goToPage(pi, 0, pi != curPage, false);
                        for (int li = 0; li < lines.size(); li++) {
                            if (lines.get(li).toLowerCase(Locale.ROOT).contains(q)) {
                                curLine = li; renderCurrentState();
                                Toast.makeText(this, "Found on Page " + (pi + 1) + ", Line " + (li + 1), Toast.LENGTH_SHORT).show();
                                return;
                            }
                        }
                        return;
                    }
                }
                Toast.makeText(this, "Text not found", Toast.LENGTH_SHORT).show();
            }).setNegativeButton("Cancel", null).show();
    }

    private void showGoToPageDialog() {
        if (pages.size() <= 1) { Toast.makeText(this, "Only 1 page in document", Toast.LENGTH_SHORT).show(); return; }
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_NUMBER);
        et.setHint("1 to " + pages.size());
        new AlertDialog.Builder(this).setTitle("Go to Page (1 - " + pages.size() + ")").setView(et)
            .setPositiveButton("Go", (d, w) -> {
                try {
                    int num = Integer.parseInt(et.getText().toString().trim());
                    if (num >= 1 && num <= pages.size()) goToPage(num - 1, 0, true, isPlaying);
                    else Toast.makeText(this, "Enter 1 to " + pages.size(), Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) {}
            }).setNegativeButton("Cancel", null).show();
    }

    private void showOcrModeDialog() {
        String[] modes = {"Auto (Hindi + English)", "English Only (Latin)", "Hindi Only (Devanagari)"};
        new AlertDialog.Builder(this).setTitle("OCR Language Mode")
            .setSingleChoiceItems(modes, SmartReaderStore.getOcrMode(this), (d, w) -> {
                SmartReaderStore.setOcrMode(this, w);
                Toast.makeText(this, "OCR Mode: " + modes[w], Toast.LENGTH_SHORT).show();
                d.dismiss();
            }).setNegativeButton("Cancel", null).show();
    }

    private void cancelReading() {
        ui.removeCallbacks(sleepTick);
        sleepEndMs = 0L;
        SmartReaderSoundFx.stopScanningLoop();
        pauseReading(null);
        docId = null; docTitle = "Dhwani Smart Reader";
        pages.clear(); lines.clear(); linePara.clear();
        curPage = 0; curLine = 0;
        tvTitle.setText(docTitle);
        renderCurrentState();
        Toast.makeText(this, "Reading cancelled", Toast.LENGTH_SHORT).show();
    }
}
