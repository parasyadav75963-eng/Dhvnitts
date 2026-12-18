package com.itfb.dhwanitts;

import android.content.Context;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.Html;
import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.*;
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;
import java.util.zip.*;

public class SmartReaderExtractor {
    public interface Callback {
        void onProgress(String status);
        void onSuccess(String title, String sourceType, List<String> pages);
        void onError(String message);
    }

    private static final Pattern DEV_PAT = Pattern.compile("[\\u0900-\\u097F]");

    public static String getDisplayName(Context ctx, Uri uri) {
        if (uri == null) return "Document";
        try (Cursor c = ctx.getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String n = c.getString(idx);
                    if (n != null && !n.trim().isEmpty()) return n.trim();
                }
            }
        } catch (Exception ignored) {}
        String seg = uri.getLastPathSegment();
        if (seg != null && !seg.trim().isEmpty()) {
            int s = seg.lastIndexOf('/');
            return s >= 0 ? seg.substring(s + 1) : seg;
        }
        return "Document";
    }

    public static List<String> splitIntoPages(String text, int maxChars) {
        List<String> pages = new ArrayList<>();
        if (text == null) return pages;
        String clean = text.replace("\r\n", "\n").replace("\r", "\n").trim();
        if (clean.isEmpty()) return pages;
        String[] paras = clean.split("\n+");
        StringBuilder cur = new StringBuilder();
        for (String p : paras) {
            String t = p.trim();
            if (t.isEmpty()) continue;
            if (cur.length() > 0 && cur.length() + t.length() + 2 > maxChars) {
                pages.add(cur.toString().trim());
                cur.setLength(0);
            }
            if (t.length() > maxChars) {
                int pos = 0;
                while (pos < t.length()) {
                    int end = Math.min(t.length(), pos + maxChars);
                    if (end < t.length()) {
                        int sp = t.lastIndexOf(' ', end);
                        if (sp > pos + maxChars / 2) end = sp;
                    }
                    pages.add(t.substring(pos, end).trim());
                    pos = end;
                }
            } else {
                if (cur.length() > 0) cur.append("\n\n");
                cur.append(t);
            }
        }
        if (cur.length() > 0) pages.add(cur.toString().trim());
        return pages;
    }

    private static String runOcr(Bitmap bmp, int mode, TextRecognizer devRec, TextRecognizer latRec) throws Exception {
        InputImage img = InputImage.fromBitmap(bmp, 0);
        if (mode == 1) {
            Text r = Tasks.await(latRec.process(img));
            return r != null ? r.getText().trim() : "";
        }
        if (mode == 2) {
            Text r = Tasks.await(devRec.process(img));
            return r != null ? r.getText().trim() : "";
        }
        Text devRes = Tasks.await(devRec.process(img));
        String dt = devRes != null ? devRes.getText().trim() : "";
        if (!dt.isEmpty() && DEV_PAT.matcher(dt).find()) return dt;
        Text latRes = Tasks.await(latRec.process(img));
        String lt = latRes != null ? latRes.getText().trim() : "";
        return lt.length() >= dt.length() ? lt : dt;
    }

    private static Bitmap decodeScaledBitmap(Context ctx, Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, o);
        }
        int maxDim = Math.max(o.outWidth, o.outHeight);
        int sample = 1;
        while (maxDim / sample > 2048) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(is, null, o2);
        }
    }

    private static String readAllUtf8(InputStream is) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        return bos.toString("UTF-8");
    }

    private static String htmlToPlain(String html) {
        if (html == null) return "";
        String cleaned = html.replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ");
        return Html.fromHtml(cleaned, Html.FROM_HTML_MODE_LEGACY).toString().trim();
    }

    private static String unescapeXml(String s) {
        return s.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'");
    }

    private static List<String> readDocx(Context ctx, Uri uri) throws Exception {
        String xml = "";
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                if ("word/document.xml".equalsIgnoreCase(ze.getName())) {
                    xml = readAllUtf8(zis);
                    break;
                }
            }
        }
        String text = xml.replaceAll("(?i)</w:p>", "\n")
                .replaceAll("(?i)<w:tab[^>]*/>", " ")
                .replaceAll("(?i)<w:br[^>]*/>", "\n")
                .replaceAll("<[^>]+>", "");
        return splitIntoPages(unescapeXml(text), 2400);
    }

    private static List<String> readEpub(Context ctx, Uri uri) throws Exception {
        TreeMap<String, String> chapters = new TreeMap<>();
        try (InputStream is = ctx.getContentResolver().openInputStream(uri);
             ZipInputStream zis = new ZipInputStream(is)) {
            ZipEntry ze;
            while ((ze = zis.getNextEntry()) != null) {
                String n = ze.getName().toLowerCase(Locale.ROOT);
                if (!ze.isDirectory() && (n.endsWith(".xhtml") || n.endsWith(".html") || n.endsWith(".htm"))) {
                    String plain = htmlToPlain(readAllUtf8(zis));
                    if (!plain.isEmpty()) chapters.put(ze.getName(), plain);
                }
            }
        }
        List<String> pages = new ArrayList<>();
        for (String ch : chapters.values()) pages.addAll(splitIntoPages(ch, 2400));
        return pages;
    }

    public static void extractUri(Context ctx, Uri uri, String mimeHint, AtomicBoolean cancel, Callback cb) {
        final Context appCtx = ctx.getApplicationContext();
        final Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            PowerManager.WakeLock wl = null;
            TextRecognizer devRec = null, latRec = null;
            boolean usedOcr = false;
            try {
                String name = getDisplayName(appCtx, uri);
                String lower = name.toLowerCase(Locale.ROOT);
                String mime = mimeHint;
                if (mime == null || mime.isEmpty() || "*/*".equals(mime)) {
                    try { mime = appCtx.getContentResolver().getType(uri); } catch (Exception ignored) {}
                }
                if (mime == null) mime = "";
                mime = mime.toLowerCase(Locale.ROOT);

                boolean isPdf = mime.contains("pdf") || lower.endsWith(".pdf");
                boolean isImg = mime.startsWith("image/") || lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                        || lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".bmp");
                boolean isDocx = lower.endsWith(".docx") || mime.contains("wordprocessingml");
                boolean isEpub = lower.endsWith(".epub") || mime.contains("epub");
                boolean isHtml = lower.endsWith(".html") || lower.endsWith(".htm") || mime.contains("html");

                int ocrMode = SmartReaderStore.getOcrMode(appCtx);
                List<String> pages = new ArrayList<>();
                String srcType = "TEXT";

                if (isPdf || isImg) {
                    usedOcr = true;
                    try {
                        PowerManager pm = (PowerManager) appCtx.getSystemService(Context.POWER_SERVICE);
                        if (pm != null) {
                            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DhwaniTTS:ReaderOCR");
                            wl.acquire(15 * 60 * 1000L);
                        }
                    } catch (Exception ignored) {}

                    SmartReaderSoundFx.startScanningLoop();
                    devRec = TextRecognition.getClient(new DevanagariTextRecognizerOptions.Builder().build());
                    latRec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

                    if (isPdf) {
                        srcType = "PDF";
                        try (ParcelFileDescriptor pfd = appCtx.getContentResolver().openFileDescriptor(uri, "r")) {
                            if (pfd == null) throw new IOException("Cannot open PDF file");
                            try (PdfRenderer pr = new PdfRenderer(pfd)) {
                                int total = pr.getPageCount();
                                for (int i = 0; i < total; i++) {
                                    if (cancel != null && cancel.get()) break;
                                    final int pNum = i + 1;
                                    ui.post(() -> cb.onProgress("Scanning PDF page " + pNum + " of " + total + "..."));
                                    PdfRenderer.Page pg = pr.openPage(i);
                                    int w = pg.getWidth(), h = pg.getHeight();
                                    float sc = Math.min(2.0f, 1600f / Math.max(1, Math.max(w, h)));
                                    int bw = Math.max(1, Math.round(w * sc));
                                    int bh = Math.max(1, Math.round(h * sc));
                                    Bitmap bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                                    Canvas cv = new Canvas(bmp);
                                    cv.drawColor(Color.WHITE);
                                    pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                                    pg.close();
                                    String txt = runOcr(bmp, ocrMode, devRec, latRec);
                                    bmp.recycle();
                                    pages.add(txt.isEmpty() ? "(No readable text on page " + pNum + ")" : txt);
                                }
                            }
                        }
                    } else {
                        srcType = "IMAGE";
                        ui.post(() -> cb.onProgress("Scanning image text (Hindi & English OCR)..."));
                        Bitmap bmp = decodeScaledBitmap(appCtx, uri);
                        if (bmp == null) throw new IOException("Cannot decode image");
                        String txt = runOcr(bmp, ocrMode, devRec, latRec);
                        bmp.recycle();
                        if (!txt.isEmpty()) pages.add(txt);
                    }
                } else if (isDocx) {
                    srcType = "DOCX";
                    ui.post(() -> cb.onProgress("Reading DOCX document..."));
                    pages = readDocx(appCtx, uri);
                } else if (isEpub) {
                    srcType = "EPUB";
                    ui.post(() -> cb.onProgress("Reading EPUB book..."));
                    pages = readEpub(appCtx, uri);
                } else if (isHtml) {
                    srcType = "HTML";
                    ui.post(() -> cb.onProgress("Reading HTML document..."));
                    try (InputStream is = appCtx.getContentResolver().openInputStream(uri)) {
                        pages = splitIntoPages(htmlToPlain(readAllUtf8(is)), 2400);
                    }
                } else {
                    srcType = "TXT";
                    ui.post(() -> cb.onProgress("Loading text file..."));
                    try (InputStream is = appCtx.getContentResolver().openInputStream(uri)) {
                        pages = splitIntoPages(readAllUtf8(is), 2400);
                    }
                }

                if (cancel != null && cancel.get()) {
                    SmartReaderSoundFx.stopScanningLoop();
                    ui.post(() -> cb.onError("Scan cancelled"));
                    return;
                }
                if (pages.isEmpty()) {
                    SmartReaderSoundFx.stopScanningLoop();
                    ui.post(() -> cb.onError("No readable text found in this file."));
                    return;
                }
                if (usedOcr) SmartReaderSoundFx.playScanComplete();
                final String fName = name, fType = srcType;
                final List<String> fPages = pages;
                ui.post(() -> cb.onSuccess(fName, fType, fPages));
            } catch (Exception e) {
                SmartReaderSoundFx.stopScanningLoop();
                final String msg = e.getMessage() != null ? e.getMessage() : "Failed to read file";
                ui.post(() -> cb.onError(msg));
            } finally {
                if (devRec != null) try { devRec.close(); } catch (Exception ignored) {}
                if (latRec != null) try { latRec.close(); } catch (Exception ignored) {}
                if (wl != null && wl.isHeld()) try { wl.release(); } catch (Exception ignored) {}
            }
        }, "SmartReaderExtract").start();
    }
}
