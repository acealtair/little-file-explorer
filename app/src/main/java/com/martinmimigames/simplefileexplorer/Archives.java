package com.martinmimigames.simplefileexplorer;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** zip, tar, tar.gz and gz in plain Java: no libraries, works on every Android version. */
final class Archives {
    private Archives() {}

    enum Format {
        ZIP(".zip", "zip"),
        TAR(".tar", "tar"),
        TGZ(".tar.gz", "tar.gz"),
        GZ(".gz", "gz (one file only)"),
        BZ2(".bz2", "bz2", false),
        TBZ2(".tar.bz2", "tar.bz2", false),
        SEVENZ(".7z", "7z", false),
        XZ(".xz", "xz", false),
        TXZ(".tar.xz", "tar.xz", false),
        ISO(".iso", "iso", false);

        final String extension;
        final String label;
        /** false: can be opened and extracted but not rebuilt */
        final boolean writable;

        Format(String extension, String label) {
            this(extension, label, true);
        }

        Format(String extension, String label, boolean writable) {
            this.extension = extension;
            this.label = label;
            this.writable = writable;
        }
    }

    /** the format a file can be opened as, or null (apk, aab and everything else are not archives here) */
    static Format detect(final File file) {
        if (file == null || !file.isFile()) return null;
        final String name = file.getName().toLowerCase(Locale.ROOT);
        if (name.endsWith(".tar.gz") || name.endsWith(".tgz")) return Format.TGZ;
        if (name.endsWith(".tar")) return Format.TAR;
        if (name.endsWith(".zip")) return Format.ZIP;
        if (name.endsWith(".gz")) return Format.GZ;
        if (name.endsWith(".iso")) return Format.ISO;
        if (NativeArchives.available()) {
            if (name.endsWith(".tar.bz2") || name.endsWith(".tbz2") || name.endsWith(".tbz")) return Format.TBZ2;
            if (name.endsWith(".tar.xz") || name.endsWith(".txz")) return Format.TXZ;
            if (name.endsWith(".xz")) return Format.XZ;
            if (name.endsWith(".bz2")) return Format.BZ2;
            if (name.endsWith(".7z")) return Format.SEVENZ;
        }
        return null;
    }

    /** the format by name, or when the name says nothing (or is wrong for an explicit open) by content */
    static Format detectDeep(final File file) {
        final Format byName = detect(file);
        if (byName != null || file == null || !file.isFile()) return byName;
        return Sniff.archiveFormat(file);
    }

    /** the archive's name without its archive ending: photos.tar.gz becomes photos */
    static String baseName(final File archive) {
        final String name = archive.getName();
        final String lower = name.toLowerCase(Locale.ROOT);
        for (String ending : new String[]{".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tbz", ".tar.xz", ".txz", ".tar", ".zip", ".gz", ".bz2", ".xz", ".7z", ".iso"})
            if (lower.endsWith(ending) && name.length() > ending.length())
                return name.substring(0, name.length() - ending.length());
        return name;
    }

    /** name, or "name (extracted)", "name (extracted 2)" ... when the folder already exists */
    static File freeFolder(final File parent, final String name) {
        File candidate = new File(parent, name);
        if (!FileOperation.exists(candidate)) return candidate;
        candidate = new File(parent, name + " (extracted)");
        for (int i = 2; FileOperation.exists(candidate); i++)
            candidate = new File(parent, name + " (extracted " + i + ")");
        return candidate;
    }

    /** a file name that does not exist yet: name.ext, name (1).ext ... */
    static File freeFile(final File parent, final String name, final String extension) {
        File candidate = new File(parent, name + extension);
        for (int i = 1; FileOperation.exists(candidate); i++)
            candidate = new File(parent, name + " (" + i + ")" + extension);
        return candidate;
    }

    static void check(final Progress p) {
        if (p != null && p.cancelled) throw new CancellationException();
    }

    static void label(final Progress p, final String text) {
        if (p != null) p.label = text;
    }

    static void advance(final Progress p, final long amount) {
        if (p != null) p.advance(amount);
    }

    // ------------------------------------------------------------ writing

    static long workOf(final List<File> sources) {
        long sum = 0;
        for (File file : sources) sum += FileOperation.weight(file);
        return sum;
    }

    static void compress(final List<File> sources, final File out, final Format format, final Progress p)
            throws IOException {
        compress(sources, out, format, 6, p);
    }

    /** level 0 stores without compressing, 9 squeezes the most; tar has no compression of its own */
    static void compress(final List<File> sources, final File out, final Format format, final int level,
                         final Progress p) throws IOException {
        boolean finished = false;
        try {
            final OutputStream raw = new BufferedOutputStream(new FileOutputStream(out), 32768);
            switch (format) {
                case ZIP: {
                    final ZipOutputStream zip = new ZipOutputStream(raw);
                    try {
                        zip.setLevel(level);
                        for (File source : sources) addZip(zip, source, source.getName(), p);
                    } finally {
                        zip.close();
                    }
                    break;
                }
                case GZ: {
                    if (sources.size() != 1 || !sources.get(0).isFile())
                        throw new IOException("gz holds exactly one file, use tar.gz for more");
                    final GZIPOutputStream gzip = gzipAt(raw, level);
                    try {
                        label(p, sources.get(0).getName());
                        pumpFile(sources.get(0), gzip, p);
                    } finally {
                        gzip.close();
                    }
                    break;
                }
                default: {
                    final OutputStream stream = format == Format.TGZ ? gzipAt(raw, level) : raw;
                    try {
                        for (File source : sources) addTar(stream, source, source.getName(), p);
                        stream.write(new byte[1024]); // two empty blocks end a tar file
                    } finally {
                        stream.close();
                    }
                }
            }
            finished = true;
        } finally {
            if (!finished) out.delete();
        }
    }

    private static GZIPOutputStream gzipAt(final OutputStream raw, final int level) throws IOException {
        return new GZIPOutputStream(raw) {
            {
                def.setLevel(level);
            }
        };
    }

    private static void pumpFile(final File file, final OutputStream out, final Progress p) throws IOException {
        final InputStream in = new FileInputStream(file);
        try {
            final byte[] buf = new byte[16384];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
                advance(p, len);
                check(p);
            }
        } finally {
            in.close();
        }
        advance(p, 1);
    }

    private static void addZip(final ZipOutputStream zip, final File file, final String name, final Progress p)
            throws IOException {
        check(p);
        label(p, file.getName());
        if (file.isDirectory()) {
            final ZipEntry entry = new ZipEntry(name + "/");
            entry.setTime(file.lastModified());
            zip.putNextEntry(entry);
            zip.closeEntry();
            advance(p, 1);
            final File[] children = file.listFiles();
            if (children == null) return;
            Arrays.sort(children);
            for (File child : children) addZip(zip, child, name + "/" + child.getName(), p);
            return;
        }
        final ZipEntry entry = new ZipEntry(name);
        entry.setTime(file.lastModified());
        zip.putNextEntry(entry);
        pumpFile(file, zip, p);
        zip.closeEntry();
    }

    private static void addTar(final OutputStream out, final File file, final String name, final Progress p)
            throws IOException {
        check(p);
        label(p, file.getName());
        if (file.isDirectory()) {
            writeTarHeader(out, name + "/", 0, file.lastModified(), true, true);
            advance(p, 1);
            final File[] children = file.listFiles();
            if (children == null) return;
            Arrays.sort(children);
            for (File child : children) addTar(out, child, name + "/" + child.getName(), p);
            return;
        }
        final long size = file.length();
        writeTarHeader(out, name, size, file.lastModified(), false, file.canExecute());
        final InputStream in = new FileInputStream(file);
        try {
            final byte[] buf = new byte[16384];
            long left = size;
            while (left > 0) {
                final int len = in.read(buf, 0, (int) Math.min(buf.length, left));
                if (len < 0) break;
                out.write(buf, 0, len);
                left -= len;
                advance(p, len);
                check(p);
            }
            if (left > 0) { // the file shrank while it was being read
                final byte[] zeros = new byte[(int) Math.min(buf.length, left)];
                while (left > 0) {
                    final int part = (int) Math.min(zeros.length, left);
                    out.write(zeros, 0, part);
                    left -= part;
                }
            }
        } finally {
            in.close();
        }
        final int pad = (int) ((512 - size % 512) % 512);
        if (pad > 0) out.write(new byte[pad]);
        advance(p, 1);
    }

    private static void writeTarHeader(final OutputStream out, final String name, final long size,
                                       final long modified, final boolean directory, final boolean executable)
            throws IOException {
        final byte[] nameBytes = name.getBytes("UTF-8");
        if (nameBytes.length > 100) {
            // GNU long name: an extra entry that carries the whole name
            final byte[] data = new byte[nameBytes.length + 1];
            System.arraycopy(nameBytes, 0, data, 0, nameBytes.length);
            out.write(tarHeader("././@LongLink".getBytes("UTF-8"), data.length, 0, 'L', 0644));
            out.write(data);
            final int pad = (512 - data.length % 512) % 512;
            if (pad > 0) out.write(new byte[pad]);
        }
        final int mode = directory ? 0755 : (executable ? 0755 : 0644);
        out.write(tarHeader(nameBytes, size, modified / 1000, directory ? '5' : '0', mode));
    }

    private static byte[] tarHeader(final byte[] name, final long size, final long modified, final char type, final int mode) {
        final byte[] h = new byte[512];
        System.arraycopy(name, 0, h, 0, Math.min(100, name.length));
        octal(h, 100, 8, mode);
        octal(h, 108, 8, 0);
        octal(h, 116, 8, 0);
        octal(h, 124, 12, size);
        octal(h, 136, 12, Math.max(0, modified));
        Arrays.fill(h, 148, 156, (byte) ' ');
        h[156] = (byte) type;
        final byte[] magic = {'u', 's', 't', 'a', 'r', ' ', ' ', 0}; // GNU format, which knows long names
        System.arraycopy(magic, 0, h, 257, magic.length);
        long sum = 0;
        for (byte b : h) sum += b & 0xFF;
        octal(h, 148, 7, sum); // six digits and a NUL
        h[155] = ' ';
        return h;
    }

    private static void octal(final byte[] h, final int offset, final int length, final long value) {
        final int width = length - 1;
        String digits = Long.toOctalString(value);
        if (digits.length() > width) digits = digits.substring(digits.length() - width);
        final int zeros = width - digits.length();
        for (int i = 0; i < zeros; i++) h[offset + i] = '0';
        for (int i = 0; i < digits.length(); i++) h[offset + zeros + i] = (byte) digits.charAt(i);
        h[offset + width] = 0;
    }

    // ------------------------------------------------------------ reading

    /** counts what is read from the archive file, so the bar shows how much of it is done */
    private static final class Counting extends FilterInputStream {
        private final Progress progress;

        Counting(InputStream in, Progress progress) {
            super(in);
            this.progress = progress;
        }

        @Override
        public int read() throws IOException {
            final int b = super.read();
            if (b >= 0) advance(progress, 1);
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            final int n = super.read(buffer, offset, length);
            if (n > 0) advance(progress, n);
            return n;
        }
    }

    static void extract(final File archive, final File destination, final Progress p) throws IOException {
        final Format format = detectDeep(archive);
        if (format == null) throw new IOException("Not a supported archive");
        if (!destination.isDirectory() && !destination.mkdirs())
            throw new IOException("Could not create " + destination.getName());
        if (format == Format.ISO) {
            Iso.extract(archive, destination, p);
            return;
        }
        if (format == Format.SEVENZ) {
            label(p, archive.getName());
            NativeArchives.sevenZip(archive, destination);
            return;
        }
        if (p != null) p.total = Math.max(1, archive.length());
        if (format == Format.ZIP) {
            // the central directory copes with everything real zips (apk, jar, docx) do; the plain stream does not
            try {
                extractZipFile(archive, destination, p);
                return;
            } catch (final IOException e) {
                if (p != null && p.cancelled) throw e;
                if (p != null) p.done = 0;
            }
        }
        final InputStream raw = new Counting(new BufferedInputStream(new FileInputStream(archive), 32768), p);
        try {
            switch (format) {
                case ZIP:
                    extractZip(raw, destination, p);
                    break;
                case TAR:
                    extractTar(raw, destination, p);
                    break;
                case TGZ:
                    extractTar(new GZIPInputStream(raw), destination, p);
                    break;
                case TBZ2: {
                    final InputStream bz = NativeArchives.bz2Stream(archive);
                    try {
                        extractTar(bz, destination, p);
                    } finally {
                        bz.close();
                    }
                    break;
                }
                case TXZ: {
                    final InputStream xz = NativeArchives.xzStream(archive);
                    try {
                        extractTar(xz, destination, p);
                    } finally {
                        xz.close();
                    }
                    break;
                }
                case XZ:
                case BZ2: {
                    final String name = baseName(archive);
                    label(p, name);
                    final InputStream bz = format == Format.XZ ? NativeArchives.xzStream(archive)
                            : NativeArchives.bz2Stream(archive);
                    try {
                        writeStream(bz, safeTarget(destination, name), -1, p);
                    } finally {
                        bz.close();
                    }
                    break;
                }
                default: {
                    final String name = baseName(archive);
                    label(p, name);
                    final GZIPInputStream gzip = new GZIPInputStream(raw);
                    writeStream(gzip, safeTarget(destination, name), -1, p);
                }
            }
        } finally {
            raw.close();
        }
    }

    static File safeTarget(final File destination, final String name) throws IOException {
        final File out = new File(destination, name);
        final String base = destination.getCanonicalPath();
        final String path = out.getCanonicalPath();
        if (!path.equals(base) && !path.startsWith(base + File.separator))
            throw new IOException("Archive has an unsafe path: " + name);
        return out;
    }

    /** writes length bytes (or everything when length is -1) to the file */
    private static void writeStream(final InputStream in, final File out, final long length, final Progress p)
            throws IOException {
        final File parent = out.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        final OutputStream stream = new FileOutputStream(out);
        try {
            final byte[] buf = new byte[16384];
            long left = length;
            while (left != 0) {
                final int want = left < 0 ? buf.length : (int) Math.min(buf.length, left);
                final int len = in.read(buf, 0, want);
                if (len < 0) {
                    if (left > 0) throw new IOException("Archive ended early");
                    break;
                }
                stream.write(buf, 0, len);
                if (left > 0) left -= len;
                check(p);
            }
        } finally {
            stream.close();
        }
    }

    private static void extractZipFile(final File archive, final File destination, final Progress p) throws IOException {
        final java.util.zip.ZipFile zip = new java.util.zip.ZipFile(archive);
        try {
            final java.util.Enumeration<? extends ZipEntry> entries = zip.entries();
            while (entries.hasMoreElements()) {
                check(p);
                final ZipEntry entry = entries.nextElement();
                final String name = entry.getName();
                label(p, name);
                final File out = safeTarget(destination, name);
                if (entry.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                final InputStream in = zip.getInputStream(entry);
                try {
                    writeStream(in, out, -1, p);
                } finally {
                    in.close();
                }
                if (entry.getTime() > 0) out.setLastModified(entry.getTime());
                advance(p, Math.max(0, entry.getCompressedSize()));
            }
        } finally {
            zip.close();
        }
    }

    private static void extractZip(final InputStream raw, final File destination, final Progress p) throws IOException {
        final ZipInputStream zip = new ZipInputStream(raw);
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            check(p);
            final String name = entry.getName();
            label(p, name);
            final File out = safeTarget(destination, name);
            if (entry.isDirectory()) {
                out.mkdirs();
                continue;
            }
            writeStream(zip, out, -1, p);
            if (entry.getTime() > 0) out.setLastModified(entry.getTime());
        }
    }

    private static boolean readBlock(final InputStream in, final byte[] block) throws IOException {
        int have = 0;
        while (have < block.length) {
            final int n = in.read(block, have, block.length - have);
            if (n < 0) return false;
            have += n;
        }
        return true;
    }

    private static void skip(final InputStream in, long count) throws IOException {
        final byte[] sink = new byte[8192];
        while (count > 0) {
            final int n = in.read(sink, 0, (int) Math.min(sink.length, count));
            if (n < 0) throw new IOException("Archive ended early");
            count -= n;
        }
    }

    private static String cString(final byte[] h, final int offset, final int length) throws IOException {
        int end = offset;
        while (end < offset + length && h[end] != 0) end++;
        return new String(h, offset, end - offset, "UTF-8");
    }

    private static long number(final byte[] h, final int offset, final int length) {
        if ((h[offset] & 0x80) != 0) { // binary form, used for very big numbers
            long value = 0;
            for (int i = 1; i < length; i++) value = (value << 8) | (h[offset + i] & 0xFF);
            return value;
        }
        long value = 0;
        for (int i = offset; i < offset + length; i++) {
            final int c = h[i];
            if (c == 0 || c == ' ') {
                if (value == 0 && c == ' ') continue;
                break;
            }
            if (c < '0' || c > '7') break;
            value = value * 8 + (c - '0');
        }
        return value;
    }

    private static byte[] readBytes(final InputStream in, final long size) throws IOException {
        if (size > 1 << 20) throw new IOException("Archive header is too big");
        final byte[] data = new byte[(int) size];
        int have = 0;
        while (have < data.length) {
            final int n = in.read(data, have, data.length - have);
            if (n < 0) throw new IOException("Archive ended early");
            have += n;
        }
        return data;
    }

    /** the path record of a pax header, or null */
    private static String paxPath(final byte[] data) throws IOException {
        int pos = 0;
        while (pos < data.length) {
            int space = pos;
            while (space < data.length && data[space] != ' ') space++;
            if (space >= data.length) break;
            int length;
            try {
                length = Integer.parseInt(new String(data, pos, space - pos, "UTF-8"));
            } catch (NumberFormatException e) {
                break;
            }
            if (length <= 0 || pos + length > data.length) break;
            final String record = new String(data, space + 1, pos + length - space - 2, "UTF-8");
            if (record.startsWith("path=")) return record.substring(5);
            pos += length;
        }
        return null;
    }

    private static void extractTar(final InputStream in, final File destination, final Progress p) throws IOException {
        final byte[] h = new byte[512];
        String pendingName = null;
        while (readBlock(in, h)) {
            check(p);
            boolean empty = true;
            for (byte b : h) if (b != 0) {
                empty = false;
                break;
            }
            if (empty) break;

            final long size = number(h, 124, 12);
            final int padding = (int) ((512 - size % 512) % 512);
            char type = (char) h[156];
            if (type == 0) type = '0';

            if (type == 'L') {
                pendingName = cString(readBytes(in, size), 0, (int) size);
                skip(in, padding);
                continue;
            }
            if (type == 'x') {
                final String path = paxPath(readBytes(in, size));
                if (path != null) pendingName = path;
                skip(in, padding);
                continue;
            }

            String name = cString(h, 0, 100);
            final boolean ustar = h[257] == 'u' && h[258] == 's' && h[259] == 't' && h[260] == 'a' && h[261] == 'r' && h[262] == 0;
            if (ustar) {
                final String prefix = cString(h, 345, 155);
                if (prefix.length() > 0) name = prefix + "/" + name;
            }
            if (pendingName != null) {
                name = pendingName;
                pendingName = null;
            }

            if (type == '5') {
                if (name.length() > 0) safeTarget(destination, name).mkdirs();
                skip(in, size + padding);
            } else if (type == '0' || type == '7') {
                label(p, name);
                final File out = safeTarget(destination, name);
                writeStream(in, out, size, p);
                skip(in, padding);
                final long modified = number(h, 136, 12) * 1000;
                if (modified > 0) out.setLastModified(modified);
            } else {
                skip(in, size + padding); // links, devices and other special entries are left out
            }
        }
    }
}
