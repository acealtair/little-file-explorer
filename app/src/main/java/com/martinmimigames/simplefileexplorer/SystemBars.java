package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;

/** colors for the status bar and the three-button navigation bar, and hiding them; each step needs its Android version and is skipped on older ones */
final class SystemBars {
    private SystemBars() {}

    private static boolean light(final int color) {
        final int r = (color >> 16) & 0xff, g = (color >> 8) & 0xff, b = color & 0xff;
        return (r * 299 + g * 587 + b * 114) / 1000 > 150;
    }

    /** paints both bars; dark icons are used on light colors where the system allows it */
    static void color(final Activity activity, final int top, final int bottom) {
        if (Build.VERSION.SDK_INT < 21) return;
        try {
            final Window window = activity.getWindow();
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(top | 0xFF000000);
            window.setNavigationBarColor(bottom | 0xFF000000);
            if (Build.VERSION.SDK_INT >= 23) {
                final View decor = window.getDecorView();
                int flags = decor.getSystemUiVisibility();
                flags = light(top) ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= 26)
                    flags = light(bottom) ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                decor.setSystemUiVisibility(flags);
            }
        } catch (RuntimeException ignored) {
        }
    }

    /** full screen for the image viewer: both bars away (older phones lose the status bar only) */
    static void hide(final Activity activity, final boolean hidden) {
        try {
            final Window window = activity.getWindow();
            if (Build.VERSION.SDK_INT >= 16) {
                final View decor = window.getDecorView();
                int flags = decor.getSystemUiVisibility();
                final int mask = View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | (Build.VERSION.SDK_INT >= 19 ? View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY : 0);
                flags = hidden ? flags | mask : flags & ~mask;
                decor.setSystemUiVisibility(flags);
            } else if (hidden) {
                window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
        } catch (RuntimeException ignored) {
        }
    }
}
