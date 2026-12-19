package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.widget.Button;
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

    private Button menuRow(String text, Runnable action) {
        Button item = activity.newMenuButton(text);
        item.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        return item;
    }

    private View toggleRow(String text, boolean checked, BoolAction action) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        row.setBackgroundDrawable(activity.newButton("").getBackground());
        row.setPadding(activity.dp(16), 0, activity.dp(14), 0);
        TextView label = new TextView(activity);
        label.setText(text);
        label.setTextSize(18);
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

    void setupTopBar() {
        activity.findViewById(R.id.sidebar_button).setOnClickListener(v ->
                activity.setSidebarVisible(!activity.tabController.isSidebarOpen()));
        activity.findViewById(R.id.sidebar_scrim).setOnClickListener(v -> activity.setSidebarVisible(false));
        activity.findViewById(R.id.settings_back).setOnClickListener(v -> activity.setSettingsVisible(false));
        activity.findViewById(R.id.menu_button).setOnClickListener(v -> {
            if (activity.currentState.filePath == null) {
                activity.setSettingsVisible(true);
                return;
            }
            showListMenu();
        });

        activity.findViewById(R.id.search_button).setOnClickListener(v -> {
            android.widget.EditText filterBox = activity.findViewById(R.id.filter);
            if (filterBox.getVisibility() == View.VISIBLE) {
                activity.closeSearch();
            } else {
                activity.findViewById(R.id.title).setVisibility(View.GONE);
                filterBox.setVisibility(View.VISIBLE);
                activity.fadeIn(filterBox);
                filterBox.requestFocus();
                activity.setIcon(R.id.search_button, com.martinmimigames.simplefileexplorer.view.IconDrawable.CLOSE,
                        activity.foregroundColor());
            }
        });

        activity.findViewById(R.id.path_edit_button).setOnClickListener(v -> {
            android.widget.EditText input = activity.findViewById(R.id.path_input);
            if (input.getVisibility() == View.VISIBLE) {
                input.setVisibility(View.GONE);
                activity.findViewById(R.id.path_scroll).setVisibility(View.VISIBLE);
            } else {
                input.setText(activity.currentState.filePath == null ? "" : activity.currentState.filePath);
                activity.findViewById(R.id.path_scroll).setVisibility(View.GONE);
                input.setVisibility(View.VISIBLE);
                input.requestFocus();
            }
        });

        ((android.widget.EditText) activity.findViewById(R.id.path_input)).setOnEditorActionListener((tv, actionId, event) -> {
            File target = new File(tv.getText().toString().trim());
            if ((target.isDirectory() && activity.folderAccessible(target))
                    || (activity.rootEnabled && target.getPath().startsWith("/"))) {
                tv.setVisibility(View.GONE);
                activity.findViewById(R.id.path_scroll).setVisibility(View.VISIBLE);
                activity.listItem(target);
            } else {
                mg.utils.notify.ToastHelper.showShort(activity, "Not a folder");
            }
            return true;
        });

        ((android.widget.EditText) activity.findViewById(R.id.filter)).addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(android.text.Editable s) { activity.filter(); }
        });
    }

    void setupThemeMenu() {
        activity.findViewById(R.id.menu_reset_defaults).setOnClickListener(v -> {
            final int cleared = activity.fopen.clearDefaultApps();
            mg.utils.notify.ToastHelper.showShort(activity,
                    cleared == 0 ? "No default apps were set" : "Default apps cleared");
        });
        final TextView rootButton = activity.findViewById(R.id.menu_root_toggle);
        rootButton.setText("Root access: " + (activity.rootEnabled ? "On" : "Off"));
        rootButton.setOnClickListener(v -> activity.toggleRoot());
        final TextView themeButton = activity.findViewById(R.id.menu_toggle_theme);
        themeButton.setText("Theme: " + AppState.Theme.label(activity.currentState.theme));
        themeButton.setOnClickListener(v -> {
            activity.currentState.theme = AppState.Theme.next(activity.currentState.theme);
            themeButton.setText("Theme: " + AppState.Theme.label(activity.currentState.theme));
            activity.applyThemeChange();
        });
    }

    void setupSelectionMenus() {
        activity.findViewById(R.id.single_select_rename).setOnClickListener(v -> {
            android.widget.EditText box = activity.dialogs.renameDialog.findViewById(R.id.new_name);
            activity.dialogs.renameDialog.setTitle("Rename");
            if (activity.currentSelectedFiles.size() == 1)
                box.setHint(activity.currentSelectedFiles.get(0).getName());
            else
                box.setHint("example.txt -> example_1.txt, example_2.txt ...");
            box.setText("");
            activity.dialogs.renameDialog.findViewById(R.id.rename_error).setVisibility(View.GONE);
            activity.dialogs.renameDialog.show();
        });

        activity.findViewById(R.id.select_cut).setOnClickListener(v -> {
            activity.pasteController.setCut(true);
            activity.currentState.changeTo(AppState.Mode.PASTE);
        });
        activity.findViewById(R.id.select_copy).setOnClickListener(v -> {
            activity.pasteController.setCut(false);
            activity.currentState.changeTo(AppState.Mode.PASTE);
        });
        activity.findViewById(R.id.select_delete).setOnClickListener(v -> {
            StringBuilder list = new StringBuilder("Proceed with delete?\n");
            for (int i = 0; i < activity.currentSelectedFiles.size(); i++) {
                list.append(activity.currentSelectedFiles.get(i).getName());
                if (i < activity.currentSelectedFiles.size() - 1) list.append(",\n");
            }
            activity.dialogs.deleteConfirmationDialogContainer.deleteList.setText(list.toString());
            activity.dialogs.deleteConfirmationDialog.show();
        });
        activity.findViewById(R.id.select_cancel).setOnClickListener(v ->
                activity.currentState.changeTo(AppState.Mode.IDLE));
        activity.findViewById(R.id.select_all).setOnClickListener(v -> activity.selectionManager.selectAllFiles());
        activity.findViewById(R.id.select_range).setOnClickListener(v -> activity.selectionManager.selectBetweenLastTwo());
        activity.findViewById(R.id.select_invert).setOnClickListener(v -> activity.selectionManager.invertSelection());
        activity.findViewById(R.id.op_more).setOnClickListener(v -> showMoreDialog());
    }

    void showListMenu() {
        Dialog dialog = new PopupDialog(activity);
        dialog.setTitle("Menu");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams full = activity.menuParams();

        box.addView(menuRow("New Folder", () -> {
            dialog.dismiss();
            activity.dialogs.createDirectoryDialog.show();
        }), full);
        box.addView(menuRow("New Item", () -> {
            dialog.dismiss();
            activity.dialogs.createItemDialog.show();
        }), full);
        box.addView(new View(activity), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, activity.dp(6)));
        box.addView(toggleRow("Show Hidden", activity.allowHiddenFileDisplay, value -> {
            activity.allowHiddenFileDisplay = value;
            refreshList();
        }), full);
        box.addView(toggleRow("Folders first", activity.currentState.foldersFirst, value -> {
            activity.currentState.foldersFirst = value;
            refreshList();
        }), full);
        final Button sorter = menuRow("", null);
        final Runnable updateSorter = () -> {
            final int mode = activity.currentState.sortMode;
            sorter.setText("Sort by " + AppState.Sort.name(mode));
            final com.martinmimigames.simplefileexplorer.view.IconDrawable arrow =
                    new com.martinmimigames.simplefileexplorer.view.IconDrawable(
                            mode % 2 == 0 ? com.martinmimigames.simplefileexplorer.view.IconDrawable.TRIANGLE_UP
                                    : com.martinmimigames.simplefileexplorer.view.IconDrawable.TRIANGLE_DOWN,
                            activity.foregroundColor());
            arrow.setBounds(0, 0, activity.dp(22), activity.dp(22));
            sorter.setCompoundDrawables(null, null, arrow, null);
        };
        updateSorter.run();
        sorter.setOnClickListener(v -> {
            activity.currentState.sortMode = (activity.currentState.sortMode + 1) % AppState.Sort.COUNT;
            updateSorter.run();
            refreshList();
        });
        box.addView(sorter, full);
        dialog.setContentView(box);
        dialog.show();
    }

    void showMoreDialog() {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        final int count = activity.currentSelectedFiles.size();
        if (count == 1 && activity.currentSelectedFiles.get(0).isFile()) {
            final File target = activity.currentSelectedFiles.get(0);
            labels.add("Open with");
            actions.add(() -> {
                activity.fopen.openWith(target);
                activity.currentState.changeTo(AppState.Mode.IDLE);
            });
        }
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
        labels.add("Compress");
        actions.add(() -> mg.utils.notify.ToastHelper.showShort(activity, "Compress is not available yet"));
        if (count == 1) {
            final File target = activity.currentSelectedFiles.get(0);
            labels.add("Details");
            actions.add(() -> {
                activity.currentState.changeTo(AppState.Mode.IDLE);
                activity.dialogs.showDetails(target);
            });
        }

        if (activity.rootEnabled && count > 0) {
            final ArrayList<File> chosenFiles = new ArrayList<>(activity.currentSelectedFiles);
            labels.add("Change permissions");
            actions.add(() -> showPermissionsDialog(chosenFiles));
        }

        Dialog dialog = new PopupDialog(activity);
        dialog.setTitle("More");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.size(); i++) {
            Runnable action = actions.get(i);
            Button item = activity.newMenuButton(labels.get(i));
            item.setOnClickListener(v -> {
                dialog.dismiss();
                action.run();
            });
            box.addView(item, activity.menuParams());
        }
        dialog.setContentView(box);
        dialog.show();
    }

    /** chmod dialog (root only): nine checkboxes, the octal mode, and an option for folder contents */
    private void showPermissionsDialog(final ArrayList<File> files) {
        final String known = activity.directoryAdapter.getPermissions(files.get(0).getPath());
        final int start = RootShell.modeBits(known == null ? "rw-r--r--" : known);

        final Dialog dialog = new PopupDialog(activity);
        dialog.setTitle("Permissions");
        final LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(12), activity.dp(8), activity.dp(12), activity.dp(8));

        final TextView modeText = new TextView(activity);
        modeText.setTextSize(18);
        modeText.setPadding(0, 0, 0, activity.dp(6));

        final String[] who = {"Owner", "Group", "Others"};
        final String[] what = {"Read", "Write", "Exec"};
        final CheckBox[] boxes = new CheckBox[9];
        final Runnable update = () -> {
            int mode = 0;
            for (int i = 0; i < 9; i++) if (boxes[i].isChecked()) mode |= 1 << (8 - i);
            modeText.setText("Mode: " + String.format("%03o", mode)
                    + (files.size() > 1 ? "  (" + files.size() + " items)" : ""));
        };

        final LinearLayout header = new LinearLayout(activity);
        header.addView(new TextView(activity), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f));
        for (String name : what) {
            final TextView label = new TextView(activity);
            label.setText(name);
            label.setGravity(android.view.Gravity.CENTER);
            header.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        box.addView(header);
        for (int row = 0; row < 3; row++) {
            final LinearLayout line = new LinearLayout(activity);
            line.setGravity(android.view.Gravity.CENTER_VERTICAL);
            final TextView label = new TextView(activity);
            label.setText(who[row]);
            line.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f));
            for (int col = 0; col < 3; col++) {
                final int index = row * 3 + col;
                final CheckBox check = new CheckBox(activity);
                check.setChecked((start & (1 << (8 - index))) != 0);
                check.setOnCheckedChangeListener((b, checked) -> update.run());
                boxes[index] = check;
                final LinearLayout cell = new LinearLayout(activity);
                cell.setGravity(android.view.Gravity.CENTER);
                cell.addView(check);
                line.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            }
            box.addView(line);
        }
        box.addView(modeText);

        final CheckBox recursive = new CheckBox(activity);
        recursive.setText("Include folder contents");
        boolean anyFolder = false;
        for (File file : files) if (file.isDirectory()) anyFolder = true;
        if (anyFolder) box.addView(recursive);

        final Button apply = activity.newMenuButton("Apply");
        apply.setOnClickListener(v -> {
            int mode = 0;
            for (int i = 0; i < 9; i++) if (boxes[i].isChecked()) mode |= 1 << (8 - i);
            final int chosen = mode;
            final boolean deep = recursive.isChecked();
            dialog.dismiss();
            activity.executor.execute(() -> {
                final boolean ok = RootShell.chmod(files, chosen, deep);
                activity.runOnUiThread(() -> {
                    mg.utils.notify.ToastHelper.showShort(activity, ok ? "Permissions changed" : "Could not change permissions");
                    activity.currentState.changeTo(AppState.Mode.IDLE);
                    refreshList();
                });
            });
        });
        box.addView(apply, activity.menuParams());

        update.run();
        dialog.setContentView(box);
        dialog.show();
    }
}
