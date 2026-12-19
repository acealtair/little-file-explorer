package com.martinmimigames.simplefileexplorer.layout;

import android.app.Activity;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.martinmimigames.simplefileexplorer.R;

public class DeleteConfirmationDialogContainer {

    public final LinearLayout base;

    public final TextView deleteList;

    public final TextView delete;

    public final TextView cancel;

    public DeleteConfirmationDialogContainer(Activity activity) {
        base = new LinearLayout(activity);

        base.setOrientation(LinearLayout.VERTICAL);
        base.setPadding(5, 5, 5, 5);
        base.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        base.setGravity(Gravity.BOTTOM);

        var scrollViewSizeLimiter = new LinearLayout(activity);
        scrollViewSizeLimiter.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
                1
        ));

        var wrapContent = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        wrapContent.setMargins(10, 10, 10, 10);

        ScrollView scrollView = new ScrollView(activity);
        scrollView.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        scrollView.setForegroundGravity(Gravity.TOP);

        deleteList = new TextView(activity);
        deleteList.setLayoutParams(wrapContent);
        deleteList.setPadding(5, 5, 5, 5);

        scrollView.addView(deleteList);
        scrollViewSizeLimiter.addView(scrollView);
        base.addView(scrollViewSizeLimiter);

        final com.martinmimigames.simplefileexplorer.MainActivity main =
                (com.martinmimigames.simplefileexplorer.MainActivity) activity;
        base.addView(main.newDivider());
        delete = main.newListRow("Delete");
        base.addView(delete, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        base.addView(main.newDivider());
        cancel = main.newListRow("Cancel");
        base.addView(cancel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
    }

}
