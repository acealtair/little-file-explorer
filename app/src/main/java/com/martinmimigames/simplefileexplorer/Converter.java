package com.martinmimigames.simplefileexplorer;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/** Converts still pictures of any readable format into JPEG, PNG, WebP or BMP, next to the originals. */
final class Converter {
    private Converter() {}

    static final int JPEG = 0, PNG = 1, WEBP = 2, BMP = 3;

    static String ext(final int target) {
        return target == JPEG ? "jpg" : target == PNG ? "png" : target == WEBP ? "webp" : "bmp";
    }

    static boolean webpWritable() {
        try {
            Bitmap.CompressFormat.valueOf("WEBP");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static String lossyName() {
        try {
            Bitmap.CompressFormat.valueOf("WEBP_LOSSY");
            return "WEBP_LOSSY";
        } catch (Throwable t) {
            return "WEBP";
        }
    }

    /** lossless WebP needs the platform encoder of Android 11+ */
    static boolean losslessWebp() {
        try {
            Bitmap.CompressFormat.valueOf("WEBP_LOSSLESS");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean allImages(final List<File> files) {
        if (files.isEmpty()) return false;
        for (final File f : files) if (!f.isFile() || !ImageViewerActivity.isImage(f)) return false;
        return true;
    }

    private static String extOf(final File f) {
        final String n = f.getName();
        final int dot = n.lastIndexOf('.');
        return dot < 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String baseOf(final File f) {
        final String n = f.getName();
        final int dot = n.lastIndexOf('.');
        return dot <= 0 ? n : n.substring(0, dot);
    }

    /** the full picture, or null when it cannot be read */
    static Bitmap decode(final File file) {
        try {
            final int kind = Pictures.kind(file);
            if (kind != Pictures.NONE) {
                final int[] size = Pictures.info(file);
                final long handle = Pictures.open(file);
                if (size == null || handle == 0) return null;
                try {
                    return NativeArchives.avif(handle, 0, 0, size[0], size[1], size[0], size[1]);
                } finally {
                    try { NativeArchives.avifClose(handle); } catch (Throwable ignored) { }
                }
            }
            final Bitmap plain = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (plain != null) return plain;
            final int[] size = NativeArchives.webpInfo(file);
            return size == null ? null : NativeArchives.webp(file, 0, 0, size[0], size[1], size[0], size[1]);
        } catch (Throwable t) {
            return null;
        }
    }

    static void write(final Bitmap bmp, final int target, final int quality, final boolean lossless,
                      final int background, final File out) throws IOException {
        final OutputStream os = new FileOutputStream(out);
        try {
            if (target == BMP) {
                writeBmp(bmp, background, os);
            } else {
                final Bitmap.CompressFormat fmt = target == JPEG ? Bitmap.CompressFormat.JPEG
                        : target == WEBP ? Bitmap.CompressFormat.valueOf(lossless ? "WEBP_LOSSLESS" : (lossyName())) : Bitmap.CompressFormat.PNG;
                Bitmap src = bmp;
                if (target == JPEG && bmp.hasAlpha()) {
                    // JPEG has no transparency: put the picture on white
                    src = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.ARGB_8888);
                    final android.graphics.Canvas c = new android.graphics.Canvas(src);
                    c.drawColor(background);
                    c.drawBitmap(bmp, 0, 0, null);
                }
                if (!src.compress(fmt, quality, os)) throw new IOException("encode failed");
                if (src != bmp) src.recycle();
            }
        } finally {
            os.close();
        }
    }

    /** 24 bit BMP, transparency flattened on white */
    private static void writeBmp(final Bitmap bmp, final int background, final OutputStream os) throws IOException {
        final int w = bmp.getWidth(), h = bmp.getHeight();
        final int stride = (w * 3 + 3) & ~3;
        final int dataSize = stride * h;
        final byte[] head = new byte[54];
        put(head, 0, 0x4D42, 2);
        put(head, 2, 54 + dataSize, 4);
        put(head, 10, 54, 4);
        put(head, 14, 40, 4);
        put(head, 18, w, 4);
        put(head, 22, h, 4);
        put(head, 26, 1, 2);
        put(head, 28, 24, 2);
        put(head, 34, dataSize, 4);
        os.write(head);
        final int[] row = new int[w];
        final byte[] line = new byte[stride];
        for (int y = h - 1; y >= 0; y--) {
            bmp.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                final int p = row[x];
                final int a = p >>> 24;
                int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                if (a != 255) {
                    final int br = (background >> 16) & 255, bg = (background >> 8) & 255, bb = background & 255;
                    r = (r * a + br * (255 - a)) / 255;
                    g = (g * a + bg * (255 - a)) / 255;
                    b = (b * a + bb * (255 - a)) / 255;
                }
                line[x * 3] = (byte) b;
                line[x * 3 + 1] = (byte) g;
                line[x * 3 + 2] = (byte) r;
            }
            os.write(line);
        }
    }

    private static void put(final byte[] a, final int at, final int value, final int len) {
        for (int i = 0; i < len; i++) a[at + i] = (byte) (value >> (8 * i));
    }

    /** output file names: base.ext, or base(srcext).ext when two sources would land on the same name */
    static List<File> outputs(final List<File> files, final int target, final boolean moved) {
        final String ext = ext(target);
        final HashMap<String, Integer> uses = new HashMap<>();
        for (final File f : files) {
            final String key = f.getParent() + "/" + baseOf(f).toLowerCase(Locale.ROOT);
            final Integer n = uses.get(key);
            uses.put(key, n == null ? 1 : n + 1);
        }
        final ArrayList<File> result = new ArrayList<>();
        final java.util.HashSet<String> taken = new java.util.HashSet<>();
        for (final File f : files) {
            final String key = f.getParent() + "/" + baseOf(f).toLowerCase(Locale.ROOT);
            String name = baseOf(f);
            if (uses.get(key) > 1 || extOf(f).equals(ext)) name = name + "(" + extOf(f) + ")";
            File out = new File(f.getParentFile(), name + "." + ext);
            int i = 1;
            while ((out.exists() && !moved) || !taken.add(out.getPath().toLowerCase(Locale.ROOT))) {
                out = new File(f.getParentFile(), name + "_" + i++ + "." + ext);
            }
            result.add(out);
        }
        return result;
    }

    private static String normExt(final File f) {
        final String e = extOf(f);
        return e.equals("jpeg") || e.equals("jpe") ? "jpg" : e;
    }

    static void start(final MainActivity activity, final List<File> all, final int target, final int quality,
                      final boolean lossless, final int background, final boolean skipSame, final boolean keepOld) {
        final ArrayList<File> files = new ArrayList<>();
        for (final File f : all) if (!(skipSame && normExt(f).equals(ext(target)))) files.add(f);
        if (files.isEmpty()) {
            Utils.showShort(activity, "Nothing to convert");
            return;
        }
        final List<File> outs = outputs(files, target, keepOld);
        Operations.run(activity, "Converting", false, progress -> {
            progress.total = files.size();
            int failed = 0;
            for (int i = 0; i < files.size(); i++) {
                if (progress.cancelled) break;
                final File src = files.get(i);
                progress.label = src.getName();
                final Bitmap bmp = decode(src);
                boolean ok = false;
                if (bmp != null) {
                    final long stamp = src.lastModified();
                    File moved = null;
                    try {
                        if (keepOld) {
                            final File dir = src.getParentFile();
                            final File old = new File(dir, "old" + dir.getName());
                            old.mkdirs();
                            moved = new File(old, src.getName());
                            int n = 1;
                            while (moved.exists()) moved = new File(old, "_" + n++ + "_" + src.getName());
                            if (!src.renameTo(moved)) {
                                moved = null;
                                throw new IOException("cannot move original");
                            }
                        }
                        write(bmp, target, quality, lossless, background, outs.get(i));
                        if (keepOld) outs.get(i).setLastModified(stamp + 1000);
                        ok = true;
                    } catch (Throwable t) {
                        outs.get(i).delete();
                        if (moved != null) moved.renameTo(src);
                    }
                    bmp.recycle();
                }
                if (!ok) failed++;
                progress.advance(1);
            }
            if (failed > 0) throw new IOException(failed + " could not be converted");
        }, ok -> {
            if (activity.currentState.filePath != null) activity.listItem(activity.currentState.filePath);
        });
    }

    static String lossyName() {
        try {
            Bitmap.CompressFormat.valueOf("WEBP_LOSSY");
            return "WEBP_LOSSY";
        } catch (Throwable t) {
            return "WEBP";
        }
    }

    /** lossless WebP needs the platform encoder of Android 11+ */
    static boolean losslessWebp() {
        try {
            Bitmap.CompressFormat.valueOf("WEBP_LOSSLESS");
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean allImages(final List<File> files) {
        if (files.isEmpty()) return false;
        for (final File f : files) if (!f.isFile() || !ImageViewerActivity.isImage(f)) return false;
        return true;
    }

    private static String extOf(final File f) {
        final String n = f.getName();
        final int dot = n.lastIndexOf('.');
        return dot < 0 ? "" : n.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String baseOf(final File f) {
        final String n = f.getName();
        final int dot = n.lastIndexOf('.');
        return dot <= 0 ? n : n.substring(0, dot);
    }

    /** the full picture, or null when it cannot be read */
    static Bitmap decode(final File file) {
        try {
            final int kind = Pictures.kind(file);
            if (kind != Pictures.NONE) {
                final int[] size = Pictures.info(file);
                final long handle = Pictures.open(file);
                if (size == null || handle == 0) return null;
                try {
                    return NativeArchives.avif(handle, 0, 0, size[0], size[1], size[0], size[1]);
                } finally {
                    try { NativeArchives.avifClose(handle); } catch (Throwable ignored) { }
                }
            }
            final Bitmap plain = BitmapFactory.decodeFile(file.getAbsolutePath());
            if (plain != null) return plain;
            final int[] size = NativeArchives.webpInfo(file);
            return size == null ? null : NativeArchives.webp(file, 0, 0, size[0], size[1], size[0], size[1]);
        } catch (Throwable t) {
            return null;
        }
    }

    static void write(final Bitmap bmp, final int target, final int quality, final boolean lossless,
                      final int background, final File out) throws IOException {
        final OutputStream os = new FileOutputStream(out);
        try {
            if (target == BMP) {
                writeBmp(bmp, background, os);
            } else {
                final Bitmap.CompressFormat fmt = target == JPEG ? Bitmap.CompressFormat.JPEG
                        : target == WEBP ? Bitmap.CompressFormat.valueOf(lossless ? "WEBP_LOSSLESS" : (lossyName())) : Bitmap.CompressFormat.PNG;
                Bitmap src = bmp;
                if (target == JPEG && bmp.hasAlpha()) {
                    // JPEG has no transparency: put the picture on white
                    src = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.ARGB_8888);
                    final android.graphics.Canvas c = new android.graphics.Canvas(src);
                    c.drawColor(background);
                    c.drawBitmap(bmp, 0, 0, null);
                }
                if (!src.compress(fmt, quality, os)) throw new IOException("encode failed");
                if (src != bmp) src.recycle();
            }
        } finally {
            os.close();
        }
    }

    /** 24 bit BMP, transparency flattened on white */
    private static void writeBmp(final Bitmap bmp, final int background, final OutputStream os) throws IOException {
        final int w = bmp.getWidth(), h = bmp.getHeight();
        final int stride = (w * 3 + 3) & ~3;
        final int dataSize = stride * h;
        final byte[] head = new byte[54];
        put(head, 0, 0x4D42, 2);
        put(head, 2, 54 + dataSize, 4);
        put(head, 10, 54, 4);
        put(head, 14, 40, 4);
        put(head, 18, w, 4);
        put(head, 22, h, 4);
        put(head, 26, 1, 2);
        put(head, 28, 24, 2);
        put(head, 34, dataSize, 4);
        os.write(head);
        final int[] row = new int[w];
        final byte[] line = new byte[stride];
        for (int y = h - 1; y >= 0; y--) {
            bmp.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                final int p = row[x];
                final int a = p >>> 24;
                int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                if (a != 255) {
                    final int br = (background >> 16) & 255, bg = (background >> 8) & 255, bb = background & 255;
                    r = (r * a + br * (255 - a)) / 255;
                    g = (g * a + bg * (255 - a)) / 255;
                    b = (b * a + bb * (255 - a)) / 255;
                }
                line[x * 3] = (byte) b;
                line[x * 3 + 1] = (byte) g;
                line[x * 3 + 2] = (byte) r;
            }
            os.write(line);
        }
    }

    private static void put(final byte[] a, final int at, final int value, final int len) {
        for (int i = 0; i < len; i++) a[at + i] = (byte) (value >> (8 * i));
    }

    /** output file names: base.ext, or base(srcext).ext when two sources would land on the same name */
    static List<File> outputs(final List<File> files, final int target, final boolean moved) {
        final String ext = ext(target);
        final HashMap<String, Integer> uses = new HashMap<>();
        for (final File f : files) {
            final String key = f.getParent() + "/" + baseOf(f).toLowerCase(Locale.ROOT);
            final Integer n = uses.get(key);
            uses.put(key, n == null ? 1 : n + 1);
        }
        final ArrayList<File> result = new ArrayList<>();
        final java.util.HashSet<String> taken = new java.util.HashSet<>();
        for (final File f : files) {
            final String key = f.getParent() + "/" + baseOf(f).toLowerCase(Locale.ROOT);
            String name = baseOf(f);
            if (uses.get(key) > 1 || extOf(f).equals(ext)) name = name + "(" + extOf(f) + ")";
            File out = new File(f.getParentFile(), name + "." + ext);
            int i = 1;
            while ((out.exists() && !moved) || !taken.add(out.getPath().toLowerCase(Locale.ROOT))) {
                out = new File(f.getParentFile(), name + "_" + i++ + "." + ext);
            }
            result.add(out);
        }
        return result;
    }

    static void start(final MainActivity activity, final List<File> files, final int target, final int quality,
                      final boolean lossless, final int background) {
        final List<File> outs = outputs(files, target);
        Operations.run(activity, "Converting", false, progress -> {
            progress.total = files.size();
            int failed = 0;
            for (int i = 0; i < files.size(); i++) {
                if (progress.cancelled) break;
                progress.label = files.get(i).getName();
                final Bitmap bmp = decode(files.get(i));
                boolean ok = false;
                if (bmp != null) {
                    try {
                        write(bmp, target, quality, lossless, background, outs.get(i));
                        ok = true;
                    } catch (Throwable t) {
                        outs.get(i).delete();
                    }
                    bmp.recycle();
                }
                if (!ok) failed++;
                progress.advance(1);
            }
            if (failed > 0) throw new IOException(failed + " could not be converted");
        }, ok -> {
            if (activity.currentState.filePath != null) activity.listItem(activity.currentState.filePath);
        });
    }

    private static final String[] NAMES = {".jpeg", ".png", ".webp", ".bmp"};

    /** the Convert dialog: format drop down, quality, lossy and background shown only when they matter */
    static void choose(final MainActivity activity, final List<File> files) {
        final ArrayList<Integer> targets = new ArrayList<>();
        targets.add(JPEG);
        targets.add(PNG);
        if (webpWritable()) targets.add(WEBP);
        targets.add(BMP);
        boolean flat = false;
        for (final File f : files) {
            final String e = extOf(f);
            if (!e.equals("jpg") && !e.equals("jpeg") && !e.equals("bmp")) flat = true;
        }
        final boolean mayHaveAlpha = flat;

        final PopupDialog dialog = new PopupDialog(activity);
        dialog.setTitle("Convert to...");
        final android.widget.LinearLayout box = new android.widget.LinearLayout(activity);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setPadding(activity.dp(12), activity.dp(8), activity.dp(12), 0);

        final int[] pick = {0};
        final int[] quality = {90};
        final boolean[] lossy = {true};
        final boolean[] white = {false};
        final boolean[] skip = {true};
        final boolean[] keep = {false};
        final Runnable[] refresh = {null};

        final android.widget.TextView format = activity.newListRow("");
        final android.widget.TextView qualityLabel = new android.widget.TextView(activity);
        qualityLabel.setPadding(activity.dp(7), activity.dp(8), activity.dp(7), 0);
        final android.view.View slider;
        final Operations.IntSink moveTo;
        if (activity.currentState.theme == AppState.Theme.NATIVE) {
            final android.widget.SeekBar platform = new android.widget.SeekBar(activity);
            platform.setMax(100);
            platform.setProgress(quality[0]);
            platform.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                    if (user) {
                        quality[0] = value;
                        refresh[0].run();
                    }
                }

                @Override
                public void onStartTrackingTouch(android.widget.SeekBar bar) { }

                @Override
                public void onStopTrackingTouch(android.widget.SeekBar bar) { }
            });
            slider = platform;
            moveTo = platform::setProgress;
        } else {
            final com.martinmimigames.simplefileexplorer.view.FlatSeekBar flatBar =
                    new com.martinmimigames.simplefileexplorer.view.FlatSeekBar(activity, activity.foregroundColor());
            flatBar.setMax(100);
            flatBar.setValue(quality[0]);
            flatBar.setListener(value -> {
                quality[0] = value;
                refresh[0].run();
            });
            slider = flatBar;
            moveTo = flatBar::setValue;
        }

        final android.widget.TextView lossyRow = activity.newListRow("Lossy");
        final android.widget.CheckBox lossyBox = activity.newCheck();
        lossyBox.setChecked(true);
        lossyBox.setOnCheckedChangeListener((b, on) -> {
            lossy[0] = on;
            refresh[0].run();
        });
        final android.widget.LinearLayout lossyLine = new android.widget.LinearLayout(activity);
        lossyLine.setGravity(android.view.Gravity.CENTER_VERTICAL);
        lossyLine.addView(lossyRow, new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lossyLine.addView(lossyBox);
        lossyRow.setOnClickListener(v -> lossyBox.toggle());

        final android.widget.TextView background = activity.newListRow("");
        background.setOnClickListener(v -> {
            white[0] = !white[0];
            refresh[0].run();
        });

        refresh[0] = () -> {
            final int t = targets.get(pick[0]);
            format.setText(NAMES[t == JPEG ? 0 : t == PNG ? 1 : t == WEBP ? 2 : 3] + "   \u25BE");
            final boolean canLossless = t == WEBP && losslessWebp();
            final boolean useQuality = t == JPEG || (t == WEBP && (lossy[0] || !canLossless));
            qualityLabel.setText("Quality: " + quality[0]);
            qualityLabel.setVisibility(useQuality ? android.view.View.VISIBLE : android.view.View.GONE);
            slider.setVisibility(useQuality ? android.view.View.VISIBLE : android.view.View.GONE);
            lossyLine.setVisibility(canLossless ? android.view.View.VISIBLE : android.view.View.GONE);
            background.setText("Background: " + (white[0] ? "White" : "Black"));
            background.setVisibility(mayHaveAlpha && (t == JPEG || t == BMP)
                    ? android.view.View.VISIBLE : android.view.View.GONE);
        };

        format.setOnClickListener(v -> {
            final String[] names = new String[targets.size()];
            final Runnable[] acts = new Runnable[targets.size()];
            for (int i = 0; i < names.length; i++) {
                final int index = i, t = targets.get(i);
                names[i] = NAMES[t == JPEG ? 0 : t == PNG ? 1 : t == WEBP ? 2 : 3];
                acts[i] = () -> {
                    pick[0] = index;
                    refresh[0].run();
                };
            }
            PopupDialog.choose(activity, activity.foregroundColor(), "Format", names, acts);
        });

        box.addView(format);
        box.addView(qualityLabel);
        box.addView(slider, new android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(lossyLine);
        box.addView(background);
        final android.widget.TextView skipRow = activity.newListRow("Skip files already in this format");
        final android.widget.CheckBox skipBox = activity.newCheck();
        skipBox.setChecked(true);
        skipBox.setOnCheckedChangeListener((b, on) -> skip[0] = on);
        skipRow.setOnClickListener(v -> skipBox.toggle());
        final android.widget.LinearLayout skipLine = new android.widget.LinearLayout(activity);
        skipLine.setGravity(android.view.Gravity.CENTER_VERTICAL);
        skipLine.addView(skipRow, new android.widget.LinearLayout.LayoutParams(
                0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        skipLine.addView(skipBox);
        final android.widget.TextView saveRow = activity.newListRow("Save: next to originals");
        saveRow.setOnClickListener(v -> {
            keep[0] = !keep[0];
            saveRow.setText(keep[0] ? "Save: originals to old folder" : "Save: next to originals");
        });
        box.addView(skipLine);
        box.addView(saveRow);
        box.addView(activity.newDivider());
        final android.widget.TextView cancel = activity.newListRow("Cancel");
        final android.widget.TextView go = activity.newListRow("Convert");
        cancel.setOnClickListener(v -> dialog.dismiss());
        go.setOnClickListener(v -> {
            dialog.dismiss();
            final int t = targets.get(pick[0]);
            start(activity, files, t, quality[0], !(t == WEBP && losslessWebp() && lossy[0]) && t == WEBP && losslessWebp(),
                    white[0] ? 0xFFFFFFFF : 0xFF000000, skip[0], keep[0]);
        });
        box.addView(activity.newRowPair(cancel, go));
        refresh[0].run();
        dialog.setContentView(box);
        dialog.show();
    }
}
