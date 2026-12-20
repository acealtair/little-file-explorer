package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;


/** Compress, extract, and opening an archive like a folder. */
final class ArchiveController {
    private final MainActivity activity;

    ArchiveController(MainActivity activity) {
        this.activity = activity;
    }

    private Runnable formatChanged;

    private static final Archives.Format[] CHOICES = {
            Archives.Format.ZIP, Archives.Format.TAR, Archives.Format.TGZ, Archives.Format.GZ};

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
        activity.styleInput(name);

        final int[] choice = {0};
        final TextView format = activity.newListRow("");
        format.setPadding(activity.dp(10), 0, activity.dp(10), 0);
        final Runnable showFormat = () -> format.setText("[" + CHOICES[choice[0]].extension + "]");
        showFormat.run();
        format.setOnClickListener(v -> showFormatList(format, choice, () -> {
            showFormat.run();
            if (formatChanged != null) formatChanged.run();
        }));

        final LinearLayout line = new LinearLayout(activity);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(android.view.Gravity.CENTER_VERTICAL);
        line.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(format, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(line);

        final int[] level = {6};
        final TextView effortLabel = new TextView(activity);
        effortLabel.setPadding(activity.dp(7), activity.dp(8), activity.dp(7), 0);
        final android.view.View effort;
        final Operations.IntSink moveTo;
        final boolean native_ = activity.currentState.theme == AppState.Theme.NATIVE;
        if (native_) {
            final android.widget.SeekBar platform = new android.widget.SeekBar(activity);
            platform.setMax(9);
            platform.setProgress(6);
            platform.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                    if (user) {
                        level[0] = value;
                        formatChanged.run();
                    }
                }

                @Override
                public void onStartTrackingTouch(android.widget.SeekBar bar) {
                }

                @Override
                public void onStopTrackingTouch(android.widget.SeekBar bar) {
                }
            });
            effort = platform;
            moveTo = platform::setProgress;
        } else {
            final com.martinmimigames.simplefileexplorer.view.FlatSeekBar flat =
                    new com.martinmimigames.simplefileexplorer.view.FlatSeekBar(activity, activity.foregroundColor());
            flat.setValue(6);
            flat.setListener(value -> {
                level[0] = value;
                formatChanged.run();
            });
            effort = flat;
            moveTo = flat::setValue;
        }
        formatChanged = () -> {
            final boolean tar = CHOICES[choice[0]] == Archives.Format.TAR;
            effort.setEnabled(!tar);
            moveTo.accept(tar ? 0 : level[0]);
            effortLabel.setText("Compression: " + (tar ? "none" : String.valueOf(level[0])));
        };
        formatChanged.run();
        box.addView(effortLabel);
        box.addView(effort, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(activity.newDivider());

        final TextView cancel = activity.newListRow("Cancel");
        final TextView start = activity.newListRow("Compress");
        cancel.setOnClickListener(v -> dialog.dismiss());
        start.setOnClickListener(v -> {
            final String typed = name.getText().toString().trim();
            if (typed.isEmpty() || typed.contains("/")) {
                Utils.showShort(activity, "Enter a name without /");
                return;
            }
            final Archives.Format kind = CHOICES[choice[0]];
            if (kind == Archives.Format.GZ && (files.size() != 1 || !files.get(0).isFile())) {
                Utils.showShort(activity, "gz holds one file only, pick tar.gz or zip");
                return;
            }
            dialog.dismiss();
            compress(files, typed, kind, level[0]);
        });
        box.addView(activity.newRowPair(cancel, start));
        dialog.setContentView(box);
        dialog.show();
    }

    /** the small list of formats, dropping down from the extension button */
    private void showFormatList(final View anchor, final int[] choice, final Runnable changed) {
        final LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        // thin rows, three visible at a time; the rest is a swipe away
        final android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.addView(rows);
        final android.widget.PopupWindow window = new android.widget.PopupWindow(
                scroll, activity.dp(110), activity.dp(3 * 34 + 2), true);
        for (int i = 0; i < CHOICES.length; i++) {
            final int index = i;
            final TextView row = activity.newListRow(CHOICES[i].extension);
            row.setPadding(activity.dp(12), 0, activity.dp(12), 0);
            row.setMinHeight(activity.dp(34));
            row.setTextSize(15);
            row.setOnClickListener(v -> {
                choice[0] = index;
                changed.run();
                window.dismiss();
            });
            activity.addListRow(rows, row);
        }
        final android.util.TypedValue color = new android.util.TypedValue();
        int fill = 0xFF303030;
        if (activity.getTheme().resolveAttribute(R.attr.background, color, true)
                && color.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && color.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) fill = color.data | 0xFF000000;
        else if (activity.getTheme().resolveAttribute(android.R.attr.colorBackground, color, true)
                && color.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                && color.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) fill = color.data | 0xFF000000;
        final android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable();
        back.setColor(fill);
        back.setStroke(1, (activity.foregroundColor() & 0x00FFFFFF) | 0x55000000);
        back.setCornerRadius(activity.roundedCorners && activity.currentState.theme != AppState.Theme.NATIVE
                ? activity.dp(8) : 0);
        window.setBackgroundDrawable(back);
        window.setOutsideTouchable(true);
        window.showAsDropDown(anchor);
    }

    private static String stripExtension(final File file) {
        final String name = file.getName();
        final int dot = name.lastIndexOf('.');
        return file.isFile() && dot > 0 ? name.substring(0, dot) : name;
    }

    private void compress(final ArrayList<File> files, final String name, final Archives.Format kind, final int level) {
        final File parent = files.get(0).getParentFile();
        if (parent == null) return;
        final File out = Archives.freeFile(parent, name, kind.extension);
        activity.currentState.changeTo(AppState.Mode.IDLE);
        Operations.run(activity, "Compressing", false, progress -> {
            progress.total = Math.max(1, Archives.workOf(files));
            Archives.compress(files, out, kind, level, progress);
        }, ok -> {
            if (ok) Utils.showShort(activity, "Created " + out.getName());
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
            if (ok) Utils.showShort(activity, "Extracted to " + target.getName());
            if (activity.currentState.filePath != null) activity.listItem(activity.currentState.filePath);
        });
    }

    private File cacheRoot() {
        return new File(activity.getCacheDir(), "archives");
    }

    private File holderFor(final File archive) {
        final String key = Integer.toHexString(archive.getPath().hashCode()) + "-"
                + Long.toHexString(archive.length() * 31 + archive.lastModified());
        return new File(cacheRoot(), key);
    }

    /** where the unpacked copy of an archive lives while it is being browsed */
    private File unpackedFolder(final File archive) {
        return new File(holderFor(archive), archive.getName());
    }

    /** Opens an archive as a standalone editor-style screen. */
    void browse(final File archive) {
        if (archive == null || Archives.detect(archive) == null) {
            Utils.showShort(activity, "Not a supported archive");
            return;
        }
        final File holder = holderFor(archive);
        final File folder = new File(holder, "contents");
        final boolean incoming = archive.getPath().startsWith(
                new File(activity.getCacheDir(), "incoming").getPath() + File.separator);
        final Archives.Format detected = Archives.detect(archive);
        final File parent = archive.getParentFile();
        final boolean writable = archive.canWrite() && parent != null && parent.canWrite()
                && !incoming && Archives.canRewrite(detected);
        Operations.run(activity, "Opening " + archive.getName(), false, progress -> {
            if (holder.exists()) FileOperation.delete(holder);
            try {
                Archives.extract(archive, folder, progress);
                if (progress.cancelled) FileOperation.delete(holder);
            } catch (Exception e) {
                FileOperation.delete(holder);
                throw e;
            }
        }, ok -> {
            if (ok && folder.isDirectory()) {
                if (!writable) makeReadOnly(folder);
                activity.enterArchiveView(archive, folder, writable);
            }
            else if (holder.exists()) FileOperation.delete(holder);
        });
    }

    private static void makeReadOnly(final File file) {
        if (file.isDirectory()) {
            final File[] children = file.listFiles();
            if (children != null) for (File child : children) makeReadOnly(child);
        }
        if (file.isFile()) file.setReadOnly();
    }

    private File sessionArchive;
    private File sessionRoot;
    private boolean sessionWritable;
    private boolean sessionSaving;

    boolean isArchiveMode() { return sessionArchive != null && sessionRoot != null; }
    boolean isArchiveWritable() { return isArchiveMode() && sessionWritable; }
    File sessionRoot() { return sessionRoot; }
    String sessionName() { return sessionArchive == null ? "Archive" : sessionArchive.getName(); }

    void beginSession(final File archive, final File root, final boolean writable) {
        sessionArchive = archive;
        sessionRoot = root;
        sessionWritable = writable;
        sessionSaving = false;
    }

    void endSession() {
        sessionArchive = null;
        sessionRoot = null;
        sessionWritable = false;
        sessionSaving = false;
    }

    /** Rebuilds the archive only when Save is explicitly pressed. */
    void saveSession() {
        if (!isArchiveMode() || !sessionWritable || sessionSaving) return;
        final File archive = sessionArchive;
        final File root = sessionRoot;
        final Archives.Format format = Archives.detect(archive);
        if (format == null) {
            Utils.showShort(activity, "Unsupported archive format");
            return;
        }
        final File[] children = root.listFiles();
        if (children == null) {
            Utils.showShort(activity, "Could not read archive contents");
            return;
        }
        java.util.Arrays.sort(children);
        final ArrayList<File> sources = new ArrayList<>();
        for (File child : children) sources.add(child);
        if (!Archives.canRewrite(format)) {
            Utils.showShort(activity, "This archive format is read-only");
            return;
        }
        final File parent = archive.getParentFile();
        if (parent == null) {
            Utils.showShort(activity, "Cannot replace this archive");
            return;
        }
        sessionSaving = true;
        Operations.run(activity, "Saving " + archive.getName(), false, progress -> {
            final File temp = File.createTempFile("lfe-archive-", ".tmp", parent);
            final File backup;
            try {
                backup = File.createTempFile("lfe-archive-", ".bak", parent);
            } catch (java.io.IOException e) {
                temp.delete();
                throw e;
            }
            if (!backup.delete()) {
                temp.delete();
                throw new java.io.IOException("Could not prepare a safe backup");
            }
            boolean originalMoved = false;
            try {
                progress.total = Math.max(1, Archives.workOf(sources));
                Archives.compress(sources, temp, format, 6, progress);
                if (progress.cancelled) return;
                if (!archive.renameTo(backup))
                    throw new java.io.IOException("Could not protect the original archive");
                originalMoved = true;
                if (!temp.renameTo(archive))
                    throw new java.io.IOException("Could not install the saved archive");
                originalMoved = false;
            } finally {
                if (temp.exists()) temp.delete();
                if (originalMoved && !archive.exists()) {
                    if (!backup.renameTo(archive))
                        throw new java.io.IOException("Save failed and the original remains at " + backup.getName());
                } else if (backup.exists() && archive.exists()) {
                    backup.delete();
                }
            }
        }, ok -> {
            sessionSaving = false;
            if (ok) {
                sessionArchive.setLastModified(System.currentTimeMillis());
                Utils.showShort(activity, "Saved");
            }
        });
    }

    /** Archive contents are no longer exposed as virtual filesystem paths. */
    boolean intercept(final File requested, final boolean record) { return false; }
    boolean isInsideArchive(final File requested) { return false; }
    String recentsOrigin(final String shown) { return null; }
    boolean isCache(final File folder) {
        return folder != null && folder.getPath().startsWith(cacheRoot().getPath() + File.separator);
    }
    void syncIfNeeded(final File inside) { /* Explicit Save only. */ }
    void syncOpenArchives() { /* Explicit Save only. */ }
    String toVirtual(final String real) { return real; }

    /** Another app asked us to view an archive (VIEW intent with a file or content address). */
    void openFromIntent(final android.content.Intent intent) {
        final android.net.Uri uri = intent == null ? null : intent.getData();
        if (uri == null || !android.content.Intent.ACTION_VIEW.equals(intent.getAction())) return;
        if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
            final File file = new File(uri.getPath());
            if (Archives.detect(file) != null) browse(file);
            else Utils.showShort(activity, "Not a supported archive");
            return;
        }
        // content address: keep a copy in the cache, then open that like any archive
        final String type = intent.getType();
        Operations.run(activity, "Receiving archive", false, progress -> {
            String name = null;
            final android.database.Cursor cursor = activity.getContentResolver().query(
                    uri, new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cursor != null) {
                try {
                    if (cursor.moveToFirst()) name = cursor.getString(0);
                } finally {
                    cursor.close();
                }
            }
            if (name == null || name.isEmpty()) name = uri.getLastPathSegment() == null ? "archive" : uri.getLastPathSegment();
            name = name.replace('/', '_');
            final String lower = name.toLowerCase(java.util.Locale.ROOT);
            if (!(lower.endsWith(".zip") || lower.endsWith(".tar") || lower.endsWith(".tar.gz")
                    || lower.endsWith(".tgz") || lower.endsWith(".gz"))) {
                if (type != null && type.contains("zip")) name += ".zip";
                else if (type != null && type.contains("tar")) name += ".tar";
                else if (type != null && type.contains("gzip")) name += ".gz";
            }
            final File dir = new File(activity.getCacheDir(), "incoming/" + Integer.toHexString(uri.toString().hashCode()));
            dir.mkdirs();
            final File copy = new File(dir, name);
            final java.io.InputStream in = activity.getContentResolver().openInputStream(uri);
            if (in == null) throw new java.io.IOException("Could not read the archive");
            try {
                final java.io.OutputStream out = new java.io.FileOutputStream(copy);
                try {
                    final byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        if (progress.cancelled) return;
                    }
                } finally {
                    out.close();
                }
            } finally {
                in.close();
            }
            received = copy;
        }, ok -> {
            final File copy = received;
            received = null;
            if (ok && copy != null) {
                if (Archives.detect(copy) != null) browse(copy);
                else Utils.showShort(activity, "Not a supported archive");
            }
        });
    }

    private volatile File received;

    /** removes archives that were opened more than two days ago */
    void cleanCache() {
        activity.executor.execute(() -> {
            final long limit = System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000;
            for (String folder : new String[]{"archives", "incoming"}) {
                final File[] old = new File(activity.getCacheDir(), folder).listFiles();
                if (old == null) continue;
                for (File item : old) if (item.lastModified() < limit) FileOperation.delete(item);
            }
        });
    }
}
