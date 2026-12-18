package com.martinmimigames.simplefileexplorer;

import android.view.View;
import android.widget.TextView;
import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;

final class SelectionManager {
    private final MainActivity activity;
    SelectionManager(MainActivity activity) { this.activity = activity; }

    void selectFiles(File file) {
        if (!activity.currentSelectedFiles.contains(file)) {
            activity.currentSelectedFiles.add(file);
            activity.directoryAdapter.setSelectedPath(file.getPath(), true);
        } else {
            activity.currentSelectedFiles.remove(file);
            activity.directoryAdapter.setSelectedPath(file.getPath(), false);
        }
        if (activity.currentSelectedFiles.isEmpty()) {
            activity.currentState.changeTo(AppState.Mode.IDLE);
        } else {
            if (activity.currentState.mode != AppState.Mode.SELECT)
                activity.currentState.changeTo(AppState.Mode.SELECT);
            updateSelectionUi();
        }
    }

    private void updateSelectionUi() {
        int total = activity.directoryAdapter.getEntryCount();
        ((TextView) activity.findViewById(R.id.select_count)).setText(activity.currentSelectedFiles.size() + "/" + total);
        activity.findViewById(R.id.single_select_rename).setVisibility(activity.currentSelectedFiles.size() >= 1 ? View.VISIBLE : View.GONE);
    }


    /**
     * Loop call function for each entry item stored in mainListView.
     * Must be called in uiThread to avoid threading issues.
     *
     * @param forEachItemFunctionalInterface function to be run against each item in mainListView
     */
    void selectAllFiles() {
        java.util.HashSet<File> selected = new java.util.HashSet<>(activity.currentSelectedFiles);
        for (File file : activity.directoryAdapter.getEntries())
            if (selected.add(file)) activity.currentSelectedFiles.add(file);
        if (!activity.currentSelectedFiles.isEmpty()) {
            activity.currentState.changeTo(AppState.Mode.SELECT);
            activity.directoryAdapter.setSelected(activity.currentSelectedFiles);
            updateSelectionUi();
        }
    }

    void invertSelection() {
        java.util.HashSet<File> selected = new java.util.HashSet<>(activity.currentSelectedFiles);
        ArrayList<File> inverted = new ArrayList<>();
        for (File file : activity.directoryAdapter.getEntries())
            if (!selected.contains(file)) inverted.add(file);
        activity.currentSelectedFiles.clear();
        activity.currentSelectedFiles.addAll(inverted);
        if (activity.currentSelectedFiles.isEmpty()) {
            activity.currentState.changeTo(AppState.Mode.IDLE);
        } else {
            activity.currentState.changeTo(AppState.Mode.SELECT);
            activity.directoryAdapter.setSelected(activity.currentSelectedFiles);
            updateSelectionUi();
        }
    }


    /** Selects all visible entries between the last two selected files. */
    void selectBetweenLastTwo() {
        int count = activity.currentSelectedFiles.size();
        if (count < 2) {
            mg.utils.notify.ToastHelper.showShort(activity, "Select two items first");
            return;
        }
        File first = activity.currentSelectedFiles.get(count - 2);
        File second = activity.currentSelectedFiles.get(count - 1);
        int from = -1;
        int to = -1;
        for (int i = 0; i < activity.directoryAdapter.getCount(); i++) {
            File item = activity.directoryAdapter.getFile(i);
            if (item.equals(first)) from = i;
            if (item.equals(second)) to = i;
        }
        if (from < 0 || to < 0) return;
        for (int i = Math.min(from, to) + 1; i < Math.max(from, to); i++) {
            File item = activity.directoryAdapter.getFile(i);
            if (!activity.currentSelectedFiles.contains(item)) selectFiles(item);
        }
    }

}
