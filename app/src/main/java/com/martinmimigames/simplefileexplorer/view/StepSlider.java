package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/** a slider with a few fixed stops, drawn in the theme's colors */
public final class StepSlider extends View {
    public interface Listener {
        void changed(int index, boolean finished);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;
    private int stops = 2, index;
    private int color = 0xFF9E9E9E, accent = 0xFF00A4C9;
    private Listener listener;

    public StepSlider(final Context context) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
    }

    public void setup(final int stops, final int index, final int foreground, final Listener listener) {
        this.stops = Math.max(2, stops);
        this.index = index;
        this.color = foreground;
        this.listener = listener;
        invalidate();
    }

    @Override
    protected void onMeasure(final int w, final int h) {
        setMeasuredDimension(resolveSize(0, w), (int) (44 * density));
    }

    private float left() {
        return 14 * density;
    }

    private float right() {
        return getWidth() - 14 * density;
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        final float cy = getHeight() / 2f, l = left(), r = right();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor((color & 0x00FFFFFF) | 0x44000000);
        final float half = 2 * density;
        canvas.drawRoundRect(new android.graphics.RectF(l, cy - half, r, cy + half), half, half, paint);
        final float x = l + (r - l) * index / (stops - 1);
        paint.setColor(accent);
        canvas.drawRoundRect(new android.graphics.RectF(l, cy - half, x, cy + half), half, half, paint);
        for (int i = 0; i < stops; i++) {
            final float sx = l + (r - l) * i / (stops - 1);
            paint.setColor(i <= index ? accent : (color & 0x00FFFFFF) | 0x66000000);
            canvas.drawCircle(sx, cy, 3.5f * density, paint);
        }
        paint.setColor(accent);
        canvas.drawCircle(x, cy, 10 * density, paint);
        paint.setColor(0xFFFFFFFF);
        canvas.drawCircle(x, cy, 4 * density, paint);
    }

    @Override
    public boolean onTouchEvent(final MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        final float t = (e.getX() - left()) / Math.max(1f, right() - left());
        final int now = Math.max(0, Math.min(stops - 1, Math.round(t * (stops - 1))));
        final boolean end = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL;
        if (now != index) {
            index = now;
            invalidate();
            if (listener != null) listener.changed(index, end);
        } else if (end && listener != null) {
            listener.changed(index, true);
        }
        return true;
    }
}
