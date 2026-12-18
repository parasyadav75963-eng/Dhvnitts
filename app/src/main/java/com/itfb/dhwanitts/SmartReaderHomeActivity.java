package com.itfb.dhwanitts;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import java.util.List;

public class SmartReaderHomeActivity extends AppCompatActivity {
    private LinearLayout bmContainer, histContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTitle("Dhwani Smart Reader");
        if (getSupportActionBar() != null) getSupportActionBar().setDisplayHomeAsUpEnabled(true);

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(40, 28, 40, 48);

        addHeading(root, "Bookmarks", 19f, 4);
        TextView tvBmDesc = new TextView(this);
        tvBmDesc.setText("Your bookmarked files, pages, lines, and paragraphs will appear here.");
        tvBmDesc.setTextSize(13.5f);
        tvBmDesc.setPadding(8, 0, 8, 16);
        root.addView(tvBmDesc);

        bmContainer = new LinearLayout(this);
        bmContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(bmContainer);

        addHeading(root, "Recent History", 19f, 28);
        histContainer = new LinearLayout(this);
        histContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(histContainer);

        Button btnOpen = new Button(this);
        btnOpen.setText("Open Smart Reader");
        btnOpen.setAllCaps(false);
        btnOpen.setTextSize(16f);
        btnOpen.setPadding(36, 30, 36, 30);
        btnOpen.setContentDescription("Open Smart Reader to scan PDF, image, document, or paste text");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 32, 0, 16);
        btnOpen.setLayoutParams(lp);
        btnOpen.setOnClickListener(v -> startActivity(new Intent(this, SmartReaderActivity.class)));
        root.addView(btnOpen);

        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshLists();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void addHeading(LinearLayout parent, String text, float sp, int topPad) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(8, topPad, 8, 10);
        ViewCompat.setAccessibilityHeading(tv, true);
        parent.addView(tv);
    }

    private void openDoc(String docId, int pageIdx, int lineIdx) {
        Intent in = new Intent(this, SmartReaderActivity.class);
        in.putExtra("doc_id", docId);
        in.putExtra("page_idx", pageIdx);
        in.putExtra("line_idx", lineIdx);
        startActivity(in);
    }

    private void addRow(LinearLayout parent, String mainText, String mainDesc,
                        View.OnClickListener onOpen, String moreDesc, View.OnClickListener onMore) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, 0, 0, 14);
        row.setLayoutParams(rlp);

        Button bMain = new Button(this);
        bMain.setText(mainText);
        bMain.setAllCaps(false);
        bMain.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        bMain.setContentDescription(mainDesc);
        bMain.setPadding(28, 20, 20, 20);
        bMain.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bMain.setOnClickListener(onOpen);

        Button bMore = new Button(this);
        bMore.setText("More");
        bMore.setAllCaps(false);
        bMore.setContentDescription(moreDesc);
        bMore.setPadding(22, 20, 22, 20);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.setMargins(10, 0, 0, 0);
        bMore.setLayoutParams(mlp);
        bMore.setOnClickListener(onMore);

        row.addView(bMain);
        row.addView(bMore);
        parent.addView(row);
    }

    private void refreshLists() {
        bmContainer.removeAllViews();
        List<SmartReaderStore.Bookmark> bms = SmartReaderStore.getBookmarks(this);
        if (bms.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("No bookmarks saved yet.");
            tv.setPadding(8, 4, 8, 12);
            bmContainer.addView(tv);
        } else {
            for (SmartReaderStore.Bookmark bm : bms) {
                String lbl = bm.docTitle + " [" + bm.type + " • Page " + (bm.pageIdx + 1) + "]";
                if (bm.snippet != null && !bm.snippet.isEmpty()) lbl += "\n" + bm.snippet;
                addRow(bmContainer, lbl, "Open bookmark " + bm.docTitle + ", page " + (bm.pageIdx + 1),
                    v -> openDoc(bm.docId, bm.pageIdx, bm.lineIdx),
                    "More options for bookmark " + bm.docTitle,
                    v -> showBookmarkMore(bm));
            }
        }

        histContainer.removeAllViews();
        List<SmartReaderStore.DocMeta> hist = SmartReaderStore.getHistory(this);
        if (hist.isEmpty()) {
            TextView tv = new TextView(this);
            tv.setText("No recent files yet. Tap Open Smart Reader below to start.");
            tv.setPadding(8, 4, 8, 12);
            histContainer.addView(tv);
        } else {
            for (SmartReaderStore.DocMeta m : hist) {
                String lbl = m.title + "\n" + m.sourceType + " • Page " + (m.lastPage + 1) + " of " + m.totalPages;
                addRow(histContainer, lbl, "Open recent file " + m.title + ", page " + (m.lastPage + 1) + " of " + m.totalPages,
                    v -> openDoc(m.id, m.lastPage, m.lastLine),
                    "More options for " + m.title,
                    v -> showHistoryMore(m));
            }
        }
    }

    private void showBookmarkMore(SmartReaderStore.Bookmark bm) {
        String[] opts = {"Open in Smart Reader", "Share", "Export to Downloads", "Delete Bookmark"};
        new AlertDialog.Builder(this)
            .setTitle(bm.docTitle)
            .setItems(opts, (d, w) -> {
                String txt = SmartReaderStore.loadFullText(this, bm.docId);
                if (txt.isEmpty()) txt = bm.snippet;
                if (w == 0) openDoc(bm.docId, bm.pageIdx, bm.lineIdx);
                else if (w == 1) SmartReaderExporter.showShareDialog(this, bm.docTitle, txt);
                else if (w == 2) SmartReaderExporter.showExportDialog(this, bm.docTitle, txt);
                else if (w == 3) {
                    SmartReaderStore.deleteBookmark(this, bm.id);
                    Toast.makeText(this, "Bookmark deleted", Toast.LENGTH_SHORT).show();
                    refreshLists();
                }
            }).setNegativeButton("Cancel", null).show();
    }

    private void showHistoryMore(SmartReaderStore.DocMeta m) {
        String[] opts = {"Open in Smart Reader", "Bookmark File", "Share", "Export to Downloads", "Delete"};
        new AlertDialog.Builder(this)
            .setTitle(m.title)
            .setItems(opts, (d, w) -> {
                if (w == 0) openDoc(m.id, m.lastPage, m.lastLine);
                else if (w == 1) {
                    SmartReaderStore.addBookmark(this, m.id, m.title, "FILE", m.lastPage, m.lastLine,
                            m.sourceType + " (" + m.totalPages + " pages)");
                    Toast.makeText(this, "File bookmarked", Toast.LENGTH_SHORT).show();
                    refreshLists();
                } else if (w == 2) SmartReaderExporter.showShareDialog(this, m.title, SmartReaderStore.loadFullText(this, m.id));
                else if (w == 3) SmartReaderExporter.showExportDialog(this, m.title, SmartReaderStore.loadFullText(this, m.id));
                else if (w == 4) {
                    new AlertDialog.Builder(this).setTitle("Delete File?")
                        .setMessage("Remove \"" + m.title + "\" from Smart Reader history and bookmarks?")
                        .setPositiveButton("Delete", (dd, ww) -> {
                            SmartReaderStore.deleteDocument(this, m.id);
                            refreshLists();
                        }).setNegativeButton("Cancel", null).show();
                }
            }).setNegativeButton("Cancel", null).show();
    }
}
