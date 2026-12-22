package com.martinmimigames.simplefileexplorer;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;

/** formats handled by the native library (bz2 and 7z); everything stays usable if it cannot load */
final class NativeArchives {
    private NativeArchives() {}

    private static final boolean LOADED;

    static {
        boolean ok;
        try {
            System.loadLibrary("archives");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        LOADED = ok;
    }

    static boolean available() {
        return LOADED;
    }

    static native long bz2Open(String path);

    static native int bz2Read(long handle, byte[] buf, int off, int len);

    static native void bz2Close(long handle);

    static native int[] avifSize(String path);

    static native long avifOpen(String path);

    static native int[] avifRead(long handle, int cropLeft, int cropTop, int cropW, int cropH, int outW, int outH);

    static native void avifClose(long handle);

    /** AVIF file bytes from ARGB pixels; quality 0..100, speed 0 (slowest) to 8 */
    static native byte[] avifEncode(int[] pixels, int w, int h, int quality, int speed, boolean alpha);

    /** {width, height} of an AVIF picture, or null when the file is not one (or the library is missing) */
    static int[] avifInfo(final File file) {
        try {
            return LOADED ? avifSize(file.getAbsolutePath()) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** one part of a decoded AVIF, scaled; the picture is kept inside the handle between calls */
    static android.graphics.Bitmap avif(final long handle, final int left, final int top, final int w, final int h,
                                        final int outW, final int outH) {
        try {
            final int[] pixels = avifRead(handle, left, top, w, h, outW, outH);
            return pixels == null ? null
                    : android.graphics.Bitmap.createBitmap(pixels, outW, outH, android.graphics.Bitmap.Config.ARGB_8888);
        } catch (Throwable t) {
            return null;
        }
    }

    static native int[] webpSize(String path);

    /** a WebP file's bytes from ARGB pixels; quality 0..100 (lossy) or lossless */
    static native byte[] webpEncode(int[] pixels, int w, int h, float quality, boolean lossless);

    static native long animOpen(String path);

    static native int[] animInfo(long handle);

    static native int animNext(long handle, int[] pixels);

    static native void animReset(long handle);

    static native void animClose(long handle);

    static native int[] webpDecode(String path, int cropLeft, int cropTop, int cropW, int cropH, int outW, int outH);

    static boolean avifEncoderPresent() {
        return LOADED;
    }

    /** the WebP decoder works on every Android version the app runs on */
    static boolean webpAvailable() {
        return LOADED;
    }

    /** {width, height, 1 when animated}, or null when the file is not a WebP picture */
    static int[] webpInfo(final File file) {
        try {
            return LOADED ? webpSize(file.getAbsolutePath()) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** the part (left, top, w, h) of the picture scaled to outW x outH; left and top should be even */
    static android.graphics.Bitmap webp(final File file, final int left, final int top, final int w, final int h,
                                        final int outW, final int outH) {
        try {
            final int[] pixels = LOADED ? webpDecode(file.getAbsolutePath(), left, top, w, h, outW, outH) : null;
            return pixels == null ? null
                    : android.graphics.Bitmap.createBitmap(pixels, outW, outH, android.graphics.Bitmap.Config.ARGB_8888);
        } catch (Throwable t) {
            return null;
        }
    }

    static native long xzOpen(String path);

    static native int xzRead(long handle, byte[] buf, int off, int len);

    static native void xzClose(long handle);

    static native int sevenZipExtract(String archive, String destination);

    static void sevenZip(final File archive, final File destination) throws IOException {
        if (sevenZipExtract(archive.getAbsolutePath(), destination.getAbsolutePath()) != 0)
            throw new IOException("Could not extract the 7z archive");
    }

    static InputStream bz2Stream(final File file) throws IOException {
        return stream(file, false);
    }

    static InputStream xzStream(final File file) throws IOException {
        return stream(file, true);
    }

    private static InputStream stream(final File file, final boolean xz) throws IOException {
        final long handle = xz ? xzOpen(file.getAbsolutePath()) : bz2Open(file.getAbsolutePath());
        if (handle == 0) throw new IOException("Could not open " + file.getName());
        return new InputStream() {
            private boolean closed;

            @Override
            public int read() throws IOException {
                final byte[] one = new byte[1];
                final int n = read(one, 0, 1);
                return n <= 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) throws IOException {
                if (closed || len == 0) return closed ? -1 : 0;
                final int n = xz ? xzRead(handle, b, off, len) : bz2Read(handle, b, off, len);
                if (n == -2) throw new IOException("Damaged compressed data");
                return n;
            }

            @Override
            public void close() {
                if (!closed) {
                    closed = true;
                    if (xz) xzClose(handle);
                    else bz2Close(handle);
                }
            }
        };
    }
}
