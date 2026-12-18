package com.martinmimigames.simplefileexplorer;

import android.os.Build;
import android.os.StatFs;
import android.view.View;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

/** Owns directory enumeration, rendering, filtering, and folder counts. */
final class DirectoryController {
    private final MainActivity activity;

    DirectoryController(MainActivity activity) {
        this.activity = activity;
    }

    void updateDirectoryView(final File folder, final int requestId) {
        if (!folderAccessible(folder)) {
            renderDirectory(folder, requestId, null, null);
            return;
        }

        final File[] items;
        try {
            File[] listed = folder.listFiles(file ->
                    activity.allowHiddenFileDisplay || !file.isHidden());
            if (listed == null) {
                renderDirectory(folder, requestId, null, null);
                return;
            }
            items = listed;
        } catch (SecurityException e) {
            renderDirectory(folder, requestId, null, null);
            return;
        }

        final Comparator<File> sorter = switch (activity.currentState.sorterName) {
            case AppState.Sorters.DESCENDING_MODIFIED_TIME_SORTER_TAG -> AppState.Sorters.DESCENDING_MODIFIED_TIME;
            case AppState.Sorters.DESCENDING_FILE_SIZE_TAG -> AppState.Sorters.DESCENDING_FILE_SIZE;
            default -> AppState.Sorters.DESCENDING_CHARACTER;
        };
        if (activity.currentState.sorterAscending) {
            Arrays.sort(items, (f1, f2) -> sorter.compare(f2, f1));
        } else {
            Arrays.sort(items, sorter);
        }

        if (Thread.currentThread().isInterrupted()
                || requestId != activity.directoryRequestId.get()) return;
        renderDirectory(folder, requestId, items, storageSummary(folder));
    }

    /** Attach the complete directory result in one UI-thread pass. */
    private void renderDirectory(final File folder, final int requestId,
                                 final File[] items, final String storageSummary) {
        activity.runOnUiThread(() -> {
            if (requestId != activity.directoryRequestId.get() || activity.isFinishing()) return;

            activity.findViewById(R.id.home_scroll).setVisibility(View.GONE);
            activity.findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            activity.directoryAdapter.setEntries(new ArrayList<>());
            activity.directoryStatus.setText("");
            activity.directoryStatus.setVisibility(View.GONE);
            activity.pendingStorageSummary = null;

            final String path = folder.getPath();
            final String shownName = folder.getName().isEmpty() ? path : folder.getName();
            ((TextView) activity.findViewById(R.id.title)).setText(shownName);
            activity.buildPathBar(path);

            addIdDialog("cutting/copying/deleting files...", 16, MainActivity.ONGOING_OPERATION_ID);
            if (activity.hasOperations == 0)
                activity.setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.GONE);

            if (items == null) {
                if (path.contains("Android/data") || path.contains("Android/obb")) {
                    addDialog("For Android 11 or higher, Android/data and Android/obb may be inaccessible.\\n", 16);
                } else {
                    addDialog("Access Denied", 16);
                }
                return;
            }

            ArrayList<File> entries = new ArrayList<>();
            for (File item : items) if (item.isDirectory()) entries.add(item);
            for (File item : items) if (item.isFile()) entries.add(item);
            activity.activeRenderRequest = requestId;
            activity.pendingStorageSummary = storageSummary;
            activity.directoryAdapter.setEntries(entries);
            activity.directoryAdapter.setFilter(
                    ((TextView) activity.findViewById(R.id.filter)).getText().toString());
            if (entries.isEmpty()) addDialog("Empty folder!", 16);
            ArrayList<File> folders = new ArrayList<>();
            for (File item : entries) if (item.isDirectory()) folders.add(item);
            loadFolderCounts(folders, requestId);
            appendStorageSummary();
        });
    }

    private void appendStorageSummary() {
        if (activity.pendingStorageSummary != null && !activity.pendingStorageSummary.isEmpty()) {
            String current = activity.directoryStatus.getText().toString();
            activity.directoryStatus.setText(current.isEmpty()
                    ? activity.pendingStorageSummary
                    : current + "\\n" + activity.pendingStorageSummary);
            activity.directoryStatus.setVisibility(View.VISIBLE);
            activity.pendingStorageSummary = null;
        }
    }

    private String storageSummary(final File folder) {
        if (Build.VERSION.SDK_INT < 9) return null;
        try {
            final StatFs stat = new StatFs(folder.getPath());
            final long available = Build.VERSION.SDK_INT >= 18
                    ? stat.getBlockSizeLong() * stat.getAvailableBlocksLong()
                    : (long) stat.getBlockSize() * stat.getAvailableBlocks();
            String info = "Available size: " + FileOperation.getReadableMemorySize(available);
            if (Build.VERSION.SDK_INT >= 18) {
                info += "\\nCapacity size: " + FileOperation.getReadableMemorySize(stat.getTotalBytes());
            }
            return info;
        } catch (Exception ignored) {
            return null;
        }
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
