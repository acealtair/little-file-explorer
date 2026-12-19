package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;

import mg.utils.notify.ToastHelper;

/** Compress, extract, and opening an archive like a folder. */
final class ArchiveController {
    private final MainActivity activity;

    ArchiveController(MainActivity activity) {
        this.activity = activity;
    }

    private static final Archives.Format[] CHOICES = {
            Archives.Format.ZIP, Archives.Format.ZIP_FAST, Archives.Format.TAR, Archives.Format.TGZ, Archives.Format.GZ};

    /** Compress popup: a name, a format, then Cancel and Compress side by side. */
    void showCompressDialog(final ArrayList<File> files) {
        if (files.isEmpty()) return;
        final Dialog dialog = new PopupDialog(activity);
        dialog.setTitle("Compress");
        final LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(5), activity.dp(5), activity.dp(5), activity.dp(5));

        final EditText name = new EditText(activity);
        name.setSingleLine(true);
        name.setText(files.size() == 1 ? stripExtension(files.get(0)) : "archive");
        name.setSelection(name.getText().length());
        box.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final int[] choice = {0};
        final TextView format = activity.newListRow("");
        final Runnable showFormat = () -> format.setText("Format: " + CHOICES[choice[0]].label);
        showFormat.run();
        format.setOnClickListener(v -> {
            choice[0] = (choice[0] + 1) % CHOICES.length;
            showFormat.run();
        });
        box.addView(activity.newDivider());
        box.addView(format);
        box.addView(activity.newDivider());

        final TextView cancel = activity.newListRow("Cancel");
        final TextView start = activity.newListRow("Compress");
        cancel.setOnClickListener(v -> dialog.dismiss());
        start.setOnClickListener(v -> {
            final String typed = name.getText().toString().trim();
            if (typed.isEmpty() || typed.contains("/")) {
                ToastHelper.showShort(activity, "Enter a name without /");
                return;
            }
            final Archives.Format kind = CHOICES[choice[0]];
            if (kind == Archives.Format.GZ && (files.size() != 1 || !files.get(0).isFile())) {
                ToastHelper.showShort(activity, "gz holds one file only, pick tar.gz or zip");
                return;
            }
            dialog.dismiss();
            compress(files, typed, kind);
        });
        box.addView(activity.newRowPair(cancel, start));
        dialog.setContentView(box);
        dialog.show();
    }

    private static String stripExtension(final File file) {
        final String name = file.getName();
        final int dot = name.lastIndexOf('.');
        return file.isFile() && dot > 0 ? name.substring(0, dot) : name;
    }

    private void compress(final ArrayList<File> files, final String name, final Archives.Format kind) {
        final File parent = files.get(0).getParentFile();
        if (parent == null) return;
        final File out = Archives.freeFile(parent, name, kind.extension);
        activity.currentState.changeTo(AppState.Mode.IDLE);
        Operations.run(activity, "Compressing", false, progress -> {
            progress.total = Math.max(1, Archives.workOf(files));
            Archives.compress(files, out, kind, progress);
        }, ok -> {
            if (ok) ToastHelper.showShort(activity, "Created " + out.getName());
            if (activity.currentState.filePath != null) activity.listItem(activity.currentState.filePath);
        });
    }

    /** More > Extract: into a folder named like the archive, or "(extracted)" when that name is taken */
    void extractHere(final File archive) {
        final File parent = archive.getParentFile();
        if (parent == null) return;
        final File target = Archives.freeFolder(parent, Archives.baseName(archive));
        activity.currentState.changeTo(AppState.Mode.IDLE);
        Operations.run(activity, "Extracting", false, progress -> {
            try {
                Archives.extract(archive, target, progress);
            } catch (Exception e) {
                FileOperation.delete(target);
                throw e;
            }
            if (progress.cancelled) FileOperation.delete(target);
        }, ok -> {
            if (ok) ToastHelper.showShort(activity, "Extracted to " + target.getName());
            if (activity.currentState.filePath != null) activity.listItem(activity.currentState.filePath);
        });
    }

    /** Tapping an archive: unpack it into the cache once and show that folder. */
    void browse(final File archive) {
        final File root = new File(activity.getCacheDir(), "archives");
        final String key = Integer.toHexString(archive.getPath().hashCode()) + "-"
                + Long.toHexString(archive.length() * 31 + archive.lastModified());
        final File holder = new File(root, key);
        final File folder = new File(holder, archive.getName());
        final File marker = new File(holder, ".done");
        if (marker.exists() && folder.isDirectory()) {
            activity.listItem(folder);
            return;
        }
        Operations.run(activity, "Opening " + archive.getName(), false, progress -> {
            if (holder.exists()) FileOperation.delete(holder);
            try {
                Archives.extract(archive, folder, progress);
                if (!progress.cancelled) marker.createNewFile();
            } finally {
                if (progress.cancelled) FileOperation.delete(holder);
            }
        }, ok -> {
            if (ok) activity.listItem(folder);
            else if (holder.exists()) FileOperation.delete(holder);
        });
    }

    /** removes archives that were opened more than two days ago */
    void cleanCache() {
        activity.executor.execute(() -> {
            final File[] old = new File(activity.getCacheDir(), "archives").listFiles();
            if (old == null) return;
            final long limit = System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000;
            for (File item : old) if (item.lastModified() < limit) FileOperation.delete(item);
        });
    }
}
