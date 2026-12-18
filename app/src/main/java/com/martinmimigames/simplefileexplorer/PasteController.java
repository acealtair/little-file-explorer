package com.martinmimigames.simplefileexplorer;

import android.view.View;

import java.io.File;

/** Runs queued copy and move operations from the paste bar. */
final class PasteController {
    private final MainActivity activity;
    private boolean cut;

    PasteController(MainActivity activity) {
        this.activity = activity;
    }

    void setCut(boolean cut) {
        this.cut = cut;
    }

    void setup() {
        activity.findViewById(R.id.paste_paste).setOnClickListener(v -> {
            if (activity.currentState.filePath == null
                    || MainActivity.RECENTS_PATH.equals(activity.currentState.filePath)) {
                mg.utils.notify.ToastHelper.showShort(activity, "Open a folder to paste into");
                return;
            }
            activity.executor.execute(() -> {
                final int currentOperation = activity.hasOperations + 1;
                activity.hasOperations = currentOperation;
                if (activity.findViewById(MainActivity.ONGOING_OPERATION_ID) != null)
                    activity.setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.VISIBLE);

                File[] selectedFiles = activity.getSelectedFiles();
                String dst = activity.currentState.filePath;
                activity.currentState.changeTo(AppState.Mode.IDLE);

                for (File file : selectedFiles) {
                    File target = new File(dst, file.getName());
                    if (cut) FileOperation.move(file, target);
                    else FileOperation.copy(file, target);
                }

                if (activity.hasOperations == currentOperation)
                    activity.hasOperations = 0;
                if (activity.findViewById(MainActivity.ONGOING_OPERATION_ID) != null)
                    activity.setViewVisibility(MainActivity.ONGOING_OPERATION_ID, View.GONE);

                activity.listItem(activity.currentState.filePath);
            });
        });
        activity.findViewById(R.id.paste_cancel)
                .setOnClickListener(v -> activity.currentState.changeTo(AppState.Mode.IDLE));
    }
}
