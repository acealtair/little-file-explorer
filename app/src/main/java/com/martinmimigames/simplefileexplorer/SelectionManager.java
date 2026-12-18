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
        if (!currentSelectedFiles.contains(file)) {
            currentSelectedFiles.add(file);
            directoryAdapter.setSelectedPath(file.getPath(), true);
        } else {
            currentSelectedFiles.remove(file);
            directoryAdapter.setSelectedPath(file.getPath(), false);
        }
        if (currentSelectedFiles.isEmpty()) {
            currentState.changeTo(AppState.Mode.IDLE);
        } else {
            if (currentState.mode != AppState.Mode.SELECT)
                currentState.changeTo(AppState.Mode.SELECT);
            updateSelectionUi();
        }
    }

    private void updateSelectionUi {
        int total = directoryAdapter.getEntryCount();
        ((TextView) findViewById(R.id.select_count)).setText(currentSelectedFiles.size() + "/" + total);
        findViewById(R.id.single_select_rename).setVisibility(currentSelectedFiles.size() == 1 ? View.VISIBLE : View.GONE);
    }


    /**
     * Loop call function for each entry item stored in mainListView.
     * Must be called in uiThread to avoid threading issues.
     *
     * @param forEachItemFunctionalInterface function to be run against each item in mainListView
     */
    void selectAllFiles() {
        java.util.HashSet<File> selected = new java.util.HashSet<>(currentSelectedFiles);
        for (File file : directoryAdapter.getEntries())
            if (selected.add(file)) currentSelectedFiles.add(file);
        if (!currentSelectedFiles.isEmpty()) {
            currentState.changeTo(AppState.Mode.SELECT);
            directoryAdapter.setSelected(currentSelectedFiles);
            updateSelectionUi();
        }
    }

    void invertSelection() {
        java.util.HashSet<File> selected = new java.util.HashSet<>(currentSelectedFiles);
        ArrayList<File> inverted = new ArrayList<>();
        for (File file : directoryAdapter.getEntries())
            if (!selected.contains(file)) inverted.add(file);
        currentSelectedFiles.clear();
        currentSelectedFiles.addAll(inverted);
        if (currentSelectedFiles.isEmpty()) {
            currentState.changeTo(AppState.Mode.IDLE);
        } else {
            currentState.changeTo(AppState.Mode.SELECT);
            directoryAdapter.setSelected(currentSelectedFiles);
            updateSelectionUi();
        }
    }


}
