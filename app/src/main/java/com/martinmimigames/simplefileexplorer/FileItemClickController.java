package com.martinmimigames.simplefileexplorer;

import android.view.View;

import com.martinmimigames.simplefileexplorer.view.ItemView;

import java.io.File;

/** Handles taps and long presses on file-list rows. */
final class FileItemClickController implements View.OnClickListener, View.OnLongClickListener {
    private final MainActivity activity;

    FileItemClickController(MainActivity activity) {
        this.activity = activity;
    }

    @Override
    public void onClick(View view) {
        File file = ((ItemView) view).file;
        if (!activity.checkPermission()) return;

        if (activity.currentState.mode == AppState.Mode.SELECT) {
            activity.selectionManager.selectFiles(file);
        } else if (file.isDirectory()) {
            activity.listItem(file);
        } else {
            activity.openFile(file);
        }
    }

    @Override
    public boolean onLongClick(View view) {
        if (activity.fopen.isRequestDocument || (activity.archives.isArchiveMode() && !activity.archives.isArchiveWritable())) return true;
        if (activity.currentState.mode == AppState.Mode.IDLE
                || activity.currentState.mode == AppState.Mode.SELECT) {
            activity.currentState.changeTo(AppState.Mode.SELECT);
            File file = ((ItemView) view).file;
            activity.selectionManager.selectFiles(file);
        }
        return true;
    }
}
