package com.martinmimigames.simplefileexplorer.layout;

import android.widget.LinearLayout;
import android.widget.TextView;
import com.martinmimigames.simplefileexplorer.MainActivity;

/** The Details popup: info lines, then flat Copy / Check buttons in the same style as the other popups. */
public final class DetailsDialogContainer {

    public final LinearLayout base;
    public final TextView size, content, lastModified, mime, md5, copyMd5, checkMd5;
    /** the row holding the two hash buttons */
    public final LinearLayout buttons;

    public DetailsDialogContainer(final MainActivity activity) {
        base = new LinearLayout(activity);
        base.setOrientation(LinearLayout.VERTICAL);
        base.setPadding(activity.dp(12), activity.dp(8), activity.dp(12), 0);

        size = line(activity);
        content = line(activity);
        lastModified = line(activity);
        mime = line(activity);
        md5 = line(activity);
        md5.setTextIsSelectable(false);

        copyMd5 = activity.newListRow("Copy hash");
        checkMd5 = activity.newListRow("Check clipboard");
        buttons = activity.newRowPair(copyMd5, checkMd5);
        base.addView(buttons);
    }

    private TextView line(final MainActivity activity) {
        final TextView t = new TextView(activity);
        t.setTextColor(activity.foregroundColor());
        t.setPadding(0, activity.dp(4), 0, activity.dp(4));
        base.addView(t);
        return t;
    }
}
