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
        // Basic themes: our own window background, with corners following the Rounded corners setting.
        // Native keeps the platform's drawing.
        if (activity.currentState.theme != AppState.Theme.NATIVE && getWindow() != null) {
            final android.util.TypedValue color = new android.util.TypedValue();
            if (getContext().getTheme().resolveAttribute(R.attr.background, color, true)
                    && color.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                    && color.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                final android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable();
                back.setColor(color.data | 0xFF000000);
                back.setCornerRadius(activity.roundedCorners ? activity.dp(12) : 0);
                getWindow().setBackgroundDrawable(back);
            }
        }
        final int screen = activity.getResources().getDisplayMetrics().widthPixels;
        final int width = Math.min(activity.dp(340), (int) (screen * 0.85f));
        // the platform's title is too big for these short popups
        final android.widget.TextView title = (android.widget.TextView) findViewById(android.R.id.title);
        if (title != null) title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        if (getWindow() != null)
            getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
