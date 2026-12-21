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
        int page(); // which page is current, to tick as the drag passes pages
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

    private boolean dragging;
    private int lastPage = -1;
    private boolean haptics;

    public void setHaptics(final boolean on) {
        haptics = on;
    }

    @Override
    protected void onDraw(final Canvas canvas) {
        if (source == null) return;
        // the same thumb the file lists have: no track, grey, wider while it is being dragged
        final float density = getResources().getDisplayMetrics().density;
        final float width = (dragging ? 7f : 4f) * density;
        final float h = getHeight(), span = Math.max(0.04f, Math.min(1f, source.span()));
        final float thumb = Math.max(36f * density, h * span);
        final float top = (h - thumb) * Math.max(0f, Math.min(1f, source.position() / Math.max(0.0001f, 1f - span)));
        paint.setColor(dragging ? 0xFFBDBDBD : 0x99A0A0A0);
        final float right = getWidth() - 2f * density;
        canvas.drawRoundRect(new RectF(right - width, top, right, top + thumb), width / 2f, width / 2f, paint);
    }

    @Override
    public boolean onTouchEvent(final MotionEvent e) {
        if (source == null) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
        dragging = e.getActionMasked() != MotionEvent.ACTION_UP && e.getActionMasked() != MotionEvent.ACTION_CANCEL;
        final float h = getHeight(), span = Math.max(0.04f, Math.min(1f, source.span()));
        final float thumb = Math.max(36f * getResources().getDisplayMetrics().density, h * span);
        final float f = (e.getY() - thumb / 2f) / Math.max(1f, h - thumb);
        source.seek(Math.max(0f, Math.min(1f, f)) * (1f - span));
        final int page = source.page();
        if (page != lastPage) {
            if (lastPage >= 0 && haptics && dragging) performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            lastPage = page;
        }
        if (!dragging) lastPage = -1;
        invalidate();
        return true;
    }
}
