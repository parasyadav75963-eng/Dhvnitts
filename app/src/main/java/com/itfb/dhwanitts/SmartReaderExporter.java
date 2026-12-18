package com.itfb.dhwanitts;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.speech.tts.*;
import android.text.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.*;

public class SmartReaderExporter {

    private static String safeFileName(String title) {
        String s = (title == null || title.trim().isEmpty()) ? "DhwaniDocument" : title.trim();
        s = s.replaceAll("[\\\\/:*?\"<>|\\r\\n]+", "_").replaceAll("\\s+", "_");
        if (s.length() > 48) s = s.substring(0, 48);
        return s.isEmpty() ? "DhwaniDocument" : s;
    }

    private static String escXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private static File exportCacheDir(Context ctx) {
        File d = new File(ctx.getCacheDir(), "exports");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static void showShareDialog(Context ctx, String title, String fullText) {
        if (fullText == null || fullText.trim().isEmpty()) {
            Toast.makeText(ctx, "No text available to share", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] fmts = {
            "Plain Text (Direct Share)",
            "Text File (.txt)",
            "PDF Document (.pdf)",
            "Image (.png)",
            "Word Document (.docx)",
            "Web Page (.html)",
            "Audio File (.wav)"
        };
        String[] exts = {"", "txt", "pdf", "png", "docx", "html", "wav"};
        new AlertDialog.Builder(ctx)
            .setTitle("Share As Format")
            .setItems(fmts, (d, which) -> {
                if (which == 0) {
                    Intent in = new Intent(Intent.ACTION_SEND);
                    in.setType("text/plain");
                    in.putExtra(Intent.EXTRA_SUBJECT, title);
                    in.putExtra(Intent.EXTRA_TEXT, fullText);
                    ctx.startActivity(Intent.createChooser(in, "Share Text"));
                } else runExportOrShare(ctx, title, fullText, exts[which], true);
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    public static void showExportDialog(Context ctx, String title, String fullText) {
        if (fullText == null || fullText.trim().isEmpty()) {
            Toast.makeText(ctx, "No text available to export", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] fmts = {
            "Text File (.txt)",
            "PDF Document (.pdf)",
            "Image (.png)",
            "Word Document (.docx)",
            "Web Page (.html)",
            "Audio File (.wav)"
        };
        String[] exts = {"txt", "pdf", "png", "docx", "html", "wav"};
        new AlertDialog.Builder(ctx)
            .setTitle("Export to Downloads")
            .setItems(fmts, (d, which) -> runExportOrShare(ctx, title, fullText, exts[which], false))
            .setNegativeButton("Cancel", null)
            .show();
    }

    private static String mimeFor(String ext) {
        switch (ext) {
            case "pdf": return "application/pdf";
            case "png": return "image/png";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "html": return "text/html";
            case "wav": return "audio/wav";
            default: return "text/plain";
        }
    }

    private static void runExportOrShare(Context ctx, String title, String fullText, String ext, boolean isShare) {
        Handler ui = new Handler(Looper.getMainLooper());
        AtomicBoolean cancelled = new AtomicBoolean(false);
        TextView tvMsg = new TextView(ctx);
        tvMsg.setText("Preparing ." + ext + " file...");
        tvMsg.setPadding(48, 32, 48, 24);
        AlertDialog prog = new AlertDialog.Builder(ctx)
            .setTitle(isShare ? "Preparing Share" : "Exporting File")
            .setView(tvMsg)
            .setCancelable(false)
            .setNegativeButton("Cancel", (d, w) -> cancelled.set(true))
            .create();
        prog.show();

        new Thread(() -> {
            try {
                String base = safeFileName(title) + "_" + (System.currentTimeMillis() % 100000);
                File outFile = new File(exportCacheDir(ctx), base + "." + ext);
                if ("txt".equals(ext)) writeTxt(outFile, fullText);
                else if ("html".equals(ext)) writeHtml(outFile, title, fullText);
                else if ("pdf".equals(ext)) writePdf(outFile, title, fullText);
                else if ("png".equals(ext)) writePng(outFile, title, fullText);
                else if ("docx".equals(ext)) writeDocx(outFile, fullText);
                else if ("wav".equals(ext)) {
                    boolean ok = writeWav(ctx, outFile, fullText, cancelled,
                        msg -> ui.post(() -> tvMsg.setText(msg)));
                    if (!ok) throw new IOException(cancelled.get() ? "Cancelled" : "Audio generation failed");
                }

                if (cancelled.get()) {
                    outFile.delete();
                    ui.post(() -> { try { prog.dismiss(); } catch (Exception ignored) {} });
                    return;
                }

                if (isShare) {
                    Uri uri = ReaderFileProvider.getUriForFile(ctx, ctx.getPackageName() + ".readerprovider", outFile);
                    Intent in = new Intent(Intent.ACTION_SEND);
                    in.setType(mimeFor(ext));
                    in.putExtra(Intent.EXTRA_STREAM, uri);
                    in.putExtra(Intent.EXTRA_SUBJECT, title);
                    in.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    ui.post(() -> {
                        try { prog.dismiss(); } catch (Exception ignored) {}
                        ctx.startActivity(Intent.createChooser(in, "Share " + ext.toUpperCase(Locale.ROOT)));
                    });
                } else {
                    String savedPath = saveToDownloads(ctx, outFile, outFile.getName(), mimeFor(ext));
                    outFile.delete();
                    ui.post(() -> {
                        try { prog.dismiss(); } catch (Exception ignored) {}
                        Toast.makeText(ctx, "Saved to " + savedPath, Toast.LENGTH_LONG).show();
                    });
                }
            } catch (Exception e) {
                String err = e.getMessage() != null ? e.getMessage() : "Export failed";
                ui.post(() -> {
                    try { prog.dismiss(); } catch (Exception ignored) {}
                    Toast.makeText(ctx, err, Toast.LENGTH_LONG).show();
                });
            }
        }, "SmartReaderExport").start();
    }

    private static void writeTxt(File f, String text) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void writeHtml(File f, String title, String text) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append("<!DOCTYPE html><html><head><meta charset=\"UTF-8\"><title>")
          .append(escXml(title == null ? "Document" : title))
          .append("</title><style>body{font-family:sans-serif;line-height:1.6;padding:20px;max-width:800px;margin:auto;}</style></head><body><h2>")
          .append(escXml(title == null ? "Document" : title)).append("</h2>");
        for (String line : text.replace("\r\n", "\n").split("\n")) {
            if (!line.trim().isEmpty()) sb.append("<p>").append(escXml(line.trim())).append("</p>\n");
        }
        sb.append("</body></html>");
        writeTxt(f, sb.toString());
    }

    private static void writePng(File f, String title, String text) throws IOException {
        int w = 1080, margin = 64, usableW = w - margin * 2;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.BLACK);
        tp.setTextSize(32f);
        String body = (title != null && !title.isEmpty() ? title + "\n\n" : "") + text;
        if (body.length() > 14000) body = body.substring(0, 14000) + "\n...";
        StaticLayout layout = StaticLayout.Builder.obtain(body, 0, body.length(), tp, usableW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(8f, 1.2f).build();
        int h = Math.max(400, Math.min(10000, layout.getHeight() + margin * 2));
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            Canvas cv = new Canvas(bmp);
            cv.drawColor(Color.WHITE);
            cv.translate(margin, margin);
            layout.draw(cv);
            try (FileOutputStream fos = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 100, fos);
            }
        } finally {
            bmp.recycle();
        }
    }

    private static void writeDocx(File f, String text) throws IOException {
        String ct = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
            + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>";
        String rl = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
            + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>";
        StringBuilder doc = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
        for (String line : text.replace("\r\n", "\n").split("\n"))
            doc.append("<w:p><w:r><w:t xml:space=\"preserve\">").append(escXml(line)).append("</w:t></w:r></w:p>");
        doc.append("</w:body></w:document>");
        try (ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(f))) {
            putZip(zos, "[Content_Types].xml", ct);
            putZip(zos, "_rels/.rels", rl);
            putZip(zos, "word/document.xml", doc.toString());
        }
    }

    private static void putZip(ZipOutputStream zos, String name, String data) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(data.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static void writePdf(File f, String title, String text) throws IOException {
        PdfDocument pdf = new PdfDocument();
        int pw = 595, ph = 842, m = 40, uw = pw - m * 2, uh = ph - m * 2;
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.BLACK); tp.setTextSize(12.5f);
        String body = (title != null && !title.isEmpty() ? title + "\n\n" : "") + text;
        StaticLayout sl = StaticLayout.Builder.obtain(body, 0, body.length(), tp, uw)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(4f, 1.15f).build();
        int tot = sl.getLineCount(), ln = 0, pNo = 1;
        while (ln < tot) {
            PdfDocument.Page pg = pdf.startPage(new PdfDocument.PageInfo.Builder(pw, ph, pNo++).create());
            Canvas cv = pg.getCanvas(); cv.drawColor(Color.WHITE);
            int top = sl.getLineTop(ln), end = ln;
            while (end < tot && (sl.getLineBottom(end) - top) <= uh) end++;
            if (end == ln) end = ln + 1;
            cv.save(); cv.translate(m, m - top);
            cv.clipRect(0, top, uw, sl.getLineBottom(end - 1));
            sl.draw(cv); cv.restore();
            pdf.finishPage(pg); ln = end;
        }
        try (FileOutputStream fos = new FileOutputStream(f)) { pdf.writeTo(fos); }
        finally { pdf.close(); }
    }

    private interface StatusCb { void onStatus(String s); }

    private static List<String> chunkText(String text, int maxLen) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (String p : text.replace("\r\n", "\n").split("(?<=[.!?।\\n])\\s+")) {
            String t = p.trim();
            if (t.isEmpty()) continue;
            if (cur.length() > 0 && cur.length() + t.length() + 1 > maxLen) { out.add(cur.toString()); cur.setLength(0); }
            if (t.length() > maxLen) {
                for (int i = 0; i < t.length(); i += maxLen) out.add(t.substring(i, Math.min(t.length(), i + maxLen)));
            } else { if (cur.length() > 0) cur.append(" "); cur.append(t); }
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }

    private static boolean writeWav(Context ctx, File outFile, String fullText, AtomicBoolean cancel, StatusCb cb) throws Exception {
        List<String> chunks = chunkText(fullText, 2200);
        if (chunks.isEmpty()) return false;
        CountDownLatch init = new CountDownLatch(1);
        final boolean[] ready = {false};
        final TextToSpeech[] ref = {null};
        ref[0] = new TextToSpeech(ctx.getApplicationContext(), st -> { ready[0] = (st == TextToSpeech.SUCCESS); init.countDown(); }, ctx.getPackageName());
        List<File> parts = new ArrayList<>();
        try {
            init.await(10, TimeUnit.SECONDS);
            if (!ready[0] || ref[0] == null) return false;
            ref[0].setSpeechRate(SmartReaderStore.getPlaybackSpeed(ctx));
            for (int i = 0; i < chunks.size(); i++) {
                if (cancel.get()) return false;
                cb.onStatus("Generating audio part " + (i + 1) + " of " + chunks.size() + "...");
                File pf = new File(exportCacheDir(ctx), "part_" + System.currentTimeMillis() + "_" + i + ".wav");
                CountDownLatch done = new CountDownLatch(1);
                final boolean[] ok = {false};
                ref[0].setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) {}
                    @Override public void onDone(String id) { ok[0] = true; done.countDown(); }
                    @Override public void onError(String id) { done.countDown(); }
                });
                if (ref[0].synthesizeToFile(chunks.get(i), new Bundle(), pf, "exp_" + i) != TextToSpeech.SUCCESS) return false;
                done.await(90, TimeUnit.SECONDS);
                if (cancel.get() || !ok[0] || !pf.exists() || pf.length() <= 44) return false;
                parts.add(pf);
            }
            cb.onStatus("Finalizing WAV audio...");
            mergeWavs(parts, outFile);
            return outFile.exists() && outFile.length() > 44;
        } finally {
            if (ref[0] != null) try { ref[0].stop(); ref[0].shutdown(); } catch (Exception ignored) {}
            for (File tf : parts) try { tf.delete(); } catch (Exception ignored) {}
        }
    }

    private static int leInt(byte[] b, int o) { return (b[o]&0xFF)|((b[o+1]&0xFF)<<8)|((b[o+2]&0xFF)<<16)|((b[o+3]&0xFF)<<24); }
    private static int leShort(byte[] b, int o) { return (b[o]&0xFF)|((b[o+1]&0xFF)<<8); }
    private static void putInt(byte[] b, int o, int v) { b[o]=(byte)v; b[o+1]=(byte)(v>>8); b[o+2]=(byte)(v>>16); b[o+3]=(byte)(v>>24); }
    private static void putShort(byte[] b, int o, int v) { b[o]=(byte)v; b[o+1]=(byte)(v>>8); }

    private static void mergeWavs(List<File> parts, File out) throws IOException {
        int sr = 22050, ch = 1, bps = 16;
        File raw = new File(out.getParentFile(), "tmp_pcm_" + System.currentTimeMillis() + ".raw");
        long tot = 0;
        try (FileOutputStream po = new FileOutputStream(raw)) {
            boolean hdr = false;
            for (File p : parts) {
                byte[] all;
                try (FileInputStream fi = new FileInputStream(p); ByteArrayOutputStream bo = new ByteArrayOutputStream()) {
                    byte[] bf = new byte[8192]; int n; while ((n = fi.read(bf)) > 0) bo.write(bf, 0, n);
                    all = bo.toByteArray();
                }
                if (all.length <= 44) continue;
                int pos = 12, dOff = 44, dLen = all.length - 44;
                while (pos + 8 <= all.length) {
                    String id = new String(all, pos, 4, StandardCharsets.US_ASCII);
                    int sz = leInt(all, pos + 4);
                    if ("fmt ".equals(id) && !hdr && pos + 24 <= all.length) { ch = leShort(all, pos+10); sr = leInt(all, pos+12); bps = leShort(all, pos+22); hdr = true; }
                    else if ("data".equals(id)) { dOff = pos + 8; dLen = Math.min(sz, all.length - dOff); break; }
                    pos += 8 + sz + (sz & 1);
                }
                if (dLen > 0) { po.write(all, dOff, dLen); tot += dLen; }
            }
        }
        try (FileOutputStream fo = new FileOutputStream(out); FileInputStream fi = new FileInputStream(raw)) {
            int dSz = (int) Math.min(tot, Integer.MAX_VALUE - 36);
            byte[] h = new byte[44];
            System.arraycopy("RIFF".getBytes(StandardCharsets.US_ASCII), 0, h, 0, 4);
            putInt(h, 4, dSz + 36);
            System.arraycopy("WAVEfmt ".getBytes(StandardCharsets.US_ASCII), 0, h, 8, 8);
            putInt(h, 16, 16); putShort(h, 20, 1); putShort(h, 22, ch); putInt(h, 24, sr);
            putInt(h, 28, sr * ch * bps / 8); putShort(h, 32, ch * bps / 8); putShort(h, 34, bps);
            System.arraycopy("data".getBytes(StandardCharsets.US_ASCII), 0, h, 36, 4);
            putInt(h, 40, dSz); fo.write(h);
            byte[] bf = new byte[8192]; int n; while ((n = fi.read(bf)) > 0) fo.write(bf, 0, n);
        } finally { raw.delete(); }
    }

    private static String saveToDownloads(Context ctx, File src, String fileName, String mime) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            cv.put(MediaStore.Downloads.MIME_TYPE, mime);
            cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/DhwaniSmartReader");
            ContentResolver cr = ctx.getContentResolver();
            Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new IOException("Cannot create file in Downloads");
            try (InputStream is = new FileInputStream(src); OutputStream os = cr.openOutputStream(uri)) {
                if (os == null) throw new IOException("Cannot write to Downloads");
                byte[] bf = new byte[8192]; int n; while ((n = is.read(bf)) > 0) os.write(bf, 0, n);
            }
            return "Downloads/DhwaniSmartReader/" + fileName;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DhwaniSmartReader");
        if (!dir.exists()) dir.mkdirs();
        File dst = new File(dir, fileName);
        try (InputStream is = new FileInputStream(src); OutputStream os = new FileOutputStream(dst)) {
            byte[] bf = new byte[8192]; int n; while ((n = is.read(bf)) > 0) os.write(bf, 0, n);
        }
        return dst.getAbsolutePath();
    }
}
