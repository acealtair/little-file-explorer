package com.martinmimigames.simplefileexplorer;

import android.graphics.Bitmap;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** Animated GIF and animated WebP, both drawing frames into one bitmap that the image viewer shows. */
final class Animations {
    private Animations() {}

    /** an animated page, or null when the file is a still picture or not one of these formats */
    static ImageStage.Page open(final File file) {
        try {
            final byte[] head = new byte[6];
            final FileInputStream in = new FileInputStream(file);
            int got;
            try {
                got = in.read(head);
            } finally {
                in.close();
            }
            if (got == 6 && head[0] == 'G' && head[1] == 'I' && head[2] == 'F') return gif(file);
            if (got == 6 && head[0] == 'R' && head[1] == 'I' && head[2] == 'F' && head[3] == 'F') {
                final int[] info = NativeArchives.webpInfo(file);
                if (info != null && info[2] == 1) return webp(file);
            }
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
        return null;
    }

    private static ImageStage.Page page(final Bitmap bitmap, final ImageStage.Anim anim, final int w, final int h) {
        final ImageStage.Page page = new ImageStage.Page();
        page.bmp = bitmap;
        page.fullW = w;
        page.fullH = h;
        page.anim = anim;
        return page;
    }

    // ------------------------------------------------------------ GIF

    private static ImageStage.Page gif(final File file) throws IOException {
        if (file.length() > 64L * 1024 * 1024) return null;
        final byte[] data = new byte[(int) file.length()];
        final FileInputStream in = new FileInputStream(file);
        try {
            int at = 0, n;
            while (at < data.length && (n = in.read(data, at, data.length - at)) > 0) at += n;
        } finally {
            in.close();
        }
        final GifDecoder decoder = new GifDecoder(data);
        final Bitmap bitmap = Bitmap.createBitmap(decoder.width, decoder.height, Bitmap.Config.ARGB_8888);
        final ImageStage.Anim anim = new ImageStage.Anim() {
            private int shown;
            private int played;
            private int wait = 100;
            private boolean done;

            @Override
            public synchronized boolean step() {
                if (done) return false;
                if (!decoder.next()) {
                    // end of the file: a single picture stops, others start over
                    played++;
                    if (shown <= 1 || (decoder.loops != 0 && played >= decoder.loops)) {
                        done = true;
                        return false;
                    }
                    decoder.reset();
                    shown = 0;
                    if (!decoder.next()) {
                        done = true;
                        return false;
                    }
                }
                shown++;
                wait = decoder.delay();
                bitmap.setPixels(decoder.pixels(), 0, decoder.width, 0, 0, decoder.width, decoder.height);
                return true;
            }

            @Override
            public int delay() {
                return wait;
            }

            @Override
            public void close() {
            }
        };
        if (!anim.step()) return null; // no readable frame at all
        return page(bitmap, anim, decoder.width, decoder.height);
    }

    // ------------------------------------------------------------ WebP

    private static ImageStage.Page webp(final File file) {
        final long handle = NativeArchives.animOpen(file.getAbsolutePath());
        if (handle == 0) return null;
        final int[] info = NativeArchives.animInfo(handle);
        if (info == null || info[0] <= 0 || info[1] <= 0 || (long) info[0] * info[1] > 12_000_000L) {
            NativeArchives.animClose(handle);
            return null;
        }
        final int w = info[0], h = info[1], loops = info[3];
        final int[] pixels = new int[w * h];
        final Bitmap bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        final ImageStage.Anim anim = new ImageStage.Anim() {
            private boolean closed;
            private int lastStamp;
            private int played;
            private int wait = 100;

            @Override
            public synchronized boolean step() {
                if (closed) return false;
                int stamp = NativeArchives.animNext(handle, pixels);
                if (stamp < 0) {
                    played++;
                    if (info[2] <= 1 || (loops != 0 && played >= loops)) return false;
                    NativeArchives.animReset(handle);
                    lastStamp = 0;
                    stamp = NativeArchives.animNext(handle, pixels);
                    if (stamp < 0) return false;
                }
                wait = Math.max(20, stamp - lastStamp);
                lastStamp = stamp;
                bitmap.setPixels(pixels, 0, w, 0, 0, w, h);
                return true;
            }

            @Override
            public int delay() {
                return wait;
            }

            @Override
            public synchronized void close() {
                if (!closed) {
                    closed = true;
                    NativeArchives.animClose(handle);
                }
            }
        };
        if (!anim.step()) {
            anim.close();
            return null;
        }
        return page(bitmap, anim, w, h);
    }
}
