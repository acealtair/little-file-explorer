package com.martinmimigames.simplefileexplorer;

/** A small GIF decoder written for this app (no platform support needed): one frame per call, with disposal and transparency. */
final class GifDecoder {
    private final byte[] d;
    private int pos;
    final int width, height;
    private int[] globalPalette;
    private final int framesStart;
    private final int[] canvas;
    private int[] backup;
    private int lastDispose, lastX, lastY, lastW, lastH;
    private int delay = 100;
    /** 0 = repeat forever, otherwise how many times it plays; 1 when the file does not say */
    int loops = 1;

    GifDecoder(final byte[] data) {
        d = data;
        if (data.length < 13 || data[0] != 'G' || data[1] != 'I' || data[2] != 'F')
            throw new IllegalArgumentException("not a GIF");
        width = u16(6);
        height = u16(8);
        if (width <= 0 || height <= 0 || (long) width * height > 12_000_000L)
            throw new IllegalArgumentException("unsupported size");
        final int flags = d[10] & 0xff;
        pos = 13;
        if ((flags & 0x80) != 0) {
            globalPalette = palette(2 << (flags & 7));
        }
        framesStart = pos;
        canvas = new int[width * height];
    }

    int[] pixels() {
        return canvas;
    }

    /** how long the current frame stays, in milliseconds */
    int delay() {
        return delay;
    }

    void reset() {
        pos = framesStart;
        java.util.Arrays.fill(canvas, 0);
        lastDispose = 0;
    }

    private int u8() {
        return pos < d.length ? d[pos++] & 0xff : 0;
    }

    private int u16(final int at) {
        return (d[at] & 0xff) | (d[at + 1] & 0xff) << 8;
    }

    private int[] palette(final int count) {
        final int[] p = new int[count];
        for (int i = 0; i < count && pos + 2 < d.length; i++) {
            p[i] = 0xFF000000 | (d[pos] & 0xff) << 16 | (d[pos + 1] & 0xff) << 8 | (d[pos + 2] & 0xff);
            pos += 3;
        }
        return p;
    }

    private void skipBlocks() {
        int n = u8();
        while (n > 0 && pos < d.length) {
            pos += n;
            n = u8();
        }
    }

    /** draws the next frame into pixels(); false when the file has no more frames */
    boolean next() {
        int dispose = 0, transparent = -1;
        while (pos < d.length) {
            final int block = u8();
            if (block == 0x3B) return false;
            if (block == 0x21) { // extension
                final int label = u8();
                if (label == 0xF9) {
                    u8(); // block size (4)
                    final int flags = u8();
                    dispose = (flags >> 2) & 7;
                    final int cs = u16(pos);
                    pos += 2;
                    delay = cs <= 1 ? 100 : cs * 10;
                    final int t = u8();
                    transparent = (flags & 1) != 0 ? t : -1;
                    u8();
                } else if (label == 0xFF) {
                    final int size = u8();
                    final boolean netscape = size == 11 && pos + 14 < d.length && d[pos] == 'N' && d[pos + 1] == 'E';
                    pos += size;
                    if (netscape && pos + 3 < d.length && d[pos] == 3 && d[pos + 1] == 1) {
                        loops = u16(pos + 2);
                        pos += 4;
                    }
                    skipBlocks();
                } else {
                    skipBlocks();
                }
            } else if (block == 0x2C) { // image
                final int x = u16(pos), y = u16(pos + 2), w = u16(pos + 4), h = u16(pos + 6);
                pos += 8;
                final int flags = u8();
                final boolean interlaced = (flags & 0x40) != 0;
                final int[] colors = (flags & 0x80) != 0 ? palette(2 << (flags & 7)) : globalPalette;
                if (colors == null) return false;
                // what the previous frame asked for happens before this one is drawn
                if (lastDispose == 2) clear(lastX, lastY, lastW, lastH);
                else if (lastDispose == 3 && backup != null) System.arraycopy(backup, 0, canvas, 0, canvas.length);
                if (dispose == 3) {
                    if (backup == null) backup = new int[canvas.length];
                    System.arraycopy(canvas, 0, backup, 0, canvas.length);
                }
                final byte[] index = new byte[Math.max(0, w * h)];
                decodeLzw(u8(), index);
                draw(index, x, y, w, h, interlaced, colors, transparent);
                lastDispose = dispose;
                lastX = x;
                lastY = y;
                lastW = w;
                lastH = h;
                return true;
            } else {
                return false;
            }
        }
        return false;
    }

    private void clear(final int x, final int y, final int w, final int h) {
        for (int row = y; row < y + h && row < height; row++)
            for (int col = x; col < x + w && col < width; col++) canvas[row * width + col] = 0;
    }

    private void draw(final byte[] index, final int x, final int y, final int w, final int h,
                      final boolean interlaced, final int[] colors, final int transparent) {
        int row = 0, pass = 1, step = 8;
        for (int i = 0; i < h; i++) {
            int line = i;
            if (interlaced) {
                if (row >= h) {
                    pass++;
                    row = pass == 2 ? 4 : pass == 3 ? 2 : 1;
                    step = pass == 2 ? 8 : pass == 3 ? 4 : 2;
                }
                line = row;
                row += step;
            }
            final int cy = line + y;
            if (cy >= height) continue;
            for (int j = 0; j < w; j++) {
                final int cx = x + j;
                if (cx >= width) break;
                final int c = index[i * w + j] & 0xff;
                if (c == transparent || c >= colors.length) continue;
                canvas[cy * width + cx] = colors[c];
            }
        }
    }

    /** reads the image's LZW data blocks into color indexes; unreadable data leaves the rest as zero */
    private void decodeLzw(final int minCode, final byte[] out) {
        if (minCode < 1 || minCode > 11) {
            skipBlocks();
            return;
        }
        final int clear = 1 << minCode, end = clear + 1;
        int avail = clear + 2, codeSize = minCode + 1, codeMask = (1 << codeSize) - 1;
        final short[] prefix = new short[4096];
        final byte[] suffix = new byte[4096];
        final byte[] stack = new byte[4097];
        for (int i = 0; i < clear; i++) suffix[i] = (byte) i;
        int oldCode = -1, first = 0, top = 0, bits = 0, datum = 0, blockLeft = 0, written = 0;
        while (written < out.length) {
            if (top > 0) {
                out[written++] = stack[--top];
                continue;
            }
            if (bits < codeSize) {
                if (blockLeft == 0) {
                    blockLeft = u8();
                    if (blockLeft == 0) break;
                }
                datum += u8() << bits;
                bits += 8;
                blockLeft--;
                continue;
            }
            int code = datum & codeMask;
            datum >>= codeSize;
            bits -= codeSize;
            if (code > avail || code == end) break;
            if (code == clear) {
                codeSize = minCode + 1;
                codeMask = (1 << codeSize) - 1;
                avail = clear + 2;
                oldCode = -1;
                continue;
            }
            if (oldCode == -1) {
                out[written++] = suffix[code];
                oldCode = code;
                first = code;
                continue;
            }
            final int inCode = code;
            if (code == avail) {
                stack[top++] = (byte) first;
                code = oldCode;
            }
            while (code > clear) {
                stack[top++] = suffix[code];
                code = prefix[code];
            }
            first = suffix[code] & 0xff;
            if (avail >= 4096) break;
            stack[top++] = (byte) first;
            prefix[avail] = (short) oldCode;
            suffix[avail] = (byte) first;
            avail++;
            if ((avail & codeMask) == 0 && avail < 4096) {
                codeSize++;
                codeMask += avail;
            }
            oldCode = inCode;
        }
        // the rest of this image's data blocks
        pos += blockLeft;
        skipBlocks();
    }
}
