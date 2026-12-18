package com.martinmimigames.simplefileexplorer.view;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.martinmimigames.simplefileexplorer.FileOperation;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

@SuppressLint("ViewConstructor")
public class ItemView extends LinearLayout {
    public final File file;
    private final Paint dividerPaint = new Paint();
    private TextView infoView;
    private ImageView iconView;
    private String modifiedDate;

    public ItemView(Context context, ViewGroup viewGroup, final ImageView imageView, final File file, int itemWidth, OnClickListener onClickListener, OnLongClickListener onLongClickListener, boolean bookmarked) {
        super(context);

        this.file = file;
        this.iconView = imageView;
        dividerPaint.setColor(0x33888888);
        this.setClickable(true);
        this.setOnClickListener(onClickListener);
        this.setOnLongClickListener(onLongClickListener);

        final float density = context.getResources().getDisplayMetrics().density;
        this.setOrientation(HORIZONTAL);
        this.setGravity(Gravity.CENTER_VERTICAL);
        this.setPadding((int) (12 * density), (int) (8 * density), (int) (12 * density), (int) (8 * density));

        final TextView nameView = new TextView(context);
        nameView.setText(file.getName());
        nameView.setBackgroundColor(Color.TRANSPARENT);
        nameView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        nameView.setSingleLine(true);
        nameView.setEllipsize(TextUtils.TruncateAt.END);
        if (bookmarked) {
            // tiny bookmark ribbon right after the name
            final IconDrawable mark = new IconDrawable(IconDrawable.BOOKMARK_FILLED, 0xFF00A4C9);
            final int size = (int) (16 * density);
            mark.setBounds(0, 0, size, size);
            nameView.setCompoundDrawables(null, null, mark, null);
            nameView.setCompoundDrawablePadding((int) (6 * density));
        }

        infoView = new TextView(context);
        modifiedDate = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(file.lastModified()));
        infoView.setText(describe(file));
        infoView.setBackgroundColor(Color.TRANSPARENT);
        infoView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        infoView.setTextColor(0xFF9E9E9E);
        infoView.setSingleLine(true);

        final LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(VERTICAL);
        texts.addView(nameView);
        texts.addView(infoView);

        final LayoutParams textParams = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        textParams.leftMargin = (int) (12 * density);

        this.setLayoutParams(new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        this.addView(imageView);
        this.addView(texts, textParams);
        viewGroup.addView(this);
    }

    /** Update a directory row after its immediate child count is read off-thread. */
    public void setFolderCount(final int count, final Drawable folderIcon) {
        if (file.isDirectory() && infoView != null) {
            infoView.setText(count + (count == 1 ? " item, " : " items, ") + modifiedDate);
            if (folderIcon != null && iconView != null) iconView.setImageDrawable(folderIcon);
        }
    }

    /** shows or hides the tiny bookmark ribbon after the name */
    public void setBookmarked(final boolean bookmarked) {
        final TextView nameView = (TextView) ((LinearLayout) getChildAt(1)).getChildAt(0);
        if (bookmarked) {
            final float density = getResources().getDisplayMetrics().density;
            final IconDrawable mark = new IconDrawable(IconDrawable.BOOKMARK_FILLED, 0xFF00A4C9);
            final int size = (int) (16 * density);
            mark.setBounds(0, 0, size, size);
            nameView.setCompoundDrawables(null, null, mark, null);
            nameView.setCompoundDrawablePadding((int) (6 * density));
        } else {
            nameView.setCompoundDrawables(null, null, null, null);
        }
    }

    /** thin divider line along the bottom of every row */
    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        final float y = getHeight() - 1;
        canvas.drawLine(getPaddingLeft(), y, getWidth(), y, dividerPaint);
    }

    /** second line of an entry: item count or size, then the modified date */
    private static String describe(final File file) {
        final String date = new SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(new Date(file.lastModified()));
        if (file.isDirectory()) {
            // Do not enumerate a child directory just to draw its parent row.
            // That turns one directory listing into hundreds of extra disk scans.
            return "Folder   " + date;
        }
        return FileOperation.getReadableMemorySize(file.length()) + "   " + date;
    }
}
