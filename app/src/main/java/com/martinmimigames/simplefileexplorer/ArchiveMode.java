package com.martinmimigames.simplefileexplorer;

import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;

import com.martinmimigames.simplefileexplorer.view.IconDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;

/** Turns the folder view into an archive viewer: top bar, read-only banner, explicit Save. */
final class ArchiveMode {
    private final MainActivity a;
    File source;
    File work;
    Archives.Format format;
    boolean editable;
    private Uri contentTarget; // an archive handed over by another app, written back through the same link
    boolean modified;
    boolean loading = true;
    private long baseline;

    ArchiveMode(final MainActivity activity) {
        a = activity;
    }

    /** finds the archive and makes the working folder; false when it cannot be opened */
    boolean prepare(final Intent intent) {
        final Uri uri = intent == null ? null : intent.getData();
        if (uri == null) return false;
        try {
            source = "file".equals(uri.getScheme()) && uri.getPath() != null
                    ? new File(uri.getPath()) : copyIncoming(uri);
        } catch (IOException | RuntimeException e) {
            return false;
        }
        format = Archives.detectDeep(source);
        if (format == null) return false;
        final File parent = source.getParentFile();
        // a format we can write is still read-only when the archive or its folder cannot be written
        contentTarget = "file".equals(uri.getScheme()) ? null : uri;
        editable = format.writable && (contentTarget != null
                || ("file".equals(uri.getScheme()) && source.canWrite() && parent != null && parent.canWrite()));
        work = new File(a.getCacheDir(), "manager/" + Long.toHexString(System.nanoTime()));
        return work.mkdirs();
    }

    private File copyIncoming(final Uri uri) throws IOException {
        String name = uri.getLastPathSegment() == null ? "archive" : uri.getLastPathSegment();
        final int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        try {
            final android.database.Cursor c = a.getContentResolver().query(uri, new String[]{"_display_name"}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
                } finally {
                    c.close();
                }
            }
        } catch (RuntimeException ignored) {
        }
        final File dir = new File(a.getCacheDir(), "incoming");
        dir.mkdirs();
        final File out = new File(dir, name);
        final InputStream in = a.getContentResolver().openInputStream(uri);
        if (in == null) throw new IOException("no data");
        try {
            final OutputStream os = new FileOutputStream(out);
            try {
                final byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                os.close();
            }
        } finally {
            in.close();
        }
        return out;
    }

    /** the path shown for a folder of the working copy: the archive itself is "/" */
    String virtual(final String real) {
        final String root = work.getPath();
        if (!real.startsWith(root)) return real;
        final String rel = real.substring(root.length());
        return rel.isEmpty() ? "/" : rel;
    }

    /** a typed path inside the archive (leading slash = archive root), or null when it leaves the archive */
    File resolve(final String typed) {
        try {
            final File target = new File(work, typed.startsWith("/") ? typed.substring(1) : typed).getCanonicalFile();
            final String root = work.getCanonicalPath();
            return target.getPath().equals(root) || target.getPath().startsWith(root + "/") ? target : null;
        } catch (IOException e) {
            return null;
        }
    }

    String title() {
        return (modified ? "*" : "") + source.getName();
    }

    private void updateTitle() {
        ((TextView) a.findViewById(R.id.title)).setText(title());
    }

    /** X on the left, name, Save (or a red RO), then the normal search and menu buttons; no path bar */
    void applyChrome() {
        final int c = a.foregroundColor();
        a.setIcon(R.id.sidebar_button, IconDrawable.CLOSE, c);
        a.findViewById(R.id.sidebar_button).setOnClickListener(v -> exit());
        final int slot;
        if (editable) {
            slot = R.id.archive_save;
            a.setIcon(R.id.archive_save, IconDrawable.SAVE, c);
            a.findViewById(R.id.archive_save).setVisibility(View.VISIBLE);
            a.findViewById(R.id.archive_save).setOnClickListener(v -> save(null));
        } else {
            slot = R.id.archive_ro;
            a.findViewById(R.id.archive_ro).setVisibility(View.VISIBLE);
        }
        for (int id : new int[]{R.id.title, R.id.filter}) {
            final RelativeLayout.LayoutParams params = (RelativeLayout.LayoutParams) a.findViewById(id).getLayoutParams();
            params.addRule(RelativeLayout.LEFT_OF, slot);
            a.findViewById(id).setLayoutParams(params);
        }
        updateTitle();
    }

    /** unpacks behind the usual progress popup, then shows the archive's top folder */
    void unpack() {
        Operations.run(a, "Opening", false, progress -> Archives.extract(source, work, progress), ok -> {
            if (!ok) {
                Utils.showShort(a, "Could not open " + source.getName());
                a.finish();
                return;
            }
            loading = false;
            baseline = newest(work);
            a.listItem(work);
        });
    }

    private static long newest(final File file) {
        long latest = file.lastModified();
        final File[] children = file.listFiles();
        if (children != null) for (File child : children) latest = Math.max(latest, newest(child));
        return latest;
    }

    /** anything in the working folder changed since it was unpacked or last saved */
    void checkModified() {
        if (loading || modified || !editable) return;
        a.executor.execute(() -> {
            if (newest(work) == baseline) return;
            a.runOnUiThread(() -> {
                modified = true;
                updateTitle();
            });
        });
    }

    void save(final Runnable after) {
        if (!editable || loading) return;
        checkModified();
        final File[] items = work.listFiles();
        final ArrayList<File> list = new ArrayList<>();
        if (items != null) list.addAll(Arrays.asList(items));
        if (format == Archives.Format.GZ && (list.size() != 1 || !list.get(0).isFile())) {
            Utils.showShort(a, "A .gz can hold one file only");
            return;
        }
        final File temp = new File(source.getParentFile(), source.getName() + ".tmp");
        Operations.run(a, "Saving", false, progress -> {
            progress.total = Math.max(1, Archives.workOf(list));
            try {
                Archives.compress(list, temp, format, progress);
                if (progress.cancelled) {
                    temp.delete();
                    return;
                }
                if (!temp.renameTo(source)) throw new IOException("Could not replace the archive");
                if (contentTarget != null) {
                    final OutputStream os = a.getContentResolver().openOutputStream(contentTarget, "wt");
                    if (os == null) throw new IOException("Could not write back");
                    try {
                        final InputStream in = new java.io.FileInputStream(source);
                        try {
                            final byte[] buf = new byte[16384];
                            int n;
                            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                        } finally {
                            in.close();
                        }
                    } finally {
                        os.close();
                    }
                }
            } catch (Exception e) {
                temp.delete();
                throw e;
            }
        }, ok -> {
            if (!ok) {
                Utils.showShort(a, "Not saved");
                return;
            }
            modified = false;
            baseline = newest(work);
            updateTitle();
            Utils.showShort(a, "Saved");
            if (after != null) after.run();
        });
    }

    /** back goes up inside the archive, and out of the viewer from its top folder */
    boolean back() {
        final String here = a.currentState.filePath;
        if (!loading && here != null && !here.equals(work.getPath())) {
            a.listItem(new File(here).getParentFile(), false);
            return true;
        }
        exit();
        return true;
    }

    void exit() {
        if (!modified) {
            a.finish();
            return;
        }
        final PopupDialog dialog = new PopupDialog(a);
        dialog.setTitle("Unsaved changes");
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        final TextView saveRow = a.newListRow("Save");
        saveRow.setOnClickListener(v -> {
            dialog.dismiss();
            save(a::finish);
        });
        final TextView discardRow = a.newListRow("Discard");
        discardRow.setOnClickListener(v -> {
            dialog.dismiss();
            a.finish();
        });
        final TextView keepRow = a.newListRow("Keep editing");
        keepRow.setOnClickListener(v -> dialog.dismiss());
        a.addListRow(box, saveRow);
        a.addListRow(box, discardRow);
        a.addListRow(box, keepRow);
        dialog.setContentView(box);
        dialog.show();
    }

    void cleanup() {
        if (work != null) new Thread(() -> FileOperation.delete(work)).start();
    }
}
