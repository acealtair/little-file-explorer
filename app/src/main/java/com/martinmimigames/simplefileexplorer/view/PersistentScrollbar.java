package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AbsListView;
import android.widget.ListView;

/** A simple persistent scrollbar with a draggable thumb. */
public final class PersistentScrollbar extends View
        implements AbsListView.OnScrollListener {

    private final Paint paint = new Paint();
    private ListView list;
    private int thumbTop;
    private int thumbHeight;
    private int normalWidth;
    private int pickedWidth;
    private int minimumThumbHeight;
    private int edgeGap;
    private final RectF thumbRect = new RectF();
    private int grabOffset;
    private boolean dragging;

    public PersistentScrollbar(Context context) {
        super(context);
        initialize(context);
    }

    public PersistentScrollbar(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize(context);
    }

    public PersistentScrollbar(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        initialize(context);
    }

    private void initialize(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        normalWidth = Math.max(3, (int) (4.0f * density + 0.5f));
        pickedWidth = Math.max(normalWidth + 2, (int) (7.0f * density + 0.5f));
        minimumThumbHeight = Math.max(24, (int) (36.0f * density + 0.5f));
        edgeGap = Math.max(1, (int) (2.0f * density + 0.5f));
        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.FILL);
        setClickable(true);
    }

    public void attachTo(ListView target) {
        if (list != null) list.setOnScrollListener(null);
        list = target;
        if (list != null) {
            list.setOnScrollListener(this);
            updateThumb();
        }
    }

    /** average row height in pixels, including the divider; 0 when nothing is shown */
    private int rowHeight() {
        final int visible = list.getChildCount();
        if (visible <= 0) return 0;
        int sum = 0;
        for (int i = 0; i < visible; i++) sum += list.getChildAt(i).getHeight();
        return sum / visible + list.getDividerHeight();
    }

    /** viewport height of the list, without its padding */
    private int viewportHeight() {
        return list.getHeight() - list.getPaddingTop() - list.getPaddingBottom();
    }

    private void updateThumb() {
        thumbHeight = 0;
        if (list != null) {
            final int height = getHeight();
            final int row = rowHeight();
            final long viewport = viewportHeight();
            final long total = (long) list.getCount() * row;
            if (height > 0 && row > 0 && total > viewport && viewport > 0) {
                // Both size and position are measured in pixels of scrolled content, so the
                // thumb keeps a constant size while the rows scroll in and out of view.
                thumbHeight = clamp((int) (height * viewport / total), minimumThumbHeight, height);
                final View first = list.getChildAt(0);
                long offset = (long) list.getFirstVisiblePosition() * row
                        + (list.getPaddingTop() - first.getTop());
                final long maxOffset = total - viewport;
                if (offset < 0) offset = 0;
                if (offset > maxOffset) offset = maxOffset;
                thumbTop = (int) ((long) (height - thumbHeight) * offset / maxOffset);
            }
        }
        invalidate();
    }

    private int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (thumbHeight <= 0) return;

        final int width = dragging ? pickedWidth : normalWidth;
        final int right = getWidth() - edgeGap;
        thumbRect.set(right - width, thumbTop, right, thumbTop + thumbHeight);
        paint.setColor(dragging ? 0xFFBDBDBD : 0x99A0A0A0);
        canvas.drawRect(thumbRect, paint);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        updateThumb();
    }

    @Override
    public void onScroll(AbsListView view, int firstVisibleItem,
                         int visibleItemCount, int totalItemCount) {
        if (!dragging) updateThumb();
    }

    @Override
    public void onScrollStateChanged(AbsListView view, int scrollState) {
        if (!dragging) updateThumb();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (list == null || list.getCount() <= list.getChildCount()) return false;

        int action = event.getAction();
        if (action == MotionEvent.ACTION_DOWN) {
            int y = (int) event.getY();
            grabOffset = (y >= thumbTop && y <= thumbTop + thumbHeight)
                    ? y - thumbTop : thumbHeight / 2;
            dragging = true;
            if (getContext() instanceof com.martinmimigames.simplefileexplorer.MainActivity)
                ((com.martinmimigames.simplefileexplorer.MainActivity) getContext()).hapticTick();
            moveTo(y);
            invalidate();
            return true;
        }
        if (action == MotionEvent.ACTION_MOVE && dragging) {
            moveTo((int) event.getY());
            return true;
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            updateThumb();
            invalidate();
            return true;
        }
        return dragging;
    }

    private void moveTo(int touchY) {
        final int travel = getHeight() - thumbHeight;
        final int row = list == null ? 0 : rowHeight();
        if (travel <= 0 || row <= 0) return;

        final int top = clamp(touchY - grabOffset, 0, travel);
        final long maxOffset = (long) list.getCount() * row - viewportHeight();
        if (maxOffset <= 0) return;
        final long offset = maxOffset * top / travel;
        thumbTop = top;
        // scroll to a pixel offset, not just a row, so dragging moves smoothly
        list.setSelectionFromTop((int) (offset / row), -(int) (offset % row));
        invalidate();
    }
}
