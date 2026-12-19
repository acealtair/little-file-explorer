package com.martinmimigames.simplefileexplorer;

import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

import mg.utils.notify.ToastHelper;

/**
 * Own "open with" flow, so nothing is assumed: a file type has no app until the user
 * picks one and presses Always. Works on every Android version (PackageManager only).
 */
final class AppPicker {
    private static final String PREFIX = "open_default:";
    private final MainActivity activity;

    AppPicker(MainActivity activity) {
        this.activity = activity;
    }

    /** One key per file type; unknown types fall back to the extension. */
    private static String keyFor(File file) {
        String mime = FileProvider.getFileType(file);
        if (mime == null || mime.equals("application/octet-stream") || mime.equals("*/*")) {
            String name = file.getName();
            int dot = name.lastIndexOf('.');
            return PREFIX + "ext:" + (dot >= 0 ? name.substring(dot + 1).toLowerCase() : "");
        }
        return PREFIX + mime;
    }

    private SharedPreferences prefs() {
        return activity.preferences.getSharedPreferences();
    }

    /** Forgets every "Always" choice; returns how many were removed. */
    int clearAll() {
        final SharedPreferences.Editor editor = prefs().edit();
        int count = 0;
        for (String key : prefs().getAll().keySet()) {
            if (key.startsWith(PREFIX)) {
                editor.remove(key);
                count++;
            }
        }
        editor.commit();
        return count;
    }

    /** @param forcePicker true for "Open with": always ask, ignore the saved app */
    void open(final File file, boolean forcePicker) {
        final Intent intent = activity.fopen.viewIntent(file);
        if (!forcePicker) {
            String saved = prefs().getString(keyFor(file), null);
            if (saved != null) {
                int slash = saved.indexOf('/');
                if (slash > 0) {
                    ComponentName component = new ComponentName(saved.substring(0, slash), saved.substring(slash + 1));
                    Intent direct = new Intent(intent);
                    direct.setComponent(component);
                    if (activity.getPackageManager().resolveActivity(direct, 0) != null) {
                        activity.fopen.launch(direct);
                        return;
                    }
                }
                // the saved app is gone: forget it and ask again
                prefs().edit().remove(keyFor(file)).commit();
            }
        }
        showPicker(file, intent);
    }

    private void showPicker(final File file, final Intent intent) {
        final PackageManager pm = activity.getPackageManager();
        final List<ResolveInfo> apps = pm.queryIntentActivities(intent, 0);
        if (apps.isEmpty()) {
            ToastHelper.showShort(activity, "No app can open this file");
            return;
        }

        final Dialog dialog = new PopupDialog(activity);
        dialog.setTitle(file.getName());

        final LinearLayout base = new LinearLayout(activity);
        base.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        final ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        base.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                apps.size() > 6 ? activity.dp(300) : LinearLayout.LayoutParams.WRAP_CONTENT));

        final LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        final Button once = activity.newButton("Just once");
        final Button always = activity.newButton("Always");
        once.setEnabled(false);
        always.setEnabled(false);
        buttons.addView(once, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        buttons.addView(always, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        base.addView(buttons, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final ComponentName[] chosen = new ComponentName[1];
        final View[] chosenRow = new View[1];
        for (final ResolveInfo info : apps) {
            final ActivityInfo ai = info.activityInfo;
            final LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(activity.dp(10), activity.dp(8), activity.dp(10), activity.dp(8));
            row.setBackgroundDrawable(activity.newButton("").getBackground());
            final ImageView icon = new ImageView(activity);
            icon.setImageDrawable(info.loadIcon(pm));
            row.addView(icon, new LinearLayout.LayoutParams(activity.dp(36), activity.dp(36)));
            final TextView label = new TextView(activity);
            label.setText(info.loadLabel(pm));
            label.setTextSize(17);
            label.setPadding(activity.dp(12), 0, 0, 0);
            row.addView(label);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                if (chosenRow[0] != null) chosenRow[0].setSelected(false);
                chosenRow[0] = v;
                v.setSelected(true);
                chosen[0] = new ComponentName(ai.packageName, ai.name);
                once.setEnabled(true);
                always.setEnabled(true);
                label.setText(info.loadLabel(pm) + "  \u2713");
                for (int i = 0; i < list.getChildCount(); i++) {
                    View other = list.getChildAt(i);
                    if (other != v) ((TextView) ((LinearLayout) other).getChildAt(1))
                            .setText(((LinearLayout) other).getChildAt(1).getTag().toString());
                }
            });
            label.setTag(info.loadLabel(pm).toString());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(activity.dp(2), activity.dp(2), activity.dp(2), activity.dp(2));
            list.addView(row, lp);
        }

        once.setOnClickListener(v -> {
            dialog.dismiss();
            launch(intent, chosen[0]);
        });
        always.setOnClickListener(v -> {
            dialog.dismiss();
            prefs().edit().putString(keyFor(file),
                    chosen[0].getPackageName() + "/" + chosen[0].getClassName()).commit();
            launch(intent, chosen[0]);
        });

        dialog.setContentView(base);
        dialog.show();
    }

    private void launch(Intent intent, ComponentName component) {
        Intent direct = new Intent(intent);
        direct.setComponent(component);
        activity.fopen.launch(direct);
    }
}
