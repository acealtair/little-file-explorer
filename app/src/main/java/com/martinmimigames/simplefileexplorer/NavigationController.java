package com.martinmimigames.simplefileexplorer;

import android.view.View;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

/** Coordinates navigation, back history, and home/folder transitions. */
final class NavigationController {
    private final MainActivity activity;

    NavigationController(MainActivity activity) {
        this.activity = activity;
    }

    void pushHistory(String newPath) {
        String current = activity.currentState.filePath == null ? "" : activity.currentState.filePath;
        if (current.equals(newPath)) return;
        synchronized (activity.history) {
            activity.history.add(current);
            if (activity.history.size() > 100) activity.history.remove(0);
        }
    }

    boolean goBack() {
        final String target;
        synchronized (activity.history) {
            if (activity.history.isEmpty()) return false;
            target = activity.history.remove(activity.history.size() - 1);
        }
        if (target.isEmpty()) showHome(false);
        else listItem(new File(target), false);
        return true;
    }

    void listItem(String path) {
        listItem(new File(path), true);
    }

    void listItem(File folder) {
        listItem(folder, true);
    }

    void listItem(File folder, boolean record) {
        if (MainActivity.RECENTS_PATH.equals(folder.getPath())) {
            activity.findViewById(R.id.readonly_banner).setVisibility(View.GONE);
            activity.recentsController.show(record);
            return;
        }
        if (activity.archives.intercept(folder, record)) return;
        if (record) pushHistory(folder.getPath());
        final boolean pathChanged = !folder.getPath().equals(activity.currentState.filePath);
        final int requestId = activity.directoryRequestId.incrementAndGet();
        activity.currentState.parent = new File(activity.archives.toVirtual(folder.getPath())).getParentFile();
        activity.currentState.filePath = folder.getPath();

        activity.runOnUiThread(() -> {
            if (requestId != activity.directoryRequestId.get() || activity.isFinishing()) return;
            if (pathChanged) ((TextView) activity.findViewById(R.id.filter)).setText("");
            activity.findViewById(R.id.home_scroll).setVisibility(View.GONE);
            activity.findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            activity.applyFolderChrome();
            activity.findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            activity.directoryAdapter.setEntries(new ArrayList<>());
            activity.directoryStatus.setText("");
            activity.directoryStatus.setVisibility(View.GONE);
            activity.findViewById(R.id.readonly_banner).setVisibility(
                    activity.archives.isReadOnly(folder) ? View.VISIBLE : View.GONE);
            final File shownFile = new File(activity.archives.toVirtual(folder.getPath()));
            String shownName = shownFile.getName().isEmpty() ? shownFile.getPath() : shownFile.getName();
            ((TextView) activity.findViewById(R.id.title)).setText(activity.titleFor(shownName));
            activity.findViewById(R.id.sidebar_button).setVisibility(View.VISIBLE);
            ((TextView) activity.findViewById(R.id.title)).setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
            activity.findViewById(R.id.title).setPadding(0, 0, 0, 0);
            activity.buildPathBar(folder.getPath());
        });
        activity.executor.execute(() -> activity.updateDirectoryView(folder, requestId));
    }

    void showHome(boolean record) {
        if (record) pushHistory("");
        activity.directoryRequestId.incrementAndGet();
        activity.runOnUiThread(() -> {
            activity.currentState.changeTo(AppState.Mode.IDLE);
            activity.currentState.filePath = null;
            activity.findViewById(R.id.readonly_banner).setVisibility(View.GONE);
            activity.currentState.parent = null;
            ((TextView) activity.findViewById(R.id.title)).setText("Files");
            // Home has no Home button; the title sits at the right
            activity.findViewById(R.id.sidebar_button).setVisibility(View.GONE);
            ((TextView) activity.findViewById(R.id.title)).setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
            activity.findViewById(R.id.title).setPadding(activity.dp(12), 0, 0, 0);
            activity.findViewById(R.id.path_bar).setVisibility(View.GONE);
            activity.setMenuSlot(true);
            activity.findViewById(R.id.menu_button).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.search_button).setVisibility(View.INVISIBLE);
            activity.closeSearch();
            activity.directoryAdapter.setDimHidden(true);
            activity.buildPathBar(null);
            activity.updateRootMode();
            activity.homePage.build();
            activity.findViewById(R.id.list_scroll).setVisibility(View.GONE);
            activity.findViewById(R.id.home_scroll).setVisibility(View.VISIBLE);
        });
    }
}
