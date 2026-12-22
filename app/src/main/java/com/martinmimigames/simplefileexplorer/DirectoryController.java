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
        File[] items = null;
        if (folderAccessible(folder)) {
            try {
                items = folder.listFiles(file -> activity.allowHiddenFileDisplay || !file.isHidden());
            } catch (SecurityException ignored) {
            }
        }

        activity.archives.syncIfNeeded(folder);
        java.util.HashMap<String, String> permissions = null;
        if (activity.rootEnabled && !activity.archives.isCache(folder)) {
            // one root listing gives the permission strings, and the whole list where the app itself is locked out
            final ArrayList<RootFile> rootList = RootShell.list(folder);
            if (rootList != null) {
                permissions = new java.util.HashMap<>();
                final ArrayList<File> visible = new ArrayList<>();
                for (RootFile entry : rootList) {
                    permissions.put(entry.getPath(), entry.permissions);
                    if (activity.allowHiddenFileDisplay || !entry.isHidden()) visible.add(entry);
                }
                if (items == null) items = visible.toArray(new File[0]);
            }
        }

        if (items == null) {
            renderDirectory(folder, requestId, null, null);
            return;
        }

        final File[] sorted = sortItems(items);

        if (Thread.currentThread().isInterrupted()
                || requestId != activity.directoryRequestId.get()) return;
        renderDirectory(folder, requestId, sorted, permissions);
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

    /** names compare like a person reads them: name2 before name10, capitals no different from small letters */
    static int naturalCompare(final String x, final String y) {
        int i = 0, j = 0;
        while (i < x.length() && j < y.length()) {
            final char c = x.charAt(i), d = y.charAt(j);
            if (Character.isDigit(c) && Character.isDigit(d)) {
                int ei = i, ej = j;
                while (ei < x.length() && Character.isDigit(x.charAt(ei))) ei++;
                while (ej < y.length() && Character.isDigit(y.charAt(ej))) ej++;
                int si = i, sj = j;
                while (si < ei - 1 && x.charAt(si) == '0') si++;
                while (sj < ej - 1 && y.charAt(sj) == '0') sj++;
                final int lenX = ei - si, lenY = ej - sj;
                if (lenX != lenY) return lenX < lenY ? -1 : 1;
                for (int k = 0; k < lenX; k++) {
                    final char p = x.charAt(si + k), q = y.charAt(sj + k);
                    if (p != q) return p < q ? -1 : 1;
                }
                i = ei;
                j = ej;
            } else {
                final char p = Character.toLowerCase(c), q = Character.toLowerCase(d);
                if (p != q) return p < q ? -1 : 1;
                i++;
                j++;
            }
        }
        final int rest = (x.length() - i) - (y.length() - j);
        return rest != 0 ? (rest < 0 ? -1 : 1) : x.compareTo(y);
    }

    private static int compareLong(long a, long b) {
        return a < b ? -1 : (a == b ? 0 : 1);
    }

    private File[] sortItems(final File[] items) {
        return sortFiles(items, activity.currentState.sortMode, activity.currentState.foldersFirst);
    }

    /** the folder view's sorting, also used by the image viewer so both order pictures the same way */
    static File[] sortFiles(final File[] items, final int mode, final boolean foldersFirst) {
        final Entry[] entries = new Entry[items.length];
        for (int i = 0; i < items.length; i++) entries[i] = new Entry(items[i]);

        Arrays.sort(entries, (a, b) -> {
            if (foldersFirst && a.dir != b.dir) return a.dir ? -1 : 1;
            int result;
            switch (mode / 2) {
                case 0: result = compareLong(a.time, b.time); break;
                case 2: result = compareLong(a.size, b.size); break;
                default: result = 0;
            }
            if (result == 0) result = naturalCompare(a.name, b.name);
            return mode % 2 == 0 ? result : -result;
        });

        final File[] sorted = new File[entries.length];
        for (int i = 0; i < entries.length; i++) sorted[i] = entries[i].file;
        return sorted;
    }

    /** Attach the complete directory result in one UI-thread pass. */
    private void renderDirectory(final File folder, final int requestId, final File[] items,
                                 final java.util.Map<String, String> permissions) {
        activity.runOnUiThread(() -> {
            if (requestId != activity.directoryRequestId.get() || activity.isFinishing()) return;

            if (searchRoot != null && !folder.getPath().equals(searchRoot)) {
                searchRoot = null;
                searchGeneration.incrementAndGet();
                activity.closeSearch();
            }
            activity.findViewById(R.id.home_scroll).setVisibility(View.GONE);
            activity.findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            activity.applyFolderChrome();
            activity.findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            activity.directoryAdapter.setPermissions(permissions);
            activity.directoryAdapter.setEntries(new ArrayList<>());
            activity.directoryStatus.setText("");
            activity.directoryStatus.setVisibility(View.GONE);

            final String path = folder.getPath();
            final File shownFile = new File(activity.archives.toVirtual(path));
            final String shownName = shownFile.getName().isEmpty() ? shownFile.getPath() : shownFile.getName();
            ((TextView) activity.findViewById(R.id.title)).setText(activity.titleFor(shownName));
            activity.buildPathBar(path);
            activity.updateRootMode();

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
            activity.restoreScroll(activity.currentState.filePath);
            if (entries.isEmpty()) addDialog("Empty folder!", 16);
            filter();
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

    // ------------------------------------------------------------ recursive search

    private final java.util.concurrent.atomic.AtomicInteger searchGeneration =
            new java.util.concurrent.atomic.AtomicInteger();
    /** folder the current recursive search started in; null when no search results are showing */
    private String searchRoot;
    private final ArrayList<File> searchResults = new ArrayList<>();

    /** Called whenever the search box changes: searches the folder and everything below it. */
    void filter() {
        final String query = ((TextView) activity.findViewById(R.id.filter)).getText().toString();
        final String path = activity.currentState.filePath;
        searchGeneration.incrementAndGet(); // stops any search still running
        if (!query.isEmpty() && path != null && !MainActivity.RECENTS_PATH.equals(path)) {
            startSearch(new File(path), query.toLowerCase(Locale.getDefault()));
            return;
        }
        if (searchRoot != null) {
            // search was cleared: bring the normal folder listing back
            searchRoot = null;
            activity.directoryAdapter.setSearchBase(null);
            activity.directoryStatus.setVisibility(View.GONE);
            if (path != null) activity.listItem(new File(path), false);
            return;
        }
        activity.directoryAdapter.setFilter(query);
    }

    private void startSearch(final File root, final String query) {
        searchRoot = root.getPath();
        activity.directoryAdapter.setSearchBase(searchRoot);
        final int generation = searchGeneration.get();
        searchResults.clear();
        activity.directoryAdapter.setFilter("");
        activity.directoryAdapter.replaceEntries(new ArrayList<>());
        addDialog("Loading...", 16);

        activity.executor.execute(() -> {
            final boolean showHidden = activity.allowHiddenFileDisplay;
            final java.util.ArrayDeque<File> queue = new java.util.ArrayDeque<>();
            final ArrayList<File> batch = new ArrayList<>();
            long lastFlush = System.currentTimeMillis();
            queue.add(root);
            while (!queue.isEmpty()) {
                if (generation != searchGeneration.get() || Thread.currentThread().isInterrupted()) return;
                final File dir = queue.poll();
                final File[] children;
                try {
                    children = dir.listFiles();
                } catch (SecurityException e) {
                    continue;
                }
                if (children == null) continue;
                for (File child : children) {
                    if (!showHidden && child.isHidden()) continue;
                    if (child.getName().toLowerCase(Locale.getDefault()).contains(query)) batch.add(child);
                    if (child.isDirectory() && !isSymlink(child)) queue.add(child);
                }
                final long now = System.currentTimeMillis();
                if (!batch.isEmpty() && now - lastFlush > 200) {
                    publishResults(generation, new ArrayList<>(batch), false);
                    batch.clear();
                    lastFlush = now;
                }
            }
            publishResults(generation, new ArrayList<>(batch), true);
        });
    }

    private static boolean isSymlink(File dir) {
        try {
            return !dir.getCanonicalPath().equals(dir.getAbsolutePath());
        } catch (java.io.IOException e) {
            return true;
        }
    }

    /** Adds found items to the list, keeping it sorted by name A-Z. */
    private void publishResults(final int generation, final ArrayList<File> found, final boolean done) {
        activity.runOnUiThread(() -> {
            if (generation != searchGeneration.get() || activity.isFinishing()) return;
            if (!found.isEmpty()) {
                searchResults.addAll(found);
                java.util.Collections.sort(searchResults, (a, b) -> {
                    int result = a.getName().compareToIgnoreCase(b.getName());
                    return result != 0 ? result : a.getPath().compareTo(b.getPath());
                });
                activity.directoryAdapter.replaceEntries(searchResults);
            }
            if (!done) return;
            if (searchResults.isEmpty()) addDialog("No results", 16);
            else activity.directoryStatus.setVisibility(View.GONE);
        });
    }
}
