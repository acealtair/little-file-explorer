package com.martinmimigames.simplefileexplorer;

import java.io.File;
import java.util.Locale;

/** the two heavy still formats decoded natively whole (AVIF and JPEG XL): which one a file is, and how to open it */
final class Pictures {
    static final int NONE = 0, AVIF = 1, JXL = 2;

    private Pictures() {}

    static int kind(final File file) {
        final String n = file.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".avif")) return AVIF;
        if (n.endsWith(".jxl")) return JXL;
        if (Sniff.isAvifContent(file)) return AVIF;
        if (Sniff.isJxlContent(file)) return JXL;
        return NONE;
    }

    static int[] info(final File file) {
        final int k = kind(file);
        return k == AVIF ? NativeArchives.avifInfo(file) : k == JXL ? NativeJxl.info(file) : null;
    }

    /** decodes the whole picture and returns a handle for NativeArchives.avif / avifClose, or 0 */
    static long open(final File file) {
        final int k = kind(file);
        try {
            return k == AVIF ? NativeArchives.avifOpen(file.getAbsolutePath()) : k == JXL ? NativeJxl.openFile(file) : 0;
        } catch (Throwable t) {
            return 0;
        }
    }
}
