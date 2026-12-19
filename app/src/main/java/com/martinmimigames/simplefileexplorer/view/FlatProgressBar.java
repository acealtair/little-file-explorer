package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/** A plain rounded progress bar in the theme's text color; sweeps back and forth while the size is unknown. */
public final class FlatProgressBar extends View {
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int max = 1000;
    private int progress;
    private boolean indeterminate = true;
    private boolean rounded = true;

    public FlatProgressBar(Context context, int color, boolean rounded) {
        super(context);
        this.rounded = rounded;
        track.setColor((color & 0x00FFFFFF) | 0x33000000);
        fill.setColor(color | 0xFF000000);
    }

    public void setMax(int max) {
        this.max = Math.max(1, max);
    }

    public void setIndeterminate(boolean indeterminate) {
        this.indeterminate = indeterminate;
        invalidate();
    }

    public void setProgress(int progress) {
        this.progress = progress;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        final int height = (int) (10 * getResources().getDisplayMetrics().density);
        setMeasuredDimension(getDefaultSize(0, widthSpec), height);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float w = getWidth();
        final float h = getHeight();
        final float radius = rounded ? h / 2f : 0f;
        rect.set(0, 0, w, h);
        canvas.drawRoundRect(rect, radius, radius, track);
        if (indeterminate) {
            final float part = w * 0.3f;
            final float t = (SystemClock.uptimeMillis() % 1400) / 700f; // 0..2
            final float pos = (t <= 1f ? t : 2f - t) * (w - part);
            rect.set(pos, 0, pos + part, h);
            canvas.drawRoundRect(rect, radius, radius, fill);
            postInvalidateDelayed(16);
        } else {
            rect.set(0, 0, w * Math.min(progress, max) / max, h);
            canvas.drawRoundRect(rect, radius, radius, fill);
        }
    }
}
