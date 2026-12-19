package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.concurrent.CancellationException;

import mg.utils.notify.ToastHelper;

/** Runs copy, move, delete, compress and extract behind a popup with a progress bar and a Cancel button. */
final class Operations {
    private Operations() {}

    interface Task {
        void run(Progress progress) throws Exception;
    }

    /** takes a progress value (java.util.function needs a newer Android) */
    interface IntSink {
        void accept(int value);
    }

    interface Done {
        /** on the main thread; ok is false when the operation failed or was cancelled */
        void finished(boolean ok);
    }

    static void run(final MainActivity activity, final String title, final boolean countNodes,
                    final Task task, final Done done) {
        final Progress progress = new Progress();
        progress.countNodes = countNodes;

        final Dialog dialog = new PopupDialog(activity);
        dialog.setTitle(title);
        dialog.setCancelable(false);
        final LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(activity.dp(12), activity.dp(8), activity.dp(12), 0);
        final TextView label = new TextView(activity);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        label.setText("Working...");
        box.addView(label);
        final View bar;
        final IntSink setProgress;
        final Runnable determinate;
        if (activity.currentState.theme == AppState.Theme.NATIVE) {
            final ProgressBar platform = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            platform.setMax(1000);
            platform.setIndeterminate(true);
            bar = platform;
            setProgress = platform::setProgress;
            determinate = () -> platform.setIndeterminate(false);
        } else {
            final com.martinmimigames.simplefileexplorer.view.FlatProgressBar flat =
                    new com.martinmimigames.simplefileexplorer.view.FlatProgressBar(
                            activity, activity.foregroundColor(), activity.roundedCorners);
            bar = flat;
            setProgress = flat::setProgress;
            determinate = () -> flat.setIndeterminate(false);
        }
        final LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barParams.topMargin = activity.dp(8);
        barParams.bottomMargin = activity.dp(12);
        box.addView(bar, barParams);
        final TextView cancel = activity.newListRow("Cancel");
        box.addView(activity.newDivider());
        box.addView(cancel);
        dialog.setContentView(box);
        cancel.setOnClickListener(v -> {
            progress.cancelled = true;
            cancel.setText("Cancelling...");
        });

        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable refresh = new Runnable() {
            @Override
            public void run() {
                final long total = progress.total;
                if (total > 0) {
                    determinate.run();
                    setProgress.accept((int) Math.min(1000, progress.done * 1000 / total));
                }
                final String name = progress.label;
                if (name != null && name.length() > 0) label.setText(name);
                handler.postDelayed(this, 100);
            }
        };

        dialog.show();
        handler.post(refresh);

        activity.executor.execute(() -> {
            boolean ok = false;
            String problem = null;
            FileOperation.progress = progress;
            try {
                task.run(progress);
                ok = !progress.cancelled;
            } catch (CancellationException e) {
                progress.cancelled = true;
            } catch (Throwable e) {
                problem = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            } finally {
                FileOperation.progress = null;
            }
            final boolean success = ok;
            final String error = problem;
            activity.runOnUiThread(() -> {
                handler.removeCallbacks(refresh);
                try {
                    dialog.dismiss();
                } catch (RuntimeException ignored) {
                    // the screen was closed while this ran
                }
                if (progress.cancelled) ToastHelper.showShort(activity, "Cancelled");
                else if (error != null) ToastHelper.showShort(activity, "Failed: " + error);
                if (done != null && !activity.isFinishing()) done.finished(success);
            });
        });
    }
}
