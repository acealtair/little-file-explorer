package com.martinmimigames.simplefileexplorer;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

/**
 * Renames many files to one pattern: typing "example.txt" turns the files, in the order
 * given, into example_1.txt, example_2.txt and so on. The extension can be changed too.
 */
final class BulkRename {
    private BulkRename() {
    }

    /** returns null when everything was renamed, otherwise a short message for the user */
    static String run(final List<File> files, final String typed) {
        final String name = typed.trim();
        if (name.length() == 0 || name.contains("/")) return "Invalid name";

        // a dot in the first position is part of the name, not an extension
        final int dot = name.lastIndexOf('.');
        final String base = dot > 0 ? name.substring(0, dot) : name;
        final String extension = dot > 0 ? name.substring(dot) : "";

        final int count = files.size();
        final File[] targets = new File[count];
        final HashSet<String> sources = new HashSet<>();
        for (final File file : files) sources.add(file.getPath());

        for (int i = 0; i < count; i++) {
            final File file = files.get(i);
            targets[i] = new File(file.getParentFile(), base + "_" + (i + 1) + extension);
            // an existing file is fine only if it is one of the files being renamed
            if (FileOperation.exists(targets[i]) && !sources.contains(targets[i].getPath()))
                return targets[i].getName() + " already exists";
        }

        // Two steps so names can swap safely, for example when example_2 is renamed to example_1
        // while example_1 is also being renamed.
        final File[] temporary = new File[count];
        final long stamp = System.nanoTime();
        for (int i = 0; i < count; i++) {
            final File file = files.get(i);
            if (file.getPath().equals(targets[i].getPath())) continue;
            temporary[i] = new File(file.getParentFile(), ".rename_" + stamp + "_" + i);
            if (!FileOperation.rename(file, temporary[i])) {
                restore(files, temporary);
                return "Could not rename " + file.getName();
            }
        }
        for (int i = 0; i < count; i++) {
            if (temporary[i] == null) continue;
            if (!FileOperation.rename(temporary[i], targets[i])) {
                final String failed = files.get(i).getName();
                // put the unfinished ones back under their own names
                final ArrayList<File> rest = new ArrayList<>();
                final ArrayList<File> restTemp = new ArrayList<>();
                for (int j = i; j < count; j++) {
                    if (temporary[j] == null) continue;
                    rest.add(files.get(j));
                    restTemp.add(temporary[j]);
                }
                restore(rest, restTemp.toArray(new File[0]));
                return "Could not rename " + failed;
            }
        }
        return null;
    }

    private static void restore(final List<File> originals, final File[] temporary) {
        for (int i = 0; i < temporary.length; i++)
            if (temporary[i] != null && FileOperation.exists(temporary[i])) FileOperation.rename(temporary[i], originals.get(i));
    }
}
