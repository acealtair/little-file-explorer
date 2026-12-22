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

    static void write(final Bitmap bmp, final int target, final int quality, final File out) throws IOException {
        final OutputStream os = new FileOutputStream(out);
        try {
            if (target == BMP) {
                writeBmp(bmp, os);
            } else {
                final Bitmap.CompressFormat fmt = target == JPEG ? Bitmap.CompressFormat.JPEG
                        : target == WEBP ? Bitmap.CompressFormat.valueOf("WEBP") : Bitmap.CompressFormat.PNG;
                Bitmap src = bmp;
                if (target == JPEG && bmp.hasAlpha()) {
                    // JPEG has no transparency: put the picture on white
                    src = Bitmap.createBitmap(bmp.getWidth(), bmp.getHeight(), Bitmap.Config.ARGB_8888);
                    final android.graphics.Canvas c = new android.graphics.Canvas(src);
                    c.drawColor(0xFFFFFFFF);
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
    private static void writeBmp(final Bitmap bmp, final OutputStream os) throws IOException {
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
                    r = (r * a + 255 * (255 - a)) / 255;
                    g = (g * a + 255 * (255 - a)) / 255;
                    b = (b * a + 255 * (255 - a)) / 255;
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
    static List<File> outputs(final List<File> files, final int target) {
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
            while (out.exists() || !taken.add(out.getPath().toLowerCase(Locale.ROOT))) {
                out = new File(f.getParentFile(), name + "_" + i++ + "." + ext);
            }
            result.add(out);
        }
        return result;
    }

    static void start(final MainActivity activity, final List<File> files, final int target, final int quality) {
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
                        write(bmp, target, quality, outs.get(i));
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

    /** the target picker */
    static void choose(final MainActivity activity, final List<File> files) {
        final ArrayList<String> names = new ArrayList<>();
        final ArrayList<Runnable> acts = new ArrayList<>();
        names.add("PNG (lossless)");
        acts.add(() -> start(activity, files, PNG, 100));
        names.add("JPEG (high quality)");
        acts.add(() -> start(activity, files, JPEG, 92));
        names.add("JPEG (small)");
        acts.add(() -> start(activity, files, JPEG, 70));
        if (webpWritable()) {
            names.add("WebP (high quality)");
            acts.add(() -> start(activity, files, WEBP, 92));
            names.add("WebP (small)");
            acts.add(() -> start(activity, files, WEBP, 70));
        }
        names.add("BMP");
        acts.add(() -> start(activity, files, BMP, 100));
        PopupDialog.choose(activity, activity.foregroundColor(), "Convert to",
                names.toArray(new String[0]), acts.toArray(new Runnable[0]));
    }
}
