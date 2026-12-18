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


}
