package com.example.mediaindexinspector;

import android.content.Context;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Environment;
import android.provider.MediaStore;
import android.net.Uri;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Android 9 primary shared-storage diagnostic. Does not modify any file. */
public final class GlobalMediaScanner {
    private GlobalMediaScanner() {}
    private static String lower(String s) { return s.toLowerCase(Locale.ROOT); }
    private static boolean image(String s) { return lower(s).matches(".*\\.(jpg|jpeg|png|gif|webp|heic|heif|dng|bmp|avif)$"); }
    private static boolean av(String s) { return lower(s).matches(".*\\.(mp4|m4v|mov|3gp|3g2|mkv|webm|avi|mts|m2ts|ts|mp3|m4a|aac|ogg|opus|flac|wav|amr|wma)$"); }
    private static Set<String> indexed(Context ctx) {
        Set<String> paths = new HashSet<>();
        Uri[] collections = { MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI, MediaStore.Audio.Media.EXTERNAL_CONTENT_URI };
        for (Uri uri : collections) {
            try (Cursor c = ctx.getContentResolver().query(uri, new String[]{MediaStore.MediaColumns.DATA}, null, null, null)) {
                if (c == null) throw new IllegalStateException("MediaStore unavailable: " + uri);
                while (c.moveToNext()) if (!c.isNull(0)) paths.add(lower(c.getString(0)));
            }
        }
        return paths;
    }
    private static String tracks(File f, MediaCodecList codecs) {
        MediaExtractor ex = new MediaExtractor();
        try {
            ex.setDataSource(f.getAbsolutePath());
            if (ex.getTrackCount() == 0) return "No media tracks found";
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat fmt = ex.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime == null || !(mime.startsWith("audio/") || mime.startsWith("video/"))) continue;
                String decoder;
                try { decoder = codecs.findDecoderForFormat(fmt); }
                catch (Exception ignored) { decoder = null; }
                if (b.length() > 0) b.append("; ");
                b.append(mime).append(" decoder=").append(decoder == null ? "NONE FOUND" : decoder);
            }
            return b.length() == 0 ? "No audio/video tracks found" : b.toString();
        } catch (Exception e) { return "Container parsing failed: " + e.getClass().getSimpleName(); }
        finally { ex.release(); }
    }
    public static String scan(Context ctx) {
        StringBuilder report = new StringBuilder("FULL STORAGE MEDIA CHECK (Android 9)\n");
        File root = Environment.getExternalStorageDirectory();
        try {
            Set<String> index = indexed(ctx);
            MediaCodecList codecs = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
            ArrayDeque<File> dirs = new ArrayDeque<>(); dirs.add(root);
            ArrayList<String> warnings = new ArrayList<>();
            int visited = 0, media = 0, absent = 0, empty = 0, bad = 0, unreadable = 0;
            while (!dirs.isEmpty()) {
                File dir = dirs.removeFirst(); visited++;
                File[] entries = dir.listFiles();
                if (entries == null) { unreadable++; continue; }
                for (File f : entries) {
                    if (f.isDirectory()) { dirs.add(f); continue; }
                    if (f.getName().equalsIgnoreCase(".nomedia")) warnings.add(".nomedia in " + dir);
                    boolean isImage = image(f.getName()), isAV = av(f.getName());
                    if (!isImage && !isAV) continue;
                    media++;
                    boolean missing = !index.contains(lower(f.getAbsolutePath()));
                    if (missing) absent++;
                    boolean zero = f.length() == 0;
                    if (zero) empty++;
                    String check = "";
                    if (!zero && isImage) {
                        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
                        try { BitmapFactory.decodeFile(f.getAbsolutePath(), o); }
                        catch (Exception ignored) { }
                        if (o.outWidth <= 0 || o.outHeight <= 0) check = "Image dimensions unavailable/unsupported";
                    } else if (!zero && isAV) check = tracks(f, codecs);
                    boolean problem = check.contains("NONE FOUND") || check.startsWith("Container parsing failed") || check.startsWith("No ") || check.startsWith("Image dimensions");
                    if (problem) bad++;
                    if (missing || zero || problem) warnings.add(f.getAbsolutePath() + "\n  " +
                        (missing ? "NOT INDEXED; " : "") + (zero ? "ZERO BYTES; " : "") + check);
                }
            }
            report.append("Root: ").append(root).append("\nFolders visited: ").append(visited)
                .append("\nRecognized media: ").append(media).append("\nNot in MediaStore: ").append(absent)
                .append("\nZero-byte: ").append(empty).append("\nDecoder/container/image warnings: ").append(bad)
                .append("\nUnreadable folders: ").append(unreadable).append("\n\n");
            for (String w : warnings) report.append(w).append("\n\n");
            if (warnings.isEmpty()) report.append("No suspicious files detected.\n");
            report.append("\nDecoder presence is not proof of playback. MediaExtractor may reject valid containers. ")
                .append("Only primary shared storage is scanned; removable SD cards may be omitted. ")
                .append("Google Photos' private database cannot be queried. No files modified.\n");
        } catch (Exception e) { report.append("Scan failed: ").append(e); }
        return report.toString();
    }
}
