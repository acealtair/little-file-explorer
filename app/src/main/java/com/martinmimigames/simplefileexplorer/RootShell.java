package com.martinmimigames.simplefileexplorer;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Runs commands through "su" (Magisk, KernelSU, LineageOS root, ...). Call from a background thread only. */
final class RootShell {
    private RootShell() {}

    /** mirrors the Settings switch so file operations can fall back to root when the app is locked out */
    static volatile boolean enabled;

    static final class Result {
        final int code;
        final ArrayList<String> lines;
        Result(int code, ArrayList<String> lines) {
            this.code = code;
            this.lines = lines;
        }
    }

    static final class Mount {
        final String point;
        final boolean writable;
        Mount(String point, boolean writable) {
            this.point = point;
            this.writable = writable;
        }
    }

    static String quote(String text) {
        return "'" + text.replace("'", "'\\''") + "'";
    }

    // one long-lived su process: root is asked for once, not for every command
    private static Process session;
    private static java.io.OutputStream sessionIn;
    private static BufferedReader sessionOut;
    private static final String END = "__LFE_END__";

    private static void closeSession() {
        if (session != null) session.destroy();
        session = null;
        sessionIn = null;
        sessionOut = null;
    }

    /** ends the root session, e.g. when root is switched off */
    static synchronized void close() {
        closeSession();
    }

    /** one command as root; null when su is missing or cannot be started */
    static synchronized Result run(String command) {
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                if (session == null) {
                    session = new ProcessBuilder("su").redirectErrorStream(true).start();
                    sessionIn = session.getOutputStream();
                    sessionOut = new BufferedReader(new InputStreamReader(session.getInputStream()));
                }
                sessionIn.write(("{ " + command + "\n} 2>&1\necho \"" + END + "$?\"\n").getBytes("UTF-8"));
                sessionIn.flush();
                final ArrayList<String> lines = new ArrayList<>();
                String line;
                while ((line = sessionOut.readLine()) != null) {
                    final int mark = line.indexOf(END);
                    if (mark >= 0) {
                        if (mark > 0) lines.add(line.substring(0, mark));
                        int code = 1;
                        try {
                            code = Integer.parseInt(line.substring(mark + END.length()).trim());
                        } catch (NumberFormatException ignored) { }
                        return new Result(code, lines);
                    }
                    lines.add(line);
                }
                closeSession(); // the process ended (root denied or killed): try once more with a fresh one
            } catch (Exception e) {
                closeSession();
            }
        }
        return null;
    }

    /** true when root was granted (this is where the root manager asks the user) */
    static boolean check() {
        final Result result = run("id");
        if (result == null) return false;
        for (String line : result.lines) if (line.contains("uid=0")) return true;
        return false;
    }

    private static final Pattern LS_LINE = Pattern.compile(
            "^([\\-dlcbps])([rwxsStT\\-]{9})\\.?\\s+\\d+\\s+\\S+\\s+\\S+\\s+(?:\\d+,\\s*)?(\\d+)\\s+"
                    + "(\\d{4}-\\d{2}-\\d{2})\\s+(\\d{2}:\\d{2})\\s+(.*)$");

    /** lists a folder as root, or null when that did not work */
    static ArrayList<RootFile> list(File folder) {
        final Result result = run("ls -lAL " + quote(folder.getPath()));
        if (result == null) return null;
        final ArrayList<RootFile> entries = new ArrayList<>();
        final SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        for (String line : result.lines) {
            final Matcher m = LS_LINE.matcher(line);
            if (!m.matches()) continue;
            long modified = 0;
            try {
                final Date date = format.parse(m.group(4) + " " + m.group(5));
                if (date != null) modified = date.getTime();
            } catch (java.text.ParseException ignored) { }
            long size = 0;
            try {
                size = Long.parseLong(m.group(3));
            } catch (NumberFormatException ignored) { }
            entries.add(new RootFile(folder, m.group(6), m.group(1).equals("d"), size, modified, m.group(2)));
        }
        if (entries.isEmpty() && result.code != 0) return null;
        return entries;
    }

    /** rwx characters to a mode such as 0755 (set-id and sticky bits are left out) */
    static int modeBits(String permissions) {
        int mode = 0;
        for (int i = 0; i < 9 && i < permissions.length(); i++) {
            final char c = permissions.charAt(i);
            final boolean on = i % 3 == 0 ? c == 'r' : i % 3 == 1 ? c == 'w' : (c == 'x' || c == 's' || c == 't');
            if (on) mode |= 1 << (8 - i);
        }
        return mode;
    }

    static boolean chmod(List<File> files, int mode, boolean recursive) {
        if (files.isEmpty()) return true;
        final StringBuilder command = new StringBuilder("chmod ");
        if (recursive) command.append("-R ");
        command.append(Integer.toOctalString(mode));
        for (File file : files) command.append(' ').append(quote(file.getPath()));
        final Result result = run(command.toString());
        return result != null && result.code == 0;
    }

    /** the mount that holds this path, read from /proc (works without root) */
    static Mount mountFor(String path) {
        String bestPoint = null;
        boolean writable = false;
        try (BufferedReader reader = new BufferedReader(new FileReader("/proc/self/mounts"))) {
            String line;
            while ((line = reader.readLine()) != null) {
                final String[] parts = line.split(" ");
                if (parts.length < 4) continue;
                final String point = parts[1].replace("\\040", " ");
                final boolean inside = point.equals("/") || path.equals(point) || path.startsWith(point + "/");
                if (inside && (bestPoint == null || point.length() >= bestPoint.length())) {
                    bestPoint = point;
                    writable = false;
                    for (String option : parts[3].split(",")) if (option.equals("rw")) writable = true;
                }
            }
        } catch (Exception e) {
            return null;
        }
        return bestPoint == null ? null : new Mount(bestPoint, writable);
    }

    static boolean remount(String point, boolean writable) {
        final Result result = run("mount -o remount," + (writable ? "rw" : "ro") + " " + quote(point));
        return result != null && result.code == 0;
    }

    private static boolean ok(String command) {
        final Result result = run(command);
        return result != null && result.code == 0;
    }

    static boolean exists(File file) {
        return ok("test -e " + quote(file.getPath()));
    }

    static boolean move(File src, File dst) {
        return ok("mv " + quote(src.getPath()) + " " + quote(dst.getPath()));
    }

    static boolean copy(File src, File dst) {
        return ok("cp -a " + quote(src.getPath()) + " " + quote(dst.getPath()));
    }

    static boolean delete(File file) {
        return ok("rm -rf " + quote(file.getPath()));
    }

    static boolean makeFolder(File folder) {
        return ok("mkdir -p " + quote(folder.getPath()));
    }

    static boolean makeFile(File file) {
        return ok("touch " + quote(file.getPath()));
    }
}
