package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.TextView;

/** a one-line text turned a quarter turn, reading from the bottom up, cut with "..." when it does not fit */
public final class VerticalText extends TextView {
    public VerticalText(final Context context) {
        super(context);
        setSingleLine(true);
        setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
    }

    @Override
    protected void onMeasure(final int widthSpec, final int heightSpec) {
        super.onMeasure(heightSpec, widthSpec);
        setMeasuredDimension(getMeasuredHeight(), getMeasuredWidth());
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        canvas.save();
        canvas.translate(0, getHeight());
        canvas.rotate(-90);
        canvas.translate(getCompoundPaddingLeft(), getExtendedPaddingTop());
        getPaint().setColor(getCurrentTextColor()); // the layout is drawn directly, so the color is set by hand
        if (getLayout() != null) getLayout().draw(canvas);
        canvas.restore();
    }
}
