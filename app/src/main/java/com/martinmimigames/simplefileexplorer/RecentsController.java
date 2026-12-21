package com.martinmimigames.simplefileexplorer;

import android.view.View;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

/** Builds the Recents pseudo-directory and scans recently added files. */
final class RecentsController {
    private final MainActivity activity;

    RecentsController(MainActivity activity) {
        this.activity = activity;
    }

    void show(boolean record) {
        if (record) activity.pushHistory(MainActivity.RECENTS_PATH);
        final int requestId = activity.directoryRequestId.incrementAndGet();
        activity.currentState.filePath = MainActivity.RECENTS_PATH;
        activity.currentState.parent = null;

        activity.runOnUiThread(() -> {
            if (requestId != activity.directoryRequestId.get() || activity.isFinishing()) return;
            ((TextView) activity.findViewById(R.id.filter)).setText("");
            activity.findViewById(R.id.sidebar_button).setVisibility(View.VISIBLE);
            ((TextView) activity.findViewById(R.id.title)).setGravity(android.view.Gravity.LEFT | android.view.Gravity.CENTER_VERTICAL);
            activity.findViewById(R.id.home_scroll).setVisibility(View.GONE);
            activity.findViewById(R.id.list_scroll).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.path_bar).setVisibility(View.VISIBLE);
            activity.findViewById(R.id.path_edit_button).setVisibility(View.INVISIBLE);
            activity.findViewById(R.id.menu_button).setVisibility(View.INVISIBLE);
            activity.setMenuSlot(false);
            activity.directoryAdapter.setDimHidden(false);
            activity.findViewById(R.id.search_button).setVisibility(View.VISIBLE);
            activity.directoryAdapter.setEntries(new ArrayList<>());
            activity.directoryStatus.setText("");
            activity.directoryStatus.setVisibility(View.GONE);
            ((TextView) activity.findViewById(R.id.title)).setText("Recents");
            activity.buildPathBar(MainActivity.RECENTS_PATH);
        });

        activity.executor.execute(() -> {
            ArrayList<File> found = RecentsScanner.scan(activity, activity.recentsDays, true);
            activity.runOnUiThread(() -> {
                if (requestId != activity.directoryRequestId.get() || activity.isFinishing()) return;
                activity.activeRenderRequest = requestId;
                activity.directoryAdapter.setEntries(found);
                activity.restoreScroll(MainActivity.RECENTS_PATH);
                activity.directoryAdapter.setFilter(
                        ((TextView) activity.findViewById(R.id.filter)).getText().toString());
                if (found.isEmpty()) {
                    activity.directoryStatus.setText("No new files in the last " + activity.recentsDays
                            + (activity.recentsDays == 1 ? " day" : " days"));
                    activity.directoryStatus.setTextSize(16);
                    activity.directoryStatus.setVisibility(View.VISIBLE);
                }
            });
        });
    }
}
