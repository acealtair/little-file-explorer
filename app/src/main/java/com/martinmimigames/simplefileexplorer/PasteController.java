package com.martinmimigames.simplefileexplorer;

import android.view.View;

import java.io.File;
import android.widget.TextView;
import android.widget.LinearLayout;
import android.widget.CheckBox;
import android.app.Dialog;
import java.util.HashMap;
import java.util.ArrayList;

/** Runs queued copy and move operations from the paste bar. */
final class PasteController {
    private final MainActivity activity;
    private static boolean cut;

    PasteController(MainActivity activity) {
        this.activity = activity;
    }

    /** what was copied or cut; it stays while the person moves between folders, Recents, Home and viewers */
    static final java.util.ArrayList<File> clipboard = new java.util.ArrayList<>();

    void setCut(boolean cut) {
        this.cut = cut;
    }

    /** takes the current selection onto the clipboard */
    void take(final boolean cutting) {
        final ArrayList<File> chosen = new ArrayList<>(activity.currentSelectedFiles);
        if (activity.archive == null) {
            cut = cutting;
            clipboard.clear();
            clipboard.addAll(chosen);
            activity.currentState.changeTo(AppState.Mode.PASTE);
            return;
        }
        // from inside an archive: the files are copied out now, since the unpacked folder goes away with the viewer
        final File store = new File(activity.getCacheDir(), "clipboard");
        FileOperation.delete(store);
        store.mkdirs();
        final ArrayList<File> copies = new ArrayList<>();
        Operations.run(activity, "Copying", false, progress -> {
            long total = 0;
            for (File file : chosen) total += FileOperation.weight(file);
            progress.total = Math.max(1, total);
            for (File file : chosen) {
                if (progress.cancelled) break;
                progress.label = file.getName();
                final File target = new File(store, file.getName());
                FileOperation.copy(file, target);
                copies.add(target);
            }
        }, ok -> {
            if (!ok) return;
            cut = false;
            clipboard.clear();
            clipboard.addAll(copies);
            activity.currentState.changeTo(AppState.Mode.PASTE);
        });
    }

    private static final int OVERWRITE = 0, RENAME = 1, SKIP = 2, CANCEL = 3;

    /** name_1.ext, name_2.ext ... the first one that is free */
    private static File freeName(final String dir, final String name) {
        final int dot = name.lastIndexOf('.');
        final String base = dot > 0 ? name.substring(0, dot) : name;
        final String ext = dot > 0 ? name.substring(dot) : "";
        File candidate = new File(dir, name);
        for (int n = 1; candidate.exists(); n++) candidate = new File(dir, base + "_" + n + ext);
        return candidate;
    }

    private String describe(final File file) {
        final String size = file.isDirectory() ? "Folder" : android.text.format.Formatter.formatFileSize(activity, file.length());
        return size + "  " + android.text.format.DateFormat.format("d MMM yyyy HH:mm", file.lastModified());
    }

    /** asks, one name clash at a time, what to do; "apply to all" answers the rest the same way */
    private void resolve(final File[] files, final String dst, final int from, final int clashes,
                         final HashMap<File, Integer> plan, final int[] sticky, final Runnable done) {
        for (int i = from; i < files.length; i++) {
            final File file = files[i];
            final File target = new File(dst, file.getName());
            if (!target.exists()) continue;
            boolean same = false;
            try {
                same = target.getCanonicalPath().equals(file.getCanonicalPath());
            } catch (java.io.IOException ignored) {
            }
            if (same) { // pasted into its own folder: a copy gets a new name
                plan.put(file, cut ? SKIP : RENAME);
                continue;
            }
            if (sticky[0] >= 0) {
                if (sticky[0] == CANCEL) return;
                plan.put(file, sticky[0]);
                continue;
            }
            final int next = i + 1;
            final Dialog dialog = new PopupDialog(activity);
            dialog.setTitle("Already exists");
            dialog.setCancelable(false);
            final LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(activity.dp(12), activity.dp(8), activity.dp(12), 0);
            final TextView name = new TextView(activity);
            name.setText(file.getName() + " is already in this folder");
            name.setTextColor(activity.foregroundColor());
            box.addView(name);
            final TextView compare = new TextView(activity);
            compare.setText("Already there:  " + describe(target) + "\nPasting:  " + describe(file));
            compare.setTextColor((activity.foregroundColor() & 0x00FFFFFF) | 0xB0000000);
            compare.setPadding(0, activity.dp(6), 0, activity.dp(6));
            box.addView(compare);
            final CheckBox all = activity.newCheck();
            if (clashes > 1) {
                final LinearLayout line = new LinearLayout(activity);
                line.setGravity(android.view.Gravity.CENTER_VERTICAL);
                line.addView(all);
                final TextView label = new TextView(activity);
                label.setText("Apply to all");
                label.setTextColor(activity.foregroundColor());
                label.setPadding(activity.dp(6), 0, 0, 0);
                label.setOnClickListener(v -> all.toggle());
                line.addView(label);
                box.addView(line);
            }
            final int[] choice = {-1};
            final Runnable[] go = new Runnable[1];
            final TextView over = new TextView(activity), ren = new TextView(activity), skip = new TextView(activity), cancel = new TextView(activity);
            over.setText("OVERWRITE");
            ren.setText("RENAME");
            skip.setText("SKIP");
            cancel.setText("CANCEL");
            final View.OnClickListener pick = v -> {
                choice[0] = v == over ? OVERWRITE : v == ren ? RENAME : v == skip ? SKIP : CANCEL;
                dialog.dismiss();
                if (choice[0] == CANCEL) return;
                plan.put(file, choice[0]);
                if (all.isChecked()) sticky[0] = choice[0];
                resolve(files, dst, next, clashes, plan, sticky, done);
            };
            over.setOnClickListener(pick);
            ren.setOnClickListener(pick);
            skip.setOnClickListener(pick);
            cancel.setOnClickListener(pick);
            box.addView(activity.newRowPair(over, ren));
            box.addView(activity.newRowPair(skip, cancel));
            dialog.setContentView(box);
            dialog.show();
            return; // the answer continues from the next file
        }
        done.run();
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
            int clashes = 0;
            for (File file : selectedFiles) if (new File(dst, file.getName()).exists()) clashes++;
            final HashMap<File, Integer> plan = new HashMap<>();
            resolve(selectedFiles, dst, 0, clashes, plan, new int[]{-1}, () -> {
                clipboard.clear();
                activity.currentState.changeTo(AppState.Mode.IDLE);
                Operations.run(activity, moving ? "Moving" : "Copying", false, progress -> {
                    long total = 0;
                    for (File file : selectedFiles) total += FileOperation.weight(file);
                    progress.total = Math.max(1, total);
                    for (File file : selectedFiles) {
                        if (progress.cancelled) break;
                        progress.label = file.getName();
                        final Integer action = plan.get(file);
                        if (action != null && action == SKIP) continue;
                        File target = new File(dst, file.getName());
                        if (action != null && action == RENAME) target = freeName(dst, file.getName());
                        else if (action != null && action == OVERWRITE && target.exists()) FileOperation.delete(target);
                        if (moving) FileOperation.move(file, target);
                        else FileOperation.copy(file, target);
                    }
                }, ok -> {
                    final int n = selectedFiles.length;
                    if (ok) Utils.showShort(activity, (moving ? "Moved " : "Pasted ") + n + (n == 1 ? " item" : " items"));
                    activity.listItem(activity.currentState.filePath);
                });
            });
        });
        activity.findViewById(R.id.paste_cancel)
                .setOnClickListener(v -> {
                    clipboard.clear();
                    activity.currentState.changeTo(AppState.Mode.IDLE);
                });
    }
}
