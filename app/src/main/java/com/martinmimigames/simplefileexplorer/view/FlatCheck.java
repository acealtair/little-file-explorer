package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.widget.CheckBox;

/** a check box drawn flat, in the theme's text color: an outline, filled with a tick when checked */
public final class FlatCheck extends CheckBox {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private final int color;

    public FlatCheck(final Context context, final int color) {
        super(context);
        this.color = color | 0xFF000000;
        density = context.getResources().getDisplayMetrics().density;
        setButtonDrawable(new android.graphics.drawable.ColorDrawable(0));
        setBackgroundColor(0);
        setPadding(0, 0, 0, 0);
    }

    /** nothing else redraws this box (it has no button drawable), so a change must ask for it */
    @Override
    public void setChecked(final boolean checked) {
        super.setChecked(checked);
        invalidate();
    }

    @Override
    protected void onMeasure(final int w, final int h) {
        final int size = (int) (30 * density);
        setMeasuredDimension(size, size);
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        final float size = 20 * density, left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
        final RectF box = new RectF(left, top, left + size, top + size);
        final float radius = 4 * density;
        if (isChecked()) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
            canvas.drawRoundRect(box, radius, radius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2.2f * density);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            // the tick, in the page color's opposite so it shows on any theme
            paint.setColor(((color >> 16 & 0xff) * 299 + (color >> 8 & 0xff) * 587 + (color & 0xff) * 114) / 1000 > 140 ? 0xFF000000 : 0xFFFFFFFF);
            final android.graphics.Path tick = new android.graphics.Path();
            tick.moveTo(left + size * 0.24f, top + size * 0.52f);
            tick.lineTo(left + size * 0.43f, top + size * 0.70f);
            tick.lineTo(left + size * 0.76f, top + size * 0.30f);
            canvas.drawPath(tick, paint);
        } else {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * density);
            paint.setColor((color & 0x00FFFFFF) | 0xAA000000);
            canvas.drawRoundRect(box, radius, radius, paint);
        }
    }
}
