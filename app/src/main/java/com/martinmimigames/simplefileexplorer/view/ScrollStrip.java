package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** a slim scrollbar next to the reading column: shows where the view is in the whole strip, and can be dragged */
public final class ScrollStrip extends View {
    public interface Source {
        float position(); // 0..1, where the top of the screen is
        float span();     // 0..1, how much of the whole fits on screen
        void seek(float position);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int color;
    private Source source;

    public ScrollStrip(final Context context, final int color) {
        super(context);
        this.color = color;
    }

    public void attach(final Source source) {
        this.source = source;
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        if (source == null) return;
        paint.setColor((color & 0x00FFFFFF) | 0x30000000);
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        final float h = getHeight(), span = Math.max(0.04f, Math.min(1f, source.span()));
        final float thumb = Math.max(getWidth() * 2f, h * span);
        final float top = (h - thumb) * Math.max(0f, Math.min(1f, source.position() / Math.max(0.0001f, 1f - span)));
        paint.setColor((color & 0x00FFFFFF) | 0xCC000000);
        final float gap = getWidth() * 0.2f;
        canvas.drawRoundRect(new RectF(gap, top, getWidth() - gap, top + thumb), getWidth() / 2f, getWidth() / 2f, paint);
    }

    @Override
    public boolean onTouchEvent(final MotionEvent e) {
        if (source == null) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        final float h = getHeight(), span = Math.max(0.04f, Math.min(1f, source.span()));
        final float thumb = Math.max(getWidth() * 2f, h * span);
        final float f = (e.getY() - thumb / 2f) / Math.max(1f, h - thumb);
        source.seek(Math.max(0f, Math.min(1f, f)) * (1f - span));
        invalidate();
        return true;
    }
}
