package com.martinmimigames.simplefileexplorer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;

/** Reads ISO 9660 images (Joliet names when present, else Rock Ridge or plain names). Read-only. */
final class Iso {
    private Iso() {}

    private static final int SECTOR = 2048;

    private static long le32(final byte[] b, final int o) {
        return (b[o] & 0xffL) | (b[o + 1] & 0xffL) << 8 | (b[o + 2] & 0xffL) << 16 | (b[o + 3] & 0xffL) << 24;
    }

    static void extract(final File image, final File destination, final Progress p) throws IOException {
        final RandomAccessFile in = new RandomAccessFile(image, "r");
        try {
            if (p != null) p.total = Math.max(1, image.length());
            long rootExtent = -1, rootSize = 0;
            boolean joliet = false;
            final byte[] sector = new byte[SECTOR];
            for (int s = 16; s < 64; s++) {
                in.seek((long) s * SECTOR);
                if (in.read(sector) < SECTOR) break;
                if (sector[1] != 'C' || sector[2] != 'D' || sector[3] != '0' || sector[4] != '0' || sector[5] != '1') break;
                final int type = sector[0] & 0xff;
                if (type == 255) break;
                final boolean isJoliet = type == 2 && sector[88] == '%' && sector[89] == '/'
                        && (sector[90] == '@' || sector[90] == 'C' || sector[90] == 'E');
                if (type == 1 || isJoliet) {
                    if (type == 1 && rootExtent >= 0) continue;
                    rootExtent = le32(sector, 156 + 2);
                    rootSize = le32(sector, 156 + 10);
                    joliet = isJoliet;
                    if (isJoliet) break;
                }
            }
            if (rootExtent < 0) throw new IOException("Not an ISO 9660 image");
            if (!destination.isDirectory() && !destination.mkdirs())
                throw new IOException("Could not create " + destination.getName());
            walk(in, rootExtent, rootSize, destination, joliet, p, 0);
        } finally {
            in.close();
        }
    }

    private static void walk(final RandomAccessFile in, final long extent, final long size, final File dir,
                             final boolean joliet, final Progress p, final int depth) throws IOException {
        if (depth > 64) throw new IOException("Directories nested too deep");
        final byte[] data = new byte[(int) Math.min(size, 64L * 1024 * 1024)];
        in.seek(extent * SECTOR);
        in.readFully(data);
        int pos = 0;
        while (pos < data.length) {
            final int len = data[pos] & 0xff;
            if (len == 0) {
                pos = (pos / SECTOR + 1) * SECTOR;
                continue;
            }
            if (pos + len > data.length || len < 34) break;
            final int nameLen = data[pos + 32] & 0xff;
            final boolean isDir = (data[pos + 25] & 2) != 0;
            final long childExtent = le32(data, pos + 2);
            final long childSize = le32(data, pos + 10);
            String name = null;
            if (!(nameLen == 1 && (data[pos + 33] == 0 || data[pos + 33] == 1))) {
                if (joliet) {
                    name = new String(data, pos + 33, nameLen, "UTF-16BE");
                } else {
                    name = new String(data, pos + 33, nameLen, "ISO-8859-1");
                    int suffixStart = 33 + nameLen + ((nameLen & 1) == 0 ? 1 : 0);
                    final String rock = rockRidgeName(data, pos + suffixStart, pos + len);
                    if (rock != null) name = rock;
                }
                final int semi = name.indexOf(';');
                if (semi >= 0) name = name.substring(0, semi);
                if (name.endsWith(".") && name.length() > 1) name = name.substring(0, name.length() - 1);
            }
            if (name != null && name.length() > 0) {
                name = name.replace('/', '_');
                final File target = Archives.safeTarget(dir, name);
                Archives.label(p, name);
                if (isDir) {
                    target.mkdirs();
                    walk(in, childExtent, childSize, target, joliet, p, depth + 1);
                } else {
                    copy(in, childExtent * SECTOR, childSize, target, p);
                }
            }
            pos += len;
        }
    }

    /** the alternate name of a Rock Ridge entry (NM records in the system use area), or null */
    private static String rockRidgeName(final byte[] d, int from, final int end) {
        final StringBuilder name = new StringBuilder();
        boolean found = false;
        while (from + 4 <= end) {
            final int len = d[from + 2] & 0xff;
            if (len < 4 || from + len > end) break;
            if (d[from] == 'N' && d[from + 1] == 'M' && len > 5) {
                try {
                    name.append(new String(d, from + 5, len - 5, "UTF-8"));
                    found = true;
                } catch (java.io.UnsupportedEncodingException ignored) {
                }
            }
            from += len;
        }
        return found ? name.toString() : null;
    }

    private static void copy(final RandomAccessFile in, final long offset, final long length, final File out,
                             final Progress p) throws IOException {
        final File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        final OutputStream stream = new FileOutputStream(out);
        try {
            in.seek(offset);
            final byte[] buf = new byte[32768];
            long left = length;
            while (left > 0) {
                final int n = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (n < 0) throw new IOException("Image ended early");
                stream.write(buf, 0, n);
                left -= n;
                Archives.advance(p, n);
                Archives.check(p);
            }
        } finally {
            stream.close();
        }
    }
}
