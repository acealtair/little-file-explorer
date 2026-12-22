package com.martinmimigames.simplefileexplorer;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** The few small helpers the app needs: toast, clipboard, run on the main thread. */
public final class Utils {
    private Utils() {}

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** runs on the main thread: right away when already there, otherwise posted */
    public static void runOnMain(Runnable task) {
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else MAIN.post(task);
    }

    public static void showShort(final Context context, final CharSequence text) {
        runOnMain(() -> {
            try {
                final float d = context.getResources().getDisplayMetrics().density;
                int fg = 0xFFFFFFFF, bg = 0xFF303030;
                if (context instanceof MainActivity) {
                    fg = ((MainActivity) context).foregroundColor() | 0xFF000000;
                    final android.util.TypedValue v = new android.util.TypedValue();
                    if (context.getTheme().resolveAttribute(R.attr.topbarbg, v, true)
                            && v.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                            && v.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) bg = v.data | 0xFF000000;
                }
                final android.widget.TextView view = new android.widget.TextView(context);
                view.setText(text);
                view.setTextColor(fg);
                view.setTextSize(14);
                view.setPadding((int) (16 * d), (int) (10 * d), (int) (16 * d), (int) (10 * d));
                final android.graphics.drawable.GradientDrawable shape = new android.graphics.drawable.GradientDrawable();
                shape.setColor(bg);
                final boolean rounded = context.getSharedPreferences(context.getPackageName(), Context.MODE_PRIVATE)
                        .getBoolean(Preferences.ROUNDED_KEY, true);
                shape.setCornerRadius(rounded ? 12 * d : 0);
                shape.setStroke(1, (fg & 0x00FFFFFF) | 0x44000000);
                view.setBackgroundDrawable(shape);
                final Toast toast = new Toast(context);
                toast.setView(view);
                toast.setDuration(Toast.LENGTH_SHORT);
                toast.setGravity(android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL, 0, (int) (90 * d));
                toast.show();
            } catch (Throwable t) {
                Toast.makeText(context, text, Toast.LENGTH_SHORT).show();
            }
        });
    }

    @SuppressWarnings("deprecation")
    public static void copyText(Context context, CharSequence text) {
        if (Build.VERSION.SDK_INT >= 11) {
            final android.content.ClipboardManager manager =
                    (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            manager.setPrimaryClip(android.content.ClipData.newPlainText("text", text));
        } else {
            final android.text.ClipboardManager manager =
                    (android.text.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            manager.setText(text);
        }
    }

    /** the text on the clipboard, or an empty string */
    @SuppressWarnings("deprecation")
    public static String getClipboardText(Context context) {
        CharSequence text = null;
        if (Build.VERSION.SDK_INT >= 11) {
            final android.content.ClipboardManager manager =
                    (android.content.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            final android.content.ClipData clip = manager.getPrimaryClip();
            if (clip != null && clip.getItemCount() > 0) text = clip.getItemAt(0).coerceToText(context);
        } else {
            final android.text.ClipboardManager manager =
                    (android.text.ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
            text = manager.getText();
        }
        return text == null ? "" : text.toString();
    }

    /** copies the data behind a content address into the cache so it can be read like a file */
    static java.io.File copyToCache(final android.content.Context context, final android.net.Uri uri)
            throws java.io.IOException {
        String name = uri.getLastPathSegment() == null ? "file" : uri.getLastPathSegment();
        final int slash = name.lastIndexOf('/');
        if (slash >= 0) name = name.substring(slash + 1);
        try {
            final android.database.Cursor c = context.getContentResolver().query(uri, new String[]{"_display_name"}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst() && c.getString(0) != null) name = c.getString(0);
                } finally {
                    c.close();
                }
            }
        } catch (RuntimeException ignored) {
        }
        final java.io.File dir = new java.io.File(context.getCacheDir(), "incoming");
        dir.mkdirs();
        final java.io.File out = new java.io.File(dir, name);
        final java.io.InputStream in = context.getContentResolver().openInputStream(uri);
        if (in == null) throw new java.io.IOException("no data");
        try {
            final java.io.OutputStream os = new java.io.FileOutputStream(out);
            try {
                final byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            } finally {
                os.close();
            }
        } finally {
            in.close();
        }
        return out;
    }
}
