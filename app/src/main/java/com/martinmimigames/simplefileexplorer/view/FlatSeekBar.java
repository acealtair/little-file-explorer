package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** A thin slider with a round handle, in the theme's text color. Values go from 0 to max. */
public final class FlatSeekBar extends View {
    public interface Listener {
        void changed(int value);
    }

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float density;
    private int max = 9;
    private int value;
    private Listener listener;

    public FlatSeekBar(Context context, int color) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        track.setColor((color & 0x00FFFFFF) | 0x33000000);
        fill.setColor(color | 0xFF000000);
        setClickable(true);
    }

    public void setMax(int max) {
        this.max = Math.max(1, max);
    }

    public int getValue() {
        return value;
    }

    public void setValue(int next) {
        value = Math.max(0, Math.min(max, next));
        invalidate();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        setAlpha(enabled);
    }

    private void setAlpha(boolean enabled) {
        fill.setAlpha(enabled ? 255 : 90);
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(getDefaultSize(0, widthSpec), (int) (36 * density));
    }

    private float left() {
        return 12 * density;
    }

    private float span() {
        return Math.max(1, getWidth() - 24 * density);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final float mid = getHeight() / 2f;
        final float half = 2 * density;
        rect.set(left(), mid - half, left() + span(), mid + half);
        canvas.drawRoundRect(rect, half, half, track);
        final float x = left() + span() * value / max;
        rect.set(left(), mid - half, x, mid + half);
        canvas.drawRoundRect(rect, half, half, fill);
        canvas.drawCircle(x, mid, 8 * density, fill);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        if (event.getAction() == MotionEvent.ACTION_DOWN && getParent() != null)
            getParent().requestDisallowInterceptTouchEvent(true);
        final int next = Math.round((event.getX() - left()) / span() * max);
        final int clamped = Math.max(0, Math.min(max, next));
        if (clamped != value) {
            value = clamped;
            invalidate();
            if (listener != null) listener.changed(value);
        }
        return true;
    }
}
