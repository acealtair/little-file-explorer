package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.view.ViewGroup;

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
        TextView item = activity.newListRow(text);
        item.setOnClickListener(v -> {
            if (action != null) action.run();
        });
        return item;
    }

    private View toggleRow(String text, boolean checked, BoolAction action) {
        final CheckBox box = activity.newCheck();
        box.setChecked(checked);
        box.setClickable(false);
        box.setFocusable(false);
        final View row = activity.newTrailingRow(text, box);
        row.setOnClickListener(v -> {
            box.toggle();
            action.run(box.isChecked());
        });
        return row;
    }

    private TextView rootRow;
    private View wallpaperRow;

    void updateRootRow() {
        if (rootRow != null) rootRow.setText("Root access: " + (activity.rootEnabled ? "On" : "Off"));
    }

    void setupTopBar() {
        // the side panel opens by dragging; this button goes Home
        activity.findViewById(R.id.sidebar_button).setOnClickListener(v -> activity.showHome());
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
                input.setText(activity.currentState.filePath == null ? "" : activity.archives.toVirtual(activity.currentState.filePath));
                activity.findViewById(R.id.path_scroll).setVisibility(View.GONE);
                input.setVisibility(View.VISIBLE);
                input.requestFocus();
            }
        });

        ((android.widget.EditText) activity.findViewById(R.id.path_input)).setOnEditorActionListener((tv, actionId, event) -> {
            File target = new File(tv.getText().toString().trim());
            if (activity.archive != null) {
                final File inside = activity.archive.resolve(tv.getText().toString().trim());
                if (inside == null || !inside.isDirectory()) {
                    Utils.showShort(activity, "Not a folder");
                } else {
                    tv.setVisibility(View.GONE);
                    activity.findViewById(R.id.path_scroll).setVisibility(View.VISIBLE);
                    activity.listItem(inside);
                }
                return true;
            }
            if (activity.archives.isInsideArchive(target)
                    || (target.isDirectory() && activity.folderAccessible(target))
                    || (activity.rootEnabled && target.getPath().startsWith("/"))) {
                tv.setVisibility(View.GONE);
                activity.findViewById(R.id.path_scroll).setVisibility(View.VISIBLE);
                activity.listItem(target);
            } else {
                Utils.showShort(activity, "Not a folder");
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
        final LinearLayout list = activity.findViewById(R.id.settings_list);
        list.removeAllViews();

        final TextView themeRow = activity.newListRow("Theme: " + AppState.Theme.label(activity.currentState.theme));
        themeRow.setOnClickListener(v -> {
            activity.currentState.theme = AppState.Theme.next(activity.currentState.theme);
            activity.applyThemeChange();
        });
        activity.addListRow(list, themeRow);

        wallpaperRow = toggleRow("Wallpaper (experimental)", activity.wallpaperEnabled, value -> {
            activity.wallpaperEnabled = value;
            activity.applyThemeChange();
        });
        activity.addListRow(list, wallpaperRow);

        activity.addListRow(list, toggleRow("Rounded corners", activity.roundedCorners, value -> {
            activity.roundedCorners = value;
            activity.homePage.build();
        }));
        final String[] transitions = {"None", "Slide", "Zoom", "Depth", "Flip", "Comic"};
        final int[] codes = {0, 1, 3, 4, 6, 14}; // what the viewer's drawing knows them as
        int shown = 1;
        for (int i = 0; i < codes.length; i++) if (codes[i] == activity.galleryTransition) shown = i;
        final int[] pick = {shown};
        final TextView transitionRow = activity.newListRow("Image viewer transition: " + transitions[pick[0]]);
        transitionRow.setOnClickListener(v -> {
            pick[0] = (pick[0] + 1) % transitions.length;
            activity.galleryTransition = codes[pick[0]];
            transitionRow.setText("Image viewer transition: " + transitions[pick[0]]);
            // written now, so a viewer opened from any screen sees it
            activity.getSharedPreferences(activity.getPackageName(), android.content.Context.MODE_PRIVATE).edit()
                    .putInt(Preferences.GALLERY_ANIM_KEY, activity.galleryTransition).apply();
        });
        activity.addListRow(list, transitionRow);
        activity.addListRow(list, toggleRow("Thumbnails (images, apk icons)", activity.thumbnailsEnabled, value -> {
            activity.thumbnailsEnabled = value;
            activity.directoryAdapter.notifyDataSetChanged();
        }));
        activity.addListRow(list, toggleRow("Haptic feedback", activity.hapticsEnabled, value -> {
            activity.hapticsEnabled = value;
            Haptics.tick(activity);
        }));

        final int[] stops = {3, 7, 14, 28, 90};
        final LinearLayout recents = new LinearLayout(activity);
        recents.setOrientation(LinearLayout.VERTICAL);
        recents.setPadding(activity.dp(16), activity.dp(8), activity.dp(16), activity.dp(8));
        final TextView recentsLabel = new TextView(activity);
        recentsLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
        recents.addView(recentsLabel);
        int at = 1;
        for (int i = 0; i < stops.length; i++) if (stops[i] == activity.recentsDays) at = i;
        recentsLabel.setText("Recents: last " + stops[at] + " days");
        final Runnable apply = () -> activity.homePage.build();
        final android.view.View slider;
        if (activity.currentState.theme == AppState.Theme.NATIVE) {
            // the platform's own slider in the system look, like the compression slider
            final android.widget.SeekBar platform = new android.widget.SeekBar(activity);
            platform.setMax(stops.length - 1);
            platform.setProgress(at);
            platform.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar b, int value, boolean user) {
                    activity.recentsDays = stops[value];
                    recentsLabel.setText("Recents: last " + stops[value] + " days");
                }
                @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
                @Override public void onStopTrackingTouch(android.widget.SeekBar b) { apply.run(); }
            });
            slider = platform;
        } else {
            final com.martinmimigames.simplefileexplorer.view.FlatSeekBar flat =
                    new com.martinmimigames.simplefileexplorer.view.FlatSeekBar(activity, activity.foregroundColor());
            flat.setMax(stops.length - 1);
            flat.setValue(at);
            flat.setListener(value -> {
                activity.recentsDays = stops[value];
                recentsLabel.setText("Recents: last " + stops[value] + " days");
                apply.run();
            });
            slider = flat;
        }
        recents.addView(slider);
        activity.addListRow(list, recents);

        rootRow = activity.newListRow("");
        rootRow.setOnClickListener(v -> activity.toggleRoot());
        activity.addListRow(list, rootRow);
        updateRootRow();

        final TextView reset = activity.newListRow("Reset default apps");
        reset.setOnClickListener(v -> {
            final int cleared = activity.fopen.clearDefaultApps();
            Utils.showShort(activity,
                    cleared == 0 ? "No default apps were set" : "Default apps cleared");
        });
        activity.addListRow(list, reset);
    }

    void setupSelectionMenus() {
        activity.findViewById(R.id.single_select_rename).setOnClickListener(v -> {
            android.widget.EditText box = activity.dialogs.renameDialog.findViewById(R.id.new_name);
            activity.dialogs.renameDialog.setTitle("Rename");
            if (activity.currentSelectedFiles.size() == 1) {
                // the current name is there to edit; for a file the part before the extension is selected
                final File current = activity.currentSelectedFiles.get(0);
                final String name = current.getName();
                box.setHint(name);
                box.setText(name);
                final int dot = name.lastIndexOf('.');
                box.setSelection(0, current.isFile() && dot > 0 ? dot : name.length());
            } else {
                box.setHint("example.txt -> example_1.txt, example_2.txt ...");
                box.setText("");
            }
            activity.dialogs.renameDialog.findViewById(R.id.rename_error).setVisibility(View.GONE);
            activity.dialogs.renameDialog.show();
        });

        activity.findViewById(R.id.select_cut).setOnClickListener(v -> {
            activity.pasteController.take(true);
        });
        activity.findViewById(R.id.select_copy).setOnClickListener(v -> {
            activity.pasteController.take(false);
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

    private boolean readOnlyHere() {
        final String here = activity.currentState.filePath;
        if (here != null && activity.archives.isReadOnly(new File(here))) {
            Utils.showShort(activity, "Read Only!");
            return true;
        }
        return false;
    }

    void showListMenu() {
        Dialog dialog = new PopupDialog(activity);
        dialog.setTitle("Menu");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        activity.addListRow(box, menuRow("New Folder", () -> {
            dialog.dismiss();
            if (readOnlyHere()) return;
            activity.dialogs.createDirectoryDialog.show();
        }));
        activity.addListRow(box, menuRow("New Item", () -> {
            dialog.dismiss();
            if (readOnlyHere()) return;
            activity.dialogs.createItemDialog.show();
        }));
        activity.addListRow(box, toggleRow("Show Hidden", activity.allowHiddenFileDisplay, value -> {
            activity.allowHiddenFileDisplay = value;
            refreshList();
        }));
        activity.addListRow(box, toggleRow("Folders first", activity.currentState.foldersFirst, value -> {
            activity.currentState.foldersFirst = value;
            refreshList();
        }));
        final ImageView arrow = new ImageView(activity);
        arrow.setLayoutParams(new FrameLayout.LayoutParams(activity.dp(20), activity.dp(20)));
        final View sorter = activity.newTrailingRow("", arrow);
        final TextView sorterLabel = (TextView) ((ViewGroup) sorter).getChildAt(0);
        final Runnable updateSorter = () -> {
            final int mode = activity.currentState.sortMode;
            sorterLabel.setText("Sort by " + AppState.Sort.name(mode));
            arrow.setImageDrawable(new com.martinmimigames.simplefileexplorer.view.IconDrawable(
                    mode % 2 == 0 ? com.martinmimigames.simplefileexplorer.view.IconDrawable.TRIANGLE_UP
                            : com.martinmimigames.simplefileexplorer.view.IconDrawable.TRIANGLE_DOWN,
                    activity.foregroundColor()));
        };
        updateSorter.run();
        sorter.setOnClickListener(v -> {
            activity.currentState.sortMode = (activity.currentState.sortMode + 1) % AppState.Sort.COUNT;
            updateSorter.run();
            refreshList();
        });
        activity.addListRow(box, sorter);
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
        if (count == 1 && Archives.detect(activity.currentSelectedFiles.get(0)) != null) {
            final File archive = activity.currentSelectedFiles.get(0);
            labels.add("Extract");
            actions.add(() -> activity.archives.extractHere(archive));
        }
        if (count > 0) {
            labels.add("Compress");
            final ArrayList<File> chosenForZip = new ArrayList<>(activity.currentSelectedFiles);
            actions.add(() -> activity.archives.showCompressDialog(chosenForZip));
        }
        if (activity.archive == null && Converter.any(activity.currentSelectedFiles)) {
            final ArrayList<File> chosenImages = new ArrayList<>(activity.currentSelectedFiles);
            labels.add("Convert to...");
            actions.add(() -> {
                activity.currentState.changeTo(AppState.Mode.IDLE);
                Converter.open(activity, chosenImages);
            });
        }
        if (activity.rootEnabled && count > 0) {
            final ArrayList<File> chosenFiles = new ArrayList<>(activity.currentSelectedFiles);
            labels.add("Change permissions");
            actions.add(() -> showPermissionsDialog(chosenFiles));
        }

        if (count > 0) {
            final ArrayList<File> detailed = new ArrayList<>(activity.currentSelectedFiles);
            labels.add("Details");
            actions.add(() -> {
                activity.currentState.changeTo(AppState.Mode.IDLE);
                activity.dialogs.showDetails(detailed);
            });
        }

        Dialog dialog = new PopupDialog(activity);
        dialog.setTitle("More");
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < labels.size(); i++) {
            Runnable action = actions.get(i);
            TextView item = activity.newListRow(labels.get(i));
            item.setOnClickListener(v -> {
                dialog.dismiss();
                action.run();
            });
            activity.addListRow(box, item);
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
                final CheckBox check = activity.newCheck();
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

        final CheckBox recursive = activity.newCheck();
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
                    Utils.showShort(activity, ok ? "Permissions changed" : "Could not change permissions");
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
