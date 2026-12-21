package com.martinmimigames.simplefileexplorer;

import java.io.File;

/** JPEG XL, in its own native library so that a failure to load it only costs this one format */
final class NativeJxl {
    private static boolean loaded;

    static {
        try {
            System.loadLibrary("jxlbridge");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
    }

    private NativeJxl() {}

    static native int[] size(String path);

    static native long open(String path);

    static boolean available() {
        return loaded;
    }

    static int[] info(final File file) {
        try {
            return loaded ? size(file.getAbsolutePath()) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    static long openFile(final File file) {
        try {
            return loaded ? open(file.getAbsolutePath()) : 0;
        } catch (Throwable t) {
            return 0;
        }
    }
}
