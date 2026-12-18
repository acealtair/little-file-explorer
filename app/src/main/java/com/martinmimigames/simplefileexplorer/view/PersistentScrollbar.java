package com.martinmimigames.simplefileexplorer.view;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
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
    private int pickedInset;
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
        normalWidth = Math.max(2, (int) (3.0f * density + 0.5f));
        pickedWidth = Math.max(normalWidth + 2, (int) (5.0f * density + 0.5f));
        minimumThumbHeight = Math.max(16, (int) (28.0f * density + 0.5f));
        pickedInset = Math.max(2, (int) (4.0f * density + 0.5f));
        paint.setColor(0xFF888888);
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

    private void updateThumb() {
        if (list == null) {
            thumbHeight = 0;
            invalidate();
            return;
        }

        int count = list.getCount();
        int visible = list.getChildCount();
        int height = getHeight();
        if (count <= visible || visible <= 0 || height <= 0) {
            thumbHeight = 0;
            invalidate();
            return;
        }

        // Thumb length is based only on the visible fraction of the list.
        thumbHeight = (int) ((long) height * visible / count);
        if (thumbHeight < minimumThumbHeight) thumbHeight = minimumThumbHeight;
        if (thumbHeight > height) thumbHeight = height;

        int travel = height - thumbHeight;
        int lastFirstPosition = count - visible;
        int first = list.getFirstVisiblePosition();
        int top = lastFirstPosition <= 0 ? 0
                : (int) ((long) travel * first / lastFirstPosition);

        // Account for the partially visible first row.
        View firstChild = list.getChildAt(0);
        if (firstChild != null && lastFirstFirstPosition(lastFirstPosition)) {
            int rowHeight = firstChild.getHeight();
            if (rowHeight > 0) {
                top += (int) ((long) travel * (-firstChild.getTop())
                        / ((long) lastFirstPosition * rowHeight));
            }
        }

        thumbTop = clamp(top, 0, travel);
        invalidate();
    }

    private boolean lastFirstFirstPosition(int lastFirstPosition) {
        return lastFirstPosition > 0;
    }

    private int clamp(int value, int min, int max) {
        return value < min ? min : (value > max ? max : value);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (thumbHeight <= 0) return;

        int width = dragging ? pickedWidth : normalWidth;
        int drawHeight = dragging
                ? Math.max(1, thumbHeight - pickedInset * 2)
                : thumbHeight;
        int drawTop = thumbTop + (thumbHeight - drawHeight) / 2;
        canvas.drawRect(getWidth() - width, drawTop, getWidth(),
                drawTop + drawHeight, paint);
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
        int travel = getHeight() - thumbHeight;
        if (travel <= 0 || list == null) return;

        int top = clamp(touchY - grabOffset, 0, travel);
        int count = list.getCount();
        int visible = list.getChildCount();
        int lastFirstPosition = count - visible;
        int position = (int) ((long) lastFirstPosition * top / travel);
        thumbTop = top;
        list.setSelection(position);
        invalidate();
    }
}
