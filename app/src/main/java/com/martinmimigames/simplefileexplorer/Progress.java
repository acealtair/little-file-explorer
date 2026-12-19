package com.martinmimigames.simplefileexplorer;

/** Shared state of a running operation: the popup reads it, the worker thread writes it. */
final class Progress {
    volatile boolean cancelled;
    volatile long total;
    volatile long done;
    volatile String label = "";
    /** delete counts files and folders; copy and move count bytes */
    boolean countNodes;

    void advance(long amount) {
        done += amount;
    }
}
