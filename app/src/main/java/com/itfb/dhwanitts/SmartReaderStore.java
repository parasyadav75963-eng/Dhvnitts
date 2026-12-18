package com.itfb.dhwanitts;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class SmartReaderStore {
    private static final String PREF = "DhwaniTTS_Prefs";
    private static final Object LOCK = new Object();

    public static class DocMeta {
        public String id, title, sourceType;
        public int totalPages, lastPage, lastLine;
        public long updatedAt;
    }

    public static class Bookmark {
        public String id, docId, docTitle, type, snippet;
        public int pageIdx, lineIdx;
        public long createdAt;
    }

    private static File baseDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "smart_reader");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File docsDir(Context ctx) {
        File d = new File(baseDir(ctx), "docs");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static String readStr(File f) {
        if (!f.exists()) return "";
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        } catch (Exception e) { return ""; }
    }

    private static void writeStr(File f, String data) {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) {}
    }

    public static DocMeta saveDocument(Context ctx, String title, String sourceType, List<String> pages) {
        synchronized (LOCK) {
            List<String> cleanPages = new ArrayList<>();
            if (pages != null) {
                for (String p : pages) {
                    if (p != null && !p.trim().isEmpty()) cleanPages.add(p.trim());
                }
            }
            if (cleanPages.isEmpty()) cleanPages.add("");

            DocMeta m = new DocMeta();
            m.id = "doc_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 900 + 100);
            m.title = (title == null || title.trim().isEmpty()) ? "Untitled Document" : title.trim();
            m.sourceType = (sourceType == null || sourceType.isEmpty()) ? "TEXT" : sourceType.toUpperCase(Locale.ROOT);
            m.totalPages = cleanPages.size();
            m.lastPage = 0;
            m.lastLine = 0;
            m.updatedAt = System.currentTimeMillis();

            try {
                JSONObject docObj = new JSONObject();
                JSONArray arr = new JSONArray();
                for (String p : cleanPages) arr.put(p);
                docObj.put("pages", arr);
                writeStr(new File(docsDir(ctx), m.id + ".json"), docObj.toString());
            } catch (Exception ignored) {}

            List<DocMeta> list = getHistory(ctx);
            list.add(0, m);
            while (list.size() > 50) {
                DocMeta old = list.remove(list.size() - 1);
                new File(docsDir(ctx), old.id + ".json").delete();
            }
            saveHistoryList(ctx, list);
            return m;
        }
    }

    public static List<String> loadPages(Context ctx, String docId) {
        synchronized (LOCK) {
            List<String> res = new ArrayList<>();
            if (docId == null) return res;
            String raw = readStr(new File(docsDir(ctx), docId + ".json"));
            if (raw.isEmpty()) return res;
            try {
                JSONArray arr = new JSONObject(raw).optJSONArray("pages");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) res.add(arr.optString(i, ""));
                }
            } catch (Exception ignored) {}
            return res;
        }
    }

    public static String loadFullText(Context ctx, String docId) {
        List<String> pages = loadPages(ctx, docId);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pages.size(); i++) {
            if (i > 0) sb.append("\n\n");
            sb.append(pages.get(i));
        }
        return sb.toString();
    }

    public static List<DocMeta> getHistory(Context ctx) {
        synchronized (LOCK) {
            List<DocMeta> out = new ArrayList<>();
            String raw = readStr(new File(baseDir(ctx), "history.json"));
            if (raw.isEmpty()) return out;
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    DocMeta m = new DocMeta();
                    m.id = o.optString("id");
                    m.title = o.optString("title", "Document");
                    m.sourceType = o.optString("sourceType", "TEXT");
                    m.totalPages = Math.max(1, o.optInt("totalPages", 1));
                    m.lastPage = Math.max(0, o.optInt("lastPage", 0));
                    m.lastLine = Math.max(0, o.optInt("lastLine", 0));
                    m.updatedAt = o.optLong("updatedAt", 0L);
                    out.add(m);
                }
            } catch (Exception ignored) {}
            return out;
        }
    }

    public static DocMeta getDocMeta(Context ctx, String docId) {
        if (docId == null) return null;
        for (DocMeta m : getHistory(ctx)) {
            if (docId.equals(m.id)) return m;
        }
        return null;
    }

    private static void saveHistoryList(Context ctx, List<DocMeta> list) {
        try {
            JSONArray arr = new JSONArray();
            for (DocMeta m : list) {
                JSONObject o = new JSONObject();
                o.put("id", m.id);
                o.put("title", m.title);
                o.put("sourceType", m.sourceType);
                o.put("totalPages", m.totalPages);
                o.put("lastPage", m.lastPage);
                o.put("lastLine", m.lastLine);
                o.put("updatedAt", m.updatedAt);
                arr.put(o);
            }
            writeStr(new File(baseDir(ctx), "history.json"), arr.toString());
        } catch (Exception ignored) {}
    }

    public static void updateProgress(Context ctx, String docId, int pageIdx, int lineIdx) {
        synchronized (LOCK) {
            if (docId == null) return;
            List<DocMeta> list = getHistory(ctx);
            DocMeta found = null;
            for (Iterator<DocMeta> it = list.iterator(); it.hasNext(); ) {
                DocMeta m = it.next();
                if (docId.equals(m.id)) { found = m; it.remove(); break; }
            }
            if (found != null) {
                found.lastPage = Math.max(0, pageIdx);
                found.lastLine = Math.max(0, lineIdx);
                found.updatedAt = System.currentTimeMillis();
                list.add(0, found);
                saveHistoryList(ctx, list);
            }
        }
    }

    public static void deleteDocument(Context ctx, String docId) {
        synchronized (LOCK) {
            if (docId == null) return;
            new File(docsDir(ctx), docId + ".json").delete();
            List<DocMeta> list = getHistory(ctx);
            for (Iterator<DocMeta> it = list.iterator(); it.hasNext(); ) {
                if (docId.equals(it.next().id)) it.remove();
            }
            saveHistoryList(ctx, list);

            List<Bookmark> bms = getBookmarks(ctx);
            for (Iterator<Bookmark> it = bms.iterator(); it.hasNext(); ) {
                if (docId.equals(it.next().docId)) it.remove();
            }
            saveBookmarksList(ctx, bms);
        }
    }

    public static List<Bookmark> getBookmarks(Context ctx) {
        synchronized (LOCK) {
            List<Bookmark> out = new ArrayList<>();
            String raw = readStr(new File(baseDir(ctx), "bookmarks.json"));
            if (raw.isEmpty()) return out;
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    Bookmark b = new Bookmark();
                    b.id = o.optString("id");
                    b.docId = o.optString("docId");
                    b.docTitle = o.optString("docTitle", "Document");
                    b.type = o.optString("type", "LINE");
                    b.snippet = o.optString("snippet", "");
                    b.pageIdx = Math.max(0, o.optInt("pageIdx", 0));
                    b.lineIdx = Math.max(0, o.optInt("lineIdx", 0));
                    b.createdAt = o.optLong("createdAt", 0L);
                    out.add(b);
                }
            } catch (Exception ignored) {}
            return out;
        }
    }

    public static List<Bookmark> getBookmarksForDoc(Context ctx, String docId) {
        List<Bookmark> res = new ArrayList<>();
        if (docId == null) return res;
        for (Bookmark b : getBookmarks(ctx)) {
            if (docId.equals(b.docId)) res.add(b);
        }
        return res;
    }

    private static void saveBookmarksList(Context ctx, List<Bookmark> list) {
        try {
            JSONArray arr = new JSONArray();
            for (Bookmark b : list) {
                JSONObject o = new JSONObject();
                o.put("id", b.id);
                o.put("docId", b.docId);
                o.put("docTitle", b.docTitle);
                o.put("type", b.type);
                o.put("snippet", b.snippet);
                o.put("pageIdx", b.pageIdx);
                o.put("lineIdx", b.lineIdx);
                o.put("createdAt", b.createdAt);
                arr.put(o);
            }
            writeStr(new File(baseDir(ctx), "bookmarks.json"), arr.toString());
        } catch (Exception ignored) {}
    }

    public static Bookmark addBookmark(Context ctx, String docId, String docTitle,
                                       String type, int pageIdx, int lineIdx, String snippet) {
        synchronized (LOCK) {
            Bookmark b = new Bookmark();
            b.id = "bm_" + System.currentTimeMillis() + "_" + (int) (Math.random() * 900 + 100);
            b.docId = docId;
            b.docTitle = (docTitle == null || docTitle.isEmpty()) ? "Document" : docTitle;
            b.type = (type == null || type.isEmpty()) ? "LINE" : type.toUpperCase(Locale.ROOT);
            b.pageIdx = Math.max(0, pageIdx);
            b.lineIdx = Math.max(0, lineIdx);
            String s = snippet == null ? "" : snippet.replaceAll("\\s+", " ").trim();
            b.snippet = s.length() > 90 ? s.substring(0, 90) + "..." : s;
            b.createdAt = System.currentTimeMillis();

            List<Bookmark> list = getBookmarks(ctx);
            list.add(0, b);
            saveBookmarksList(ctx, list);
            return b;
        }
    }

    public static void deleteBookmark(Context ctx, String bookmarkId) {
        synchronized (LOCK) {
            if (bookmarkId == null) return;
            List<Bookmark> list = getBookmarks(ctx);
            for (Iterator<Bookmark> it = list.iterator(); it.hasNext(); ) {
                if (bookmarkId.equals(it.next().id)) it.remove();
            }
            saveBookmarksList(ctx, list);
        }
    }

    public static float getPlaybackSpeed(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getFloat("reader_speed", 1.0f);
    }

    public static void setPlaybackSpeed(Context ctx, float speed) {
        float clamped = Math.max(0.5f, Math.min(3.0f, speed));
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putFloat("reader_speed", clamped).apply();
    }

    public static int getNavMode(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("reader_nav_mode", 0);
    }

    public static void setNavMode(Context ctx, int mode) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("reader_nav_mode", mode).apply();
    }

    public static int getOcrMode(Context ctx) {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getInt("reader_ocr_mode", 0);
    }

    public static void setOcrMode(Context ctx, int mode) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putInt("reader_ocr_mode", mode).apply();
    }
}
