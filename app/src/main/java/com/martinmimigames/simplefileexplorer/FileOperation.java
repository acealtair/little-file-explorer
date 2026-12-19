package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import mg.utils.notify.ToastHelper;

import java.io.*;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Objects;

public class FileOperation {

    /** set by Operations while a copy, move or delete runs; null otherwise */
    static volatile Progress progress;

    static boolean cancelled() {
        final Progress p = progress;
        return p != null && p.cancelled;
    }

    private static void advance(long amount) {
        final Progress p = progress;
        if (p != null) p.advance(amount);
    }

    private static void label(String name) {
        final Progress p = progress;
        if (p != null) p.label = name;
    }

    /** how much work a file or folder is: bytes (plus one per item) for copy and move */
    static long weight(final File file) {
        if (file.isDirectory()) {
            long sum = 1;
            final File[] children = file.listFiles();
            if (children != null) for (File child : children) sum += weight(child);
            return sum;
        }
        return file.length() + 1;
    }

    /** number of files and folders, for delete */
    static long nodes(final File file) {
        long sum = 1;
        if (file.isDirectory()) {
            final File[] children = file.listFiles();
            if (children != null) for (File child : children) sum += nodes(child);
        }
        return sum;
    }


    public static File[] getAllStorages(final Context context) {
        final ArrayList<File> result = new ArrayList<>();
        File primary = Environment.getExternalStorageDirectory();
        if (primary == null) primary = new File("/storage/emulated/0");
        result.add(primary.getAbsoluteFile());

        // SD card: ask the platform first, then look at the usual mount names (/storage/extSdCard and friends)
        final ArrayList<File> found = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            try {
                for (File dir : context.getExternalFilesDirs(null)) {
                    if (dir == null) continue;
                    final String path = dir.getAbsolutePath();
                    final int cut = path.lastIndexOf("/Android/");
                    if (cut > 0) found.add(new File(path.substring(0, cut)));
                }
            } catch (RuntimeException ignored) {
            }
        }
        final String secondary = System.getenv("SECONDARY_STORAGE");
        if (secondary != null) for (String path : secondary.split(":")) found.add(new File(path));
        final String[] names = {"extSdCard", "sdcard1", "external_sd", "external_SD", "ext_sd", "sdcard0", "MicroSD"};
        for (String name : names) {
            found.add(new File("/storage", name));
            found.add(new File("/mnt", name));
        }
        final File[] mounts = new File("/storage").listFiles();
        if (mounts != null) for (File mount : mounts) found.add(mount);

        for (File candidate : found) {
            final String name = candidate.getName();
            if (name.equals("emulated") || name.equals("self") || name.equals("knox-emulated")
                    || name.startsWith("sdcard0")) continue;
            if (!candidate.isDirectory()) continue;
            try {
                if (candidate.getCanonicalFile().equals(primary.getCanonicalFile())) continue;
                if (candidate.getCanonicalPath().startsWith(primary.getCanonicalPath() + "/")) continue;
                final File real = candidate.getCanonicalFile();
                boolean duplicate = false;
                for (File have : result) if (have.getCanonicalFile().equals(real)) duplicate = true;
                if (!duplicate && real.list() != null) result.add(candidate.getAbsoluteFile());
            } catch (java.io.IOException | RuntimeException ignored) {
            }
            if (result.size() > 1) break;
        }
        return result.toArray(new File[0]);
    }

    // ------------------------------------------------------------ root helpers

    /** root is only used where the app itself is locked out; everything else stays a normal operation */
    private static boolean cannotWrite(final File file) {
        final File parent = file.getParentFile();
        return parent != null && !parent.canWrite();
    }

    private static boolean rootFor(final File src, final File dst) {
        return RootShell.enabled && (src instanceof RootFile || cannotWrite(src) || cannotWrite(dst));
    }

    /** like File.exists(), but also sees files inside folders the app cannot read (when root is on) */
    public static boolean exists(final File file) {
        if (file.exists()) return true;
        return RootShell.enabled && cannotWrite(file) && RootShell.exists(file);
    }

    public static boolean rename(final File src, final File dst) {
        if (src.renameTo(dst)) return true;
        return RootShell.enabled && RootShell.move(src, dst);
    }

    public static boolean makeFolder(final File folder) {
        if (folder.mkdirs()) return true;
        return RootShell.enabled && RootShell.makeFolder(folder);
    }

    public static boolean makeFile(final File file) {
        try {
            if (file.createNewFile()) return true;
        } catch (IOException ignored) {
        }
        return RootShell.enabled && RootShell.makeFile(file);
    }

    public static boolean move(final File src, final File dst) {
        if (dst.equals(src))
            return true;
        if (cancelled()) return false;
        final long work = progress == null ? 0 : weight(src);

        // add (copy) to back of file/folder name to avoid overwrite
        if (exists(dst))
            return move(src, new File(dst.getParent(), getMiddleName(dst) + "(copy)" + getNameExtension(dst)));

        if (rootFor(src, dst)) {
            final boolean moved = RootShell.move(src, dst);
            if (moved) advance(work);
            return moved;
        }

        // move logic based on android version, if failed, use copy & delete logic
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                Files.move(Paths.get(src.getPath()), Paths.get(dst.getPath()));
                advance(work);
                return true;
            } catch (IOException ignored) {
            }
        } else {
            if (src.renameTo(dst)) {
                advance(work);
                return true;
            }
        }

        // if move logic didn't work, try copy & delete
        if (copy(src, dst)) {
            final Progress keep = progress;
            progress = null; // the copy already counted the work
            try {
                return delete(src);
            } finally {
                progress = keep;
            }
        }
        if (cancelled()) return false;
        return RootShell.enabled && RootShell.move(src, dst);
    }

    public static boolean copy(final File src, final File dst) {
        if (cancelled()) return false;
        // add (copy) to back of file/folder name to avoid overwrite
        if (exists(dst))
            return copy(src, new File(dst.getParent(), getMiddleName(dst) + "(copy)" + getNameExtension(dst)));

        if (RootShell.enabled && (src instanceof RootFile || cannotWrite(dst)))
            return RootShell.copy(src, dst);

        // open & walk directory to copy data
        if (src.isDirectory()) {
            final File[] children = src.listFiles();
            if (children == null) return RootShell.enabled && RootShell.copy(src, dst);
            // create required folder to copy to
            if (!dst.mkdir())
                return RootShell.enabled && RootShell.copy(src, dst);
            advance(1);

            // copy each item in directory
            for (File file : children) {
                if (!copy(file, new File(dst.getPath(), file.getName())))
                    return false;
            }
            return true;
        }

        // copy data inside file
        if (src.isFile()) {
            label(src.getName());
            try {
                final InputStream in = new FileInputStream(src);
                final OutputStream out = new FileOutputStream(dst);
                boolean stopped = false;
                try {
                    final byte[] buf = new byte[16384];
                    int len;
                    while ((len = in.read(buf)) > 0) {
                        out.write(buf, 0, len);
                        advance(len);
                        if (cancelled()) {
                            stopped = true;
                            break;
                        }
                    }
                } finally {
                    in.close();
                    out.close();
                }
                if (stopped) {
                    dst.delete();
                    return false;
                }
                dst.setLastModified(src.lastModified());
                advance(1);
                return true;
            } catch (IOException ignored) {
            } // fall through to the root attempt
        }
        return RootShell.enabled && RootShell.copy(src, dst);
    }

    private static String getMiddleName(final File file) {
        final int lastDot = file.getName().lastIndexOf('.');
        if (lastDot >= 0) {
            return file.getName().substring(0, lastDot);
        }
        return file.getName();
    }

    private static String getNameExtension(final File file) {
        final int lastDot = file.getName().lastIndexOf('.');
        if (lastDot >= 0) {
            return file.getName().substring(lastDot);
        }
        return "";
    }

    public static boolean delete(final File file) {
        if (RootShell.enabled && (file instanceof RootFile || cannotWrite(file)))
            return RootShell.delete(file);
        if (deleteNormally(file)) return true;
        return RootShell.enabled && RootShell.delete(file);
    }

    private static boolean deleteNormally(final File file) {
        if (cancelled()) return false;
        try {
            if (file.isFile()) {
                label(file.getName());
                final boolean gone = file.delete();
                if (gone) advance(1);
                return gone;
            } else if (file.isDirectory()) {
                final File[] subFiles = file.listFiles();
                if (subFiles == null) return false;
                for (File subFile : subFiles) {
                    if (!deleteNormally(subFile))
                        return false;
                }
                final boolean gone = file.delete();
                if (gone) advance(1);
                return gone;
            }
        } catch (SecurityException ignored) {
            // cannot be deleted
        }
        return false;
    }

    public static String getReadableMemorySize(long size) {
        String unit = "B";
        if (size <= 1000L) {
            return size + unit;
        }
        final String[] units = {"KB", "MB", "GB", "TB", "PB"};
        size = size * 100;
        for (int unitJump = 0; size >= 100000 && unitJump < units.length; unitJump++) {
            size = size / 1000L;
            unit = units[unitJump];
        }
        float sizeWithPoint = size / 100f;
        return sizeWithPoint + unit;
    }

    /**
     * Calculates the MD5 of a file.
     * @param context the activity context
     * @param file the file to calculate the md5 for
     * @return a String containing the md5 or null if interrupted/error
     */
    public static String getMD5(Context context, File file) {
        try (var inputStream = new FileInputStream(file)) {
            var digest = MessageDigest.getInstance("MD5");
            var buffer = new byte[1024];
            int readSize;
            while ((readSize = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, readSize);
                if (Thread.currentThread().isInterrupted()) return null;
            }
            return new BigInteger(1, digest.digest()).toString(16);
        } catch (NoSuchAlgorithmException e) {
            ToastHelper.showShort(context, "No md5 support from device");
        } catch (FileNotFoundException e) {
            // should not happen,
            // file must exist before invoking this method
        } catch (IOException ignored) {
            // should not happen
        }
        return null;
    }
}
