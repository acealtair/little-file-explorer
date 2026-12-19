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
            if (target.isDirectory() && activity.folderAccessible(target)) {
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
        ((TextView) activity.findViewById(R.id.menu_toggle_theme)).setText("Theme: " + switch (activity.currentState.theme) {
            case AppState.Theme.LIGHT_THEME -> "Light";
            case AppState.Theme.SYSTEM_THEME -> "System";
            default -> "Dark";
        });
        activity.findViewById(R.id.menu_toggle_theme).setOnClickListener(v -> {
            activity.currentState.theme = switch (activity.currentState.theme) {
                case AppState.Theme.LIGHT_THEME -> AppState.Theme.DARK_THEME;
                case AppState.Theme.DARK_THEME -> (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.FROYO)
                        ? AppState.Theme.SYSTEM_THEME : AppState.Theme.LIGHT_THEME;
                default -> AppState.Theme.LIGHT_THEME;
            };
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.HONEYCOMB) {
                activity.setTheme(activity.currentState.theme == AppState.Theme.LIGHT_THEME
                        ? R.style.app_theme_light : R.style.app_theme_default);
                activity.recreate();
            } else {
                mg.utils.notify.ToastHelper.showShort(activity, "relaunch app to apply");
            }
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
}
