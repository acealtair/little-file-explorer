package com.martinmimigames.simplefileexplorer;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Every popup in the app uses this, so they all share the same width, corners and theme: the file list,
 * the archive viewer, the image viewer and the text editor.
 */
final class PopupDialog extends Dialog {
    private final Activity activity;
    private final boolean nativeTheme;
    private final boolean rounded;

    PopupDialog(final MainActivity activity) {
        super(activity, activity.getCurrentDialogTheme());
        this.activity = activity;
        this.nativeTheme = activity.currentState.theme == AppState.Theme.NATIVE;
        this.rounded = activity.roundedCorners;
    }

    /** for the screens that are not the file list: the theme and corner choices come from the saved settings */
    PopupDialog(final Activity activity) {
        super(activity, themeFor(activity));
        this.activity = activity;
        final SharedPreferences prefs = activity.getSharedPreferences(activity.getPackageName(), Activity.MODE_PRIVATE);
        this.nativeTheme = prefs.getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK) == AppState.Theme.NATIVE;
        this.rounded = prefs.getBoolean(Preferences.ROUNDED_KEY, true);
    }

    private static int themeFor(final Activity activity) {
        final int theme = activity.getSharedPreferences(activity.getPackageName(), Activity.MODE_PRIVATE)
                .getInt(Preferences.THEME_KEY, AppState.Theme.BASIC_DARK);
        switch (theme) {
            case AppState.Theme.BASIC_LIGHT: return R.style.app_theme_dialog_light;
            case AppState.Theme.AMOLED: return R.style.app_theme_dialog_amoled;
            case AppState.Theme.NATIVE:
                if (Build.VERSION.SDK_INT >= 14) {
                    final boolean night = (activity.getResources().getConfiguration().uiMode
                            & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                            == android.content.res.Configuration.UI_MODE_NIGHT_YES;
                    return (Build.VERSION.SDK_INT < 29 || night)
                            ? android.R.style.Theme_DeviceDefault_Dialog
                            : android.R.style.Theme_DeviceDefault_Light_Dialog;
                }
                return android.R.style.Theme_Dialog;
            default: return R.style.app_theme_dialog;
        }
    }

    /** everything a popup shows can scroll when the screen is too small; the bar only shows the position */
    private View scrollable(final View content) {
        final android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.setFillViewport(false);
        scroll.addView(content);
        return scroll;
    }

    @Override
    public void setContentView(final View view) {
        super.setContentView(scrollable(view));
    }

    @Override
    public void setContentView(final int layoutResId) {
        setContentView(android.view.LayoutInflater.from(activity).inflate(layoutResId, null));
    }

    private int dp(final int value) {
        return (int) (value * activity.getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void show() {
        super.show();
        // Basic themes: our own window background, with corners following the Rounded corners setting.
        // Native keeps the platform's drawing.
        if (!nativeTheme && getWindow() != null) {
            final android.util.TypedValue color = new android.util.TypedValue();
            if (getContext().getTheme().resolveAttribute(R.attr.background, color, true)
                    && color.type >= android.util.TypedValue.TYPE_FIRST_COLOR_INT
                    && color.type <= android.util.TypedValue.TYPE_LAST_COLOR_INT) {
                final android.graphics.drawable.GradientDrawable back = new android.graphics.drawable.GradientDrawable();
                back.setColor(color.data | 0xFF000000);
                back.setCornerRadius(rounded ? dp(12) : 0);
                getWindow().setBackgroundDrawable(back);
            }
        }
        final int screen = activity.getResources().getDisplayMetrics().widthPixels;
        final int width = Math.min(dp(340), (int) (screen * 0.85f));
        // the platform's title is too big for these short popups
        final TextView title = (TextView) findViewById(android.R.id.title);
        if (title != null) title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        if (getWindow() != null)
            getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    // ------------------------------------------------------------ rows, for screens without the file list's helpers

    /** a popup row: centered text with a highlight while pressed (no action = plain text) */
    static TextView row(final Activity activity, final int foreground, final CharSequence text, final Runnable action) {
        final float density = activity.getResources().getDisplayMetrics().density;
        final TextView row = new TextView(activity);
        row.setText(text);
        row.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 17);
        row.setGravity(Gravity.CENTER);
        row.setPadding((int) (12 * density), 0, (int) (12 * density), 0);
        row.setMinHeight((int) (48 * density));
        if (action != null) {
            row.setClickable(true);
            final android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
            states.addState(new int[]{android.R.attr.state_pressed},
                    new android.graphics.drawable.ColorDrawable((foreground & 0x00FFFFFF) | 0x33000000));
            states.addState(new int[]{}, new android.graphics.drawable.ColorDrawable(0));
            row.setBackgroundDrawable(states);
            row.setOnClickListener(v -> action.run());
        }
        return row;
    }

    static View line(final Activity activity, final int foreground) {
        final View line = new View(activity);
        line.setBackgroundColor((foreground & 0x00FFFFFF) | 0x22000000);
        line.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    /** rows one under the other with a line between; every click closes the popup, then runs its action */
    static void choose(final Activity activity, final int foreground, final String title,
                       final String[] names, final Runnable[] actions) {
        final LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        final PopupDialog dialog = new PopupDialog(activity);
        dialog.setTitle(title);
        for (int i = 0; i < names.length; i++) {
            if (i > 0) box.addView(line(activity, foreground));
            final Runnable action = actions[i];
            box.addView(row(activity, foreground, names[i], () -> {
                dialog.dismiss();
                if (action != null) action.run();
            }), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        dialog.setContentView(box);
        dialog.show();
    }
}
