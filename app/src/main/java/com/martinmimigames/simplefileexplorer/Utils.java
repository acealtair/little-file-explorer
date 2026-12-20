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
        runOnMain(() -> Toast.makeText(context, text, Toast.LENGTH_SHORT).show());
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
}
