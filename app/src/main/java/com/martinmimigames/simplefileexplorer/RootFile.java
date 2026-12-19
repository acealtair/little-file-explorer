package com.martinmimigames.simplefileexplorer;

import java.io.File;

/** A directory entry read through root, for places the app itself cannot stat or list. */
final class RootFile extends File {
    private final boolean directory;
    private final long size;
    private final long modified;
    /** nine characters such as rwxr-xr-x */
    final String permissions;

    RootFile(File parent, String name, boolean directory, long size, long modified, String permissions) {
        super(parent, name);
        this.directory = directory;
        this.size = size;
        this.modified = modified;
        this.permissions = permissions;
    }

    @Override public boolean isDirectory() { return directory; }
    @Override public boolean isFile() { return !directory; }
    @Override public boolean exists() { return true; }
    @Override public boolean canRead() { return true; }
    @Override public long length() { return size; }
    @Override public long lastModified() { return modified; }
}
