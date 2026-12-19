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
        final int width = Math.min(activity.dp(340), (int) (screen * 0.85f));
        // the platform's title is too big for these short popups
        final android.widget.TextView title = (android.widget.TextView) findViewById(android.R.id.title);
        if (title != null) title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15);
        if (getWindow() != null)
            getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
