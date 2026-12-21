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

    /** what was copied or cut; it stays while the person moves between folders, Recents, Home and viewers */
    final java.util.ArrayList<File> clipboard = new java.util.ArrayList<>();

    void setCut(boolean cut) {
        this.cut = cut;
    }

    /** takes the current selection onto the clipboard */
    void take(final boolean cutting) {
        cut = cutting;
        clipboard.clear();
        clipboard.addAll(activity.currentSelectedFiles);
    }

    void setup() {
        activity.findViewById(R.id.paste_paste).setOnClickListener(v -> {
            if (activity.currentState.filePath == null
                    || MainActivity.RECENTS_PATH.equals(activity.currentState.filePath)) {
                Utils.showShort(activity, "Open a folder to paste into");
                return;
            }
            if (activity.archives.isReadOnly(new File(activity.currentState.filePath))) {
                Utils.showShort(activity, "Read Only!");
                return;
            }
            final File[] selectedFiles = clipboard.toArray(new File[0]);
            final String dst = activity.currentState.filePath;
            final boolean moving = cut;
            clipboard.clear();
            activity.currentState.changeTo(AppState.Mode.IDLE);
            Operations.run(activity, moving ? "Moving" : "Copying", false, progress -> {
                long total = 0;
                for (File file : selectedFiles) total += FileOperation.weight(file);
                progress.total = Math.max(1, total);
                for (File file : selectedFiles) {
                    if (progress.cancelled) break;
                    progress.label = file.getName();
                    final File target = new File(dst, file.getName());
                    if (moving) FileOperation.move(file, target);
                    else FileOperation.copy(file, target);
                }
            }, ok -> activity.listItem(activity.currentState.filePath));
        });
        activity.findViewById(R.id.paste_cancel)
                .setOnClickListener(v -> {
                    clipboard.clear();
                    activity.currentState.changeTo(AppState.Mode.IDLE);
                });
    }
}
