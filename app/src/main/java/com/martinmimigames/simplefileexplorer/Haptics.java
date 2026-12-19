package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.os.Vibrator;

/** Short vibration feedback, all switched by one Settings toggle. */
final class Haptics {
    private Haptics() {}

    private static Vibrator vibrator(MainActivity activity) {
        if (activity == null || !activity.hapticsEnabled) return null;
        return (Vibrator) activity.getSystemService(Context.VIBRATOR_SERVICE);
    }

    private static void play(MainActivity activity, long... pattern) {
        try {
            final Vibrator vibrator = vibrator(activity);
            if (vibrator == null) return;
            if (pattern.length == 1) vibrator.vibrate(pattern[0]);
            else vibrator.vibrate(pattern, -1);
        } catch (RuntimeException ignored) {
            // no vibrator, or no permission: feedback is optional
        }
    }

    /** a tiny tick, for dragging the scrollbar */
    static void tick(MainActivity activity) { play(activity, 12); }

    /** one short vibration: rename, remount */
    static void one(MainActivity activity) { play(activity, 35); }

    /** two quick vibrations: delete */
    static void two(MainActivity activity) { play(activity, 0, 30, 80, 30); }
}
