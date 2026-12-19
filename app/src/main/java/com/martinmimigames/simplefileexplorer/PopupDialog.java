package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.view.ViewGroup;

/** Every popup in the app uses this, so they all share the same width. */
final class PopupDialog extends Dialog {
    private final MainActivity activity;

    PopupDialog(MainActivity activity) {
        super(activity, activity.getCurrentDialogTheme());
        this.activity = activity;
    }

    @Override
    public void show() {
        super.show();
        final int screen = activity.getResources().getDisplayMetrics().widthPixels;
        final int width = Math.min(activity.dp(400), (int) (screen * 0.9f));
        if (getWindow() != null)
            getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
