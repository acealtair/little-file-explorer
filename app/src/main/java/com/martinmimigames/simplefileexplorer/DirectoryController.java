package com.martinmimigames.simplefileexplorer;

import android.view.View;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

/** Owns directory enumeration, rendering, filtering, and folder counts. */
final class DirectoryController {
    private final MainActivity activity;

    DirectoryController(MainActivity activity) {
        this.activity = activity;
    }

    void updateDirectoryView(final File folder, final int requestId) {
        if (!folderAccessible(folder)) {
            renderDirectory(folder, requestId, null);
            return;
        }

        final File[] items;
        try {
            File[] listed = folder.listFiles(file ->
                    activity.allowHiddenFileDisplay || !file.isHidden());
            if (listed == null) {
                renderDirectory(folder, requestId, null);
                return;
            }
            items = listed;
        } catch (SecurityException e) {
            renderDirectory(folder, requestId, null);
            return;
        }

        final File[] sorted = sortItems(items);

        if (Thread.currentThread().isInterrupted()
                || requestId != activity.directoryRequestId.get()) return;
        renderDirectory(folder, requestId, sorted);
    }


    /** one directory entry with its sort keys read once, so sorting does not stat files repeatedly */
    private static final class Entry {
        final File file;
        final boolean dir;
        final String name;
        final long size;
        final long time;

        Entry(File file) {
            this.file = file;
            dir = file.isDirectory();
            name = file.getName().toLowerCase(Locale.getDefault());
            size = dir ? 0 : file.length();
            time = file.lastModified();
        }
    }

    private static int compareLong(long a, long b) {
        return a < b ? -1 : (a == b ? 0 : 1);
    }

    private File[] sortItems(final File[] items) {
        final Entry[] entries = new Entry[items.length];
        for (int i = 0; i < items.length; i++) entries[i] = new Entry(items[i]);

        final int mode = activity.currentState.sortMode;
        final boolean foldersFirst = activity.currentState.foldersFirst;
        Arrays.sort(entries, (a, b) -> {
            if (foldersFirst && a.dir != b.dir) return a.dir ? -1 : 1;
            int result;
            switch (mode / 2) {
                case 0: result = compareLong(a.time, b.time); break;
                case 2: result = compareLong(a.size, b.size); break;
                default: result = 0;
            }
            if (result == 0) result = a.name.compareTo(b.name);
            return mode % 2 == 0 ? result : -result;
        });

        final File[] sorted = new File[entries.length];
        for (int i = 0; i < entries.length; i++) sorted[i] = entries[i].file;
        return sorted;
    }

    /** Attach the complete directory result in one UI-thread pass. */
    private void renderDirectory(final File folder, final int requestId, final File[] items) {
        activity.runOnUiThread(() -> {
            if (requestId != activity.directoryRequestId.get() || activity.isFinishing()) return;

            activity.findViewById(R.id.home_scroll).setVisibility(View.GONE);
            activity.findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            activity.applyFolderChrome();
            activity.findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            activity.directoryAdapter.setEntries(new ArrayList<>());
            activity.directoryStatus.setText("");
            activity.directoryStatus.setVisibility(View.GONE);

            final String path = folder.getPath();
            final String shownName = folder.getName().isEmpty() ? path : folder.getName();
            ((TextView) activity.findViewById(R.id.title)).setText(shownName);
            activity.buildPathBar(path);

            addIdDialog("cutting/copying/deleting files...", 16, MainActivity.ONGOING_OPERATION_ID);
            if (activity.hasOperations == 0)
                activity.setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.GONE);

            if (items == null) {
                if (path.contains("Android/data") || path.contains("Android/obb")) {
                    addDialog("For Android 11 or higher, Android/data and Android/obb may be inaccessible.", 16);
                } else {
                    addDialog("Access Denied", 16);
                }
                return;
            }

            ArrayList<File> entries = new ArrayList<>(Arrays.asList(items));
            activity.activeRenderRequest = requestId;
            activity.directoryAdapter.setEntries(entries);
            activity.directoryAdapter.setFilter(
                    ((TextView) activity.findViewById(R.id.filter)).getText().toString());
            if (entries.isEmpty()) addDialog("Empty folder!", 16);
            ArrayList<File> folders = new ArrayList<>();
            for (File item : entries) if (item.isDirectory()) folders.add(item);
            loadFolderCounts(folders, requestId);
        });
    }

    private void addIdDialog(final String dialog, final int textSize, final int id) {
        if (id == MainActivity.ONGOING_OPERATION_ID) {
            activity.operationStatus.setText(dialog);
            activity.operationStatus.setTextSize(textSize);
            activity.operationStatus.setVisibility(View.VISIBLE);
        } else {
            addDialog(dialog, textSize);
        }
    }

    private void addDialog(final String dialog, final int textSize) {
        activity.directoryStatus.setText(dialog);
        activity.directoryStatus.setTextSize(textSize);
        activity.directoryStatus.setVisibility(View.VISIBLE);
    }

    boolean folderAccessible(final File folder) {
        try {
            return folder.canRead();
        } catch (SecurityException e) {
            return false;
        }
    }

    private void loadFolderCounts(final ArrayList<File> folders, final int requestId) {
        if (folders.isEmpty()) return;
        activity.executor.execute(() -> {
            final java.util.HashMap<String, Integer> counts = new java.util.HashMap<>();
            for (File folder : folders) {
                if (requestId != activity.directoryRequestId.get()
                        || Thread.currentThread().isInterrupted()) return;
                try {
                    File[] children = folder.listFiles();
                    if (children != null) counts.put(folder.getPath(), children.length);
                } catch (SecurityException ignored) { }
            }
            activity.runOnUiThread(() -> {
                if (requestId == activity.directoryRequestId.get() && !activity.isFinishing())
                    activity.directoryAdapter.setChildCounts(counts);
            });
        });
    }

    void filter() {
        activity.directoryAdapter.setFilter(
                ((TextView) activity.findViewById(R.id.filter)).getText().toString());
    }
}
