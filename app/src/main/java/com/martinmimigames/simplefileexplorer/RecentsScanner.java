package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;

/**
 * Finds files that appeared on the device within the last few days, newest first.
 *
 * Plain java.io.File cannot read a real creation time, so on Android 3.0+ this asks the media
 * database when each file was added (close to when it was created or downloaded). Older
 * systems fall back to walking the storage and using the last modified time.
 */
final class RecentsScanner {
    static final int MAX_RESULTS = 1000;
    private static final int MAX_VISITED = 200000;
    private static final int MAX_DEPTH = 12;

    private static final class Entry {
        final File file;
        final long time;

        Entry(File file, long time) {
            this.file = file;
            this.time = time;
        }
    }

    /** the media database lookup lives in its own class so old systems never load it */
    private static final class MediaDatabase {
        static ArrayList<Entry> query(Context context, long cutoffMs, boolean showHidden) {
            final Uri uri = MediaStore.Files.getContentUri("external");
            final Cursor cursor = context.getContentResolver().query(uri,
                    new String[]{"_data", "date_added"},
                    "date_added >= ?",
                    new String[]{String.valueOf(cutoffMs / 1000)},
                    "date_added DESC");
            if (cursor == null) return null;
            final ArrayList<Entry> out = new ArrayList<>();
            try {
                while (cursor.moveToNext() && out.size() < MAX_RESULTS) {
                    final String path = cursor.getString(0);
                    if (path == null || skip(path, showHidden)) continue;
                    final File file = new File(path);
                    if (!file.isFile()) continue;
                    // some phones store date_added in milliseconds, and a rescan stamps old files with today
                    long added = cursor.getLong(1);
                    if (added < 100000000000L) added *= 1000L;
                    final long modified = file.lastModified();
                    if (modified < 31536000000L) continue; // no real date: it is not a new file
                    out.add(new Entry(file, Math.min(added, modified)));
                }
            } finally {
                cursor.close();
            }
            return out;
        }
    }

    static ArrayList<File> scan(final Context context, final int days, final boolean showHidden) {
        final long cutoffMs = System.currentTimeMillis() - days * 86400000L;
        ArrayList<Entry> found = null;
        if (Build.VERSION.SDK_INT >= 11) {
            try {
                found = MediaDatabase.query(context, cutoffMs, showHidden);
            } catch (Exception ignored) {
            }
        }
        if (found == null) found = walkStorages(context, cutoffMs, showHidden);

        for (int i = found.size() - 1; i >= 0; i--) if (found.get(i).time < cutoffMs) found.remove(i);
        Collections.sort(found, new Comparator<Entry>() {
            @Override
            public int compare(Entry a, Entry b) {
                return a.time < b.time ? 1 : (a.time == b.time ? 0 : -1);
            }
        });
        final ArrayList<File> files = new ArrayList<>(found.size());
        for (final Entry entry : found) files.add(entry.file);
        return files;
    }

    /** app data folders and hidden paths are noise in a list of new files */
    private static boolean skip(final String path, final boolean showHidden) {
        if (path.contains("/Android/data/") || path.contains("/Android/obb/")) return true;
        return !showHidden && path.contains("/.");
    }

    private static ArrayList<Entry> walkStorages(final Context context, final long cutoffMs, final boolean showHidden) {
        final ArrayList<Entry> out = new ArrayList<>();
        final int[] budget = {MAX_VISITED};
        for (final File root : FileOperation.getAllStorages(context))
            walk(root, cutoffMs, showHidden, out, budget, 0);
        return out;
    }

    private static void walk(final File dir, final long cutoffMs, final boolean showHidden,
                             final ArrayList<Entry> out, final int[] budget, final int depth) {
        final File[] children = dir.listFiles();
        if (children == null) return;
        for (final File child : children) {
            if (budget[0]-- <= 0 || out.size() >= MAX_RESULTS) return;
            final String name = child.getName();
            if (!showHidden && name.startsWith(".")) continue;
            if (child.isDirectory()) {
                if (depth < MAX_DEPTH && !name.equals("Android"))
                    walk(child, cutoffMs, showHidden, out, budget, depth + 1);
            } else {
                final long time = child.lastModified();
                if (time >= cutoffMs) out.add(new Entry(child, time));
            }
        }
    }
}
