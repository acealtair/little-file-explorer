package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

/** Builds context menus and selection's More menu. */
final class MenuController {
    private final MainActivity activity;

    MenuController(MainActivity activity) {
        this.activity = activity;
    }

    private interface BoolAction {
        void run(boolean value);
    }

    private void refreshList() {
        if (activity.currentState.filePath != null)
            activity.listItem(activity.currentState.filePath);
    }

    private TextView menuRow(String text, Runnable action) {
        TextView item = new TextView(activity);
        item.setText(text);
        item.setTextSize(17);
        item.setPadding(activity.dp(20), activity.dp(14), activity.dp(20), activity.dp(14));
        item.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        return item;
    }

    private View toggleRow(String text, boolean checked, BoolAction action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setPadding(activity.dp(20), activity.dp(6), activity.dp(14), activity.dp(6));
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(17);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        CheckBox box = new CheckBox(activity);
        box.setChecked(checked);
        box.setClickable(false);
        box.setFocusable(false);
        row.addView(box);
        row.setClickable(true);
        row.setOnClickListener(v -> {
            box.toggle();
            action.run(box.isChecked());
        });
        return row;
    }

    void showListMenu() {
        Dialog dialog = new Dialog(activity, activity.getCurrentDialogTheme());
        dialog.setTitle("Menu");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams full = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);

        box.addView(menuRow("New Folder", () -> {
            dialog.dismiss();
            activity.dialogs.createDirectoryDialog.show();
        }), full);
        box.addView(menuRow("New Item", () -> {
            dialog.dismiss();
            activity.dialogs.createItemDialog.show();
        }), full);
        box.addView(new View(activity), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, activity.dp(8)));
        box.addView(toggleRow("Show Hidden", activity.allowHiddenFileDisplay, value -> {
            activity.allowHiddenFileDisplay = value;
            refreshList();
        }), full);
        box.addView(toggleRow("Folders first", activity.currentState.foldersFirst, value -> {
            activity.currentState.foldersFirst = value;
            refreshList();
        }), full);
        TextView sorter = menuRow("Sort by " + AppState.Sort.label(activity.currentState.sortMode), null);
        sorter.setOnClickListener(v -> {
            activity.currentState.sortMode = (activity.currentState.sortMode + 1) % AppState.Sort.COUNT;
            sorter.setText("Sort by " + AppState.Sort.label(activity.currentState.sortMode));
            refreshList();
        });
        box.addView(sorter, full);
        dialog.setContentView(box);
        dialog.show();
    }

    void showMoreDialog() {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.DONUT) {
            labels.add("Share");
            actions.add(() -> {
                activity.fopen.share(activity.getSelectedFiles());
                activity.currentState.changeTo(AppState.Mode.IDLE);
            });
        }
        int marked = 0;
        for (File file : activity.currentSelectedFiles)
            if (activity.bookmarks.contains(file.getPath())) marked++;
        int selectedCount = activity.currentSelectedFiles.size();
        if (selectedCount > 0 && (marked == 0 || marked == selectedCount)) {
            boolean remove = marked > 0;
            labels.add(selectedCount == 1 ? (remove ? "Remove bookmark" : "Bookmark")
                    : (remove ? "Remove bookmarks" : "Bookmark all"));
            ArrayList<File> chosen = new ArrayList<>(activity.currentSelectedFiles);
            actions.add(() -> {
                activity.setBookmarked(chosen, !remove);
                activity.currentState.changeTo(AppState.Mode.IDLE);
            });
        }
        if (selectedCount == 1) {
            labels.add("Copy path");
            actions.add(activity::copyFilePath);
        }
        labels.add("Invert selection");
        actions.add(activity.selectionManager::invertSelection);

        Dialog dialog = new Dialog(activity, activity.getCurrentDialogTheme());
        dialog.setTitle("More");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.size(); i++) {
            Runnable action = actions.get(i);
            TextView item = new TextView(activity);
            item.setText(labels.get(i));
            item.setTextSize(17);
            item.setPadding(activity.dp(20), activity.dp(14), activity.dp(20), activity.dp(14));
            item.setOnClickListener(v -> {
                dialog.dismiss();
                action.run();
            });
            box.addView(item, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        dialog.setContentView(box);
        dialog.show();
    }
}
