package com.martinmimigames.simplefileexplorer;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;

/** Recognises files by their content, for names that say nothing (no ending, .bin, .dat ...). */
final class Sniff {
    private Sniff() {}

    static final int NONE = 0, IMAGE = 1, ARCHIVE = 2, TEXT = 3;

    private static final String[] VAGUE = {"bin", "dat", "data", "tmp", "temp", "bak", "part", "download",
            "crdownload", "file", "old", "orig", "unknown"};

    /** true when the name gives no hint about what the file is */
    static boolean vagueName(final File file) {
        final String name = file.getName();
        final int dot = name.lastIndexOf('.');
        if (dot <= 0) return true;
        final String ending = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        for (String v : VAGUE) if (v.equals(ending)) return true;
        return false;
    }

    private static byte[] read(final File file, final long offset, final int length) {
        try {
            final RandomAccessFile in = new RandomAccessFile(file, "r");
            try {
                if (in.length() <= offset) return new byte[0];
                in.seek(offset);
                final byte[] buf = new byte[(int) Math.min(length, in.length() - offset)];
                in.readFully(buf);
                return buf;
            } finally {
                in.close();
            }
        } catch (IOException | RuntimeException e) {
            return new byte[0];
        }
    }

    private static boolean starts(final byte[] b, final int... magic) {
        if (b.length < magic.length) return false;
        for (int i = 0; i < magic.length; i++) if ((b[i] & 0xff) != magic[i]) return false;
        return true;
    }

    static boolean isImageContent(final File file) {
        final byte[] h = read(file, 0, 16);
        if (isAvifContent(file) || isJxlContent(file) || starts(h, 0x89, 'P', 'N', 'G') || starts(h, 0xFF, 0xD8, 0xFF) || starts(h, 'B', 'M')) return true;
        return h.length >= 12 && starts(h, 'R', 'I', 'F', 'F') && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P';
    }

    /** a JPEG XL picture: a bare codestream (FF 0A) or the ISO container signature */
    static boolean isJxlContent(final File file) {
        final byte[] h = read(file, 0, 12);
        if (h.length >= 2 && (h[0] & 0xff) == 0xFF && h[1] == 0x0A) return true;
        return h.length >= 12 && h[0] == 0 && h[1] == 0 && h[2] == 0 && h[3] == 0x0C && h[4] == 'J' && h[5] == 'X'
                && h[6] == 'L' && h[7] == ' ';
    }

    /** an AVIF picture: a "ftyp" box whose brand is avif or avis */
    static boolean isAvifContent(final File file) {
        final byte[] h = read(file, 0, 16);
        return h.length >= 12 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p' && h[8] == 'a' && h[9] == 'v'
                && h[10] == 'i' && (h[11] == 'f' || h[11] == 's');
    }

    /** the archive format the content says it is, or null (formats that need the native library only when it loaded) */
    static Archives.Format archiveFormat(final File file) {
        final byte[] h = read(file, 0, 512);
        if (starts(h, 'P', 'K', 3, 4) || starts(h, 'P', 'K', 5, 6)) return Archives.Format.ZIP;
        if (starts(h, 0x1F, 0x8B)) return Archives.Format.GZ;
        if (h.length >= 262 && h[257] == 'u' && h[258] == 's' && h[259] == 't' && h[260] == 'a' && h[261] == 'r')
            return Archives.Format.TAR;
        final byte[] iso = read(file, 32769, 5);
        if (starts(iso, 'C', 'D', '0', '0', '1')) return Archives.Format.ISO;
        if (!NativeArchives.available()) return null;
        if (starts(h, '7', 'z', 0xBC, 0xAF, 0x27, 0x1C)) return Archives.Format.SEVENZ;
        if (starts(h, 0xFD, '7', 'z', 'X', 'Z', 0)) return Archives.Format.XZ;
        if (starts(h, 'B', 'Z', 'h')) return Archives.Format.BZ2;
        return null;
    }

    static boolean looksLikeText(final File file) {
        if (file.length() > 16L * 1024 * 1024) return false;
        final byte[] h = read(file, 0, 4096);
        if (starts(h, 0xFF, 0xFE) || starts(h, 0xFE, 0xFF)) return true;
        if (h.length == 0) return file.length() == 0;
        int odd = 0;
        for (byte b : h) {
            final int c = b & 0xff;
            if (c == 0) return false;
            if (c < 32 && c != '\n' && c != '\r' && c != '\t' && c != '\f' && c != 27) odd++;
        }
        return odd * 50 <= h.length;
    }

    static int kind(final File file) {
        if (!file.isFile() || !file.canRead()) return NONE;
        if (isImageContent(file)) return IMAGE;
        if (archiveFormat(file) != null) return ARCHIVE;
        if (looksLikeText(file)) return TEXT;
        return NONE;
    }
}
