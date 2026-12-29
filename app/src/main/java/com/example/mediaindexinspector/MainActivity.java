package com.example.mediaindexinspector;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.graphics.Typeface;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int PICK_FOLDER = 100, ASK_PERMISSIONS = 101;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView output, status;
    private Button scanButton;
    private Uri folderUri;
    private String folderPath;
    private final StringBuilder report = new StringBuilder();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(22, 24, 22, 16);
        TextView title = new TextView(this);
        title.setText("Media Index Inspector"); title.setTextSize(23); title.setTypeface(null, Typeface.BOLD);
        root.addView(title);
        TextView explanation = new TextView(this);
        explanation.setText("Compare actual files in a selected camera folder with Android's photo/video media index. No files are modified. This does not read Google Photos' private database.");
        explanation.setPadding(0, 12, 0, 12); root.addView(explanation);
        Button folderButton = new Button(this); folderButton.setText("1. Choose camera folder"); root.addView(folderButton);
        folderButton.setOnClickListener(v -> chooseFolder());
        scanButton = new Button(this); scanButton.setText("2. Scan and compare"); scanButton.setEnabled(false); root.addView(scanButton);
        scanButton.setOnClickListener(v -> requestAndScan());
        Button allScanButton = new Button(this);
allScanButton.setText("3. Scan all storage (Android 9)");
root.addView(allScanButton);

allScanButton.setOnClickListener(v -> {
    if (Build.VERSION.SDK_INT != 28) {
        status.setText("Automatic full-storage scan currently supports Android 9.");
        return;
    }

    if (!hasPermissions()) {
        status.setText("Grant storage permission using the folder scan first.");
        requestPermissions(permissions(), ASK_PERMISSIONS);
        return;
    }

    allScanButton.setEnabled(false);
    scanButton.setEnabled(false);
    status.setText("Scanning all storage. This may take several minutes...");
    output.setText("");

    worker.execute(() -> {
        final String result = GlobalMediaScanner.scan(this);

        main.post(() -> {
            report.setLength(0);
            report.append(result);
            output.setText(result);
            status.setText("Full storage scan finished");
            allScanButton.setEnabled(true);
            scanButton.setEnabled(folderUri != null);
        });
    });
});
        Button share = new Button(this); share.setText("Share report"); root.addView(share);
        share.setOnClickListener(v -> {
            Intent send = new Intent(Intent.ACTION_SEND); send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, report.toString());
            startActivity(Intent.createChooser(send, "Share diagnostic report"));
        });
        status = new TextView(this); status.setText("Choose DCIM/Camera (or another media folder)."); status.setPadding(0, 8, 0, 8); root.addView(status);
        ScrollView scroll = new ScrollView(this); output = new TextView(this);
        output.setTextIsSelectable(true); output.setTextSize(14); output.setPadding(0, 8, 0, 24);
        scroll.addView(output); root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
    }
    private void chooseFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_FOLDER);
    }
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FOLDER || result != RESULT_OK || data == null || data.getData() == null) return;
        folderUri = data.getData();
        try { getContentResolver().takePersistableUriPermission(folderUri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (SecurityException ignored) { }
        String id = DocumentsContract.getTreeDocumentId(folderUri);
        int colon = id.indexOf(':');
        if (colon < 0) { status.setText("Unsupported folder provider: select a folder in local phone storage."); scanButton.setEnabled(false); return; }
        folderPath = id.substring(colon + 1).replace('\\', '/');
        while (folderPath.startsWith("/")) folderPath = folderPath.substring(1);
        if (!folderPath.isEmpty() && !folderPath.endsWith("/")) folderPath += "/";
        status.setText("Selected: " + id + "\nUse a local storage folder, not a cloud provider.");
        scanButton.setEnabled(true);
    }
    private String[] permissions() {
        if (Build.VERSION.SDK_INT >= 33) return new String[] { Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO };
        return new String[] { Manifest.permission.READ_EXTERNAL_STORAGE };
    }
    private boolean hasPermissions() {
        for (String p : permissions()) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false;
        return true;
    }
    private void requestAndScan() {
        if (folderUri == null) return;
        if (!hasPermissions()) { requestPermissions(permissions(), ASK_PERMISSIONS); return; }
        scan();
    }
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == ASK_PERMISSIONS) {
            if (hasPermissions()) scan();
            else status.setText("Full photo AND video permission required. In Android Settings, grant access to ALL photos and videos, not selected items only.");
        }
    }
    private static boolean mediaName(String name) {
        String s = name.toLowerCase(Locale.ROOT);
        return s.matches(".*\\.(jpg|jpeg|png|gif|webp|heic|heif|dng|bmp|avif|mp4|m4v|mov|3gp|3g2|mkv|webm|avi|mts|m2ts)$");
    }
    private static boolean videoName(String name) {
        return name.toLowerCase(Locale.ROOT).matches(".*\\.(mp4|m4v|mov|3gp|3g2|mkv|webm|avi|mts|m2ts)$");
    }
    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }
    private Set<String> indexedNames(Uri collection, String path) {
        Set<String> found = new HashSet<>();
        boolean legacy = Build.VERSION.SDK_INT < 29;
        String[] columns = legacy
            ? new String[] { MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA }
            : new String[] { MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH };
        try (Cursor c = getContentResolver().query(collection, columns, null, null, null)) {
            if (c == null) throw new IllegalStateException("MediaStore query returned null");
            int nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME);
            int pathCol = c.getColumnIndexOrThrow(legacy ? MediaStore.MediaColumns.DATA : MediaStore.MediaColumns.RELATIVE_PATH);
            while (c.moveToNext()) {
                String location = c.getString(pathCol), name = c.getString(nameCol);
                if (location == null || name == null) continue;
                if (legacy) {
                    // Android 9 stores absolute paths, e.g. /storage/emulated/0/DCIM/Camera/IMG.jpg.
                    String normalized = location.replace('\\', '/').toLowerCase(Locale.ROOT);
                    String suffix = "/" + path.toLowerCase(Locale.ROOT) + name.toLowerCase(Locale.ROOT);
                    if (normalized.endsWith(suffix)) found.add(key(name));
                } else if (location.equalsIgnoreCase(path)) {
                    found.add(key(name));
                }
            }
        }
        return found;
    }
    private String probe(Uri uri, String name, long size) {
        if (size == 0) return "EMPTY FILE (0 bytes)";
        try {
            if (videoName(name)) {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(this, uri);
                    String duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    if (duration == null) return "Video metadata unavailable (possibly unsupported/corrupt)";
                } finally { r.release(); }
            } else {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) return "Cannot open file";
                    BitmapFactory.Options opts = new BitmapFactory.Options(); opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeStream(in, null, opts);
                    if (opts.outWidth <= 0 || opts.outHeight <= 0)
                        return "Image decoder cannot read dimensions (may be unsupported format)";
                }
            }
        } catch (Exception e) { return "Read/metadata problem: " + e.getClass().getSimpleName(); }
        return "File opens and basic metadata looks readable";
    }
    private void scan() {
        scanButton.setEnabled(false); status.setText("Scanning..."); output.setText("");
        final Uri selected = folderUri; final String path = folderPath;
        worker.execute(() -> {
            StringBuilder sb = new StringBuilder();
            try {
                if (path.isEmpty()) throw new IllegalArgumentException("Choose a specific folder, not storage root.");
                Set<String> indexed = indexedNames(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, path);
                indexed.addAll(indexedNames(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, path));
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(selected, DocumentsContract.getTreeDocumentId(selected));
                int files = 0, media = 0, missing = 0, zero = 0;
                ArrayList<String> suspects = new ArrayList<>();
                try (Cursor c = getContentResolver().query(children,
                    new String[] { DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE }, null, null, null)) {
                    if (c == null) throw new IllegalStateException("Folder listing unavailable");
                    while (c.moveToNext()) {
                        String id = c.getString(0), name = c.getString(1), mime = c.getString(2);
                        long size = c.isNull(3) ? -1 : c.getLong(3);
                        if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) continue;
                        files++;
                        if (".nomedia".equalsIgnoreCase(name)) suspects.add("WARNING: .nomedia exists in selected folder. Android may skip indexing this folder.");
                        if (!mediaName(name)) continue;
                        media++;
                        boolean absent = !indexed.contains(key(name));
                        if (size == 0) zero++;
                        if (absent || size == 0) {
                            if (absent) missing++;
                            Uri item = DocumentsContract.buildDocumentUriUsingTree(selected, id);
                            String check = probe(item, name, size);
                            suspects.add((absent ? "NOT IN MEDIASTORE: " : "INDEXED BUT EMPTY: ") + name + "\n  Size: " + size + " bytes\n  Check: " + check);
                        }
                    }
                }
                sb.append("Folder: ").append(path).append("\n")
                  .append("All direct files: ").append(files).append("\n")
                  .append("Recognized media extensions: ").append(media).append("\n")
                  .append("MediaStore names in folder: ").append(indexed.size()).append("\n")
                  .append("Files absent from MediaStore: ").append(missing).append("\n")
                  .append("Zero-byte media files: ").append(zero).append("\n\n");
                if (suspects.isEmpty()) sb.append("No indexing discrepancies detected in this folder. Google Photos can still omit items for app-specific reasons.\n");
                else for (String s : suspects) sb.append(s).append("\n\n");
                sb.append("Notes:\n- Comparison uses filename and relative folder, not Google Photos' internal album membership.\n")
                  .append("- Only direct children of the selected folder are checked.\n")
                  .append("- Unsupported formats may be flagged despite being valid.\n")
                  .append("- Android may report fewer indexed items if media access is restricted.\n")
                  .append("- This app never deletes, moves, or rescans files.\n");
            } catch (Exception e) { sb.append("Scan failed: ").append(e.toString()).append("\nCheck folder choice and full media permissions."); }
            final String result = sb.toString();
            main.post(() -> { report.setLength(0); report.append(result); output.setText(result); status.setText("Scan finished"); scanButton.setEnabled(true); });
        });
    }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
}
